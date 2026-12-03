from __future__ import annotations

import json
import logging
import time
from typing import Any, Dict, List, Optional, Tuple

from app.core.config import Settings
from app.models.schemas import (
    AnalysisStatus,
    AssessmentCategory,
    DiagnosticCheckResponse,
    FlaggedStatement,
    LiveAnalysisResponse,
    LivePerformanceMetrics,
    RiskLevel,
    SessionStatus,
)
from app.services.bhashini_service import BhashiniService
from app.services.llm_service import LLMService
from app.services.session_manager import LiveCallSession, SessionManager

logger = logging.getLogger(__name__)


def inspect_audio_container(audio_bytes: bytes, content_type: str, filename: str = "") -> Tuple[bool, str, Optional[str]]:
    """
    Perform lightweight structural validation of audio bytes before sending to Gemini/Bhashini.
    Returns (is_valid_for_live, detected_format, diagnostic_message).
    """
    if not audio_bytes:
        return False, "empty", "Audio snapshot is empty (0 bytes)."

    header = audio_bytes[:64]
    ext = ""
    if "." in (filename or ""):
        ext = "." + filename.rsplit(".", 1)[-1].lower().strip()

    # RIFF / WAV
    if header.startswith(b"RIFF") and len(audio_bytes) >= 12 and header[8:12] == b"WAVE":
        if len(audio_bytes) < 44:
            return False, "wav", "WAV header is incomplete (< 44 bytes)."
        return True, "wav", None

    # AMR / AMR-WB
    if header.startswith(b"#!AMR-WB\n") or header.startswith(b"#!AMR\n"):
        if len(audio_bytes) <= 12:
            return False, "amr", "AMR file contains header only without audio frames."
        return True, "amr", None

    # OGG / Opus
    if header.startswith(b"OggS"):
        return True, "ogg", None

    # FLAC
    if header.startswith(b"fLaC"):
        return True, "flac", None

    # WebM / Matroska (EBML)
    if header.startswith(b"\x1a\x45\xdf\xa3"):
        return True, "webm", None

    # MP3 (ID3 tag or MPEG frame sync)
    if header.startswith(b"ID3") or (len(header) >= 2 and header[0] == 0xFF and (header[1] & 0xE0) == 0xE0):
        # Differentiate ADTS AAC vs MP3 by extension/content_type when sync word 0xFFFx
        if ext == ".aac" or "aac" in content_type:
            return True, "aac", None
        return True, "mp3", None

    # ISO Base Media File Format (MP4 / M4A / 3GP)
    if len(header) >= 8 and header[4:8] == b"ftyp":
        fmt = "3gp" if ext == ".3gp" or "3gp" in content_type else ("m4a" if ext == ".m4a" or "m4a" in content_type else "mp4")
        has_moov = b"moov" in audio_bytes
        has_moof = b"moof" in audio_bytes
        if not has_moov and not has_moof:
            return (
                False,
                fmt,
                f"Unfinalized {fmt.upper()} container: missing 'moov' or 'moof' metadata atom. "
                "Live decoding is not supported until recording is finalized; post-call fallback will analyze the completed file.",
            )
        return True, fmt, None

    # If extension/content-type explicitly claims MP4/M4A without ftyp header
    if ext in (".m4a", ".mp4", ".3gp") or any(k in content_type for k in ("mp4", "m4a", "3gpp")):
        return (
            False,
            ext.lstrip(".") or "mp4",
            "Corrupted or incomplete MP4/M4A header: missing 'ftyp' box.",
        )

    # Reject clearly non-audio text/binary signatures
    if header.lstrip().startswith((b"{", b"<html", b"<!DOCTYPE", b"PK\x03\x04")):
        return False, "invalid", "File payload does not appear to be valid audio data."

    # Fallback: allow if declared audio MIME/extension and reasonable size
    clean_fmt = ext.lstrip(".") or content_type.split("/")[-1].split(";")[0] or "unknown"
    return True, clean_fmt, None


class LiveAnalysisService:
    """Coordinates live snapshot validation, transcription/translation, and fraud analysis."""

    def __init__(self, settings: Settings, session_manager: SessionManager) -> None:
        self.settings = settings
        self.session_manager = session_manager

    def is_live_ai_available(self) -> bool:
        """Return True when real AI transcription & analysis are configured (never uses DemoProvider)."""
        if self.settings.is_demo_mode:
            # Even in demo mode, if user explicitly configured a Gemini key AND non-demo LLM provider, check both:
            # In APP_MODE=demo, live monitoring treats AI as unavailable unless test_mode is used.
            return False
        has_speech = self.settings.bhashini_configured or bool(
            self.settings.GEMINI_API_KEY.strip() or self.settings.LLM_API_KEY.strip()
        )
        llm_service = LLMService(self.settings, allow_demo_fallback=False)
        return bool(has_speech and llm_service.is_ai_available and self.settings.live_prompt_configured)

    def _unavailable_response(
        self,
        session_id: str,
        sequence_number: int,
        reason: str,
        is_final: bool = False,
        snapshot_bytes: int = 0,
        status: AnalysisStatus = AnalysisStatus.UNAVAILABLE,
        total_ms: float = 0.0,
        api_request_count: int = 0,
    ) -> LiveAnalysisResponse:
        return LiveAnalysisResponse(
            session_id=session_id,
            sequence_number=sequence_number,
            assessment=AssessmentCategory.INCONCLUSIVE,
            risk_level=RiskLevel.UNKNOWN,
            source_transcript="",
            transcript="",
            summary="Analysis unavailable",
            fraud_indicators=[],
            newly_detected_indicators=[],
            flagged_statements=[],
            warning="",
            suggested_questions=[],
            suggested_response="",
            recommended_action="",
            limitations=[reason],
            new_warning=False,
            analysis_status=status,
            is_final=is_final,
            is_test_mode=False,
            metrics=LivePerformanceMetrics(
                total_processing_ms=round(total_ms, 2),
                snapshot_bytes=snapshot_bytes,
                api_request_count=api_request_count,
            ),
            error_detail=reason,
        )

    def _build_prior_context_block(
        self,
        session: LiveCallSession,
        sequence_number: int,
        recording_duration_seconds: Optional[float],
        is_final: bool,
    ) -> str:
        context_payload = {
            "session_id": session.session_id,
            "sequence_number": sequence_number,
            "is_final_snapshot": is_final,
            "recording_duration_seconds": recording_duration_seconds,
            "previous_risk_level": session.current_risk_level.value,
            "previously_detected_indicators": session.detected_fraud_indicators,
            "previously_displayed_warnings": session.displayed_warnings[-5:],
        }
        return f"<PRIOR_SESSION_CONTEXT>\n{json.dumps(context_payload, ensure_ascii=False)}\n</PRIOR_SESSION_CONTEXT>"

    def _synthetic_dev_test_analysis(
        self,
        session: LiveCallSession,
        sequence_number: int,
        recording_duration_seconds: Optional[float],
        snapshot_bytes: int,
        is_final: bool,
    ) -> LiveAnalysisResponse:
        """
        Development-only synthetic pipeline simulation for testing UI/notifications
        without placing real phone calls or calling paid APIs.
        Strictly gated behind LIVE_ALLOW_DEV_TEST_MODE=True and is_test_mode=True.
        """
        dur = recording_duration_seconds if recording_duration_seconds is not None else float(sequence_number * 10)

        if sequence_number <= 1 and dur < 15.0 and not is_final:
            return LiveAnalysisResponse(
                session_id=session.session_id,
                sequence_number=sequence_number,
                assessment=AssessmentCategory.INCONCLUSIVE,
                risk_level=RiskLevel.UNKNOWN,
                source_transcript="मैं बैंक तै बोलूं सूं।",
                transcript="I am calling from the bank.",
                summary="Caller has only introduced themselves as calling from a bank; insufficient evidence so far.",
                fraud_indicators=[],
                flagged_statements=[],
                warning="",
                suggested_questions=["आप बैंक की किस ब्रांच तै बोल रहे हो अर थारा एम्प्लॉयी कोड के सै?"],
                suggested_response="हां जी, बताइये के काम सै?",
                recommended_action="Wait for details; do not share personal or banking credentials.",
                new_warning=False,
                analysis_status=AnalysisStatus.SUCCESS,
                is_final=is_final,
                is_test_mode=True,
                metrics=LivePerformanceMetrics(
                    snapshot_bytes=snapshot_bytes,
                    api_request_count=session.api_request_count,
                ),
            )
        elif sequence_number == 2 and dur < 25.0 and not is_final:
            return LiveAnalysisResponse(
                session_id=session.session_id,
                sequence_number=sequence_number,
                assessment=AssessmentCategory.POTENTIAL_FRAUD_INDICATORS,
                risk_level=RiskLevel.MEDIUM,
                source_transcript="मैं बैंक तै बोलूं सूं। तेरा बैंक खाता आज बंद हो जागा।",
                transcript="I am calling from the bank. Your bank account will be closed today.",
                summary="Caller is creating urgency by threatening immediate account closure.",
                fraud_indicators=["Bank impersonation", "Artificial urgency"],
                flagged_statements=[
                    FlaggedStatement(
                        statement="Threat of immediate account closure",
                        evidence="Your bank account will be closed today.",
                        explanation="Creating urgent fear of account deactivation is a common social engineering tactic.",
                        severity=RiskLevel.MEDIUM,
                    )
                ],
                warning="Caution: Caller claims your account will be closed today. Verify independently.",
                suggested_questions=["आप बैंक की किस ब्रांच तै बोल रहे हो?", "के मैं बैंक की ऑफिशियल हेल्पलाइन पै कॉल करकै जांच कर सकूं सूं?"],
                suggested_response="मैं खुद बैंक की ब्रांच या ऑफिशियल नंबर पै बात करकै पता कर लूंगा।",
                recommended_action="Stay calm and do not act under urgency; verify independently.",
                new_warning=True,
                analysis_status=AnalysisStatus.SUCCESS,
                is_final=is_final,
                is_test_mode=True,
                metrics=LivePerformanceMetrics(
                    snapshot_bytes=snapshot_bytes,
                    api_request_count=session.api_request_count,
                ),
            )
        else:
            return LiveAnalysisResponse(
                session_id=session.session_id,
                sequence_number=sequence_number,
                assessment=AssessmentCategory.POTENTIAL_FRAUD_INDICATORS,
                risk_level=RiskLevel.HIGH,
                source_transcript="मैं बैंक तै बोलूं सूं। तेरा बैंक खाता आज बंद हो जागा। तेरे फोन पे OTP आया होगा, वो बता दे।",
                transcript="I am calling from the bank. Your bank account will be closed today. An OTP must have arrived on your phone, tell me that.",
                summary="Caller is impersonating a bank representative, threatening account closure, and soliciting an OTP.",
                fraud_indicators=["Bank impersonation", "Artificial urgency", "OTP solicitation"],
                flagged_statements=[
                    FlaggedStatement(
                        statement="OTP solicitation",
                        evidence="An OTP must have arrived on your phone, tell me that.",
                        explanation="Legitimate bank officials never ask for confidential OTPs over phone calls.",
                        severity=RiskLevel.HIGH,
                    )
                ],
                warning="Potential fraud detected. Do not share your OTP.",
                suggested_questions=["आप बैंक की किस ब्रांच तै बोल रहे हो?", "बैंक कदे भी फोन पै OTP क्यों मांगे सै?"],
                suggested_response="मैं अपना OTP नहीं बताऊंगा। मैं बैंक तै खुद जांच करूंगा।",
                recommended_action="Do not share your OTP or banking credentials. Verify through official banking channels.",
                new_warning=True,
                analysis_status=AnalysisStatus.SUCCESS,
                is_final=is_final,
                is_test_mode=True,
                metrics=LivePerformanceMetrics(
                    snapshot_bytes=snapshot_bytes,
                    api_request_count=session.api_request_count,
                ),
            )

    async def process_snapshot(
        self,
        session: LiveCallSession,
        audio_bytes: bytes,
        content_type: str,
        filename: str,
        sequence_number: int,
        recording_duration_seconds: Optional[float] = None,
        is_final: bool = False,
        requested_test_mode: bool = False,
    ) -> LiveAnalysisResponse:
        total_start = time.perf_counter()

        if session.status == SessionStatus.CONSENT_WITHDRAWN:
            return self._unavailable_response(
                session_id=session.session_id,
                sequence_number=sequence_number,
                reason="Participant consent was withdrawn; monitoring stopped.",
                is_final=is_final,
                snapshot_bytes=len(audio_bytes),
                status=AnalysisStatus.ERROR,
            )

        if session.status != SessionStatus.ACTIVE and not is_final:
            return self._unavailable_response(
                session_id=session.session_id,
                sequence_number=sequence_number,
                reason=f"Session is not active (status={session.status.value}).",
                is_final=is_final,
                snapshot_bytes=len(audio_bytes),
                status=AnalysisStatus.ERROR,
            )

        if not session.consent_obtained:
            return self._unavailable_response(
                session_id=session.session_id,
                sequence_number=sequence_number,
                reason="Participant consent not confirmed.",
                is_final=is_final,
                snapshot_bytes=len(audio_bytes),
                status=AnalysisStatus.ERROR,
            )

        # Register arrival before waiting on session lock so older queued snapshots yield to newer ones
        self.session_manager.register_incoming_sequence(session, sequence_number)

        async with session.lock:
            if self.session_manager.is_stale_sequence(session, sequence_number, is_final=is_final):
                return LiveAnalysisResponse(
                    session_id=session.session_id,
                    sequence_number=sequence_number,
                    assessment=AssessmentCategory.INCONCLUSIVE,
                    risk_level=session.current_risk_level,
                    summary="Skipped stale or superseded snapshot.",
                    new_warning=False,
                    analysis_status=AnalysisStatus.SKIPPED_STALE,
                    is_final=is_final,
                    metrics=LivePerformanceMetrics(
                        snapshot_bytes=len(audio_bytes),
                        api_request_count=session.api_request_count,
                    ),
                )

            # Validate audio payload
            valid_audio, detected_fmt, validation_err = inspect_audio_container(
                audio_bytes, content_type, filename
            )
            if not valid_audio:
                status = AnalysisStatus.SKIPPED_EMPTY if len(audio_bytes) == 0 else AnalysisStatus.ERROR
                result = self._unavailable_response(
                    session_id=session.session_id,
                    sequence_number=sequence_number,
                    reason=validation_err or "Invalid or undecodable audio snapshot.",
                    is_final=is_final,
                    snapshot_bytes=len(audio_bytes),
                    status=status,
                    total_ms=(time.perf_counter() - total_start) * 1000,
                    api_request_count=session.api_request_count,
                )
                return self.session_manager.apply_analysis_result(
                    session, result, len(audio_bytes), recording_duration_seconds
                )

            # Explicit development-only synthetic test mode
            if (session.is_test_mode or requested_test_mode) and self.settings.LIVE_ALLOW_DEV_TEST_MODE:
                dev_result = self._synthetic_dev_test_analysis(
                    session=session,
                    sequence_number=sequence_number,
                    recording_duration_seconds=recording_duration_seconds,
                    snapshot_bytes=len(audio_bytes),
                    is_final=is_final,
                )
                return self.session_manager.apply_analysis_result(
                    session, dev_result, len(audio_bytes), recording_duration_seconds
                )

            if not self.is_live_ai_available():
                reason = (
                    "Analysis unavailable: live AI analysis is disabled in demo mode or missing API credentials."
                )
                result = self._unavailable_response(
                    session_id=session.session_id,
                    sequence_number=sequence_number,
                    reason=reason,
                    is_final=is_final,
                    snapshot_bytes=len(audio_bytes),
                    status=AnalysisStatus.UNAVAILABLE,
                    total_ms=(time.perf_counter() - total_start) * 1000,
                    api_request_count=session.api_request_count,
                )
                return self.session_manager.apply_analysis_result(
                    session, result, len(audio_bytes), recording_duration_seconds
                )

            # Step 1: Audio Transcription + Translation (strictly without demo fallback)
            t_trans_start = time.perf_counter()
            try:
                bhashini = BhashiniService(self.settings)
                translation = await bhashini.translate_audio(
                    audio_bytes=audio_bytes,
                    audio_format=content_type or f"audio/{detected_fmt}",
                    allow_demo_fallback=False,
                )
            except Exception as exc:
                logger.warning("Live audio translation failed for session %s: %s", session.session_id, exc)
                result = self._unavailable_response(
                    session_id=session.session_id,
                    sequence_number=sequence_number,
                    reason=f"Analysis unavailable: speech translation failed ({exc}).",
                    is_final=is_final,
                    snapshot_bytes=len(audio_bytes),
                    status=AnalysisStatus.UNAVAILABLE,
                    total_ms=(time.perf_counter() - total_start) * 1000,
                    api_request_count=session.api_request_count,
                )
                return self.session_manager.apply_analysis_result(
                    session, result, len(audio_bytes), recording_duration_seconds
                )
            trans_ms = (time.perf_counter() - t_trans_start) * 1000

            combined_transcript = translation.translated_text.strip()
            if translation.source_text.strip():
                combined_for_llm = (
                    f"[Original Haryanvi/Hindi Transcript]\n{translation.source_text.strip()}\n\n"
                    f"[English Translation]\n{combined_transcript}"
                )
            else:
                combined_for_llm = combined_transcript

            # Step 2: Live Fraud Analysis using live_fraud_prompt.txt
            t_llm_start = time.perf_counter()
            try:
                llm = LLMService(self.settings, allow_demo_fallback=False)
                context_block = self._build_prior_context_block(
                    session=session,
                    sequence_number=sequence_number,
                    recording_duration_seconds=recording_duration_seconds,
                    is_final=is_final,
                )
                raw_llm = await llm.analyze_raw(
                    transcript=combined_for_llm,
                    prompt_path=self.settings.LIVE_PROMPT_PATH,
                    context_block=context_block,
                )
            except Exception as exc:
                logger.warning("Live LLM analysis failed for session %s: %s", session.session_id, exc)
                result = self._unavailable_response(
                    session_id=session.session_id,
                    sequence_number=sequence_number,
                    reason=f"Analysis unavailable: fraud analysis model failed ({exc}).",
                    is_final=is_final,
                    snapshot_bytes=len(audio_bytes),
                    status=AnalysisStatus.UNAVAILABLE,
                    total_ms=(time.perf_counter() - total_start) * 1000,
                    api_request_count=session.api_request_count,
                )
                # Still retain translated text if translation succeeded
                result = result.model_copy(
                    update={
                        "source_transcript": translation.source_text,
                        "transcript": translation.translated_text,
                    }
                )
                return self.session_manager.apply_analysis_result(
                    session, result, len(audio_bytes), recording_duration_seconds
                )
            llm_ms = (time.perf_counter() - t_llm_start) * 1000
            total_ms = (time.perf_counter() - total_start) * 1000

            # Extract and validate structured fields
            raw_flags = raw_llm.get("flagged_statements", []) or []
            flagged_items: List[FlaggedStatement] = []
            for item in raw_flags:
                if isinstance(item, dict):
                    try:
                        flagged_items.append(FlaggedStatement.model_validate(item))
                    except Exception:
                        continue

            raw_indicators = raw_llm.get("fraud_indicators") or []
            if not isinstance(raw_indicators, list):
                raw_indicators = [str(raw_indicators)]
            fraud_indicators = [str(x).strip() for x in raw_indicators if str(x).strip()]

            suggested_questions = [
                str(q).strip()
                for q in (raw_llm.get("suggested_questions") or [])
                if str(q).strip()
            ]
            missing_info = [
                str(m).strip()
                for m in (raw_llm.get("missing_information") or [])
                if str(m).strip()
            ]
            alt_explanations = [
                str(a).strip()
                for a in (raw_llm.get("alternative_explanations") or [])
                if str(a).strip()
            ]
            limitations = [
                str(l).strip()
                for l in (raw_llm.get("limitations") or [])
                if str(l).strip()
            ]

            live_result = LiveAnalysisResponse.model_validate(
                {
                    "session_id": session.session_id,
                    "sequence_number": sequence_number,
                    "assessment": raw_llm.get("assessment", AssessmentCategory.INCONCLUSIVE),
                    "risk_level": raw_llm.get("risk_level", RiskLevel.UNKNOWN),
                    "source_transcript": translation.source_text,
                    "transcript": translation.translated_text,
                    "summary": str(raw_llm.get("summary") or "").strip()
                    or "Live analysis completed.",
                    "fraud_indicators": fraud_indicators,
                    "newly_detected_indicators": raw_llm.get("newly_detected_indicators") or [],
                    "flagged_statements": flagged_items,
                    "warning": str(raw_llm.get("warning") or "").strip(),
                    "suggested_questions": suggested_questions,
                    "suggested_response": str(raw_llm.get("suggested_response") or "").strip(),
                    "recommended_action": str(raw_llm.get("recommended_action") or "").strip(),
                    "missing_information": missing_info,
                    "alternative_explanations": alt_explanations,
                    "limitations": limitations,
                    "new_warning": bool(raw_llm.get("new_warning", False)),
                    "analysis_status": AnalysisStatus.SUCCESS,
                    "is_final": is_final,
                    "is_test_mode": False,
                    "metrics": LivePerformanceMetrics(
                        translation_latency_ms=round(trans_ms, 2),
                        analysis_latency_ms=round(llm_ms, 2),
                        total_processing_ms=round(total_ms, 2),
                        snapshot_bytes=len(audio_bytes),
                        api_request_count=session.api_request_count,
                    ),
                }
            )

            return self.session_manager.apply_analysis_result(
                session, live_result, len(audio_bytes), recording_duration_seconds
            )

    async def diagnostic_check(
        self,
        audio_bytes: bytes,
        content_type: str,
        filename: str,
    ) -> DiagnosticCheckResponse:
        """Verify snapshot format and optionally test live AI pipeline acceptance."""
        valid, fmt, err = inspect_audio_container(audio_bytes, content_type, filename)
        ai_ready = self.is_live_ai_available()
        if not valid:
            return DiagnosticCheckResponse(
                supported=False,
                format_detected=fmt,
                size_bytes=len(audio_bytes),
                ai_pipeline_available=ai_ready,
                error=err,
            )

        if not ai_ready:
            return DiagnosticCheckResponse(
                supported=True,
                format_detected=fmt,
                size_bytes=len(audio_bytes),
                ai_pipeline_available=False,
                error="Audio format is valid, but live AI credentials/production mode are not active on the backend.",
            )

        try:
            bhashini = BhashiniService(self.settings)
            tr = await bhashini.translate_audio(
                audio_bytes=audio_bytes,
                audio_format=content_type or f"audio/{fmt}",
                allow_demo_fallback=False,
            )
            return DiagnosticCheckResponse(
                supported=True,
                format_detected=fmt,
                size_bytes=len(audio_bytes),
                ai_pipeline_available=True,
                source_preview=tr.source_text,
                translation_preview=tr.translated_text,
            )
        except Exception as exc:
            return DiagnosticCheckResponse(
                supported=True,
                format_detected=fmt,
                size_bytes=len(audio_bytes),
                ai_pipeline_available=False,
                error=f"Audio container is valid ({fmt}), but pipeline rejected or failed processing: {exc}",
            )

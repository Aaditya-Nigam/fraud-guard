from __future__ import annotations

import asyncio
from dataclasses import dataclass, field
from datetime import datetime, timedelta, timezone
from typing import Dict, List, Optional, Tuple
import uuid

from app.models.schemas import (
    AnalysisStatus,
    FlaggedStatement,
    LiveAnalysisResponse,
    LiveSessionEndResponse,
    LiveSessionStatusResponse,
    RiskLevel,
    RiskTimelineEntry,
    SessionStatus,
)

_RISK_ORDER: Dict[RiskLevel, int] = {
    RiskLevel.UNKNOWN: 0,
    RiskLevel.LOW: 1,
    RiskLevel.MEDIUM: 2,
    RiskLevel.HIGH: 3,
}


@dataclass
class LiveCallSession:
    session_id: str
    call_direction: str = "UNKNOWN"
    consent_obtained: bool = False
    started_at: datetime = field(default_factory=lambda: datetime.now(timezone.utc))
    ended_at: Optional[datetime] = None
    last_analysis_at: Optional[datetime] = None
    last_processed_sequence: int = 0
    latest_queued_sequence: int = 0
    current_source_transcript: str = ""
    current_transcript: str = ""
    previous_transcript: str = ""
    current_risk_level: RiskLevel = RiskLevel.UNKNOWN
    current_summary: str = ""
    detected_fraud_indicators: List[str] = field(default_factory=list)
    displayed_warnings: List[str] = field(default_factory=list)
    suggested_questions: List[str] = field(default_factory=list)
    suggested_response: str = ""
    recommended_action: str = ""
    flagged_statements: List[FlaggedStatement] = field(default_factory=list)
    analysis_history: List[RiskTimelineEntry] = field(default_factory=list)
    status: SessionStatus = SessionStatus.ACTIVE
    analysis_interval_seconds: int = 10
    total_audio_bytes_received: int = 0
    api_request_count: int = 0
    is_test_mode: bool = False
    ttl_seconds: int = 3600
    last_activity_at: datetime = field(default_factory=lambda: datetime.now(timezone.utc))
    lock: asyncio.Lock = field(default_factory=asyncio.Lock, repr=False)

    @property
    def expires_at(self) -> datetime:
        return self.last_activity_at + timedelta(seconds=self.ttl_seconds)

    def touch(self) -> None:
        self.last_activity_at = datetime.now(timezone.utc)

    def to_status_response(self) -> LiveSessionStatusResponse:
        return LiveSessionStatusResponse(
            session_id=self.session_id,
            status=self.status,
            call_direction=self.call_direction,
            started_at=self.started_at,
            ended_at=self.ended_at,
            last_analysis_at=self.last_analysis_at,
            last_sequence_number=self.last_processed_sequence,
            current_source_transcript=self.current_source_transcript,
            current_transcript=self.current_transcript,
            previous_transcript=self.previous_transcript,
            current_risk_level=self.current_risk_level,
            detected_fraud_indicators=list(self.detected_fraud_indicators),
            displayed_warnings=list(self.displayed_warnings),
            suggested_questions=list(self.suggested_questions),
            suggested_response=self.suggested_response,
            recommended_action=self.recommended_action,
            flagged_statements=list(self.flagged_statements),
            analysis_history=list(self.analysis_history),
            total_audio_bytes_received=self.total_audio_bytes_received,
            api_request_count=self.api_request_count,
            is_test_mode=self.is_test_mode,
        )


class SessionManager:
    """In-memory isolated call session store with expiration and concurrency controls."""

    def __init__(self, default_ttl_seconds: int = 3600) -> None:
        self._sessions: Dict[str, LiveCallSession] = {}
        self._default_ttl_seconds = max(60, default_ttl_seconds)
        self._registry_lock = asyncio.Lock()

    async def cleanup_expired_sessions(self) -> int:
        """Remove expired or abandoned sessions according to the retention policy."""
        now = datetime.now(timezone.utc)
        async with self._registry_lock:
            expired_ids = [
                sid
                for sid, sess in self._sessions.items()
                if sess.expires_at < now
            ]
            for sid in expired_ids:
                del self._sessions[sid]
            return len(expired_ids)

    async def create_session(
        self,
        session_id: Optional[str] = None,
        call_direction: str = "UNKNOWN",
        consent_obtained: bool = False,
        started_at: Optional[datetime] = None,
        analysis_interval_seconds: int = 10,
        is_test_mode: bool = False,
        ttl_seconds: Optional[int] = None,
    ) -> LiveCallSession:
        await self.cleanup_expired_sessions()
        sid = (session_id or "").strip() or str(uuid.uuid4())
        async with self._registry_lock:
            if sid in self._sessions:
                existing = self._sessions[sid]
                existing.touch()
                return existing

            session = LiveCallSession(
                session_id=sid,
                call_direction=call_direction,
                consent_obtained=consent_obtained,
                started_at=started_at or datetime.now(timezone.utc),
                analysis_interval_seconds=analysis_interval_seconds,
                is_test_mode=is_test_mode,
                ttl_seconds=ttl_seconds or self._default_ttl_seconds,
            )
            self._sessions[sid] = session
            return session

    async def get_session(self, session_id: str) -> Optional[LiveCallSession]:
        await self.cleanup_expired_sessions()
        async with self._registry_lock:
            return self._sessions.get(session_id)

    def is_stale_sequence(self, session: LiveCallSession, sequence_number: int, is_final: bool) -> bool:
        """Check whether an incoming sequence is older than already processed or queued work."""
        if sequence_number < session.last_processed_sequence:
            return True
        if sequence_number == session.last_processed_sequence and not is_final:
            return True
        if sequence_number < session.latest_queued_sequence:
            return True
        return False

    def register_incoming_sequence(self, session: LiveCallSession, sequence_number: int) -> None:
        if sequence_number > session.latest_queued_sequence:
            session.latest_queued_sequence = sequence_number
        session.api_request_count += 1
        session.touch()

    def should_emit_new_warning(
        self,
        session: LiveCallSession,
        new_risk: RiskLevel,
        new_indicators: List[str],
        warning_text: str,
        llm_suggested_new_warning: Optional[bool] = None,
    ) -> Tuple[bool, List[str]]:
        """
        Determine whether a notification-worthy new warning occurred and which indicators are new.
        Suppresses duplicate warnings for unchanged MEDIUM/HIGH states.
        """
        normalized_prev = {ind.strip().lower() for ind in session.detected_fraud_indicators if ind.strip()}
        newly_detected = [
            ind.strip()
            for ind in new_indicators
            if ind.strip() and ind.strip().lower() not in normalized_prev
        ]

        if new_risk not in (RiskLevel.MEDIUM, RiskLevel.HIGH):
            return False, newly_detected

        risk_escalated = _RISK_ORDER[new_risk] > _RISK_ORDER[session.current_risk_level]
        clean_warning = warning_text.strip()
        warning_seen = any(
            w.strip().lower() == clean_warning.lower()
            for w in session.displayed_warnings
            if clean_warning
        )

        if risk_escalated:
            return True, newly_detected

        if newly_detected and not warning_seen:
            return True, newly_detected

        if clean_warning and not warning_seen and llm_suggested_new_warning is True:
            return True, newly_detected

        return False, newly_detected

    def apply_analysis_result(
        self,
        session: LiveCallSession,
        result: LiveAnalysisResponse,
        snapshot_bytes: int,
        recording_duration_seconds: Optional[float],
    ) -> LiveAnalysisResponse:
        """
        Commit a validated analysis result into the session state.
        Replaces the cumulative transcript instead of appending duplicate segments.
        Rejects out-of-order commits.
        """
        if result.sequence_number < session.last_processed_sequence:
            return result.model_copy(
                update={
                    "analysis_status": AnalysisStatus.SKIPPED_STALE,
                    "new_warning": False,
                    "error_detail": "Discarded out-of-order snapshot result.",
                }
            )

        session.total_audio_bytes_received += max(0, snapshot_bytes)
        session.last_analysis_at = datetime.now(timezone.utc)
        session.touch()

        if result.analysis_status != AnalysisStatus.SUCCESS:
            # Record failed/unavailable attempt in timeline without erasing prior valid state
            session.analysis_history.append(
                RiskTimelineEntry(
                    sequence_number=result.sequence_number,
                    timestamp=result.timestamp,
                    recording_duration_seconds=recording_duration_seconds,
                    risk_level=RiskLevel.UNKNOWN,
                    summary=result.summary or "Analysis unavailable",
                    fraud_indicators=[],
                    warning="",
                    new_warning=False,
                    analysis_status=result.analysis_status,
                )
            )
            return result

        # Replace cumulative transcript cleanly
        if result.transcript.strip():
            session.previous_transcript = session.current_transcript
            session.current_transcript = result.transcript.strip()
        if result.source_transcript.strip():
            session.current_source_transcript = result.source_transcript.strip()

        new_warning, newly_detected = self.should_emit_new_warning(
            session=session,
            new_risk=result.risk_level,
            new_indicators=result.fraud_indicators,
            warning_text=result.warning,
            llm_suggested_new_warning=result.new_warning,
        )

        # Merge fraud indicators preserving order without duplicates
        existing_lower = {i.lower() for i in session.detected_fraud_indicators}
        for ind in result.fraud_indicators:
            clean = ind.strip()
            if clean and clean.lower() not in existing_lower:
                session.detected_fraud_indicators.append(clean)
                existing_lower.add(clean.lower())

        if new_warning and result.warning.strip():
            session.displayed_warnings.append(result.warning.strip())

        session.last_processed_sequence = result.sequence_number
        session.current_risk_level = result.risk_level
        session.current_summary = result.summary
        session.flagged_statements = list(result.flagged_statements)
        if result.suggested_questions:
            session.suggested_questions = list(result.suggested_questions)
        if result.suggested_response:
            session.suggested_response = result.suggested_response
        if result.recommended_action:
            session.recommended_action = result.recommended_action

        updated_result = result.model_copy(
            update={
                "newly_detected_indicators": newly_detected,
                "new_warning": new_warning,
            }
        )

        session.analysis_history.append(
            RiskTimelineEntry(
                sequence_number=updated_result.sequence_number,
                timestamp=updated_result.timestamp,
                recording_duration_seconds=recording_duration_seconds,
                risk_level=updated_result.risk_level,
                summary=updated_result.summary,
                fraud_indicators=list(updated_result.fraud_indicators),
                warning=updated_result.warning,
                new_warning=new_warning,
                analysis_status=AnalysisStatus.SUCCESS,
            )
        )

        return updated_result

    async def end_session(
        self,
        session_id: str,
        reason: str = "call_disconnected",
        consent_withdrawn: bool = False,
        delete_immediately: bool = False,
    ) -> Optional[LiveSessionEndResponse]:
        async with self._registry_lock:
            session = self._sessions.get(session_id)
            if session is None:
                return None

            now = datetime.now(timezone.utc)
            session.ended_at = now
            session.status = (
                SessionStatus.CONSENT_WITHDRAWN if consent_withdrawn else SessionStatus.ENDED
            )
            session.touch()

            precautions = []
            if session.recommended_action:
                precautions.append(session.recommended_action)
            if session.suggested_response:
                precautions.append(f"Suggested response: {session.suggested_response}")
            if not precautions:
                if session.current_risk_level == RiskLevel.HIGH:
                    precautions.append(
                        "Do not share OTPs, PINs, or UPI approvals. Verify directly via official bank numbers."
                    )
                elif session.current_risk_level == RiskLevel.MEDIUM:
                    precautions.append(
                        "Treat urgent claims cautiously and independently verify the caller's identity."
                    )
                else:
                    precautions.append(
                        "Continue following standard safety practices for unsolicited calls."
                    )

            response = LiveSessionEndResponse(
                session_id=session.session_id,
                status=session.status,
                ended_at=now,
                final_risk_level=session.current_risk_level,
                summary=session.current_summary or "Call monitoring ended.",
                flagged_statements=list(session.flagged_statements),
                fraud_indicators=list(session.detected_fraud_indicators),
                risk_timeline=list(session.analysis_history),
                recommended_precautions=precautions,
                total_snapshots_processed=len(
                    [h for h in session.analysis_history if h.analysis_status == AnalysisStatus.SUCCESS]
                ),
                message=(
                    "Consent withdrawn; session ended and sensitive transcripts cleared."
                    if consent_withdrawn
                    else f"Session ended ({reason})."
                ),
            )

            if consent_withdrawn or delete_immediately:
                session.current_source_transcript = ""
                session.current_transcript = ""
                session.previous_transcript = ""
                session.flagged_statements = []
                if delete_immediately:
                    del self._sessions[session_id]

            return response

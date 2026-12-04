import asyncio
import base64
import json
import logging
import re
from typing import Optional
import httpx

from app.core.config import Settings
from app.models.schemas import TranslationResponse

logger = logging.getLogger(__name__)


class BhashiniService:
    def __init__(self, settings: Settings) -> None:
        self.settings = settings

    def _normalize_audio_format(self, audio_format: str) -> str:
        """Extract a clean format identifier acceptable by Bhashini."""
        cleaned = audio_format.lower().strip()
        if "/" in cleaned:
            cleaned = cleaned.split("/")[-1]
        if cleaned in ("x-wav", "wave"):
            return "wav"
        if cleaned in ("mpeg", "mp3"):
            return "mp3"
        if cleaned in ("ogg", "webm", "wav", "flac", "amr", "3gpp", "aac", "m4a", "mp4", "opus"):
            return cleaned
        return "wav"

    def _gemini_mime_type(self, audio_format: str) -> str:
        """Map audio format string to a valid MIME type accepted by Gemini inlineData."""
        fmt = (audio_format or "").lower().strip()
        if "webm" in fmt:
            return "audio/webm"
        if "mp3" in fmt or "mpeg" in fmt:
            return "audio/mp3"
        if "ogg" in fmt or "opus" in fmt:
            return "audio/ogg"
        if "m4a" in fmt:
            return "audio/m4a"
        if "mp4" in fmt:
            return "audio/mp4"
        if "aac" in fmt:
            return "audio/aac"
        if "flac" in fmt:
            return "audio/flac"
        if "amr-wb" in fmt:
            return "audio/amr-wb"
        if "amr" in fmt:
            return "audio/amr"
        if "3gpp" in fmt or "3gp" in fmt:
            return "audio/3gpp"
        return "audio/wav"

    async def _translate_with_gemini(
        self, audio_bytes: bytes, audio_format: str
    ) -> TranslationResponse:
        """
        Use Google Gemini's multimodal audio understanding to transcribe Haryanvi/Hindi
        speech and translate it into English.
        """
        api_key = self.settings.GEMINI_API_KEY.strip() or self.settings.LLM_API_KEY.strip()
        if not api_key:
            raise RuntimeError("Gemini API key is not configured for audio translation.")

        model = self.settings.LLM_MODEL.strip() or "gemini-3.5-flash"
        base_url = (
            self.settings.LLM_API_BASE_URL.strip()
            or "https://generativelanguage.googleapis.com/v1beta"
        ).rstrip("/")
        endpoint = f"{base_url}/models/{model}:generateContent"
        headers = {
            "x-goog-api-key": api_key,
            "Content-Type": "application/json",
        }

        mime = self._gemini_mime_type(audio_format)
        audio_b64 = base64.b64encode(audio_bytes).decode("utf-8")

        prompt = (
            "You are an expert speech recognition and translation engine specializing in "
            "Indian languages and dialects, particularly Haryanvi, Bagri, Hindi, and English.\n\n"
            "Listen to this audio recording carefully:\n"
            "1. Transcribe the exact words spoken in their original language (in Devanagari script for Haryanvi/Hindi).\n"
            "2. Translate the speech into fluent, accurate English preserving the speaker's original meaning.\n"
            "3. If the audio is silent or unintelligible noise, state that in both fields.\n\n"
            "Respond ONLY with a valid JSON object matching this schema without markdown code blocks:\n"
            "{\n"
            '  "source_text": "Original transcript in Devanagari script or original language",\n'
            '  "translated_text": "Accurate English translation"\n'
            "}"
        )

        payload = {
            "contents": [
                {
                    "parts": [
                        {"text": prompt},
                        {"inlineData": {"mimeType": mime, "data": audio_b64}},
                    ]
                }
            ]
        }

        timeout = httpx.Timeout(float(self.settings.REQUEST_TIMEOUT_SECONDS))
        max_retries = 2
        async with httpx.AsyncClient(timeout=timeout) as client:
            resp = None
            for attempt in range(max_retries + 1):
                try:
                    resp = await client.post(endpoint, json=payload, headers=headers)
                    if resp.status_code in (429, 500, 502, 503) and attempt < max_retries:
                        backoff = 1.0 * (2**attempt)
                        logger.warning(
                            "Gemini audio API returned %s for model '%s', retrying in %.1fs...",
                            resp.status_code,
                            model,
                            backoff,
                        )
                        await asyncio.sleep(backoff)
                        continue
                    resp.raise_for_status()
                    break
                except httpx.HTTPStatusError as exc:
                    err_msg = ""
                    try:
                        err_msg = exc.response.json().get("error", {}).get("message", "")
                    except Exception:
                        pass
                    detail = f": {err_msg}" if err_msg else ""
                    raise RuntimeError(
                        f"Gemini audio API returned HTTP {exc.response.status_code} for model '{model}'{detail}"
                    ) from exc
                except httpx.RequestError as exc:
                    if attempt < max_retries:
                        await asyncio.sleep(1.0 * (2**attempt))
                        continue
                    raise RuntimeError(f"Gemini audio network error: {exc.__class__.__name__}") from exc
            assert resp is not None
            data = resp.json()

            candidates = data.get("candidates", [])
            if not candidates:
                raise ValueError("Gemini returned empty candidate response for audio.")

            parts = candidates[0].get("content", {}).get("parts", [])
            raw_text = ""
            for part in parts:
                if "text" in part and not part.get("thought", False):
                    raw_text = part["text"]
                    break
            if not raw_text and parts and "text" in parts[-1]:
                raw_text = parts[-1]["text"]

            cleaned = raw_text.strip()
            if cleaned.startswith("```"):
                cleaned = re.sub(r"^```(?:json)?\s*", "", cleaned)
                cleaned = re.sub(r"\s*```$", "", cleaned)

            src = ""
            trans = ""
            try:
                parsed = json.loads(cleaned)
                src = parsed.get("source_text", "").strip()
                trans = parsed.get("translated_text", "").strip()
            except Exception:
                src = cleaned
                trans = cleaned

            if not trans:
                trans = src or "Audio received but no intelligible speech detected."

            return TranslationResponse(
                source_text=src or "ध्वनि प्राप्त हुई।",
                translated_text=trans,
                is_demo=False,
                confidence=0.95,
            )

    async def translate_audio(
        self,
        audio_bytes: bytes,
        audio_format: str = "audio/wav",
        allow_demo_fallback: bool = True,
    ) -> TranslationResponse:
        """
        Translate audio bytes from Haryanvi/Hindi to English.
        Priority:
        1. Bhashini official API if credentials are provided.
        2. Google Gemini multimodal audio translation if Gemini key is available.
        3. Deterministic realistic demo translation fallback (only when allow_demo_fallback=True).
        """
        # 1. Official Bhashini pipeline if credentials are configured
        if self.settings.bhashini_configured and not self.settings.is_demo_mode:
            return await self._translate_with_bhashini(audio_bytes, audio_format)

        # 2. Google Gemini multimodal speech translation
        gemini_key = self.settings.GEMINI_API_KEY.strip() or self.settings.LLM_API_KEY.strip()
        if gemini_key and (not self.settings.is_demo_mode or not allow_demo_fallback):
            try:
                logger.info("Using Google Gemini for multimodal audio translation...")
                return await self._translate_with_gemini(audio_bytes, audio_format)
            except Exception as exc:
                if not allow_demo_fallback:
                    raise RuntimeError(f"Live audio translation unavailable: {exc}") from exc
                logger.warning(
                    "Gemini audio translation encountered an error (%s); falling back to demo sample.",
                    exc,
                )
        elif gemini_key and allow_demo_fallback:
            try:
                logger.info("Using Google Gemini for multimodal audio translation...")
                return await self._translate_with_gemini(audio_bytes, audio_format)
            except Exception as exc:
                logger.warning(
                    "Gemini audio translation encountered an error (%s); falling back to demo sample.",
                    exc,
                )

        if not allow_demo_fallback:
            raise RuntimeError(
                "Live audio translation unavailable: no active Bhashini or Gemini credentials configured."
            )

        # 3. Deterministic realistic demo sample (offline demo mode only)
        return TranslationResponse(
            source_text=(
                "म्हारे गाम मं एक आदमी आया था, बोल्या कि थारा बैंक अकाउंट बंद हो ज्यागा। "
                "उसनं कह्या कि OTP बता दे तो अकाउंट चालू रहवेगा। "
                "मन्नै OTP बता दिया पर फेर पैसे कट गे।"
            ),
            translated_text=(
                "A man came to our village and said that my bank account would be closed. "
                "He said if I tell him the OTP, the account will remain active. "
                "I told him the OTP but then money was deducted from my account."
            ),
            is_demo=True,
            confidence=0.96,
        )

    async def _translate_with_bhashini(
        self, audio_bytes: bytes, audio_format: str
    ) -> TranslationResponse:

        clean_format = self._normalize_audio_format(audio_format)
        audio_b64 = base64.b64encode(audio_bytes).decode("utf-8")

        config_headers = {
            "userID": self.settings.BHASHINI_USER_ID,
            "ulcaApiKey": self.settings.BHASHINI_API_KEY,
            "Content-Type": "application/json",
        }

        config_payload = {
            "pipelineTasks": [
                {
                    "taskType": "asr",
                    "config": {
                        "language": {
                            "sourceLanguage": self.settings.BHASHINI_SOURCE_LANGUAGE
                        }
                    },
                },
                {
                    "taskType": "translation",
                    "config": {
                        "language": {
                            "sourceLanguage": self.settings.BHASHINI_SOURCE_LANGUAGE,
                            "targetLanguage": self.settings.BHASHINI_TARGET_LANGUAGE,
                        }
                    },
                },
            ],
            "pipelineRequestConfig": {
                "pipelineId": self.settings.BHASHINI_PIPELINE_ID
            },
        }

        timeout = httpx.Timeout(float(self.settings.REQUEST_TIMEOUT_SECONDS))

        try:
            async with httpx.AsyncClient(timeout=timeout) as client:
                # Step 1: Request Pipeline Configuration
                config_resp = await client.post(
                    self.settings.BHASHINI_API_BASE_URL,
                    json=config_payload,
                    headers=config_headers,
                )
                if config_resp.status_code in (401, 403):
                    raise RuntimeError("Bhashini authentication failed: invalid credentials.")
                config_resp.raise_for_status()

                config_data = config_resp.json()

                # Step 2: Extract endpoints & credentials
                inference_endpoint = config_data.get("pipelineInferenceAPIEndPoint", {})
                callback_url = inference_endpoint.get("callbackUrl")
                if not callback_url:
                    raise RuntimeError("Malformed response from Bhashini: missing callback URL.")

                api_key_info = inference_endpoint.get("inferenceApiKey", {})
                api_key_name = api_key_info.get("name", "Authorization")
                api_key_value = api_key_info.get("value", "")

                # Discover service IDs
                asr_service_id = ""
                translation_service_id = ""
                for task in config_data.get("pipelineResponseConfig", []):
                    task_type = task.get("taskType")
                    task_configs = task.get("config", [])
                    if task_configs:
                        svc_id = task_configs[0].get("serviceId", "")
                        if task_type == "asr":
                            asr_service_id = svc_id
                        elif task_type == "translation":
                            translation_service_id = svc_id

                # Step 3: Call Pipeline Inference
                inference_headers = {"Content-Type": "application/json"}
                if api_key_value:
                    inference_headers[api_key_name] = api_key_value

                inference_payload = {
                    "pipelineTasks": [
                        {
                            "taskType": "asr",
                            "config": {
                                "language": {
                                    "sourceLanguage": self.settings.BHASHINI_SOURCE_LANGUAGE
                                },
                                "serviceId": asr_service_id,
                                "audioFormat": clean_format,
                            },
                        },
                        {
                            "taskType": "translation",
                            "config": {
                                "language": {
                                    "sourceLanguage": self.settings.BHASHINI_SOURCE_LANGUAGE,
                                    "targetLanguage": self.settings.BHASHINI_TARGET_LANGUAGE,
                                },
                                "serviceId": translation_service_id,
                            },
                        },
                    ],
                    "inputData": {
                        "audio": [
                            {
                                "audioContent": audio_b64,
                            }
                        ]
                    },
                }

                infer_resp = await client.post(
                    callback_url,
                    json=inference_payload,
                    headers=inference_headers,
                )
                if infer_resp.status_code in (401, 403):
                    raise RuntimeError("Bhashini pipeline authentication failed on inference endpoint.")
                infer_resp.raise_for_status()

                infer_data = infer_resp.json()

                # Step 4: Parse Results
                source_text = ""
                translated_text = ""
                for task_result in infer_data.get("pipelineResponse", []):
                    ttype = task_result.get("taskType")
                    outputs = task_result.get("output", [])
                    if not outputs:
                        continue
                    if ttype == "asr":
                        source_text = outputs[0].get("source", "")
                    elif ttype == "translation":
                        translated_text = outputs[0].get("target", "")

                if not translated_text:
                    raise RuntimeError(
                        "Bhashini pipeline completed without producing translated text."
                    )

                return TranslationResponse(
                    source_text=source_text,
                    translated_text=translated_text,
                    is_demo=False,
                    confidence=1.0,
                )

        except httpx.TimeoutException:
            logger.error("Bhashini request timed out")
            raise RuntimeError("Bhashini service request timed out.")
        except httpx.HTTPStatusError as exc:
            status = exc.response.status_code
            logger.error("Bhashini HTTP error: %s", status)
            if status in (401, 403):
                raise RuntimeError("Bhashini authentication failed: invalid credentials.")
            elif status == 413:
                raise RuntimeError("Audio file too large for Bhashini pipeline processing.")
            elif status >= 500:
                raise RuntimeError("Bhashini upstream service unavailable.")
            raise RuntimeError(f"Bhashini request failed with HTTP status {status}.")
        except httpx.RequestError as exc:
            logger.error("Bhashini network error: %s", exc.__class__.__name__)
            raise RuntimeError("Network error communicating with Bhashini service.")

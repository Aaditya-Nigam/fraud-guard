from datetime import datetime, timezone
import logging
from typing import Optional, Union
from fastapi import APIRouter, Depends, File, HTTPException, UploadFile, status
from fastapi.responses import JSONResponse

from app.core.config import Settings, get_settings
from app.models.schemas import (
    AnalysisRequest,
    AnalysisResponse,
    ConfigStatusResponse,
    ErrorResponse,
    HealthResponse,
    ProcessResponse,
    TranslationResponse,
)
from app.services.bhashini_service import BhashiniService
from app.services.llm_service import LLMService

logger = logging.getLogger(__name__)

router = APIRouter(prefix="/api", tags=["fraud-analyzer"])


def _resolve_valid_audio_type(file: UploadFile, settings: Settings) -> Optional[str]:
    """
    Validate that the uploaded file is a valid audio format.
    Strips parameters from content-type (e.g. 'audio/webm;codecs=opus' -> 'audio/webm')
    and provides extension fallback for blobs or binary streams.
    """
    raw_ct = (file.content_type or "").lower().strip()
    base_ct = raw_ct.split(";")[0].strip()

    if base_ct in settings.ALLOWED_AUDIO_TYPES:
        return base_ct

    filename = (file.filename or "").lower().strip()
    for ext in settings.ALLOWED_AUDIO_EXTENSIONS:
        if filename.endswith(ext):
            ext_name = ext.lstrip(".")
            return "audio/mpeg" if ext_name == "mp3" else f"audio/{ext_name}"

    return None


@router.get("/health", response_model=HealthResponse)
async def health(settings: Settings = Depends(get_settings)) -> HealthResponse:
    """Return system health status and current execution mode."""
    return HealthResponse(
        status="ok",
        mode=settings.APP_MODE,
        timestamp=datetime.now(timezone.utc),
    )


@router.get("/config/status", response_model=ConfigStatusResponse)
async def config_status(settings: Settings = Depends(get_settings)) -> ConfigStatusResponse:
    """Return backend configuration status without exposing sensitive credentials."""
    return ConfigStatusResponse(
        app_mode=settings.APP_MODE,
        bhashini_configured=settings.bhashini_configured,
        llm_configured=settings.llm_configured,
        llm_provider=settings.LLM_PROVIDER,
        prompt_configured=settings.prompt_configured,
        source_language=settings.BHASHINI_SOURCE_LANGUAGE,
        target_language=settings.BHASHINI_TARGET_LANGUAGE,
    )


@router.post(
    "/audio/translate",
    response_model=TranslationResponse,
    responses={
        400: {"model": ErrorResponse},
        413: {"model": ErrorResponse},
        415: {"model": ErrorResponse},
        500: {"model": ErrorResponse},
        503: {"model": ErrorResponse},
    },
)
async def translate_audio_endpoint(
    file: UploadFile = File(...),
    settings: Settings = Depends(get_settings),
) -> Union[TranslationResponse, JSONResponse]:
    """Upload an audio file to transcribe and translate Haryanvi/Hindi speech to English."""
    if not file or not file.filename:
        return JSONResponse(
            status_code=status.HTTP_400_BAD_REQUEST,
            content=ErrorResponse(
                detail="No file provided in the upload request.",
                error_code="MISSING_FILE",
            ).model_dump(),
        )

    resolved_content_type = _resolve_valid_audio_type(file, settings)
    if not resolved_content_type:
        raw_ct = (file.content_type or "").lower().strip()
        return JSONResponse(
            status_code=status.HTTP_415_UNSUPPORTED_MEDIA_TYPE,
            content=ErrorResponse(
                detail=f"Content type '{raw_ct}' is not supported. Allowed types: {settings.ALLOWED_AUDIO_TYPES}",
                error_code="UNSUPPORTED_MEDIA_TYPE",
            ).model_dump(),
        )

    content_type = resolved_content_type

    content = await file.read()
    if len(content) == 0:
        return JSONResponse(
            status_code=status.HTTP_400_BAD_REQUEST,
            content=ErrorResponse(
                detail="Uploaded audio file is empty (0 bytes).",
                error_code="EMPTY_FILE",
            ).model_dump(),
        )

    max_bytes = settings.MAX_AUDIO_SIZE_MB * 1024 * 1024
    if len(content) > max_bytes:
        return JSONResponse(
            status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
            content=ErrorResponse(
                detail=f"Audio file size ({len(content)} bytes) exceeds configured limit of {settings.MAX_AUDIO_SIZE_MB}MB.",
                error_code="FILE_TOO_LARGE",
            ).model_dump(),
        )

    try:
        service = BhashiniService(settings)
        return await service.translate_audio(content, content_type)
    except RuntimeError as exc:
        logger.error("Bhashini translation service error: %s", exc)
        return JSONResponse(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            content=ErrorResponse(detail=str(exc), error_code="TRANSLATION_FAILED").model_dump(),
        )
    except Exception as exc:
        logger.error("Unexpected translation error: %s", exc)
        return JSONResponse(
            status_code=status.HTTP_500_INTERNAL_SERVER_ERROR,
            content=ErrorResponse(
                detail="An internal error occurred during audio translation.",
                error_code="INTERNAL_ERROR",
            ).model_dump(),
        )


@router.post(
    "/analyze",
    response_model=AnalysisResponse,
    responses={
        400: {"model": ErrorResponse},
        422: {"model": ErrorResponse},
        500: {"model": ErrorResponse},
        503: {"model": ErrorResponse},
    },
)
async def analyze_endpoint(
    request: AnalysisRequest,
    settings: Settings = Depends(get_settings),
) -> Union[AnalysisResponse, JSONResponse]:
    """Analyze a translated or edited transcript for fraud indicators."""
    try:
        service = LLMService(settings)
        return await service.analyze(request.transcript, request.is_edited)
    except RuntimeError as exc:
        logger.error("LLM analysis service error: %s", exc)
        return JSONResponse(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            content=ErrorResponse(detail=str(exc), error_code="ANALYSIS_FAILED").model_dump(),
        )
    except Exception as exc:
        logger.error("Unexpected analysis error: %s", exc)
        return JSONResponse(
            status_code=status.HTTP_500_INTERNAL_SERVER_ERROR,
            content=ErrorResponse(
                detail="An unexpected error occurred during transcript analysis.",
                error_code="INTERNAL_ERROR",
            ).model_dump(),
        )


@router.post(
    "/process",
    response_model=ProcessResponse,
    responses={
        400: {"model": ProcessResponse},
        413: {"model": ProcessResponse},
        415: {"model": ProcessResponse},
    },
)
async def process_endpoint(
    file: UploadFile = File(...),
    settings: Settings = Depends(get_settings),
) -> Union[ProcessResponse, JSONResponse]:
    """
    End-to-end pipeline:
    1. Receive and validate audio
    2. Transcribe and translate with Bhashini
    3. Analyze translated transcript for fraud risk indicators
    """
    stages = {
        "audio_received": "pending",
        "translation": "pending",
        "analysis": "pending",
    }

    if not file or not file.filename:
        stages["audio_received"] = "failed"
        return JSONResponse(
            status_code=status.HTTP_400_BAD_REQUEST,
            content=ProcessResponse(
                stages=stages,
                error="No file provided in the upload request.",
            ).model_dump(),
        )

    resolved_content_type = _resolve_valid_audio_type(file, settings)
    if not resolved_content_type:
        stages["audio_received"] = "failed"
        raw_ct = (file.content_type or "").lower().strip()
        return JSONResponse(
            status_code=status.HTTP_415_UNSUPPORTED_MEDIA_TYPE,
            content=ProcessResponse(
                stages=stages,
                error=f"Content type '{raw_ct}' is not supported. Allowed formats: WAV, MP3, WebM, OGG, M4A, AAC, FLAC.",
            ).model_dump(),
        )

    content_type = resolved_content_type

    content = await file.read()
    if len(content) == 0:
        stages["audio_received"] = "failed"
        return JSONResponse(
            status_code=status.HTTP_400_BAD_REQUEST,
            content=ProcessResponse(
                stages=stages,
                error="Uploaded audio file is empty (0 bytes).",
            ).model_dump(),
        )

    max_bytes = settings.MAX_AUDIO_SIZE_MB * 1024 * 1024
    if len(content) > max_bytes:
        stages["audio_received"] = "failed"
        return JSONResponse(
            status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
            content=ProcessResponse(
                stages=stages,
                error=f"Audio file size exceeds limit of {settings.MAX_AUDIO_SIZE_MB}MB.",
            ).model_dump(),
        )

    stages["audio_received"] = "completed"
    stages["translation"] = "processing"

    # Step 2: Translation
    try:
        bhashini = BhashiniService(settings)
        translation_result = await bhashini.translate_audio(content, content_type)
        stages["translation"] = "completed"
    except Exception as exc:
        logger.error("Process pipeline translation failure: %s", exc)
        stages["translation"] = "failed"
        return ProcessResponse(
            translation=None,
            analysis=None,
            stages=stages,
            error=f"Translation failed: {str(exc)}",
        )

    # Step 3: Analysis
    stages["analysis"] = "processing"
    try:
        llm = LLMService(settings)
        analysis_result = await llm.analyze(translation_result.translated_text)
        stages["analysis"] = "completed"
        return ProcessResponse(
            translation=translation_result,
            analysis=analysis_result,
            stages=stages,
            error=None,
        )
    except Exception as exc:
        logger.error("Process pipeline analysis failure: %s", exc)
        stages["analysis"] = "failed"
        return ProcessResponse(
            translation=translation_result,
            analysis=None,
            stages=stages,
            error=f"Analysis failed: {str(exc)}",
        )

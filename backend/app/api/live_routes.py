from __future__ import annotations

from collections import defaultdict, deque
from datetime import datetime, timezone
import logging
import secrets
import time
from typing import Deque, Dict, Optional, Union

from fastapi import APIRouter, Depends, File, Form, Header, HTTPException, Request, UploadFile, status
from fastapi.responses import JSONResponse

from app.api.routes import _resolve_valid_audio_type
from app.core.config import Settings, get_settings
from app.models.schemas import (
    DiagnosticCheckResponse,
    ErrorResponse,
    LiveAnalysisResponse,
    LiveSessionEndRequest,
    LiveSessionEndResponse,
    LiveSessionStartRequest,
    LiveSessionStartResponse,
    LiveSessionStatusResponse,
)
from app.services.live_analysis_service import LiveAnalysisService
from app.services.session_manager import SessionManager

logger = logging.getLogger(__name__)

live_router = APIRouter(prefix="/api/live", tags=["live-call-monitoring"])

_session_manager: Optional[SessionManager] = None
_rate_buckets: Dict[str, Deque[float]] = defaultdict(deque)


def get_session_manager(settings: Settings = Depends(get_settings)) -> SessionManager:
    global _session_manager
    if _session_manager is None:
        _session_manager = SessionManager(default_ttl_seconds=settings.LIVE_SESSION_TTL_SECONDS)
    return _session_manager


def reset_live_state() -> None:
    """Helper for tests to reset in-memory session and rate-limit state."""
    global _session_manager
    _session_manager = None
    _rate_buckets.clear()


def verify_live_auth(
    authorization: Optional[str] = Header(default=None),
    x_api_key: Optional[str] = Header(default=None),
    settings: Settings = Depends(get_settings),
) -> None:
    """Enforce Bearer / X-API-Key authentication when LIVE_API_TOKEN is configured."""
    expected = settings.LIVE_API_TOKEN.strip()
    if not expected:
        return

    candidate = ""
    if authorization and authorization.lower().startswith("bearer "):
        candidate = authorization[7:].strip()
    elif x_api_key:
        candidate = x_api_key.strip()

    if not candidate or not secrets.compare_digest(candidate, expected):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid or missing authentication token for live monitoring API.",
        )


def enforce_rate_limit(
    request: Request,
    settings: Settings = Depends(get_settings),
) -> None:
    """Sliding-window 60-second rate limiter per client IP."""
    limit = max(1, settings.LIVE_RATE_LIMIT_PER_MINUTE)
    client_ip = request.client.host if request.client else "unknown"
    now = time.monotonic()
    bucket = _rate_buckets[client_ip]
    cutoff = now - 60.0
    while bucket and bucket[0] < cutoff:
        bucket.popleft()
    if len(bucket) >= limit:
        raise HTTPException(
            status_code=status.HTTP_429_TOO_MANY_REQUESTS,
            detail="Rate limit exceeded for live monitoring requests. Please slow polling interval.",
        )
    bucket.append(now)


@live_router.post(
    "/session/start",
    response_model=LiveSessionStartResponse,
    responses={400: {"model": ErrorResponse}, 401: {"model": ErrorResponse}, 429: {"model": ErrorResponse}},
)
async def start_live_session(
    payload: LiveSessionStartRequest,
    _: None = Depends(verify_live_auth),
    __: None = Depends(enforce_rate_limit),
    settings: Settings = Depends(get_settings),
    session_manager: SessionManager = Depends(get_session_manager),
) -> Union[LiveSessionStartResponse, JSONResponse]:
    """Initialize a live call fraud monitoring session after verifying explicit consent."""
    if not payload.consent_obtained:
        return JSONResponse(
            status_code=status.HTTP_400_BAD_REQUEST,
            content=ErrorResponse(
                detail="Participant consent must be confirmed before starting live call monitoring.",
                error_code="CONSENT_REQUIRED",
            ).model_dump(),
        )

    is_test_allowed = bool(payload.is_test_mode and settings.LIVE_ALLOW_DEV_TEST_MODE)
    if payload.is_test_mode and not settings.LIVE_ALLOW_DEV_TEST_MODE:
        return JSONResponse(
            status_code=status.HTTP_403_FORBIDDEN,
            content=ErrorResponse(
                detail="Synthetic test mode is disabled on this server.",
                error_code="TEST_MODE_DISABLED",
            ).model_dump(),
        )

    session = await session_manager.create_session(
        session_id=payload.session_id,
        call_direction=payload.call_direction,
        consent_obtained=payload.consent_obtained,
        started_at=payload.call_start_timestamp,
        analysis_interval_seconds=payload.analysis_interval_seconds,
        is_test_mode=is_test_allowed,
        ttl_seconds=settings.LIVE_SESSION_TTL_SECONDS,
    )

    live_service = LiveAnalysisService(settings, session_manager)
    ai_available = live_service.is_live_ai_available() or is_test_allowed

    return LiveSessionStartResponse(
        session_id=session.session_id,
        status=session.status,
        started_at=session.started_at,
        analysis_interval_seconds=session.analysis_interval_seconds,
        ai_available=ai_available,
        message=(
            "Live monitoring session active."
            if ai_available
            else "Session started, but live AI analysis is currently unavailable on backend."
        ),
    )


@live_router.post(
    "/session/{session_id}/analyze",
    response_model=LiveAnalysisResponse,
    responses={
        400: {"model": ErrorResponse},
        401: {"model": ErrorResponse},
        404: {"model": ErrorResponse},
        413: {"model": ErrorResponse},
        415: {"model": ErrorResponse},
        429: {"model": ErrorResponse},
    },
)
async def analyze_live_snapshot(
    session_id: str,
    file: UploadFile = File(...),
    sequence_number: int = Form(..., ge=1),
    recording_duration_seconds: Optional[float] = Form(default=None),
    snapshot_timestamp: Optional[str] = Form(default=None),
    is_final: bool = Form(default=False),
    is_test_mode: bool = Form(default=False),
    _: None = Depends(verify_live_auth),
    __: None = Depends(enforce_rate_limit),
    settings: Settings = Depends(get_settings),
    session_manager: SessionManager = Depends(get_session_manager),
) -> Union[LiveAnalysisResponse, JSONResponse]:
    """Receive a cumulative audio snapshot for an active live call session and return updated risk."""
    session = await session_manager.get_session(session_id)
    if session is None:
        return JSONResponse(
            status_code=status.HTTP_404_NOT_FOUND,
            content=ErrorResponse(
                detail=f"Live session '{session_id}' not found or expired.",
                error_code="SESSION_NOT_FOUND",
            ).model_dump(),
        )

    if (
        recording_duration_seconds is not None
        and recording_duration_seconds > float(settings.LIVE_MAX_SNAPSHOT_DURATION_SECONDS)
    ):
        return JSONResponse(
            status_code=status.HTTP_400_BAD_REQUEST,
            content=ErrorResponse(
                detail=(
                    f"Recording duration ({recording_duration_seconds}s) exceeds maximum allowed "
                    f"limit ({settings.LIVE_MAX_SNAPSHOT_DURATION_SECONDS}s)."
                ),
                error_code="DURATION_LIMIT_EXCEEDED",
            ).model_dump(),
        )

    resolved_content_type = _resolve_valid_audio_type(file, settings)
    if not resolved_content_type:
        raw_ct = (file.content_type or "").lower().strip()
        return JSONResponse(
            status_code=status.HTTP_415_UNSUPPORTED_MEDIA_TYPE,
            content=ErrorResponse(
                detail=f"Audio type '{raw_ct}' is not supported for live analysis.",
                error_code="UNSUPPORTED_MEDIA_TYPE",
            ).model_dump(),
        )

    audio_bytes = await file.read()
    max_bytes = settings.LIVE_MAX_SNAPSHOT_MB * 1024 * 1024
    if len(audio_bytes) > max_bytes:
        return JSONResponse(
            status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
            content=ErrorResponse(
                detail=(
                    f"Snapshot size ({len(audio_bytes)} bytes) exceeds configured limit of "
                    f"{settings.LIVE_MAX_SNAPSHOT_MB}MB."
                ),
                error_code="SNAPSHOT_TOO_LARGE",
            ).model_dump(),
        )

    if len(audio_bytes) == 0:
        return JSONResponse(
            status_code=status.HTTP_400_BAD_REQUEST,
            content=ErrorResponse(
                detail="Audio snapshot is empty (0 bytes).",
                error_code="EMPTY_SNAPSHOT",
            ).model_dump(),
        )

    # Validate snapshot_timestamp if supplied
    if snapshot_timestamp:
        try:
            datetime.fromisoformat(snapshot_timestamp.replace("Z", "+00:00"))
        except ValueError:
            return JSONResponse(
                status_code=status.HTTP_400_BAD_REQUEST,
                content=ErrorResponse(
                    detail="Invalid snapshot_timestamp; expected ISO-8601 format.",
                    error_code="INVALID_TIMESTAMP",
                ).model_dump(),
            )

    service = LiveAnalysisService(settings, session_manager)
    return await service.process_snapshot(
        session=session,
        audio_bytes=audio_bytes,
        content_type=resolved_content_type,
        filename=file.filename or "snapshot.wav",
        sequence_number=sequence_number,
        recording_duration_seconds=recording_duration_seconds,
        is_final=is_final,
        requested_test_mode=is_test_mode,
    )


@live_router.get(
    "/session/{session_id}/status",
    response_model=LiveSessionStatusResponse,
    responses={401: {"model": ErrorResponse}, 404: {"model": ErrorResponse}},
)
async def get_live_session_status(
    session_id: str,
    _: None = Depends(verify_live_auth),
    settings: Settings = Depends(get_settings),
    session_manager: SessionManager = Depends(get_session_manager),
) -> Union[LiveSessionStatusResponse, JSONResponse]:
    """Return current session state, latest transcript, risk level, and timeline."""
    session = await session_manager.get_session(session_id)
    if session is None:
        return JSONResponse(
            status_code=status.HTTP_404_NOT_FOUND,
            content=ErrorResponse(
                detail=f"Live session '{session_id}' not found or expired.",
                error_code="SESSION_NOT_FOUND",
            ).model_dump(),
        )
    return session.to_status_response()


@live_router.post(
    "/session/{session_id}/end",
    response_model=LiveSessionEndResponse,
    responses={401: {"model": ErrorResponse}, 404: {"model": ErrorResponse}},
)
async def end_live_session(
    session_id: str,
    payload: Optional[LiveSessionEndRequest] = None,
    _: None = Depends(verify_live_auth),
    settings: Settings = Depends(get_settings),
    session_manager: SessionManager = Depends(get_session_manager),
) -> Union[LiveSessionEndResponse, JSONResponse]:
    """End an active live call monitoring session and return the post-call summary report."""
    req = payload or LiveSessionEndRequest()
    result = await session_manager.end_session(
        session_id=session_id,
        reason=req.reason,
        consent_withdrawn=req.consent_withdrawn,
        delete_immediately=req.delete_immediately,
    )
    if result is None:
        return JSONResponse(
            status_code=status.HTTP_404_NOT_FOUND,
            content=ErrorResponse(
                detail=f"Live session '{session_id}' not found or expired.",
                error_code="SESSION_NOT_FOUND",
            ).model_dump(),
        )
    return result


@live_router.post(
    "/diagnostic/check",
    response_model=DiagnosticCheckResponse,
    responses={400: {"model": ErrorResponse}, 401: {"model": ErrorResponse}, 415: {"model": ErrorResponse}},
)
async def diagnostic_audio_check(
    file: UploadFile = File(...),
    _: None = Depends(verify_live_auth),
    __: None = Depends(enforce_rate_limit),
    settings: Settings = Depends(get_settings),
    session_manager: SessionManager = Depends(get_session_manager),
) -> Union[DiagnosticCheckResponse, JSONResponse]:
    """
    Diagnostic endpoint for the Android Recording Access Feasibility Test.
    Verifies container validity and tests whether the backend AI pipeline accepts the snapshot.
    """
    resolved_content_type = _resolve_valid_audio_type(file, settings)
    if not resolved_content_type:
        raw_ct = (file.content_type or "").lower().strip()
        return JSONResponse(
            status_code=status.HTTP_415_UNSUPPORTED_MEDIA_TYPE,
            content=ErrorResponse(
                detail=f"Content type '{raw_ct}' is not supported.",
                error_code="UNSUPPORTED_MEDIA_TYPE",
            ).model_dump(),
        )

    audio_bytes = await file.read()
    if len(audio_bytes) == 0:
        return JSONResponse(
            status_code=status.HTTP_400_BAD_REQUEST,
            content=ErrorResponse(
                detail="Diagnostic audio snapshot is empty (0 bytes).",
                error_code="EMPTY_FILE",
            ).model_dump(),
        )

    service = LiveAnalysisService(settings, session_manager)
    return await service.diagnostic_check(
        audio_bytes=audio_bytes,
        content_type=resolved_content_type,
        filename=file.filename or "diagnostic.wav",
    )

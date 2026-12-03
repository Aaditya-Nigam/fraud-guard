from datetime import datetime, timezone
from enum import Enum
from typing import Any, Dict, List, Optional
from pydantic import BaseModel, Field, model_validator


class RiskLevel(str, Enum):
    LOW = "LOW"
    MEDIUM = "MEDIUM"
    HIGH = "HIGH"
    UNKNOWN = "UNKNOWN"


class AssessmentCategory(str, Enum):
    POTENTIAL_FRAUD_INDICATORS = "POTENTIAL_FRAUD_INDICATORS"
    NO_CLEAR_INDICATORS = "NO_CLEAR_INDICATORS"
    INCONCLUSIVE = "INCONCLUSIVE"


class HealthResponse(BaseModel):
    status: str = "ok"
    mode: str
    timestamp: datetime


class ConfigStatusResponse(BaseModel):
    app_mode: str
    bhashini_configured: bool
    llm_configured: bool
    llm_provider: str
    prompt_configured: bool
    source_language: str
    target_language: str


class TranslationResponse(BaseModel):
    source_text: str = ""
    translated_text: str
    is_demo: bool = False
    confidence: Optional[float] = None


def _normalize_risk_level(val: Any) -> RiskLevel:
    if isinstance(val, RiskLevel):
        return val
    s = str(val or "").strip().upper()
    if s in ("VERY HIGH", "HIGH"):
        return RiskLevel.HIGH
    if s in ("MODERATE", "MEDIUM"):
        return RiskLevel.MEDIUM
    if s == "LOW":
        return RiskLevel.LOW
    return RiskLevel.UNKNOWN


class FlaggedStatement(BaseModel):
    statement: str
    evidence: str
    explanation: str
    severity: RiskLevel = RiskLevel.UNKNOWN

    @model_validator(mode="before")
    @classmethod
    def normalize_fields(cls, data: Any) -> Any:
        if isinstance(data, dict):
            if "statement" not in data and "type" in data:
                data["statement"] = data["type"]
            if "explanation" not in data and "reason" in data:
                data["explanation"] = data["reason"]
            if "severity" in data:
                data["severity"] = _normalize_risk_level(data["severity"])
        return data


class AnalysisRequest(BaseModel):
    transcript: str = Field(..., min_length=1, max_length=50000)
    is_edited: bool = False


class AnalysisResponse(BaseModel):
    assessment: AssessmentCategory
    risk_level: RiskLevel
    summary: str
    flagged_statements: List[FlaggedStatement] = []
    missing_information: List[str] = []
    alternative_explanations: List[str] = []
    suggested_questions: List[str] = []
    limitations: List[str] = []
    is_demo: bool = False
    prompt_configured: bool = True
    timestamp: datetime = Field(default_factory=lambda: datetime.now(timezone.utc))

    @model_validator(mode="before")
    @classmethod
    def normalize_response(cls, data: Any) -> Any:
        if not isinstance(data, dict):
            return data

        # 1. Normalize risk level
        if "risk_level" in data:
            data["risk_level"] = _normalize_risk_level(data["risk_level"])

        # 2. Map explanation -> summary if missing
        if "summary" not in data and "explanation" in data:
            data["summary"] = data["explanation"]

        # 3. Map fraud_indicators -> flagged_statements
        if "flagged_statements" not in data and "fraud_indicators" in data:
            data["flagged_statements"] = data["fraud_indicators"]

        # 4. Map recommendations -> suggested_questions
        if "suggested_questions" not in data and "recommendations" in data:
            data["suggested_questions"] = data["recommendations"]

        # 5. Map reassuring_indicators -> alternative_explanations
        if "alternative_explanations" not in data and "reassuring_indicators" in data:
            alt_list = []
            for item in data.get("reassuring_indicators", []):
                if isinstance(item, dict):
                    reason = item.get("reason", "")
                    evidence = item.get("evidence", "")
                    alt_list.append(f"{reason} (Evidence: '{evidence}')" if evidence else reason)
                else:
                    alt_list.append(str(item))
            data["alternative_explanations"] = alt_list

        # 6. Compute assessment if missing
        if "assessment" not in data:
            risk = data.get("risk_level", RiskLevel.UNKNOWN)
            flags = data.get("flagged_statements", [])
            if risk in (RiskLevel.HIGH, RiskLevel.MEDIUM) or len(flags) > 0:
                data["assessment"] = AssessmentCategory.POTENTIAL_FRAUD_INDICATORS
            elif risk == RiskLevel.LOW:
                data["assessment"] = AssessmentCategory.NO_CLEAR_INDICATORS
            else:
                data["assessment"] = AssessmentCategory.INCONCLUSIVE

        # 7. Normalize assessment enum string
        if isinstance(data.get("assessment"), str):
            as_upper = data["assessment"].strip().upper().replace(" ", "_")
            if "POTENTIAL" in as_upper or "FRAUD" in as_upper:
                data["assessment"] = AssessmentCategory.POTENTIAL_FRAUD_INDICATORS
            elif "NO_CLEAR" in as_upper or "SAFE" in as_upper or "NONE" in as_upper:
                data["assessment"] = AssessmentCategory.NO_CLEAR_INDICATORS
            else:
                data["assessment"] = AssessmentCategory.INCONCLUSIVE

        return data


class ProcessResponse(BaseModel):
    translation: Optional[TranslationResponse] = None
    analysis: Optional[AnalysisResponse] = None
    stages: Dict[str, str] = {}
    error: Optional[str] = None


class ErrorResponse(BaseModel):
    detail: str
    error_code: Optional[str] = None


class SessionStatus(str, Enum):
    ACTIVE = "ACTIVE"
    ENDED = "ENDED"
    EXPIRED = "EXPIRED"
    CONSENT_WITHDRAWN = "CONSENT_WITHDRAWN"


class AnalysisStatus(str, Enum):
    SUCCESS = "SUCCESS"
    SKIPPED_STALE = "SKIPPED_STALE"
    SKIPPED_EMPTY = "SKIPPED_EMPTY"
    UNAVAILABLE = "UNAVAILABLE"
    ERROR = "ERROR"


class LivePerformanceMetrics(BaseModel):
    translation_latency_ms: float = 0.0
    analysis_latency_ms: float = 0.0
    total_processing_ms: float = 0.0
    snapshot_bytes: int = 0
    api_request_count: int = 0


class RiskTimelineEntry(BaseModel):
    sequence_number: int
    timestamp: datetime = Field(default_factory=lambda: datetime.now(timezone.utc))
    recording_duration_seconds: Optional[float] = None
    risk_level: RiskLevel = RiskLevel.UNKNOWN
    summary: str = ""
    fraud_indicators: List[str] = []
    warning: str = ""
    new_warning: bool = False
    analysis_status: AnalysisStatus = AnalysisStatus.SUCCESS


class LiveSessionStartRequest(BaseModel):
    session_id: Optional[str] = Field(default=None, min_length=4, max_length=128)
    call_direction: str = Field(default="UNKNOWN", max_length=32)
    consent_obtained: bool = False
    call_start_timestamp: Optional[datetime] = None
    analysis_interval_seconds: int = Field(default=10, ge=5, le=15)
    is_test_mode: bool = False


class LiveSessionStartResponse(BaseModel):
    session_id: str
    status: SessionStatus
    started_at: datetime
    analysis_interval_seconds: int
    ai_available: bool
    message: str


class LiveAnalysisResponse(BaseModel):
    session_id: str
    sequence_number: int
    assessment: AssessmentCategory = AssessmentCategory.INCONCLUSIVE
    risk_level: RiskLevel = RiskLevel.UNKNOWN
    source_transcript: str = ""
    transcript: str = ""
    summary: str = ""
    fraud_indicators: List[str] = []
    newly_detected_indicators: List[str] = []
    flagged_statements: List[FlaggedStatement] = []
    warning: str = ""
    suggested_questions: List[str] = []
    suggested_response: str = ""
    recommended_action: str = ""
    missing_information: List[str] = []
    alternative_explanations: List[str] = []
    limitations: List[str] = []
    new_warning: bool = False
    analysis_status: AnalysisStatus = AnalysisStatus.SUCCESS
    is_final: bool = False
    is_test_mode: bool = False
    metrics: LivePerformanceMetrics = Field(default_factory=LivePerformanceMetrics)
    error_detail: Optional[str] = None
    timestamp: datetime = Field(default_factory=lambda: datetime.now(timezone.utc))

    @model_validator(mode="before")
    @classmethod
    def normalize_live_fields(cls, data: Any) -> Any:
        if not isinstance(data, dict):
            return data
        if "risk_level" in data:
            data["risk_level"] = _normalize_risk_level(data["risk_level"])
        if "assessment" in data and isinstance(data["assessment"], str):
            as_upper = data["assessment"].strip().upper().replace(" ", "_")
            if "POTENTIAL" in as_upper or "FRAUD" in as_upper:
                data["assessment"] = AssessmentCategory.POTENTIAL_FRAUD_INDICATORS
            elif "NO_CLEAR" in as_upper or "SAFE" in as_upper or "NONE" in as_upper:
                data["assessment"] = AssessmentCategory.NO_CLEAR_INDICATORS
            else:
                data["assessment"] = AssessmentCategory.INCONCLUSIVE
        return data


class LiveSessionStatusResponse(BaseModel):
    session_id: str
    status: SessionStatus
    call_direction: str = "UNKNOWN"
    started_at: datetime
    ended_at: Optional[datetime] = None
    last_analysis_at: Optional[datetime] = None
    last_sequence_number: int = 0
    current_source_transcript: str = ""
    current_transcript: str = ""
    previous_transcript: str = ""
    current_risk_level: RiskLevel = RiskLevel.UNKNOWN
    detected_fraud_indicators: List[str] = []
    displayed_warnings: List[str] = []
    suggested_questions: List[str] = []
    suggested_response: str = ""
    recommended_action: str = ""
    flagged_statements: List[FlaggedStatement] = []
    analysis_history: List[RiskTimelineEntry] = []
    total_audio_bytes_received: int = 0
    api_request_count: int = 0
    is_test_mode: bool = False


class LiveSessionEndRequest(BaseModel):
    reason: str = Field(default="call_disconnected", max_length=128)
    consent_withdrawn: bool = False
    delete_immediately: bool = False


class LiveSessionEndResponse(BaseModel):
    session_id: str
    status: SessionStatus
    ended_at: datetime
    final_risk_level: RiskLevel
    summary: str
    flagged_statements: List[FlaggedStatement] = []
    fraud_indicators: List[str] = []
    risk_timeline: List[RiskTimelineEntry] = []
    recommended_precautions: List[str] = []
    total_snapshots_processed: int = 0
    message: str


class DiagnosticCheckResponse(BaseModel):
    supported: bool
    format_detected: str
    size_bytes: int
    ai_pipeline_available: bool
    translation_preview: Optional[str] = None
    source_preview: Optional[str] = None
    error: Optional[str] = None


package com.haryanvifraud.guard.models

import com.google.gson.annotations.SerializedName

enum class RiskLevel {
    UNKNOWN,
    LOW,
    MEDIUM,
    HIGH;

    companion object {
        fun fromString(value: String?): RiskLevel {
            return when (value?.trim()?.uppercase()) {
                "HIGH", "VERY HIGH" -> HIGH
                "MEDIUM", "MODERATE" -> MEDIUM
                "LOW" -> LOW
                else -> UNKNOWN
            }
        }
    }
}

enum class CallLifecycleState {
    IDLE,
    INCOMING_RINGING,
    OUTGOING_DIALING,
    CALL_ACTIVE,
    DISCONNECTED
}

enum class OverlayStage {
    HIDDEN,
    CONSENT_PROMPT,
    WAITING_FOR_RECORDING,
    MONITORING_ACTIVE,
    PROTECTION_UNAVAILABLE
}

data class HealthResponse(
    val status: String,
    val mode: String,
    val timestamp: String
)

data class ConfigStatusResponse(
    @SerializedName("app_mode") val appMode: String,
    @SerializedName("bhashini_configured") val bhashiniConfigured: Boolean,
    @SerializedName("llm_configured") val llmConfigured: Boolean,
    @SerializedName("llm_provider") val llmProvider: String,
    @SerializedName("prompt_configured") val promptConfigured: Boolean,
    @SerializedName("source_language") val sourceLanguage: String,
    @SerializedName("target_language") val targetLanguage: String
)

data class FlaggedStatementDto(
    val statement: String,
    val evidence: String,
    val explanation: String,
    val severity: String
)

data class LivePerformanceMetricsDto(
    @SerializedName("translation_latency_ms") val translationLatencyMs: Double = 0.0,
    @SerializedName("analysis_latency_ms") val analysisLatencyMs: Double = 0.0,
    @SerializedName("total_processing_ms") val totalProcessingMs: Double = 0.0,
    @SerializedName("snapshot_bytes") val snapshotBytes: Long = 0,
    @SerializedName("api_request_count") val apiRequestCount: Int = 0
)

data class LiveSessionStartRequest(
    @SerializedName("session_id") val sessionId: String? = null,
    @SerializedName("call_direction") val callDirection: String = "UNKNOWN",
    @SerializedName("consent_obtained") val consentObtained: Boolean,
    @SerializedName("call_start_timestamp") val callStartTimestamp: String? = null,
    @SerializedName("analysis_interval_seconds") val analysisIntervalSeconds: Int = 10,
    @SerializedName("is_test_mode") val isTestMode: Boolean = false
)

data class LiveSessionStartResponse(
    @SerializedName("session_id") val sessionId: String,
    val status: String,
    @SerializedName("started_at") val startedAt: String,
    @SerializedName("analysis_interval_seconds") val analysisIntervalSeconds: Int,
    @SerializedName("ai_available") val aiAvailable: Boolean,
    val message: String
)

data class LiveAnalysisResponse(
    @SerializedName("session_id") val sessionId: String,
    @SerializedName("sequence_number") val sequenceNumber: Int,
    val assessment: String = "INCONCLUSIVE",
    @SerializedName("risk_level") val riskLevel: String = "UNKNOWN",
    @SerializedName("source_transcript") val sourceTranscript: String = "",
    val transcript: String = "",
    val summary: String = "",
    @SerializedName("fraud_indicators") val fraudIndicators: List<String> = emptyList(),
    @SerializedName("newly_detected_indicators") val newlyDetectedIndicators: List<String> = emptyList(),
    @SerializedName("flagged_statements") val flaggedStatements: List<FlaggedStatementDto> = emptyList(),
    val warning: String = "",
    @SerializedName("suggested_questions") val suggestedQuestions: List<String> = emptyList(),
    @SerializedName("suggested_response") val suggestedResponse: String = "",
    @SerializedName("recommended_action") val recommendedAction: String = "",
    @SerializedName("new_warning") val newWarning: Boolean = false,
    @SerializedName("analysis_status") val analysisStatus: String = "SUCCESS",
    @SerializedName("is_final") val isFinal: Boolean = false,
    @SerializedName("is_test_mode") val isTestMode: Boolean = false,
    val metrics: LivePerformanceMetricsDto = LivePerformanceMetricsDto(),
    @SerializedName("error_detail") val errorDetail: String? = null,
    val timestamp: String = ""
)

data class RiskTimelineEntryDto(
    @SerializedName("sequence_number") val sequenceNumber: Int,
    val timestamp: String,
    @SerializedName("recording_duration_seconds") val recordingDurationSeconds: Double? = null,
    @SerializedName("risk_level") val riskLevel: String,
    val summary: String,
    @SerializedName("fraud_indicators") val fraudIndicators: List<String> = emptyList(),
    val warning: String = "",
    @SerializedName("new_warning") val newWarning: Boolean = false,
    @SerializedName("analysis_status") val analysisStatus: String
)

data class LiveSessionStatusResponse(
    @SerializedName("session_id") val sessionId: String,
    val status: String,
    @SerializedName("call_direction") val callDirection: String = "UNKNOWN",
    @SerializedName("started_at") val startedAt: String,
    @SerializedName("ended_at") val endedAt: String? = null,
    @SerializedName("last_analysis_at") val lastAnalysisAt: String? = null,
    @SerializedName("last_sequence_number") val lastSequenceNumber: Int = 0,
    @SerializedName("current_source_transcript") val currentSourceTranscript: String = "",
    @SerializedName("current_transcript") val currentTranscript: String = "",
    @SerializedName("previous_transcript") val previousTranscript: String = "",
    @SerializedName("current_risk_level") val currentRiskLevel: String = "UNKNOWN",
    @SerializedName("detected_fraud_indicators") val detectedFraudIndicators: List<String> = emptyList(),
    @SerializedName("displayed_warnings") val displayedWarnings: List<String> = emptyList(),
    @SerializedName("suggested_questions") val suggestedQuestions: List<String> = emptyList(),
    @SerializedName("suggested_response") val suggestedResponse: String = "",
    @SerializedName("recommended_action") val recommendedAction: String = "",
    @SerializedName("flagged_statements") val flaggedStatements: List<FlaggedStatementDto> = emptyList(),
    @SerializedName("analysis_history") val analysisHistory: List<RiskTimelineEntryDto> = emptyList(),
    @SerializedName("total_audio_bytes_received") val totalAudioBytesReceived: Long = 0,
    @SerializedName("api_request_count") val apiRequestCount: Int = 0,
    @SerializedName("is_test_mode") val isTestMode: Boolean = false
)

data class LiveSessionEndRequest(
    val reason: String = "call_disconnected",
    @SerializedName("consent_withdrawn") val consentWithdrawn: Boolean = false,
    @SerializedName("delete_immediately") val deleteImmediately: Boolean = false
)

data class LiveSessionEndResponse(
    @SerializedName("session_id") val sessionId: String,
    val status: String,
    @SerializedName("ended_at") val endedAt: String,
    @SerializedName("final_risk_level") val finalRiskLevel: String,
    val summary: String,
    @SerializedName("flagged_statements") val flaggedStatements: List<FlaggedStatementDto> = emptyList(),
    @SerializedName("fraud_indicators") val fraudIndicators: List<String> = emptyList(),
    @SerializedName("risk_timeline") val riskTimeline: List<RiskTimelineEntryDto> = emptyList(),
    @SerializedName("recommended_precautions") val recommendedPrecautions: List<String> = emptyList(),
    @SerializedName("total_snapshots_processed") val totalSnapshotsProcessed: Int = 0,
    val message: String = ""
)

data class DiagnosticCheckResponse(
    val supported: Boolean,
    @SerializedName("format_detected") val formatDetected: String,
    @SerializedName("size_bytes") val sizeBytes: Long,
    @SerializedName("ai_pipeline_available") val aiPipelineAvailable: Boolean,
    @SerializedName("translation_preview") val translationPreview: String? = null,
    @SerializedName("source_preview") val sourcePreview: String? = null,
    val error: String? = null
)

data class RecordingCandidate(
    val uriString: String,
    val displayName: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val mimeType: String,
    val growthBytes: Long = 0L
)

data class DiagnosticStepResult(
    val title: String,
    val passed: Boolean,
    val detail: String,
    val isWarning: Boolean = false
)

data class LiveMonitoringUiState(
    val isMonitoring: Boolean = false,
    val isTestMode: Boolean = false,
    val sessionId: String? = null,
    val callState: CallLifecycleState = CallLifecycleState.IDLE,
    val overlayStage: OverlayStage = OverlayStage.HIDDEN,
    val protectionEnabled: Boolean = false,
    val recordingAvailable: Boolean = false,
    val recordingMissingGuidance: Boolean = false,
    val isAnalysisPending: Boolean = false,
    val isAnalysisStale: Boolean = false,
    val hasCompletedFirstAnalysis: Boolean = false,
    val audioActivityLevel: Float = 0f,
    val criticalAlert: Boolean = false,
    val callDirection: String = "UNKNOWN",
    val callerDisplay: String = "Unknown Caller",
    val callDurationSeconds: Long = 0L,
    val recordingStatus: String = "Waiting for recording...",
    val activeRecordingName: String? = null,
    val activeRecordingSizeBytes: Long = 0L,
    val lastAnalysisTimeLabel: String = "--",
    val lastAnalysisEpochMs: Long = 0L,
    val nextAnalysisCountdownSec: Int = 0,
    val currentRiskLevel: RiskLevel = RiskLevel.UNKNOWN,
    val assessmentSummary: String = "Monitoring initialized. Waiting for first readable audio snapshot.",
    val haryanviTranscript: String = "",
    val englishTranslation: String = "",
    val fraudIndicators: List<String> = emptyList(),
    val flaggedStatements: List<FlaggedStatementDto> = emptyList(),
    val warningMessage: String = "",
    val suggestedQuestions: List<String> = emptyList(),
    val suggestedResponse: String = "",
    val recommendedAction: String = "",
    val timeline: List<RiskTimelineEntryDto> = emptyList(),
    val pendingDisambiguationCandidates: List<RecordingCandidate> = emptyList(),
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val backendStatus: String = "IDLE",
    val latencyMs: Double = 0.0,
    val apiRequestCount: Int = 0,
    val totalBytesUploaded: Long = 0L
) {
    /**
     * Enforce safety rule: never expose LOW RISK when recording is unavailable,
     * first analysis is pending, backend failed, or previous result is stale.
     */
    val displayRiskLevel: RiskLevel
        get() = when {
            !recordingAvailable && !isTestMode -> RiskLevel.UNKNOWN
            !hasCompletedFirstAnalysis -> RiskLevel.UNKNOWN
            errorMessage != null -> RiskLevel.UNKNOWN
            isAnalysisStale -> RiskLevel.UNKNOWN
            else -> currentRiskLevel
        }
}

data class PostCallReport(
    val sessionId: String,
    val callDurationSeconds: Long,
    val finalRiskLevel: RiskLevel,
    val summary: String,
    val flaggedStatements: List<FlaggedStatementDto>,
    val fraudIndicators: List<String>,
    val timeline: List<RiskTimelineEntryDto>,
    val recommendedPrecautions: List<String>,
    val timestampLabel: String,
    val isTestMode: Boolean = false
)

package com.haryanvifraud.guard.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.haryanvifraud.guard.FraudGuardApp
import com.haryanvifraud.guard.models.ConfigStatusResponse
import com.haryanvifraud.guard.models.DiagnosticStepResult
import com.haryanvifraud.guard.models.LiveMonitoringUiState
import com.haryanvifraud.guard.models.PostCallReport
import com.haryanvifraud.guard.models.RecordingCandidate
import com.haryanvifraud.guard.network.ApiClientFactory
import com.haryanvifraud.guard.recording.AudioFormatInspector
import com.haryanvifraud.guard.recording.RecordingMonitor
import com.haryanvifraud.guard.recording.SnapshotExtractor
import com.haryanvifraud.guard.recording.SnapshotResult
import com.haryanvifraud.guard.repository.UserPreferences
import com.haryanvifraud.guard.services.CallEventSnapshot
import com.haryanvifraud.guard.services.LiveMonitoringForegroundService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody

data class BackendConnectivityState(
    val checking: Boolean = false,
    val reachable: Boolean = false,
    val modeLabel: String = "Not checked",
    val aiReady: Boolean = false,
    val error: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as FraudGuardApp
    private val prefsRepo = app.preferencesRepository
    private val liveRepo = app.liveMonitoringRepository
    private val recordingMonitor = RecordingMonitor(application)
    private val snapshotExtractor = SnapshotExtractor(application)

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    val liveState: StateFlow<LiveMonitoringUiState> = liveRepo.liveState

    val recentReports: StateFlow<List<PostCallReport>> = liveRepo.recentReports

    val callEvents: StateFlow<CallEventSnapshot> = app.callStateMonitor.callEvents

    private val _connectivity = MutableStateFlow(BackendConnectivityState())
    val connectivity: StateFlow<BackendConnectivityState> = _connectivity.asStateFlow()

    private val _diagnosticRunning = MutableStateFlow(false)
    val diagnosticRunning: StateFlow<Boolean> = _diagnosticRunning.asStateFlow()

    private val _diagnosticSteps = MutableStateFlow<List<DiagnosticStepResult>>(emptyList())
    val diagnosticSteps: StateFlow<List<DiagnosticStepResult>> = _diagnosticSteps.asStateFlow()

    private val _selectedReport = MutableStateFlow<PostCallReport?>(null)
    val selectedReport: StateFlow<PostCallReport?> = _selectedReport.asStateFlow()

    init {
        checkBackendConnectivity()
    }

    fun onRecordingDirectoryPicked(uri: Uri) {
        viewModelScope.launch {
            try {
                app.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
            prefsRepo.saveRecordingTreeUri(uri.toString())
        }
    }

    fun saveBackendConfig(baseUrl: String, apiToken: String) {
        viewModelScope.launch {
            prefsRepo.saveBackendSettings(baseUrl, apiToken)
            checkBackendConnectivity()
        }
    }

    fun saveMonitoringPreferences(
        enabled: Boolean,
        intervalSeconds: Int,
        notificationsEnabled: Boolean,
        vibrationEnabled: Boolean,
        consentGranted: Boolean
    ) {
        viewModelScope.launch {
            prefsRepo.saveMonitoringSettings(
                enabled = enabled,
                intervalSeconds = intervalSeconds,
                notificationsEnabled = notificationsEnabled,
                vibrationEnabled = vibrationEnabled,
                consentGranted = consentGranted
            )
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            prefsRepo.setOnboardingCompleted(true)
            app.callStateMonitor.startObserving()
        }
    }

    fun saveOverlayAndVoiceSettings(
        floatingOverlayEnabled: Boolean,
        askBeforeProtectingEachCall: Boolean,
        overlayDefaultExpanded: Boolean,
        autoExpandOnHighRisk: Boolean,
        voiceWarningsEnabled: Boolean,
        autoSpeakCriticalAlert: Boolean
    ) {
        viewModelScope.launch {
            prefsRepo.saveOverlayAndVoiceSettings(
                floatingOverlayEnabled = floatingOverlayEnabled,
                askBeforeProtectingEachCall = askBeforeProtectingEachCall,
                overlayDefaultExpanded = overlayDefaultExpanded,
                autoExpandOnHighRisk = autoExpandOnHighRisk,
                voiceWarningsEnabled = voiceWarningsEnabled,
                autoSpeakCriticalAlert = autoSpeakCriticalAlert
            )
        }
    }

    fun resetOverlayPosition() {
        viewModelScope.launch {
            prefsRepo.resetOverlayPosition()
        }
    }

    fun speakText(text: String) {
        app.voiceAlertManager.speakManual(text)
    }

    fun updateAdvancedLimits(maxSizeMb: Int, maxDurationSec: Int, language: String) {
        viewModelScope.launch {
            prefsRepo.updateLimits(maxSizeMb, maxDurationSec, language)
        }
    }

    fun checkBackendConnectivity() {
        viewModelScope.launch(Dispatchers.IO) {
            _connectivity.value = _connectivity.value.copy(checking = true, error = null)
            val prefs = prefsRepo.getCurrentPreferences()
            try {
                val api = ApiClientFactory.create(prefs.backendBaseUrl, prefs.liveApiToken, timeoutSeconds = 10L)
                val health = api.getHealth()
                val cfgResp = api.getConfigStatus()
                if (health.isSuccessful) {
                    val cfg: ConfigStatusResponse? = cfgResp.body()
                    val aiReady = cfg != null && cfg.appMode != "demo" && cfg.llmConfigured && cfg.promptConfigured
                    _connectivity.value = BackendConnectivityState(
                        checking = false,
                        reachable = true,
                        modeLabel = cfg?.appMode?.uppercase() ?: health.body()?.mode?.uppercase() ?: "ONLINE",
                        aiReady = aiReady,
                        error = if (!aiReady) {
                            "Backend reachable, but APP_MODE=demo or Gemini API key is not configured for live AI."
                        } else null
                    )
                } else {
                    _connectivity.value = BackendConnectivityState(
                        checking = false,
                        reachable = false,
                        modeLabel = "HTTP ${health.code()}",
                        error = "Backend returned HTTP ${health.code()}"
                    )
                }
            } catch (e: Exception) {
                _connectivity.value = BackendConnectivityState(
                    checking = false,
                    reachable = false,
                    modeLabel = "Offline",
                    error = e.message ?: "Unable to connect to backend server"
                )
            }
        }
    }

    fun startManualMonitoring(isTestMode: Boolean = false) {
        app.callSessionManager.startManualOrTestMonitoring(isTestMode = isTestMode)
    }

    fun stopMonitoring(withdrawConsent: Boolean = false) {
        app.callSessionManager.onUserStopProtection(withdrawConsent = withdrawConsent)
    }

    fun selectDisambiguatedRecording(candidate: RecordingCandidate) {
        liveRepo.selectDisambiguatedCandidate(candidate)
    }

    fun openReport(report: PostCallReport) {
        _selectedReport.value = report
    }

    fun runRecordingFeasibilityDiagnostic() {
        if (_diagnosticRunning.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _diagnosticRunning.value = true
            val steps = mutableListOf<DiagnosticStepResult>()
            val prefs = prefsRepo.getCurrentPreferences()

            // 1. Directory access
            val accessible = recordingMonitor.isTreeUriAccessible(prefs.recordingTreeUri)
            steps.add(
                DiagnosticStepResult(
                    title = "1. Authorized Folder Access",
                    passed = accessible,
                    detail = if (accessible) {
                        "Persistent SAF read access verified: ${prefs.recordingTreeUri}"
                    } else {
                        "Folder URI missing or permission revoked. Select the call recording folder via SAF."
                    }
                )
            )
            _diagnosticSteps.value = steps.toList()
            if (!accessible) {
                _diagnosticRunning.value = false
                return@launch
            }

            // 2. Scan files
            val scan1 = recordingMonitor.scanAudioFiles(prefs.recordingTreeUri)
            val files1 = scan1.getOrDefault(emptyList())
            val latest = files1.firstOrNull()
            steps.add(
                DiagnosticStepResult(
                    title = "2. Recording File Visibility",
                    passed = files1.isNotEmpty(),
                    detail = if (latest != null) {
                        "Found ${files1.size} audio file(s). Latest: '${latest.displayName}' (${latest.sizeBytes} bytes)."
                    } else {
                        "No supported audio files (.wav, .mp3, .amr, .aac, .m4a, .mp4, .ogg) visible yet. Make a short recorded call and re-test."
                    }
                )
            )
            _diagnosticSteps.value = steps.toList()
            if (latest == null) {
                _diagnosticRunning.value = false
                return@launch
            }

            // 3. Growth check (observe over 3.5s)
            delay(3500L)
            val files2 = recordingMonitor.scanAudioFiles(prefs.recordingTreeUri).getOrDefault(emptyList())
            val updated = files2.firstOrNull { it.uriString == latest.uriString } ?: latest
            val grew = updated.sizeBytes > latest.sizeBytes
            steps.add(
                DiagnosticStepResult(
                    title = "3. Live File Size Growth Check",
                    passed = grew,
                    isWarning = !grew,
                    detail = if (grew) {
                        "File grew by +${updated.sizeBytes - latest.sizeBytes} bytes during 3.5s observation (active recording detected)."
                    } else {
                        "File size stayed at ${updated.sizeBytes} bytes during 3.5s check (normal if no call is actively recording right now)."
                    }
                )
            )
            _diagnosticSteps.value = steps.toList()

            // 4 & 5 & 6. Open, copy temporary snapshot, and verify independent decodability
            val snap = snapshotExtractor.extractAndValidateSnapshot(
                uriString = updated.uriString,
                displayName = updated.displayName,
                sessionId = "diag",
                sequenceNumber = 1,
                maxSnapshotSizeMb = prefs.maxSnapshotSizeMb
            )

            when (snap) {
                is SnapshotResult.Ready -> {
                    steps.add(
                        DiagnosticStepResult(
                            title = "4. Concurrent Read & Temp Snapshot Copy",
                            passed = true,
                            detail = "Successfully copied ${snap.sizeBytes} bytes via ContentResolver to app-private cache."
                        )
                    )
                    steps.add(
                        DiagnosticStepResult(
                            title = "5. Independent Audio Decodability",
                            passed = true,
                            detail = snap.inspection.diagnosticMessage
                        )
                    )
                    _diagnosticSteps.value = steps.toList()

                    // 7. Backend Gemini pipeline test
                    try {
                        val api = ApiClientFactory.create(prefs.backendBaseUrl, prefs.liveApiToken)
                        val reqBody = snap.tempFile.asRequestBody(snap.inspection.mimeType.toMediaTypeOrNull())
                        val part = MultipartBody.Part.createFormData("file", updated.displayName, reqBody)
                        val resp = api.diagnosticCheck(part)
                        val body = resp.body()
                        if (resp.isSuccessful && body != null) {
                            steps.add(
                                DiagnosticStepResult(
                                    title = "6. Backend & Gemini Pipeline Acceptance",
                                    passed = body.supported && body.aiPipelineAvailable,
                                    isWarning = body.supported && !body.aiPipelineAvailable,
                                    detail = if (body.aiPipelineAvailable) {
                                        "Backend accepted '${body.formatDetected}'. Preview: ${body.translationPreview ?: "OK"}"
                                    } else {
                                        body.error ?: "Format accepted, but live Gemini pipeline is not active on backend."
                                    }
                                )
                            )
                        } else {
                            steps.add(
                                DiagnosticStepResult(
                                    title = "6. Backend & Gemini Pipeline Acceptance",
                                    passed = false,
                                    detail = "Backend returned HTTP ${resp.code()}."
                                )
                            )
                        }
                    } catch (e: Exception) {
                        steps.add(
                            DiagnosticStepResult(
                                title = "6. Backend & Gemini Pipeline Acceptance",
                                passed = false,
                                detail = "Backend check failed: ${e.message ?: "connection refused"}"
                            )
                        )
                    } finally {
                        snapshotExtractor.cleanupSnapshot(snap.tempFile)
                    }
                }
                is SnapshotResult.Skipped -> {
                    val isFormat = snap.isFormatLimitation
                    steps.add(
                        DiagnosticStepResult(
                            title = "4. Concurrent Read & Temp Snapshot Copy",
                            passed = isFormat,
                            isWarning = isFormat,
                            detail = if (isFormat) {
                                "Readable via ContentResolver, but container is unfinalized mid-recording."
                            } else {
                                snap.reason
                            }
                        )
                    )
                    steps.add(
                        DiagnosticStepResult(
                            title = "5. Independent Audio Decodability",
                            passed = false,
                            isWarning = isFormat,
                            detail = snap.reason + if (isFormat) " Post-call analysis fallback remains supported." else ""
                        )
                    )
                }
                is SnapshotResult.Error -> {
                    steps.add(
                        DiagnosticStepResult(
                            title = "4. Concurrent Read & Temp Snapshot Copy",
                            passed = false,
                            detail = snap.reason
                        )
                    )
                }
            }

            _diagnosticSteps.value = steps.toList()
            _diagnosticRunning.value = false
        }
    }
}

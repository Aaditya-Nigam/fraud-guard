package com.haryanvifraud.guard.services

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import com.haryanvifraud.guard.FraudGuardApp
import com.haryanvifraud.guard.models.LiveSessionEndRequest
import com.haryanvifraud.guard.models.LiveSessionStartRequest
import com.haryanvifraud.guard.models.OverlayStage
import com.haryanvifraud.guard.models.PostCallReport
import com.haryanvifraud.guard.models.RecordingCandidate
import com.haryanvifraud.guard.models.RiskLevel
import com.haryanvifraud.guard.network.ApiClientFactory
import com.haryanvifraud.guard.notifications.FraudNotificationManager
import com.haryanvifraud.guard.recording.AudioFormatInspector
import com.haryanvifraud.guard.recording.DiscoveryResult
import com.haryanvifraud.guard.recording.RecordingCandidateMatcher
import com.haryanvifraud.guard.recording.RecordingMonitor
import com.haryanvifraud.guard.recording.SnapshotExtractor
import com.haryanvifraud.guard.recording.SnapshotResult
import com.haryanvifraud.guard.recording.SyntheticGrowingAudioHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class LiveMonitoringForegroundService : Service() {

    companion object {
        const val ACTION_START = "com.haryanvifraud.guard.START_MONITORING"
        const val ACTION_STOP = "com.haryanvifraud.guard.STOP_MONITORING"
        const val ACTION_CALL_DISCONNECTED = "com.haryanvifraud.guard.CALL_DISCONNECTED"

        const val EXTRA_DIRECTION = "extra_direction"
        const val EXTRA_CALLER_LABEL = "extra_caller_label"
        const val EXTRA_TEST_MODE = "extra_test_mode"
        const val EXTRA_CONSENT_WITHDRAWN = "extra_consent_withdrawn"

        private const val MIN_GROWTH_DELTA_BYTES = 512L
        private const val RECORDING_WAIT_HINT_MS = 8_000L
        private const val REQUEST_TIMEOUT_MS = 35_000L

        fun startMonitoring(
            context: Context,
            direction: String = "MANUAL",
            callerLabel: String = "Live Call",
            isTestMode: Boolean = false
        ) {
            val intent = Intent(context, LiveMonitoringForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_DIRECTION, direction)
                putExtra(EXTRA_CALLER_LABEL, callerLabel)
                putExtra(EXTRA_TEST_MODE, isTestMode)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopMonitoring(context: Context, consentWithdrawn: Boolean = false) {
            val intent = Intent(context, LiveMonitoringForegroundService::class.java).apply {
                action = ACTION_STOP
                putExtra(EXTRA_CONSENT_WITHDRAWN, consentWithdrawn)
            }
            context.startService(intent)
        }

        fun notifyCallDisconnected(context: Context) {
            val intent = Intent(context, LiveMonitoringForegroundService::class.java).apply {
                action = ACTION_CALL_DISCONNECTED
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitoringJob: Job? = null
    private var timerJob: Job? = null
    private var inFlightUploadJob: Job? = null
    private val analysisInFlight = AtomicBoolean(false)

    private lateinit var notificationManager: FraudNotificationManager
    private lateinit var recordingMonitor: RecordingMonitor
    private lateinit var snapshotExtractor: SnapshotExtractor

    @Volatile
    private var activeSessionId: String? = null
    private var activeCallStartMs: Long = 0L
    private var sequenceCounter: Int = 0
    private var lastUploadedSizeBytes: Long = -1L
    private var isTestSession: Boolean = false
    private var syntheticTestFile: File? = null
    private var consecutiveFailureCount: Int = 0

    override fun onCreate() {
        super.onCreate()
        notificationManager = FraudNotificationManager(this)
        recordingMonitor = RecordingMonitor(this)
        snapshotExtractor = SnapshotExtractor(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val direction = intent.getStringExtra(EXTRA_DIRECTION) ?: "MANUAL"
                val caller = intent.getStringExtra(EXTRA_CALLER_LABEL) ?: "Live Call"
                val testMode = intent.getBooleanExtra(EXTRA_TEST_MODE, false)
                beginSession(direction, caller, testMode)
            }
            ACTION_CALL_DISCONNECTED -> {
                finalizeAndStop(reason = "call_disconnected", consentWithdrawn = false)
            }
            ACTION_STOP, FraudNotificationManager.ACTION_STOP_MONITORING -> {
                val consentWithdrawn = intent.getBooleanExtra(EXTRA_CONSENT_WITHDRAWN, false)
                finalizeAndStop(
                    reason = if (consentWithdrawn) "consent_withdrawn" else "user_stopped",
                    consentWithdrawn = consentWithdrawn
                )
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundWithNotification(statusText: String) {
        val stopIntent = PendingIntent.getService(
            this,
            99,
            Intent(this, LiveMonitoringForegroundService::class.java).apply {
                action = ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = notificationManager.buildOngoingNotification(statusText, stopIntent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                FraudNotificationManager.NOTIF_ID_ONGOING,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(FraudNotificationManager.NOTIF_ID_ONGOING, notif)
        }
    }

    private fun beginSession(direction: String, callerLabel: String, testMode: Boolean) {
        inFlightUploadJob?.cancel()
        monitoringJob?.cancel()
        timerJob?.cancel()
        analysisInFlight.set(false)

        val app = application as FraudGuardApp
        val repo = app.liveMonitoringRepository
        val prefsRepo = app.preferencesRepository

        notificationManager.resetDeduplication()
        app.voiceAlertManager.resetSessionAlerts()

        val newSessionId = UUID.randomUUID().toString()
        activeSessionId = newSessionId
        activeCallStartMs = System.currentTimeMillis()
        sequenceCounter = 0
        lastUploadedSizeBytes = -1L
        consecutiveFailureCount = 0
        isTestSession = testMode
        repo.clearCandidateOverride()

        startForegroundWithNotification(
            if (testMode) "Dev Test Mode active..." else "Scanning recording folder..."
        )

        repo.updateLiveState {
            it.copy(
                isMonitoring = true,
                isTestMode = testMode,
                sessionId = newSessionId,
                protectionEnabled = true,
                overlayStage = OverlayStage.WAITING_FOR_RECORDING,
                recordingAvailable = testMode,
                recordingMissingGuidance = false,
                isAnalysisPending = true,
                isAnalysisStale = false,
                hasCompletedFirstAnalysis = false,
                audioActivityLevel = 0f,
                criticalAlert = false,
                callDirection = direction,
                callerDisplay = callerLabel,
                callDurationSeconds = 0L,
                recordingStatus = if (testMode) "Initializing synthetic growing audio..." else "Waiting for call recording...",
                activeRecordingName = null,
                activeRecordingSizeBytes = 0L,
                lastAnalysisTimeLabel = "--",
                lastAnalysisEpochMs = 0L,
                currentRiskLevel = RiskLevel.UNKNOWN,
                assessmentSummary = "Preparing live fraud analysis",
                haryanviTranscript = "",
                englishTranslation = "",
                fraudIndicators = emptyList(),
                flaggedStatements = emptyList(),
                warningMessage = "",
                suggestedQuestions = emptyList(),
                suggestedResponse = "",
                recommendedAction = "",
                timeline = emptyList(),
                pendingDisambiguationCandidates = emptyList(),
                errorMessage = null,
                statusMessage = null,
                backendStatus = "CONNECTING"
            )
        }

        timerJob = serviceScope.launch {
            while (isActive) {
                delay(1000L)
                val now = System.currentTimeMillis()
                val elapsed = ((now - activeCallStartMs) / 1000L).coerceAtLeast(0L)
                val prefs = prefsRepo.getCurrentPreferences()
                val staleThresholdMs = maxOf(prefs.analysisIntervalSeconds * 3000L, 45_000L)

                repo.updateLiveState { state ->
                    if (state.sessionId != newSessionId) return@updateLiveState state
                    val nextCd = (state.nextAnalysisCountdownSec - 1).coerceAtLeast(0)
                    val stale = state.hasCompletedFirstAnalysis &&
                        state.lastAnalysisEpochMs > 0L &&
                        (now - state.lastAnalysisEpochMs) > staleThresholdMs
                    val missingHint = !state.isTestMode &&
                        !state.recordingAvailable &&
                        (now - activeCallStartMs) >= RECORDING_WAIT_HINT_MS
                    state.copy(
                        callDurationSeconds = elapsed,
                        nextAnalysisCountdownSec = nextCd,
                        isAnalysisStale = stale,
                        recordingMissingGuidance = missingHint,
                        recordingStatus = if (missingHint && state.activeRecordingName == null) {
                            "Please enable call recording to start fraud protection."
                        } else {
                            state.recordingStatus
                        }
                    )
                }
            }
        }

        monitoringJob = serviceScope.launch {
            val prefs = prefsRepo.getCurrentPreferences()
            if (prefs.floatingOverlayEnabled) {
                app.callSessionManager.ensureOverlayVisible(prefs)
            }

            if (!prefs.consentGranted) {
                repo.updateLiveState {
                    it.copy(
                        isMonitoring = false,
                        protectionEnabled = false,
                        overlayStage = OverlayStage.PROTECTION_UNAVAILABLE,
                        errorMessage = "Participant consent not granted. Monitoring cancelled."
                    )
                }
                stopSelf()
                return@launch
            }

            if (!testMode && !recordingMonitor.isTreeUriAccessible(prefs.recordingTreeUri)) {
                repo.updateLiveState {
                    it.copy(
                        isMonitoring = false,
                        protectionEnabled = false,
                        recordingAvailable = false,
                        overlayStage = OverlayStage.PROTECTION_UNAVAILABLE,
                        recordingStatus = "Recording directory inaccessible",
                        errorMessage = "Recording folder access was revoked or not configured. Please re-select the folder in Settings."
                    )
                }
                stopSelf()
                return@launch
            }

            val api = ApiClientFactory.create(prefs.backendBaseUrl, prefs.liveApiToken)

            try {
                val startResp = withTimeoutOrNull(15_000L) {
                    api.startLiveSession(
                        LiveSessionStartRequest(
                            sessionId = newSessionId,
                            callDirection = direction,
                            consentObtained = true,
                            callStartTimestamp = Instant.ofEpochMilli(activeCallStartMs).toString(),
                            analysisIntervalSeconds = prefs.analysisIntervalSeconds,
                            isTestMode = testMode
                        )
                    )
                }
                if (startResp == null) {
                    repo.updateLiveState {
                        it.copy(
                            overlayStage = OverlayStage.PROTECTION_UNAVAILABLE,
                            backendStatus = "TIMEOUT",
                            errorMessage = "Unable to connect to the server (timeout)."
                        )
                    }
                    stopSelf()
                    return@launch
                }
                if (!startResp.isSuccessful) {
                    repo.updateLiveState {
                        it.copy(
                            overlayStage = OverlayStage.PROTECTION_UNAVAILABLE,
                            backendStatus = "HTTP_${startResp.code()}",
                            errorMessage = when (startResp.code()) {
                                401 -> "Authentication failed. Check your API Bearer Token in Settings."
                                404 -> "Backend endpoint not found (HTTP 404). Check Server URL."
                                429 -> "Rate limit reached. Please wait a moment and retry."
                                else -> "Backend rejected session start (HTTP ${startResp.code()})."
                            }
                        )
                    }
                    stopSelf()
                    return@launch
                }
                val startBody = startResp.body()
                if (startBody != null && !startBody.aiAvailable && !testMode) {
                    repo.updateLiveState {
                        it.copy(
                            overlayStage = OverlayStage.PROTECTION_UNAVAILABLE,
                            backendStatus = "AI_UNAVAILABLE",
                            statusMessage = "Backend reports live AI unavailable (check GEMINI_API_KEY / APP_MODE=production).",
                            errorMessage = "Live AI analysis is currently unavailable on the server."
                        )
                    }
                } else {
                    repo.updateLiveState { it.copy(backendStatus = "ONLINE") }
                }
            } catch (e: Exception) {
                repo.updateLiveState {
                    it.copy(
                        overlayStage = OverlayStage.PROTECTION_UNAVAILABLE,
                        backendStatus = "OFFLINE",
                        errorMessage = "Unable to connect to the server."
                    )
                }
                stopSelf()
                return@launch
            }

            if (testMode) {
                runSyntheticTestLoop(api, newSessionId, prefs.analysisIntervalSeconds)
                return@launch
            }

            val matcher = RecordingCandidateMatcher(activeCallStartMs)
            var lockedCandidate: RecordingCandidate? = null
            var lastUploadTriggerMs = 0L

            while (isActive && activeSessionId == newSessionId) {
                val override = repo.selectedCandidateOverride.value
                if (override != null && lockedCandidate?.uriString != override.uriString) {
                    matcher.lockCandidate(override.uriString)
                    lockedCandidate = override
                }

                val currentPrefs = prefsRepo.getCurrentPreferences()
                if (!currentPrefs.consentGranted || !currentPrefs.liveMonitoringEnabled) {
                    finalizeAndStop("consent_withdrawn", consentWithdrawn = true)
                    break
                }

                val intervalMs = currentPrefs.analysisIntervalSeconds * 1000L
                val scanResult = recordingMonitor.scanAudioFiles(currentPrefs.recordingTreeUri)
                if (scanResult.isFailure) {
                    repo.updateLiveState {
                        it.copy(
                            recordingAvailable = false,
                            audioActivityLevel = 0f,
                            overlayStage = OverlayStage.PROTECTION_UNAVAILABLE,
                            recordingStatus = "Recording permission revoked",
                            errorMessage = scanResult.exceptionOrNull()?.message ?: "Recording directory unavailable."
                        )
                    }
                    delay(2000L)
                    continue
                }

                when (val discovery = matcher.evaluate(scanResult.getOrDefault(emptyList()))) {
                    is DiscoveryResult.Waiting -> {
                        repo.updateLiveState {
                            it.copy(
                                recordingAvailable = false,
                                audioActivityLevel = 0f,
                                recordingStatus = if (it.recordingMissingGuidance) {
                                    "Please enable call recording to start fraud protection."
                                } else {
                                    discovery.reason
                                }
                            )
                        }
                    }
                    is DiscoveryResult.NeedsUserSelection -> {
                        repo.updateLiveState {
                            it.copy(
                                recordingStatus = "Multiple recordings detected — select active file",
                                pendingDisambiguationCandidates = discovery.candidates
                            )
                        }
                    }
                    is DiscoveryResult.DirectoryUnavailable -> {
                        repo.updateLiveState {
                            it.copy(
                                recordingAvailable = false,
                                audioActivityLevel = 0f,
                                overlayStage = OverlayStage.PROTECTION_UNAVAILABLE,
                                recordingStatus = discovery.reason,
                                errorMessage = discovery.reason
                            )
                        }
                    }
                    is DiscoveryResult.GrowingLocked -> {
                        lockedCandidate = discovery.candidate
                        val normalizedActivity = if (discovery.candidate.growthBytes > 0L) {
                            (discovery.candidate.growthBytes.toFloat() / 32_768f).coerceIn(0.2f, 1.0f)
                        } else {
                            0f
                        }

                        repo.updateLiveState {
                            it.copy(
                                recordingAvailable = true,
                                recordingMissingGuidance = false,
                                activeRecordingName = discovery.candidate.displayName,
                                activeRecordingSizeBytes = discovery.candidate.sizeBytes,
                                audioActivityLevel = normalizedActivity,
                                overlayStage = if (it.errorMessage != null) {
                                    OverlayStage.PROTECTION_UNAVAILABLE
                                } else {
                                    OverlayStage.MONITORING_ACTIVE
                                },
                                recordingStatus = "Monitoring active recording (${discovery.candidate.sizeBytes / 1024} KB)"
                            )
                        }

                        val now = System.currentTimeMillis()
                        val backoffPenaltyMs = if (consecutiveFailureCount > 0) {
                            (1000L * (1 shl consecutiveFailureCount.coerceAtMost(4)))
                        } else {
                            0L
                        }
                        val hasNewData = discovery.candidate.sizeBytes >= (lastUploadedSizeBytes + MIN_GROWTH_DELTA_BYTES)

                        // Never overlap analysis requests or re-upload unchanged audio
                        if (!analysisInFlight.get() &&
                            now - lastUploadTriggerMs >= (intervalMs + backoffPenaltyMs) &&
                            hasNewData &&
                            discovery.candidate.sizeBytes > 0L
                        ) {
                            lastUploadTriggerMs = now
                            repo.updateLiveState {
                                it.copy(
                                    nextAnalysisCountdownSec = currentPrefs.analysisIntervalSeconds,
                                    isAnalysisPending = true
                                )
                            }
                            inFlightUploadJob = serviceScope.launch {
                                if (!analysisInFlight.compareAndSet(false, true)) return@launch
                                try {
                                    processAndUploadCandidate(
                                        candidate = discovery.candidate,
                                        api = api,
                                        sessionId = newSessionId,
                                        isFinal = false
                                    )
                                } finally {
                                    analysisInFlight.set(false)
                                }
                            }
                        }
                    }
                }

                delay(2000L)
            }
        }
    }

    private suspend fun runSyntheticTestLoop(
        api: com.haryanvifraud.guard.network.FraudApiService,
        sessionId: String,
        intervalSeconds: Int
    ) {
        val app = application as FraudGuardApp
        val repo = app.liveMonitoringRepository
        val prefsRepo = app.preferencesRepository
        val testFile = SyntheticGrowingAudioHelper.createOrResetSyntheticWav(this)
        syntheticTestFile = testFile

        while (serviceScope.isActive && activeSessionId == sessionId) {
            SyntheticGrowingAudioHelper.appendSilentAudioSeconds(testFile, intervalSeconds)
            val size = testFile.length()
            val candidate = RecordingCandidate(
                uriString = Uri.fromFile(testFile).toString(),
                displayName = testFile.name,
                sizeBytes = size,
                lastModifiedMs = testFile.lastModified(),
                mimeType = "audio/wav",
                growthBytes = size - lastUploadedSizeBytes.coerceAtLeast(0L)
            )
            repo.updateLiveState {
                it.copy(
                    recordingAvailable = true,
                    recordingMissingGuidance = false,
                    overlayStage = OverlayStage.MONITORING_ACTIVE,
                    activeRecordingName = candidate.displayName,
                    activeRecordingSizeBytes = size,
                    audioActivityLevel = 0.7f,
                    recordingStatus = "DEV TEST MODE: Synthetic file growing (${size / 1024} KB)",
                    nextAnalysisCountdownSec = intervalSeconds,
                    isAnalysisPending = true
                )
            }

            val prefs = prefsRepo.getCurrentPreferences()
            sequenceCounter += 1
            uploadFileToBackend(
                tempFile = testFile,
                mimeType = "audio/wav",
                durationSec = ((System.currentTimeMillis() - activeCallStartMs) / 1000.0),
                api = api,
                sessionId = sessionId,
                seq = sequenceCounter,
                isFinal = false,
                isTestMode = true,
                notificationsEnabled = prefs.notificationsEnabled,
                vibrationEnabled = prefs.vibrationEnabled,
                voiceWarningsEnabled = prefs.voiceWarningsEnabled,
                autoSpeakCritical = prefs.autoSpeakCriticalAlert
            )
            lastUploadedSizeBytes = size
            delay(intervalSeconds * 1000L)
        }
    }

    private suspend fun processAndUploadCandidate(
        candidate: RecordingCandidate,
        api: com.haryanvifraud.guard.network.FraudApiService,
        sessionId: String,
        isFinal: Boolean
    ) {
        if (activeSessionId != sessionId) return
        val app = application as FraudGuardApp
        val repo = app.liveMonitoringRepository
        val prefs = app.preferencesRepository.getCurrentPreferences()

        val seq = ++sequenceCounter
        val snapshot = snapshotExtractor.extractAndValidateSnapshot(
            uriString = candidate.uriString,
            displayName = candidate.displayName,
            sessionId = sessionId,
            sequenceNumber = seq,
            maxSnapshotSizeMb = prefs.maxSnapshotSizeMb
        )

        when (snapshot) {
            is SnapshotResult.Skipped -> {
                repo.updateLiveState {
                    if (it.sessionId != sessionId) return@updateLiveState it
                    it.copy(
                        isAnalysisPending = false,
                        recordingStatus = if (snapshot.isFormatLimitation) {
                            "Format limitation: ${snapshot.reason}"
                        } else {
                            "Skipped snapshot: ${snapshot.reason}"
                        }
                    )
                }
            }
            is SnapshotResult.Error -> {
                repo.updateLiveState {
                    if (it.sessionId != sessionId) return@updateLiveState it
                    it.copy(
                        isAnalysisPending = false,
                        overlayStage = OverlayStage.PROTECTION_UNAVAILABLE,
                        errorMessage = snapshot.reason
                    )
                }
            }
            is SnapshotResult.Ready -> {
                try {
                    val durSec = snapshot.inspection.durationSeconds
                        ?: ((System.currentTimeMillis() - activeCallStartMs) / 1000.0)
                    if (durSec > prefs.maxSnapshotDurationSeconds) {
                        repo.updateLiveState {
                            it.copy(
                                isAnalysisPending = false,
                                statusMessage = "Snapshot duration limit reached (${prefs.maxSnapshotDurationSeconds}s)."
                            )
                        }
                        return
                    }
                    lastUploadedSizeBytes = candidate.sizeBytes
                    uploadFileToBackend(
                        tempFile = snapshot.tempFile,
                        mimeType = snapshot.inspection.mimeType,
                        durationSec = durSec,
                        api = api,
                        sessionId = sessionId,
                        seq = seq,
                        isFinal = isFinal,
                        isTestMode = false,
                        notificationsEnabled = prefs.notificationsEnabled,
                        vibrationEnabled = prefs.vibrationEnabled,
                        voiceWarningsEnabled = prefs.voiceWarningsEnabled,
                        autoSpeakCritical = prefs.autoSpeakCriticalAlert
                    )
                } finally {
                    snapshotExtractor.cleanupSnapshot(snapshot.tempFile)
                }
            }
        }
    }

    private suspend fun uploadFileToBackend(
        tempFile: File,
        mimeType: String,
        durationSec: Double?,
        api: com.haryanvifraud.guard.network.FraudApiService,
        sessionId: String,
        seq: Int,
        isFinal: Boolean,
        isTestMode: Boolean,
        notificationsEnabled: Boolean,
        vibrationEnabled: Boolean,
        voiceWarningsEnabled: Boolean,
        autoSpeakCritical: Boolean
    ) {
        if (activeSessionId != sessionId) return
        val app = application as FraudGuardApp
        val repo = app.liveMonitoringRepository
        val reqFile = tempFile.asRequestBody(mimeType.toMediaTypeOrNull())
        val part = MultipartBody.Part.createFormData("file", tempFile.name, reqFile)
        val seqBody = seq.toString().toRequestBody("text/plain".toMediaTypeOrNull())
        val durBody = durationSec?.toString()?.toRequestBody("text/plain".toMediaTypeOrNull())
        val tsBody = Instant.now().toString().toRequestBody("text/plain".toMediaTypeOrNull())
        val finalBody = isFinal.toString().toRequestBody("text/plain".toMediaTypeOrNull())
        val testBody = isTestMode.toString().toRequestBody("text/plain".toMediaTypeOrNull())

        try {
            val response = withTimeoutOrNull(REQUEST_TIMEOUT_MS) {
                api.analyzeSnapshot(
                    sessionId = sessionId,
                    file = part,
                    sequenceNumber = seqBody,
                    recordingDurationSeconds = durBody,
                    snapshotTimestamp = tsBody,
                    isFinal = finalBody,
                    isTestMode = testBody
                )
            }

            // Discard delayed response if session was cancelled or replaced
            if (activeSessionId != sessionId) return

            if (response == null) {
                consecutiveFailureCount++
                repo.updateLiveState {
                    if (it.sessionId != sessionId) return@updateLiveState it
                    it.copy(
                        isAnalysisPending = false,
                        overlayStage = OverlayStage.PROTECTION_UNAVAILABLE,
                        backendStatus = "TIMEOUT",
                        errorMessage = "Analysis request timed out.",
                        assessmentSummary = "Analysis unavailable"
                    )
                }
                return
            }

            if (!response.isSuccessful) {
                consecutiveFailureCount++
                val msg = when (response.code()) {
                    404 -> "Backend session or endpoint not found (HTTP 404)."
                    429 -> "Rate limit reached; backing off automatically."
                    else -> "Analysis request failed (HTTP ${response.code()})."
                }
                repo.updateLiveState {
                    if (it.sessionId != sessionId) return@updateLiveState it
                    it.copy(
                        isAnalysisPending = false,
                        overlayStage = OverlayStage.PROTECTION_UNAVAILABLE,
                        backendStatus = "HTTP_${response.code()}",
                        errorMessage = msg,
                        assessmentSummary = "Analysis unavailable"
                    )
                }
                return
            }

            val body = response.body() ?: return
            if (body.sessionId != activeSessionId) return

            val risk = RiskLevel.fromString(body.riskLevel)
            val nowMs = System.currentTimeMillis()
            val nowFormatted = DateTimeFormatter.ofPattern("HH:mm:ss")
                .withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(nowMs))

            if (body.analysisStatus == "UNAVAILABLE" || body.analysisStatus == "ERROR") {
                consecutiveFailureCount++
                repo.updateLiveState {
                    if (it.sessionId != sessionId) return@updateLiveState it
                    it.copy(
                        isAnalysisPending = false,
                        currentRiskLevel = RiskLevel.UNKNOWN,
                        overlayStage = OverlayStage.PROTECTION_UNAVAILABLE,
                        backendStatus = body.analysisStatus,
                        assessmentSummary = "Analysis unavailable",
                        errorMessage = body.errorDetail ?: "Live AI analysis unavailable.",
                        lastAnalysisTimeLabel = nowFormatted
                    )
                }
                return
            }

            if (body.analysisStatus == "SKIPPED_STALE") {
                repo.updateLiveState { it.copy(isAnalysisPending = false) }
                return
            }

            consecutiveFailureCount = 0
            val isNewCritical = risk == RiskLevel.HIGH && body.newWarning

            repo.updateLiveState { state ->
                if (state.sessionId != sessionId) return@updateLiveState state
                val newEntry = com.haryanvifraud.guard.models.RiskTimelineEntryDto(
                    sequenceNumber = body.sequenceNumber,
                    timestamp = nowFormatted,
                    recordingDurationSeconds = durationSec,
                    riskLevel = risk.name,
                    summary = body.summary,
                    fraudIndicators = body.fraudIndicators,
                    warning = body.warning,
                    newWarning = body.newWarning,
                    analysisStatus = body.analysisStatus
                )
                state.copy(
                    isAnalysisPending = false,
                    isAnalysisStale = false,
                    hasCompletedFirstAnalysis = true,
                    overlayStage = OverlayStage.MONITORING_ACTIVE,
                    backendStatus = "ONLINE",
                    currentRiskLevel = risk,
                    criticalAlert = isNewCritical || (risk == RiskLevel.HIGH && state.criticalAlert),
                    assessmentSummary = body.summary,
                    haryanviTranscript = body.sourceTranscript.ifBlank { state.haryanviTranscript },
                    englishTranslation = body.transcript.ifBlank { state.englishTranslation },
                    fraudIndicators = body.fraudIndicators,
                    flaggedStatements = body.flaggedStatements,
                    warningMessage = body.warning,
                    suggestedQuestions = body.suggestedQuestions,
                    suggestedResponse = body.suggestedResponse,
                    recommendedAction = body.recommendedAction,
                    timeline = state.timeline + newEntry,
                    lastAnalysisTimeLabel = nowFormatted,
                    lastAnalysisEpochMs = nowMs,
                    errorMessage = null,
                    latencyMs = body.metrics.totalProcessingMs,
                    apiRequestCount = body.metrics.apiRequestCount,
                    totalBytesUploaded = state.totalBytesUploaded + body.metrics.snapshotBytes
                )
            }

            notificationManager.maybeShowRiskNotification(
                riskLevel = risk,
                warningText = body.warning,
                suggestedQuestions = body.suggestedQuestions,
                suggestedResponse = body.suggestedResponse,
                indicators = body.fraudIndicators,
                backendNewWarning = body.newWarning,
                notificationsEnabled = notificationsEnabled,
                vibrationEnabled = vibrationEnabled
            )

            if (isNewCritical && voiceWarningsEnabled && autoSpeakCritical) {
                val spokenText = body.suggestedResponse.ifBlank {
                    com.haryanvifraud.guard.tts.FraudVoiceAlertManager.DEFAULT_CRITICAL_HARYANVI_ALERT
                }
                app.voiceAlertManager.speakCriticalOnce(
                    alertKey = "${sessionId}_${body.warning}",
                    text = spokenText
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (activeSessionId != sessionId) return
            consecutiveFailureCount++
            repo.updateLiveState {
                if (it.sessionId != sessionId) return@updateLiveState it
                it.copy(
                    isAnalysisPending = false,
                    overlayStage = OverlayStage.PROTECTION_UNAVAILABLE,
                    backendStatus = "OFFLINE",
                    assessmentSummary = "Analysis unavailable",
                    errorMessage = "Unable to connect to the server (${e.message ?: "connection lost"})."
                )
            }
        }
    }

    private fun finalizeAndStop(reason: String, consentWithdrawn: Boolean) {
        val sid = activeSessionId
        val app = application as FraudGuardApp
        val repo = app.liveMonitoringRepository
        val prefsRepo = app.preferencesRepository
        val currentState = repo.liveState.value

        activeSessionId = null
        inFlightUploadJob?.cancel()
        monitoringJob?.cancel()
        timerJob?.cancel()
        analysisInFlight.set(false)
        app.voiceAlertManager.stopSpeaking()

        serviceScope.launch {
            try {
                val prefs = prefsRepo.getCurrentPreferences()
                val api = ApiClientFactory.create(prefs.backendBaseUrl, prefs.liveApiToken)

                if (!consentWithdrawn && sid != null && !isTestSession && currentState.activeRecordingName != null) {
                    val override = repo.selectedCandidateOverride.value
                    val candidateUri = override?.uriString ?: run {
                        val scan = recordingMonitor.scanAudioFiles(prefs.recordingTreeUri).getOrNull().orEmpty()
                        scan.firstOrNull { it.displayName == currentState.activeRecordingName }?.uriString
                    }
                    if (candidateUri != null) {
                        delay(1200L)
                        val finalCandidate = RecordingCandidate(
                            uriString = candidateUri,
                            displayName = currentState.activeRecordingName,
                            sizeBytes = currentState.activeRecordingSizeBytes,
                            lastModifiedMs = System.currentTimeMillis(),
                            mimeType = AudioFormatInspector.mimeForExtension(currentState.activeRecordingName)
                        )
                        // Re-enable sid temporarily only for final post-call commit
                        activeSessionId = sid
                        processAndUploadCandidate(finalCandidate, api, sid, isFinal = true)
                        activeSessionId = null
                    }
                }

                if (sid != null) {
                    val endResp = withTimeoutOrNull(10_000L) {
                        api.endLiveSession(
                            sid,
                            LiveSessionEndRequest(
                                reason = reason,
                                consentWithdrawn = consentWithdrawn,
                                deleteImmediately = consentWithdrawn
                            )
                        )
                    }
                    val endBody = endResp?.body()
                    val latest = repo.liveState.value
                    val report = PostCallReport(
                        sessionId = sid,
                        callDurationSeconds = latest.callDurationSeconds,
                        finalRiskLevel = RiskLevel.fromString(endBody?.finalRiskLevel ?: latest.currentRiskLevel.name),
                        summary = endBody?.summary ?: latest.assessmentSummary,
                        flaggedStatements = endBody?.flaggedStatements ?: latest.flaggedStatements,
                        fraudIndicators = endBody?.fraudIndicators ?: latest.fraudIndicators,
                        timeline = endBody?.riskTimeline ?: latest.timeline,
                        recommendedPrecautions = endBody?.recommendedPrecautions ?: listOfNotNull(
                            latest.recommendedAction.takeIf { it.isNotBlank() }
                        ),
                        timestampLabel = DateTimeFormatter.ofPattern("dd MMM, HH:mm")
                            .withZone(ZoneId.systemDefault())
                            .format(Instant.now()),
                        isTestMode = isTestSession
                    )
                    if (!consentWithdrawn) {
                        repo.addPostCallReport(report)
                    }
                }
            } catch (_: Exception) {
                val latest = repo.liveState.value
                if (!consentWithdrawn && sid != null) {
                    repo.addPostCallReport(
                        PostCallReport(
                            sessionId = sid,
                            callDurationSeconds = latest.callDurationSeconds,
                            finalRiskLevel = latest.currentRiskLevel,
                            summary = latest.assessmentSummary,
                            flaggedStatements = latest.flaggedStatements,
                            fraudIndicators = latest.fraudIndicators,
                            timeline = latest.timeline,
                            recommendedPrecautions = listOfNotNull(latest.recommendedAction.takeIf { it.isNotBlank() }),
                            timestampLabel = DateTimeFormatter.ofPattern("dd MMM, HH:mm")
                                .withZone(ZoneId.systemDefault())
                                .format(Instant.now()),
                            isTestMode = isTestSession
                        )
                    )
                }
            } finally {
                snapshotExtractor.cleanupAllCachedSnapshots()
                syntheticTestFile?.delete()
                if (consentWithdrawn) {
                    repo.resetLiveState()
                } else {
                    repo.updateLiveState {
                        it.copy(
                            isMonitoring = false,
                            protectionEnabled = false,
                            overlayStage = OverlayStage.HIDDEN,
                            nextAnalysisCountdownSec = 0,
                            audioActivityLevel = 0f,
                            recordingStatus = "Monitoring stopped"
                        )
                    }
                }
                app.callSessionManager.hideOverlay()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    override fun onDestroy() {
        activeSessionId = null
        inFlightUploadJob?.cancel()
        monitoringJob?.cancel()
        timerJob?.cancel()
        snapshotExtractor.cleanupAllCachedSnapshots()
        serviceScope.cancel()
        super.onDestroy()
    }
}

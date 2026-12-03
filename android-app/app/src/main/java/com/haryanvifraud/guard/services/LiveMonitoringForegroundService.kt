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
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

class LiveMonitoringForegroundService : Service() {

    companion object {
        const val ACTION_START = "com.haryanvifraud.guard.START_MONITORING"
        const val ACTION_STOP = "com.haryanvifraud.guard.STOP_MONITORING"
        const val ACTION_CALL_DISCONNECTED = "com.haryanvifraud.guard.CALL_DISCONNECTED"

        const val EXTRA_DIRECTION = "extra_direction"
        const val EXTRA_CALLER_LABEL = "extra_caller_label"
        const val EXTRA_TEST_MODE = "extra_test_mode"
        const val EXTRA_CONSENT_WITHDRAWN = "extra_consent_withdrawn"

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

    private lateinit var notificationManager: FraudNotificationManager
    private lateinit var recordingMonitor: RecordingMonitor
    private lateinit var snapshotExtractor: SnapshotExtractor

    private var activeSessionId: String? = null
    private var activeCallStartMs: Long = 0L
    private var sequenceCounter: Int = 0
    private var lastUploadedSizeBytes: Long = -1L
    private var isTestSession: Boolean = false
    private var syntheticTestFile: File? = null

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
        monitoringJob?.cancel()
        timerJob?.cancel()

        val app = application as FraudGuardApp
        val repo = app.liveMonitoringRepository
        val prefsRepo = app.preferencesRepository

        notificationManager.resetDeduplication()
        activeSessionId = UUID.randomUUID().toString()
        activeCallStartMs = System.currentTimeMillis()
        sequenceCounter = 0
        lastUploadedSizeBytes = -1L
        isTestSession = testMode
        repo.clearCandidateOverride()

        startForegroundWithNotification(
            if (testMode) "Dev Test Mode active..." else "Scanning recording folder..."
        )

        repo.updateLiveState {
            it.copy(
                isMonitoring = true,
                isTestMode = testMode,
                sessionId = activeSessionId,
                callDirection = direction,
                callerDisplay = callerLabel,
                callDurationSeconds = 0L,
                recordingStatus = if (testMode) "Initializing synthetic growing audio..." else "Searching for active call recording...",
                activeRecordingName = null,
                activeRecordingSizeBytes = 0L,
                currentRiskLevel = RiskLevel.UNKNOWN,
                assessmentSummary = "Monitoring started. Waiting for first audio snapshot...",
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
                statusMessage = null
            )
        }

        timerJob = serviceScope.launch {
            while (isActive) {
                delay(1000L)
                val elapsed = ((System.currentTimeMillis() - activeCallStartMs) / 1000L).coerceAtLeast(0L)
                repo.updateLiveState { state ->
                    val nextCd = (state.nextAnalysisCountdownSec - 1).coerceAtLeast(0)
                    state.copy(
                        callDurationSeconds = elapsed,
                        nextAnalysisCountdownSec = nextCd
                    )
                }
            }
        }

        monitoringJob = serviceScope.launch {
            val prefs = prefsRepo.getCurrentPreferences()
            if (!prefs.consentGranted) {
                repo.updateLiveState {
                    it.copy(
                        isMonitoring = false,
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
                        recordingStatus = "Recording directory inaccessible",
                        errorMessage = "Recording directory access was revoked or not configured. Please re-select the folder in Settings."
                    )
                }
                stopSelf()
                return@launch
            }

            val api = ApiClientFactory.create(prefs.backendBaseUrl, prefs.liveApiToken)
            val sid = activeSessionId!!

            try {
                val startResp = api.startLiveSession(
                    LiveSessionStartRequest(
                        sessionId = sid,
                        callDirection = direction,
                        consentObtained = true,
                        callStartTimestamp = Instant.ofEpochMilli(activeCallStartMs).toString(),
                        analysisIntervalSeconds = prefs.analysisIntervalSeconds,
                        isTestMode = testMode
                    )
                )
                if (!startResp.isSuccessful) {
                    repo.updateLiveState {
                        it.copy(
                            errorMessage = "Backend rejected session start (HTTP ${startResp.code()})."
                        )
                    }
                    stopSelf()
                    return@launch
                }
                val startBody = startResp.body()
                if (startBody != null && !startBody.aiAvailable && !testMode) {
                    repo.updateLiveState {
                        it.copy(
                            statusMessage = "Backend reports live AI unavailable (check GEMINI_API_KEY / APP_MODE=production)."
                        )
                    }
                }
            } catch (e: Exception) {
                repo.updateLiveState {
                    it.copy(
                        errorMessage = "Cannot reach backend server (${e.message ?: "network error"})."
                    )
                }
                stopSelf()
                return@launch
            }

            if (testMode) {
                runSyntheticTestLoop(api, sid, prefs.analysisIntervalSeconds)
                return@launch
            }

            val matcher = RecordingCandidateMatcher(activeCallStartMs)
            var lockedCandidate: RecordingCandidate? = null
            val intervalMs = prefs.analysisIntervalSeconds * 1000L
            var lastUploadTriggerMs = 0L

            while (isActive) {
                // Allow manual user disambiguation if multiple files matched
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

                val scanResult = recordingMonitor.scanAudioFiles(currentPrefs.recordingTreeUri)
                if (scanResult.isFailure) {
                    repo.updateLiveState {
                        it.copy(
                            recordingStatus = "Directory access lost",
                            errorMessage = scanResult.exceptionOrNull()?.message ?: "Directory unavailable."
                        )
                    }
                    delay(2000L)
                    continue
                }

                when (val discovery = matcher.evaluate(scanResult.getOrDefault(emptyList()))) {
                    is DiscoveryResult.Waiting -> {
                        repo.updateLiveState { it.copy(recordingStatus = discovery.reason) }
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
                            it.copy(recordingStatus = discovery.reason, errorMessage = discovery.reason)
                        }
                    }
                    is DiscoveryResult.GrowingLocked -> {
                        lockedCandidate = discovery.candidate
                        repo.updateLiveState {
                            it.copy(
                                activeRecordingName = discovery.candidate.displayName,
                                activeRecordingSizeBytes = discovery.candidate.sizeBytes,
                                recordingStatus = "Monitoring active recording (${discovery.candidate.sizeBytes / 1024} KB)"
                            )
                        }

                        val now = System.currentTimeMillis()
                        if (now - lastUploadTriggerMs >= intervalMs &&
                            discovery.candidate.sizeBytes > lastUploadedSizeBytes &&
                            discovery.candidate.sizeBytes > 0L
                        ) {
                            lastUploadTriggerMs = now
                            repo.updateLiveState {
                                it.copy(nextAnalysisCountdownSec = currentPrefs.analysisIntervalSeconds)
                            }
                            processAndUploadCandidate(
                                candidate = discovery.candidate,
                                api = api,
                                sessionId = sid,
                                isFinal = false
                            )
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

        while (serviceScope.isActive) {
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
                    activeRecordingName = candidate.displayName,
                    activeRecordingSizeBytes = size,
                    recordingStatus = "DEV TEST MODE: Synthetic file growing (${size / 1024} KB)",
                    nextAnalysisCountdownSec = intervalSeconds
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
                vibrationEnabled = prefs.vibrationEnabled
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
                    it.copy(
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
                    it.copy(errorMessage = snapshot.reason)
                }
            }
            is SnapshotResult.Ready -> {
                try {
                    val durSec = snapshot.inspection.durationSeconds
                        ?: ((System.currentTimeMillis() - activeCallStartMs) / 1000.0)
                    if (durSec > prefs.maxSnapshotDurationSeconds) {
                        repo.updateLiveState {
                            it.copy(statusMessage = "Snapshot duration limit reached (${prefs.maxSnapshotDurationSeconds}s).")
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
                        vibrationEnabled = prefs.vibrationEnabled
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
        vibrationEnabled: Boolean
    ) {
        val repo = (application as FraudGuardApp).liveMonitoringRepository
        val reqFile = tempFile.asRequestBody(mimeType.toMediaTypeOrNull())
        val part = MultipartBody.Part.createFormData("file", tempFile.name, reqFile)
        val seqBody = seq.toString().toRequestBody("text/plain".toMediaTypeOrNull())
        val durBody = durationSec?.toString()?.toRequestBody("text/plain".toMediaTypeOrNull())
        val tsBody = Instant.now().toString().toRequestBody("text/plain".toMediaTypeOrNull())
        val finalBody = isFinal.toString().toRequestBody("text/plain".toMediaTypeOrNull())
        val testBody = isTestMode.toString().toRequestBody("text/plain".toMediaTypeOrNull())

        try {
            val response = api.analyzeSnapshot(
                sessionId = sessionId,
                file = part,
                sequenceNumber = seqBody,
                recordingDurationSeconds = durBody,
                snapshotTimestamp = tsBody,
                isFinal = finalBody,
                isTestMode = testBody
            )

            if (!response.isSuccessful) {
                repo.updateLiveState {
                    it.copy(
                        errorMessage = "Analysis request failed (HTTP ${response.code()}).",
                        assessmentSummary = "Analysis unavailable"
                    )
                }
                return
            }

            val body = response.body() ?: return
            val risk = RiskLevel.fromString(body.riskLevel)
            val nowFormatted = DateTimeFormatter.ofPattern("HH:mm:ss")
                .withZone(ZoneId.systemDefault())
                .format(Instant.now())

            if (body.analysisStatus == "UNAVAILABLE" || body.analysisStatus == "ERROR") {
                repo.updateLiveState {
                    it.copy(
                        currentRiskLevel = RiskLevel.UNKNOWN,
                        assessmentSummary = "Analysis unavailable",
                        errorMessage = body.errorDetail ?: "Live AI analysis unavailable.",
                        lastAnalysisTimeLabel = nowFormatted
                    )
                }
                return
            }

            if (body.analysisStatus == "SKIPPED_STALE") {
                return
            }

            repo.updateLiveState { state ->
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
                    currentRiskLevel = risk,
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            repo.updateLiveState {
                it.copy(
                    assessmentSummary = "Analysis unavailable",
                    errorMessage = "Network or analysis timeout: ${e.message ?: "connection lost"}"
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

        monitoringJob?.cancel()
        timerJob?.cancel()

        serviceScope.launch {
            try {
                val prefs = prefsRepo.getCurrentPreferences()
                val api = ApiClientFactory.create(prefs.backendBaseUrl, prefs.liveApiToken)

                // Attempt one final post-call analysis on finalized recording if not consent withdrawn
                if (!consentWithdrawn && sid != null && !isTestSession && currentState.activeRecordingName != null) {
                    val override = repo.selectedCandidateOverride.value
                    val candidateUri = override?.uriString ?: run {
                        val scan = recordingMonitor.scanAudioFiles(prefs.recordingTreeUri).getOrNull().orEmpty()
                        scan.firstOrNull { it.displayName == currentState.activeRecordingName }?.uriString
                    }
                    if (candidateUri != null) {
                        delay(1200L) // Brief wait for OEM recorder to flush finalized moov atom
                        val finalCandidate = RecordingCandidate(
                            uriString = candidateUri,
                            displayName = currentState.activeRecordingName,
                            sizeBytes = currentState.activeRecordingSizeBytes,
                            lastModifiedMs = System.currentTimeMillis(),
                            mimeType = AudioFormatInspector.mimeForExtension(currentState.activeRecordingName)
                        )
                        processAndUploadCandidate(finalCandidate, api, sid, isFinal = true)
                    }
                }

                if (sid != null) {
                    val endResp = api.endLiveSession(
                        sid,
                        LiveSessionEndRequest(
                            reason = reason,
                            consentWithdrawn = consentWithdrawn,
                            deleteImmediately = consentWithdrawn
                        )
                    )
                    val endBody = endResp.body()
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
                repo.updateLiveState {
                    it.copy(
                        isMonitoring = false,
                        nextAnalysisCountdownSec = 0,
                        recordingStatus = if (consentWithdrawn) "Stopped (consent withdrawn)" else "Monitoring stopped"
                    )
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    override fun onDestroy() {
        monitoringJob?.cancel()
        timerJob?.cancel()
        snapshotExtractor.cleanupAllCachedSnapshots()
        serviceScope.cancel()
        super.onDestroy()
    }
}

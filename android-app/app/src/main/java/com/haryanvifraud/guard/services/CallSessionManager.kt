package com.haryanvifraud.guard.services

import android.content.Context
import android.provider.Settings
import com.haryanvifraud.guard.models.CallLifecycleState
import com.haryanvifraud.guard.models.OverlayStage
import com.haryanvifraud.guard.models.RiskLevel
import com.haryanvifraud.guard.repository.LiveMonitoringRepository
import com.haryanvifraud.guard.repository.PreferencesRepository
import com.haryanvifraud.guard.repository.UserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Pure JVM-testable state machine governing per-call consent, overlay stage, and duplicate suppression.
 */
class CallConsentStateMachine {
    var activeCallKey: String? = null
        private set
    private var promptShownForCallKey: String? = null
    private var acceptedForCallKey: String? = null
    private var dismissedForCallKey: String? = null

    sealed class Action {
        data object ShowConsentOverlay : Action()
        data class StartProtectionNow(val direction: String, val callerLabel: String) : Action()
        data object WaitForCallAnswer : Action()
        data object StopProtectionAndHideOverlay : Action()
        data object HideOverlayOnly : Action()
        data object NoOp : Action()
    }

    fun onCallEvent(
        state: CallLifecycleState,
        direction: String,
        callerLabel: String,
        floatingOverlayEnabled: Boolean,
        liveMonitoringEnabled: Boolean,
        askBeforeEachCall: Boolean,
        consentGranted: Boolean,
        isMonitoringAlreadyActive: Boolean
    ): Action {
        return when (state) {
            CallLifecycleState.INCOMING_RINGING -> {
                if (activeCallKey == null) {
                    activeCallKey = UUID.randomUUID().toString()
                }
                val key = activeCallKey!!
                if (!liveMonitoringEnabled || !floatingOverlayEnabled) {
                    return Action.NoOp
                }
                if (dismissedForCallKey == key || acceptedForCallKey == key) {
                    return Action.NoOp
                }
                if (askBeforeEachCall || !consentGranted) {
                    if (promptShownForCallKey != key) {
                        promptShownForCallKey = key
                        Action.ShowConsentOverlay
                    } else {
                        Action.NoOp
                    }
                } else {
                    Action.NoOp
                }
            }
            CallLifecycleState.OUTGOING_DIALING -> {
                if (activeCallKey == null) {
                    activeCallKey = UUID.randomUUID().toString()
                }
                Action.NoOp
            }
            CallLifecycleState.CALL_ACTIVE -> {
                if (activeCallKey == null) {
                    activeCallKey = UUID.randomUUID().toString()
                }
                val key = activeCallKey!!
                if (dismissedForCallKey == key) {
                    return Action.NoOp
                }
                if (acceptedForCallKey == key) {
                    return if (!isMonitoringAlreadyActive) {
                        Action.StartProtectionNow(direction, callerLabel)
                    } else {
                        Action.NoOp
                    }
                }
                if (!liveMonitoringEnabled) {
                    return Action.NoOp
                }
                if (askBeforeEachCall || !consentGranted) {
                    if (floatingOverlayEnabled && promptShownForCallKey != key) {
                        promptShownForCallKey = key
                        Action.ShowConsentOverlay
                    } else {
                        Action.NoOp
                    }
                } else {
                    if (!isMonitoringAlreadyActive) {
                        acceptedForCallKey = key
                        Action.StartProtectionNow(direction, callerLabel)
                    } else {
                        Action.NoOp
                    }
                }
            }
            CallLifecycleState.DISCONNECTED, CallLifecycleState.IDLE -> {
                val hadCall = activeCallKey != null || isMonitoringAlreadyActive
                activeCallKey = null
                promptShownForCallKey = null
                acceptedForCallKey = null
                dismissedForCallKey = null
                if (isMonitoringAlreadyActive) {
                    Action.StopProtectionAndHideOverlay
                } else if (hadCall) {
                    Action.HideOverlayOnly
                } else {
                    Action.NoOp
                }
            }
        }
    }

    fun onUserAccepted(currentCallState: CallLifecycleState, direction: String, callerLabel: String): Action {
        if (activeCallKey == null) {
            activeCallKey = UUID.randomUUID().toString()
        }
        acceptedForCallKey = activeCallKey
        dismissedForCallKey = null
        return if (currentCallState == CallLifecycleState.INCOMING_RINGING) {
            Action.WaitForCallAnswer
        } else {
            Action.StartProtectionNow(direction, callerLabel)
        }
    }

    fun onUserDismissed() {
        val key = activeCallKey ?: UUID.randomUUID().toString().also { activeCallKey = it }
        dismissedForCallKey = key
        acceptedForCallKey = null
    }
}

class CallSessionManager(
    private val context: Context,
    private val preferencesRepository: PreferencesRepository,
    private val liveRepository: LiveMonitoringRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val stateMachine = CallConsentStateMachine()

    fun handleCallEvent(event: CallEventSnapshot) {
        scope.launch {
            val prefs = preferencesRepository.getCurrentPreferences()
            val live = liveRepository.liveState.value
            val action = stateMachine.onCallEvent(
                state = event.state,
                direction = event.direction,
                callerLabel = event.callerLabel,
                floatingOverlayEnabled = prefs.floatingOverlayEnabled,
                liveMonitoringEnabled = prefs.liveMonitoringEnabled,
                askBeforeEachCall = prefs.askBeforeProtectingEachCall,
                consentGranted = prefs.consentGranted,
                isMonitoringAlreadyActive = live.isMonitoring && !live.isTestMode
            )

            liveRepository.updateLiveState {
                it.copy(
                    callState = event.state,
                    callDirection = if (event.direction != "UNKNOWN") event.direction else it.callDirection,
                    callerDisplay = if (event.callerLabel != "Unknown") event.callerLabel else it.callerDisplay
                )
            }

            when (action) {
                is CallConsentStateMachine.Action.ShowConsentOverlay -> {
                    liveRepository.updateLiveState {
                        it.copy(
                            overlayStage = OverlayStage.CONSENT_PROMPT,
                            protectionEnabled = false,
                            currentRiskLevel = RiskLevel.UNKNOWN,
                            errorMessage = null
                        )
                    }
                    ensureOverlayVisible(prefs)
                }
                is CallConsentStateMachine.Action.StartProtectionNow -> {
                    startMonitoringWithOverlay(action.direction, action.callerLabel, isTestMode = false, prefs = prefs)
                }
                is CallConsentStateMachine.Action.StopProtectionAndHideOverlay -> {
                    if (!live.isTestMode) {
                        LiveMonitoringForegroundService.notifyCallDisconnected(context)
                    }
                    hideOverlay()
                }
                is CallConsentStateMachine.Action.HideOverlayOnly -> {
                    liveRepository.updateLiveState {
                        it.copy(
                            overlayStage = OverlayStage.HIDDEN,
                            protectionEnabled = false
                        )
                    }
                    hideOverlay()
                }
                is CallConsentStateMachine.Action.WaitForCallAnswer,
                is CallConsentStateMachine.Action.NoOp -> Unit
            }
        }
    }

    fun onUserStartProtectionFromOverlay() {
        scope.launch {
            val prefs = preferencesRepository.getCurrentPreferences()
            if (!prefs.consentGranted) {
                preferencesRepository.saveMonitoringSettings(
                    enabled = true,
                    intervalSeconds = prefs.analysisIntervalSeconds,
                    notificationsEnabled = prefs.notificationsEnabled,
                    vibrationEnabled = prefs.vibrationEnabled,
                    consentGranted = true
                )
            }
            val current = liveRepository.liveState.value
            val action = stateMachine.onUserAccepted(
                currentCallState = current.callState,
                direction = current.callDirection,
                callerLabel = current.callerDisplay
            )
            when (action) {
                is CallConsentStateMachine.Action.WaitForCallAnswer -> {
                    liveRepository.updateLiveState {
                        it.copy(
                            protectionEnabled = true,
                            overlayStage = OverlayStage.WAITING_FOR_RECORDING,
                            recordingStatus = "Protection enabled — waiting for call to connect...",
                            currentRiskLevel = RiskLevel.UNKNOWN
                        )
                    }
                }
                is CallConsentStateMachine.Action.StartProtectionNow -> {
                    startMonitoringWithOverlay(action.direction, action.callerLabel, isTestMode = false, prefs = prefs)
                }
                else -> Unit
            }
        }
    }

    fun onUserNotNowFromOverlay() {
        stateMachine.onUserDismissed()
        liveRepository.updateLiveState {
            it.copy(
                overlayStage = OverlayStage.HIDDEN,
                protectionEnabled = false
            )
        }
        hideOverlay()
    }

    fun onUserStopProtection(withdrawConsent: Boolean = false) {
        scope.launch {
            stateMachine.onUserDismissed()
            if (withdrawConsent) {
                preferencesRepository.withdrawConsent()
            }
            LiveMonitoringForegroundService.stopMonitoring(context, consentWithdrawn = withdrawConsent)
            liveRepository.updateLiveState {
                it.copy(
                    overlayStage = OverlayStage.HIDDEN,
                    protectionEnabled = false
                )
            }
            hideOverlay()
        }
    }

    fun startManualOrTestMonitoring(isTestMode: Boolean) {
        scope.launch {
            val prefs = preferencesRepository.getCurrentPreferences()
            val dir = if (isTestMode) "DEV_TEST" else "MANUAL"
            val label = if (isTestMode) "Synthetic Growing WAV Test" else "Manual Live Monitoring"
            startMonitoringWithOverlay(dir, label, isTestMode = isTestMode, prefs = prefs)
        }
    }

    fun retryMonitoring() {
        val current = liveRepository.liveState.value
        startManualOrTestMonitoring(isTestMode = current.isTestMode)
    }

    private fun startMonitoringWithOverlay(
        direction: String,
        callerLabel: String,
        isTestMode: Boolean,
        prefs: UserPreferences
    ) {
        liveRepository.updateLiveState {
            it.copy(
                protectionEnabled = true,
                overlayStage = OverlayStage.WAITING_FOR_RECORDING,
                errorMessage = null
            )
        }
        try {
            LiveMonitoringForegroundService.startMonitoring(
                context = context,
                direction = direction,
                callerLabel = callerLabel,
                isTestMode = isTestMode
            )
        } catch (_: Exception) {
            liveRepository.updateLiveState {
                it.copy(
                    overlayStage = OverlayStage.PROTECTION_UNAVAILABLE,
                    errorMessage = "Android restricted background monitoring start. Open Haryanvi Fraud Guard to start manually."
                )
            }
        }
        ensureOverlayVisible(prefs)
    }

    fun ensureOverlayVisible(prefs: UserPreferences) {
        if (!prefs.floatingOverlayEnabled) return
        if (!Settings.canDrawOverlays(context)) return
        try {
            CallOverlayService.showOrUpdate(context)
        } catch (_: Exception) {
            // Gracefully fall back to in-app UI & notifications if OS blocks background service start
        }
    }

    fun hideOverlay() {
        try {
            CallOverlayService.hide(context)
        } catch (_: Exception) {
        }
    }
}

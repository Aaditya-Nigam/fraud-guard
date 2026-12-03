package com.haryanvifraud.guard

import android.app.Application
import com.haryanvifraud.guard.models.CallLifecycleState
import com.haryanvifraud.guard.notifications.FraudNotificationManager
import com.haryanvifraud.guard.repository.LiveMonitoringRepository
import com.haryanvifraud.guard.repository.PreferencesRepository
import com.haryanvifraud.guard.services.CallStateMonitor
import com.haryanvifraud.guard.services.LiveMonitoringForegroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class FraudGuardApp : Application() {

    lateinit var preferencesRepository: PreferencesRepository
        private set
    lateinit var liveMonitoringRepository: LiveMonitoringRepository
        private set
    lateinit var callStateMonitor: CallStateMonitor
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        preferencesRepository = PreferencesRepository(this)
        liveMonitoringRepository = LiveMonitoringRepository()
        callStateMonitor = CallStateMonitor(this)

        FraudNotificationManager(this).ensureChannels()
        callStateMonitor.startObserving()

        appScope.launch {
            callStateMonitor.callEvents
                .distinctUntilChanged { a, b -> a.state == b.state && a.timestampMs == b.timestampMs }
                .collect { event ->
                    val prefs = preferencesRepository.getCurrentPreferences()
                    when (event.state) {
                        CallLifecycleState.CALL_ACTIVE -> {
                            if (prefs.liveMonitoringEnabled &&
                                prefs.consentGranted &&
                                prefs.recordingTreeUri.isNotBlank() &&
                                !liveMonitoringRepository.liveState.value.isMonitoring
                            ) {
                                try {
                                    LiveMonitoringForegroundService.startMonitoring(
                                        context = this@FraudGuardApp,
                                        direction = event.direction,
                                        callerLabel = event.callerLabel,
                                        isTestMode = false
                                    )
                                } catch (_: Exception) {
                                    // Android 12+ background FGS restriction fallback:
                                    // User can launch from Incoming Call / Home Dashboard manually.
                                }
                            }
                        }
                        CallLifecycleState.DISCONNECTED -> {
                            if (liveMonitoringRepository.liveState.value.isMonitoring &&
                                !liveMonitoringRepository.liveState.value.isTestMode
                            ) {
                                LiveMonitoringForegroundService.notifyCallDisconnected(this@FraudGuardApp)
                            }
                        }
                        else -> Unit
                    }
                }
        }
    }
}

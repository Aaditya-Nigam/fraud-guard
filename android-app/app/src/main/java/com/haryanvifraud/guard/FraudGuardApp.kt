package com.haryanvifraud.guard

import android.app.Application
import com.haryanvifraud.guard.notifications.FraudNotificationManager
import com.haryanvifraud.guard.repository.LiveMonitoringRepository
import com.haryanvifraud.guard.repository.PreferencesRepository
import com.haryanvifraud.guard.services.CallSessionManager
import com.haryanvifraud.guard.services.CallStateMonitor
import com.haryanvifraud.guard.tts.FraudVoiceAlertManager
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
    lateinit var callSessionManager: CallSessionManager
        private set
    lateinit var voiceAlertManager: FraudVoiceAlertManager
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        preferencesRepository = PreferencesRepository(this)
        liveMonitoringRepository = LiveMonitoringRepository()
        callStateMonitor = CallStateMonitor(this)
        callSessionManager = CallSessionManager(this, preferencesRepository, liveMonitoringRepository)
        voiceAlertManager = FraudVoiceAlertManager(this)

        FraudNotificationManager(this).ensureChannels()
        callStateMonitor.startObserving()

        appScope.launch {
            callStateMonitor.callEvents
                .distinctUntilChanged { a, b -> a.state == b.state && a.timestampMs == b.timestampMs }
                .collect { event ->
                    callSessionManager.handleCallEvent(event)
                }
        }
    }
}

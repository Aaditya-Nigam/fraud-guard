package com.haryanvifraud.guard.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "fraud_guard_prefs")

data class UserPreferences(
    val onboardingCompleted: Boolean = false,
    val recordingTreeUri: String = "",
    val backendBaseUrl: String = "http://10.0.2.2:8000",
    val liveApiToken: String = "",
    val liveMonitoringEnabled: Boolean = true,
    val analysisIntervalSeconds: Int = 10,
    val notificationsEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val consentGranted: Boolean = false,
    val preferredLanguage: String = "Haryanvi / Hindi",
    val maxSnapshotSizeMb: Int = 15,
    val maxSnapshotDurationSeconds: Int = 1800,
    val retentionHours: Int = 24,
    // Floating Call Overlay & Voice Alerts
    val floatingOverlayEnabled: Boolean = true,
    val askBeforeProtectingEachCall: Boolean = true,
    val overlayDefaultExpanded: Boolean = true,
    val autoExpandOnHighRisk: Boolean = true,
    val voiceWarningsEnabled: Boolean = true,
    val autoSpeakCriticalAlert: Boolean = false,
    val overlayNormalizedY: Float = 0.22f
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val RECORDING_TREE_URI = stringPreferencesKey("recording_tree_uri")
        val BACKEND_BASE_URL = stringPreferencesKey("backend_base_url")
        val LIVE_API_TOKEN = stringPreferencesKey("live_api_token")
        val LIVE_MONITORING_ENABLED = booleanPreferencesKey("live_monitoring_enabled")
        val ANALYSIS_INTERVAL_SECONDS = intPreferencesKey("analysis_interval_seconds")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
        val CONSENT_GRANTED = booleanPreferencesKey("consent_granted")
        val PREFERRED_LANGUAGE = stringPreferencesKey("preferred_language")
        val MAX_SNAPSHOT_SIZE_MB = intPreferencesKey("max_snapshot_size_mb")
        val MAX_SNAPSHOT_DURATION_SEC = intPreferencesKey("max_snapshot_duration_sec")
        val RETENTION_HOURS = intPreferencesKey("retention_hours")
        val LAST_UPDATED_MS = longPreferencesKey("last_updated_ms")

        val FLOATING_OVERLAY_ENABLED = booleanPreferencesKey("floating_overlay_enabled")
        val ASK_BEFORE_PROTECTING = booleanPreferencesKey("ask_before_protecting")
        val OVERLAY_DEFAULT_EXPANDED = booleanPreferencesKey("overlay_default_expanded")
        val AUTO_EXPAND_HIGH_RISK = booleanPreferencesKey("auto_expand_high_risk")
        val VOICE_WARNINGS_ENABLED = booleanPreferencesKey("voice_warnings_enabled")
        val AUTO_SPEAK_CRITICAL = booleanPreferencesKey("auto_speak_critical")
        val OVERLAY_NORMALIZED_Y = floatPreferencesKey("overlay_normalized_y")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            recordingTreeUri = prefs[Keys.RECORDING_TREE_URI] ?: "",
            backendBaseUrl = prefs[Keys.BACKEND_BASE_URL] ?: "http://10.0.2.2:8000",
            liveApiToken = prefs[Keys.LIVE_API_TOKEN] ?: "",
            liveMonitoringEnabled = prefs[Keys.LIVE_MONITORING_ENABLED] ?: true,
            analysisIntervalSeconds = (prefs[Keys.ANALYSIS_INTERVAL_SECONDS] ?: 10).coerceIn(5, 15),
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            vibrationEnabled = prefs[Keys.VIBRATION_ENABLED] ?: true,
            consentGranted = prefs[Keys.CONSENT_GRANTED] ?: false,
            preferredLanguage = prefs[Keys.PREFERRED_LANGUAGE] ?: "Haryanvi / Hindi",
            maxSnapshotSizeMb = prefs[Keys.MAX_SNAPSHOT_SIZE_MB] ?: 15,
            maxSnapshotDurationSeconds = prefs[Keys.MAX_SNAPSHOT_DURATION_SEC] ?: 1800,
            retentionHours = prefs[Keys.RETENTION_HOURS] ?: 24,
            floatingOverlayEnabled = prefs[Keys.FLOATING_OVERLAY_ENABLED] ?: true,
            askBeforeProtectingEachCall = prefs[Keys.ASK_BEFORE_PROTECTING] ?: true,
            overlayDefaultExpanded = prefs[Keys.OVERLAY_DEFAULT_EXPANDED] ?: true,
            autoExpandOnHighRisk = prefs[Keys.AUTO_EXPAND_HIGH_RISK] ?: true,
            voiceWarningsEnabled = prefs[Keys.VOICE_WARNINGS_ENABLED] ?: true,
            autoSpeakCriticalAlert = prefs[Keys.AUTO_SPEAK_CRITICAL] ?: false,
            overlayNormalizedY = (prefs[Keys.OVERLAY_NORMALIZED_Y] ?: 0.22f).coerceIn(0.05f, 0.78f)
        )
    }

    suspend fun getCurrentPreferences(): UserPreferences = preferencesFlow.first()

    suspend fun saveRecordingTreeUri(uri: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.RECORDING_TREE_URI] = uri
            prefs[Keys.LAST_UPDATED_MS] = System.currentTimeMillis()
        }
    }

    suspend fun saveBackendSettings(baseUrl: String, apiToken: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.BACKEND_BASE_URL] = baseUrl.trim().trimEnd('/')
            prefs[Keys.LIVE_API_TOKEN] = apiToken.trim()
            prefs[Keys.LAST_UPDATED_MS] = System.currentTimeMillis()
        }
    }

    suspend fun saveMonitoringSettings(
        enabled: Boolean,
        intervalSeconds: Int,
        notificationsEnabled: Boolean,
        vibrationEnabled: Boolean,
        consentGranted: Boolean
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LIVE_MONITORING_ENABLED] = enabled
            prefs[Keys.ANALYSIS_INTERVAL_SECONDS] = intervalSeconds.coerceIn(5, 15)
            prefs[Keys.NOTIFICATIONS_ENABLED] = notificationsEnabled
            prefs[Keys.VIBRATION_ENABLED] = vibrationEnabled
            prefs[Keys.CONSENT_GRANTED] = consentGranted
            prefs[Keys.LAST_UPDATED_MS] = System.currentTimeMillis()
        }
    }

    suspend fun saveOverlayAndVoiceSettings(
        floatingOverlayEnabled: Boolean,
        askBeforeProtectingEachCall: Boolean,
        overlayDefaultExpanded: Boolean,
        autoExpandOnHighRisk: Boolean,
        voiceWarningsEnabled: Boolean,
        autoSpeakCriticalAlert: Boolean
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.FLOATING_OVERLAY_ENABLED] = floatingOverlayEnabled
            prefs[Keys.ASK_BEFORE_PROTECTING] = askBeforeProtectingEachCall
            prefs[Keys.OVERLAY_DEFAULT_EXPANDED] = overlayDefaultExpanded
            prefs[Keys.AUTO_EXPAND_HIGH_RISK] = autoExpandOnHighRisk
            prefs[Keys.VOICE_WARNINGS_ENABLED] = voiceWarningsEnabled
            prefs[Keys.AUTO_SPEAK_CRITICAL] = autoSpeakCriticalAlert
            prefs[Keys.LAST_UPDATED_MS] = System.currentTimeMillis()
        }
    }

    suspend fun saveOverlayNormalizedY(normalizedY: Float) {
        context.dataStore.edit { prefs ->
            prefs[Keys.OVERLAY_NORMALIZED_Y] = normalizedY.coerceIn(0.05f, 0.78f)
        }
    }

    suspend fun resetOverlayPosition() {
        context.dataStore.edit { prefs ->
            prefs[Keys.OVERLAY_NORMALIZED_Y] = 0.22f
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_COMPLETED] = completed
        }
    }

    suspend fun updateLimits(maxSizeMb: Int, maxDurationSec: Int, language: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.MAX_SNAPSHOT_SIZE_MB] = maxSizeMb.coerceIn(1, 20)
            prefs[Keys.MAX_SNAPSHOT_DURATION_SEC] = maxDurationSec.coerceIn(60, 3600)
            prefs[Keys.PREFERRED_LANGUAGE] = language
        }
    }

    suspend fun withdrawConsent() {
        context.dataStore.edit { prefs ->
            prefs[Keys.CONSENT_GRANTED] = false
            prefs[Keys.LIVE_MONITORING_ENABLED] = false
        }
    }
}

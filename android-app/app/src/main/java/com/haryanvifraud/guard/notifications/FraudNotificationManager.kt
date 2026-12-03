package com.haryanvifraud.guard.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.haryanvifraud.guard.MainActivity
import com.haryanvifraud.guard.models.RiskLevel

/**
 * Pure JVM-testable deduplicator preventing notification spam across polling intervals.
 */
class WarningDeduplicator {
    private var lastNotifiedRisk: RiskLevel = RiskLevel.UNKNOWN
    private val notifiedWarnings = mutableSetOf<String>()
    private val notifiedIndicators = mutableSetOf<String>()

    fun reset() {
        lastNotifiedRisk = RiskLevel.UNKNOWN
        notifiedWarnings.clear()
        notifiedIndicators.clear()
    }

    fun shouldNotify(
        riskLevel: RiskLevel,
        warningText: String,
        indicators: List<String>,
        backendNewWarningFlag: Boolean
    ): Boolean {
        if (riskLevel != RiskLevel.MEDIUM && riskLevel != RiskLevel.HIGH) {
            return false
        }

        val escalated = riskLevel.ordinal > lastNotifiedRisk.ordinal
        val cleanWarning = warningText.trim().lowercase()
        val hasNewIndicator = indicators.any {
            val norm = it.trim().lowercase()
            norm.isNotEmpty() && norm !in notifiedIndicators
        }
        val warningIsNew = cleanWarning.isNotEmpty() && cleanWarning !in notifiedWarnings

        val notify = escalated || (backendNewWarningFlag && (hasNewIndicator || warningIsNew))
        if (notify) {
            if (riskLevel.ordinal > lastNotifiedRisk.ordinal) {
                lastNotifiedRisk = riskLevel
            }
            if (cleanWarning.isNotEmpty()) {
                notifiedWarnings.add(cleanWarning)
            }
            indicators.forEach {
                val norm = it.trim().lowercase()
                if (norm.isNotEmpty()) notifiedIndicators.add(norm)
            }
        }
        return notify
    }
}

class FraudNotificationManager(private val context: Context) {

    companion object {
        const val CHANNEL_ONGOING = "fraud_guard_ongoing"
        const val CHANNEL_MEDIUM_CAUTION = "fraud_guard_medium_caution"
        const val CHANNEL_HIGH_WARNING = "fraud_guard_high_warning"

        const val NOTIF_ID_ONGOING = 1001
        const val NOTIF_ID_RISK_ALERT = 1002

        const val ACTION_STOP_MONITORING = "com.haryanvifraud.guard.ACTION_STOP_MONITORING"
    }

    private val deduplicator = WarningDeduplicator()

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val ongoingChannel = NotificationChannel(
            CHANNEL_ONGOING,
            "Active Call Monitoring",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Visible indicator when call fraud monitoring is active"
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val mediumChannel = NotificationChannel(
            CHANNEL_MEDIUM_CAUTION,
            "Medium Risk Caution",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Caution alerts for potentially suspicious call patterns"
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }

        val highChannel = NotificationChannel(
            CHANNEL_HIGH_WARNING,
            "High Risk Fraud Warnings",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Prominent fraud alerts when OTP or financial coercion is detected"
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }

        manager.createNotificationChannel(ongoingChannel)
        manager.createNotificationChannel(mediumChannel)
        manager.createNotificationChannel(highChannel)
    }

    fun resetDeduplication() {
        deduplicator.reset()
    }

    fun buildOngoingNotification(
        statusText: String,
        stopPendingIntent: PendingIntent
    ): Notification {
        ensureChannels()
        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("navigate_to", "live")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_ONGOING)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("Fraud Guard Monitoring Active")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop Monitoring", stopPendingIntent)
            .build()
    }

    fun maybeShowRiskNotification(
        riskLevel: RiskLevel,
        warningText: String,
        suggestedQuestions: List<String>,
        suggestedResponse: String,
        indicators: List<String>,
        backendNewWarning: Boolean,
        notificationsEnabled: Boolean,
        vibrationEnabled: Boolean
    ) {
        if (!notificationsEnabled) return
        if (!deduplicator.shouldNotify(riskLevel, warningText, indicators, backendNewWarning)) {
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannels()

        val channelId = if (riskLevel == RiskLevel.HIGH) CHANNEL_HIGH_WARNING else CHANNEL_MEDIUM_CAUTION
        val title = if (riskLevel == RiskLevel.HIGH) {
            "HIGH RISK: Potential Fraud Detected"
        } else {
            "CAUTION: Suspicious Call Pattern"
        }

        val body = buildString {
            append(
                warningText.ifBlank {
                    if (riskLevel == RiskLevel.HIGH) {
                        "Potential fraud detected. Do not share OTP or confidential details."
                    } else {
                        "Caller shows urgency or unverified claims. Verify independently."
                    }
                }
            )
            if (suggestedResponse.isNotBlank()) {
                append("\nSafe response: $suggestedResponse")
            } else if (suggestedQuestions.isNotEmpty()) {
                append("\nAsk: ${suggestedQuestions.first()}")
            }
        }

        val openIntent = PendingIntent.getActivity(
            context,
            10,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("navigate_to", "live")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Lock-screen safe public version (never leaks transcript or conversation details)
        val publicNotification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(title)
            .setContentText("Unlock device to view fraud protection guidance.")
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(title)
            .setContentText(warningText.ifBlank { "Tap to view live fraud analysis." })
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(
                if (riskLevel == RiskLevel.HIGH) {
                    NotificationCompat.PRIORITY_HIGH
                } else {
                    NotificationCompat.PRIORITY_DEFAULT
                }
            )
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicNotification)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()

        NotificationManagerCompat.from(context).notify(NOTIF_ID_RISK_ALERT, notification)

        if (riskLevel == RiskLevel.HIGH && vibrationEnabled) {
            triggerWarningVibration()
        }
    }

    private fun triggerWarningVibration() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(
                    VibrationEffect.createWaveform(longArrayOf(0, 250, 120, 350), -1)
                )
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                vibrator.vibrate(
                    VibrationEffect.createWaveform(longArrayOf(0, 250, 120, 350), -1)
                )
            }
        } catch (_: Exception) {
        }
    }
}

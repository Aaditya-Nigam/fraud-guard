package com.haryanvifraud.guard.services

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import androidx.annotation.RequiresApi
import com.haryanvifraud.guard.FraudGuardApp

/**
 * Supported Android CallScreeningService (API 29+).
 * Note: CallScreeningService alone does NOT provide full call lifecycle or call audio;
 * it signals incoming/outgoing call initiation while leaving the device's default dialer intact.
 */
@RequiresApi(Build.VERSION_CODES.Q)
class CallMonitorScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        val direction = if (callDetails.callDirection == Call.Details.DIRECTION_OUTGOING) {
            "OUTGOING"
        } else {
            "INCOMING"
        }
        val handle = callDetails.handle?.schemeSpecificPart ?: "Unknown"

        try {
            val app = application as? FraudGuardApp
            app?.callStateMonitor?.reportIncomingFromScreening(direction, handle)
        } catch (_: Exception) {
        }

        // Never block, reject, or interfere with the user's call
        respondToCall(
            callDetails,
            CallResponse.Builder()
                .setDisallowCall(false)
                .setRejectCall(false)
                .setSilenceCall(false)
                .setSkipCallLog(false)
                .setSkipNotification(false)
                .build()
        )
    }
}

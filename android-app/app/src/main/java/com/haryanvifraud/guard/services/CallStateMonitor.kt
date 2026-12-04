package com.haryanvifraud.guard.services

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.haryanvifraud.guard.models.CallLifecycleState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CallEventSnapshot(
    val state: CallLifecycleState = CallLifecycleState.IDLE,
    val direction: String = "UNKNOWN",
    val callerLabel: String = "Unknown",
    val timestampMs: Long = 0L
)

class CallStateMonitor(private val context: Context) {

    private val telephonyManager =
        context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager

    private val _callEvents = MutableStateFlow(CallEventSnapshot())
    val callEvents: StateFlow<CallEventSnapshot> = _callEvents.asStateFlow()

    private var registered = false
    private var api31Callback: Any? = null
    @Suppress("DEPRECATION")
    private var legacyListener: PhoneStateListener? = null

    fun hasReadPhoneStatePermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun startObserving() {
        if (registered || telephonyManager == null || !hasReadPhoneStatePermission()) return

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(state: Int) {
                        handleTelephonyState(state)
                    }
                }
                telephonyManager.registerTelephonyCallback(context.mainExecutor, cb)
                api31Callback = cb
                registered = true
            } else {
                @Suppress("DEPRECATION")
                val listener = object : PhoneStateListener() {
                    @Deprecated("Deprecated in Java")
                    override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                        handleTelephonyState(state)
                    }
                }
                @Suppress("DEPRECATION")
                telephonyManager.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
                legacyListener = listener
                registered = true
            }
        } catch (_: SecurityException) {
            registered = false
        }
    }

    fun stopObserving() {
        if (!registered || telephonyManager == null) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (api31Callback as? TelephonyCallback)?.let {
                    telephonyManager.unregisterTelephonyCallback(it)
                }
                api31Callback = null
            } else {
                @Suppress("DEPRECATION")
                legacyListener?.let {
                    telephonyManager.listen(it, PhoneStateListener.LISTEN_NONE)
                }
                legacyListener = null
            }
        } catch (_: Exception) {
        } finally {
            registered = false
        }
    }

    fun reportIncomingFromScreening(direction: String, handleLabel: String) {
        val current = _callEvents.value
        // Do not overwrite an ongoing active call with a secondary call-waiting screening callback
        if (current.state == CallLifecycleState.CALL_ACTIVE) {
            return
        }
        _callEvents.value = CallEventSnapshot(
            state = if (direction == "OUTGOING") CallLifecycleState.OUTGOING_DIALING else CallLifecycleState.INCOMING_RINGING,
            direction = direction,
            callerLabel = handleLabel.ifBlank { "Unknown Caller" },
            timestampMs = System.currentTimeMillis()
        )
    }

    private fun handleTelephonyState(state: Int) {
        val current = _callEvents.value
        val now = System.currentTimeMillis()
        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> {
                // Ignore duplicate RINGING callbacks or call-waiting RINGING while a call is already active
                if (current.state == CallLifecycleState.INCOMING_RINGING ||
                    current.state == CallLifecycleState.CALL_ACTIVE
                ) {
                    return
                }
                _callEvents.value = CallEventSnapshot(
                    state = CallLifecycleState.INCOMING_RINGING,
                    direction = "INCOMING",
                    callerLabel = current.callerLabel,
                    timestampMs = now
                )
            }
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                if (current.state == CallLifecycleState.CALL_ACTIVE) {
                    return
                }
                val dir = if (current.state == CallLifecycleState.INCOMING_RINGING) {
                    "INCOMING"
                } else if (current.direction == "UNKNOWN") {
                    "OUTGOING"
                } else {
                    current.direction
                }
                _callEvents.value = CallEventSnapshot(
                    state = CallLifecycleState.CALL_ACTIVE,
                    direction = dir,
                    callerLabel = current.callerLabel,
                    timestampMs = now
                )
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                if (current.state != CallLifecycleState.IDLE &&
                    current.state != CallLifecycleState.DISCONNECTED
                ) {
                    _callEvents.value = CallEventSnapshot(
                        state = CallLifecycleState.DISCONNECTED,
                        direction = current.direction,
                        callerLabel = current.callerLabel,
                        timestampMs = now
                    )
                }
            }
        }
    }
}

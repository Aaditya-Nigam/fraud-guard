package com.haryanvifraud.guard.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID

class FraudVoiceAlertManager(private val context: Context) {

    companion object {
        const val DEFAULT_CRITICAL_HARYANVI_ALERT =
            "सावधान! यो कॉल धोखाधड़ी की हो सके है। अपना ओटीपी, पिन या पासवर्ड मत बताइयो और फोन काट दियो।"
    }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var tts: TextToSpeech? = null
    @Volatile
    private var isReady: Boolean = false
    private var pendingText: String? = null
    private var activeFocusRequest: AudioFocusRequest? = null
    private var lastAutoSpokenKey: String = ""

    private val speechAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    fun resetSessionAlerts() {
        lastAutoSpokenKey = ""
        stopSpeaking()
    }

    fun speakManual(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        speakInternal(clean)
    }

    fun speakCriticalOnce(alertKey: String, text: String) {
        val clean = text.trim().ifEmpty { DEFAULT_CRITICAL_HARYANVI_ALERT }
        if (alertKey.isNotBlank() && alertKey == lastAutoSpokenKey) {
            return
        }
        lastAutoSpokenKey = alertKey
        speakInternal(clean)
    }

    fun stopSpeaking() {
        pendingText = null
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        abandonAudioFocus()
    }

    fun shutdown() {
        stopSpeaking()
        try {
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        isReady = false
    }

    private fun ensureInitialized() {
        if (tts != null) return
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@TextToSpeech
                engine.setAudioAttributes(speechAttributes)
                configureLanguage(engine)
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        abandonAudioFocus()
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        abandonAudioFocus()
                    }
                    override fun onError(utteranceId: String?, errorCode: Int) {
                        abandonAudioFocus()
                    }
                })
                isReady = true
                pendingText?.let { queued ->
                    pendingText = null
                    speakInternal(queued)
                }
            } else {
                isReady = false
            }
        }
    }

    private fun configureLanguage(engine: TextToSpeech) {
        // Prefer Hindi (hi-IN) as closest available regional voice for Devanagari Haryanvi;
        // fall back to Indian English or default locale if Hindi voice data is unavailable.
        val hiIn = Locale("hi", "IN")
        val hiRes = engine.isLanguageAvailable(hiIn)
        when {
            hiRes >= TextToSpeech.LANG_AVAILABLE -> engine.language = hiIn
            engine.isLanguageAvailable(Locale("en", "IN")) >= TextToSpeech.LANG_AVAILABLE ->
                engine.language = Locale("en", "IN")
            else -> engine.language = Locale.getDefault()
        }
        engine.setSpeechRate(0.95f)
    }

    private fun speakInternal(text: String) {
        if (!isReady) {
            pendingText = text
            ensureInitialized()
            return
        }
        val engine = tts ?: return
        requestTransientDuckFocus()
        val utteranceId = UUID.randomUUID().toString()
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    private fun requestTransientDuckFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(speechAttributes)
                    .setWillPauseWhenDucked(false)
                    .build()
                activeFocusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    null,
                    AudioManager.STREAM_ACCESSIBILITY,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                activeFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                activeFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        } catch (_: Exception) {
        }
    }
}

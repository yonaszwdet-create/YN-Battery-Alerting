package com.yn.batteryalerting.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.yn.batteryalerting.domain.AlertSettings
import java.util.Locale

/** Speaks alerts with text-to-speech, with chime and vibration. Call from the main thread. */
class Speaker(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val wakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ynbattery:speak")
        .apply { setReferenceCounted(false) }

    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: Pair<String, AlertSettings>? = null
    private var focus: AudioFocusRequest? = null
    private var tone: ToneGenerator? = null

    // Only these are cancelled, so that a pending engine start-up callback is never lost.
    private val speakTask = Runnable { speakPending() }
    private val finishTask = Runnable { finish() }

    private fun cancelScheduled() {
        handler.removeCallbacks(speakTask)
        handler.removeCallbacks(finishTask)
    }

    fun speak(text: String, settings: AlertSettings) {
        wakeLock.acquire(WAKE_TIMEOUT_MS)
        cancelScheduled()
        if (settings.vibrate) vibrate(settings)
        // Never talk over a phone or internet call; vibration and notification remain.
        if (audioManager.mode != AudioManager.MODE_NORMAL) {
            finish()
            return
        }
        pending = text to settings
        if (settings.chime) {
            playTone(settings, 400)
            handler.postDelayed(speakTask, 700)
        } else {
            speakPending()
        }
    }

    fun stop() {
        pending = null
        cancelScheduled()
        tts?.stop()
        finish()
    }

    private fun speakPending() {
        val engine = tts
        if (engine == null) {
            initialise()
            return
        }
        if (!ready) return // onInit will call back
        val (text, settings) = pending ?: return
        pending = null
        val attributes = attributes(settings)
        engine.setAudioAttributes(attributes)
        engine.setSpeechRate(settings.speechRate)
        engine.setPitch(settings.pitch)
        requestFocus(attributes)
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, settings.volume)
        }
        if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, "alert") != TextToSpeech.SUCCESS) {
            // The engine connection was lost (for example after an engine update).
            release()
            fail(settings)
        }
    }

    private fun initialise() {
        ready = false
        tts = TextToSpeech(context) { status ->
            handler.post {
                val engine = tts ?: return@post
                if (status != TextToSpeech.SUCCESS) {
                    Log.w(TAG, "Text-to-speech unavailable: $status")
                    val settings = pending?.second
                    release()
                    if (settings != null) fail(settings)
                    return@post
                }
                val result = engine.setLanguage(Locale.US)
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine.setLanguage(Locale.getDefault())
                }
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        Log.i(TAG, "Speech started")
                    }
                    override fun onDone(utteranceId: String?) {
                        handler.post(::finish)
                    }

                    @Deprecated("Required by the platform API")
                    override fun onError(utteranceId: String?) {
                        handler.post(::finish)
                    }
                })
                ready = true
                speakPending()
            }
        }
    }

    /** Without a working voice, sound a longer tone so the alert is not silent. */
    private fun fail(settings: AlertSettings) {
        pending = null
        playTone(settings, 2000)
        handler.postDelayed(finishTask, 2200)
    }

    private fun release() {
        tts?.shutdown()
        tts = null
        ready = false
    }

    private fun finish() {
        focus?.let { audioManager.abandonAudioFocusRequest(it) }
        focus = null
        tone?.release()
        tone = null
        if (wakeLock.isHeld) wakeLock.release()
    }

    private fun attributes(settings: AlertSettings): AudioAttributes = AudioAttributes.Builder()
        .setUsage(
            if (settings.useAlarmStream) AudioAttributes.USAGE_ALARM
            else AudioAttributes.USAGE_NOTIFICATION,
        )
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private fun requestFocus(attributes: AudioAttributes) {
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .build()
        audioManager.requestAudioFocus(request)
        focus = request
    }

    private fun playTone(settings: AlertSettings, millis: Int) {
        val stream =
            if (settings.useAlarmStream) AudioManager.STREAM_ALARM else AudioManager.STREAM_NOTIFICATION
        try {
            tone?.release()
            tone = ToneGenerator(stream, (settings.volume * 100).toInt().coerceIn(0, 100)).also {
                it.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, millis)
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not play tone", e)
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrate(settings: AlertSettings) {
        val vibrator = if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        if (!vibrator.hasVibrator()) return
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400), -1)
        // Background vibration is ignored by the system unless it declares a usage.
        if (Build.VERSION.SDK_INT >= 33) {
            val usage =
                if (settings.useAlarmStream) VibrationAttributes.USAGE_ALARM
                else VibrationAttributes.USAGE_NOTIFICATION
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(usage))
        } else {
            vibrator.vibrate(effect, attributes(settings))
        }
    }

    private companion object {
        const val TAG = "Speaker"
        const val WAKE_TIMEOUT_MS = 30_000L
    }
}

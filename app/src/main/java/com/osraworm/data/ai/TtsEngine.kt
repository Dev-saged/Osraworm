package com.osraworm.data.ai

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Text-to-speech using the platform engine (Google TTS / Samsung TTS / ...).
 *
 * Kept behind an interface-sized class so a Piper-based engine can drop in
 * later without touching the pipeline: the orchestrator only calls [speak]
 * and awaits it.
 */
class TtsEngine(context: Context) {

    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var ready = false

    /** Initializes the engine; resolves to false if no TTS service exists. */
    suspend fun init(): Boolean = suspendCancellableCoroutine { cont ->
        tts = TextToSpeech(appContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                tts?.language = Locale.getDefault()
                tts?.setSpeechRate(1.05f)
            }
            if (cont.isActive) cont.resume(ready)
        }
    }

    /** Speaks [text] and suspends until playback finishes. */
    suspend fun speak(text: String): Boolean {
        if (!ready || text.isBlank()) return false
        return suspendCancellableCoroutine { cont ->
            val listener = object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { if (cont.isActive) cont.resume(true) }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { if (cont.isActive) cont.resume(false) }
            }
            tts?.setOnUtteranceProgressListener(listener)
            val ok = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "osra-${System.nanoTime()}") ==
                    TextToSpeech.SUCCESS
            if (!ok && cont.isActive) cont.resume(false)
        }
    }

    fun stop() { tts?.stop() }

    fun shutdown() {
        tts?.shutdown()
        tts = null
        ready = false
    }
}

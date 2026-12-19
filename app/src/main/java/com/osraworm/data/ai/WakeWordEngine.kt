package com.osraworm.data.ai

import android.util.Log
import org.json.JSONArray
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File

/**
 * Wake-word detection ("Hey Osra") using Vosk with a grammar restricted to
 * the wake phrase. A grammar-constrained recognizer is far lighter than a
 * full model pass and false-positives are rare because only the phrase can
 * be matched.
 *
 * Runs on the same 16kHz stream as the STT engine, so no second mic is
 * needed: while idle the service feeds audio here, and on detection it
 * switches the same stream to the full recognizer.
 */
class WakeWordEngine(
    private val model: Model,
    private val phrase: String = "hey osra",
    private val sampleRate: Int = 16_000,
) {
    private val recognizer: Recognizer

    init {
        val grammar = JSONArray().put(phrase).put("[unk]").toString()
        recognizer = Recognizer(model, sampleRate, grammar)
        Log.i("WakeWordEngine", "wake word armed: \"$phrase\"")
    }

    /** Feeds a PCM chunk; returns true once the wake phrase was heard. */
    fun accept(pcm: ShortArray): Boolean {
        if (recognizer.acceptWaveForm(pcm, pcm.size)) {
            val text = org.json.JSONObject(recognizer.result).optString("text", "")
            if (text.isNotBlank()) {
                Log.d("WakeWordEngine", "heard: $text")
                return text.contains(phrase, ignoreCase = true)
            }
        }
        return false
    }

    /** Re-arms after a detection. */
    fun reset() = recognizer.reset()

    fun close() = recognizer.close()
}

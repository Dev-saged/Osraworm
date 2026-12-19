package com.osraworm.data.ai

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File

/** A single finalized transcription result. */
data class SttResult(val text: String, val confidence: Float)

/**
 * Common interface for offline speech-to-text engines.
 *
 * Two implementations ship:
 *  - [VoskSttEngine]: streaming, ~50MB model, best for wake-word and quick commands.
 *  - [WhisperSttEngine]: batch, higher accuracy on longer utterances, needs whisper.cpp.
 */
interface SttEngine {
    /** Loads model files. Call once before [accept]. */
    suspend fun load(): Result<Unit>

    /**
     * Feeds a chunk of 16kHz mono PCM (little-endian shorts) and returns a
     * finalized result when the engine decides the utterance ended, or null
     * while still listening.
     */
    fun accept(pcm: ShortArray): SttResult?

    /** Forces finalization of whatever has been heard so far. */
    fun finishUtterance(): SttResult?

    fun reset()
    fun close()
}

/**
 * Streaming STT with Vosk. The model directory must follow the Vosk layout
 * (am/, conf/, graph/ ...) and is read from [modelDir], typically extracted
 * from assets on first run.
 */
class VoskSttEngine(
    context: Context,
    private val modelDir: File,
    private val sampleRate: Int = 16_000,
) : SttEngine {

    private val appContext = context.applicationContext
    private var model: Model? = null
    private var recognizer: Recognizer? = null

    override suspend fun load(): Result<Unit> = runCatching {
        if (model == null) {
            require(modelDir.exists()) { "Vosk model not found at ${modelDir.absolutePath}" }
            model = Model(modelDir.absolutePath)
            recognizer = Recognizer(model, sampleRate)
            Log.i(TAG, "Vosk model loaded from ${modelDir.absolutePath}")
        }
    }

    override fun accept(pcm: ShortArray): SttResult? {
        val rec = recognizer ?: return null
        val finalized = rec.acceptWaveForm(pcm, pcm.size)
        return if (finalized) rec.result.toSttResult() else null
    }

    override fun finishUtterance(): SttResult? {
        val rec = recognizer ?: return null
        rec.finalResult.let { json -> return json.toSttResult().takeIf { it.text.isNotBlank() } }
    }

    override fun reset() { recognizer?.reset() }

    override fun close() {
        recognizer?.close(); recognizer = null
        model?.close(); model = null
    }

    private fun String.toSttResult(): SttResult = runCatching {
        val obj = JSONObject(this)
        SttResult(obj.optString("text", ""), obj.optDouble("confidence", 1.0).toFloat())
    }.getOrDefault(SttResult("", 0f))

    private companion object { const val TAG = "VoskSttEngine" }
}

/**
 * Batch STT with whisper.cpp: accurate but not streaming, so it is fed the
 * whole utterance at once after voice-activity detection ends it.
 */
class WhisperSttEngine(
    private val modelPath: String,
    private val language: String = "en",
) : SttEngine {

    private var handle: Long = 0
    private val buffer = mutableListOf<Short>()

    init { System.loadLibrary("osraworm") }

    private external fun nativeLoadModel(path: String): Long
    private external fun nativeTranscribe(handle: Long, pcm: FloatArray, sampleRate: Int, language: String): String
    private external fun nativeFree(handle: Long)

    override suspend fun load(): Result<Unit> = runCatching {
        if (handle == 0L) {
            require(File(modelPath).exists()) { "Whisper model not found: $modelPath" }
            handle = nativeLoadModel(modelPath)
            check(handle != 0L) { "whisper.cpp failed to load $modelPath" }
        }
    }

    override fun accept(pcm: ShortArray): SttResult? {
        buffer.addAll(pcm.toList())
        return null // whisper is batch-only; finishUtterance() does the work
    }

    override fun finishUtterance(): SttResult? {
        if (handle == 0L || buffer.isEmpty()) return null
        val floats = FloatArray(buffer.size) { buffer[it] / 32768f }
        buffer.clear()
        val text = nativeTranscribe(handle, floats, 16_000, language).trim()
        return SttResult(text, 1f).takeIf { it.text.isNotBlank() }
    }

    override fun reset() { buffer.clear() }

    override fun close() {
        if (handle != 0L) { nativeFree(handle); handle = 0L }
    }
}

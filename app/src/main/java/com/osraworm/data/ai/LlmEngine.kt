package com.osraworm.data.ai

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Thin Kotlin wrapper over the llama.cpp JNI bridge.
 *
 * Memory strategy for 4-6GB devices:
 *  - The model is memory-mapped in native code, so the OS can evict cold pages.
 *  - [unload] releases the full model when the agent is idle; [maybeUnload]
 *    is called by the orchestrator after a timeout.
 *  - Generation runs on [Dispatchers.Default] and is serialized with a mutex,
 *    because a phone cannot hold two contexts at once.
 *
 * @param modelPath path to a GGUF file (e.g. Phi-3-mini Q4_K_M).
 * @param contextSize KV-cache size in tokens. 2048 keeps the cache around
 *   100-200MB for a 3B model; raise only on 6GB+ devices.
 */
class LlmEngine(
    private val modelPath: String,
    private val contextSize: Int = 2048,
    private val threads: Int = 4,
    private val temperature: Float = 0.2f,
) {
    private var handle: Long = 0
    private val mutex = Mutex()
    private var lastUsedAt: Long = 0

    companion object {
        init { System.loadLibrary("osraworm") }

        /** Recommended models per device RAM tier, all Q4_K_M quantized. */
        fun recommendedModel(totalRamGb: Int): String = when {
            totalRamGb <= 4 -> "Phi-3-mini-4k-instruct-q4_k_m.gguf (2.3GB)"
            else -> "Llama-3.2-3B-Instruct-Q4_K_M.gguf (2.0GB)"
        }
    }

    private external fun nativeLoadModel(path: String, ctxSize: Int, threads: Int, temp: Float): Long
    private external fun nativeGenerate(handle: Long, prompt: String, maxTokens: Int, reset: Boolean): String
    private external fun nativeFree(handle: Long)

    /** Loads the model into memory. Safe to call repeatedly; subsequent calls are no-ops. */
    suspend fun load(): Result<Unit> = mutex.withLock {
        withContext(Dispatchers.Default) {
            runCatching {
                if (handle == 0L) {
                    val file = File(modelPath)
                    require(file.exists()) { "Model file not found: $modelPath" }
                    handle = nativeLoadModel(modelPath, contextSize, threads, temperature)
                    check(handle != 0L) { "llama.cpp failed to load $modelPath" }
                    Log.i(TAG, "model loaded: $modelPath")
                }
            }
        }
    }

    /**
     * Generates a completion for [prompt]. The KV cache is reset first by
     * default so every command starts from a clean context.
     */
    suspend fun generate(prompt: String, maxTokens: Int = 256, resetContext: Boolean = true): Result<String> =
        mutex.withLock {
            withContext(Dispatchers.Default) {
                runCatching {
                    check(handle != 0L) { "Model not loaded" }
                    lastUsedAt = System.currentTimeMillis()
                    nativeGenerate(handle, prompt, maxTokens, resetContext).trim()
                }
            }
        }

    /** Releases the model. Called when the agent is idle to free ~2-3GB. */
    suspend fun unload() = mutex.withLock {
        withContext(Dispatchers.Default) {
            if (handle != 0L) {
                nativeFree(handle)
                handle = 0L
                Log.i(TAG, "model unloaded")
            }
        }
    }

    /** True when the model has been idle longer than [idleTimeoutMs]. */
    fun isIdle(idleTimeoutMs: Long = 5 * 60 * 1000): Boolean =
        handle != 0L && System.currentTimeMillis() - lastUsedAt > idleTimeoutMs

    private val TAG = "LlmEngine"
}

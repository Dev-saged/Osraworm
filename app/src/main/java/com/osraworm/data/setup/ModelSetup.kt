package com.osraworm.data.setup

import android.content.Context
import android.util.Log
import com.osraworm.data.download.ModelDownloader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.zip.ZipInputStream

/**
 * One-tap setup: downloads the LLM and the Vosk model from their official
 * sources, resuming automatically after network drops, then unpacks Vosk
 * into place. When [state] reaches [SetupState.Done] the app is fully
 * offline-capable and the user never touches adb or a file manager.
 *
 * Model sources are pinned to well-known official files:
 *  - LLM:    bartowski's Phi-3-mini-4k-instruct Q4_K_M GGUF on Hugging Face (~2.4GB)
 *  - Vosk:   alphacephei.com's vosk-model-small-en-us-0.15 (~40MB)
 */
class ModelSetup(
    private val context: Context,
    private val scope: CoroutineScope,
    private val downloader: ModelDownloader,
    private val llmModelPath: File,
) {

    sealed interface SetupState {
        data object Idle : SetupState
        data class DownloadingLlm(val downloadedBytes: Long, val totalBytes: Long) : SetupState
        data class DownloadingVosk(val downloadedBytes: Long, val totalBytes: Long) : SetupState
        data object ExtractingVosk : SetupState
        data object Done : SetupState
        data class Failed(val message: String) : SetupState
    }

    companion object {
        const val LLM_URL =
            "https://huggingface.co/bartowski/Phi-3-mini-4k-instruct-GGUF/resolve/main/Phi-3-mini-4k-instruct-q4_k_m.gguf"
        const val VOSK_URL =
            "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
    }

    private val _state = MutableStateFlow<SetupState>(SetupState.Idle)
    val state: StateFlow<SetupState> = _state.asStateFlow()

    private val voskZip: File
        get() = File(context.cacheDir, "vosk-model-small-en-us-0.15.zip")
    private val voskDir: File
        get() = File(context.filesDir, "vosk-model")

    val isComplete: Boolean get() = llmModelPath.exists() && voskDir.exists()

    /** Runs the whole setup. Idempotent: finished parts are skipped. */
    fun runAll() {
        if (_state.value is SetupState.DownloadingLlm ||
            _state.value is SetupState.DownloadingVosk ||
            _state.value is SetupState.ExtractingVosk
        ) return // already running

        scope.launch {
            try {
                if (!llmModelPath.exists()) {
                    _state.value = SetupState.DownloadingLlm(0, -1)
                    downloader.download(LLM_URL, llmModelPath) { done, total ->
                        _state.value = SetupState.DownloadingLlm(done, total)
                    }.onFailure {
                        _state.value = SetupState.Failed("LLM download failed: ${it.message}")
                        return@launch
                    }
                }

                if (!voskDir.exists()) {
                    _state.value = SetupState.DownloadingVosk(0, -1)
                    downloader.download(VOSK_URL, voskZip) { done, total ->
                        _state.value = SetupState.DownloadingVosk(done, total)
                    }.onFailure {
                        _state.value = SetupState.Failed("Vosk download failed: ${it.message}")
                        return@launch
                    }
                    _state.value = SetupState.ExtractingVosk
                    unzip(voskZip, context.filesDir)
                    // The zip contains one top-level folder named
                    // vosk-model-small-en-us-0.15; normalize it to vosk-model.
                    val inner = File(context.filesDir, "vosk-model-small-en-us-0.15")
                    if (inner.exists() && !voskDir.exists()) inner.renameTo(voskDir)
                    voskZip.delete()
                }

                Log.i("ModelSetup", "setup complete")
                _state.value = SetupState.Done
            } catch (t: Throwable) {
                Log.e("ModelSetup", "setup failed", t)
                _state.value = SetupState.Failed(t.message ?: "unknown error")
            }
        }
    }

    /** Streams a zip out to [targetDir] without loading it into memory. */
    private fun unzip(zip: File, targetDir: File) {
        ZipInputStream(zip.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            val buffer = ByteArray(64 * 1024)
            while (entry != null) {
                val out = File(targetDir, entry.name)
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { fos ->
                        while (true) {
                            val read = zis.read(buffer)
                            if (read == -1) break
                            fos.write(buffer, 0, read)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }
}

package com.osraworm.di

import android.content.Context
import android.os.StatFs
import com.osraworm.data.ai.LlmEngine
import com.osraworm.data.ai.TtsEngine
import com.osraworm.data.ai.VoskSttEngine
import com.osraworm.data.ai.WakeWordEngine
import com.osraworm.data.device.CommandExecutor
import com.osraworm.data.download.ModelDownloader
import com.osraworm.data.screen.ScreenCaptureManager
import com.osraworm.data.setup.ModelSetup
import com.osraworm.domain.AgentOrchestrator
import com.osraworm.domain.memory.AgentMemory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.vosk.Model
import java.io.File

/**
 * Hand-rolled dependency container: the app is small enough that Hilt would
 * add build complexity without buying anything.
 *
 * Model locations (see README):
 *  - LLM GGUF:   /sdcard/Android/data/com.osraworm/files/models/llm.gguf
 *  - Whisper:    .../models/whisper.bin        (optional)
 *  - Vosk:       copied from assets on first run into filesDir/vosk-model
 */
class AppContainer(private val context: Context) {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val modelsDir: File
        get() = File(context.getExternalFilesDir(null), "models").apply { mkdirs() }

    val llmModelPath: File get() = File(modelsDir, "llm.gguf")

    val llm: LlmEngine by lazy {
        // Context size scaled to device RAM: 2048 tokens on 4GB, 4096 on 6GB+.
        LlmEngine(
            modelPath = llmModelPath.absolutePath,
            contextSize = if (totalRamGb() <= 4) 2048 else 4096,
            threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4),
        )
    }

    val tts by lazy { TtsEngine(context) }

    val voskStt: VoskSttEngine by lazy {
        VoskSttEngine(context, File(context.filesDir, "vosk-model"))
    }

    val wakeWord: WakeWordEngine? by lazy {
        runCatching {
            val voskModel = Model(File(context.filesDir, "vosk-model").absolutePath)
            WakeWordEngine(voskModel)
        }.getOrNull() // wake word is optional; the push-to-talk UI still works
    }

    val screenCapture by lazy { ScreenCaptureManager(context) }

    val commandExecutor by lazy { CommandExecutor(context) }

    val memory by lazy { AgentMemory(File(context.filesDir, "agent-memory.json")) }

    val downloader by lazy { ModelDownloader() }

    val modelSetup by lazy { ModelSetup(context, scope, downloader, llmModelPath) }

    val orchestrator: AgentOrchestrator by lazy {
        AgentOrchestrator(scope, llm, tts, commandExecutor, screenCapture, memory)
    }

    /** Total device RAM in GB, read from ActivityManager, for model sizing. */
    private fun totalRamGb(): Int {
        val info = android.app.ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager)
            .getMemoryInfo(info)
        return (info.totalMem / (1024L * 1024L * 1024L)).toInt()
    }

    fun hasLlmModel(): Boolean = llmModelPath.exists()

    fun storageFreeGb(): Double {
        val stat = StatFs(modelsDir.absolutePath)
        return stat.availableBytes / 1e9
    }
}

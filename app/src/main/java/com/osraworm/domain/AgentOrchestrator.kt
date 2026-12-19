package com.osraworm.domain

import android.util.Log
import com.osraworm.data.ai.LlmEngine
import com.osraworm.data.ai.SttEngine
import com.osraworm.data.ai.TtsEngine
import com.osraworm.data.device.CommandExecutor
import com.osraworm.data.screen.ScreenCaptureManager
import com.osraworm.domain.memory.AgentMemory
import com.osraworm.domain.model.AgentAction
import com.osraworm.domain.model.PipelineState
import com.osraworm.domain.model.Speaker
import com.osraworm.domain.model.TranscriptEntry
import com.osraworm.service.AccessibilityController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The heart of the agent: turns one utterance into a device action and a
 * spoken reply.
 *
 * Pipeline: text (already transcribed) -> screen context -> LLM -> parse ->
 * execute -> speak. Every stage updates [state] and appends to [transcript]
 * so the UI and the notification stay truthful about what is happening.
 *
 * The orchestrator is intentionally transport-agnostic: VoiceService feeds
 * it transcriptions, the UI can feed it typed text for testing.
 */
class AgentOrchestrator(
    private val scope: CoroutineScope,
    private val llm: LlmEngine,
    private val tts: TtsEngine,
    private val executor: CommandExecutor,
    private val screenCapture: ScreenCaptureManager,
    private val memory: AgentMemory,
) {
    private val _state = MutableStateFlow(PipelineState.IDLE)
    val state: StateFlow<PipelineState> = _state.asStateFlow()

    private val _transcript = MutableStateFlow<List<TranscriptEntry>>(emptyList())
    val transcript: StateFlow<List<TranscriptEntry>> = _transcript.asStateFlow()

    private var idleJob: Job? = null

    /** Called by the voice service the moment the wake word is detected. */
    fun markListening() {
        _state.value = PipelineState.LISTENING
    }

    /** Entry point: handle one user utterance end-to-end. */
    fun handleUtterance(text: String) {
        if (text.isBlank()) return
        log(Speaker.USER, text)
        scope.launch { runPipeline(text) }
    }

    private suspend fun runPipeline(text: String) {
        try {
            // Path 1: "remember ..." never needs the LLM. Save and confirm.
            Regex("""^remember (?:that )?(.+)$""", RegexOption.IGNORE_CASE).find(text)?.let { m ->
                memory.remember(m.groupValues[1])
                speakAndFinish("I'll remember that.", true)
                return
            }

            // Path 2: fast commands execute instantly, no model pass. This is
            // what makes common requests feel immediate on a phone.
            FastCommands.match(text)?.let { (action, spoken) ->
                _state.value = PipelineState.EXECUTING
                val result = executor.execute(action)
                memory.logCommand(text, action::class.simpleName ?: "action")
                speakAndFinish(result.spokenSummary.ifBlank { spoken }, result.success)
                return
            }

            // Path 3: everything else goes through the LLM.
            _state.value = PipelineState.THINKING

            // Load the model on demand; the first command after an idle
            // period pays the load cost (~2-5s), later ones are instant.
            llm.load().onFailure {
                fail("The language model failed to load: ${it.message}")
                return
            }

            // Screen context: what is visible right now, as text. This is
            // what lets "tap the blue button" work without a vision model.
            val screenContext = if (AccessibilityController.isConnected) {
                AccessibilityController.visibleText()
            } else ""

            val prompt = buildString {
                appendLine(CommandParser.systemPrompt(screenContext))
                memory.contextBlock()?.let {
                    appendLine(it)
                }
                appendLine("User says: $text")
                append("Your JSON reply:")
            }

            val raw = llm.generate(prompt, maxTokens = 200).getOrElse {
                fail("The language model failed: ${it.message}")
                return
            }

            val (say, action) = CommandParser.parse(raw)
            Log.d("Orchestrator", "llm -> $raw")
            memory.logCommand(text, action::class.simpleName ?: "action")

            _state.value = PipelineState.EXECUTING
            val result = executor.execute(action)

            val spoken = when {
                result.spokenSummary.isNotBlank() -> result.spokenSummary
                action == AgentAction.None -> say
                else -> say
            }
            speakAndFinish(spoken.ifBlank { "Done" }, result.success)
        } catch (t: Throwable) {
            Log.e("Orchestrator", "pipeline crashed", t)
            fail("Something went wrong: ${t.message ?: "unknown error"}")
        }
    }

    private suspend fun speakAndFinish(text: String, success: Boolean) {
        log(Speaker.OSRA, text)
        _state.value = PipelineState.SPEAKING
        tts.speak(text)
        _state.value = if (success) PipelineState.IDLE else PipelineState.IDLE
        scheduleIdleUnload()
    }

    private fun fail(message: String) {
        Log.e("Orchestrator", message)
        _state.value = PipelineState.ERROR
        log(Speaker.SYSTEM, message)
        scope.launch {
            tts.speak(message)
            _state.value = PipelineState.IDLE
            scheduleIdleUnload()
        }
    }

    /** Frees the ~2-3GB model after five idle minutes on low-RAM devices. */
    private fun scheduleIdleUnload() {
        idleJob?.cancel()
        idleJob = scope.launch {
            delay(5 * 60 * 1000)
            if (llm.isIdle()) llm.unload()
        }
    }

    private fun log(speaker: Speaker, text: String) {
        _transcript.value = _transcript.value + TranscriptEntry(speaker, text)
    }
}

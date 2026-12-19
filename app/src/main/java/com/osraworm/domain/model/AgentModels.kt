package com.osraworm.domain.model

/** What the pipeline is doing right now; drives the UI and the notification. */
enum class PipelineState {
    IDLE,          // service up, wake word armed
    LISTENING,     // wake word detected, recording the command
    TRANSCRIBING,  // STT running
    THINKING,      // LLM running
    EXECUTING,     // device action running
    SPEAKING,      // TTS playing
    ERROR,
}

/** One line in the conversation log shown on the home screen. */
data class TranscriptEntry(
    val speaker: Speaker,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

enum class Speaker { USER, OSRA, SYSTEM }

/**
 * A device action the LLM asked for. The LLM emits JSON and
 * [com.osraworm.domain.CommandParser] converts it into one of these.
 */
sealed interface AgentAction {
    data class OpenApp(val appName: String) : AgentAction
    data class SendSms(val number: String, val body: String) : AgentAction
    data class Click(val target: String) : AgentAction          // visible label or view id
    data class Type(val text: String) : AgentAction
    data class Scroll(val direction: Direction) : AgentAction
    data class SetVolume(val percent: Int) : AgentAction
    data class SetBrightness(val percent: Int) : AgentAction
    data object GoHome : AgentAction
    data object GoBack : AgentAction
    data object None : AgentAction                              // just talk

    enum class Direction { UP, DOWN, TOP, BOTTOM }

    companion object {
        /** The JSON schema given to the LLM in the system prompt. */
        const val SCHEMA_PROMPT = """
            Choose exactly one action type: open_app (appName), send_sms (number, body),
            click (target: visible button text), type (text), scroll (direction: up|down|top|bottom),
            set_volume (percent), set_brightness (percent), go_home, go_back, none.
        """
    }
}

/** Result of running an [AgentAction] on the device. */
data class ExecutionResult(val success: Boolean, val spokenSummary: String)

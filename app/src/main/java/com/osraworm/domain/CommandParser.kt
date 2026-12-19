package com.osraworm.domain

import com.osraworm.domain.model.AgentAction
import org.json.JSONObject

/**
 * Extracts the agent's action from the LLM output.
 *
 * Small models drift even when prompted for pure JSON, so the parser is
 * defensive: it finds the first balanced {...} block, tolerates markdown
 * fences and trailing prose, and falls back to [AgentAction.None] with the
 * raw text used as the spoken reply.
 */
object CommandParser {

    private val jsonBlock = Regex("\\{[^{}]*(?:\\{[^{}]*\\}[^{}]*)*\\}")

    /** The system prompt that turns the LLM into a command emitter. */
    fun systemPrompt(screenContext: String?): String = buildString {
        appendLine(
            "You are Osra, a voice assistant running on the user's Android phone. " +
            "You control the phone and answer briefly. Always reply with ONE JSON object and nothing else."
        )
        appendLine("Format: {\"say\": \"<short spoken reply, max 2 sentences>\", \"action\": {...}}")
        appendLine(AgentAction.SCHEMA_PROMPT.trimIndent().replace("\n", " "))
        appendLine("Examples:")
        appendLine("{\"say\":\"Opening WhatsApp\",\"action\":{\"type\":\"open_app\",\"appName\":\"WhatsApp\"}}")
        appendLine("{\"say\":\"Done\",\"action\":{\"type\":\"scroll\",\"direction\":\"down\"}}")
        appendLine("{\"say\":\"Here is what I see\",\"action\":{\"type\":\"none\"}}")
        if (!screenContext.isNullOrBlank()) {
            appendLine("Current screen content (text visible to the user right now):")
            appendLine(screenContext.take(1200))
        }
    }

    fun parse(raw: String): Pair<String, AgentAction> {
        val block = jsonBlock.find(raw)?.value
            ?: return raw.take(200) to AgentAction.None

        return runCatching {
            val obj = JSONObject(block)
            val say = obj.optString("say", "").ifBlank { raw.take(200) }
            val action = obj.optJSONObject("action") ?: JSONObject()
            val type = action.optString("type", "none")
            say to actionFrom(type, action)
        }.getOrElse { raw.take(200) to AgentAction.None }
    }

    private fun actionFrom(type: String, a: JSONObject): AgentAction = when (type.lowercase()) {
        "open_app" -> AgentAction.OpenApp(a.optString("appName"))
        "send_sms" -> AgentAction.SendSms(a.optString("number"), a.optString("body"))
        "click" -> AgentAction.Click(a.optString("target"))
        "type" -> AgentAction.Type(a.optString("text"))
        "scroll" -> AgentAction.Scroll(
            runCatching { AgentAction.Direction.valueOf(a.optString("direction", "down").uppercase()) }
                .getOrDefault(AgentAction.Direction.DOWN)
        )
        "set_volume" -> AgentAction.SetVolume(a.optInt("percent", 50).coerceIn(0, 100))
        "set_brightness" -> AgentAction.SetBrightness(a.optInt("percent", 50).coerceIn(0, 100))
        "go_home" -> AgentAction.GoHome
        "go_back" -> AgentAction.GoBack
        else -> AgentAction.None
    }
}

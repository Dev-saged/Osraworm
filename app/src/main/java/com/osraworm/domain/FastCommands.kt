package com.osraworm.domain

import com.osraworm.domain.model.AgentAction

/**
 * Instant command path: the most common voice commands are matched with
 * regexes and executed directly, with no LLM pass at all. This is what makes
 * "open WhatsApp" or "scroll down" feel immediate: the model only spins up
 * for open-ended requests that actually need reasoning.
 *
 * Returns (action, spoken reply) or null when the utterance needs the LLM.
 */
object FastCommands {

    private val openApp = Regex("""open (\w[\w ]{0,30})""", RegexOption.IGNORE_CASE)
    private val goHome = Regex("""\b(go |back to )?(home|launcher)\b""", RegexOption.IGNORE_CASE)
    private val goBack = Regex("""\bgo back\b|\bback\b""", RegexOption.IGNORE_CASE)
    private val scroll = Regex("""scroll (up|down|to the top|to the bottom|top|bottom)""", RegexOption.IGNORE_CASE)
    private val volumeSet = Regex("""(?:set )?volume (?:to )?(\d{1,3})\s*%?""", RegexOption.IGNORE_CASE)
    private val volumeRel = Regex("""volume (up|down)""", RegexOption.IGNORE_CASE)
    private val brightnessSet = Regex("""(?:set )?brightness (?:to )?(\d{1,3})\s*%?""", RegexOption.IGNORE_CASE)

    fun match(text: String): Pair<AgentAction, String>? {
        val t = text.trim()

        openApp.find(t)?.let { m ->
            val app = m.groupValues[1].trim()
            if (app.isNotBlank() && !app.equals("the", true)) {
                return AgentAction.OpenApp(app) to "Opening $app"
            }
        }

        if (goHome.containsMatchIn(t) && !goBack.containsMatchIn(t)) {
            return AgentAction.GoHome to "Going home"
        }
        if (goBack.containsMatchIn(t)) {
            return AgentAction.GoBack to "Back"
        }

        scroll.find(t)?.let { m ->
            val dir = when (m.groupValues[1].lowercase()) {
                "up" -> AgentAction.Direction.UP
                "down" -> AgentAction.Direction.DOWN
                "top", "to the top" -> AgentAction.Direction.TOP
                else -> AgentAction.Direction.BOTTOM
            }
            return AgentAction.Scroll(dir) to "Scrolled"
        }

        volumeSet.find(t)?.let { m ->
            return AgentAction.SetVolume(m.groupValues[1].toInt().coerceIn(0, 100))
                to "Volume at ${m.groupValues[1]} percent"
        }
        volumeRel.find(t)?.let { m ->
            val up = m.groupValues[1].equals("up", true)
            return AgentAction.SetVolume(if (up) 80 else 40)
                to if (up) "Volume up" else "Volume down"
        }

        brightnessSet.find(t)?.let { m ->
            return AgentAction.SetBrightness(m.groupValues[1].toInt().coerceIn(0, 100))
                to "Brightness at ${m.groupValues[1]} percent"
        }

        return null
    }
}

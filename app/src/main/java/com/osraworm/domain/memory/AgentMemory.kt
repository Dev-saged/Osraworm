package com.osraworm.domain.memory

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persistent memory for the agent.
 *
 * A phone cannot fine-tune a 3B model on the fly, so "learning" here is a
 * memory layer: facts the user states ("remember that my brother's number is
 * ..."), corrections and successful command patterns are saved to disk and
 * injected into every LLM prompt. Over time the agent answers with the
 * user's own context instead of guessing, which is the practical version of
 * "it learns".
 *
 * Storage is a single JSON file: small, human-readable, trivially backed up.
 */
class AgentMemory(private val file: File) {

    companion object {
        private const val MAX_FACTS = 100
        private const val MAX_HISTORY = 50
    }

    private val facts = LinkedHashMap<String, Long>()   // fact -> timestamp
    private val history = ArrayDeque<String>()          // recent "command -> action" lines

    init {
        load()
    }

    /** Saves a fact the user asked to remember. Oldest facts fall off first. */
    fun remember(fact: String) {
        val trimmed = fact.trim().take(300)
        if (trimmed.isEmpty()) return
        facts[trimmed] = System.currentTimeMillis()
        while (facts.size > MAX_FACTS) {
            val oldest = facts.minByOrNull { it.value }?.key
            if (oldest != null) facts.remove(oldest)
        }
        save()
    }

    /** Logs a completed command and what the agent did, for pattern learning. */
    fun logCommand(utterance: String, actionSummary: String) {
        history.addLast("${utterance.trim().take(120)} -> $actionSummary")
        while (history.size > MAX_HISTORY) history.removeFirst()
        save()
    }

    /**
     * The block injected into the LLM system prompt, or null when memory is
     * empty. Kept short on purpose: every token costs latency on-device.
     */
    fun contextBlock(): String? {
        if (facts.isEmpty() && history.isEmpty()) return null
        return buildString {
            if (facts.isNotEmpty()) {
                appendLine("Things you know about the user (from previous conversations):")
                facts.keys.forEach { appendLine("- $it") }
            }
            if (history.isNotEmpty()) {
                appendLine("Recent commands and what you did:")
                history.takeLast(10).forEach { appendLine("- $it") }
            }
        }
    }

    fun clear() {
        facts.clear()
        history.clear()
        file.delete()
    }

    private fun load() {
        if (!file.exists()) return
        runCatching {
            val obj = JSONObject(file.readText())
            obj.optJSONArray("facts")?.forEach { facts[it.toString()] = 0L }
            obj.optJSONArray("history")?.forEach { history.addLast(it.toString()) }
        }.onFailure { Log.w("AgentMemory", "could not read memory file", it) }
    }

    private fun save() {
        runCatching {
            val obj = JSONObject()
                .put("facts", JSONArray(facts.keys.toList()))
                .put("history", JSONArray(history.toList()))
            file.parentFile?.mkdirs()
            file.writeText(obj.toString(2))
        }.onFailure { Log.e("AgentMemory", "could not save memory", it) }
    }

    private inline fun JSONArray.forEach(block: (Any) -> Unit) {
        for (i in 0 until length()) block(get(i))
    }
}

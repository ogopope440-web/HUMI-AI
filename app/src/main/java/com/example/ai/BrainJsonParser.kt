package com.example.ai

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types

/**
 * Pure Kotlin + Moshi parser & recovery layer for structured HUMU Brain responses.
 * Prevents raw JSONException / Groq json_validate_failed crashes by extracting
 * valid JSON blocks from fenced/noisy text and falling back cleanly to plain speech.
 */
object BrainJsonParser {

    private val moshi = Moshi.Builder().build()
    private val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(mapType)

    fun parse(rawText: String, engineLabel: String): HumuBrainResult {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) {
            return HumuBrainResult(
                reply = "জি বস, বলুন শুনছি।",
                actions = emptyList(),
                engineLabel = engineLabel
            )
        }

        val cleanedFence = stripCodeFences(trimmed)
        val jsonMap = tryParseJsonMap(cleanedFence)
            ?: extractFirstBalancedJsonObject(cleanedFence)?.let { tryParseJsonMap(it) }

        if (jsonMap != null) {
            val rawReply = (jsonMap["reply"] as? String)?.trim().orEmpty()
            val memoryToSave = (jsonMap["memoryToSave"] as? String)
                ?.trim()
                ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }

            val actionsList = mutableListOf<HumuAction>()
            val stepsArr = jsonMap["steps"] as? List<*>
            if (!stepsArr.isNullOrEmpty()) {
                for (item in stepsArr.take(4)) {
                    val stepMap = item as? Map<*, *> ?: continue
                    val type = normalizeActionType((stepMap["actionType"] as? String).orEmpty())
                    if (type.isNotBlank() && type != "none" && ActionSafetyPolicy.isAllowedAction(type)) {
                        actionsList += HumuAction(
                            type = type,
                            target = (stepMap["actionTarget"] as? String)?.trim()?.take(300).orEmpty(),
                            extra = (stepMap["actionExtra"] as? String)?.trim()?.take(600).orEmpty()
                        )
                    }
                }
            }

            if (actionsList.isEmpty()) {
                val actionType = normalizeActionType((jsonMap["actionType"] as? String).orEmpty())
                if (actionType.isNotBlank() && actionType != "none" && ActionSafetyPolicy.isAllowedAction(actionType)) {
                    actionsList += HumuAction(
                        type = actionType,
                        target = (jsonMap["actionTarget"] as? String)?.trim()?.take(300).orEmpty(),
                        extra = (jsonMap["actionExtra"] as? String)?.trim()?.take(600).orEmpty()
                    )
                }
            }

            val safeReply = rawReply.ifBlank {
                if (actionsList.isNotEmpty()) "জি বস, করে দিচ্ছি।" else "জি বস, বলুন।"
            }
            return HumuBrainResult(
                reply = safeReply,
                actions = actionsList,
                engineLabel = engineLabel,
                memoryToSave = memoryToSave
            )
        }

        // Fallback: if model returned partially broken JSON with a "reply" field, salvage it cleanly
        val replyFieldMatch = Regex("\"reply\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
            .find(cleanedFence)
            ?.groupValues
            ?.getOrNull(1)
            ?.let { unescapeJsonString(it).trim() }

        val plainReply = if (!replyFieldMatch.isNullOrBlank()) {
            replyFieldMatch
        } else {
            cleanedFence
                .replace(Regex("[{}\\[\\]\"]+"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .ifBlank { "জি বস, আরেকবার বলুন তো!" }
        }

        return HumuBrainResult(
            reply = plainReply,
            actions = emptyList(),
            engineLabel = engineLabel
        )
    }

    private fun stripCodeFences(input: String): String {
        var s = input.trim()
        if (s.startsWith("```")) {
            s = s.removePrefix("```json").removePrefix("```JSON").removePrefix("```").trim()
        }
        if (s.endsWith("```")) {
            s = s.removeSuffix("```").trim()
        }
        return s
    }

    private fun tryParseJsonMap(candidate: String): Map<String, Any?>? {
        return try {
            mapAdapter.fromJson(candidate)
        } catch (_: Exception) {
            null
        }
    }

    private fun extractFirstBalancedJsonObject(input: String): String? {
        val start = input.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until input.length) {
            val ch = input[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\' && inString) {
                escaped = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (ch == '{') depth++
                else if (ch == '}') {
                    depth--
                    if (depth == 0) {
                        return input.substring(start, i + 1)
                    }
                }
            }
        }
        return null
    }

    private fun normalizeActionType(raw: String): String {
        val t = raw.trim().lowercase()
        return if (t == "null" || t == "empty" || t.isEmpty()) "none" else t
    }

    private fun unescapeJsonString(value: String): String {
        return value
            .replace("\\n", "\n")
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
    }
}

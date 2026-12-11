package com.aaaa0ggmc.campusledger.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

enum class AiProvider(
    val label: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
) {
    OPENAI("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
    ANTHROPIC("Anthropic", "https://api.anthropic.com/v1", "claude-3-5-sonnet-latest"),
    GEMINI("Gemini", "https://generativelanguage.googleapis.com/v1beta", "gemini-2.5-flash"),
}

data class AiEndpointConfig(
    val provider: AiProvider = AiProvider.OPENAI,
    val baseUrl: String = AiProvider.OPENAI.defaultBaseUrl,
    val apiKey: String = "",
    val model: String = AiProvider.OPENAI.defaultModel,
    val customHeaders: Map<String, String> = emptyMap(),
    val agentId: String = "campus-ai",
)

data class AiToolTrace(
    val toolName: String,
    val summary: String,
    val ok: Boolean,
    val arguments: String = "",
    val resultPreview: String = "",
)

data class AiChatMessage(
    val role: String, // "user" | "assistant"
    val content: String,
    val traces: List<AiToolTrace> = emptyList(),
)

/** 解析自定义请求头：同时支持 JSON Object (`{"K":"V"}`) 与多行 `Key: Value` / `Key=Value`。 */
fun parseCustomHeadersText(raw: String): Map<String, String> {
    val trimmedAll = raw.trim()
    if (trimmedAll.isEmpty()) return emptyMap()
    if (trimmedAll.startsWith("{")) {
        val parsedJson = runCatching {
            val obj = Json { isLenient = true }.parseToJsonElement(trimmedAll).jsonObject
            LinkedHashMap<String, String>().apply {
                obj.forEach { (k, v) ->
                    val key = k.trim()
                    if (key.isNotEmpty()) {
                        put(key, v.jsonPrimitive.contentOrNull ?: v.toString())
                    }
                }
            }
        }.getOrNull()
        if (parsedJson != null) return parsedJson
    }
    val out = LinkedHashMap<String, String>()
    trimmedAll.lineSequence().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
        val colonIdx = trimmed.indexOf(':')
        val eqIdx = trimmed.indexOf('=')
        val idx = when {
            colonIdx > 0 && eqIdx > 0 -> minOf(colonIdx, eqIdx)
            colonIdx > 0 -> colonIdx
            eqIdx > 0 -> eqIdx
            else -> -1
        }
        if (idx > 0) {
            val k = trimmed.substring(0, idx).trim()
            val v = trimmed.substring(idx + 1).trim()
            if (k.isNotEmpty()) out[k] = v
        }
    }
    return out
}

fun formatCustomHeadersText(headers: Map<String, String>): String =
    headers.entries.joinToString("\n") { (k, v) -> "$k: $v" }

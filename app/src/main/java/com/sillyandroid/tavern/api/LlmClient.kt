package com.sillyandroid.tavern.api

import com.sillyandroid.tavern.data.AppJson
import com.sillyandroid.tavern.data.ApiType
import com.sillyandroid.tavern.data.ConnectionProfile
import com.sillyandroid.tavern.data.GenerationSettings
import com.sillyandroid.tavern.data.Provider
import com.sillyandroid.tavern.engine.ApiMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class ApiException(message: String) : IOException(message)

data class GenResult(val text: String, val reasoning: String)

/**
 * Chat completion client for OpenAI-compatible APIs (OpenAI, OpenRouter, Gemini, DeepSeek,
 * KoboldCpp, Ollama, LM Studio ...) and Anthropic's native Messages API. Supports SSE streaming.
 */
class LlmClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.MINUTES)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json".toMediaType()

    private fun base(p: ConnectionProfile) = p.baseUrl.trim().trimEnd('/')

    private fun Request.Builder.auth(p: ConnectionProfile): Request.Builder {
        if (p.provider.type == ApiType.CLAUDE) {
            header("x-api-key", p.apiKey.trim())
            header("anthropic-version", "2023-06-01")
        } else if (p.apiKey.isNotBlank()) {
            header("Authorization", "Bearer ${p.apiKey.trim()}")
        }
        if (p.provider == Provider.OPENROUTER) {
            header("HTTP-Referer", "https://sillytavern.app")
            header("X-Title", "SillyTavern Android")
        }
        p.customHeaders.lines().forEach { line ->
            val i = line.indexOf(':')
            if (i > 0) header(line.substring(0, i).trim(), line.substring(i + 1).trim())
        }
        return this
    }

    /* ------------------------------------------------------------------ models */

    suspend fun listModels(p: ConnectionProfile): List<String> = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("${base(p)}/models").auth(p).get().build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw ApiException(errorMessage(resp.code, body))
            val root = AppJson.parseToJsonElement(body)
            val arr = when (root) {
                is JsonArray -> root
                is JsonObject -> (root["data"] as? JsonArray) ?: (root["models"] as? JsonArray) ?: JsonArray(emptyList())
                else -> JsonArray(emptyList())
            }
            arr.mapNotNull { el ->
                when (el) {
                    is JsonPrimitive -> el.contentOrNull
                    is JsonObject -> (el["id"] as? JsonPrimitive)?.contentOrNull ?: (el["name"] as? JsonPrimitive)?.contentOrNull
                    else -> null
                }
            }.map { it.removePrefix("models/") }.distinct().sorted()
        }
    }

    /* ------------------------------------------------------------------ generation */

    suspend fun generate(
        p: ConnectionProfile,
        s: GenerationSettings,
        messages: List<ApiMessage>,
        prefill: String,
        stream: Boolean,
        onUpdate: (text: String, reasoning: String) -> Unit,
    ): GenResult = withContext(Dispatchers.IO) {
        val body = when (p.provider.type) {
            ApiType.CLAUDE -> claudeBody(p, s, messages, prefill, stream)
            ApiType.OPENAI_COMPATIBLE -> openAiBody(p, s, messages, prefill, stream)
        }
        val url = if (p.provider.type == ApiType.CLAUDE) "${base(p)}/messages" else "${base(p)}/chat/completions"
        val req = Request.Builder().url(url).auth(p)
            .post(AppJson.encodeToString(JsonObject.serializer(), body).toRequestBody(jsonType))
            .apply { if (stream) header("Accept", "text/event-stream") }
            .build()
        val call = http.newCall(req)
        val job = currentCoroutineContext()[Job]
        val handle = job?.invokeOnCompletion { if (it != null) call.cancel() }
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) throw ApiException(errorMessage(resp.code, resp.body?.string().orEmpty()))
                val source = resp.body?.source() ?: throw ApiException("Empty response")
                val contentType = resp.header("Content-Type").orEmpty()
                val text = StringBuilder()
                val reasoning = StringBuilder()
                if (stream && contentType.contains("event-stream")) {
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val line = source.readUtf8Line() ?: break
                        if (!line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        if (data == "[DONE]") break
                        if (data.isEmpty()) continue
                        val obj = runCatching { AppJson.parseToJsonElement(data).jsonObject }.getOrNull() ?: continue
                        obj.errorText()?.let { throw ApiException(it) }
                        val (t, r) = if (p.provider.type == ApiType.CLAUDE) claudeDelta(obj) else openAiDelta(obj)
                        if (t.isNotEmpty() || r.isNotEmpty()) {
                            text.append(t); reasoning.append(r)
                            onUpdate(text.toString(), reasoning.toString())
                        }
                    }
                } else {
                    val raw = source.readUtf8()
                    val obj = runCatching { AppJson.parseToJsonElement(raw).jsonObject }.getOrNull()
                        ?: throw ApiException("Unexpected response: ${raw.take(300)}")
                    obj.errorText()?.let { throw ApiException(it) }
                    val (t, r) = if (p.provider.type == ApiType.CLAUDE) claudeFull(obj) else openAiFull(obj)
                    text.append(t); reasoning.append(r)
                    onUpdate(text.toString(), reasoning.toString())
                }
                GenResult(text.toString(), reasoning.toString())
            }
        } finally {
            handle?.dispose()
        }
    }

    /* ------------------------------------------------------------------ OpenAI-compatible */

    private fun isReasoningOpenAiModel(p: ConnectionProfile): Boolean {
        val m = p.model.lowercase()
        return p.provider == Provider.OPENAI && (Regex("^o\\d").containsMatchIn(m) || m.startsWith("gpt-5"))
    }

    private fun openAiBody(p: ConnectionProfile, s: GenerationSettings, messages: List<ApiMessage>, prefill: String, stream: Boolean): JsonObject {
        val reasoningModel = isReasoningOpenAiModel(p)
        return buildJsonObject {
            put("model", p.model)
            putJsonArray("messages") {
                messages.forEach { msg -> add(buildJsonObject { put("role", msg.role); put("content", msg.content) }) }
                if (prefill.isNotBlank()) add(buildJsonObject { put("role", "assistant"); put("content", prefill) })
            }
            put("stream", stream)
            if (reasoningModel) {
                put("max_completion_tokens", s.maxTokens)
                if (p.requestReasoning && p.reasoningEffort != "auto") put("reasoning_effort", p.reasoningEffort)
            } else {
                put("max_tokens", s.maxTokens)
                put("temperature", s.temperature)
                if (s.topP < 1f) put("top_p", s.topP)
                if (s.frequencyPenalty != 0f) put("frequency_penalty", s.frequencyPenalty)
                if (s.presencePenalty != 0f) put("presence_penalty", s.presencePenalty)
            }
            if (s.seed >= 0) put("seed", s.seed)
            if (s.stopStrings.isNotEmpty()) putJsonArray("stop") { s.stopStrings.take(4).forEach { add(JsonPrimitive(it)) } }
            if (p.extendedSamplers) {
                if (s.topK > 0) put("top_k", s.topK)
                if (s.minP > 0f) put("min_p", s.minP)
                if (s.repetitionPenalty != 1f) put("repetition_penalty", s.repetitionPenalty)
            }
            if (p.provider == Provider.OPENROUTER) {
                if (p.requestReasoning) {
                    put("include_reasoning", true)
                    if (p.reasoningEffort != "auto") putJsonObject("reasoning") { put("effort", p.reasoningEffort) }
                }
                putJsonArray("transforms") { add(JsonPrimitive("middle-out")) }
            }
            if (p.provider == Provider.GEMINI && p.requestReasoning && p.reasoningEffort != "auto") put("reasoning_effort", p.reasoningEffort)
        }
    }

    private fun openAiDelta(o: JsonObject): Pair<String, String> {
        val choice = (o["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return "" to ""
        val delta = choice["delta"] as? JsonObject ?: choice["message"] as? JsonObject
        val text = (delta?.get("content") as? JsonPrimitive)?.contentOrNull ?: (choice["text"] as? JsonPrimitive)?.contentOrNull ?: ""
        val r = (delta?.get("reasoning_content") as? JsonPrimitive)?.contentOrNull
            ?: (delta?.get("reasoning") as? JsonPrimitive)?.contentOrNull ?: ""
        return text to r
    }

    private fun openAiFull(o: JsonObject): Pair<String, String> {
        val choice = (o["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: throw ApiException("No choices in response")
        val msg = choice["message"] as? JsonObject
        val text = (msg?.get("content") as? JsonPrimitive)?.contentOrNull ?: (choice["text"] as? JsonPrimitive)?.contentOrNull ?: ""
        val r = (msg?.get("reasoning_content") as? JsonPrimitive)?.contentOrNull ?: (msg?.get("reasoning") as? JsonPrimitive)?.contentOrNull ?: ""
        return text to r
    }

    /* ------------------------------------------------------------------ Claude */

    private fun claudeBody(p: ConnectionProfile, s: GenerationSettings, messages: List<ApiMessage>, prefill: String, stream: Boolean): JsonObject {
        val systemParts = messages.takeWhile { it.role == "system" }.map { it.content }
        val rest = messages.drop(systemParts.size).map { if (it.role == "system") ApiMessage("user", it.content) else it }
        val merged = mutableListOf<ApiMessage>()
        for (msg in rest) {
            val last = merged.lastOrNull()
            if (last != null && last.role == msg.role) merged[merged.lastIndex] = ApiMessage(last.role, last.content + "\n\n" + msg.content)
            else merged += msg
        }
        if (merged.isEmpty() || merged.first().role != "user") merged.add(0, ApiMessage("user", "[Start]"))
        if (prefill.isNotBlank()) {
            if (merged.last().role == "assistant") merged[merged.lastIndex] = ApiMessage("assistant", merged.last().content + "\n\n" + prefill)
            else merged += ApiMessage("assistant", prefill)
        }
        val thinkingBudget = when (p.reasoningEffort) { "low" -> 1024; "high" -> 16000; "max" -> 32000; else -> 4096 }
        val thinking = p.requestReasoning && !prefill.isNotBlank()
        return buildJsonObject {
            put("model", p.model)
            if (systemParts.isNotEmpty()) put("system", systemParts.joinToString("\n\n"))
            putJsonArray("messages") {
                merged.forEachIndexed { i, msg ->
                    val content = if (i == merged.lastIndex && msg.role == "assistant") msg.content.trimEnd() else msg.content
                    add(buildJsonObject { put("role", msg.role); put("content", content.ifEmpty { "..." }) })
                }
            }
            put("stream", stream)
            if (thinking) {
                put("max_tokens", s.maxTokens + thinkingBudget)
                putJsonObject("thinking") { put("type", "enabled"); put("budget_tokens", thinkingBudget) }
            } else {
                put("max_tokens", s.maxTokens)
                put("temperature", s.temperature.coerceIn(0f, 1f))
                if (s.topP < 1f) put("top_p", s.topP)
                if (s.topK > 0) put("top_k", s.topK)
            }
            if (s.stopStrings.isNotEmpty()) putJsonArray("stop_sequences") { s.stopStrings.forEach { add(JsonPrimitive(it)) } }
        }
    }

    private fun claudeDelta(o: JsonObject): Pair<String, String> {
        if ((o["type"] as? JsonPrimitive)?.contentOrNull != "content_block_delta") return "" to ""
        val d = o["delta"] as? JsonObject ?: return "" to ""
        return ((d["text"] as? JsonPrimitive)?.contentOrNull ?: "") to ((d["thinking"] as? JsonPrimitive)?.contentOrNull ?: "")
    }

    private fun claudeFull(o: JsonObject): Pair<String, String> {
        val blocks = o["content"] as? JsonArray ?: throw ApiException("No content in response")
        val t = StringBuilder(); val r = StringBuilder()
        blocks.forEach { b ->
            val bo = b as? JsonObject ?: return@forEach
            when ((bo["type"] as? JsonPrimitive)?.contentOrNull) {
                "text" -> t.append((bo["text"] as? JsonPrimitive)?.contentOrNull ?: "")
                "thinking" -> r.append((bo["thinking"] as? JsonPrimitive)?.contentOrNull ?: "")
            }
        }
        return t.toString() to r.toString()
    }

    /* ------------------------------------------------------------------ errors */

    private fun JsonObject.errorText(): String? {
        val e = this["error"] ?: return null
        return when (e) {
            is JsonObject -> (e["message"] as? JsonPrimitive)?.contentOrNull ?: e.toString()
            is JsonPrimitive -> e.contentOrNull
            else -> e.toString()
        }
    }

    private fun errorMessage(code: Int, body: String): String {
        val parsed = runCatching { AppJson.parseToJsonElement(body).jsonObject.errorText() }.getOrNull()
            ?: runCatching { (AppJson.parseToJsonElement(body).jsonObject["detail"] as? JsonPrimitive)?.contentOrNull }.getOrNull()
        val hint = when (code) {
            401, 403 -> " (check your API key)"
            404 -> " (check the URL / model name)"
            429 -> " (rate limited)"
            else -> ""
        }
        return "HTTP $code$hint: ${parsed ?: body.take(300).ifBlank { "no details" }}"
    }
}

/** Splits inline <think>…</think> reasoning (DeepSeek-R1 / QwQ style) out of the reply text. */
fun splitThinking(raw: String): Pair<String, String> {
    val trimmed = raw.trimStart()
    val openTag = listOf("<think>", "<thinking>").firstOrNull { trimmed.startsWith(it) } ?: return raw to ""
    val closeTag = openTag.replace("<", "</")
    val start = openTag.length
    val end = trimmed.indexOf(closeTag)
    return if (end < 0) "" to trimmed.substring(start).trim()
    else trimmed.substring(end + closeTag.length).trimStart() to trimmed.substring(start, end).trim()
}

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
import kotlinx.serialization.json.intOrNull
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

data class ModelInfo(
    val id: String,
    val contextLength: Int? = null,
    val maxOutputTokens: Int? = null,
    val supportedParameters: List<String> = emptyList(),
)

/** Formats a token count cleanly (e.g. 16384 -> "16K", 1048576 -> "1M", 200000 -> "200K"). */
fun formatContextTokens(tokens: Int): String = when {
    tokens <= 0 -> "Auto"
    tokens >= 1_000_000 -> {
        val m = tokens / 1_000_000.0
        if (tokens == 1_048_576 || tokens == 1_047_576 || tokens == 1_000_000) "1M"
        else if (tokens == 2_097_152 || tokens == 2_000_000) "2M"
        else if (m % 1.0 < 0.05) "${m.toInt()}M" else "%.1fM".format(m)
    }
    tokens >= 1000 -> {
        val k = when (tokens) {
            8192 -> 8
            16384 -> 16
            32768 -> 32
            65536 -> 64
            131072 -> 128
            262144 -> 256
            524288 -> 512
            else -> (tokens + 500) / 1000
        }
        "${k}K"
    }
    else -> tokens.toString()
}

/**
 * Fallback context-window lookup when a provider's `/models` endpoint doesn't advertise
 * `context_length` (e.g. OpenAI, Anthropic, Google OpenAI-compat, Ollama).
 */
fun inferModelContextLength(modelId: String): Int? {
    val m = modelId.trim().lowercase()
    if (m.isBlank()) return null
    return when {
        "gemini-1.5-pro" in m -> 2_097_152
        "gemini-2" in m || "gemini-1.5-flash" in m || "gemini-3" in m || "gemini-exp" in m -> 1_048_576
        "llama-4-scout" in m -> 2_000_000
        "llama-4-maverick" in m -> 1_000_000
        "gpt-4.1" in m -> 1_047_576
        "gpt-5" in m -> 400_000
        "grok-4" in m -> 256_000
        "claude-" in m -> 200_000
        Regex("(^|/)o[134](-|$)").containsMatchIn(m) -> 200_000
        "command-a" in m -> 256_000
        "grok-3" in m || "grok-2" in m -> 131_072
        "qwen3" in m || "qwen-3" in m || "qwen2.5" in m || "qwen-2.5" in m || "qwq" in m -> 131_072
        "llama-3.1" in m || "llama-3.2" in m || "llama-3.3" in m || "llama3.1" in m || "llama3.2" in m || "llama3.3" in m -> 131_072
        "deepseek-v4" in m -> 1_048_576
        "deepseek" in m -> 128_000
        "gpt-4o" in m || "gpt-4-turbo" in m -> 128_000
        "mistral-large" in m || "mistral-medium" in m || "mistral-small" in m || "nemo" in m -> 128_000
        "glm-4" in m || "kimi" in m || "moonshot" in m -> 128_000
        "gemma-3" in m || "gemma3" in m -> 131_072
        "gpt-4" in m -> 8_192
        "gpt-3.5" in m -> 16_385
        else -> null
    }
}

/** Resolves the effective context size (in tokens) for a preset + active connection. */
fun effectiveContextSize(s: GenerationSettings, conn: ConnectionProfile?): Int {
    val raw = if (s.autoContextSize) {
        conn?.modelContextLength?.takeIf { it >= 2048 }
            ?: inferModelContextLength(conn?.model.orEmpty())
            ?: s.contextSize
    } else {
        s.contextSize
    }
    return raw.coerceIn(2048, 2_097_152)
}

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

    suspend fun listModels(p: ConnectionProfile): List<String> = listModelsWithInfo(p).map { it.id }

    suspend fun listModelsWithInfo(p: ConnectionProfile): List<ModelInfo> = withContext(Dispatchers.IO) {
        val baseUrl = base(p)
        val isNanoGpt = p.provider == Provider.NANOGPT || baseUrl.contains("nano-gpt.com", ignoreCase = true)
        val modelsUrl = if (isNanoGpt) "$baseUrl/models?detailed=true" else "$baseUrl/models"
        val req = Request.Builder().url(modelsUrl).auth(p).get().build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw ApiException(errorMessage(resp.code, body))
            parseModelsResponse(body)
        }
    }

    /** Fetches metadata for [p.model] from the provider's `/models` endpoint, falling back to known limits. */
    suspend fun fetchModelInfo(p: ConnectionProfile): ModelInfo? {
        val target = p.model.trim()
        if (target.isBlank()) return null
        val fromApi = runCatching { listModelsWithInfo(p) }.getOrNull()
            ?.firstOrNull { it.id.equals(target, ignoreCase = true) || it.id.endsWith("/$target", ignoreCase = true) }
        if (fromApi != null) {
            return fromApi.copy(contextLength = fromApi.contextLength ?: inferModelContextLength(fromApi.id))
        }
        val inferred = inferModelContextLength(target)
        return inferred?.let { ModelInfo(id = target, contextLength = it) }
    }

    internal fun parseModelsResponse(body: String): List<ModelInfo> {
        val root = AppJson.parseToJsonElement(body)
        val arr = when (root) {
            is JsonArray -> root
            is JsonObject -> (root["data"] as? JsonArray) ?: (root["models"] as? JsonArray) ?: JsonArray(emptyList())
            else -> JsonArray(emptyList())
        }
        val byId = LinkedHashMap<String, ModelInfo>()
        arr.forEach { el ->
            val info = when (el) {
                is JsonPrimitive -> el.contentOrNull?.removePrefix("models/")?.let { id ->
                    ModelInfo(id = id, contextLength = inferModelContextLength(id))
                }
                is JsonObject -> parseModelObject(el)
                else -> null
            }
            if (info != null && info.id.isNotBlank() && info.id !in byId) {
                byId[info.id] = info
            }
        }
        return byId.values.sortedBy { it.id.lowercase() }
    }

    private fun parseModelObject(o: JsonObject): ModelInfo? {
        val id = ((o["id"] as? JsonPrimitive)?.contentOrNull
            ?: (o["name"] as? JsonPrimitive)?.contentOrNull)
            ?.removePrefix("models/")?.trim()
            ?.takeIf { it.isNotBlank() } ?: return null
        val topProvider = o["top_provider"] as? JsonObject
        val meta = o["meta"] as? JsonObject
        val details = o["details"] as? JsonObject
        val ctx = listOf(
            o.intField("context_length"),
            o.intField("context_window"),
            o.intField("max_context_length"),
            o.intField("max_model_len"),
            o.intField("max_input_tokens"),
            o.intField("input_token_limit"),
            o.intField("inputTokenLimit"),
            o.intField("max_context_tokens"),
            o.intField("n_ctx"),
            topProvider?.intField("context_length"),
            meta?.intField("n_ctx_train"),
            details?.intField("context_length"),
        ).firstOrNull { it != null && it >= 1024 } ?: inferModelContextLength(id)

        val maxOut = listOf(
            o.intField("max_completion_tokens"),
            o.intField("max_output_tokens"),
            o.intField("output_token_limit"),
            o.intField("outputTokenLimit"),
            topProvider?.intField("max_completion_tokens"),
        ).firstOrNull { it != null && it >= 64 }

        val samplingParams = o["sampling_parameters"] as? JsonObject
        val topLevelSupported = (o["supported_parameters"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase() }
            .orEmpty()
        val nestedSupported = (samplingParams?.get("supported_parameters") as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase() }
            .orEmpty()
        // If NanoGPT declares per-provider sampling_parameters, union them so models routed to providers supporting top_p/top_k still work when overridden
        val providerSupported = (samplingParams?.get("providers") as? JsonArray)
            ?.flatMap { prov ->
                ((prov as? JsonObject)?.get("supported_parameters") as? JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase() }
                    .orEmpty()
            }.orEmpty()
        val supported = (topLevelSupported + nestedSupported + providerSupported).distinct()

        return ModelInfo(
            id = id,
            contextLength = ctx,
            maxOutputTokens = maxOut,
            supportedParameters = supported,
        )
    }

    private fun JsonObject.intField(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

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

    private fun supportsParam(p: ConnectionProfile, name: String): Boolean =
        p.supportedParameters.isEmpty() || name in p.supportedParameters

    internal fun openAiBody(p: ConnectionProfile, s: GenerationSettings, messages: List<ApiMessage>, prefill: String, stream: Boolean): JsonObject {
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
                if (s.overrideTemperature && supportsParam(p, "temperature")) put("temperature", s.temperature)
                if (s.overrideTopP && supportsParam(p, "top_p")) put("top_p", s.topP)
                if (s.frequencyPenalty != 0f && supportsParam(p, "frequency_penalty")) put("frequency_penalty", s.frequencyPenalty)
                if (s.presencePenalty != 0f && supportsParam(p, "presence_penalty")) put("presence_penalty", s.presencePenalty)
            }
            if (s.seed >= 0 && supportsParam(p, "seed")) put("seed", s.seed)
            if (s.stopStrings.isNotEmpty() && supportsParam(p, "stop")) putJsonArray("stop") { s.stopStrings.take(4).forEach { add(JsonPrimitive(it)) } }
            val allowExtended = p.extendedSamplers || p.supportedParameters.isNotEmpty()
            if (allowExtended && !reasoningModel) {
                if (s.overrideTopK && s.topK > 0 && supportsParam(p, "top_k")) put("top_k", s.topK)
                if (s.overrideMinP && s.minP > 0f && supportsParam(p, "min_p")) put("min_p", s.minP)
                if (s.repetitionPenalty != 1f && supportsParam(p, "repetition_penalty")) put("repetition_penalty", s.repetitionPenalty)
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

    internal fun claudeBody(p: ConnectionProfile, s: GenerationSettings, messages: List<ApiMessage>, prefill: String, stream: Boolean): JsonObject {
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
                if (s.overrideTemperature) put("temperature", s.temperature.coerceIn(0f, 1f))
                // Newer Claude models reject sending both temperature and top_p together
                if (s.overrideTopP && !s.overrideTemperature) put("top_p", s.topP)
                if (s.overrideTopK && s.topK > 0) put("top_k", s.topK)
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

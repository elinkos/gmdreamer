package com.example.platform.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class ExternalChatMessage(
    val role: String, // "user" or "assistant"
    val content: String
)

/**
 * Lightweight zero-extra-dependency HTTP client supporting:
 * - OpenAI-compatible Chat Completions (/chat/completions) & /models discovery
 * - Anthropic native Messages API (/messages)
 * - Google Gemini REST generateContent (/models/{model}:generateContent)
 *
 * API keys are sent exclusively via HTTP request headers and are never logged.
 */
class ExternalAiClient {

    private val connectTimeoutMs = 15_000
    private val readTimeoutMs = 60_000

    suspend fun completeJson(
        channel: AiChannelProfile,
        systemPrompt: String,
        messages: List<ExternalChatMessage>,
        maxTokens: Int = 8192
    ): String = withContext(Dispatchers.IO) {
        val baseUrl = AiEndpointValidator.validateBaseUrl(channel.baseUrl).getOrThrow()
        val model = channel.modelName.trim()
        require(model.isNotBlank()) { "请先为渠道「${channel.name}」填写模型 ID" }

        when (channel.protocol) {
            AiProtocol.OPENAI_COMPATIBLE -> callOpenAiCompatible(
                baseUrl = baseUrl,
                apiKey = channel.apiKey.trim(),
                model = model,
                systemPrompt = systemPrompt,
                messages = messages,
                maxTokens = maxTokens,
                preferJsonMode = true
            )
            AiProtocol.ANTHROPIC_NATIVE -> callAnthropicNative(
                baseUrl = baseUrl,
                apiKey = channel.apiKey.trim(),
                model = model,
                systemPrompt = systemPrompt,
                messages = messages,
                maxTokens = maxTokens
            )
            AiProtocol.GEMINI_REST -> callGeminiRest(
                baseUrl = baseUrl,
                apiKey = channel.apiKey.trim(),
                model = model,
                systemPrompt = systemPrompt,
                messages = messages,
                maxTokens = maxTokens
            )
            AiProtocol.FIREBASE_GEMINI -> {
                throw IllegalStateException("Firebase 内置渠道不由外部客户端调用")
            }
        }
    }

    suspend fun fetchModels(channel: AiChannelProfile): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = AiEndpointValidator.validateBaseUrl(channel.baseUrl).getOrThrow()
            val apiKey = channel.apiKey.trim()
            when (channel.protocol) {
                AiProtocol.OPENAI_COMPATIBLE -> {
                    val endpoint = buildOpenAiEndpoint(baseUrl, "models")
                    val headers = buildMap {
                        put("Accept", "application/json")
                        if (apiKey.isNotEmpty()) put("Authorization", "Bearer $apiKey")
                    }
                    val (code, body) = executeRequest("GET", endpoint, headers, null)
                    if (code !in 200..299) {
                        throw IllegalStateException("拉取模型列表失败 (HTTP $code)：${extractErrorMessage(body)}")
                    }
                    val root = JSONObject(body)
                    val data = root.optJSONArray("data") ?: JSONArray()
                    buildList {
                        for (i in 0 until data.length()) {
                            val id = data.optJSONObject(i)?.optString("id")?.trim().orEmpty()
                            if (id.isNotEmpty()) add(id)
                        }
                    }.distinct().sorted().take(80)
                }
                AiProtocol.GEMINI_REST -> {
                    val endpoint = "$baseUrl/models"
                    val headers = buildMap {
                        put("Accept", "application/json")
                        if (apiKey.isNotEmpty()) put("x-goog-api-key", apiKey)
                    }
                    val (code, body) = executeRequest("GET", endpoint, headers, null)
                    if (code !in 200..299) {
                        throw IllegalStateException("拉取 Gemini 模型失败 (HTTP $code)：${extractErrorMessage(body)}")
                    }
                    val root = JSONObject(body)
                    val models = root.optJSONArray("models") ?: JSONArray()
                    buildList {
                        for (i in 0 until models.length()) {
                            val name = models.optJSONObject(i)?.optString("name")?.removePrefix("models/")?.trim().orEmpty()
                            if (name.isNotEmpty() && "gemini" in name.lowercase()) add(name)
                        }
                    }.distinct().sorted().take(60)
                }
                AiProtocol.ANTHROPIC_NATIVE -> {
                    val endpoint = "$baseUrl/models"
                    val headers = buildMap {
                        put("Accept", "application/json")
                        put("anthropic-version", "2023-06-01")
                        if (apiKey.isNotEmpty()) put("x-api-key", apiKey)
                    }
                    val (code, body) = executeRequest("GET", endpoint, headers, null)
                    if (code !in 200..299) {
                        throw IllegalStateException("拉取 Claude 模型失败 (HTTP $code)：${extractErrorMessage(body)}")
                    }
                    val root = JSONObject(body)
                    val data = root.optJSONArray("data") ?: JSONArray()
                    buildList {
                        for (i in 0 until data.length()) {
                            val id = data.optJSONObject(i)?.optString("id")?.trim().orEmpty()
                            if (id.isNotEmpty()) add(id)
                        }
                    }.distinct().sorted().take(40)
                }
                AiProtocol.FIREBASE_GEMINI -> listOf("gemini-4-hydrogen", "gemini-3.5-flash-lite")
            }
        }
    }

    suspend fun testConnection(channel: AiChannelProfile): AiChannelTestResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        try {
            val reply = completeJson(
                channel = channel,
                systemPrompt = "You are a connectivity test endpoint. Reply with ONLY valid JSON: {\"ok\":true}",
                messages = listOf(ExternalChatMessage("user", "ping")),
                maxTokens = 64
            )
            val elapsed = System.currentTimeMillis() - startMs
            if (reply.isBlank()) {
                AiChannelTestResult(false, elapsed, "接口返回了空内容，请检查模型 ID 或中转配置")
            } else {
                AiChannelTestResult(true, elapsed, "连通成功 · 延迟 ${elapsed}ms · 模型「${channel.modelName}」响应正常")
            }
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - startMs
            AiChannelTestResult(false, elapsed, e.localizedMessage ?: "连接失败，请检查地址、密钥与网络")
        }
    }

    private fun callOpenAiCompatible(
        baseUrl: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        messages: List<ExternalChatMessage>,
        maxTokens: Int,
        preferJsonMode: Boolean
    ): String {
        val endpoint = buildOpenAiEndpoint(baseUrl, "chat/completions")
        val headers = buildMap {
            put("Content-Type", "application/json; charset=utf-8")
            put("Accept", "application/json")
            if (apiKey.isNotEmpty()) put("Authorization", "Bearer $apiKey")
            // OpenRouter friendly optional app headers
            if ("openrouter.ai" in baseUrl.lowercase()) {
                put("X-Title", "PocketForge Defold 2D")
            }
        }

        val payload = buildOpenAiPayload(model, systemPrompt, messages, maxTokens, includeJsonFormat = preferJsonMode)
        val (code, body) = executeRequest("POST", endpoint, headers, payload.toString())

        // Some reasoning models (e.g. o1/o3/deepseek-reasoner) or relays reject `response_format: json_object` with 400
        if (code == 400 && preferJsonMode &&
            ("response_format" in body.lowercase() || "json_object" in body.lowercase())
        ) {
            val fallbackPayload = buildOpenAiPayload(model, systemPrompt, messages, maxTokens, includeJsonFormat = false)
            val (retryCode, retryBody) = executeRequest("POST", endpoint, headers, fallbackPayload.toString())
            if (retryCode !in 200..299) {
                throw IllegalStateException("渠道请求失败 (HTTP $retryCode)：${extractErrorMessage(retryBody)}")
            }
            return parseOpenAiResponseText(retryBody)
        }

        if (code !in 200..299) {
            throw IllegalStateException("渠道请求失败 (HTTP $code)：${extractErrorMessage(body)}")
        }
        return parseOpenAiResponseText(body)
    }

    private fun buildOpenAiPayload(
        model: String,
        systemPrompt: String,
        messages: List<ExternalChatMessage>,
        maxTokens: Int,
        includeJsonFormat: Boolean
    ): JSONObject {
        val msgArray = JSONArray()
        if (systemPrompt.isNotBlank()) {
            msgArray.put(JSONObject().put("role", "system").put("content", systemPrompt))
        }
        messages.forEach { m ->
            msgArray.put(JSONObject().put("role", m.role).put("content", m.content))
        }
        return JSONObject().apply {
            put("model", model)
            put("messages", msgArray)
            put("max_tokens", maxTokens)
            val lowerModel = model.lowercase()
            val isReasoningOnly = lowerModel.startsWith("o1") || lowerModel.startsWith("o3") || "reasoner" in lowerModel
            if (!isReasoningOnly) {
                put("temperature", 0.3)
            }
            if (includeJsonFormat && !isReasoningOnly) {
                put("response_format", JSONObject().put("type", "json_object"))
            }
        }
    }

    private fun parseOpenAiResponseText(body: String): String {
        val root = JSONObject(body)
        val choices = root.optJSONArray("choices")
            ?: throw IllegalStateException("渠道返回格式异常（缺少 choices 字段）")
        val first = choices.optJSONObject(0)
            ?: throw IllegalStateException("渠道未返回任何候选结果")
        val messageObj = first.optJSONObject("message")
        val contentVal = messageObj?.opt("content")
        return when (contentVal) {
            is String -> contentVal
            is JSONArray -> buildString {
                for (i in 0 until contentVal.length()) {
                    val part = contentVal.optJSONObject(i)
                    append(part?.optString("text").orEmpty())
                }
            }
            else -> first.optString("text").orEmpty()
        }
    }

    private fun callAnthropicNative(
        baseUrl: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        messages: List<ExternalChatMessage>,
        maxTokens: Int
    ): String {
        require(apiKey.isNotEmpty()) { "Claude 原生渠道需要填写 API Key" }
        val endpoint = if (baseUrl.endsWith("/messages")) baseUrl else "$baseUrl/messages"
        val headers = mapOf(
            "Content-Type" to "application/json; charset=utf-8",
            "Accept" to "application/json",
            "x-api-key" to apiKey,
            "anthropic-version" to "2023-06-01"
        )
        val msgArray = JSONArray()
        messages.forEach { m ->
            msgArray.put(JSONObject().put("role", if (m.role == "assistant") "assistant" else "user").put("content", m.content))
        }
        val payload = JSONObject().apply {
            put("model", model)
            put("max_tokens", maxTokens)
            if (systemPrompt.isNotBlank()) put("system", systemPrompt)
            put("messages", msgArray)
        }
        val (code, body) = executeRequest("POST", endpoint, headers, payload.toString())
        if (code !in 200..299) {
            throw IllegalStateException("Claude 接口报错 (HTTP $code)：${extractErrorMessage(body)}")
        }
        val root = JSONObject(body)
        val contentArr = root.optJSONArray("content") ?: JSONArray()
        return buildString {
            for (i in 0 until contentArr.length()) {
                val block = contentArr.optJSONObject(i)
                if (block?.optString("type") == "text") {
                    append(block.optString("text"))
                }
            }
        }
    }

    private fun callGeminiRest(
        baseUrl: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        messages: List<ExternalChatMessage>,
        maxTokens: Int
    ): String {
        require(apiKey.isNotEmpty()) { "Gemini 直连/反代渠道需要填写 API Key" }
        val encodedModel = URLEncoder.encode(model.removePrefix("models/"), "UTF-8")
        val endpoint = "$baseUrl/models/$encodedModel:generateContent"
        val headers = mapOf(
            "Content-Type" to "application/json; charset=utf-8",
            "Accept" to "application/json",
            "x-goog-api-key" to apiKey
        )
        val contentsArr = JSONArray()
        messages.forEach { m ->
            val role = if (m.role == "assistant") "model" else "user"
            contentsArr.put(
                JSONObject()
                    .put("role", role)
                    .put("parts", JSONArray().put(JSONObject().put("text", m.content)))
            )
        }
        val payload = JSONObject().apply {
            if (systemPrompt.isNotBlank()) {
                put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                )
            }
            put("contents", contentsArr)
            put(
                "generationConfig",
                JSONObject()
                    .put("responseMimeType", "application/json")
                    .put("maxOutputTokens", maxTokens)
            )
        }
        val (code, body) = executeRequest("POST", endpoint, headers, payload.toString())
        if (code !in 200..299) {
            throw IllegalStateException("Gemini REST 接口报错 (HTTP $code)：${extractErrorMessage(body)}")
        }
        val root = JSONObject(body)
        val candidates = root.optJSONArray("candidates") ?: JSONArray()
        val first = candidates.optJSONObject(0) ?: throw IllegalStateException("Gemini 未返回候选内容")
        val parts = first.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()
        return buildString {
            for (i in 0 until parts.length()) {
                append(parts.optJSONObject(i)?.optString("text").orEmpty())
            }
        }
    }

    private fun buildOpenAiEndpoint(baseUrl: String, suffix: String): String {
        val clean = baseUrl.trimEnd('/')
        if (clean.endsWith("/$suffix")) return clean
        return "$clean/$suffix"
    }

    private fun executeRequest(
        method: String,
        urlString: String,
        headers: Map<String, String>,
        jsonBody: String?
    ): Pair<Int, String> {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            doInput = true
            instanceFollowRedirects = false
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            if (jsonBody != null) {
                doOutput = true
            }
        }
        try {
            if (jsonBody != null) {
                OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
                    writer.write(jsonBody)
                    writer.flush()
                }
            }
            val statusCode = conn.responseCode
            val stream = if (statusCode in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val responseText = if (stream != null) {
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }
            return statusCode to responseText
        } finally {
            conn.disconnect()
        }
    }

    private fun extractErrorMessage(body: String): String {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return "空响应"
        return try {
            val json = JSONObject(trimmed)
            val errObj = json.optJSONObject("error")
            val msg = errObj?.optString("message")?.takeIf { it.isNotBlank() }
                ?: json.optString("message").takeIf { it.isNotBlank() }
                ?: json.optString("detail").takeIf { it.isNotBlank() }
            (msg ?: trimmed).take(220)
        } catch (_: Exception) {
            trimmed.take(220)
        }
    }
}

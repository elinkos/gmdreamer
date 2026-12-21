package com.example.platform.ai

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.UUID

enum class AiProtocol(val wireValue: String, val labelZh: String, val shortBadge: String) {
    FIREBASE_GEMINI("firebase_gemini", "内置 Firebase Gemini", "内置免密"),
    OPENAI_COMPATIBLE("openai_compatible", "OpenAI 兼容协议", "OpenAI兼容"),
    ANTHROPIC_NATIVE("anthropic_native", "Anthropic Claude 原生", "Claude原生"),
    GEMINI_REST("gemini_rest", "Gemini REST 直连/反代", "Gemini直连");

    companion object {
        fun fromWire(raw: String?): AiProtocol =
            entries.firstOrNull { it.wireValue == raw } ?: OPENAI_COMPATIBLE
    }
}

data class AiVendorPreset(
    val id: String,
    val displayName: String,
    val subtitleZh: String,
    val protocol: AiProtocol,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val recommendedModels: List<String>,
    val keyHint: String = "sk-...",
    val requiresApiKey: Boolean = true
)

object AiVendorPresets {
    val all: List<AiVendorPreset> = listOf(
        AiVendorPreset(
            id = "deepseek",
            displayName = "DeepSeek",
            subtitleZh = "官方直连 · 性价比极高",
            protocol = AiProtocol.OPENAI_COMPATIBLE,
            defaultBaseUrl = "https://api.deepseek.com/v1",
            defaultModel = "deepseek-chat",
            recommendedModels = listOf("deepseek-chat", "deepseek-reasoner")
        ),
        AiVendorPreset(
            id = "openai",
            displayName = "OpenAI",
            subtitleZh = "GPT-4o / o3-mini 官方",
            protocol = AiProtocol.OPENAI_COMPATIBLE,
            defaultBaseUrl = "https://api.openai.com/v1",
            defaultModel = "gpt-4o",
            recommendedModels = listOf("gpt-4o", "gpt-4o-mini", "o3-mini", "gpt-4.1")
        ),
        AiVendorPreset(
            id = "claude",
            displayName = "Claude",
            subtitleZh = "Anthropic 原生接口 · 写代码极强",
            protocol = AiProtocol.ANTHROPIC_NATIVE,
            defaultBaseUrl = "https://api.anthropic.com/v1",
            defaultModel = "claude-sonnet-4-20250514",
            recommendedModels = listOf(
                "claude-sonnet-4-20250514",
                "claude-3-7-sonnet-20250219",
                "claude-3-5-haiku-20241022"
            ),
            keyHint = "sk-ant-..."
        ),
        AiVendorPreset(
            id = "openrouter",
            displayName = "OpenRouter",
            subtitleZh = "一站聚合 Claude / GPT / Gemini / DeepSeek",
            protocol = AiProtocol.OPENAI_COMPATIBLE,
            defaultBaseUrl = "https://openrouter.ai/api/v1",
            defaultModel = "anthropic/claude-3.7-sonnet",
            recommendedModels = listOf(
                "anthropic/claude-3.7-sonnet",
                "openai/gpt-4o",
                "google/gemini-2.5-pro",
                "deepseek/deepseek-chat-v3-0324"
            ),
            keyHint = "sk-or-v1-..."
        ),
        AiVendorPreset(
            id = "siliconflow",
            displayName = "硅基流动",
            subtitleZh = "国内高速 · DeepSeek / Qwen 聚合",
            protocol = AiProtocol.OPENAI_COMPATIBLE,
            defaultBaseUrl = "https://api.siliconflow.cn/v1",
            defaultModel = "deepseek-ai/DeepSeek-V3",
            recommendedModels = listOf(
                "deepseek-ai/DeepSeek-V3",
                "Qwen/Qwen2.5-Coder-32B-Instruct",
                "Pro/deepseek-ai/DeepSeek-R1"
            )
        ),
        AiVendorPreset(
            id = "qwen",
            displayName = "通义千问",
            subtitleZh = "阿里云百炼 DashScope 兼容接口",
            protocol = AiProtocol.OPENAI_COMPATIBLE,
            defaultBaseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
            defaultModel = "qwen-coder-plus",
            recommendedModels = listOf("qwen-coder-plus", "qwen-max", "qwen-plus", "qwen-turbo")
        ),
        AiVendorPreset(
            id = "zhipu",
            displayName = "智谱 GLM",
            subtitleZh = "BigModel 官方兼容接口",
            protocol = AiProtocol.OPENAI_COMPATIBLE,
            defaultBaseUrl = "https://open.bigmodel.cn/api/paas/v4",
            defaultModel = "glm-4-plus",
            recommendedModels = listOf("glm-4-plus", "glm-4-air", "glm-4-flash")
        ),
        AiVendorPreset(
            id = "moonshot",
            displayName = "Kimi",
            subtitleZh = "月之暗面 Moonshot 长上下文",
            protocol = AiProtocol.OPENAI_COMPATIBLE,
            defaultBaseUrl = "https://api.moonshot.cn/v1",
            defaultModel = "moonshot-v1-32k",
            recommendedModels = listOf("moonshot-v1-32k", "moonshot-v1-8k", "moonshot-v1-128k")
        ),
        AiVendorPreset(
            id = "gemini_direct",
            displayName = "Gemini 直连/反代",
            subtitleZh = "自定义 Gemini API Key 或中转域名",
            protocol = AiProtocol.GEMINI_REST,
            defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
            defaultModel = "gemini-2.5-flash",
            recommendedModels = listOf("gemini-2.5-flash", "gemini-2.5-pro"),
            keyHint = "AIza..."
        ),
        AiVendorPreset(
            id = "custom_openai",
            displayName = "自定义中转 / OneAPI",
            subtitleZh = "兼容 NewAPI / OneAPI / 任何 OpenAI 格式网关",
            protocol = AiProtocol.OPENAI_COMPATIBLE,
            defaultBaseUrl = "https://your-gateway.example.com/v1",
            defaultModel = "gpt-4o",
            recommendedModels = listOf("gpt-4o", "claude-3-7-sonnet", "deepseek-chat"),
            requiresApiKey = false
        )
    )
}

data class AiChannelProfile(
    val id: String = "ch_${UUID.randomUUID().toString().take(8)}",
    val name: String,
    val protocol: AiProtocol,
    val baseUrl: String = "",
    val apiKey: String = "",
    val modelName: String = "",
    val isBuiltIn: Boolean = false
) {
    val isConfigured: Boolean
        get() = id != UNCONFIGURED_ID && protocol != AiProtocol.FIREBASE_GEMINI && baseUrl.isNotBlank() && modelName.isNotBlank()

    val shortStatusText: String
        get() = when {
            !isConfigured -> "点击配置"
            isBuiltIn -> "内置免密"
            else -> modelName.ifBlank { protocol.shortBadge }
        }

    val maskedApiKey: String
        get() {
            val trimmed = apiKey.trim()
            if (trimmed.isEmpty()) return "未填写密钥"
            if (trimmed.length <= 8) return "••••••"
            return "${trimmed.take(4)}••••${trimmed.takeLast(4)}"
        }

    companion object {
        const val BUILTIN_FIREBASE_ID = "builtin_firebase_gemini"
        const val UNCONFIGURED_ID = "unconfigured_ai_channel"

        val Unconfigured = AiChannelProfile(
            id = UNCONFIGURED_ID,
            name = "未选择 AI 渠道",
            protocol = AiProtocol.OPENAI_COMPATIBLE,
            baseUrl = "",
            apiKey = "",
            modelName = "",
            isBuiltIn = false
        )

        val BuiltInFirebase = AiChannelProfile(
            id = BUILTIN_FIREBASE_ID,
            name = "内置 Gemini",
            protocol = AiProtocol.FIREBASE_GEMINI,
            baseUrl = "",
            apiKey = "",
            modelName = "gemini-4-hydrogen",
            isBuiltIn = true
        )
    }
}

data class AiChannelState(
    val activeChannelId: String = "",
    val customChannels: List<AiChannelProfile> = emptyList()
) {
    val allChannels: List<AiChannelProfile>
        get() = customChannels

    val activeChannel: AiChannelProfile
        get() = customChannels.firstOrNull { it.id == activeChannelId }
            ?: customChannels.firstOrNull()
            ?: AiChannelProfile.Unconfigured
}

data class AiChannelTestResult(
    val ok: Boolean,
    val latencyMs: Long,
    val message: String
)

object AiEndpointValidator {
    private val blockedHosts = setOf(
        "169.254.169.254",
        "metadata.google.internal",
        "metadata.goog",
        "0.0.0.0"
    )

    fun normalizeBaseUrl(raw: String): String =
        raw.trim().trimEnd('/')

    fun validateBaseUrl(raw: String): Result<String> {
        val cleaned = normalizeBaseUrl(raw)
        if (cleaned.isBlank()) {
            return Result.failure(IllegalArgumentException("请填写接口 Base URL"))
        }
        val uri = try {
            URI(cleaned)
        } catch (_: Exception) {
            return Result.failure(IllegalArgumentException("接口地址格式无效，请输入完整 URL（如 https://api.deepseek.com/v1）"))
        }
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        if (host.isBlank()) {
            return Result.failure(IllegalArgumentException("接口地址缺少有效域名"))
        }
        if (host in blockedHosts || host.startsWith("169.254.")) {
            return Result.failure(IllegalArgumentException("出于安全限制，不允许访问该保留地址"))
        }
        if (scheme == "https") {
            return Result.success(cleaned)
        }
        val isLocalNetwork = host == "localhost" ||
            host == "127.0.0.1" ||
            host.startsWith("192.168.") ||
            host.startsWith("10.")
        if (scheme == "http" && isLocalNetwork) {
            return Result.success(cleaned)
        }
        return Result.failure(IllegalArgumentException("公网渠道必须使用 https:// 安全加密地址"))
    }
}

object AiChannelCodec {
    fun encodeChannels(channels: List<AiChannelProfile>): String {
        val arr = JSONArray()
        channels.filterNot { it.isBuiltIn }.forEach { ch ->
            arr.put(
                JSONObject().apply {
                    put("id", ch.id)
                    put("name", ch.name)
                    put("protocol", ch.protocol.wireValue)
                    put("baseUrl", ch.baseUrl)
                    put("apiKey", ch.apiKey)
                    put("modelName", ch.modelName)
                }
            )
        }
        return arr.toString()
    }

    fun decodeChannels(rawJson: String?): List<AiChannelProfile> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(rawJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim().ifBlank { continue }
                    if (id == AiChannelProfile.BUILTIN_FIREBASE_ID) continue
                    val protocol = AiProtocol.fromWire(obj.optString("protocol"))
                    if (protocol == AiProtocol.FIREBASE_GEMINI) continue
                    add(
                        AiChannelProfile(
                            id = id,
                            name = obj.optString("name").trim().ifBlank { protocol.labelZh },
                            protocol = protocol,
                            baseUrl = obj.optString("baseUrl").trim(),
                            apiKey = obj.optString("apiKey").trim(),
                            modelName = obj.optString("modelName").trim(),
                            isBuiltIn = false
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

/**
 * Extracts the first valid top-level JSON object from LLM outputs that may include
 * `<think>...</think>` reasoning blocks, markdown code fences, or conversational wrappers.
 */
object AiJsonExtractor {
    private val thinkBlockRegex = Regex("""<think>[\s\S]*?</think>""", RegexOption.IGNORE_CASE)
    private val fenceRegex = Regex("""```(?:json)?\s*([\s\S]*?)```""", RegexOption.IGNORE_CASE)

    fun extractJsonObject(rawText: String): JSONObject? {
        val stripped = thinkBlockRegex.replace(rawText, "").trim()
        if (stripped.isEmpty()) return null

        // 1. Direct parse
        tryParseObject(stripped)?.let { return it }

        // 2. Markdown ```json ... ``` fenced block
        fenceRegex.findAll(stripped).forEach { match ->
            tryParseObject(match.groupValues[1].trim())?.let { return it }
        }

        // 3. Balanced top-level brace scanner (string-escape aware!)
        val candidate = findBalancedJsonObject(stripped) ?: return null
        return tryParseObject(candidate)
    }

    private fun tryParseObject(text: String): JSONObject? {
        if (!text.startsWith("{")) return null
        return try {
            JSONObject(text)
        } catch (_: Exception) {
            null
        }
    }

    private fun findBalancedJsonObject(text: String): String? {
        var start = -1
        var depth = 0
        var inString = false
        var escaped = false

        for (i in text.indices) {
            val ch = text[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
                continue
            }
            when (ch) {
                '"' -> inString = true
                '{' -> {
                    if (depth == 0) start = i
                    depth++
                }
                '}' -> {
                    if (depth > 0) {
                        depth--
                        if (depth == 0 && start >= 0) {
                            return text.substring(start, i + 1)
                        }
                    }
                }
            }
        }
        return null
    }
}

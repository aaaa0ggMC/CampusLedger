package com.aaaa0ggmc.campusledger.agent

import ai.koog.http.client.KoogHttpClient
import ai.koog.http.client.ktor.KtorKoogHttpClient
import ai.koog.prompt.dsl.prompt
import ai.koog.prompt.executor.clients.ConnectionTimeoutConfig
import ai.koog.prompt.executor.clients.LLMClient
import ai.koog.prompt.executor.clients.anthropic.AnthropicClientSettings
import ai.koog.prompt.executor.clients.anthropic.AnthropicLLMClient
import ai.koog.prompt.executor.clients.google.GoogleClientSettings
import ai.koog.prompt.executor.clients.google.GoogleLLMClient
import ai.koog.prompt.executor.clients.openai.OpenAIClientSettings
import ai.koog.prompt.executor.clients.openai.OpenAILLMClient
import ai.koog.prompt.llm.LLMCapability
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.llm.LLMProvider
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 拦截 Koog 底层 HTTP 工厂，把用户配置的自定义 Headers 注入到每一次出站请求中
 * （大小写不敏感覆盖默认 Header，支持自定义代理鉴权、路由标签、Cloudflare Access 等）。
 * 底层基于 Ktor OkHttp 引擎，在 Android 上原生遵守 network_security_config.xml（含 User CA 信任）。
 */
class CustomHeadersKoogHttpClientFactory(
    private val delegate: KoogHttpClient.Factory,
    private val extraHeaders: Map<String, String>,
) : KoogHttpClient.Factory {
    override fun create(
        clientName: String,
        baseUrl: String,
        headers: Map<String, String>,
        queryParameters: Map<String, String>,
        requestTimeoutMillis: Long,
        connectTimeoutMillis: Long,
        socketTimeoutMillis: Long,
        json: Json,
    ): KoogHttpClient {
        val merged = LinkedHashMap<String, String>(headers)
        extraHeaders.forEach { (k, v) ->
            val existing = merged.keys.firstOrNull { it.equals(k, ignoreCase = true) }
            if (existing != null) merged.remove(existing)
            merged[k] = v
        }
        return delegate.create(
            clientName,
            baseUrl,
            merged,
            queryParameters,
            requestTimeoutMillis,
            connectTimeoutMillis,
            socketTimeoutMillis,
            json,
        )
    }
}

/**
 * 基于 JetBrains Koog 1.4.0 的多 Provider 客户端工厂与模型列表探测服务。
 * 支持 OpenAI（及所有 OpenAI 兼容中转/本地端点）、Anthropic、Gemini。
 */
class KoogLlmService(
    private val baseHttpClientProvider: () -> HttpClient = { HttpClient(OkHttp) },
) {
    private val timeoutConfig = ConnectionTimeoutConfig(
        requestTimeoutMillis = 90_000L,
        connectTimeoutMillis = 20_000L,
        socketTimeoutMillis = 90_000L,
    )

    fun createClient(config: AiEndpointConfig): LLMClient {
        val rawBase = config.baseUrl.trim().ifBlank { config.provider.defaultBaseUrl }.trimEnd('/')
        val factory = CustomHeadersKoogHttpClientFactory(
            delegate = KtorKoogHttpClient.Factory(baseClient = baseHttpClientProvider()),
            extraHeaders = config.customHeaders,
        )

        return when (config.provider) {
            AiProvider.OPENAI -> {
                val hasV1 = rawBase.endsWith("/v1", ignoreCase = true)
                val settings = OpenAIClientSettings(
                    baseUrl = rawBase,
                    timeoutConfig = timeoutConfig,
                    chatCompletionsPath = if (hasV1) "chat/completions" else "v1/chat/completions",
                    modelsPath = if (hasV1) "models" else "v1/models",
                )
                OpenAILLMClient(
                    apiKey = config.apiKey.trim(),
                    settings = settings,
                    httpClientFactory = factory,
                )
            }

            AiProvider.ANTHROPIC -> {
                val hasV1 = rawBase.endsWith("/v1", ignoreCase = true)
                val settings = AnthropicClientSettings(
                    baseUrl = rawBase,
                    messagesPath = if (hasV1) "messages" else "v1/messages",
                    modelsPath = if (hasV1) "models" else "v1/models",
                    timeoutConfig = timeoutConfig,
                )
                AnthropicLLMClient(
                    apiKey = config.apiKey.trim(),
                    settings = settings,
                    httpClientFactory = factory,
                )
            }

            AiProvider.GEMINI -> {
                val hasVersion = rawBase.endsWith("/v1beta", ignoreCase = true) ||
                    rawBase.endsWith("/v1", ignoreCase = true)
                val settings = GoogleClientSettings(
                    baseUrl = rawBase,
                    timeoutConfig = timeoutConfig,
                    defaultPath = if (hasVersion) "models" else "v1beta/models",
                )
                GoogleLLMClient(
                    apiKey = config.apiKey.trim(),
                    settings = settings,
                    httpClientFactory = factory,
                )
            }
        }
    }

    fun buildModel(config: AiEndpointConfig): LLModel {
        val modelId = config.model.trim().ifBlank { config.provider.defaultModel }
        val provider = when (config.provider) {
            AiProvider.OPENAI -> LLMProvider.OpenAI
            AiProvider.ANTHROPIC -> LLMProvider.Anthropic
            AiProvider.GEMINI -> LLMProvider.Google
        }
        val caps = buildList {
            add(LLMCapability.Temperature)
            add(LLMCapability.Completion)
            add(LLMCapability.Tools)
            add(LLMCapability.ToolChoice)
            add(LLMCapability.Schema.JSON.Basic)
            if (config.provider == AiProvider.OPENAI) {
                add(LLMCapability.OpenAIEndpoint.Completions)
            }
        }
        return LLModel(
            provider = provider,
            id = modelId,
            capabilities = caps,
        )
    }

    /**
     * 自动拉取端点支持的模型列表：
     * 1. 优先走 Koog 内置 client.models()；
     * 2. 若三方中转站省略了 OpenAI 规范字段（如 owned_by/created）导致严格反序列化失败，
     *    自动用同一 Ktor 客户端 + 自定义 Headers 做宽松 JSON 解析（兼容 data[].id 与 models[].name）。
     */
    suspend fun fetchModels(config: AiEndpointConfig): Result<List<String>> = runCatching {
        val koogAttempt = runCatching {
            val client = createClient(config)
            try {
                client.models().map { it.id.removePrefix("models/") }.distinct().sorted()
            } finally {
                runCatching { client.close() }
            }
        }
        val koogList = koogAttempt.getOrNull().orEmpty()
        if (koogList.isNotEmpty()) return@runCatching koogList

        fetchModelsLenient(config)
    }

    private suspend fun fetchModelsLenient(config: AiEndpointConfig): List<String> {
        val rawBase = config.baseUrl.trim().ifBlank { config.provider.defaultBaseUrl }.trimEnd('/')
        val path = when (config.provider) {
            AiProvider.OPENAI, AiProvider.ANTHROPIC ->
                if (rawBase.endsWith("/v1", ignoreCase = true)) "models" else "v1/models"
            AiProvider.GEMINI ->
                if (rawBase.endsWith("/v1beta", ignoreCase = true) || rawBase.endsWith("/v1", ignoreCase = true)) {
                    "models"
                } else {
                    "v1beta/models"
                }
        }
        val url = "$rawBase/$path"
        val defaultHeaders = LinkedHashMap<String, String>()
        val key = config.apiKey.trim()
        when (config.provider) {
            AiProvider.OPENAI -> if (key.isNotEmpty()) defaultHeaders["Authorization"] = "Bearer $key"
            AiProvider.ANTHROPIC -> {
                if (key.isNotEmpty()) defaultHeaders["x-api-key"] = key
                defaultHeaders["anthropic-version"] = "2023-06-01"
            }
            AiProvider.GEMINI -> if (key.isNotEmpty()) defaultHeaders["x-goog-api-key"] = key
        }
        config.customHeaders.forEach { (k, v) ->
            val existing = defaultHeaders.keys.firstOrNull { it.equals(k, ignoreCase = true) }
            if (existing != null) defaultHeaders.remove(existing)
            defaultHeaders[k] = v
        }

        val http = baseHttpClientProvider()
        try {
            val resp = http.get(url) {
                defaultHeaders.forEach { (k, v) -> header(k, v) }
            }
            val body = resp.bodyAsText()
            if (!resp.status.isSuccess()) {
                error("HTTP ${resp.status.value}: ${body.take(200)}")
            }
            val root = Json { ignoreUnknownKeys = true; isLenient = true }.parseToJsonElement(body).jsonObject
            val ids = mutableListOf<String>()
            root["data"]?.jsonArray?.forEach { el ->
                el.jsonObject["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let(ids::add)
            }
            root["models"]?.jsonArray?.forEach { el ->
                val obj = el.jsonObject
                val id = obj["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/")
                    ?: obj["id"]?.jsonPrimitive?.contentOrNull
                if (!id.isNullOrBlank()) ids.add(id)
            }
            if (ids.isEmpty()) error("端点未返回可识别的模型列表")
            return ids.distinct().sorted()
        } finally {
            runCatching { http.close() }
        }
    }

    /** 测试连接：先尝试拉取模型，若端点不支持 /models 则发一条极简对话探活。 */
    suspend fun testConnection(config: AiEndpointConfig): Result<String> = runCatching {
        val modelsRes = fetchModels(config)
        if (modelsRes.isSuccess) {
            val count = modelsRes.getOrThrow().size
            return@runCatching "连接成功 · 发现 $count 个可用模型"
        }
        val client = createClient(config)
        try {
            val p = prompt("ping") { user("Reply with OK") }
            val resp = client.execute(p, buildModel(config), emptyList())
            val preview = resp.textContent().trim().take(24).ifBlank { "OK" }
            "连接成功 · $preview"
        } finally {
            runCatching { client.close() }
        }
    }
}

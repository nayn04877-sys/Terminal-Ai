package com.forgelab.aiterminal.ai

import com.forgelab.aiterminal.data.model.AiCompletionResult
import com.forgelab.aiterminal.data.model.AiProviderConfig
import com.forgelab.aiterminal.data.model.AiRequestLog
import com.forgelab.aiterminal.data.model.ProviderType
import com.forgelab.aiterminal.data.model.TokenUsage
import com.forgelab.aiterminal.data.repository.AiProviderRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

data class ChatTurn(
    val role: String, // "system", "user", "assistant"
    val content: String
)

interface AiProviderAdapter {
    suspend fun complete(
        config: AiProviderConfig,
        apiKey: String,
        messages: List<ChatTurn>,
        onStreamDelta: ((String) -> Unit)? = null
    ): AiCompletionResult
}

class OpenAiCompatibleAdapter(
    private val json: Json = Json { ignoreUnknownKeys = true }
) : AiProviderAdapter {

    override suspend fun complete(
        config: AiProviderConfig,
        apiKey: String,
        messages: List<ChatTurn>,
        onStreamDelta: ((String) -> Unit)?
    ): AiCompletionResult = withContext(Dispatchers.IO) {
        val url = joinUrl(config.baseUrl, config.endpoint)
        val useStream = config.streamingSupported && onStreamDelta != null

        val payload = buildJsonObject {
            put("model", JsonPrimitive(config.modelId))
            put("temperature", JsonPrimitive(config.temperature))
            put("max_tokens", JsonPrimitive(config.maxOutputTokens))
            if (useStream) put("stream", JsonPrimitive(true))
            put("messages", buildJsonArray {
                messages.forEach { msg ->
                    add(buildJsonObject {
                        put("role", JsonPrimitive(msg.role))
                        put("content", JsonPrimitive(msg.content))
                    })
                }
            })
        }

        val client = buildClient(config.timeoutSeconds)
        val reqBuilder = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json")

        if (apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        }
        if (config.type == ProviderType.OPENROUTER) {
            reqBuilder.header("HTTP-Referer", "https://forgelab.dev")
            reqBuilder.header("X-Title", "ForgeLab AI Terminal")
        }
        config.customHeaders.forEach { (k, v) ->
            if (k.isNotBlank()) reqBuilder.header(k, v)
        }

        val startMs = System.currentTimeMillis()
        client.newCall(reqBuilder.build()).execute().use { response ->
            val latency = System.currentTimeMillis() - startMs
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                throw AiHttpException(response.code, "HTTP ${response.code}: ${errBody.take(600)}")
            }

            if (useStream) {
                val stream = response.body?.byteStream()
                    ?: throw AiHttpException(response.code, "Empty streaming body")
                val accumulated = StringBuilder()
                BufferedReader(InputStreamReader(stream)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        val trimmed = line?.trim().orEmpty()
                        if (!trimmed.startsWith("data:")) continue
                        val dataPart = trimmed.removePrefix("data:").trim()
                        if (dataPart == "[DONE]") break
                        runCatching {
                            val obj = json.parseToJsonElement(dataPart).jsonObject
                            val delta = obj["choices"]?.jsonArray?.firstOrNull()
                                ?.jsonObject?.get("delta")
                                ?.jsonObject?.get("content")
                                ?.jsonPrimitive?.contentOrNull
                            if (!delta.isNullOrEmpty()) {
                                accumulated.append(delta)
                                onStreamDelta?.invoke(delta)
                            }
                        }
                    }
                }
                return@withContext AiCompletionResult(
                    content = accumulated.toString(),
                    httpStatus = response.code,
                    latencyMs = latency,
                    tokenUsage = null,
                    modelUsed = config.modelId
                )
            }

            val raw = response.body?.string().orEmpty()
            val obj = json.parseToJsonElement(raw).jsonObject
            val content = obj["choices"]?.jsonArray?.firstOrNull()
                ?.jsonObject?.get("message")
                ?.jsonObject?.get("content")
                ?.jsonPrimitive?.contentOrNull
                ?: throw AiHttpException(response.code, "Missing choices[0].message.content in response")

            val usageObj = obj["usage"]?.jsonObject
            val usage = usageObj?.let {
                TokenUsage(
                    promptTokens = it["prompt_tokens"]?.jsonPrimitive?.intOrNull ?: 0,
                    completionTokens = it["completion_tokens"]?.jsonPrimitive?.intOrNull ?: 0,
                    totalTokens = it["total_tokens"]?.jsonPrimitive?.intOrNull ?: 0
                )
            }

            AiCompletionResult(
                content = content,
                httpStatus = response.code,
                latencyMs = latency,
                tokenUsage = usage,
                modelUsed = config.modelId
            )
        }
    }
}

class GoogleGeminiAdapter(
    private val json: Json = Json { ignoreUnknownKeys = true }
) : AiProviderAdapter {

    override suspend fun complete(
        config: AiProviderConfig,
        apiKey: String,
        messages: List<ChatTurn>,
        onStreamDelta: ((String) -> Unit)?
    ): AiCompletionResult = withContext(Dispatchers.IO) {
        val resolvedEndpoint = config.endpoint.replace("{model}", config.modelId)
        val url = joinUrl(config.baseUrl, resolvedEndpoint)

        val systemText = messages.filter { it.role == "system" }.joinToString("\n") { it.content }
        val nonSystem = messages.filter { it.role != "system" }

        val payload = buildJsonObject {
            if (systemText.isNotBlank()) {
                put("system_instruction", buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", JsonPrimitive(systemText)) })
                    })
                })
            }
            put("contents", buildJsonArray {
                nonSystem.forEach { msg ->
                    val geminiRole = if (msg.role == "assistant") "model" else "user"
                    add(buildJsonObject {
                        put("role", JsonPrimitive(geminiRole))
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", JsonPrimitive(msg.content)) })
                        })
                    })
                }
            })
            put("generationConfig", buildJsonObject {
                put("temperature", JsonPrimitive(config.temperature))
                put("maxOutputTokens", JsonPrimitive(config.maxOutputTokens))
            })
        }

        val client = buildClient(config.timeoutSeconds)
        val reqBuilder = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json")

        if (apiKey.isNotBlank()) {
            reqBuilder.header("x-goog-api-key", apiKey)
        }
        config.customHeaders.forEach { (k, v) ->
            if (k.isNotBlank()) reqBuilder.header(k, v)
        }

        val startMs = System.currentTimeMillis()
        client.newCall(reqBuilder.build()).execute().use { response ->
            val latency = System.currentTimeMillis() - startMs
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw AiHttpException(response.code, "Gemini HTTP ${response.code}: ${raw.take(600)}")
            }

            val obj = json.parseToJsonElement(raw).jsonObject
            val parts = obj["candidates"]?.jsonArray?.firstOrNull()
                ?.jsonObject?.get("content")
                ?.jsonObject?.get("parts")?.jsonArray
                ?: throw AiHttpException(response.code, "Gemini response missing candidates[0].content.parts")

            val text = parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                .joinToString("")
            onStreamDelta?.invoke(text)

            val meta = obj["usageMetadata"]?.jsonObject
            val usage = meta?.let {
                TokenUsage(
                    promptTokens = it["promptTokenCount"]?.jsonPrimitive?.intOrNull ?: 0,
                    completionTokens = it["candidatesTokenCount"]?.jsonPrimitive?.intOrNull ?: 0,
                    totalTokens = it["totalTokenCount"]?.jsonPrimitive?.intOrNull ?: 0
                )
            }

            AiCompletionResult(
                content = text,
                httpStatus = response.code,
                latencyMs = latency,
                tokenUsage = usage,
                modelUsed = config.modelId
            )
        }
    }
}

class AnthropicAdapter(
    private val json: Json = Json { ignoreUnknownKeys = true }
) : AiProviderAdapter {

    override suspend fun complete(
        config: AiProviderConfig,
        apiKey: String,
        messages: List<ChatTurn>,
        onStreamDelta: ((String) -> Unit)?
    ): AiCompletionResult = withContext(Dispatchers.IO) {
        val url = joinUrl(config.baseUrl, config.endpoint)
        val systemText = messages.filter { it.role == "system" }.joinToString("\n") { it.content }
        val nonSystem = messages.filter { it.role != "system" }

        val payload = buildJsonObject {
            put("model", JsonPrimitive(config.modelId))
            put("max_tokens", JsonPrimitive(config.maxOutputTokens))
            put("temperature", JsonPrimitive(config.temperature))
            if (systemText.isNotBlank()) {
                put("system", JsonPrimitive(systemText))
            }
            put("messages", buildJsonArray {
                nonSystem.forEach { msg ->
                    add(buildJsonObject {
                        put("role", JsonPrimitive(if (msg.role == "assistant") "assistant" else "user"))
                        put("content", JsonPrimitive(msg.content))
                    })
                }
            })
        }

        val client = buildClient(config.timeoutSeconds)
        val reqBuilder = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json")
            .header("anthropic-version", "2023-06-01")

        if (apiKey.isNotBlank()) {
            reqBuilder.header("x-api-key", apiKey)
        }
        config.customHeaders.forEach { (k, v) ->
            if (k.isNotBlank()) reqBuilder.header(k, v)
        }

        val startMs = System.currentTimeMillis()
        client.newCall(reqBuilder.build()).execute().use { response ->
            val latency = System.currentTimeMillis() - startMs
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw AiHttpException(response.code, "Anthropic HTTP ${response.code}: ${raw.take(600)}")
            }
            val obj = json.parseToJsonElement(raw).jsonObject
            val blocks = obj["content"]?.jsonArray
                ?: throw AiHttpException(response.code, "Anthropic response missing content array")
            val text = blocks.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                .joinToString("")
            onStreamDelta?.invoke(text)

            val usageObj = obj["usage"]?.jsonObject
            val usage = usageObj?.let {
                val inputTok = it["input_tokens"]?.jsonPrimitive?.intOrNull ?: 0
                val outputTok = it["output_tokens"]?.jsonPrimitive?.intOrNull ?: 0
                TokenUsage(inputTok, outputTok, inputTok + outputTok)
            }

            AiCompletionResult(
                content = text,
                httpStatus = response.code,
                latencyMs = latency,
                tokenUsage = usage,
                modelUsed = config.modelId
            )
        }
    }
}

class CustomHttpAdapter(
    private val json: Json = Json { ignoreUnknownKeys = true }
) : AiProviderAdapter {

    override suspend fun complete(
        config: AiProviderConfig,
        apiKey: String,
        messages: List<ChatTurn>,
        onStreamDelta: ((String) -> Unit)?
    ): AiCompletionResult = withContext(Dispatchers.IO) {
        val url = joinUrl(config.baseUrl, config.endpoint)
        val payload = buildJsonObject {
            put("model", JsonPrimitive(config.modelId))
            put("temperature", JsonPrimitive(config.temperature))
            put("max_tokens", JsonPrimitive(config.maxOutputTokens))
            put("messages", buildJsonArray {
                messages.forEach { msg ->
                    add(buildJsonObject {
                        put("role", JsonPrimitive(msg.role))
                        put("content", JsonPrimitive(msg.content))
                    })
                }
            })
        }

        val client = buildClient(config.timeoutSeconds)
        val reqBuilder = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json")

        if (apiKey.isNotBlank() && !config.customHeaders.keys.any { it.equals("Authorization", ignoreCase = true) }) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        }
        config.customHeaders.forEach { (k, v) ->
            if (k.isNotBlank()) reqBuilder.header(k, v)
        }

        val startMs = System.currentTimeMillis()
        client.newCall(reqBuilder.build()).execute().use { response ->
            val latency = System.currentTimeMillis() - startMs
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw AiHttpException(response.code, "HTTP ${response.code}: ${raw.take(600)}")
            }
            val parsed = runCatching { json.parseToJsonElement(raw) }.getOrNull()
            val text = extractFlexibleResponseText(parsed) ?: raw
            onStreamDelta?.invoke(text)

            AiCompletionResult(
                content = text,
                httpStatus = response.code,
                latencyMs = latency,
                tokenUsage = null,
                modelUsed = config.modelId
            )
        }
    }

    private fun extractFlexibleResponseText(element: JsonElement?): String? {
        if (element == null) return null
        return when (element) {
            is JsonPrimitive -> element.contentOrNull
            is JsonArray -> element.firstOrNull()?.let { extractFlexibleResponseText(it) }
            is JsonObject -> {
                element["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
                    ?: element["response"]?.jsonPrimitive?.contentOrNull
                    ?: element["output"]?.jsonPrimitive?.contentOrNull
                    ?: element["text"]?.jsonPrimitive?.contentOrNull
                    ?: element["content"]?.let { extractFlexibleResponseText(it) }
            }
        }
    }
}

class AiHttpException(val statusCode: Int, message: String) : Exception(message)

class AiProviderRouter(
    private val repository: AiProviderRepository
) {
    private val openAiAdapter = OpenAiCompatibleAdapter()
    private val geminiAdapter = GoogleGeminiAdapter()
    private val anthropicAdapter = AnthropicAdapter()
    private val customAdapter = CustomHttpAdapter()

    suspend fun completeWithProvider(
        config: AiProviderConfig,
        messages: List<ChatTurn>,
        onStreamDelta: ((String) -> Unit)? = null
    ): Result<AiCompletionResult> {
        if (!config.isEnabled) {
            return Result.failure(IllegalStateException("Provider '${config.name}' is disabled."))
        }
        val apiKey = repository.getApiKey(config.id)
        if (apiKey.isBlank() && config.type != ProviderType.CUSTOM_HTTP) {
            return Result.failure(IllegalStateException("No API key configured for '${config.name}'. Open AI Models to set your key."))
        }

        val adapter = when (config.type) {
            ProviderType.OPENAI_COMPATIBLE,
            ProviderType.OPENROUTER -> openAiAdapter
            ProviderType.GOOGLE_GEMINI -> geminiAdapter
            ProviderType.ANTHROPIC -> anthropicAdapter
            ProviderType.MONGODB_AI,
            ProviderType.CUSTOM_HTTP -> customAdapter
        }

        val start = System.currentTimeMillis()
        return try {
            val result = adapter.complete(config, apiKey, messages, onStreamDelta)
            repository.appendLog(
                AiRequestLog(
                    providerName = config.name,
                    modelId = config.modelId,
                    httpStatus = result.httpStatus,
                    latencyMs = result.latencyMs,
                    success = true,
                    tokenUsage = result.tokenUsage
                )
            )
            Result.success(result)
        } catch (t: Throwable) {
            val status = (t as? AiHttpException)?.statusCode ?: 0
            repository.appendLog(
                AiRequestLog(
                    providerName = config.name,
                    modelId = config.modelId,
                    httpStatus = status,
                    latencyMs = System.currentTimeMillis() - start,
                    success = false,
                    errorSummary = t.message?.take(240)
                )
            )
            Result.failure(t)
        }
    }

    suspend fun testConnection(config: AiProviderConfig): Result<AiCompletionResult> {
        return completeWithProvider(
            config = config.copy(streamingSupported = false, maxOutputTokens = 32),
            messages = listOf(ChatTurn("user", "Reply with OK."))
        )
    }

    suspend fun fetchAvailableModels(config: AiProviderConfig): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val apiKey = repository.getApiKey(config.id)
            val client = buildClient(config.timeoutSeconds)
            val jsonParser = Json { ignoreUnknownKeys = true }

            val modelsUrl = when (config.type) {
                ProviderType.GOOGLE_GEMINI -> joinUrl(config.baseUrl, "/models")
                else -> joinUrl(config.baseUrl, "/models")
            }

            val reqBuilder = Request.Builder().url(modelsUrl).get()
            when (config.type) {
                ProviderType.GOOGLE_GEMINI -> if (apiKey.isNotBlank()) reqBuilder.header("x-goog-api-key", apiKey)
                ProviderType.ANTHROPIC -> {
                    if (apiKey.isNotBlank()) reqBuilder.header("x-api-key", apiKey)
                    reqBuilder.header("anthropic-version", "2023-06-01")
                }
                else -> if (apiKey.isNotBlank()) reqBuilder.header("Authorization", "Bearer $apiKey")
            }
            config.customHeaders.forEach { (k, v) -> if (k.isNotBlank()) reqBuilder.header(k, v) }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw AiHttpException(resp.code, "Fetch models HTTP ${resp.code}: ${raw.take(300)}")
                }
                val root = jsonParser.parseToJsonElement(raw).jsonObject
                val list = when (config.type) {
                    ProviderType.GOOGLE_GEMINI -> {
                        root["models"]?.jsonArray?.mapNotNull { el ->
                            el.jsonObject["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/")
                        }.orEmpty()
                    }
                    else -> {
                        root["data"]?.jsonArray?.mapNotNull { el ->
                            el.jsonObject["id"]?.jsonPrimitive?.contentOrNull
                        }.orEmpty()
                    }
                }
                list.distinct().sorted()
            }
        }
    }
}

private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

private fun joinUrl(baseUrl: String, endpoint: String): String {
    val cleanBase = baseUrl.trimEnd('/')
    val cleanEnd = if (endpoint.startsWith("/")) endpoint else "/$endpoint"
    return cleanBase + cleanEnd
}

private fun buildClient(timeoutSeconds: Int): OkHttpClient {
    val sec = timeoutSeconds.coerceIn(5, 300).toLong()
    return OkHttpClient.Builder()
        .connectTimeout(sec, TimeUnit.SECONDS)
        .readTimeout(sec, TimeUnit.SECONDS)
        .writeTimeout(sec, TimeUnit.SECONDS)
        .build()
}

package com.example.util

import com.example.model.AiProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object LereonAiService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    const val ANTHROPIC_API_VERSION = "2023-06-01"

    suspend fun sendChatMessage(
        provider: AiProvider,
        apiKey: String,
        model: String,
        endpointUrl: String,
        userPrompt: String,
        systemContext: String = "You are Lereon Studio AI, an expert programming assistant built by LEREON Technologies. Provide concise, modern, and production-grade code with clear explanations.",
        onChunk: (String) -> Unit = {}
    ): Result<String> {
        val resolvedModel = model.trim().ifBlank { provider.recommendedModels.firstOrNull().orEmpty() }
        val resolvedBase = endpointUrl.trim().ifBlank { provider.defaultBaseUrl }.removeSuffix("/")

        if (provider.requiresApiKey && apiKey.isBlank()) {
            val helpHint = if (provider.apiKeyHelpUrl.isNotBlank()) {
                "${provider.displayName} requires an API key from ${provider.apiKeyHelpUrl}. Add your key in Settings -> AI Models."
            } else {
                "Please configure your ${provider.displayName} API key in Settings -> AI Models."
            }
            return Result.failure(IllegalStateException(helpHint))
        }

        return when (provider) {
            AiProvider.GEMINI -> sendGeminiApiMessage(
                baseUrl = resolvedBase,
                apiKey = apiKey.trim(),
                model = resolvedModel,
                userPrompt = userPrompt,
                systemContext = systemContext,
                onChunk = onChunk
            )
            AiProvider.ANTHROPIC -> sendAnthropicMessage(
                baseUrl = resolvedBase,
                apiKey = apiKey.trim(),
                model = resolvedModel,
                userPrompt = userPrompt,
                systemContext = systemContext,
                onChunk = onChunk
            )
            AiProvider.PERPLEXITY -> sendPerplexityAgentMessage(
                baseUrl = resolvedBase,
                apiKey = apiKey.trim(),
                model = resolvedModel,
                userPrompt = userPrompt,
                systemContext = systemContext,
                onChunk = onChunk
            )
            AiProvider.COHERE -> {
                if (resolvedBase.endsWith("/v2")) {
                    sendCohereNativeV2Message(
                        baseUrl = resolvedBase,
                        apiKey = apiKey.trim(),
                        model = resolvedModel,
                        userPrompt = userPrompt,
                        systemContext = systemContext,
                        onChunk = onChunk
                    )
                } else {
                    sendOpenAiCompatibleMessage(
                        provider = provider,
                        targetUrl = resolveChatCompletionsUrl(provider, resolvedBase),
                        apiKey = apiKey.trim(),
                        model = resolvedModel,
                        userPrompt = userPrompt,
                        systemContext = systemContext,
                        onChunk = onChunk
                    )
                }
            }
            else -> sendOpenAiCompatibleMessage(
                provider = provider,
                targetUrl = resolveChatCompletionsUrl(provider, resolvedBase),
                apiKey = apiKey.trim(),
                model = resolvedModel,
                userPrompt = userPrompt,
                systemContext = systemContext,
                onChunk = onChunk
            )
        }
    }

    internal fun resolveChatCompletionsUrl(provider: AiProvider, baseOrFullUrl: String): String {
        val clean = baseOrFullUrl.trim().ifBlank { provider.defaultBaseUrl }.removeSuffix("/")
        return when {
            clean.endsWith("/chat/completions") -> clean
            provider == AiProvider.OLLAMA && !clean.endsWith("/v1") -> "$clean/v1/chat/completions"
            else -> "$clean/chat/completions"
        }
    }

    internal fun buildAnthropicPayload(
        model: String,
        systemContext: String,
        userPrompt: String
    ): JSONObject {
        return JSONObject().apply {
            put("model", model)
            put("max_tokens", 4096)
            put("system", systemContext)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", userPrompt)
                })
            })
        }
    }

    internal fun parseAnthropicResponseText(responseBody: String): String {
        val json = JSONObject(responseBody)
        val contentArr = json.optJSONArray("content") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until contentArr.length()) {
            val block = contentArr.optJSONObject(i) ?: continue
            if (block.optString("type") == "text") {
                val txt = block.optString("text")
                if (txt.isNotEmpty()) sb.append(txt)
            }
        }
        return sb.toString().trim()
    }

    internal fun buildPerplexityAgentPayload(
        model: String,
        systemContext: String,
        userPrompt: String
    ): JSONObject {
        return JSONObject().apply {
            put("model", model)
            put("instructions", systemContext)
            put("input", userPrompt)
            put("max_output_tokens", 4096)
        }
    }

    internal fun parsePerplexityResponseText(responseBody: String): String {
        val json = JSONObject(responseBody)
        val topOutputText = json.optString("output_text", "").trim()
        if (topOutputText.isNotBlank()) return topOutputText

        val outputArr = json.optJSONArray("output")
        if (outputArr != null) {
            val sb = StringBuilder()
            for (i in 0 until outputArr.length()) {
                val item = outputArr.optJSONObject(i) ?: continue
                val contentArr = item.optJSONArray("content") ?: continue
                for (j in 0 until contentArr.length()) {
                    val part = contentArr.optJSONObject(j) ?: continue
                    val partType = part.optString("type")
                    if (partType == "output_text" || partType == "text") {
                        val txt = part.optString("text")
                        if (txt.isNotEmpty()) sb.append(txt)
                    }
                }
            }
            val parsed = sb.toString().trim()
            if (parsed.isNotBlank()) return parsed
        }

        // OpenAI-compatible fallback if user points Perplexity to a custom gateway
        val choices = json.optJSONArray("choices")
        if (choices != null && choices.length() > 0) {
            return choices.getJSONObject(0).optJSONObject("message")?.optString("content").orEmpty().trim()
        }
        return ""
    }

    private suspend fun sendAnthropicMessage(
        baseUrl: String,
        apiKey: String,
        model: String,
        userPrompt: String,
        systemContext: String,
        onChunk: (String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val targetUrl = if (baseUrl.endsWith("/messages")) baseUrl else "$baseUrl/messages"
            val payload = buildAnthropicPayload(model, systemContext, userPrompt)
            val request = Request.Builder()
                .url(targetUrl)
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .addHeader("Content-Type", "application/json")
                .addHeader("x-api-key", apiKey)
                .addHeader("anthropic-version", ANTHROPIC_API_VERSION)
                .build()

            val response = client.newCall(request).execute()
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return@withContext Result.failure(RuntimeException(extractHttpError(response.code, response.message, body)))
            }
            val text = parseAnthropicResponseText(body)
            if (text.isBlank()) {
                Result.failure(RuntimeException("Anthropic returned an empty message."))
            } else {
                onChunk(text)
                Result.success(text)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun sendPerplexityAgentMessage(
        baseUrl: String,
        apiKey: String,
        model: String,
        userPrompt: String,
        systemContext: String,
        onChunk: (String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val targetUrl = when {
                baseUrl.endsWith("/agent") -> baseUrl
                baseUrl.endsWith("/chat/completions") -> baseUrl
                else -> "$baseUrl/agent"
            }
            val payload = if (targetUrl.endsWith("/chat/completions")) {
                buildOpenAiPayload(model, systemContext, userPrompt)
            } else {
                buildPerplexityAgentPayload(model, systemContext, userPrompt)
            }
            val request = Request.Builder()
                .url(targetUrl)
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .addHeader("Content-Type", "application/json")
                .addHeader("Authorization", "Bearer $apiKey")
                .build()

            val response = client.newCall(request).execute()
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return@withContext Result.failure(RuntimeException(extractHttpError(response.code, response.message, body)))
            }
            val text = parsePerplexityResponseText(body)
            if (text.isBlank()) {
                Result.failure(RuntimeException("Perplexity returned an empty response."))
            } else {
                onChunk(text)
                Result.success(text)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun sendCohereNativeV2Message(
        baseUrl: String,
        apiKey: String,
        model: String,
        userPrompt: String,
        systemContext: String,
        onChunk: (String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val targetUrl = if (baseUrl.endsWith("/chat")) baseUrl else "$baseUrl/chat"
            val payload = JSONObject().apply {
                put("model", model)
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", systemContext)
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", userPrompt)
                    })
                })
            }
            val request = Request.Builder()
                .url(targetUrl)
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .addHeader("Content-Type", "application/json")
                .addHeader("Authorization", "Bearer $apiKey")
                .build()

            val response = client.newCall(request).execute()
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return@withContext Result.failure(RuntimeException(extractHttpError(response.code, response.message, body)))
            }
            val json = JSONObject(body)
            val contentArr = json.optJSONObject("message")?.optJSONArray("content")
            val text = buildString {
                if (contentArr != null) {
                    for (i in 0 until contentArr.length()) {
                        val part = contentArr.optJSONObject(i) ?: continue
                        append(part.optString("text", ""))
                    }
                }
            }.trim()
            if (text.isBlank()) {
                Result.failure(RuntimeException("Cohere returned an empty response."))
            } else {
                onChunk(text)
                Result.success(text)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildOpenAiPayload(
        model: String,
        systemContext: String,
        userPrompt: String
    ): JSONObject {
        val messagesArray = JSONArray().apply {
            put(JSONObject().apply {
                put("role", "system")
                put("content", systemContext)
            })
            put(JSONObject().apply {
                put("role", "user")
                put("content", userPrompt)
            })
        }
        return JSONObject().apply {
            put("model", model)
            put("messages", messagesArray)
            put("temperature", 0.25)
        }
    }

    private suspend fun sendOpenAiCompatibleMessage(
        provider: AiProvider,
        targetUrl: String,
        apiKey: String,
        model: String,
        userPrompt: String,
        systemContext: String,
        onChunk: (String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val requestBodyJson = buildOpenAiPayload(model, systemContext, userPrompt)
            val requestBuilder = Request.Builder()
                .url(targetUrl)
                .post(requestBodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
                .addHeader("Content-Type", "application/json")
                .addHeader("HTTP-Referer", "https://lereontech.netlify.app")
                .addHeader("X-Title", "Lereon Studio")

            if (apiKey.isNotBlank()) {
                requestBuilder.addHeader("Authorization", "Bearer $apiKey")
            }

            val response = client.newCall(requestBuilder.build()).execute()
            val responseBody = response.body?.string().orEmpty()

            if (!response.isSuccessful) {
                return@withContext Result.failure(
                    RuntimeException(extractHttpError(response.code, response.message, responseBody))
                )
            }

            val jsonResponse = JSONObject(responseBody)
            val choices = jsonResponse.optJSONArray("choices")
            if (choices != null && choices.length() > 0) {
                val messageObj = choices.getJSONObject(0).optJSONObject("message")
                val contentText = messageObj?.optString("content").orEmpty()
                if (contentText.isBlank()) {
                    Result.failure(RuntimeException("Empty response returned by ${provider.displayName}"))
                } else {
                    onChunk(contentText)
                    Result.success(contentText)
                }
            } else {
                Result.failure(RuntimeException("No response choices returned by ${provider.displayName}"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun extractHttpError(code: Int, statusMessage: String, body: String): String {
        val detail = try {
            val errJson = JSONObject(body)
            when {
                errJson.has("error") -> {
                    val errObj = errJson.optJSONObject("error")
                    errObj?.optString("message")?.takeIf { it.isNotBlank() }
                        ?: errJson.optString("error").takeIf { it.isNotBlank() }
                }
                errJson.has("message") -> errJson.optString("message").takeIf { it.isNotBlank() }
                else -> null
            }
        } catch (_: Exception) {
            null
        } ?: body.take(220).ifBlank { statusMessage }
        return "AI Request Failed (HTTP $code): $detail"
    }

    internal fun buildGeminiPayload(
        systemContext: String,
        userPrompt: String
    ): JSONObject {
        return JSONObject().apply {
            if (systemContext.isNotBlank()) {
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply { put("text", systemContext) })
                    })
                })
            }
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply { put("text", userPrompt) })
                    })
                })
            })
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.25)
            })
        }
    }

    private fun extractGeminiTextFromCandidateJson(root: JSONObject): String {
        val candidates = root.optJSONArray("candidates") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until candidates.length()) {
            val parts = candidates.optJSONObject(i)
                ?.optJSONObject("content")
                ?.optJSONArray("parts") ?: continue
            for (j in 0 until parts.length()) {
                val text = parts.optJSONObject(j)?.optString("text").orEmpty()
                if (text.isNotEmpty()) sb.append(text)
            }
        }
        return sb.toString()
    }

    private suspend fun sendGeminiApiMessage(
        baseUrl: String,
        apiKey: String,
        model: String,
        userPrompt: String,
        systemContext: String,
        onChunk: (String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val trimmedBase = baseUrl.trim()
            val normalizedBase = if (trimmedBase.startsWith("http://") || trimmedBase.startsWith("https://")) {
                trimmedBase.removeSuffix("/")
            } else {
                AiProvider.GEMINI.defaultBaseUrl
            }
            val versionedBase = if (normalizedBase.endsWith("/v1beta") || normalizedBase.endsWith("/v1")) {
                normalizedBase
            } else {
                "$normalizedBase/v1beta"
            }
            val cleanModel = model.removePrefix("models/").ifBlank { "gemini-3.8-flash" }
            val streamUrl = "$versionedBase/models/$cleanModel:streamGenerateContent?alt=sse"
            val payload = buildGeminiPayload(systemContext, userPrompt)

            val request = Request.Builder()
                .url(streamUrl)
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .addHeader("Content-Type", "application/json")
                .addHeader("x-goog-api-key", apiKey)
                .build()

            val response = client.newCall(request).execute()
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                response.close()
                return@withContext Result.failure(
                    RuntimeException(extractHttpError(response.code, response.message, errBody))
                )
            }

            val fullText = StringBuilder()
            val rawFallback = StringBuilder()
            response.body?.use { body ->
                val source = body.source()
                withTimeout(60_000L) {
                    while (!source.exhausted()) {
                        val line = source.readUtf8Line() ?: break
                        if (line.startsWith("data:")) {
                            val jsonStr = line.removePrefix("data:").trim()
                            if (jsonStr.isNotBlank() && jsonStr != "[DONE]") {
                                try {
                                    val chunkObj = JSONObject(jsonStr)
                                    val piece = extractGeminiTextFromCandidateJson(chunkObj)
                                    if (piece.isNotEmpty()) {
                                        fullText.append(piece)
                                        onChunk(fullText.toString())
                                    }
                                } catch (_: Exception) {
                                    // Ignore partial SSE keepalive lines
                                }
                            }
                        } else if (line.isNotBlank()) {
                            rawFallback.append(line)
                        }
                    }
                }
            }

            if (fullText.isEmpty() && rawFallback.isNotEmpty()) {
                try {
                    val json = JSONObject(rawFallback.toString())
                    val text = extractGeminiTextFromCandidateJson(json)
                    if (text.isNotEmpty()) {
                        fullText.append(text)
                        onChunk(text)
                    }
                } catch (_: Exception) {
                }
            }

            val finalStr = fullText.toString()
            if (finalStr.isBlank()) {
                Result.failure(RuntimeException("Gemini returned an empty response. Verify your API key and selected model."))
            } else {
                Result.success(finalStr)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

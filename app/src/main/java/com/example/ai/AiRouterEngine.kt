package com.example.ai

import com.example.data.local.UserSettings
import com.example.model.AiProvider
import com.example.security.SecurityEngine
import com.example.util.LereonAiService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class RoutedModelDecision(
    val provider: AiProvider,
    val model: String,
    val endpointUrl: String,
    val apiKey: String,
    val reason: String
)

object AiRouterEngine {

    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val _telemetry = MutableStateFlow(AiTelemetrySnapshot())
    val telemetry: StateFlow<AiTelemetrySnapshot> = _telemetry.asStateFlow()

    fun selectRoute(
        role: AgentRole,
        settings: UserSettings,
        prompt: String
    ): RoutedModelDecision {
        val routeMode = AiRouteMode.fromString(settings.aiRouteMode)
        val baseProvider = settings.aiProviderEnum
        val cred = settings.credentialFor(baseProvider)
        val configuredModel = cred.model.ifBlank {
            baseProvider.recommendedModels.firstOrNull() ?: "gemini-3.8-flash"
        }

        // If selected provider requires an API key and none is configured, route to another keyed provider if available
        if (baseProvider.requiresApiKey && cred.apiKey.isBlank()) {
            val alternate = AiProvider.entries.firstOrNull {
                it != baseProvider && it.requiresApiKey && settings.hasUsableAuth(it)
            }
            if (alternate != null) {
                val altCred = settings.credentialFor(alternate)
                val altModel = selectModelForRouteMode(
                    provider = alternate,
                    routeMode = routeMode,
                    configuredModel = altCred.model.ifBlank { alternate.recommendedModels.firstOrNull().orEmpty() },
                    role = role,
                    prompt = prompt
                )
                return RoutedModelDecision(
                    provider = alternate,
                    model = altModel,
                    endpointUrl = altCred.endpointUrl.ifBlank { alternate.defaultBaseUrl },
                    apiKey = altCred.apiKey,
                    reason = "Routed to ${alternate.displayName} (no ${baseProvider.displayName} API key configured)"
                )
            }
        }

        val chosenModel = selectModelForRouteMode(
            provider = baseProvider,
            routeMode = routeMode,
            configuredModel = configuredModel,
            role = role,
            prompt = prompt
        )

        return RoutedModelDecision(
            provider = baseProvider,
            model = chosenModel,
            endpointUrl = cred.endpointUrl.ifBlank { baseProvider.defaultBaseUrl },
            apiKey = cred.apiKey,
            reason = "${routeMode.displayName} • ${role.shortLabel}"
        )
    }

    internal fun selectModelForRouteMode(
        provider: AiProvider,
        routeMode: AiRouteMode,
        configuredModel: String,
        role: AgentRole,
        prompt: String
    ): String {
        val isHeavyTask = role in setOf(AgentRole.PLANNING, AgentRole.DEBUGGING, AgentRole.REVIEW, AgentRole.CODING) ||
            prompt.length > 260

        fun fastModelFor(p: AiProvider): String = when (p) {
            AiProvider.GEMINI -> "gemini-3.5-flash-lite"
            AiProvider.ANTHROPIC -> "claude-haiku-5-5"
            AiProvider.OPENAI -> "gpt-6-luna"
            AiProvider.GROQ -> "openai/gpt-oss-20b"
            AiProvider.OPENROUTER -> "openrouter/free"
            AiProvider.DEEPSEEK -> "deepseek-flash"
            AiProvider.GROK -> "grok-4.1-fast"
            AiProvider.MISTRAL -> "ministral-8b-2512"
            AiProvider.TOGETHER -> "Qwen/Qwen3.8-Flash"
            AiProvider.PERPLEXITY -> "perplexity/sonar"
            AiProvider.COHERE -> "command-r7b"
            AiProvider.CEREBRAS -> "qwen-3.8-27b"
            AiProvider.OLLAMA -> "qwen3.8"
            AiProvider.CUSTOM -> configuredModel
        }

        fun deepModelFor(p: AiProvider): String = when (p) {
            AiProvider.GEMINI -> "gemini-4-argon"
            AiProvider.ANTHROPIC -> "claude-opus-5-5"
            AiProvider.OPENAI -> "gpt-6.2-sol"
            AiProvider.GROQ -> "openai/gpt-oss-120b"
            AiProvider.OPENROUTER -> "qwen/qwen3-next-80b-a3b-instruct:free"
            AiProvider.DEEPSEEK -> "deepseek-v4-pro"
            AiProvider.GROK -> "grok-4.7"
            AiProvider.MISTRAL -> "codestral-2508"
            AiProvider.TOGETHER -> "Qwen/Qwen4-Max"
            AiProvider.PERPLEXITY -> "perplexity/sonar-pro"
            AiProvider.COHERE -> "command-a-plus-05-2026"
            AiProvider.CEREBRAS -> "gpt-oss-120b"
            AiProvider.OLLAMA -> "deepseek-r1"
            AiProvider.CUSTOM -> configuredModel
        }

        return when (routeMode) {
            AiRouteMode.MANUAL -> configuredModel
            AiRouteMode.FAST_LITE -> fastModelFor(provider)
            AiRouteMode.DEEP_CODING -> deepModelFor(provider)
            AiRouteMode.AUTO_ROUTER -> when (provider) {
                AiProvider.GEMINI -> if (isHeavyTask) "gemini-3.8-flash" else "gemini-3.5-flash-lite"
                AiProvider.GROQ -> if (isHeavyTask) "qwen/qwen3.8-27b" else "openai/gpt-oss-20b"
                AiProvider.ANTHROPIC -> if (isHeavyTask) "claude-sonnet-5-5" else "claude-haiku-5-5"
                AiProvider.OPENAI -> if (isHeavyTask) "gpt-6.2-sol" else "gpt-6-luna"
                AiProvider.DEEPSEEK -> if (isHeavyTask) "deepseek-v4-pro" else "deepseek-flash"
                AiProvider.GROK -> if (isHeavyTask) "grok-code-fast-1" else "grok-4.1-fast"
                AiProvider.MISTRAL -> if (isHeavyTask) "codestral-2508" else "mistral-small-latest"
                else -> if (isHeavyTask) configuredModel else fastModelFor(provider)
            }
        }
    }

    suspend fun dispatchWithTelemetryAndFallback(
        role: AgentRole,
        settings: UserSettings,
        userPrompt: String,
        systemContext: String,
        onChunk: (String) -> Unit
    ): Result<Pair<String, RoutedModelDecision>> {
        val redactedPrompt = SecurityEngine.redactSecrets(userPrompt)
        val redactedSystem = SecurityEngine.redactSecrets(systemContext)
        val primaryRoute = selectRoute(role, settings, redactedPrompt)
        val startMs = System.currentTimeMillis()
        val estPromptTokens = ((redactedPrompt.length + redactedSystem.length) / 4).toLong().coerceAtLeast(1L)

        _telemetry.value = _telemetry.value.copy(
            totalRequests = _telemetry.value.totalRequests + 1,
            activeRoutedProvider = primaryRoute.provider.displayName,
            activeRoutedModel = primaryRoute.model,
            lastError = null
        )

        val primaryResult = LereonAiService.sendChatMessage(
            provider = primaryRoute.provider,
            apiKey = primaryRoute.apiKey,
            model = primaryRoute.model,
            endpointUrl = primaryRoute.endpointUrl,
            userPrompt = redactedPrompt,
            systemContext = redactedSystem,
            onChunk = onChunk
        )

        primaryResult.onSuccess { text ->
            val latency = System.currentTimeMillis() - startMs
            val estOutTokens = (text.length / 4).toLong().coerceAtLeast(1L)
            _telemetry.value = _telemetry.value.copy(
                successfulRequests = _telemetry.value.successfulRequests + 1,
                estimatedPromptTokens = _telemetry.value.estimatedPromptTokens + estPromptTokens,
                estimatedCompletionTokens = _telemetry.value.estimatedCompletionTokens + estOutTokens,
                lastLatencyMs = latency,
                lastError = null
            )
            return Result.success(text to primaryRoute)
        }

        val err = primaryResult.exceptionOrNull()
        if (err is CancellationException) throw err

        // Automatic fallback to user's configured Gemini API key if primary wasn't Gemini
        if (settings.aiFallbackEnabled &&
            primaryRoute.provider != AiProvider.GEMINI &&
            settings.hasUsableAuth(AiProvider.GEMINI)
        ) {
            val geminiCred = settings.credentialFor(AiProvider.GEMINI)
            val fallbackRoute = RoutedModelDecision(
                provider = AiProvider.GEMINI,
                model = geminiCred.model.ifBlank { "gemini-3.8-flash" },
                endpointUrl = geminiCred.endpointUrl.ifBlank { AiProvider.GEMINI.defaultBaseUrl },
                apiKey = geminiCred.apiKey,
                reason = "Automatic fallback after ${primaryRoute.provider.displayName} error"
            )
            val fallbackResult = LereonAiService.sendChatMessage(
                provider = fallbackRoute.provider,
                apiKey = fallbackRoute.apiKey,
                model = fallbackRoute.model,
                endpointUrl = fallbackRoute.endpointUrl,
                userPrompt = redactedPrompt,
                systemContext = redactedSystem,
                onChunk = onChunk
            )
            fallbackResult.onSuccess { text ->
                val latency = System.currentTimeMillis() - startMs
                val estOutTokens = (text.length / 4).toLong().coerceAtLeast(1L)
                _telemetry.value = _telemetry.value.copy(
                    successfulRequests = _telemetry.value.successfulRequests + 1,
                    fallbackCount = _telemetry.value.fallbackCount + 1,
                    estimatedPromptTokens = _telemetry.value.estimatedPromptTokens + estPromptTokens,
                    estimatedCompletionTokens = _telemetry.value.estimatedCompletionTokens + estOutTokens,
                    lastLatencyMs = latency,
                    activeRoutedProvider = fallbackRoute.provider.displayName,
                    activeRoutedModel = fallbackRoute.model,
                    lastError = "Primary (${primaryRoute.provider.displayName}) failed; recovered via Gemini"
                )
                return Result.success(text to fallbackRoute)
            }
        }

        val finalError = err ?: RuntimeException("AI dispatch failed")
        _telemetry.value = _telemetry.value.copy(
            lastLatencyMs = System.currentTimeMillis() - startMs,
            lastError = SecurityEngine.redactSecrets(finalError.message ?: "Unknown AI failure")
        )
        return Result.failure(finalError)
    }

    /**
     * Dispatches directly to an explicit (provider, model) pair using that provider's saved
     * encrypted credential in [settings]. Used by simultaneous Multi-AI Arena & Team orchestration.
     */
    suspend fun dispatchToSpecificProvider(
        provider: AiProvider,
        model: String,
        role: AgentRole,
        settings: UserSettings,
        userPrompt: String,
        systemContext: String,
        onChunk: (String) -> Unit
    ): Result<Pair<String, RoutedModelDecision>> {
        val redactedPrompt = SecurityEngine.redactSecrets(userPrompt)
        val redactedSystem = SecurityEngine.redactSecrets(systemContext)
        val cred = settings.credentialFor(provider)
        val resolvedModel = model.ifBlank { cred.model }.ifBlank {
            provider.recommendedModels.firstOrNull().orEmpty()
        }
        val route = RoutedModelDecision(
            provider = provider,
            model = resolvedModel,
            endpointUrl = cred.endpointUrl.ifBlank { provider.defaultBaseUrl },
            apiKey = cred.apiKey,
            reason = "${provider.displayName} • ${role.shortLabel}"
        )

        val startMs = System.currentTimeMillis()
        val estPromptTokens = ((redactedPrompt.length + redactedSystem.length) / 4).toLong().coerceAtLeast(1L)

        val res = LereonAiService.sendChatMessage(
            provider = route.provider,
            apiKey = route.apiKey,
            model = route.model,
            endpointUrl = route.endpointUrl,
            userPrompt = redactedPrompt,
            systemContext = redactedSystem,
            onChunk = onChunk
        )

        res.onSuccess { text ->
            val estOutTokens = (text.length / 4).toLong().coerceAtLeast(1L)
            _telemetry.value = _telemetry.value.copy(
                totalRequests = _telemetry.value.totalRequests + 1,
                successfulRequests = _telemetry.value.successfulRequests + 1,
                estimatedPromptTokens = _telemetry.value.estimatedPromptTokens + estPromptTokens,
                estimatedCompletionTokens = _telemetry.value.estimatedCompletionTokens + estOutTokens,
                lastLatencyMs = System.currentTimeMillis() - startMs,
                activeRoutedProvider = route.provider.displayName,
                activeRoutedModel = route.model,
                lastError = null
            )
        }.onFailure { err ->
            if (err is CancellationException) throw err
            _telemetry.value = _telemetry.value.copy(
                totalRequests = _telemetry.value.totalRequests + 1,
                lastError = SecurityEngine.redactSecrets(err.message ?: "Provider call failed")
            )
        }
        return res.map { it to route }
    }

    suspend fun testProviderConnection(
        provider: AiProvider,
        apiKey: String,
        model: String,
        endpointUrl: String
    ): AiConnectionTestResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (provider.requiresApiKey && apiKey.isBlank()) {
            return@withContext AiConnectionTestResult(
                provider = provider,
                model = model,
                isReachable = false,
                latencyMs = 0L,
                detail = "Missing API key for ${provider.displayName}"
            )
        }

        return@withContext try {
            val base = endpointUrl.trim().ifBlank { provider.defaultBaseUrl }.removeSuffix("/")
            when (provider) {
                AiProvider.GEMINI -> {
                    val cleanBase = if (base.startsWith("http://") || base.startsWith("https://")) base else provider.defaultBaseUrl
                    val versionedBase = if (cleanBase.endsWith("/v1beta") || cleanBase.endsWith("/v1")) cleanBase else "$cleanBase/v1beta"
                    val targetModel = model.removePrefix("models/").ifBlank { "gemini-3.8-flash" }
                    val req = Request.Builder()
                        .url("$versionedBase/models/$targetModel")
                        .get()
                        .addHeader("Accept", "application/json")
                        .addHeader("x-goog-api-key", apiKey.trim())
                        .build()
                    val resp = probeClient.newCall(req).execute()
                    val latency = System.currentTimeMillis() - start
                    val ok = resp.isSuccessful
                    val code = resp.code
                    resp.close()
                    AiConnectionTestResult(
                        provider = provider,
                        model = targetModel,
                        isReachable = ok,
                        latencyMs = latency,
                        detail = if (ok) "HTTP $code Gemini API Verified ($targetModel, ${latency}ms)" else "HTTP $code from Gemini Developer API"
                    )
                }
                AiProvider.PERPLEXITY -> {
                    val targetModel = model.ifBlank { provider.recommendedModels.first() }
                    val targetUrl = if (base.endsWith("/agent")) base else "$base/agent"
                    val payload = LereonAiService.buildPerplexityAgentPayload(
                        model = targetModel,
                        systemContext = "Connectivity ping",
                        userPrompt = "Reply OK"
                    ).apply { put("max_output_tokens", 16) }
                    val req = Request.Builder()
                        .url(targetUrl)
                        .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                        .addHeader("Content-Type", "application/json")
                        .addHeader("Authorization", "Bearer ${apiKey.trim()}")
                        .build()
                    val resp = probeClient.newCall(req).execute()
                    val latency = System.currentTimeMillis() - start
                    val ok = resp.isSuccessful
                    val code = resp.code
                    resp.close()
                    AiConnectionTestResult(
                        provider = provider,
                        model = targetModel,
                        isReachable = ok,
                        latencyMs = latency,
                        detail = if (ok) "HTTP $code Verified (${latency}ms)" else "HTTP $code from Perplexity Agent API"
                    )
                }
                AiProvider.ANTHROPIC -> {
                    val modelsUrl = if (base.endsWith("/models")) base else "$base/models"
                    val req = Request.Builder()
                        .url(modelsUrl)
                        .get()
                        .addHeader("Accept", "application/json")
                        .addHeader("x-api-key", apiKey.trim())
                        .addHeader("anthropic-version", LereonAiService.ANTHROPIC_API_VERSION)
                        .build()
                    val resp = probeClient.newCall(req).execute()
                    val latency = System.currentTimeMillis() - start
                    val ok = resp.isSuccessful
                    val code = resp.code
                    resp.close()
                    AiConnectionTestResult(
                        provider = provider,
                        model = model,
                        isReachable = ok,
                        latencyMs = latency,
                        detail = if (ok) "HTTP $code Anthropic Verified (${latency}ms)" else "HTTP $code from Anthropic API"
                    )
                }
                else -> {
                    val modelsUrl = when {
                        base.endsWith("/models") -> base
                        provider == AiProvider.OLLAMA && !base.endsWith("/v1") -> "$base/v1/models"
                        else -> "$base/models"
                    }
                    val reqBuilder = Request.Builder()
                        .url(modelsUrl)
                        .get()
                        .addHeader("Accept", "application/json")
                    if (apiKey.isNotBlank()) {
                        reqBuilder.addHeader("Authorization", "Bearer ${apiKey.trim()}")
                    }
                    val resp = probeClient.newCall(reqBuilder.build()).execute()
                    val latency = System.currentTimeMillis() - start
                    val ok = resp.isSuccessful
                    val code = resp.code
                    resp.close()
                    AiConnectionTestResult(
                        provider = provider,
                        model = model,
                        isReachable = ok,
                        latencyMs = latency,
                        detail = if (ok) "HTTP $code Verified (${latency}ms)" else "HTTP $code from endpoint"
                    )
                }
            }
        } catch (e: Exception) {
            AiConnectionTestResult(
                provider = provider,
                model = model,
                isReachable = false,
                latencyMs = System.currentTimeMillis() - start,
                detail = SecurityEngine.redactSecrets(e.message ?: "Network unreachable")
            )
        }
    }
}

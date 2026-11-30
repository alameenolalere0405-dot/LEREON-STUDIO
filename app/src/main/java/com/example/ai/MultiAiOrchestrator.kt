package com.example.ai

import com.example.data.local.FileEntity
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectMemoryEntity
import com.example.data.local.UserSettings
import com.example.model.CodeIssue
import com.example.security.SecurityEngine
import com.example.util.AiAgentEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.supervisorScope

object MultiAiOrchestrator {

    /**
     * Executes multiple specialist [AgentRole]s concurrently against the same project context.
     * Uses [supervisorScope] so one slow or failing provider/role never cancels its sibling roles.
     */
    suspend fun runParallelTeam(
        prompt: String,
        roles: List<AgentRole>,
        settings: UserSettings,
        files: List<FileEntity>,
        activeFile: FileEntity?,
        issues: List<CodeIssue>,
        project: ProjectEntity?,
        memory: ProjectMemoryEntity?,
        onStateUpdate: (MultiAiRunState) -> Unit
    ): MultiAiRunState = supervisorScope {
        val activeCred = settings.credentialFor(settings.aiProviderEnum)
        val resolvedProvider = if (settings.aiProviderEnum.requiresApiKey && activeCred.apiKey.isBlank()) {
            com.example.model.AiProvider.entries.firstOrNull {
                it != settings.aiProviderEnum && it.requiresApiKey && settings.hasUsableAuth(it)
            } ?: settings.aiProviderEnum
        } else {
            settings.aiProviderEnum
        }

        val specs = roles.distinct().take(4).map { role ->
            val model = AiRouterEngine.selectModelForRouteMode(
                provider = resolvedProvider,
                routeMode = AiRouteMode.fromString(settings.aiRouteMode),
                configuredModel = settings.credentialFor(resolvedProvider).model
                    .ifBlank { resolvedProvider.recommendedModels.first() },
                role = role,
                prompt = prompt
            )
            MultiAiSlotSpec(
                id = "team_${role.name}",
                provider = resolvedProvider,
                model = model,
                role = role
            )
        }

        executeConcurrentSlots(
            mode = MultiAiMode.TEAM_RUN,
            prompt = prompt,
            slots = specs,
            settings = settings,
            files = files,
            activeFile = activeFile,
            issues = issues,
            project = project,
            memory = memory,
            useDedicatedSlotProvider = false,
            onStateUpdate = onStateUpdate
        )
    }

    /**
     * Dispatches the exact same prompt simultaneously to 2-4 chosen (provider, model) slots
     * for side-by-side response comparison, latency telemetry, and direct file action picking.
     */
    suspend fun runModelArena(
        prompt: String,
        contenders: List<MultiAiSlotSpec>,
        role: AgentRole,
        settings: UserSettings,
        files: List<FileEntity>,
        activeFile: FileEntity?,
        issues: List<CodeIssue>,
        project: ProjectEntity?,
        memory: ProjectMemoryEntity?,
        onStateUpdate: (MultiAiRunState) -> Unit
    ): MultiAiRunState = supervisorScope {
        val specs = contenders.distinctBy { it.id }.take(4).map { it.copy(role = role) }
        executeConcurrentSlots(
            mode = MultiAiMode.ARENA_COMPARE,
            prompt = prompt,
            slots = specs,
            settings = settings,
            files = files,
            activeFile = activeFile,
            issues = issues,
            project = project,
            memory = memory,
            useDedicatedSlotProvider = true,
            onStateUpdate = onStateUpdate
        )
    }

    private suspend fun executeConcurrentSlots(
        mode: MultiAiMode,
        prompt: String,
        slots: List<MultiAiSlotSpec>,
        settings: UserSettings,
        files: List<FileEntity>,
        activeFile: FileEntity?,
        issues: List<CodeIssue>,
        project: ProjectEntity?,
        memory: ProjectMemoryEntity?,
        useDedicatedSlotProvider: Boolean,
        onStateUpdate: (MultiAiRunState) -> Unit
    ): MultiAiRunState = supervisorScope {
        val stateMutex = Mutex()
        var currentState = MultiAiRunState(
            mode = mode,
            prompt = prompt,
            isRunning = true,
            branches = slots.map { slot ->
                MultiAiBranchResult(
                    slotId = slot.id,
                    provider = slot.provider,
                    model = slot.model,
                    role = slot.role,
                    isRunning = true
                )
            }
        )
        onStateUpdate(currentState)

        suspend fun updateBranch(slotId: String, transform: (MultiAiBranchResult) -> MultiAiBranchResult) {
            stateMutex.withLock {
                val updated = currentState.branches.map { branch ->
                    if (branch.slotId == slotId) transform(branch) else branch
                }
                currentState = currentState.copy(
                    branches = updated,
                    isRunning = updated.any { it.isRunning }
                )
                onStateUpdate(currentState)
            }
        }

        val deferredBranches = slots.map { slot ->
            async {
                val startedAt = System.currentTimeMillis()
                val baseSystemContext = AiAgentEngine.buildWorkspaceSystemContext(
                    files = files,
                    activeFile = activeFile,
                    issues = issues,
                    role = slot.role,
                    project = project,
                    memory = memory
                )
                val scopedPrompt = if (mode == MultiAiMode.TEAM_RUN) {
                    "[TEAM SPECIALIST BRIEF: Act specifically as the ${slot.role.displayName}. Focus on your domain and coordinate cleanly with sibling specialists.]\n\n$prompt"
                } else {
                    prompt
                }

                val result = if (useDedicatedSlotProvider) {
                    AiRouterEngine.dispatchToSpecificProvider(
                        provider = slot.provider,
                        model = slot.model,
                        role = slot.role,
                        settings = settings,
                        userPrompt = scopedPrompt,
                        systemContext = baseSystemContext,
                        onChunk = { partial ->
                            val preview = AiAgentEngine.formatResponseForDisplay(partial).ifBlank { partial }
                            stateMutex.tryLock().let { locked ->
                                if (locked) {
                                    try {
                                        val updated = currentState.branches.map { b ->
                                            if (b.slotId == slot.id) b.copy(content = preview) else b
                                        }
                                        currentState = currentState.copy(branches = updated)
                                        onStateUpdate(currentState)
                                    } finally {
                                        stateMutex.unlock()
                                    }
                                }
                            }
                        }
                    )
                } else {
                    AiRouterEngine.dispatchWithTelemetryAndFallback(
                        role = slot.role,
                        settings = settings,
                        userPrompt = scopedPrompt,
                        systemContext = baseSystemContext,
                        onChunk = { partial ->
                            val preview = AiAgentEngine.formatResponseForDisplay(partial).ifBlank { partial }
                            stateMutex.tryLock().let { locked ->
                                if (locked) {
                                    try {
                                        val updated = currentState.branches.map { b ->
                                            if (b.slotId == slot.id) b.copy(content = preview) else b
                                        }
                                        currentState = currentState.copy(branches = updated)
                                        onStateUpdate(currentState)
                                    } finally {
                                        stateMutex.unlock()
                                    }
                                }
                            }
                        }
                    )
                }

                val elapsed = System.currentTimeMillis() - startedAt
                result.onSuccess { (rawText, routed) ->
                    val actions = AiAgentEngine.parseActions(rawText)
                    val formatted = AiAgentEngine.formatResponseForDisplay(rawText).ifBlank { rawText }
                    val estTokens = (rawText.length / 4L).coerceAtLeast(1L)
                    updateBranch(slot.id) { branch ->
                        branch.copy(
                            provider = routed.provider,
                            model = routed.model,
                            isRunning = false,
                            content = formatted,
                            error = null,
                            latencyMs = elapsed,
                            estimatedTokens = estTokens,
                            actions = actions
                        )
                    }
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    updateBranch(slot.id) { branch ->
                        branch.copy(
                            isRunning = false,
                            error = SecurityEngine.redactSecrets(err.message ?: "Request failed"),
                            latencyMs = elapsed
                        )
                    }
                }
            }
        }

        deferredBranches.awaitAll()
        stateMutex.withLock {
            currentState = currentState.copy(isRunning = false)
            onStateUpdate(currentState)
            currentState
        }
    }

    /**
     * Builds the default 2-4 contender slots for Arena mode using configured providers + Gemini variants.
     */
    fun defaultArenaContenders(settings: UserSettings): List<MultiAiSlotSpec> {
        val candidates = mutableListOf<MultiAiSlotSpec>()

        com.example.model.AiProvider.entries
            .filter { prov ->
                if (prov.requiresApiKey) {
                    settings.hasUsableAuth(prov)
                } else {
                    settings.aiProviderEnum == prov || settings.providerConfigs.containsKey(prov.name)
                }
            }
            .forEach { prov ->
                val cred = settings.credentialFor(prov)
                val model = cred.model.ifBlank { prov.recommendedModels.first() }
                candidates += MultiAiSlotSpec(
                    id = "${prov.name}:$model",
                    provider = prov,
                    model = model
                )
            }

        if (candidates.none { it.provider == com.example.model.AiProvider.GEMINI }) {
            candidates += MultiAiSlotSpec(
                id = "GEMINI:gemini-3.8-flash",
                provider = com.example.model.AiProvider.GEMINI,
                model = "gemini-3.8-flash"
            )
        }
        if (candidates.size < 2) {
            candidates += MultiAiSlotSpec(
                id = "GEMINI:gemini-4-argon",
                provider = com.example.model.AiProvider.GEMINI,
                model = "gemini-4-argon"
            )
        }
        return candidates.distinctBy { it.id }.take(2)
    }
}

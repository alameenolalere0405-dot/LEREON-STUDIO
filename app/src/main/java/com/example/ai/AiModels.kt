package com.example.ai

import com.example.model.AiProvider

enum class AgentRole(
    val displayName: String,
    val shortLabel: String,
    val promptDirective: String
) {
    GENERAL(
        displayName = "General Engineering Agent",
        shortLabel = "General",
        promptDirective = "Act as a full-stack mobile IDE software engineer able to inspect, create, fix, and explain code."
    ),
    PLANNING(
        displayName = "Planning Architect",
        shortLabel = "Plan",
        promptDirective = "Focus on clean architecture, step-by-step implementation plans, file layout, edge cases, and module boundaries before coding."
    ),
    CODING(
        displayName = "Coding Specialist",
        shortLabel = "Code",
        promptDirective = "Focus on writing complete, clean, idiomatic, production-ready code and emitting <lereon_action> edits."
    ),
    DEBUGGING(
        displayName = "Debugging Agent",
        shortLabel = "Debug",
        promptDirective = "Focus on root-cause analysis of syntax, runtime, and static diagnostics; fix bugs cleanly without breaking existing behavior."
    ),
    TESTING(
        displayName = "Testing Agent",
        shortLabel = "Test",
        promptDirective = "Focus on unit tests, edge-case coverage, assertions, and creating runnable test files."
    ),
    REVIEW(
        displayName = "Code Review Agent",
        shortLabel = "Review",
        promptDirective = "Audit code quality, security hygiene, secret exposure, performance, and maintainability with concrete improvements."
    ),
    DOCUMENTATION(
        displayName = "Documentation Agent",
        shortLabel = "Docs",
        promptDirective = "Generate accurate READMEs, KDoc/JSDoc/docstrings, architecture guides, and developer usage instructions."
    )
}

enum class AiRouteMode(
    val displayName: String,
    val description: String
) {
    MANUAL(
        displayName = "Manual Model",
        description = "Strictly use your selected provider and model."
    ),
    AUTO_ROUTER(
        displayName = "Intelligent Router",
        description = "Routes lightweight tasks to fast models and complex coding/debug tasks to deep reasoning models."
    ),
    FAST_LITE(
        displayName = "Fast & Low-Latency",
        description = "Prefers instant low-latency models such as gemini-3.5-flash-lite, gpt-oss-20b, or claude-haiku-5-5."
    ),
    DEEP_CODING(
        displayName = "Deep Reasoning",
        description = "Prefers flagship coding & reasoning models such as gemini-4-argon, claude-opus-5-5, or gpt-6.2-sol."
    );

    companion object {
        fun fromString(value: String): AiRouteMode {
            return entries.find { it.name == value } ?: AUTO_ROUTER
        }
    }
}

enum class MultiAiMode(
    val displayName: String,
    val shortLabel: String,
    val description: String
) {
    SINGLE(
        displayName = "Single Agent",
        shortLabel = "Single",
        description = "Focused single-agent coding workflow"
    ),
    TEAM_RUN(
        displayName = "Parallel Team",
        shortLabel = "Team",
        description = "Run multiple specialist roles concurrently on your workspace"
    ),
    ARENA_COMPARE(
        displayName = "Model Arena",
        shortLabel = "Arena",
        description = "Compare 2-4 AI models side-by-side on the same prompt"
    )
}

data class MultiAiSlotSpec(
    val id: String,
    val provider: AiProvider,
    val model: String,
    val role: AgentRole = AgentRole.GENERAL
)

data class MultiAiBranchResult(
    val slotId: String,
    val provider: AiProvider,
    val model: String,
    val role: AgentRole,
    val isRunning: Boolean = true,
    val content: String = "",
    val error: String? = null,
    val latencyMs: Long = 0L,
    val estimatedTokens: Long = 0L,
    val actions: List<com.example.model.AiAgentAction> = emptyList()
)

data class MultiAiRunState(
    val mode: MultiAiMode = MultiAiMode.SINGLE,
    val prompt: String = "",
    val isRunning: Boolean = false,
    val branches: List<MultiAiBranchResult> = emptyList()
)

data class AiTelemetrySnapshot(
    val totalRequests: Int = 0,
    val successfulRequests: Int = 0,
    val fallbackCount: Int = 0,
    val estimatedPromptTokens: Long = 0L,
    val estimatedCompletionTokens: Long = 0L,
    val lastLatencyMs: Long = 0L,
    val activeRoutedProvider: String = AiProvider.GEMINI.displayName,
    val activeRoutedModel: String = "gemini-3.8-flash",
    val lastError: String? = null
)

data class AiConnectionTestResult(
    val provider: AiProvider,
    val model: String,
    val isReachable: Boolean,
    val latencyMs: Long,
    val detail: String
)

package com.example.ai

import com.example.data.local.FileEntity
import com.example.data.local.ProjectMemoryEntity
import com.example.data.local.UserSettings
import com.example.model.CodeLanguage
import com.example.model.CodeSnippet
import com.example.quality.QualityEngine
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class CopilotSuggestionSeverity(val label: String) {
    ERROR("Error"),
    WARNING("Warning"),
    OPTIMIZATION("Suggestion")
}

data class CopilotBugDiagnostic(
    val id: String = UUID.randomUUID().toString(),
    val filePath: String,
    val lineNumber: Int,
    val severity: CopilotSuggestionSeverity,
    val title: String,
    val explanation: String,
    val suggestedFixSummary: String,
    val fixedCode: String = ""
)

data class CopilotCompletionResult(
    val completionText: String,
    val label: String,
    val language: CodeLanguage,
    val providerSummary: String
)

data class CopilotGenerationResult(
    val title: String,
    val code: String,
    val explanation: String,
    val replaceWholeFile: Boolean,
    val language: CodeLanguage,
    val providerSummary: String
)

object CopilotEngine {

    /**
     * Extracts real symbols defined across the user's active file and workspace files
     * so autocomplete suggests relevant functions, classes, and CSS/JS/Python identifiers.
     */
    fun buildLocalContextSnippets(
        language: CodeLanguage,
        currentCode: String,
        workspaceFiles: List<FileEntity>,
        queryWord: String
    ): List<CodeSnippet> {
        if (queryWord.length < 2) return emptyList()
        val combinedSources = buildList {
            add(currentCode)
            workspaceFiles.asSequence()
                .filter { !it.isFolder }
                .take(15)
                .forEach { add(it.content) }
        }.joinToString("\n")

        val symbols = linkedMapOf<String, CodeSnippet>()

        fun addSymbol(name: String, detail: String, template: String = name) {
            if (name.length >= 2 && name.contains(queryWord, ignoreCase = true) && !symbols.containsKey(name)) {
                symbols[name] = CodeSnippet(
                    trigger = name,
                    label = name,
                    detail = detail,
                    template = template
                )
            }
        }

        when (language) {
            CodeLanguage.KOTLIN, CodeLanguage.JAVA -> {
                Regex("""(?:fun|class|interface|object|val|var)\s+([A-Za-z_][A-Za-z0-9_]*)""").findAll(combinedSources)
                    .forEach { m ->
                        val sym = m.groupValues[1]
                        addSymbol(sym, "Workspace ${language.displayName} symbol")
                    }
            }
            CodeLanguage.PYTHON -> {
                Regex("""(?:def|class)\s+([A-Za-z_][A-Za-z0-9_]*)""").findAll(combinedSources)
                    .forEach { m ->
                        val sym = m.groupValues[1]
                        addSymbol(sym, "Python symbol", "$sym()")
                    }
            }
            CodeLanguage.JAVASCRIPT, CodeLanguage.TYPESCRIPT -> {
                Regex("""(?:function|class|const|let|interface|type)\s+([A-Za-z_$][A-Za-z0-9_$]*)""").findAll(combinedSources)
                    .forEach { m ->
                        val sym = m.groupValues[1]
                        addSymbol(sym, "${language.displayName} workspace symbol")
                    }
            }
            CodeLanguage.HTML, CodeLanguage.CSS -> {
                Regex("""\.([a-zA-Z_-][a-zA-Z0-9_-]{1,40})\s*\{""").findAll(combinedSources)
                    .forEach { m ->
                        val cls = m.groupValues[1]
                        addSymbol(cls, "CSS class from workspace", if (language == CodeLanguage.HTML) cls else ".$cls {\n  \n}")
                    }
                Regex("""#([a-zA-Z_-][a-zA-Z0-9_-]{1,40})""").findAll(combinedSources)
                    .forEach { m ->
                        val id = m.groupValues[1]
                        addSymbol(id, "CSS / HTML ID", if (language == CodeLanguage.HTML) id else "#$id {\n  \n}")
                    }
            }
            CodeLanguage.GO, CodeLanguage.RUST, CodeLanguage.C, CodeLanguage.CPP, CodeLanguage.DART,
            CodeLanguage.RUBY, CodeLanguage.PHP, CodeLanguage.LUA, CodeLanguage.R, CodeLanguage.PERL -> {
                Regex("""\b(?:fn|func|def|function|sub|struct|class)\s+([A-Za-z_][A-Za-z0-9_]*)""").findAll(combinedSources)
                    .forEach { m ->
                        val sym = m.groupValues[1]
                        addSymbol(sym, "${language.displayName} symbol", "$sym()")
                    }
            }
            else -> Unit
        }
        return symbols.values.take(6)
    }

    /**
     * Real-time zero-latency multi-language bug detection & quick fix suggestions.
     */
    fun detectLocalBugs(
        file: FileEntity,
        currentCode: String
    ): List<CopilotBugDiagnostic> {
        val updatedFile = file.copy(content = currentCode)
        val baseIssues = QualityEngine.analyzeAndRunTests(listOf(updatedFile), enableSecretGuard = true).issues
        val diagnostics = baseIssues.map { issue ->
            CopilotBugDiagnostic(
                filePath = issue.filePath,
                lineNumber = issue.lineNumber,
                severity = if (issue.severity == "ERROR") CopilotSuggestionSeverity.ERROR else CopilotSuggestionSeverity.WARNING,
                title = issue.message.take(70),
                explanation = issue.message,
                suggestedFixSummary = "Ask Copilot to fix automatically at line ${issue.lineNumber}"
            )
        }.toMutableList()

        val lines = currentCode.lines()
        when (file.language) {
            CodeLanguage.KOTLIN, CodeLanguage.JAVA -> {
                lines.forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (trimmed.contains("!!") && !trimmed.startsWith("//")) {
                        diagnostics.add(
                            CopilotBugDiagnostic(
                                filePath = file.path,
                                lineNumber = idx + 1,
                                severity = CopilotSuggestionSeverity.WARNING,
                                title = "Unsafe non-null assertion (!!)",
                                explanation = "Using '!!' throws NullPointerException if the receiver is null.",
                                suggestedFixSummary = "Replace with safe call '?.' or Elvis operator '?:'"
                            )
                        )
                    }
                    if (trimmed.contains("GlobalScope.launch")) {
                        diagnostics.add(
                            CopilotBugDiagnostic(
                                filePath = file.path,
                                lineNumber = idx + 1,
                                severity = CopilotSuggestionSeverity.WARNING,
                                title = "Unstructured GlobalScope.launch",
                                explanation = "GlobalScope can leak coroutines across lifecycle boundaries.",
                                suggestedFixSummary = "Use lifecycleScope, viewModelScope, or structured CoroutineScope"
                            )
                        )
                    }
                    if (file.language == CodeLanguage.JAVA && Regex("""\b\w+\s*==\s*"[^"]*"""").containsMatchIn(trimmed)) {
                        diagnostics.add(
                            CopilotBugDiagnostic(
                                filePath = file.path,
                                lineNumber = idx + 1,
                                severity = CopilotSuggestionSeverity.ERROR,
                                title = "Reference equality on Java String",
                                explanation = "In Java, '==' compares String references instead of text values.",
                                suggestedFixSummary = "Use Objects.equals(a, b) or .equals(...)"
                            )
                        )
                    }
                }
            }
            CodeLanguage.PYTHON -> {
                lines.forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (Regex("""def\s+\w+\([^)]*=\s*(\[\]|\{\})""").containsMatchIn(trimmed)) {
                        diagnostics.add(
                            CopilotBugDiagnostic(
                                filePath = file.path,
                                lineNumber = idx + 1,
                                severity = CopilotSuggestionSeverity.ERROR,
                                title = "Mutable default argument in Python function",
                                explanation = "Default lists/dicts in 'def' are shared across every call.",
                                suggestedFixSummary = "Default to None and initialize inside function body"
                            )
                        )
                    }
                    if (Regex("""^except\s*:""").containsMatchIn(trimmed)) {
                        diagnostics.add(
                            CopilotBugDiagnostic(
                                filePath = file.path,
                                lineNumber = idx + 1,
                                severity = CopilotSuggestionSeverity.WARNING,
                                title = "Bare 'except:' catches SystemExit/KeyboardInterrupt",
                                explanation = "Catch specific exception types or 'except Exception as e:'.",
                                suggestedFixSummary = "Narrow exception handler to Exception"
                            )
                        )
                    }
                    if (trimmed.contains("== None") || trimmed.contains("!= None")) {
                        val fixedContent = currentCode
                            .replace("== None", "is None")
                            .replace("!= None", "is not None")
                        diagnostics.add(
                            CopilotBugDiagnostic(
                                filePath = file.path,
                                lineNumber = idx + 1,
                                severity = CopilotSuggestionSeverity.OPTIMIZATION,
                                title = "Non-idiomatic None comparison",
                                explanation = "PEP 8 recommends 'is None' / 'is not None' for identity checks.",
                                suggestedFixSummary = "Replace with 'is None' / 'is not None'",
                                fixedCode = fixedContent
                            )
                        )
                    }
                }
            }
            CodeLanguage.JAVASCRIPT, CodeLanguage.TYPESCRIPT -> {
                lines.forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (Regex("""\beval\s*\(""").containsMatchIn(trimmed)) {
                        diagnostics.add(
                            CopilotBugDiagnostic(
                                filePath = file.path,
                                lineNumber = idx + 1,
                                severity = CopilotSuggestionSeverity.ERROR,
                                title = "Avoid eval() — code injection risk",
                                explanation = "eval() executes arbitrary strings and degrades performance.",
                                suggestedFixSummary = "Replace with JSON.parse() or a safe lookup map"
                            )
                        )
                    }
                    if (Regex("""[^=!]==[^=]""").containsMatchIn(trimmed)) {
                        diagnostics.add(
                            CopilotBugDiagnostic(
                                filePath = file.path,
                                lineNumber = idx + 1,
                                severity = CopilotSuggestionSeverity.WARNING,
                                title = "Loose equality '==' coercion risk",
                                explanation = "Loose '==' performs implicit type coercion; use strict '==='.",
                                suggestedFixSummary = "Upgrade '==' to '===' for predictable comparison"
                            )
                        )
                    }
                    if (trimmed.startsWith("var ")) {
                        diagnostics.add(
                            CopilotBugDiagnostic(
                                filePath = file.path,
                                lineNumber = idx + 1,
                                severity = CopilotSuggestionSeverity.OPTIMIZATION,
                                title = "Legacy 'var' declaration",
                                explanation = "'var' is function-scoped and hoisted; prefer block-scoped const/let.",
                                suggestedFixSummary = "Convert 'var' to 'const' or 'let'"
                            )
                        )
                    }
                }
            }
            CodeLanguage.HTML, CodeLanguage.XML -> {
                lines.forEachIndexed { idx, line ->
                    val lower = line.lowercase()
                    if (file.language == CodeLanguage.HTML && lower.contains("<img") && !lower.contains("alt=")) {
                        diagnostics.add(
                            CopilotBugDiagnostic(
                                filePath = file.path,
                                lineNumber = idx + 1,
                                severity = CopilotSuggestionSeverity.WARNING,
                                title = "<img> missing alt attribute",
                                explanation = "Missing 'alt' hurts screen-reader accessibility and SEO.",
                                suggestedFixSummary = "Add descriptive alt=\"...\" attribute"
                            )
                        )
                    }
                }
            }
            CodeLanguage.SQL -> {
                lines.forEachIndexed { idx, line ->
                    val upper = line.trim().uppercase()
                    if ((upper.startsWith("DELETE FROM ") || upper.startsWith("UPDATE ")) && !upper.contains("WHERE")) {
                        diagnostics.add(
                            CopilotBugDiagnostic(
                                filePath = file.path,
                                lineNumber = idx + 1,
                                severity = CopilotSuggestionSeverity.ERROR,
                                title = "SQL mutation missing WHERE clause",
                                explanation = "Running UPDATE/DELETE without WHERE modifies every row in the table.",
                                suggestedFixSummary = "Add an explicit WHERE filter condition"
                            )
                        )
                    }
                }
            }
            else -> Unit
        }
        return diagnostics.distinctBy { "${it.lineNumber}:${it.title}" }.take(20)
    }

    suspend fun requestSmartCompletion(
        activeFile: FileEntity,
        currentCode: String,
        workspaceFiles: List<FileEntity>,
        settings: UserSettings,
        memory: ProjectMemoryEntity?
    ): Result<CopilotCompletionResult> {
        val workspaceLangs = workspaceFiles.filter { !it.isFolder }.map { it.language.displayName }.distinct().joinToString(", ")
        val tail = currentCode.lines().takeLast(60).joinToString("\n")
        val neighborSummary = workspaceFiles.filter { !it.isFolder && it.path != activeFile.path }
            .take(8)
            .joinToString("\n") { "- ${it.path} (${it.language.displayName})" }

        val systemInstruction = """
            You are Lereon Code Copilot, an expert multi-language IDE autocomplete engine.
            Active file: ${activeFile.path} (${activeFile.language.displayName})
            Workspace languages: ${workspaceLangs.ifBlank { activeFile.language.displayName }}
            ${memory?.let { "Tech Stack: ${it.techStack}\nConventions: ${it.conventions}" } ?: ""}
            Nearby files:
            $neighborSummary

            STRICT OUTPUT RULES:
            - Return ONLY the exact code lines that naturally continue from the end of the user's code (next 1 to 12 lines).
            - Do NOT repeat lines already present at the end of the file.
            - Do NOT wrap output in markdown fences (no ```) or prose explanations.
            - Match indentation and ${activeFile.language.displayName} idioms precisely.
        """.trimIndent()

        val prompt = "Complete the code naturally starting immediately after the end of this ${activeFile.language.displayName} buffer:\n\n$tail"
        val fastSettings = settings.copy(aiRouteMode = AiRouteMode.FAST_LITE.name)
        val res = AiRouterEngine.dispatchWithTelemetryAndFallback(
            role = AgentRole.CODING,
            settings = fastSettings,
            userPrompt = prompt,
            systemContext = systemInstruction,
            onChunk = {}
        )
        return res.map { (raw, route) ->
            val clean = stripCodeFences(raw).trim('\n', '\r')
            CopilotCompletionResult(
                completionText = clean,
                label = clean.lineSequence().firstOrNull()?.trim()?.take(48) ?: "AI Completion",
                language = activeFile.language,
                providerSummary = "${route.provider.displayName} • ${route.model}"
            )
        }
    }

    suspend fun requestAiBugAuditAndFixes(
        activeFile: FileEntity,
        currentCode: String,
        workspaceFiles: List<FileEntity>,
        settings: UserSettings,
        memory: ProjectMemoryEntity?
    ): Result<List<CopilotBugDiagnostic>> {
        val numbered = currentCode.lines().take(280).mapIndexed { i, l -> "${i + 1}: $l" }.joinToString("\n")
        val siblingFiles = workspaceFiles.filter { !it.isFolder && it.path != activeFile.path }
            .take(6)
            .joinToString("\n") { "- ${it.path} (${it.language.displayName})" }

        val systemInstruction = """
            You are Lereon Code Copilot Debugging Analyzer for ${activeFile.language.displayName}.
            ${memory?.let { "Project tech stack: ${it.techStack}" } ?: ""}
            Other files:
            $siblingFiles

            Inspect the numbered source file for syntax bugs, nullability/runtime risks, security flaws, logic bugs, or important optimizations.
            Respond ONLY with valid JSON matching this schema:
            {
              "diagnostics": [
                {
                  "lineNumber": 12,
                  "severity": "ERROR" | "WARNING" | "OPTIMIZATION",
                  "title": "Short issue headline",
                  "explanation": "Clear concise explanation of why this is a bug or improvement",
                  "suggestedFixSummary": "What the fix does",
                  "fixedFileContent": "Optional COMPLETE corrected file content if directly fixable, or empty string"
                }
              ]
            }
            If there are zero bugs, return {"diagnostics": []}. Do NOT wrap JSON in prose.
        """.trimIndent()

        val prompt = "Audit ${activeFile.path} (${activeFile.language.displayName}):\n\n$numbered"
        val res = AiRouterEngine.dispatchWithTelemetryAndFallback(
            role = AgentRole.DEBUGGING,
            settings = settings,
            userPrompt = prompt,
            systemContext = systemInstruction,
            onChunk = {}
        )
        return res.map { (raw, _) ->
            parseDiagnosticsJson(raw, activeFile.path)
        }
    }

    suspend fun requestTargetedBugFix(
        activeFile: FileEntity,
        currentCode: String,
        diagnostic: CopilotBugDiagnostic,
        settings: UserSettings
    ): Result<String> {
        val systemInstruction = """
            You are Lereon Code Copilot Auto-Fixer.
            Fix the reported issue cleanly in ${activeFile.path} (${activeFile.language.displayName}).
            Return ONLY the COMPLETE updated file source code with no markdown fences and no extra commentary.
        """.trimIndent()
        val prompt = """
            Issue at line ${diagnostic.lineNumber}: ${diagnostic.title}
            Details: ${diagnostic.explanation}
            Fix requested: ${diagnostic.suggestedFixSummary}

            Current file contents:
            $currentCode
        """.trimIndent()

        val res = AiRouterEngine.dispatchWithTelemetryAndFallback(
            role = AgentRole.DEBUGGING,
            settings = settings,
            userPrompt = prompt,
            systemContext = systemInstruction,
            onChunk = {}
        )
        return res.map { (raw, _) -> stripCodeFences(raw).trim('\r', '\n') }
    }

    suspend fun generateFromNaturalPrompt(
        userRequest: String,
        activeFile: FileEntity,
        currentCode: String,
        workspaceFiles: List<FileEntity>,
        settings: UserSettings,
        memory: ProjectMemoryEntity?
    ): Result<CopilotGenerationResult> {
        val workspaceLangs = workspaceFiles.filter { !it.isFolder }.map { it.language.displayName }.distinct().joinToString(", ")
        val systemInstruction = """
            You are Lereon Code Copilot Generator.
            Active file: ${activeFile.path} (${activeFile.language.displayName})
            Workspace languages: ${workspaceLangs.ifBlank { activeFile.language.displayName }}
            ${memory?.let { "Architecture: ${it.architectureNotes}\nConventions: ${it.conventions}" } ?: ""}

            Generate clean, production-ready ${activeFile.language.displayName} code matching the user's natural language request.
            Respond ONLY with valid JSON:
            {
              "title": "Short function/snippet title",
              "explanation": "1-2 sentence summary of what the generated code does",
              "replaceWholeFile": false,
              "code": "Clean code ready to insert (or complete updated file if replaceWholeFile is true)"
            }
        """.trimIndent()

        val tailContext = currentCode.lines().takeLast(80).joinToString("\n")
        val prompt = """
            User request: $userRequest

            Active file context (${activeFile.path}):
            $tailContext
        """.trimIndent()

        val res = AiRouterEngine.dispatchWithTelemetryAndFallback(
            role = AgentRole.CODING,
            settings = settings,
            userPrompt = prompt,
            systemContext = systemInstruction,
            onChunk = {}
        )
        return res.map { (raw, route) ->
            parseGenerationJson(raw, activeFile.language, "${route.provider.displayName} • ${route.model}")
        }
    }

    internal fun parseDiagnosticsJson(raw: String, filePath: String): List<CopilotBugDiagnostic> {
        val cleaned = extractJsonObjectText(raw)
        return try {
            val root = JSONObject(cleaned)
            val arr = root.optJSONArray("diagnostics") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val sev = when (item.optString("severity").uppercase()) {
                        "ERROR" -> CopilotSuggestionSeverity.ERROR
                        "OPTIMIZATION" -> CopilotSuggestionSeverity.OPTIMIZATION
                        else -> CopilotSuggestionSeverity.WARNING
                    }
                    val title = item.optString("title").trim()
                    val explanation = item.optString("explanation").trim()
                    if (title.isBlank() && explanation.isBlank()) continue
                    add(
                        CopilotBugDiagnostic(
                            filePath = filePath,
                            lineNumber = item.optInt("lineNumber", 1).coerceAtLeast(1),
                            severity = sev,
                            title = title.ifBlank { "Copilot Suggestion" },
                            explanation = explanation.ifBlank { title },
                            suggestedFixSummary = item.optString("suggestedFixSummary").ifBlank { "Apply AI fix" },
                            fixedCode = stripCodeFences(item.optString("fixedFileContent", ""))
                        )
                    )
                }
            }
        } catch (_: Exception) {
            val fallbackText = stripCodeFences(raw).trim()
            if (fallbackText.isBlank()) emptyList()
            else listOf(
                CopilotBugDiagnostic(
                    filePath = filePath,
                    lineNumber = 1,
                    severity = CopilotSuggestionSeverity.WARNING,
                    title = "Copilot Code Review",
                    explanation = fallbackText.take(260),
                    suggestedFixSummary = "Tap Apply Fix to update with Copilot"
                )
            )
        }
    }

    internal fun parseGenerationJson(
        raw: String,
        language: CodeLanguage,
        providerSummary: String
    ): CopilotGenerationResult {
        val cleaned = extractJsonObjectText(raw)
        return try {
            val obj = JSONObject(cleaned)
            val code = stripCodeFences(obj.optString("code", ""))
            CopilotGenerationResult(
                title = obj.optString("title").ifBlank { "${language.displayName} Snippet" },
                code = code.ifBlank { stripCodeFences(raw) },
                explanation = obj.optString("explanation").ifBlank { "Generated by Lereon Copilot" },
                replaceWholeFile = obj.optBoolean("replaceWholeFile", false),
                language = language,
                providerSummary = providerSummary
            )
        } catch (_: Exception) {
            CopilotGenerationResult(
                title = "${language.displayName} Snippet",
                code = stripCodeFences(raw).trim(),
                explanation = "Generated by Lereon Copilot ($providerSummary)",
                replaceWholeFile = false,
                language = language,
                providerSummary = providerSummary
            )
        }
    }

    internal fun stripCodeFences(text: String): String {
        val trimmed = text.trim()
        val fenceRegex = Regex("""^```[a-zA-Z0-9_-]*\s*\n([\s\S]*?)\n?```$""")
        val match = fenceRegex.find(trimmed)
        return if (match != null) match.groupValues[1].trim('\r', '\n') else trimmed
    }

    private fun extractJsonObjectText(raw: String): String {
        val stripped = stripCodeFences(raw)
        val firstBrace = stripped.indexOf('{')
        val lastBrace = stripped.lastIndexOf('}')
        return if (firstBrace >= 0 && lastBrace > firstBrace) {
            stripped.substring(firstBrace, lastBrace + 1)
        } else {
            stripped
        }
    }
}

package com.example.quality

import com.example.data.local.FileEntity
import com.example.model.CodeIssue
import com.example.model.CodeLanguage
import com.example.security.SecurityEngine
import org.json.JSONArray
import org.json.JSONObject

data class TestCheckResult(
    val name: String,
    val passed: Boolean,
    val detail: String
)

data class QualityTestReport(
    val healthScore: Int,
    val errorCount: Int,
    val warningCount: Int,
    val issues: List<CodeIssue>,
    val checks: List<TestCheckResult>,
    val summary: String
)

object QualityEngine {

    fun analyzeAndRunTests(
        files: List<FileEntity>,
        enableSecretGuard: Boolean = true
    ): QualityTestReport {
        val issues = mutableListOf<CodeIssue>()
        val sourceFiles = files.filter { !it.isFolder }

        for (file in sourceFiles) {
            val lines = file.content.lines()

            // 1. Brace / bracket / paren balance for structured languages
            if (file.language in setOf(
                    CodeLanguage.KOTLIN,
                    CodeLanguage.JAVA,
                    CodeLanguage.JAVASCRIPT,
                    CodeLanguage.TYPESCRIPT,
                    CodeLanguage.C,
                    CodeLanguage.CPP,
                    CodeLanguage.GO,
                    CodeLanguage.RUST,
                    CodeLanguage.PHP,
                    CodeLanguage.DART,
                    CodeLanguage.CSS,
                    CodeLanguage.JSON
                )
            ) {
                var braceBalance = 0
                var parenBalance = 0
                var bracketBalance = 0
                lines.forEachIndexed { idx, line ->
                    val stripped = line.substringBefore("//")
                    for (ch in stripped) {
                        when (ch) {
                            '{' -> braceBalance++
                            '}' -> braceBalance--
                            '(' -> parenBalance++
                            ')' -> parenBalance--
                            '[' -> bracketBalance++
                            ']' -> bracketBalance--
                        }
                    }
                    if (braceBalance < 0) {
                        issues.add(CodeIssue(file.id, file.path, idx + 1, "ERROR", "Unexpected closing brace '}'"))
                        braceBalance = 0
                    }
                    if (parenBalance < 0) {
                        issues.add(CodeIssue(file.id, file.path, idx + 1, "ERROR", "Unexpected closing parenthesis ')'"))
                        parenBalance = 0
                    }
                    if (bracketBalance < 0) {
                        issues.add(CodeIssue(file.id, file.path, idx + 1, "ERROR", "Unexpected closing bracket ']'"))
                        bracketBalance = 0
                    }
                }
                if (braceBalance > 0) {
                    issues.add(CodeIssue(file.id, file.path, lines.size.coerceAtLeast(1), "ERROR", "$braceBalance unclosed '{' brace(s) detected"))
                }
                if (parenBalance > 0) {
                    issues.add(CodeIssue(file.id, file.path, lines.size.coerceAtLeast(1), "ERROR", "$parenBalance unclosed '(' parenthesis(es) detected"))
                }
                if (bracketBalance > 0) {
                    issues.add(CodeIssue(file.id, file.path, lines.size.coerceAtLeast(1), "ERROR", "$bracketBalance unclosed '[' bracket(s) detected"))
                }
            }

            // 2. Strict JSON schema check
            if (file.language == CodeLanguage.JSON && file.content.isNotBlank()) {
                val trimmed = file.content.trim()
                try {
                    if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed)
                } catch (e: Exception) {
                    issues.add(
                        CodeIssue(
                            fileId = file.id,
                            filePath = file.path,
                            lineNumber = 1,
                            severity = "ERROR",
                            message = "Invalid JSON syntax: ${e.message?.take(90) ?: "parse failure"}"
                        )
                    )
                }
            }

            // 3. Python indentation & colon sanity check
            if (file.language == CodeLanguage.PYTHON) {
                lines.forEachIndexed { idx, line ->
                    val stripped = line.trim()
                    if ((stripped.startsWith("def ") || stripped.startsWith("class ") || stripped.startsWith("if __name__")) &&
                        !stripped.endsWith(":") && !stripped.contains("#")
                    ) {
                        issues.add(
                            CodeIssue(
                                fileId = file.id,
                                filePath = file.path,
                                lineNumber = idx + 1,
                                severity = "WARNING",
                                message = "Python block header may be missing trailing ':'"
                            )
                        )
                    }
                }
            }

            // 3b. YAML, TOML & CSV structure checks
            if (file.language == CodeLanguage.YAML) {
                lines.forEachIndexed { idx, raw ->
                    if (raw.contains('\t')) {
                        issues.add(CodeIssue(file.id, file.path, idx + 1, "ERROR", "YAML prohibits literal tab indentation"))
                    }
                }
            }
            if (file.language == CodeLanguage.TOML) {
                lines.forEachIndexed { idx, raw ->
                    val t = raw.trim()
                    if (t.startsWith("[") && !t.endsWith("]")) {
                        issues.add(CodeIssue(file.id, file.path, idx + 1, "ERROR", "Unclosed TOML section header"))
                    }
                }
            }
            if (file.language == CodeLanguage.CSV && file.content.isNotBlank()) {
                val nonBlank = lines.mapIndexedNotNull { idx, raw -> if (raw.isBlank()) null else (idx + 1 to raw) }
                if (nonBlank.isNotEmpty()) {
                    val headerCols = com.example.runtime.StructuredDataRunner.parseCsvRow(nonBlank.first().second).size
                    nonBlank.drop(1).forEach { (lineNum, rawRow) ->
                        val cols = com.example.runtime.StructuredDataRunner.parseCsvRow(rawRow).size
                        if (cols != headerCols) {
                            issues.add(CodeIssue(file.id, file.path, lineNum, "WARNING", "CSV row has $cols column(s), expected $headerCols"))
                        }
                    }
                }
            }

            // 4. General code diagnostics
            lines.forEachIndexed { idx, line ->
                val trimmed = line.trim()
                if (trimmed.contains("TODO") || trimmed.contains("FIXME")) {
                    issues.add(
                        CodeIssue(
                            fileId = file.id,
                            filePath = file.path,
                            lineNumber = idx + 1,
                            severity = "WARNING",
                            message = "Unresolved marker: ${trimmed.take(80)}"
                        )
                    )
                }
                if (trimmed.startsWith("<<<<<<<") || trimmed.startsWith("=======") || trimmed.startsWith(">>>>>>>")) {
                    issues.add(
                        CodeIssue(
                            fileId = file.id,
                            filePath = file.path,
                            lineNumber = idx + 1,
                            severity = "ERROR",
                            message = "Unresolved Git merge conflict marker"
                        )
                    )
                }
                if (Regex("""catch\s*\([^)]*\)\s*\{\s*\}""").containsMatchIn(trimmed)) {
                    issues.add(
                        CodeIssue(
                            fileId = file.id,
                            filePath = file.path,
                            lineNumber = idx + 1,
                            severity = "WARNING",
                            message = "Empty catch block swallows exceptions silently"
                        )
                    )
                }
            }

            // 5. Secret Leak Guard
            if (enableSecretGuard) {
                SecurityEngine.detectSecretLeaks(file.content).forEach { (lineNum, msg) ->
                    issues.add(CodeIssue(file.id, file.path, lineNum, "ERROR", msg))
                }
            }
        }

        val errorCount = issues.count { it.severity == "ERROR" }
        val warningCount = issues.count { it.severity == "WARNING" }
        val secretLeaks = issues.count { it.message.contains("credential/token", ignoreCase = true) }
        val jsonErrors = issues.count { it.message.contains("JSON", ignoreCase = true) }
        val conflictErrors = issues.count { it.message.contains("merge conflict", ignoreCase = true) }
        val bracketErrors = issues.count {
            it.message.contains("brace", true) || it.message.contains("parenthesis", true) || it.message.contains("bracket", true)
        }

        val checks = listOf(
            TestCheckResult(
                name = "Workspace Contains Source Files",
                passed = sourceFiles.isNotEmpty(),
                detail = if (sourceFiles.isNotEmpty()) "${sourceFiles.size} source file(s) indexed" else "No source files present"
            ),
            TestCheckResult(
                name = "Syntax Delimiter Balance",
                passed = bracketErrors == 0,
                detail = if (bracketErrors == 0) "All braces, parens & brackets balanced" else "$bracketErrors balance error(s) found"
            ),
            TestCheckResult(
                name = "JSON Config Validation",
                passed = jsonErrors == 0,
                detail = if (jsonErrors == 0) "All JSON manifests valid" else "$jsonErrors invalid JSON file(s)"
            ),
            TestCheckResult(
                name = "Merge Conflict Cleanliness",
                passed = conflictErrors == 0,
                detail = if (conflictErrors == 0) "Zero unresolved conflict markers" else "$conflictErrors conflict marker(s) detected"
            ),
            TestCheckResult(
                name = "Secret & Token Hygiene",
                passed = secretLeaks == 0,
                detail = if (secretLeaks == 0) "No exposed secrets found in workspace" else "$secretLeaks potential secret leak(s) flagged"
            )
        )

        val score = (100 - (errorCount * 14) - (warningCount * 4)).coerceIn(0, 100)
        val summary = "Health $score/100 • ${checks.count { it.passed }}/${checks.size} checks passed • $errorCount error(s), $warningCount warning(s)"

        return QualityTestReport(
            healthScore = score,
            errorCount = errorCount,
            warningCount = warningCount,
            issues = issues,
            checks = checks,
            summary = summary
        )
    }
}

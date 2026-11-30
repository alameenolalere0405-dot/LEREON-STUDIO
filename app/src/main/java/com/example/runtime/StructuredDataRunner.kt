package com.example.runtime

import com.example.model.CodeLanguage
import com.example.model.TerminalLine
import com.example.model.TerminalLineType

/**
 * Pure-Kotlin Structured Data Runner & Validator for YAML, TOML, and CSV files.
 */
object StructuredDataRunner {

    fun execute(
        filePath: String,
        content: String,
        language: CodeLanguage
    ): CodeRunResult = when (language) {
        CodeLanguage.YAML -> validateYaml(filePath, content)
        CodeLanguage.TOML -> validateToml(filePath, content)
        CodeLanguage.CSV -> inspectCsv(filePath, content)
        else -> validateYaml(filePath, content)
    }

    private fun validateYaml(filePath: String, content: String): CodeRunResult {
        val start = System.currentTimeMillis()
        val lines = content.lines()
        val errors = mutableListOf<String>()
        var keyCount = 0
        var listCount = 0

        lines.forEachIndexed { idx, raw ->
            val lineNum = idx + 1
            if (raw.isBlank() || raw.trimStart().startsWith("#")) return@forEachIndexed
            if (raw.contains('\t')) {
                errors.add("Line $lineNum: YAML forbids literal tab characters for indentation.")
            }
            val trimmed = raw.trim()
            if (trimmed == "---" || trimmed == "...") return@forEachIndexed
            if (trimmed.startsWith("- ")) {
                listCount++
            } else if (!trimmed.contains(":") && !trimmed.startsWith("-")) {
                errors.add("Line $lineNum: Expected 'key: value' mapping or '-' list item.")
            } else if (trimmed.contains(":")) {
                keyCount++
            }
        }

        return if (errors.isEmpty()) {
            val msg = "Valid YAML ($keyCount keys, $listCount list items across ${lines.size} lines)."
            CodeRunResult(
                success = true,
                engineKind = ExecutionEngineKind.YAML_VALIDATOR,
                engineLabel = ExecutionEngineKind.YAML_VALIDATOR.label,
                filePath = filePath,
                stdout = msg,
                stderr = "",
                exitCode = 0,
                durationMs = System.currentTimeMillis() - start,
                outputLines = listOf(TerminalLine(msg, TerminalLineType.SUCCESS))
            )
        } else {
            val err = errors.joinToString("\n")
            CodeRunResult(
                success = false,
                engineKind = ExecutionEngineKind.YAML_VALIDATOR,
                engineLabel = ExecutionEngineKind.YAML_VALIDATOR.label,
                filePath = filePath,
                stdout = "",
                stderr = err,
                exitCode = 1,
                durationMs = System.currentTimeMillis() - start,
                outputLines = errors.map { TerminalLine(it, TerminalLineType.ERROR) }
            )
        }
    }

    private fun validateToml(filePath: String, content: String): CodeRunResult {
        val start = System.currentTimeMillis()
        val lines = content.lines()
        val errors = mutableListOf<String>()
        val sections = mutableListOf<String>()
        var keyCount = 0

        lines.forEachIndexed { idx, raw ->
            val lineNum = idx + 1
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEachIndexed
            when {
                trimmed.startsWith("[") -> {
                    if (!trimmed.endsWith("]")) {
                        errors.add("Line $lineNum: Unclosed TOML section header '$trimmed'.")
                    } else {
                        sections.add(trimmed.trim('[', ']'))
                    }
                }
                trimmed.contains("=") -> {
                    val key = trimmed.substringBefore("=").trim()
                    if (key.isEmpty()) errors.add("Line $lineNum: Empty key before '='.")
                    else keyCount++
                }
                else -> errors.add("Line $lineNum: Invalid TOML syntax near '$trimmed'.")
            }
        }

        return if (errors.isEmpty()) {
            val sectionSummary = if (sections.isEmpty()) "root" else sections.joinToString(", ")
            val msg = "Valid TOML ($keyCount keys, sections: $sectionSummary)."
            CodeRunResult(
                success = true,
                engineKind = ExecutionEngineKind.TOML_VALIDATOR,
                engineLabel = ExecutionEngineKind.TOML_VALIDATOR.label,
                filePath = filePath,
                stdout = msg,
                stderr = "",
                exitCode = 0,
                durationMs = System.currentTimeMillis() - start,
                outputLines = listOf(TerminalLine(msg, TerminalLineType.SUCCESS))
            )
        } else {
            val err = errors.joinToString("\n")
            CodeRunResult(
                success = false,
                engineKind = ExecutionEngineKind.TOML_VALIDATOR,
                engineLabel = ExecutionEngineKind.TOML_VALIDATOR.label,
                filePath = filePath,
                stdout = "",
                stderr = err,
                exitCode = 1,
                durationMs = System.currentTimeMillis() - start,
                outputLines = errors.map { TerminalLine(it, TerminalLineType.ERROR) }
            )
        }
    }

    private fun inspectCsv(filePath: String, content: String): CodeRunResult {
        val start = System.currentTimeMillis()
        val nonEmptyLines = content.lines().filter { it.isNotBlank() }
        if (nonEmptyLines.isEmpty()) {
            val err = "CSV file is empty."
            return CodeRunResult(
                success = false,
                engineKind = ExecutionEngineKind.CSV_INSPECTOR,
                engineLabel = ExecutionEngineKind.CSV_INSPECTOR.label,
                filePath = filePath,
                stdout = "",
                stderr = err,
                exitCode = 1,
                durationMs = System.currentTimeMillis() - start,
                outputLines = listOf(TerminalLine(err, TerminalLineType.ERROR))
            )
        }

        val parsedRows = nonEmptyLines.map { parseCsvRow(it) }
        val expectedCols = parsedRows.first().size
        val mismatched = mutableListOf<String>()
        parsedRows.forEachIndexed { idx, row ->
            if (row.size != expectedCols) {
                mismatched.add("Row ${idx + 1}: expected $expectedCols columns, found ${row.size}.")
            }
        }

        val widths = IntArray(expectedCols) { col ->
            parsedRows.maxOfOrNull { r -> r.getOrNull(col)?.length ?: 0 }?.coerceIn(3, 24) ?: 4
        }
        val preview = buildString {
            appendLine("CSV Table (${parsedRows.size - 1} data row(s), $expectedCols columns):")
            parsedRows.take(20).forEachIndexed { rowIdx, row ->
                val line = row.take(expectedCols).mapIndexed { c, v ->
                    v.take(24).padEnd(widths[c])
                }.joinToString(" | ")
                appendLine(line)
                if (rowIdx == 0) {
                    appendLine(widths.joinToString("-+-") { "-".repeat(it) })
                }
            }
        }.trimEnd()

        val success = mismatched.isEmpty()
        val stderr = mismatched.joinToString("\n")
        val lines = preview.lines().map { TerminalLine(it, TerminalLineType.OUTPUT) } +
            mismatched.map { TerminalLine(it, TerminalLineType.ERROR) }

        return CodeRunResult(
            success = success,
            engineKind = ExecutionEngineKind.CSV_INSPECTOR,
            engineLabel = ExecutionEngineKind.CSV_INSPECTOR.label,
            filePath = filePath,
            stdout = preview,
            stderr = stderr,
            exitCode = if (success) 0 else 1,
            durationMs = System.currentTimeMillis() - start,
            outputLines = lines
        )
    }

    internal fun parseCsvRow(line: String): List<String> {
        val cells = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    cur.append('"')
                    i += 2
                }
                ch == '"' -> {
                    inQuotes = !inQuotes
                    i++
                }
                ch == ',' && !inQuotes -> {
                    cells.add(cur.toString().trim())
                    cur.clear()
                    i++
                }
                else -> {
                    cur.append(ch)
                    i++
                }
            }
        }
        cells.add(cur.toString().trim())
        return cells
    }
}

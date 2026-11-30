package com.example.util

import com.example.model.CodeLanguage
import org.json.JSONArray
import org.json.JSONObject

object CodeFormatter {

    fun formatCode(content: String, language: CodeLanguage): String {
        if (content.isBlank()) return content
        return when (language) {
            CodeLanguage.JSON -> formatJson(content)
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
            CodeLanguage.CSS -> formatBraceLanguage(content)
            CodeLanguage.HTML,
            CodeLanguage.XML -> formatTagLanguage(content)
            CodeLanguage.PYTHON -> formatPython(content)
            CodeLanguage.SQL -> formatSql(content)
            else -> content.lines().joinToString("\n") { it.trimEnd() }
        }
    }

    private fun formatPython(raw: String): String {
        val out = mutableListOf<String>()
        var blankRun = 0
        for (rawLine in raw.lines()) {
            val normalizedIndent = buildString {
                var i = 0
                while (i < rawLine.length && (rawLine[i] == ' ' || rawLine[i] == '\t')) {
                    if (rawLine[i] == '\t') append("    ") else append(' ')
                    i++
                }
                append(rawLine.drop(i).trimEnd())
            }
            if (normalizedIndent.isBlank()) {
                blankRun++
                if (blankRun <= 2 && out.isNotEmpty()) out.add("")
            } else {
                blankRun = 0
                out.add(normalizedIndent)
            }
        }
        return out.joinToString("\n").trimEnd() + "\n"
    }

    private fun formatSql(raw: String): String {
        val keywords = listOf("SELECT", "FROM", "WHERE", "ORDER BY", "GROUP BY", "INSERT INTO", "VALUES", "UPDATE", "SET", "DELETE FROM", "CREATE TABLE", "JOIN", "LEFT JOIN", "INNER JOIN", "LIMIT")
        return raw.lines().joinToString("\n") { line ->
            var res = line.trimEnd()
            for (kw in keywords) {
                res = res.replace(Regex("""\b${Regex.escape(kw)}\b""", RegexOption.IGNORE_CASE), kw)
            }
            res
        }.trimEnd() + "\n"
    }

    private fun formatJson(raw: String): String {
        val trimmed = raw.trim()
        return try {
            if (trimmed.startsWith("[")) {
                JSONArray(trimmed).toString(2)
            } else {
                JSONObject(trimmed).toString(2)
            }
        } catch (_: Exception) {
            formatBraceLanguage(raw)
        }
    }

    private fun formatBraceLanguage(raw: String): String {
        val result = mutableListOf<String>()
        var indent = 0
        for (rawLine in raw.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                if (result.lastOrNull()?.isNotEmpty() == true) {
                    result.add("")
                }
                continue
            }
            if (trimmed.startsWith("}") || trimmed.startsWith(")") || trimmed.startsWith("]")) {
                indent = (indent - 1).coerceAtLeast(0)
            }
            result.add("    ".repeat(indent) + trimmed)
            val stripped = trimmed.substringBefore("//")
            val opens = stripped.count { it == '{' }
            val closes = stripped.count { it == '}' }
            val net = opens - closes
            if (trimmed.startsWith("}")) {
                indent = (indent + (net + 1)).coerceAtLeast(0)
            } else {
                indent = (indent + net).coerceAtLeast(0)
            }
        }
        return result.joinToString("\n").trimEnd() + "\n"
    }

    private fun formatTagLanguage(raw: String): String {
        val result = mutableListOf<String>()
        var indent = 0
        for (rawLine in raw.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            val isClosing = trimmed.startsWith("</")
            if (isClosing) indent = (indent - 1).coerceAtLeast(0)
            result.add("  ".repeat(indent) + trimmed)
            val isSelfClosing = trimmed.endsWith("/>") ||
                trimmed.startsWith("<!") ||
                trimmed.startsWith("<?") ||
                (trimmed.startsWith("<") && trimmed.contains("</"))
            if (!isClosing && !isSelfClosing && trimmed.startsWith("<") && !trimmed.startsWith("<meta") && !trimmed.startsWith("<link")) {
                indent++
            }
        }
        return result.joinToString("\n").trimEnd() + "\n"
    }
}

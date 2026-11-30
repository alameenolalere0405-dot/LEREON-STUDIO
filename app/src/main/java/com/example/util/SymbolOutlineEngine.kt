package com.example.util

import com.example.model.CodeLanguage

enum class SymbolKind(val shortTag: String) {
    CLASS("CLS"),
    FUNCTION("FN"),
    INTERFACE("INT"),
    COMPONENT("UI"),
    VARIABLE("VAR"),
    TABLE("TBL"),
    SELECTOR("CSS"),
    HEADING("H")
}

data class CodeSymbol(
    val name: String,
    val kind: SymbolKind,
    val lineNumber: Int,
    val detail: String = ""
)

object SymbolOutlineEngine {

    fun extractSymbols(content: String, language: CodeLanguage): List<CodeSymbol> {
        if (content.isBlank()) return emptyList()
        val symbols = mutableListOf<CodeSymbol>()
        val lines = content.lines()

        lines.forEachIndexed { idx, rawLine ->
            val lineNum = idx + 1
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) return@forEachIndexed

            when (language) {
                CodeLanguage.PYTHON -> {
                    Regex("""^class\s+([A-Za-z_]\w*)""").find(trimmed)?.let {
                        symbols.add(CodeSymbol(it.groupValues[1], SymbolKind.CLASS, lineNum, trimmed.substringBefore(':')))
                    }
                    Regex("""^(?:async\s+)?def\s+([A-Za-z_]\w*)\s*\(([^)]*)""").find(trimmed)?.let {
                        symbols.add(CodeSymbol("${it.groupValues[1]}(${it.groupValues[2].take(24)})", SymbolKind.FUNCTION, lineNum))
                    }
                }
                CodeLanguage.KOTLIN -> {
                    val prevTrim = lines.getOrNull(idx - 1)?.trim().orEmpty()
                    val isComp = prevTrim.startsWith("@Composable") || trimmed.startsWith("@Composable")
                    Regex("""\b(class|object|enum\s+class|data\s+class)\s+([A-Za-z_]\w*)""").find(trimmed)?.let {
                        symbols.add(CodeSymbol(it.groupValues[2], SymbolKind.CLASS, lineNum, it.groupValues[1]))
                    }
                    Regex("""\binterface\s+([A-Za-z_]\w*)""").find(trimmed)?.let {
                        symbols.add(CodeSymbol(it.groupValues[1], SymbolKind.INTERFACE, lineNum))
                    }
                    Regex("""\bfun\s+(?:<[^>]+>\s*)?([A-Za-z_]\w*)\s*\(""").find(trimmed)?.let {
                        symbols.add(
                            CodeSymbol(
                                name = "${it.groupValues[1]}()",
                                kind = if (isComp) SymbolKind.COMPONENT else SymbolKind.FUNCTION,
                                lineNumber = lineNum
                            )
                        )
                    }
                }
                CodeLanguage.JAVA -> {
                    Regex("""\b(class|enum|record)\s+([A-Za-z_]\w*)""").find(trimmed)?.let {
                        symbols.add(CodeSymbol(it.groupValues[2], SymbolKind.CLASS, lineNum, it.groupValues[1]))
                    }
                    Regex("""\binterface\s+([A-Za-z_]\w*)""").find(trimmed)?.let {
                        symbols.add(CodeSymbol(it.groupValues[1], SymbolKind.INTERFACE, lineNum))
                    }
                    if (!trimmed.startsWith("if") && !trimmed.startsWith("for") && !trimmed.startsWith("while") && !trimmed.startsWith("switch")) {
                        Regex("""^(?:public|private|protected|static|final|\s)+[\w<>\[\]]+\s+([A-Za-z_]\w*)\s*\(""").find(trimmed)?.let {
                            symbols.add(CodeSymbol("${it.groupValues[1]}()", SymbolKind.FUNCTION, lineNum))
                        }
                    }
                }
                CodeLanguage.JAVASCRIPT, CodeLanguage.TYPESCRIPT -> {
                    Regex("""\bclass\s+([A-Za-z_$][\w$]*)""").find(trimmed)?.let {
                        symbols.add(CodeSymbol(it.groupValues[1], SymbolKind.CLASS, lineNum))
                    }
                    Regex("""\binterface\s+([A-Za-z_$][\w$]*)""").find(trimmed)?.let {
                        symbols.add(CodeSymbol(it.groupValues[1], SymbolKind.INTERFACE, lineNum))
                    }
                    Regex("""\b(?:async\s+)?function\s+([A-Za-z_$][\w$]*)\s*\(""").find(trimmed)?.let {
                        symbols.add(CodeSymbol("${it.groupValues[1]}()", SymbolKind.FUNCTION, lineNum))
                    }
                    Regex("""^(?:export\s+)?(?:const|let|var)\s+([A-Za-z_$][\w$]*)\s*=\s*(?:async\s+)?(?:\([^)]*\)|[A-Za-z_$][\w$]*)\s*=>""").find(trimmed)?.let {
                        symbols.add(CodeSymbol("${it.groupValues[1]}() =>", SymbolKind.FUNCTION, lineNum))
                    }
                }
                CodeLanguage.SQL -> {
                    Regex("""^CREATE\s+(?:OR\s+REPLACE\s+)?(?:TABLE|VIEW|INDEX)\s+(?:IF\s+NOT\s+EXISTS\s+)?([A-Za-z_]\w*)""", RegexOption.IGNORE_CASE).find(trimmed)?.let {
                        symbols.add(CodeSymbol(it.groupValues[1], SymbolKind.TABLE, lineNum, trimmed.substringBefore('(')))
                    }
                }
                CodeLanguage.CSS -> {
                    if (trimmed.contains('{') && !trimmed.startsWith("/*")) {
                        val selector = trimmed.substringBefore('{').trim()
                        if (selector.isNotBlank()) symbols.add(CodeSymbol(selector, SymbolKind.SELECTOR, lineNum))
                    }
                }
                CodeLanguage.HTML, CodeLanguage.XML -> {
                    Regex("""id\s*=\s*["']([^"']+)["']""").find(trimmed)?.let {
                        symbols.add(CodeSymbol("#${it.groupValues[1]}", SymbolKind.COMPONENT, lineNum))
                    }
                }
                CodeLanguage.MARKDOWN -> {
                    if (trimmed.startsWith("#")) {
                        val title = trimmed.trimStart('#').trim()
                        if (title.isNotEmpty()) symbols.add(CodeSymbol(title, SymbolKind.HEADING, lineNum, trimmed.takeWhile { it == '#' }))
                    }
                }
                CodeLanguage.C, CodeLanguage.CPP, CodeLanguage.DART -> {
                    Regex("""\b(?:class|struct)\s+([A-Za-z_]\w*)""").find(trimmed)?.let {
                        symbols.add(CodeSymbol(it.groupValues[1], SymbolKind.CLASS, lineNum))
                    }
                    if (!trimmed.startsWith("if") && !trimmed.startsWith("for") && !trimmed.startsWith("while") && !trimmed.startsWith("switch")) {
                        Regex("""^(?:void|int|long|double|float|bool|char\*?|string|String|auto|Future<[^>]+>)\s+([A-Za-z_]\w*)\s*\(""").find(trimmed)?.let {
                            symbols.add(CodeSymbol("${it.groupValues[1]}()", SymbolKind.FUNCTION, lineNum))
                        }
                    }
                }
                CodeLanguage.GO -> {
                    Regex("""^type\s+([A-Za-z_]\w*)\s+(?:struct|interface)""").find(trimmed)?.let {
                        symbols.add(CodeSymbol(it.groupValues[1], SymbolKind.CLASS, lineNum))
                    }
                    Regex("""^func\s+(?:\([^)]+\)\s*)?([A-Za-z_]\w*)\s*\(""").find(trimmed)?.let {
                        symbols.add(CodeSymbol("${it.groupValues[1]}()", SymbolKind.FUNCTION, lineNum))
                    }
                }
                CodeLanguage.RUST -> {
                    Regex("""\b(?:pub\s+)?(?:struct|enum|trait)\s+([A-Za-z_]\w*)""").find(trimmed)?.let {
                        symbols.add(CodeSymbol(it.groupValues[1], SymbolKind.CLASS, lineNum))
                    }
                    Regex("""\b(?:pub\s+)?fn\s+([A-Za-z_]\w*)\s*\(""").find(trimmed)?.let {
                        symbols.add(CodeSymbol("${it.groupValues[1]}()", SymbolKind.FUNCTION, lineNum))
                    }
                }
                CodeLanguage.RUBY -> {
                    Regex("""^(?:class|module)\s+([A-Za-z_]\w*)""").find(trimmed)?.let {
                        symbols.add(CodeSymbol(it.groupValues[1], SymbolKind.CLASS, lineNum))
                    }
                    Regex("""^def\s+([A-Za-z_]\w*)""").find(trimmed)?.let {
                        symbols.add(CodeSymbol("${it.groupValues[1]}()", SymbolKind.FUNCTION, lineNum))
                    }
                }
                CodeLanguage.PHP, CodeLanguage.LUA -> {
                    Regex("""\b(?:local\s+)?function\s+([A-Za-z_]\w*)\s*\(""").find(trimmed)?.let {
                        symbols.add(CodeSymbol("${it.groupValues[1]}()", SymbolKind.FUNCTION, lineNum))
                    }
                }
                CodeLanguage.R -> {
                    Regex("""^([A-Za-z_]\w*)\s*<-\s*function\s*\(""").find(trimmed)?.let {
                        symbols.add(CodeSymbol("${it.groupValues[1]}()", SymbolKind.FUNCTION, lineNum))
                    }
                }
                CodeLanguage.PERL -> {
                    Regex("""^sub\s+([A-Za-z_]\w*)""").find(trimmed)?.let {
                        symbols.add(CodeSymbol("${it.groupValues[1]}()", SymbolKind.FUNCTION, lineNum))
                    }
                }
                CodeLanguage.TOML -> {
                    if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                        symbols.add(CodeSymbol(trimmed.trim('[', ']'), SymbolKind.HEADING, lineNum, "TOML"))
                    }
                }
                CodeLanguage.YAML -> {
                    if (!rawLine.startsWith(" ") && trimmed.endsWith(":")) {
                        symbols.add(CodeSymbol(trimmed.removeSuffix(":"), SymbolKind.HEADING, lineNum, "YAML"))
                    }
                }
                else -> Unit
            }
        }
        return symbols
    }

    fun toggleLineComment(text: String, lineIndex: Int, language: CodeLanguage): String {
        val lines = text.lines().toMutableList()
        if (lineIndex !in lines.indices) return text
        val line = lines[lineIndex]
        val indent = line.takeWhile { it == ' ' || it == '\t' }
        val body = line.drop(indent.length)

        val updated = when (language) {
            CodeLanguage.PYTHON, CodeLanguage.SHELL,
            CodeLanguage.RUBY, CodeLanguage.R, CodeLanguage.PERL,
            CodeLanguage.YAML, CodeLanguage.TOML -> {
                if (body.startsWith("# ")) indent + body.removePrefix("# ")
                else if (body.startsWith("#")) indent + body.removePrefix("#")
                else "$indent# $body"
            }
            CodeLanguage.SQL, CodeLanguage.LUA -> {
                if (body.startsWith("-- ")) indent + body.removePrefix("-- ")
                else if (body.startsWith("--")) indent + body.removePrefix("--")
                else "$indent-- $body"
            }
            CodeLanguage.HTML, CodeLanguage.XML -> {
                if (body.startsWith("<!-- ") && body.endsWith(" -->")) indent + body.removePrefix("<!-- ").removeSuffix(" -->")
                else "$indent<!-- $body -->"
            }
            CodeLanguage.CSS -> {
                if (body.startsWith("/* ") && body.endsWith(" */")) indent + body.removePrefix("/* ").removeSuffix(" */")
                else "$indent/* $body */"
            }
            else -> {
                if (body.startsWith("// ")) indent + body.removePrefix("// ")
                else if (body.startsWith("//")) indent + body.removePrefix("//")
                else "$indent// $body"
            }
        }
        lines[lineIndex] = updated
        return lines.joinToString("\n")
    }

    fun duplicateLine(text: String, lineIndex: Int): String {
        val lines = text.lines().toMutableList()
        if (lineIndex !in lines.indices) return text
        lines.add(lineIndex + 1, lines[lineIndex])
        return lines.joinToString("\n")
    }
}

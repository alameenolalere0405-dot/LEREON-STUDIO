package com.example.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.example.model.CodeLanguage
import dev.snipme.highlights.Highlights
import dev.snipme.highlights.model.BoldHighlight
import dev.snipme.highlights.model.ColorHighlight
import dev.snipme.highlights.model.SyntaxLanguage
import dev.snipme.highlights.model.SyntaxTheme
import dev.snipme.highlights.model.SyntaxThemes
import java.util.regex.Pattern

/**
 * Compose-compatible syntax highlighter and code-folding visual transformation
 * powered by dev.snipme:highlights for Kotlin, Java, Python, JS/TS, plus
 * markup/query language token rules and non-destructive code block folding.
 */
class SyntaxVisualTransformation(
    private val language: CodeLanguage,
    private val searchQuery: String = "",
    private val activeMatchIndex: Int = -1,
    private val syntaxThemeName: String = "darcula",
    private val customKeywordColor: Color? = null,
    private val customStringColor: Color? = null,
    private val customCommentColor: Color? = null,
    private val customNumberColor: Color? = null,
    private val customFunctionColor: Color? = null,
    private val collapsedStartLines: Set<Int> = emptySet(),
    private val foldRegions: List<FoldRegion> = emptyList()
) : VisualTransformation {

    private data class SpanEntry(
        val start: Int,
        val end: Int,
        val style: SpanStyle
    )

    private sealed interface FoldSegment {
        val origStart: Int
        val origEnd: Int
        val transStart: Int
        val transEnd: Int

        data class Keep(
            override val origStart: Int,
            override val origEnd: Int,
            override val transStart: Int,
            override val transEnd: Int
        ) : FoldSegment

        data class Fold(
            override val origStart: Int,
            override val origEnd: Int,
            override val transStart: Int,
            override val transEnd: Int,
            val placeholder: String
        ) : FoldSegment
    }

    override fun filter(text: AnnotatedString): TransformedText {
        val rawText = text.text
        if (rawText.isEmpty()) {
            return TransformedText(text, OffsetMapping.Identity)
        }

        // 1. Collect syntax & search highlight spans in original text coordinates
        val origSpans = mutableListOf<SpanEntry>()
        collectSyntaxSpans(rawText, language, origSpans)

        if (searchQuery.isNotEmpty()) {
            collectSearchSpans(rawText, searchQuery, activeMatchIndex, origSpans)
        }

        // 2. Build non-destructive fold projection if any blocks are collapsed
        val segments = buildFoldSegments(rawText, collapsedStartLines, foldRegions)
        if (segments == null) {
            val builder = AnnotatedString.Builder(rawText)
            for (span in origSpans) {
                if (span.start in 0 until span.end && span.end <= rawText.length) {
                    builder.addStyle(span.style, span.start, span.end)
                }
            }
            return TransformedText(builder.toAnnotatedString(), OffsetMapping.Identity)
        }

        // 3. Construct folded text and strictly monotonic OffsetMapping
        val foldedTextBuilder = StringBuilder()
        val foldPlaceholders = mutableListOf<Pair<Int, Int>>()
        for (seg in segments) {
            when (seg) {
                is FoldSegment.Keep -> {
                    foldedTextBuilder.append(rawText, seg.origStart, seg.origEnd)
                }
                is FoldSegment.Fold -> {
                    foldPlaceholders.add(seg.transStart to seg.transEnd)
                    foldedTextBuilder.append(seg.placeholder)
                }
            }
        }
        val transformedString = foldedTextBuilder.toString()
        val mapping = buildOffsetMapping(rawText.length, transformedString.length, segments)

        val annotatedBuilder = AnnotatedString.Builder(transformedString)
        for (span in origSpans) {
            val tStart = mapping.originalToTransformed(span.start.coerceIn(0, rawText.length))
            val tEnd = mapping.originalToTransformed(span.end.coerceIn(0, rawText.length))
            if (tStart in 0 until tEnd && tEnd <= transformedString.length) {
                annotatedBuilder.addStyle(span.style, tStart, tEnd)
            }
        }
        for ((pStart, pEnd) in foldPlaceholders) {
            if (pStart in 0 until pEnd && pEnd <= transformedString.length) {
                annotatedBuilder.addStyle(
                    SpanStyle(
                        color = Color(0xFFB388FF),
                        background = Color(0x337C4DFF),
                        fontWeight = FontWeight.SemiBold,
                        fontStyle = FontStyle.Italic
                    ),
                    pStart,
                    pEnd
                )
            }
        }

        return TransformedText(annotatedBuilder.toAnnotatedString(), mapping)
    }

    private fun buildFoldSegments(
        rawText: String,
        collapsedStarts: Set<Int>,
        regions: List<FoldRegion>
    ): List<FoldSegment>? {
        if (collapsedStarts.isEmpty() || regions.isEmpty()) return null

        val lines = rawText.split("\n")
        val lineStarts = IntArray(lines.size)
        val lineEnds = IntArray(lines.size)
        var cursor = 0
        for (i in lines.indices) {
            lineStarts[i] = cursor
            lineEnds[i] = cursor + lines[i].length
            cursor = lineEnds[i] + 1
        }

        val regionMap = regions.associateBy { it.startLine }
        val activeFolds = mutableListOf<FoldRegion>()
        var lastCoveredLine = -1

        for (startLine in collapsedStarts.sorted()) {
            if (startLine <= lastCoveredLine) continue
            val region = regionMap[startLine] ?: continue
            if (region.endLine > region.startLine && region.endLine <= lines.size) {
                activeFolds.add(region)
                lastCoveredLine = region.endLine
            }
        }

        if (activeFolds.isEmpty()) return null

        val segments = mutableListOf<FoldSegment>()
        var origCursor = 0
        var transCursor = 0

        for (region in activeFolds) {
            val hideStart = lineEnds[region.startLine - 1].coerceIn(0, rawText.length)
            val hideEnd = lineEnds[region.endLine - 1].coerceIn(hideStart, rawText.length)
            if (hideEnd <= hideStart) continue

            if (hideStart > origCursor) {
                val keepLen = hideStart - origCursor
                segments.add(
                    FoldSegment.Keep(
                        origStart = origCursor,
                        origEnd = hideStart,
                        transStart = transCursor,
                        transEnd = transCursor + keepLen
                    )
                )
                transCursor += keepLen
            }

            val hiddenLineCount = region.endLine - region.startLine
            val placeholder = " ⋯ [$hiddenLineCount lines]"
            segments.add(
                FoldSegment.Fold(
                    origStart = hideStart,
                    origEnd = hideEnd,
                    transStart = transCursor,
                    transEnd = transCursor + placeholder.length,
                    placeholder = placeholder
                )
            )
            transCursor += placeholder.length
            origCursor = hideEnd
        }

        if (origCursor < rawText.length) {
            val keepLen = rawText.length - origCursor
            segments.add(
                FoldSegment.Keep(
                    origStart = origCursor,
                    origEnd = rawText.length,
                    transStart = transCursor,
                    transEnd = transCursor + keepLen
                )
            )
        }

        return if (segments.any { it is FoldSegment.Fold }) segments else null
    }

    private fun buildOffsetMapping(
        origLength: Int,
        transLength: Int,
        segments: List<FoldSegment>
    ): OffsetMapping {
        return object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                val clamped = offset.coerceIn(0, origLength)
                if (clamped == origLength) return transLength
                for (seg in segments) {
                    when (seg) {
                        is FoldSegment.Keep -> {
                            if (clamped in seg.origStart..seg.origEnd) {
                                return (seg.transStart + (clamped - seg.origStart)).coerceIn(0, transLength)
                            }
                        }
                        is FoldSegment.Fold -> {
                            if (clamped == seg.origStart) {
                                return seg.transStart.coerceIn(0, transLength)
                            }
                            if (clamped in (seg.origStart + 1)..seg.origEnd) {
                                return seg.transEnd.coerceIn(0, transLength)
                            }
                        }
                    }
                }
                return transLength
            }

            override fun transformedToOriginal(offset: Int): Int {
                val clamped = offset.coerceIn(0, transLength)
                if (clamped == transLength) return origLength
                for (seg in segments) {
                    when (seg) {
                        is FoldSegment.Keep -> {
                            if (clamped in seg.transStart..seg.transEnd) {
                                return (seg.origStart + (clamped - seg.transStart)).coerceIn(0, origLength)
                            }
                        }
                        is FoldSegment.Fold -> {
                            if (clamped in seg.transStart until seg.transEnd) {
                                return seg.origStart.coerceIn(0, origLength)
                            }
                            if (clamped == seg.transEnd) {
                                return seg.origEnd.coerceIn(0, origLength)
                            }
                        }
                    }
                }
                return origLength
            }
        }
    }

    private fun collectSyntaxSpans(
        text: String,
        lang: CodeLanguage,
        out: MutableList<SpanEntry>
    ) {
        val highlightsLang = toHighlightsLanguage(lang)
        if (highlightsLang != null) {
            applyHighlightsLibrary(text, highlightsLang, lang, out)
            return
        }

        // Markup, stylesheet, JSON, SQL & Markdown highlighting
        val kwColor = customKeywordColor ?: Color(0xFF00E5FF)
        val strColor = customStringColor ?: Color(0xFF69F0AE)
        val commColor = customCommentColor ?: Color(0xFF7986CB)
        val numColor = customNumberColor ?: Color(0xFFFF8A80)
        val fnColor = customFunctionColor ?: Color(0xFFFFD54F)

        when (lang) {
            CodeLanguage.HTML, CodeLanguage.XML -> highlightHtml(text, strColor, commColor, kwColor, fnColor, out)
            CodeLanguage.CSS -> highlightCss(text, commColor, fnColor, kwColor, numColor, out)
            CodeLanguage.JSON -> highlightJson(text, kwColor, strColor, numColor, out)
            CodeLanguage.SQL -> highlightSql(text, kwColor, strColor, commColor, out)
            CodeLanguage.MARKDOWN -> highlightMarkdown(text, kwColor, fnColor, strColor, out)
            CodeLanguage.C,
            CodeLanguage.CPP,
            CodeLanguage.GO,
            CodeLanguage.RUST,
            CodeLanguage.RUBY,
            CodeLanguage.PHP,
            CodeLanguage.LUA,
            CodeLanguage.DART,
            CodeLanguage.R,
            CodeLanguage.PERL -> highlightPolyglot(text, lang, kwColor, strColor, commColor, numColor, fnColor, out)
            CodeLanguage.YAML,
            CodeLanguage.TOML,
            CodeLanguage.CSV -> highlightStructuredData(text, lang, kwColor, strColor, commColor, numColor, out)
            else -> applyHighlightsLibrary(text, SyntaxLanguage.DEFAULT, lang, out)
        }
    }

    private fun highlightPolyglot(
        text: String,
        lang: CodeLanguage,
        kwColor: Color,
        strColor: Color,
        commColor: Color,
        numColor: Color,
        fnColor: Color,
        out: MutableList<SpanEntry>
    ) {
        val commentPattern = when (lang) {
            CodeLanguage.RUBY, CodeLanguage.R, CodeLanguage.PERL -> "#.*"
            CodeLanguage.LUA -> "--.*"
            CodeLanguage.PHP -> "(?://|#).*|/\\*[\\s\\S]*?\\*/"
            else -> "//.*|/\\*[\\s\\S]*?\\*/"
        }
        val commMatcher = Pattern.compile(commentPattern).matcher(text)
        while (commMatcher.find()) {
            out.add(SpanEntry(commMatcher.start(), commMatcher.end(), SpanStyle(color = commColor)))
        }
        val strMatcher = Pattern.compile("\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'").matcher(text)
        while (strMatcher.find()) {
            out.add(SpanEntry(strMatcher.start(), strMatcher.end(), SpanStyle(color = strColor)))
        }
        val keywords = when (lang) {
            CodeLanguage.C, CodeLanguage.CPP -> listOf(
                "include", "define", "int", "long", "double", "float", "char", "void", "bool",
                "const", "auto", "return", "if", "else", "for", "while", "switch", "case",
                "break", "continue", "struct", "class", "namespace", "using", "std", "true", "false"
            )
            CodeLanguage.GO -> listOf(
                "package", "import", "func", "var", "const", "type", "struct", "interface",
                "return", "if", "else", "for", "range", "switch", "case", "go", "defer", "true", "false", "nil"
            )
            CodeLanguage.RUST -> listOf(
                "fn", "let", "mut", "const", "pub", "use", "mod", "struct", "enum", "impl", "trait",
                "match", "if", "else", "for", "in", "while", "loop", "return", "break", "continue", "true", "false", "println"
            )
            CodeLanguage.RUBY -> listOf(
                "def", "end", "class", "module", "if", "elsif", "else", "unless", "while", "for",
                "in", "do", "return", "puts", "print", "require", "true", "false", "nil"
            )
            CodeLanguage.PHP -> listOf(
                "php", "function", "return", "echo", "print", "if", "elseif", "else", "for",
                "foreach", "while", "class", "public", "private", "true", "false", "null"
            )
            CodeLanguage.LUA -> listOf(
                "local", "function", "end", "if", "then", "elseif", "else", "for", "in", "do",
                "while", "repeat", "until", "return", "and", "or", "not", "true", "false", "nil"
            )
            CodeLanguage.DART -> listOf(
                "void", "int", "double", "String", "bool", "var", "final", "const", "class",
                "return", "if", "else", "for", "in", "while", "async", "await", "import", "true", "false", "null"
            )
            CodeLanguage.R -> listOf(
                "function", "if", "else", "for", "in", "while", "repeat", "return", "next", "break",
                "TRUE", "FALSE", "NULL", "NA", "cat", "print", "c", "mean", "sum", "seq"
            )
            CodeLanguage.PERL -> listOf(
                "my", "our", "sub", "if", "elsif", "else", "unless", "for", "foreach", "while",
                "return", "print", "say", "use", "strict", "warnings", "undef"
            )
            else -> emptyList()
        }
        if (keywords.isNotEmpty()) {
            val kwMatcher = Pattern.compile("\\b(" + keywords.joinToString("|") + ")\\b").matcher(text)
            while (kwMatcher.find()) {
                out.add(SpanEntry(kwMatcher.start(), kwMatcher.end(), SpanStyle(color = kwColor, fontWeight = FontWeight.Bold)))
            }
        }
        val numMatcher = Pattern.compile("\\b\\d+(\\.\\d+)?\\b").matcher(text)
        while (numMatcher.find()) {
            out.add(SpanEntry(numMatcher.start(), numMatcher.end(), SpanStyle(color = numColor)))
        }
        val fnMatcher = Pattern.compile("(?:def|fn|func|function|sub)\\s+([A-Za-z_][A-Za-z0-9_]*)").matcher(text)
        while (fnMatcher.find()) {
            val gs = fnMatcher.start(1)
            val ge = fnMatcher.end(1)
            if (gs in 0 until ge && ge <= text.length) {
                out.add(SpanEntry(gs, ge, SpanStyle(color = fnColor, fontWeight = FontWeight.SemiBold)))
            }
        }
    }

    private fun highlightStructuredData(
        text: String,
        lang: CodeLanguage,
        kwColor: Color,
        strColor: Color,
        commColor: Color,
        numColor: Color,
        out: MutableList<SpanEntry>
    ) {
        if (lang == CodeLanguage.YAML || lang == CodeLanguage.TOML) {
            val comm = Pattern.compile("#.*").matcher(text)
            while (comm.find()) out.add(SpanEntry(comm.start(), comm.end(), SpanStyle(color = commColor)))
            val keyPat = if (lang == CodeLanguage.YAML) "^\\s*([A-Za-z0-9_.-]+)\\s*:" else "^\\s*([A-Za-z0-9_.-]+)\\s*="
            val keyMatcher = Pattern.compile(keyPat, Pattern.MULTILINE).matcher(text)
            while (keyMatcher.find()) {
                val gs = keyMatcher.start(1)
                val ge = keyMatcher.end(1)
                if (gs in 0 until ge && ge <= text.length) {
                    out.add(SpanEntry(gs, ge, SpanStyle(color = kwColor, fontWeight = FontWeight.SemiBold)))
                }
            }
            if (lang == CodeLanguage.TOML) {
                val secMatcher = Pattern.compile("^\\s*\\[[^\\]]+\\]", Pattern.MULTILINE).matcher(text)
                while (secMatcher.find()) {
                    out.add(SpanEntry(secMatcher.start(), secMatcher.end(), SpanStyle(color = numColor, fontWeight = FontWeight.Bold)))
                }
            }
            val strMatcher = Pattern.compile("\"([^\"]*)\"|'([^']*)'").matcher(text)
            while (strMatcher.find()) out.add(SpanEntry(strMatcher.start(), strMatcher.end(), SpanStyle(color = strColor)))
        } else {
            val firstNewline = text.indexOf('\n').let { if (it < 0) text.length else it }
            if (firstNewline > 0) {
                out.add(SpanEntry(0, firstNewline, SpanStyle(color = kwColor, fontWeight = FontWeight.Bold)))
            }
        }
    }

    private fun toHighlightsLanguage(lang: CodeLanguage): SyntaxLanguage? {
        return when (lang) {
            CodeLanguage.KOTLIN -> SyntaxLanguage.KOTLIN
            CodeLanguage.JAVA -> SyntaxLanguage.JAVA
            CodeLanguage.PYTHON -> SyntaxLanguage.PYTHON
            CodeLanguage.JAVASCRIPT -> SyntaxLanguage.JAVASCRIPT
            CodeLanguage.TYPESCRIPT -> SyntaxLanguage.TYPESCRIPT
            CodeLanguage.TEXT -> null
            else -> null
        }
    }

    private fun buildSyntaxTheme(): SyntaxTheme {
        val base = SyntaxThemes.getByName(syntaxThemeName.lowercase(), true)
            ?: SyntaxThemes.darcula(true)

        return base.copy(
            keyword = customKeywordColor?.toArgb() ?: base.keyword,
            string = customStringColor?.toArgb() ?: base.string,
            comment = customCommentColor?.toArgb() ?: base.comment,
            multilineComment = customCommentColor?.toArgb() ?: base.multilineComment,
            literal = customNumberColor?.toArgb() ?: base.literal,
            metadata = customFunctionColor?.toArgb() ?: base.metadata,
            mark = customFunctionColor?.toArgb() ?: base.mark
        )
    }

    private fun applyHighlightsLibrary(
        text: String,
        syntaxLanguage: SyntaxLanguage,
        codeLang: CodeLanguage,
        out: MutableList<SpanEntry>
    ) {
        val theme = buildSyntaxTheme()
        val highlights = runCatching {
            Highlights.Builder()
                .code(text)
                .language(syntaxLanguage)
                .theme(theme)
                .build()
                .getHighlights()
        }.getOrNull() ?: emptyList()

        for (item in highlights) {
            val start = item.location.start
            val end = item.location.end
            if (start < 0 || end > text.length || start >= end) continue

            when (item) {
                is ColorHighlight -> {
                    // dev.snipme.highlights stores 24-bit RGB without alpha; ensure 0xFF alpha channel
                    val opaqueColor = Color(item.rgb or 0xFF000000.toInt())
                    out.add(SpanEntry(start, end, SpanStyle(color = opaqueColor)))
                }
                is BoldHighlight -> {
                    out.add(SpanEntry(start, end, SpanStyle(fontWeight = FontWeight.Bold)))
                }
            }
        }

        // Enhance function/annotation tokens with user's custom function color when configured
        val fnColor = customFunctionColor ?: Color(0xFFFFD54F)
        val annotMatcher = Pattern.compile("@[A-Za-z0-9_]+").matcher(text)
        while (annotMatcher.find()) {
            out.add(
                SpanEntry(
                    annotMatcher.start(),
                    annotMatcher.end(),
                    SpanStyle(color = fnColor, fontWeight = FontWeight.SemiBold)
                )
            )
        }

        if (codeLang == CodeLanguage.KOTLIN || codeLang == CodeLanguage.JAVA || codeLang == CodeLanguage.PYTHON) {
            val fnDeclMatcher = Pattern.compile("(?:fun|def)\\s+([A-Za-z_][A-Za-z0-9_]*)").matcher(text)
            while (fnDeclMatcher.find()) {
                val gStart = fnDeclMatcher.start(1)
                val gEnd = fnDeclMatcher.end(1)
                if (gStart in 0 until gEnd && gEnd <= text.length) {
                    out.add(SpanEntry(gStart, gEnd, SpanStyle(color = fnColor, fontWeight = FontWeight.SemiBold)))
                }
            }
        }
    }

    private fun collectSearchSpans(
        text: String,
        query: String,
        activeIdx: Int,
        out: MutableList<SpanEntry>
    ) {
        try {
            var startIndex = 0
            var matchCount = 0
            while (startIndex < text.length) {
                val found = text.indexOf(query, startIndex, ignoreCase = true)
                if (found == -1) break
                val end = found + query.length
                val isSelected = matchCount == activeIdx

                out.add(
                    SpanEntry(
                        start = found,
                        end = end,
                        style = SpanStyle(
                            background = if (isSelected) Color(0xFFFF9100) else Color(0x66FFD700),
                            color = if (isSelected) Color.Black else Color.White,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                        )
                    )
                )
                matchCount++
                startIndex = end
            }
        } catch (_: Exception) {
            // Safe fallback
        }
    }

    private fun highlightHtml(
        text: String,
        strColor: Color,
        commColor: Color,
        tagColor: Color,
        attrColor: Color,
        out: MutableList<SpanEntry>
    ) {
        val commentRegex = Pattern.compile("<!--[\\s\\S]*?-->").matcher(text)
        while (commentRegex.find()) {
            out.add(SpanEntry(commentRegex.start(), commentRegex.end(), SpanStyle(color = commColor)))
        }
        val tagRegex = Pattern.compile("</?[a-zA-Z0-9\\-_]+|/?>").matcher(text)
        while (tagRegex.find()) {
            out.add(SpanEntry(tagRegex.start(), tagRegex.end(), SpanStyle(color = tagColor, fontWeight = FontWeight.SemiBold)))
        }
        val attrRegex = Pattern.compile("\\s+([a-zA-Z0-9\\-_]+)=").matcher(text)
        while (attrRegex.find()) {
            out.add(SpanEntry(attrRegex.start(), attrRegex.end(), SpanStyle(color = attrColor)))
        }
        val stringRegex = Pattern.compile("\"([^\"]*)\"|'([^']*)'").matcher(text)
        while (stringRegex.find()) {
            out.add(SpanEntry(stringRegex.start(), stringRegex.end(), SpanStyle(color = strColor)))
        }
    }

    private fun highlightCss(
        text: String,
        commColor: Color,
        selColor: Color,
        propColor: Color,
        numColor: Color,
        out: MutableList<SpanEntry>
    ) {
        val commentRegex = Pattern.compile("/\\*[\\s\\S]*?\\*/").matcher(text)
        while (commentRegex.find()) {
            out.add(SpanEntry(commentRegex.start(), commentRegex.end(), SpanStyle(color = commColor)))
        }
        val selRegex = Pattern.compile("[.#][a-zA-Z0-9\\-_]+").matcher(text)
        while (selRegex.find()) {
            out.add(SpanEntry(selRegex.start(), selRegex.end(), SpanStyle(color = selColor, fontWeight = FontWeight.Bold)))
        }
        val propRegex = Pattern.compile("([a-zA-Z\\-]+)(?=\\s*:)").matcher(text)
        while (propRegex.find()) {
            out.add(SpanEntry(propRegex.start(), propRegex.end(), SpanStyle(color = propColor)))
        }
        val unitRegex = Pattern.compile("\\b\\d+(\\.\\d+)?(px|em|rem|%|vh|vw|s|ms|deg)?\\b").matcher(text)
        while (unitRegex.find()) {
            out.add(SpanEntry(unitRegex.start(), unitRegex.end(), SpanStyle(color = numColor)))
        }
    }

    private fun highlightJson(
        text: String,
        keyColor: Color,
        strColor: Color,
        numColor: Color,
        out: MutableList<SpanEntry>
    ) {
        val keyRegex = Pattern.compile("\"([^\"]+)\"\\s*:").matcher(text)
        while (keyRegex.find()) {
            out.add(SpanEntry(keyRegex.start(), keyRegex.end(), SpanStyle(color = keyColor, fontWeight = FontWeight.SemiBold)))
        }
        val valRegex = Pattern.compile(":\\s*\"([^\"]*)\"").matcher(text)
        while (valRegex.find()) {
            out.add(SpanEntry(valRegex.start(), valRegex.end(), SpanStyle(color = strColor)))
        }
        val numRegex = Pattern.compile("\\b(true|false|null|\\d+(\\.\\d+)?)\\b").matcher(text)
        while (numRegex.find()) {
            out.add(SpanEntry(numRegex.start(), numRegex.end(), SpanStyle(color = numColor)))
        }
    }

    private fun highlightSql(
        text: String,
        kwColor: Color,
        strColor: Color,
        commColor: Color,
        out: MutableList<SpanEntry>
    ) {
        val keywords = listOf(
            "SELECT", "FROM", "WHERE", "INSERT", "INTO", "VALUES", "UPDATE", "SET",
            "DELETE", "CREATE", "TABLE", "DROP", "ALTER", "JOIN", "LEFT", "RIGHT",
            "INNER", "OUTER", "ON", "GROUP", "BY", "ORDER", "ASC", "DESC", "LIMIT",
            "AND", "OR", "NOT", "PRIMARY", "KEY", "FOREIGN", "REFERENCES", "COUNT",
            "AVG", "SUM", "MIN", "MAX", "DISTINCT", "AS", "HAVING", "LIKE"
        )
        val commentRegex = Pattern.compile("--.*").matcher(text)
        while (commentRegex.find()) {
            out.add(SpanEntry(commentRegex.start(), commentRegex.end(), SpanStyle(color = commColor)))
        }
        val stringRegex = Pattern.compile("'([^']*)'").matcher(text)
        while (stringRegex.find()) {
            out.add(SpanEntry(stringRegex.start(), stringRegex.end(), SpanStyle(color = strColor)))
        }
        val kwPattern = "(?i)\\b(" + keywords.joinToString("|") + ")\\b"
        val kwRegex = Pattern.compile(kwPattern).matcher(text)
        while (kwRegex.find()) {
            out.add(SpanEntry(kwRegex.start(), kwRegex.end(), SpanStyle(color = kwColor, fontWeight = FontWeight.Bold)))
        }
    }

    private fun highlightMarkdown(
        text: String,
        headerColor: Color,
        boldColor: Color,
        codeColor: Color,
        out: MutableList<SpanEntry>
    ) {
        val headerRegex = Pattern.compile("^#{1,6}\\s.*", Pattern.MULTILINE).matcher(text)
        while (headerRegex.find()) {
            out.add(SpanEntry(headerRegex.start(), headerRegex.end(), SpanStyle(color = headerColor, fontWeight = FontWeight.Bold)))
        }
        val boldRegex = Pattern.compile("\\*\\*[^*]+\\*\\*|__[^_]+__").matcher(text)
        while (boldRegex.find()) {
            out.add(SpanEntry(boldRegex.start(), boldRegex.end(), SpanStyle(color = boldColor, fontWeight = FontWeight.Bold)))
        }
        val codeRegex = Pattern.compile("`[^`]+`").matcher(text)
        while (codeRegex.find()) {
            out.add(SpanEntry(codeRegex.start(), codeRegex.end(), SpanStyle(color = codeColor, background = Color(0x33FFFFFF))))
        }
    }
}

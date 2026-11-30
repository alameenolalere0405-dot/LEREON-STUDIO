package com.example.util

import com.example.model.CodeLanguage

data class FoldRegion(
    val startLine: Int, // 1-based index
    val endLine: Int,   // 1-based index
    val preview: String
)

object CodeFoldingEngine {

    /**
     * Scans lines of code and identifies all foldable blocks (functions, classes, objects, tags).
     */
    fun findFoldRegions(lines: List<String>, language: CodeLanguage): List<FoldRegion> {
        val regions = mutableListOf<FoldRegion>()

        when (language) {
            CodeLanguage.PYTHON -> {
                // Indentation-based folding for Python
                findPythonFoldRegions(lines, regions)
            }
            CodeLanguage.RUBY, CodeLanguage.LUA -> {
                findEndKeywordFoldRegions(lines, regions)
            }
            else -> {
                // Delimiter & brace-based folding for C-like, C/C++, Go, Rust, JS, Kotlin, CSS, JSON, HTML
                findBraceFoldRegions(lines, regions)
            }
        }

        return regions
    }

    private fun findEndKeywordFoldRegions(lines: List<String>, regions: MutableList<FoldRegion>) {
        val stack = mutableListOf<Pair<Int, String>>()
        for (i in lines.indices) {
            val lineNum = i + 1
            val trimmed = lines[i].trim()
            if (trimmed.startsWith("def ") || trimmed.startsWith("class ") || trimmed.startsWith("module ") ||
                trimmed.startsWith("function ") || trimmed.startsWith("local function ") ||
                trimmed.startsWith("if ") || trimmed.startsWith("while ") || trimmed.startsWith("for ")
            ) {
                stack.add(lineNum to trimmed.take(30))
            } else if (trimmed == "end" && stack.isNotEmpty()) {
                val start = stack.removeAt(stack.size - 1)
                if (lineNum > start.first) {
                    regions.add(FoldRegion(start.first, lineNum, start.second))
                }
            }
        }
    }

    private fun findBraceFoldRegions(lines: List<String>, regions: MutableList<FoldRegion>) {
        val stack = mutableListOf<Pair<Int, String>>() // Pair of (1-based startLine, line text)

        for (i in lines.indices) {
            val lineNum = i + 1
            val line = lines[i]

            val openCount = line.count { it == '{' }
            val closeCount = line.count { it == '}' }

            if (openCount > 0 && (openCount > closeCount || line.contains("fun ") || line.contains("class ") || line.contains("function ") || line.contains("{"))) {
                val preview = line.trim().take(30)
                stack.add(Pair(lineNum, preview))
            }

            if (closeCount > 0 && stack.isNotEmpty()) {
                val lastOpen = stack.removeAt(stack.size - 1)
                if (lineNum > lastOpen.first) {
                    regions.add(
                        FoldRegion(
                            startLine = lastOpen.first,
                            endLine = lineNum,
                            preview = lastOpen.second
                        )
                    )
                }
            }
        }
    }

    private fun findPythonFoldRegions(lines: List<String>, regions: MutableList<FoldRegion>) {
        for (i in lines.indices) {
            val line = lines[i]
            val trimmed = line.trim()
            if (trimmed.startsWith("def ") || trimmed.startsWith("class ")) {
                val startLine = i + 1
                val baseIndent = line.takeWhile { it == ' ' || it == '\t' }.length
                var endLine = startLine

                for (j in (i + 1) until lines.size) {
                    val nextLine = lines[j]
                    if (nextLine.isBlank()) continue
                    val nextIndent = nextLine.takeWhile { it == ' ' || it == '\t' }.length
                    if (nextIndent > baseIndent) {
                        endLine = j + 1
                    } else {
                        break
                    }
                }

                if (endLine > startLine) {
                    regions.add(
                        FoldRegion(
                            startLine = startLine,
                            endLine = endLine,
                            preview = trimmed.take(30)
                        )
                    )
                }
            }
        }
    }

    /**
     * Determines which lines should be visible given the collapsed start line indices.
     */
    fun getHiddenLineIndices(
        collapsedStarts: Set<Int>,
        regions: List<FoldRegion>
    ): Set<Int> {
        val hidden = mutableSetOf<Int>()
        val regionMap = regions.associateBy { it.startLine }

        for (start in collapsedStarts) {
            val region = regionMap[start] ?: continue
            for (line in (region.startLine + 1)..region.endLine) {
                hidden.add(line)
            }
        }

        return hidden
    }
}

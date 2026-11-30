package com.example.util

import com.example.data.local.FileEntity
import com.example.model.FileSearchResult
import com.example.model.ProjectSearchMatch
import java.util.regex.Pattern

object ProjectSearchEngine {

    fun validateRegex(query: String): String? {
        if (query.isEmpty()) return null
        return try {
            Pattern.compile(query)
            null
        } catch (e: Exception) {
            e.message?.lineSequence()?.firstOrNull() ?: "Invalid regular expression"
        }
    }

    /**
     * Searches across all files in the project workspace and returns grouped match results.
     */
    fun searchInFiles(
        files: List<FileEntity>,
        query: String,
        matchCase: Boolean = false,
        wholeWord: Boolean = false,
        fileFilter: String = "",
        useRegex: Boolean = false
    ): List<FileSearchResult> {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) return emptyList()

        val results = mutableListOf<FileSearchResult>()
        val cleanFilter = fileFilter.trim().lowercase().removePrefix("*")

        val basePattern = if (useRegex) trimmedQuery else Pattern.quote(trimmedQuery)
        val regexStr = if (wholeWord && !useRegex) "\\b$basePattern\\b" else basePattern
        val flags = if (matchCase) 0 else Pattern.CASE_INSENSITIVE
        val pattern = try {
            Pattern.compile(regexStr, flags)
        } catch (_: Exception) {
            if (useRegex) return emptyList()
            Pattern.compile(Pattern.quote(trimmedQuery), flags)
        }

        for (file in files) {
            if (file.isFolder) continue

            if (cleanFilter.isNotEmpty() && !file.name.lowercase().endsWith(cleanFilter)) {
                continue
            }

            val lines = file.content.split("\n")
            val fileMatches = mutableListOf<ProjectSearchMatch>()

            for (lineIdx in lines.indices) {
                val lineNum = lineIdx + 1
                val lineText = lines[lineIdx]
                val matcher = pattern.matcher(lineText)

                while (matcher.find()) {
                    if (matcher.start() == matcher.end()) {
                        // Guard against zero-length regex matches infinite-looping
                        if (matcher.end() >= lineText.length) break
                        continue
                    }
                    fileMatches.add(
                        ProjectSearchMatch(
                            fileId = file.id,
                            fileName = file.name,
                            filePath = file.path,
                            language = file.language,
                            lineNumber = lineNum,
                            lineContent = lineText.trimEnd(),
                            matchStartInLine = matcher.start(),
                            matchEndInLine = matcher.end()
                        )
                    )
                }
            }

            if (fileMatches.isNotEmpty()) {
                results.add(
                    FileSearchResult(
                        fileId = file.id,
                        fileName = file.name,
                        filePath = file.path,
                        language = file.language,
                        matches = fileMatches
                    )
                )
            }
        }

        return results
    }

    /**
     * Performs replace operation on text content, returning modified content and replacement count.
     * Supports $1, $2 capture-group replacement when useRegex is true.
     */
    fun replaceInText(
        originalText: String,
        searchQuery: String,
        replaceQuery: String,
        matchCase: Boolean = false,
        wholeWord: Boolean = false,
        useRegex: Boolean = false
    ): Pair<String, Int> {
        if (searchQuery.isEmpty()) return Pair(originalText, 0)

        val basePattern = if (useRegex) searchQuery else Pattern.quote(searchQuery)
        val regexStr = if (wholeWord && !useRegex) "\\b$basePattern\\b" else basePattern
        val flags = if (matchCase) 0 else Pattern.CASE_INSENSITIVE
        val pattern = try {
            Pattern.compile(regexStr, flags)
        } catch (_: Exception) {
            if (useRegex) return Pair(originalText, 0)
            Pattern.compile(Pattern.quote(searchQuery), flags)
        }

        val matcher = pattern.matcher(originalText)
        var count = 0
        val sb = StringBuffer()

        while (matcher.find()) {
            count++
            if (useRegex) {
                try {
                    matcher.appendReplacement(sb, replaceQuery)
                } catch (_: Exception) {
                    matcher.appendReplacement(sb, MatcherQuote.quoteReplacement(replaceQuery))
                }
            } else {
                matcher.appendReplacement(sb, MatcherQuote.quoteReplacement(replaceQuery))
            }
        }
        matcher.appendTail(sb)

        return Pair(sb.toString(), count)
    }

    private object MatcherQuote {
        fun quoteReplacement(s: String): String {
            if (s.indexOf('\\') == -1 && s.indexOf('$') == -1) return s
            val sb = java.lang.StringBuilder()
            for (element in s) {
                val c = element
                if (c == '\\' || c == '$') {
                    sb.append('\\')
                }
                sb.append(c)
            }
            return sb.toString()
        }
    }
}

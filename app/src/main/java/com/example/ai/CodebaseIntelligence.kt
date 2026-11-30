package com.example.ai

import com.example.data.local.FileEntity
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectMemoryEntity
import com.example.model.CodeIssue
import com.example.model.CodeLanguage
import org.json.JSONObject

data class ProjectDependencyItem(
    val name: String,
    val version: String,
    val ecosystem: String,
    val sourceFile: String
)

data class ProjectIntelligenceReport(
    val projectName: String,
    val primaryLanguages: List<Pair<String, Int>>,
    val detectedStack: List<String>,
    val keySymbols: List<String>,
    val totalFiles: Int,
    val totalBytes: Long,
    val formattedSummary: String
)

object CodebaseIntelligence {

    private val kotlinJavaSymbolRegex = Regex("""(?:class|interface|object|enum\s+class|fun)\s+([A-Za-z0-9_]+)""")
    private val pySymbolRegex = Regex("""^(?:def|class)\s+([A-Za-z0-9_]+)""", RegexOption.MULTILINE)
    private val jsSymbolRegex = Regex("""(?:function|class|const|export\s+function)\s+([A-Za-z0-9_]+)""")
    private val gradleDepRegex = Regex("""(?:implementation|api|ksp|kapt|testImplementation|androidTestImplementation)\s*\(\s*["']([^"']+)["']""")
    private val gradleLibsRegex = Regex("""(?:implementation|api|ksp|kapt|testImplementation)\s*\(\s*(libs\.[A-Za-z0-9_.]+)\s*\)""")
    private val jsImportRegex = Regex("""(?:import\s+.*?\s+from\s+|require\s*\(\s*)["']([^."'/][^"']*)["']""")
    private val pyImportRegex = Regex("""^(?:from\s+([A-Za-z0-9_]+)|import\s+([A-Za-z0-9_]+))""", RegexOption.MULTILINE)
    private val jvmImportRegex = Regex("""^import\s+((?:androidx|com|org|io|kotlinx)\.[A-Za-z0-9_.]+)""", RegexOption.MULTILINE)

    fun analyzeProject(
        project: ProjectEntity?,
        files: List<FileEntity>,
        memory: ProjectMemoryEntity? = null,
        issues: List<CodeIssue> = emptyList()
    ): ProjectIntelligenceReport {
        val sourceFiles = files.filter { !it.isFolder }
        val langCounts = sourceFiles
            .groupBy { it.language.displayName }
            .mapValues { it.value.size }
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }

        val stack = mutableSetOf<String>()
        val fileNames = sourceFiles.map { it.name.lowercase() }.toSet()
        if (sourceFiles.any { it.language == CodeLanguage.KOTLIN }) stack.add("Kotlin")
        if (sourceFiles.any { it.content.contains("@Composable") || it.content.contains("androidx.compose") }) {
            stack.add("Jetpack Compose")
        }
        if (fileNames.any { it.startsWith("build.gradle") }) stack.add("Gradle Android")
        if ("package.json" in fileNames) stack.add("Node / Web Package")
        if (sourceFiles.any { it.content.contains("react", ignoreCase = true) || it.extension in setOf("jsx", "tsx") }) {
            stack.add("React")
        }
        if (sourceFiles.any { it.language == CodeLanguage.PYTHON }) stack.add("Python")
        if ("requirements.txt" in fileNames) stack.add("PyPI Dependencies")
        if (sourceFiles.any { it.language == CodeLanguage.HTML || it.language == CodeLanguage.CSS }) {
            stack.add("HTML5/CSS3/JS")
        }
        if (sourceFiles.any { it.language in setOf(CodeLanguage.C, CodeLanguage.CPP) }) stack.add("C / C++")
        if (sourceFiles.any { it.language == CodeLanguage.GO }) stack.add("Go")
        if (sourceFiles.any { it.language == CodeLanguage.RUST }) stack.add("Rust")
        if (sourceFiles.any { it.language == CodeLanguage.DART }) stack.add("Dart")
        if (sourceFiles.any { it.language in setOf(CodeLanguage.RUBY, CodeLanguage.PHP, CodeLanguage.LUA, CodeLanguage.R, CodeLanguage.PERL) }) {
            stack.add("Polyglot Scripting")
        }

        val symbols = mutableListOf<String>()
        for (file in sourceFiles.take(30)) {
            when (file.language) {
                CodeLanguage.KOTLIN, CodeLanguage.JAVA, CodeLanguage.DART, CodeLanguage.C, CodeLanguage.CPP -> {
                    kotlinJavaSymbolRegex.findAll(file.content).take(6).forEach {
                        symbols.add("${it.groupValues[1]} (${file.name})")
                    }
                }
                CodeLanguage.PYTHON, CodeLanguage.RUBY -> {
                    pySymbolRegex.findAll(file.content).take(6).forEach {
                        symbols.add("${it.groupValues[1]} (${file.name})")
                    }
                }
                CodeLanguage.JAVASCRIPT, CodeLanguage.TYPESCRIPT, CodeLanguage.PHP, CodeLanguage.LUA -> {
                    jsSymbolRegex.findAll(file.content).take(6).forEach {
                        symbols.add("${it.groupValues[1]} (${file.name})")
                    }
                }
                CodeLanguage.GO, CodeLanguage.RUST -> {
                    Regex("""\b(?:func|fn|struct|interface|type)\s+([A-Za-z0-9_]+)""").findAll(file.content).take(6).forEach {
                        symbols.add("${it.groupValues[1]} (${file.name})")
                    }
                }
                else -> {}
            }
        }

        val distinctSymbols = symbols.distinct().take(24)
        val totalBytes = sourceFiles.sumOf { it.size }
        val name = project?.name ?: "Lereon Workspace"

        val summaryBuilder = StringBuilder().apply {
            appendLine("PROJECT INTELLIGENCE ($name):")
            appendLine("- Branch: ${project?.activeBranch ?: "main"} | Files: ${sourceFiles.size} (${totalBytes} bytes)")
            if (stack.isNotEmpty()) appendLine("- Detected Stack: ${stack.joinToString(", ")}")
            if (langCounts.isNotEmpty()) {
                appendLine("- Languages: ${langCounts.joinToString(", ") { "${it.first}(${it.second})" }}")
            }
            if (distinctSymbols.isNotEmpty()) {
                appendLine("- Key Symbols: ${distinctSymbols.take(15).joinToString(", ")}")
            }
            if (memory != null) {
                if (memory.techStack.isNotBlank()) appendLine("- Memory Stack: ${memory.techStack}")
                if (memory.architectureNotes.isNotBlank()) appendLine("- Architecture Notes: ${memory.architectureNotes}")
                if (memory.conventions.isNotBlank()) appendLine("- Conventions: ${memory.conventions}")
                if (memory.pinnedFacts.isNotBlank()) appendLine("- Pinned Facts: ${memory.pinnedFacts}")
            }
            if (issues.isNotEmpty()) {
                appendLine("- Open Diagnostics: ${issues.count { it.severity == "ERROR" }} error(s), ${issues.count { it.severity == "WARNING" }} warning(s)")
            }
        }

        return ProjectIntelligenceReport(
            projectName = name,
            primaryLanguages = langCounts,
            detectedStack = stack.toList(),
            keySymbols = distinctSymbols,
            totalFiles = sourceFiles.size,
            totalBytes = totalBytes,
            formattedSummary = summaryBuilder.toString().trim()
        )
    }

    fun extractDependencies(files: List<FileEntity>): List<ProjectDependencyItem> {
        val result = mutableListOf<ProjectDependencyItem>()
        val seenKeys = mutableSetOf<String>()
        val sourceFiles = files.filter { !it.isFolder }

        for (file in sourceFiles) {
            val lowerName = file.name.lowercase()
            when {
                lowerName == "package.json" -> {
                    try {
                        val root = JSONObject(file.content)
                        listOf("dependencies" to "npm", "devDependencies" to "npm (dev)").forEach { (section, eco) ->
                            val depsObj = root.optJSONObject(section) ?: return@forEach
                            val keys = depsObj.keys()
                            while (keys.hasNext()) {
                                val pkg = keys.next()
                                val ver = depsObj.optString(pkg, "")
                                if (seenKeys.add("npm:$pkg")) {
                                    result.add(ProjectDependencyItem(pkg, ver, eco, file.path))
                                }
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
                lowerName.startsWith("build.gradle") -> {
                    gradleDepRegex.findAll(file.content).forEach { match ->
                        val coord = match.groupValues[1]
                        val parts = coord.split(":")
                        val name = if (parts.size >= 2) "${parts[0]}:${parts[1]}" else coord
                        val version = if (parts.size >= 3) parts[2] else ""
                        if (seenKeys.add("gradle:$name")) {
                            result.add(ProjectDependencyItem(name, version, "Gradle", file.path))
                        }
                    }
                    gradleLibsRegex.findAll(file.content).forEach { match ->
                        val alias = match.groupValues[1]
                        if (seenKeys.add("gradle:$alias")) {
                            result.add(ProjectDependencyItem(alias, "catalog", "Gradle", file.path))
                        }
                    }
                }
                lowerName == "requirements.txt" -> {
                    file.content.lineSequence().forEach { rawLine ->
                        val line = rawLine.substringBefore('#').trim()
                        if (line.isBlank()) return@forEach
                        val sepMatch = Regex("""(==|>=|<=|~=|!=|>|<)""").find(line)
                        val pkg = if (sepMatch != null) line.substring(0, sepMatch.range.first).trim() else line
                        val ver = if (sepMatch != null) line.substring(sepMatch.range.first).trim() else ""
                        if (pkg.isNotBlank() && seenKeys.add("pip:$pkg")) {
                            result.add(ProjectDependencyItem(pkg, ver, "PyPI", file.path))
                        }
                    }
                }
            }
        }

        // Also surface top external imports detected in source code
        for (file in sourceFiles.take(30)) {
            when (file.language) {
                CodeLanguage.KOTLIN, CodeLanguage.JAVA -> {
                    jvmImportRegex.findAll(file.content).take(8).forEach { match ->
                        val pkg = match.groupValues[1].split(".").take(3).joinToString(".")
                        if (seenKeys.add("jvm:$pkg")) {
                            result.add(ProjectDependencyItem(pkg, "import", "JVM / Android", file.path))
                        }
                    }
                }
                CodeLanguage.PYTHON -> {
                    pyImportRegex.findAll(file.content).take(8).forEach { match ->
                        val mod = match.groupValues[1].ifBlank { match.groupValues[2] }
                        if (mod.isNotBlank() && seenKeys.add("py:$mod")) {
                            result.add(ProjectDependencyItem(mod, "import", "Python", file.path))
                        }
                    }
                }
                CodeLanguage.JAVASCRIPT, CodeLanguage.TYPESCRIPT -> {
                    jsImportRegex.findAll(file.content).take(8).forEach { match ->
                        val pkg = match.groupValues[1]
                        if (pkg.isNotBlank() && seenKeys.add("js:$pkg")) {
                            result.add(ProjectDependencyItem(pkg, "import", "ES Module", file.path))
                        }
                    }
                }
                else -> {}
            }
        }

        return result.take(50)
    }
}

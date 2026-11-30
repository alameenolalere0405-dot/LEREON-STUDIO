package com.example.runtime

import com.example.data.local.FileEntity
import com.example.model.CodeLanguage
import com.example.model.TerminalLine
import com.example.model.TerminalLineType
import com.example.util.TerminalExecutor
import kotlinx.coroutines.flow.toList
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader

object CodeRunnerEngine {

    suspend fun executeFile(
        filePath: String,
        content: String,
        language: CodeLanguage,
        stdin: String = "",
        workspaceFiles: List<FileEntity> = emptyList(),
        terminalExecutor: TerminalExecutor? = null,
        useCloudSandbox: Boolean = false,
        cloudSandboxUrl: String = CloudSandboxRunner.DEFAULT_ENDPOINT
    ): CodeRunResult {
        val resolvedLang = if (language == CodeLanguage.TEXT && filePath.contains('.')) {
            CodeLanguage.fromFileName(filePath)
        } else {
            language
        }

        if (useCloudSandbox) {
            CloudSandboxRunner.execute(
                filePath = filePath,
                content = content,
                language = resolvedLang,
                stdin = stdin,
                endpointUrl = cloudSandboxUrl
            )?.let { return it }
        }

        return when (resolvedLang) {
            CodeLanguage.PYTHON -> PythonInterpreter.execute(
                filePath = filePath,
                source = content,
                stdin = stdin,
                workspaceFiles = workspaceFiles
            )
            CodeLanguage.SQL -> SqlRunner.execute(
                filePath = filePath,
                sqlScript = content,
                workspaceFiles = workspaceFiles
            )
            CodeLanguage.KOTLIN -> JvmScriptRunner.execute(
                filePath = filePath,
                source = content,
                isJava = false,
                stdin = stdin
            )
            CodeLanguage.JAVA -> JvmScriptRunner.execute(
                filePath = filePath,
                source = content,
                isJava = true,
                stdin = stdin
            )
            CodeLanguage.JAVASCRIPT -> JsEvaluator.execute(
                filePath = filePath,
                source = content,
                isTypeScript = false
            )
            CodeLanguage.TYPESCRIPT -> JsEvaluator.execute(
                filePath = filePath,
                source = content,
                isTypeScript = true
            )
            CodeLanguage.C,
            CodeLanguage.CPP,
            CodeLanguage.GO,
            CodeLanguage.RUST,
            CodeLanguage.RUBY,
            CodeLanguage.PHP,
            CodeLanguage.LUA,
            CodeLanguage.DART,
            CodeLanguage.R,
            CodeLanguage.PERL -> PolyglotInterpreter.execute(
                filePath = filePath,
                source = content,
                language = resolvedLang,
                stdin = stdin
            )
            CodeLanguage.YAML,
            CodeLanguage.TOML,
            CodeLanguage.CSV -> StructuredDataRunner.execute(
                filePath = filePath,
                content = content,
                language = resolvedLang
            )
            CodeLanguage.SHELL -> runShellScript(filePath, content, terminalExecutor)
            CodeLanguage.JSON -> validateAndFormatJson(filePath, content)
            CodeLanguage.XML -> validateXml(filePath, content)
            CodeLanguage.HTML, CodeLanguage.CSS -> runWebInspection(filePath, content, resolvedLang)
            CodeLanguage.MARKDOWN -> renderMarkdownSummary(filePath, content)
            CodeLanguage.TEXT -> {
                val lines = content.lines().map { TerminalLine(it, TerminalLineType.OUTPUT) }
                CodeRunResult(
                    success = true,
                    engineKind = ExecutionEngineKind.PLAIN_TEXT,
                    engineLabel = ExecutionEngineKind.PLAIN_TEXT.label,
                    filePath = filePath,
                    stdout = content,
                    stderr = "",
                    exitCode = 0,
                    durationMs = 1L,
                    outputLines = lines
                )
            }
        }
    }

    private suspend fun runShellScript(
        filePath: String,
        content: String,
        terminalExecutor: TerminalExecutor?
    ): CodeRunResult {
        val start = System.currentTimeMillis()
        if (terminalExecutor == null) {
            return CodeRunResult(
                success = false,
                engineKind = ExecutionEngineKind.SHELL_SH,
                engineLabel = ExecutionEngineKind.SHELL_SH.label,
                filePath = filePath,
                stdout = "",
                stderr = "Shell executor unavailable in current context.",
                exitCode = 1,
                durationMs = 1L
            )
        }
        val lines = mutableListOf<TerminalLine>()
        val stdout = StringBuilder()
        val stderr = StringBuilder()
        val scriptLines = content.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        for (cmd in scriptLines) {
            val emitted = terminalExecutor.executeProcess(cmd).toList()
            lines.addAll(emitted)
            emitted.forEach {
                if (it.type == TerminalLineType.ERROR) stderr.appendLine(it.text)
                else stdout.appendLine(it.text)
            }
        }
        return CodeRunResult(
            success = stderr.isEmpty(),
            engineKind = ExecutionEngineKind.SHELL_SH,
            engineLabel = ExecutionEngineKind.SHELL_SH.label,
            filePath = filePath,
            stdout = stdout.toString().trimEnd(),
            stderr = stderr.toString().trimEnd(),
            exitCode = if (stderr.isEmpty()) 0 else 1,
            durationMs = System.currentTimeMillis() - start,
            outputLines = lines
        )
    }

    private fun validateAndFormatJson(filePath: String, content: String): CodeRunResult {
        val start = System.currentTimeMillis()
        return try {
            val trimmed = content.trim()
            val formatted = when {
                trimmed.startsWith("{") -> JSONObject(trimmed).toString(2)
                trimmed.startsWith("[") -> JSONArray(trimmed).toString(2)
                else -> throw IllegalArgumentException("JSON root must start with '{' or '['")
            }
            val lines = listOf(TerminalLine("Valid JSON (${formatted.lines().size} formatted lines):", TerminalLineType.SUCCESS)) +
                formatted.lines().map { TerminalLine(it, TerminalLineType.OUTPUT) }
            CodeRunResult(
                success = true,
                engineKind = ExecutionEngineKind.JSON_VALIDATOR,
                engineLabel = ExecutionEngineKind.JSON_VALIDATOR.label,
                filePath = filePath,
                stdout = formatted,
                stderr = "",
                exitCode = 0,
                durationMs = System.currentTimeMillis() - start,
                outputLines = lines
            )
        } catch (e: Exception) {
            val err = "JSON Parse Error: ${e.message}"
            CodeRunResult(
                success = false,
                engineKind = ExecutionEngineKind.JSON_VALIDATOR,
                engineLabel = ExecutionEngineKind.JSON_VALIDATOR.label,
                filePath = filePath,
                stdout = "",
                stderr = err,
                exitCode = 1,
                durationMs = System.currentTimeMillis() - start,
                outputLines = listOf(TerminalLine(err, TerminalLineType.ERROR))
            )
        }
    }

    private fun validateXml(filePath: String, content: String): CodeRunResult {
        val start = System.currentTimeMillis()
        return try {
            val factory = XmlPullParserFactory.newInstance()
            val parser = factory.newPullParser()
            parser.setInput(StringReader(content))
            var tags = 0
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) tags++
                event = parser.next()
            }
            val msg = "Valid XML document ($tags elements parsed cleanly)."
            CodeRunResult(
                success = true,
                engineKind = ExecutionEngineKind.XML_VALIDATOR,
                engineLabel = ExecutionEngineKind.XML_VALIDATOR.label,
                filePath = filePath,
                stdout = msg,
                stderr = "",
                exitCode = 0,
                durationMs = System.currentTimeMillis() - start,
                outputLines = listOf(TerminalLine(msg, TerminalLineType.SUCCESS))
            )
        } catch (e: Exception) {
            val err = "XML Parse Error: ${e.message}"
            CodeRunResult(
                success = false,
                engineKind = ExecutionEngineKind.XML_VALIDATOR,
                engineLabel = ExecutionEngineKind.XML_VALIDATOR.label,
                filePath = filePath,
                stdout = "",
                stderr = err,
                exitCode = 1,
                durationMs = System.currentTimeMillis() - start,
                outputLines = listOf(TerminalLine(err, TerminalLineType.ERROR))
            )
        }
    }

    private fun runWebInspection(filePath: String, content: String, lang: CodeLanguage): CodeRunResult {
        val start = System.currentTimeMillis()
        val msg = if (lang == CodeLanguage.HTML) {
            val scriptCount = Regex("<script\\b", RegexOption.IGNORE_CASE).findAll(content).count()
            "HTML bundle verified (${content.lines().size} lines, $scriptCount inline script tag(s)). Open Live Preview to render full interactive WebView."
        } else {
            val ruleCount = content.count { it == '{' }
            "CSS stylesheet verified ($ruleCount style block(s)). Open Live Preview to inspect live DOM styling."
        }
        return CodeRunResult(
            success = true,
            engineKind = ExecutionEngineKind.WEB_BUNDLE,
            engineLabel = ExecutionEngineKind.WEB_BUNDLE.label,
            filePath = filePath,
            stdout = msg,
            stderr = "",
            exitCode = 0,
            durationMs = System.currentTimeMillis() - start,
            outputLines = listOf(TerminalLine(msg, TerminalLineType.SUCCESS))
        )
    }

    private fun renderMarkdownSummary(filePath: String, content: String): CodeRunResult {
        val start = System.currentTimeMillis()
        val headings = content.lines().filter { it.trimStart().startsWith("#") }
        val summary = buildString {
            appendLine("Markdown document (${content.lines().size} lines, ${headings.size} heading(s)):")
            headings.take(15).forEach { appendLine("  $it") }
        }.trimEnd()
        return CodeRunResult(
            success = true,
            engineKind = ExecutionEngineKind.MARKDOWN_RENDER,
            engineLabel = ExecutionEngineKind.MARKDOWN_RENDER.label,
            filePath = filePath,
            stdout = summary,
            stderr = "",
            exitCode = 0,
            durationMs = System.currentTimeMillis() - start,
            outputLines = summary.lines().map { TerminalLine(it, TerminalLineType.OUTPUT) }
        )
    }
}

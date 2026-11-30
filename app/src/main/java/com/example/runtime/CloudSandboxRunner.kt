package com.example.runtime

import com.example.model.CodeLanguage
import com.example.model.TerminalLine
import com.example.model.TerminalLineType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Optional HTTPS Cloud Multi-Language Sandbox (Piston-compatible API) using existing OkHttp.
 * Disabled by default; users can opt in from the Run Console or Settings when internet access is available.
 */
object CloudSandboxRunner {

    const val DEFAULT_ENDPOINT = "https://emkc.org/api/v2/piston/execute"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private fun mapLanguageToPiston(language: CodeLanguage): Pair<String, String>? = when (language) {
        CodeLanguage.PYTHON -> "python" to "3.10.0"
        CodeLanguage.C -> "c" to "10.2.0"
        CodeLanguage.CPP -> "c++" to "10.2.0"
        CodeLanguage.GO -> "go" to "1.16.2"
        CodeLanguage.RUST -> "rust" to "1.68.2"
        CodeLanguage.RUBY -> "ruby" to "3.0.1"
        CodeLanguage.PHP -> "php" to "8.2.3"
        CodeLanguage.LUA -> "lua" to "5.4.4"
        CodeLanguage.DART -> "dart" to "2.19.6"
        CodeLanguage.R -> "rscript" to "4.1.1"
        CodeLanguage.PERL -> "perl" to "5.36.0"
        CodeLanguage.KOTLIN -> "kotlin" to "1.8.20"
        CodeLanguage.JAVA -> "java" to "15.0.2"
        CodeLanguage.JAVASCRIPT -> "javascript" to "18.15.0"
        CodeLanguage.TYPESCRIPT -> "typescript" to "5.0.3"
        CodeLanguage.SHELL -> "bash" to "5.2.0"
        else -> null
    }

    suspend fun execute(
        filePath: String,
        content: String,
        language: CodeLanguage,
        stdin: String = "",
        endpointUrl: String = DEFAULT_ENDPOINT
    ): CodeRunResult? = withContext(Dispatchers.IO) {
        val mapped = mapLanguageToPiston(language) ?: return@withContext null
        val url = endpointUrl.trim().ifBlank { DEFAULT_ENDPOINT }
        val start = System.currentTimeMillis()
        try {
            val fileName = filePath.substringAfterLast('/').ifBlank { "main.${language.extension}" }
            val payload = JSONObject().apply {
                put("language", mapped.first)
                put("version", mapped.second)
                put("files", JSONArray().apply {
                    put(JSONObject().apply {
                        put("name", fileName)
                        put("content", content)
                    })
                })
                put("stdin", stdin)
            }
            val request = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val err = "Cloud Sandbox HTTP ${response.code}: ${rawBody.take(240)}"
                    return@withContext CodeRunResult(
                        success = false,
                        engineKind = ExecutionEngineKind.CLOUD_SANDBOX,
                        engineLabel = "Cloud Sandbox (${language.displayName})",
                        filePath = filePath,
                        stdout = "",
                        stderr = err,
                        exitCode = 1,
                        durationMs = System.currentTimeMillis() - start,
                        outputLines = listOf(TerminalLine(err, TerminalLineType.ERROR))
                    )
                }
                val json = JSONObject(rawBody)
                val compileObj = json.optJSONObject("compile")
                val compileErr = compileObj?.optString("stderr").orEmpty()
                val compileCode = compileObj?.optInt("code", 0) ?: 0
                if (compileCode != 0 && compileErr.isNotBlank()) {
                    return@withContext CodeRunResult(
                        success = false,
                        engineKind = ExecutionEngineKind.CLOUD_SANDBOX,
                        engineLabel = "Cloud Sandbox (${language.displayName})",
                        filePath = filePath,
                        stdout = compileObj?.optString("stdout").orEmpty(),
                        stderr = compileErr,
                        exitCode = compileCode,
                        durationMs = System.currentTimeMillis() - start,
                        outputLines = compileErr.lines().map { TerminalLine(it, TerminalLineType.ERROR) }
                    )
                }
                val runObj = json.optJSONObject("run") ?: JSONObject()
                val stdout = runObj.optString("stdout", "").trimEnd('\n')
                val stderr = runObj.optString("stderr", "").trimEnd('\n')
                val exitCode = runObj.optInt("code", 0)
                val lines = buildList {
                    if (stdout.isNotBlank()) stdout.lines().forEach { add(TerminalLine(it, TerminalLineType.OUTPUT)) }
                    if (stderr.isNotBlank()) stderr.lines().forEach { add(TerminalLine(it, TerminalLineType.ERROR)) }
                    if (isEmpty()) add(TerminalLine("[Cloud execution finished: exit $exitCode]", TerminalLineType.SUCCESS))
                }
                CodeRunResult(
                    success = exitCode == 0 && stderr.isBlank(),
                    engineKind = ExecutionEngineKind.CLOUD_SANDBOX,
                    engineLabel = "Cloud Sandbox (${language.displayName})",
                    filePath = filePath,
                    stdout = stdout,
                    stderr = stderr,
                    exitCode = exitCode,
                    durationMs = System.currentTimeMillis() - start,
                    outputLines = lines
                )
            }
        } catch (e: Exception) {
            // Fall back cleanly if offline or endpoint unreachable
            null
        }
    }
}

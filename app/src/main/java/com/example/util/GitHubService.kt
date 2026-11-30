package com.example.util

import android.util.Base64
import com.example.data.local.FileEntity
import com.example.security.SecurityEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class GitHubUserProfile(
    val login: String,
    val name: String,
    val avatarUrl: String,
    val publicRepos: Int,
    val htmlUrl: String
)

data class GitHubRepoSummary(
    val fullName: String,
    val description: String,
    val language: String,
    val privateRepo: Boolean,
    val htmlUrl: String,
    val defaultBranch: String
)

object GitHubService {

    private val textExtensions = setOf(
        "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "html", "htm", "css",
        "scss", "json", "xml", "md", "txt", "yml", "yaml", "toml", "gradle", "properties",
        "sh", "sql", "gitignore", "env", "example", "c", "cpp", "h", "rs", "go"
    )

    suspend fun verifyGitHubToken(token: String): Result<GitHubUserProfile> = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        if (cleanToken.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Please enter a GitHub Personal Access Token."))
        }
        try {
            val conn = (URL("https://api.github.com/user").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("Authorization", "Bearer $cleanToken")
                setRequestProperty("User-Agent", "LereonStudio-Android")
            }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.use { s ->
                BufferedReader(InputStreamReader(s)).readText()
            }.orEmpty()

            if (status !in 200..299) {
                val msg = try {
                    JSONObject(body).optString("message").ifBlank { "HTTP $status" }
                } catch (_: Exception) {
                    "GitHub API error (HTTP $status)"
                }
                return@withContext Result.failure(IllegalStateException(msg))
            }

            val json = JSONObject(body)
            val login = json.optString("login")
            if (login.isBlank()) {
                return@withContext Result.failure(IllegalStateException("Invalid GitHub user response."))
            }
            Result.success(
                GitHubUserProfile(
                    login = login,
                    name = json.optString("name").ifBlank { login },
                    avatarUrl = json.optString("avatar_url"),
                    publicRepos = json.optInt("public_repos", 0),
                    htmlUrl = json.optString("html_url")
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchUserRepos(token: String): Result<List<GitHubRepoSummary>> = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        if (cleanToken.isBlank()) {
            return@withContext Result.success(emptyList())
        }
        try {
            val conn = (URL("https://api.github.com/user/repos?sort=updated&per_page=20").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("Authorization", "Bearer $cleanToken")
                setRequestProperty("User-Agent", "LereonStudio-Android")
            }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.use { s ->
                BufferedReader(InputStreamReader(s)).readText()
            }.orEmpty()

            if (status !in 200..299) {
                return@withContext Result.failure(IllegalStateException("Unable to load GitHub repos (HTTP $status)."))
            }

            val arr = JSONArray(body)
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        GitHubRepoSummary(
                            fullName = obj.optString("full_name"),
                            description = obj.optString("description", "").let { if (it == "null") "" else it },
                            language = obj.optString("language", "").let { if (it == "null") "Code" else it },
                            privateRepo = obj.optBoolean("private", false),
                            htmlUrl = obj.optString("html_url"),
                            defaultBranch = obj.optString("default_branch", "main")
                        )
                    )
                }
            }
            Result.success(list)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createRepository(
        token: String,
        name: String,
        description: String,
        privateRepo: Boolean
    ): Result<GitHubRepoSummary> = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        val cleanName = name.trim()
        if (cleanToken.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Link a GitHub token first in Settings -> Account."))
        }
        if (cleanName.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Repository name cannot be blank."))
        }
        try {
            val payload = JSONObject().apply {
                put("name", cleanName)
                put("description", description.trim().ifBlank { "Created in Lereon Studio" })
                put("private", privateRepo)
                put("auto_init", true)
            }
            val conn = (URL("https://api.github.com/user/repos").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("Authorization", "Bearer $cleanToken")
                setRequestProperty("User-Agent", "LereonStudio-Android")
                setRequestProperty("Content-Type", "application/json")
            }
            OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.use { BufferedReader(InputStreamReader(it)).readText() }.orEmpty()
            if (status !in 200..299) {
                val msg = try {
                    JSONObject(body).optString("message").ifBlank { "HTTP $status" }
                } catch (_: Exception) {
                    "GitHub repo creation error (HTTP $status)"
                }
                return@withContext Result.failure(IllegalStateException(msg))
            }
            val obj = JSONObject(body)
            Result.success(
                GitHubRepoSummary(
                    fullName = obj.optString("full_name"),
                    description = obj.optString("description", ""),
                    language = obj.optString("language", "Code"),
                    privateRepo = obj.optBoolean("private", privateRepo),
                    htmlUrl = obj.optString("html_url"),
                    defaultBranch = obj.optString("default_branch", "main")
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun cloneRepositoryFiles(
        token: String,
        fullName: String,
        branch: String = "main"
    ): Result<List<Pair<String, String>>> = withContext(Dispatchers.IO) {
        val cleanFull = fullName.trim().removePrefix("https://github.com/").trim('/')
        if (!cleanFull.contains('/')) {
            return@withContext Result.failure(IllegalArgumentException("Use owner/repo format (e.g. octocat/Hello-World)"))
        }
        try {
            val treeUrl = "https://api.github.com/repos/$cleanFull/git/trees/$branch?recursive=1"
            val conn = (URL(treeUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Accept", "application/vnd.github+json")
                if (token.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer ${token.trim()}")
                }
                setRequestProperty("User-Agent", "LereonStudio-Android")
            }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.use { BufferedReader(InputStreamReader(it)).readText() }.orEmpty()
            if (status !in 200..299) {
                return@withContext Result.failure(IllegalStateException("Unable to inspect repo tree (HTTP $status)."))
            }

            val treeJson = JSONObject(body)
            val treeArr = treeJson.optJSONArray("tree") ?: JSONArray()
            val candidatePaths = mutableListOf<String>()
            for (i in 0 until treeArr.length()) {
                val entry = treeArr.getJSONObject(i)
                if (entry.optString("type") != "blob") continue
                val path = entry.optString("path")
                val size = entry.optLong("size", 0L)
                if (!SecurityEngine.isSafeRelativePath(path) || size > 200_000L) continue
                val ext = path.substringAfterLast('.', "").lowercase()
                val fileName = path.substringAfterLast('/').lowercase()
                if (ext in textExtensions || fileName in setOf("readme", "license", "dockerfile", "makefile")) {
                    candidatePaths.add(path)
                }
                if (candidatePaths.size >= 50) break
            }

            val importedFiles = mutableListOf<Pair<String, String>>()
            for (path in candidatePaths) {
                val contentUrl = "https://api.github.com/repos/$cleanFull/contents/$path?ref=$branch"
                val fileConn = (URL(contentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    if (token.isNotBlank()) {
                        setRequestProperty("Authorization", "Bearer ${token.trim()}")
                    }
                    setRequestProperty("User-Agent", "LereonStudio-Android")
                }
                if (fileConn.responseCode in 200..299) {
                    val fileBody = fileConn.inputStream.use { BufferedReader(InputStreamReader(it)).readText() }
                    val fileJson = JSONObject(fileBody)
                    if (fileJson.optString("encoding") == "base64") {
                        val b64 = fileJson.optString("content").replace("\n", "")
                        val decoded = String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
                        importedFiles.add(path to decoded)
                    }
                }
            }
            if (importedFiles.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("No readable source files found in $cleanFull@$branch"))
            }
            Result.success(importedFiles)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun pushFileToRepo(
        token: String,
        fullName: String,
        branch: String,
        path: String,
        content: String,
        commitMessage: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        if (cleanToken.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Link a GitHub token in Settings -> Account to push commits."))
        }
        val cleanFull = fullName.trim().removePrefix("https://github.com/").trim('/')
        val cleanPath = path.trim().trimStart('/')
        if (!SecurityEngine.isSafeRelativePath(cleanPath)) {
            return@withContext Result.failure(SecurityException("Unsafe path: $cleanPath"))
        }
        try {
            val apiUrl = "https://api.github.com/repos/$cleanFull/contents/$cleanPath"
            var existingSha: String? = null
            val getConn = (URL("$apiUrl?ref=$branch").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("Authorization", "Bearer $cleanToken")
                setRequestProperty("User-Agent", "LereonStudio-Android")
            }
            if (getConn.responseCode in 200..299) {
                val resp = getConn.inputStream.use { BufferedReader(InputStreamReader(it)).readText() }
                existingSha = JSONObject(resp).optString("sha").takeIf { it.isNotBlank() }
            }

            val encoded = Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            val putBody = JSONObject().apply {
                put("message", commitMessage.ifBlank { "Update $cleanPath via Lereon Studio" })
                put("content", encoded)
                put("branch", branch)
                if (existingSha != null) put("sha", existingSha)
            }
            val putConn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("Authorization", "Bearer $cleanToken")
                setRequestProperty("User-Agent", "LereonStudio-Android")
                setRequestProperty("Content-Type", "application/json")
            }
            OutputStreamWriter(putConn.outputStream).use { it.write(putBody.toString()) }
            val putStatus = putConn.responseCode
            val stream = if (putStatus in 200..299) putConn.inputStream else putConn.errorStream
            val respBody = stream?.use { BufferedReader(InputStreamReader(it)).readText() }.orEmpty()
            if (putStatus !in 200..299) {
                val msg = try {
                    JSONObject(respBody).optString("message").ifBlank { "HTTP $putStatus" }
                } catch (_: Exception) {
                    "Push failed (HTTP $putStatus)"
                }
                return@withContext Result.failure(IllegalStateException(msg))
            }
            Result.success("Pushed $cleanPath to $cleanFull@$branch")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun generateReadmeContent(projectName: String, files: List<FileEntity>): String {
        val sources = files.filter { !it.isFolder }
        val languages = sources.map { it.language.displayName }.distinct().joinToString(", ").ifBlank { "Multi-language" }
        val fileTree = sources.take(30).joinToString("\n") { "- `${it.path}` (${it.language.displayName})" }
        return """
            # $projectName

            > Built with **Lereon Studio 2.0** by [LEREON Technologies](https://lereontech.netlify.app)

            ## Overview
            - **Languages**: $languages
            - **Source Files**: ${sources.size}

            ## Project Structure
            $fileTree

            ## Getting Started
            1. Open **$projectName** in Lereon Studio on Android.
            2. Run **Quality & Diagnostics** or open **Live Preview** for web targets.
            3. Sync changes to Firebase Firestore or push directly to GitHub.
        """.trimIndent() + "\n"
    }
}

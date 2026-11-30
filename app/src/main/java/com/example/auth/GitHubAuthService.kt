package com.example.auth

import com.example.BuildConfig
import com.example.data.local.UserSettings
import com.example.security.SecurityEngine
import com.example.util.GitHubService
import com.example.util.GitHubUserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class GitHubDeviceCodeChallenge(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val expiresInSeconds: Int,
    val intervalSeconds: Int
)

data class GitHubSignedInSession(
    val accessToken: String,
    val profile: GitHubUserProfile,
    val email: String
)

/**
 * Real GitHub OAuth Device Flow + Personal Access Token authentication.
 * Avoids Firebase OAuthProvider ("operation-not-allowed") and requires zero client secret.
 */
object GitHubAuthService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private fun cleanSecret(raw: String): String {
        val trimmed = raw.trim().trim('"')
        return if (
            trimmed.isBlank() ||
            trimmed.startsWith("REPLACE_WITH_", ignoreCase = true) ||
            trimmed.equals("null", ignoreCase = true)
        ) "" else trimmed
    }

    fun resolveClientId(settings: UserSettings? = null): String {
        return settings?.githubOAuthClientId?.trim()?.takeIf { it.isNotBlank() }
            ?: cleanSecret(BuildConfig.GITHUB_OAUTH_CLIENT_ID)
    }

    internal fun parseDeviceCodeResponse(rawJson: String): Result<GitHubDeviceCodeChallenge> {
        return try {
            val json = JSONObject(rawJson)
            if (json.has("error")) {
                val desc = json.optString("error_description").ifBlank { json.getString("error") }
                return Result.failure(IllegalStateException("GitHub Device Flow error: $desc"))
            }
            val deviceCode = json.optString("device_code")
            val userCode = json.optString("user_code")
            val verificationUri = json.optString("verification_uri", "https://github.com/login/device")
            if (deviceCode.isBlank() || userCode.isBlank()) {
                return Result.failure(IllegalStateException("Invalid GitHub Device Code payload."))
            }
            Result.success(
                GitHubDeviceCodeChallenge(
                    deviceCode = deviceCode,
                    userCode = userCode,
                    verificationUri = verificationUri,
                    expiresInSeconds = json.optInt("expires_in", 900),
                    intervalSeconds = json.optInt("interval", 5).coerceAtLeast(5)
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun requestDeviceCode(clientId: String): Result<GitHubDeviceCodeChallenge> =
        withContext(Dispatchers.IO) {
            val cleanClientId = clientId.trim()
            if (cleanClientId.isBlank()) {
                return@withContext Result.failure(
                    IllegalStateException(
                        "GitHub Device Flow requires a GitHub OAuth App Client ID (GITHUB_OAUTH_CLIENT_ID in Secrets or below), or sign in immediately with a Personal Access Token."
                    )
                )
            }
            try {
                val payload = JSONObject().apply {
                    put("client_id", cleanClientId)
                    put("scope", "read:user user:email repo")
                }
                val req = Request.Builder()
                    .url("https://github.com/login/device/code")
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .addHeader("Accept", "application/json")
                    .addHeader("Content-Type", "application/json")
                    .addHeader("User-Agent", "LereonStudio-Android/2.0")
                    .build()

                val resp = client.newCall(req).execute()
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        RuntimeException("GitHub Device Code failed (HTTP ${resp.code}): ${SecurityEngine.redactSecrets(body.take(180))}")
                    )
                }
                parseDeviceCodeResponse(body)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun pollForAccessToken(
        clientId: String,
        challenge: GitHubDeviceCodeChallenge
    ): Result<GitHubSignedInSession> = withContext(Dispatchers.IO) {
        val cleanClientId = clientId.trim()
        var intervalSec = challenge.intervalSeconds.coerceAtLeast(5)
        val deadlineMs = System.currentTimeMillis() + (challenge.expiresInSeconds * 1000L)

        while (System.currentTimeMillis() < deadlineMs) {
            delay(intervalSec * 1000L)
            val payload = JSONObject().apply {
                put("client_id", cleanClientId)
                put("device_code", challenge.deviceCode)
                put("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
            }
            val req = Request.Builder()
                .url("https://github.com/login/oauth/access_token")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .addHeader("Accept", "application/json")
                .addHeader("Content-Type", "application/json")
                .addHeader("User-Agent", "LereonStudio-Android/2.0")
                .build()

            try {
                val resp = client.newCall(req).execute()
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("GitHub token poll error (HTTP ${resp.code})"))
                }
                val json = JSONObject(body)
                val token = json.optString("access_token")
                if (token.isNotBlank()) {
                    return@withContext verifyTokenAndLoadSession(token)
                }
                when (val err = json.optString("error")) {
                    "authorization_pending" -> continue
                    "slow_down" -> {
                        intervalSec += 5
                        continue
                    }
                    "expired_token" -> return@withContext Result.failure(
                        IllegalStateException("GitHub Device Code expired. Request a new code to sign in.")
                    )
                    "access_denied" -> return@withContext Result.failure(
                        IllegalStateException("GitHub authorization was canceled.")
                    )
                    else -> {
                        val desc = json.optString("error_description").ifBlank { err }
                        return@withContext Result.failure(IllegalStateException("GitHub OAuth error: $desc"))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@withContext Result.failure(e)
            }
        }
        Result.failure(IllegalStateException("GitHub authorization timed out. Please try again."))
    }

    suspend fun verifyTokenAndLoadSession(token: String): Result<GitHubSignedInSession> {
        val cleanToken = token.trim()
        val profileRes = GitHubService.verifyGitHubToken(cleanToken)
        return profileRes.map { profile ->
            val primaryEmail = fetchPrimaryEmail(cleanToken)
                .ifBlank { "${profile.login}@users.noreply.github.com" }
            GitHubSignedInSession(
                accessToken = cleanToken,
                profile = profile,
                email = primaryEmail
            )
        }
    }

    private suspend fun fetchPrimaryEmail(token: String): String = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("https://api.github.com/user/emails")
                .get()
                .addHeader("Accept", "application/vnd.github+json")
                .addHeader("Authorization", "Bearer $token")
                .addHeader("User-Agent", "LereonStudio-Android/2.0")
                .build()
            val resp = client.newCall(req).execute()
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) return@withContext ""
            val arr = JSONArray(body)
            var fallbackEmail = ""
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val email = obj.optString("email")
                if (email.isBlank()) continue
                if (obj.optBoolean("primary", false) && obj.optBoolean("verified", false)) {
                    return@withContext email
                }
                if (fallbackEmail.isBlank()) fallbackEmail = email
            }
            fallbackEmail
        } catch (_: Exception) {
            ""
        }
    }
}

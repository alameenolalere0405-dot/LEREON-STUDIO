package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AiProvider
import com.example.security.SecurityEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

import org.json.JSONObject

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "lereon_settings")

data class AiProviderCredential(
    val apiKey: String = "",
    val model: String = "",
    val endpointUrl: String = ""
)

data class UserSettings(
    val autoSaveEnabled: Boolean = true,
    val autoSaveDebounceMs: Long = 800L,
    val primaryColor: Long = 0xFF00D8FF,
    val secondaryColor: Long = 0xFF7C4DFF,
    val themePreset: String = "Metallic Cobalt (Logo)",
    val themeSurfaceMode: String = "AUTO",
    val fontSizeSp: Float = 14f,
    val wordWrap: Boolean = true,
    val showLineNumbers: Boolean = true,
    val codeFoldingEnabled: Boolean = true,
    val syntaxTheme: String = "Cyberpunk",
    val customKeywordColor: Long = 0xFF00E5FF,
    val customStringColor: Long = 0xFF69F0AE,
    val customCommentColor: Long = 0xFF7986CB,
    val customNumberColor: Long = 0xFFFF8A80,
    val customFunctionColor: Long = 0xFFFFD54F,
    val aiProvider: String = AiProvider.GEMINI.name,
    val aiApiKey: String = "",
    val aiModel: String = "gemini-3.8-flash",
    val aiEndpointUrl: String = "firebase-ai-logic",
    val aiAutoApplyEnabled: Boolean = true,
    val gitAuthorName: String = "LEREON Developer",
    val cloudAutoSync: Boolean = true,
    val cloudProvider: String = "Firebase Firestore",
    val cloudEndpointUrl: String = "",
    val cloudSyncIntervalMinutes: Int = 15,
    val syncOnWifiOnly: Boolean = false,
    val lastSyncTimestamp: Long = 0L,
    val lastSyncStatusMessage: String = "Ready to sync with Firebase Firestore",
    val lastSyncedFilesCount: Int = 0,
    val lastSyncSucceeded: Boolean = true,
    val hasCompletedOnboarding: Boolean = false,
    val githubAccessToken: String = "",
    val githubUsername: String = "",
    val githubAvatarUrl: String = "",
    val lastAuthProvider: String = "google",
    val hasCompletedPermissionsPrompt: Boolean = false,
    val aiRouteMode: String = "AUTO_ROUTER",
    val aiFallbackEnabled: Boolean = true,
    val extAutoLint: Boolean = true,
    val extSecretGuard: Boolean = true,
    val extLiveConsole: Boolean = true,
    val extFormatOnSave: Boolean = false,
    val providerConfigs: Map<String, AiProviderCredential> = emptyMap(),
    val activeWorkspaceSessionUid: String = "",
    val activeWorkspaceSessionName: String = "",
    val activeWorkspaceSessionEmail: String = "",
    val activeWorkspaceSessionProvider: String = "",
    val otpVerifiedEmail: String = "",
    val otpMailerProvider: String = "RESEND",
    val resendApiKey: String = "",
    val otpFromEmail: String = "",
    val emailJsServiceId: String = "",
    val emailJsTemplateId: String = "",
    val emailJsPublicKey: String = "",
    val githubOAuthClientId: String = "",
    val cloudSandboxEnabled: Boolean = false,
    val cloudSandboxUrl: String = "https://emkc.org/api/v2/piston/execute"
) {
    val aiProviderEnum: AiProvider
        get() = AiProvider.fromNameOrDefault(aiProvider)

    fun credentialFor(provider: AiProvider): AiProviderCredential {
        val stored = providerConfigs[provider.name]
        val defaultModel = provider.recommendedModels.firstOrNull().orEmpty()
        fun sanitizeEndpoint(raw: String): String {
            val trimmed = raw.trim()
            return if (trimmed.isBlank() || (provider == AiProvider.GEMINI && trimmed == "firebase-ai-logic")) {
                provider.defaultBaseUrl
            } else {
                trimmed
            }
        }
        if (stored != null) {
            return stored.copy(
                model = stored.model.ifBlank {
                    if (provider == aiProviderEnum) aiModel.ifBlank { defaultModel } else defaultModel
                },
                endpointUrl = sanitizeEndpoint(stored.endpointUrl)
            )
        }
        return if (provider == aiProviderEnum) {
            AiProviderCredential(
                apiKey = aiApiKey,
                model = aiModel.ifBlank { defaultModel },
                endpointUrl = sanitizeEndpoint(aiEndpointUrl)
            )
        } else {
            AiProviderCredential(
                apiKey = "",
                model = defaultModel,
                endpointUrl = provider.defaultBaseUrl
            )
        }
    }

    fun hasUsableAuth(provider: AiProvider): Boolean {
        if (!provider.requiresApiKey) return true
        return credentialFor(provider).apiKey.isNotBlank()
    }
}

class SettingsDataStore(private val context: Context) {

    companion object {
        val KEY_AUTO_SAVE = booleanPreferencesKey("auto_save")
        val KEY_AUTO_SAVE_DEBOUNCE = longPreferencesKey("auto_save_debounce")
        val KEY_PRIMARY_COLOR = longPreferencesKey("primary_color")
        val KEY_SECONDARY_COLOR = longPreferencesKey("secondary_color")
        val KEY_THEME_PRESET = stringPreferencesKey("theme_preset")
        val KEY_THEME_SURFACE_MODE = stringPreferencesKey("theme_surface_mode")
        val KEY_FONT_SIZE = floatPreferencesKey("font_size")
        val KEY_WORD_WRAP = booleanPreferencesKey("word_wrap")
        val KEY_SHOW_LINE_NUMBERS = booleanPreferencesKey("show_line_numbers")
        val KEY_CODE_FOLDING = booleanPreferencesKey("code_folding")
        val KEY_SYNTAX_THEME = stringPreferencesKey("syntax_theme")
        val KEY_KW_COLOR = longPreferencesKey("custom_keyword_color")
        val KEY_STR_COLOR = longPreferencesKey("custom_string_color")
        val KEY_COMM_COLOR = longPreferencesKey("custom_comment_color")
        val KEY_NUM_COLOR = longPreferencesKey("custom_number_color")
        val KEY_FN_COLOR = longPreferencesKey("custom_function_color")
        val KEY_AI_PROVIDER = stringPreferencesKey("ai_provider")
        val KEY_AI_API_KEY = stringPreferencesKey("ai_api_key")
        val KEY_AI_MODEL = stringPreferencesKey("ai_model")
        val KEY_AI_ENDPOINT = stringPreferencesKey("ai_endpoint")
        val KEY_AI_AUTO_APPLY = booleanPreferencesKey("ai_auto_apply")
        val KEY_GIT_AUTHOR = stringPreferencesKey("git_author")
        val KEY_CLOUD_AUTO_SYNC = booleanPreferencesKey("cloud_auto_sync")
        val KEY_CLOUD_PROVIDER = stringPreferencesKey("cloud_provider")
        val KEY_CLOUD_ENDPOINT = stringPreferencesKey("cloud_endpoint")
        val KEY_CLOUD_SYNC_INTERVAL = intPreferencesKey("cloud_sync_interval")
        val KEY_SYNC_WIFI_ONLY = booleanPreferencesKey("sync_wifi_only")
        val KEY_LAST_SYNC_TIMESTAMP = longPreferencesKey("last_sync_timestamp")
        val KEY_LAST_SYNC_STATUS_MSG = stringPreferencesKey("last_sync_status_msg")
        val KEY_LAST_SYNC_FILES_COUNT = intPreferencesKey("last_sync_files_count")
        val KEY_LAST_SYNC_SUCCEEDED = booleanPreferencesKey("last_sync_succeeded")
        val KEY_HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("has_completed_onboarding")
        val KEY_GITHUB_ACCESS_TOKEN = stringPreferencesKey("github_access_token")
        val KEY_GITHUB_USERNAME = stringPreferencesKey("github_username")
        val KEY_GITHUB_AVATAR_URL = stringPreferencesKey("github_avatar_url")
        val KEY_LAST_AUTH_PROVIDER = stringPreferencesKey("last_auth_provider")
        val KEY_HAS_REQUESTED_PERMISSIONS = booleanPreferencesKey("has_requested_permissions")
        val KEY_AI_ROUTE_MODE = stringPreferencesKey("ai_route_mode")
        val KEY_AI_FALLBACK_ENABLED = booleanPreferencesKey("ai_fallback_enabled")
        val KEY_EXT_AUTO_LINT = booleanPreferencesKey("ext_auto_lint")
        val KEY_EXT_SECRET_GUARD = booleanPreferencesKey("ext_secret_guard")
        val KEY_EXT_LIVE_CONSOLE = booleanPreferencesKey("ext_live_console")
        val KEY_EXT_FORMAT_ON_SAVE = booleanPreferencesKey("ext_format_on_save")
        val KEY_PROVIDER_CONFIGS_JSON = stringPreferencesKey("provider_configs_json")
        val KEY_LOCAL_SESSION_UID = stringPreferencesKey("local_session_uid")
        val KEY_LOCAL_SESSION_NAME = stringPreferencesKey("local_session_name")
        val KEY_LOCAL_SESSION_EMAIL = stringPreferencesKey("local_session_email")
        val KEY_LOCAL_SESSION_PROVIDER = stringPreferencesKey("local_session_provider")
        val KEY_OTP_VERIFIED_EMAIL = stringPreferencesKey("otp_verified_email")
        val KEY_OTP_MAILER_PROVIDER = stringPreferencesKey("otp_mailer_provider")
        val KEY_RESEND_API_KEY = stringPreferencesKey("resend_api_key")
        val KEY_OTP_FROM_EMAIL = stringPreferencesKey("otp_from_email")
        val KEY_EMAILJS_SERVICE_ID = stringPreferencesKey("emailjs_service_id")
        val KEY_EMAILJS_TEMPLATE_ID = stringPreferencesKey("emailjs_template_id")
        val KEY_EMAILJS_PUBLIC_KEY = stringPreferencesKey("emailjs_public_key")
        val KEY_GITHUB_OAUTH_CLIENT_ID = stringPreferencesKey("github_oauth_client_id")
        val KEY_CLOUD_SANDBOX_ENABLED = booleanPreferencesKey("cloud_sandbox_enabled")
        val KEY_CLOUD_SANDBOX_URL = stringPreferencesKey("cloud_sandbox_url")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { preferences ->
        val rawProvider = preferences[KEY_AI_PROVIDER] ?: AiProvider.GEMINI.name
        val activeApiKey = SecurityEngine.decryptSecret(preferences[KEY_AI_API_KEY] ?: "")
        val activeModel = preferences[KEY_AI_MODEL] ?: "gemini-3.8-flash"
        val activeEndpoint = preferences[KEY_AI_ENDPOINT] ?: "firebase-ai-logic"
        val parsedConfigs = decodeProviderConfigs(preferences[KEY_PROVIDER_CONFIGS_JSON] ?: "")
            .toMutableMap()
        if (!parsedConfigs.containsKey(rawProvider) && (activeApiKey.isNotBlank() || activeModel.isNotBlank())) {
            parsedConfigs[rawProvider] = AiProviderCredential(
                apiKey = activeApiKey,
                model = activeModel,
                endpointUrl = activeEndpoint
            )
        }

        UserSettings(
            autoSaveEnabled = preferences[KEY_AUTO_SAVE] ?: true,
            autoSaveDebounceMs = preferences[KEY_AUTO_SAVE_DEBOUNCE] ?: 800L,
            primaryColor = preferences[KEY_PRIMARY_COLOR] ?: 0xFF00D8FF,
            secondaryColor = preferences[KEY_SECONDARY_COLOR] ?: 0xFF7C4DFF,
            themePreset = preferences[KEY_THEME_PRESET] ?: "Metallic Cobalt (Logo)",
            themeSurfaceMode = preferences[KEY_THEME_SURFACE_MODE] ?: "AUTO",
            fontSizeSp = preferences[KEY_FONT_SIZE] ?: 14f,
            wordWrap = preferences[KEY_WORD_WRAP] ?: true,
            showLineNumbers = preferences[KEY_SHOW_LINE_NUMBERS] ?: true,
            codeFoldingEnabled = preferences[KEY_CODE_FOLDING] ?: true,
            syntaxTheme = preferences[KEY_SYNTAX_THEME] ?: "Cyberpunk",
            customKeywordColor = preferences[KEY_KW_COLOR] ?: 0xFF00E5FF,
            customStringColor = preferences[KEY_STR_COLOR] ?: 0xFF69F0AE,
            customCommentColor = preferences[KEY_COMM_COLOR] ?: 0xFF7986CB,
            customNumberColor = preferences[KEY_NUM_COLOR] ?: 0xFFFF8A80,
            customFunctionColor = preferences[KEY_FN_COLOR] ?: 0xFFFFD54F,
            aiProvider = rawProvider,
            aiApiKey = activeApiKey,
            aiModel = activeModel,
            aiEndpointUrl = activeEndpoint,
            aiAutoApplyEnabled = preferences[KEY_AI_AUTO_APPLY] ?: true,
            gitAuthorName = preferences[KEY_GIT_AUTHOR] ?: "LEREON Developer",
            cloudAutoSync = preferences[KEY_CLOUD_AUTO_SYNC] ?: true,
            cloudProvider = preferences[KEY_CLOUD_PROVIDER] ?: "Firebase Firestore",
            cloudEndpointUrl = preferences[KEY_CLOUD_ENDPOINT] ?: "",
            cloudSyncIntervalMinutes = preferences[KEY_CLOUD_SYNC_INTERVAL] ?: 15,
            syncOnWifiOnly = preferences[KEY_SYNC_WIFI_ONLY] ?: false,
            lastSyncTimestamp = preferences[KEY_LAST_SYNC_TIMESTAMP] ?: 0L,
            lastSyncStatusMessage = preferences[KEY_LAST_SYNC_STATUS_MSG]
                ?: "Ready to sync with Firebase Firestore",
            lastSyncedFilesCount = preferences[KEY_LAST_SYNC_FILES_COUNT] ?: 0,
            lastSyncSucceeded = preferences[KEY_LAST_SYNC_SUCCEEDED] ?: true,
            hasCompletedOnboarding = preferences[KEY_HAS_COMPLETED_ONBOARDING] ?: false,
            githubAccessToken = SecurityEngine.decryptSecret(preferences[KEY_GITHUB_ACCESS_TOKEN] ?: ""),
            githubUsername = preferences[KEY_GITHUB_USERNAME] ?: "",
            githubAvatarUrl = preferences[KEY_GITHUB_AVATAR_URL] ?: "",
            lastAuthProvider = preferences[KEY_LAST_AUTH_PROVIDER] ?: "google",
            hasCompletedPermissionsPrompt = preferences[KEY_HAS_REQUESTED_PERMISSIONS] ?: false,
            aiRouteMode = preferences[KEY_AI_ROUTE_MODE] ?: "AUTO_ROUTER",
            aiFallbackEnabled = preferences[KEY_AI_FALLBACK_ENABLED] ?: true,
            extAutoLint = preferences[KEY_EXT_AUTO_LINT] ?: true,
            extSecretGuard = preferences[KEY_EXT_SECRET_GUARD] ?: true,
            extLiveConsole = preferences[KEY_EXT_LIVE_CONSOLE] ?: true,
            extFormatOnSave = preferences[KEY_EXT_FORMAT_ON_SAVE] ?: false,
            providerConfigs = parsedConfigs,
            activeWorkspaceSessionUid = preferences[KEY_LOCAL_SESSION_UID] ?: "",
            activeWorkspaceSessionName = preferences[KEY_LOCAL_SESSION_NAME] ?: "",
            activeWorkspaceSessionEmail = preferences[KEY_LOCAL_SESSION_EMAIL] ?: "",
            activeWorkspaceSessionProvider = preferences[KEY_LOCAL_SESSION_PROVIDER] ?: "",
            otpVerifiedEmail = preferences[KEY_OTP_VERIFIED_EMAIL] ?: "",
            otpMailerProvider = preferences[KEY_OTP_MAILER_PROVIDER] ?: "RESEND",
            resendApiKey = SecurityEngine.decryptSecret(preferences[KEY_RESEND_API_KEY] ?: ""),
            otpFromEmail = preferences[KEY_OTP_FROM_EMAIL] ?: "",
            emailJsServiceId = preferences[KEY_EMAILJS_SERVICE_ID] ?: "",
            emailJsTemplateId = preferences[KEY_EMAILJS_TEMPLATE_ID] ?: "",
            emailJsPublicKey = preferences[KEY_EMAILJS_PUBLIC_KEY] ?: "",
            githubOAuthClientId = preferences[KEY_GITHUB_OAUTH_CLIENT_ID] ?: "",
            cloudSandboxEnabled = preferences[KEY_CLOUD_SANDBOX_ENABLED] ?: false,
            cloudSandboxUrl = preferences[KEY_CLOUD_SANDBOX_URL] ?: "https://emkc.org/api/v2/piston/execute"
        )
    }

    private fun decodeProviderConfigs(rawJson: String): Map<String, AiProviderCredential> {
        if (rawJson.isBlank()) return emptyMap()
        return try {
            val root = JSONObject(rawJson)
            buildMap {
                val keys = root.keys()
                while (keys.hasNext()) {
                    val providerName = keys.next()
                    val obj = root.optJSONObject(providerName) ?: continue
                    put(
                        providerName,
                        AiProviderCredential(
                            apiKey = SecurityEngine.decryptSecret(obj.optString("apiKey", "")),
                            model = obj.optString("model", ""),
                            endpointUrl = obj.optString("endpointUrl", "")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun encodeProviderConfigs(map: Map<String, AiProviderCredential>): String {
        val root = JSONObject()
        map.forEach { (providerName, cred) ->
            root.put(
                providerName,
                JSONObject().apply {
                    put("apiKey", SecurityEngine.encryptSecret(cred.apiKey))
                    put("model", cred.model)
                    put("endpointUrl", cred.endpointUrl)
                }
            )
        }
        return root.toString()
    }

    suspend fun updateAutoSave(enabled: Boolean) {
        context.dataStore.edit { it[KEY_AUTO_SAVE] = enabled }
    }

    suspend fun updateAutoSaveDebounce(ms: Long) {
        context.dataStore.edit { it[KEY_AUTO_SAVE_DEBOUNCE] = ms }
    }

    suspend fun updateThemeColors(primary: Long, secondary: Long, preset: String) {
        context.dataStore.edit {
            it[KEY_PRIMARY_COLOR] = primary
            it[KEY_SECONDARY_COLOR] = secondary
            it[KEY_THEME_PRESET] = preset
        }
    }

    suspend fun updateThemeSettings(
        primary: Long,
        secondary: Long,
        preset: String,
        surfaceMode: String
    ) {
        context.dataStore.edit {
            it[KEY_PRIMARY_COLOR] = primary
            it[KEY_SECONDARY_COLOR] = secondary
            it[KEY_THEME_PRESET] = preset
            it[KEY_THEME_SURFACE_MODE] = surfaceMode
        }
    }

    suspend fun updateEditorPreferences(
        showLineNumbers: Boolean,
        codeFolding: Boolean,
        wordWrap: Boolean,
        fontSize: Float
    ) {
        context.dataStore.edit {
            it[KEY_SHOW_LINE_NUMBERS] = showLineNumbers
            it[KEY_CODE_FOLDING] = codeFolding
            it[KEY_WORD_WRAP] = wordWrap
            it[KEY_FONT_SIZE] = fontSize
        }
    }

    suspend fun updateSyntaxHighlighting(
        theme: String,
        kwColor: Long,
        strColor: Long,
        commColor: Long,
        numColor: Long,
        fnColor: Long
    ) {
        context.dataStore.edit {
            it[KEY_SYNTAX_THEME] = theme
            it[KEY_KW_COLOR] = kwColor
            it[KEY_STR_COLOR] = strColor
            it[KEY_COMM_COLOR] = commColor
            it[KEY_NUM_COLOR] = numColor
            it[KEY_FN_COLOR] = fnColor
        }
    }

    suspend fun updateAiConfig(
        provider: String,
        apiKey: String,
        model: String,
        endpointUrl: String
    ) {
        context.dataStore.edit { prefs ->
            val currentMap = decodeProviderConfigs(prefs[KEY_PROVIDER_CONFIGS_JSON] ?: "").toMutableMap()
            currentMap[provider] = AiProviderCredential(
                apiKey = apiKey,
                model = model,
                endpointUrl = endpointUrl
            )
            prefs[KEY_AI_PROVIDER] = provider
            prefs[KEY_AI_API_KEY] = SecurityEngine.encryptSecret(apiKey)
            prefs[KEY_AI_MODEL] = model
            prefs[KEY_AI_ENDPOINT] = endpointUrl
            prefs[KEY_PROVIDER_CONFIGS_JSON] = encodeProviderConfigs(currentMap)
        }
    }

    suspend fun saveProviderCredentialOnly(
        provider: AiProvider,
        apiKey: String,
        model: String,
        endpointUrl: String
    ) {
        context.dataStore.edit { prefs ->
            val currentMap = decodeProviderConfigs(prefs[KEY_PROVIDER_CONFIGS_JSON] ?: "").toMutableMap()
            currentMap[provider.name] = AiProviderCredential(
                apiKey = apiKey,
                model = model,
                endpointUrl = endpointUrl
            )
            prefs[KEY_PROVIDER_CONFIGS_JSON] = encodeProviderConfigs(currentMap)
            if (prefs[KEY_AI_PROVIDER] == provider.name) {
                prefs[KEY_AI_API_KEY] = SecurityEngine.encryptSecret(apiKey)
                prefs[KEY_AI_MODEL] = model
                prefs[KEY_AI_ENDPOINT] = endpointUrl
            }
        }
    }

    suspend fun updateAiAutoApply(enabled: Boolean) {
        context.dataStore.edit {
            it[KEY_AI_AUTO_APPLY] = enabled
        }
    }

    suspend fun updateGitAuthor(author: String) {
        context.dataStore.edit {
            it[KEY_GIT_AUTHOR] = author
        }
    }

    suspend fun updateCloudSyncPreferences(
        autoSync: Boolean,
        provider: String,
        endpoint: String,
        intervalMinutes: Int,
        wifiOnly: Boolean
    ) {
        context.dataStore.edit {
            it[KEY_CLOUD_AUTO_SYNC] = autoSync
            it[KEY_CLOUD_PROVIDER] = provider
            it[KEY_CLOUD_ENDPOINT] = endpoint
            it[KEY_CLOUD_SYNC_INTERVAL] = intervalMinutes
            it[KEY_SYNC_WIFI_ONLY] = wifiOnly
        }
    }

    suspend fun updateSyncState(
        timestamp: Long,
        statusMessage: String,
        syncedFilesCount: Int,
        succeeded: Boolean
    ) {
        context.dataStore.edit {
            it[KEY_LAST_SYNC_TIMESTAMP] = timestamp
            it[KEY_LAST_SYNC_STATUS_MSG] = statusMessage
            it[KEY_LAST_SYNC_FILES_COUNT] = syncedFilesCount
            it[KEY_LAST_SYNC_SUCCEEDED] = succeeded
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit {
            it[KEY_HAS_COMPLETED_ONBOARDING] = completed
        }
    }

    suspend fun updateGitHubAccount(
        token: String,
        username: String,
        avatarUrl: String
    ) {
        context.dataStore.edit {
            it[KEY_GITHUB_ACCESS_TOKEN] = SecurityEngine.encryptSecret(token)
            it[KEY_GITHUB_USERNAME] = username
            it[KEY_GITHUB_AVATAR_URL] = avatarUrl
        }
    }

    suspend fun clearGitHubAccount() {
        context.dataStore.edit {
            it[KEY_GITHUB_ACCESS_TOKEN] = ""
            it[KEY_GITHUB_USERNAME] = ""
            it[KEY_GITHUB_AVATAR_URL] = ""
        }
    }

    suspend fun saveWorkspaceSession(
        uid: String,
        displayName: String,
        email: String,
        provider: String
    ) {
        context.dataStore.edit {
            it[KEY_LOCAL_SESSION_UID] = uid
            it[KEY_LOCAL_SESSION_NAME] = displayName
            it[KEY_LOCAL_SESSION_EMAIL] = email
            it[KEY_LOCAL_SESSION_PROVIDER] = provider
            it[KEY_LAST_AUTH_PROVIDER] = provider
        }
    }

    suspend fun clearWorkspaceSession() {
        context.dataStore.edit {
            it[KEY_LOCAL_SESSION_UID] = ""
            it[KEY_LOCAL_SESSION_NAME] = ""
            it[KEY_LOCAL_SESSION_EMAIL] = ""
            it[KEY_LOCAL_SESSION_PROVIDER] = ""
        }
    }

    suspend fun markEmailOtpVerified(email: String) {
        context.dataStore.edit {
            it[KEY_OTP_VERIFIED_EMAIL] = email.trim().lowercase()
        }
    }

    suspend fun updateOtpMailerConfig(
        mailerProvider: String,
        resendApiKey: String,
        fromEmail: String,
        emailJsServiceId: String,
        emailJsTemplateId: String,
        emailJsPublicKey: String,
        githubOAuthClientId: String
    ) {
        context.dataStore.edit {
            it[KEY_OTP_MAILER_PROVIDER] = mailerProvider
            it[KEY_RESEND_API_KEY] = SecurityEngine.encryptSecret(resendApiKey)
            it[KEY_OTP_FROM_EMAIL] = fromEmail.trim()
            it[KEY_EMAILJS_SERVICE_ID] = emailJsServiceId.trim()
            it[KEY_EMAILJS_TEMPLATE_ID] = emailJsTemplateId.trim()
            it[KEY_EMAILJS_PUBLIC_KEY] = emailJsPublicKey.trim()
            it[KEY_GITHUB_OAUTH_CLIENT_ID] = githubOAuthClientId.trim()
        }
    }

    suspend fun updateLastAuthProvider(provider: String) {
        context.dataStore.edit {
            it[KEY_LAST_AUTH_PROVIDER] = provider
        }
    }

    suspend fun setPermissionsPromptCompleted(completed: Boolean) {
        context.dataStore.edit {
            it[KEY_HAS_REQUESTED_PERMISSIONS] = completed
        }
    }

    suspend fun updateAiRoutingPreferences(routeMode: String, fallbackEnabled: Boolean) {
        context.dataStore.edit {
            it[KEY_AI_ROUTE_MODE] = routeMode
            it[KEY_AI_FALLBACK_ENABLED] = fallbackEnabled
        }
    }

    suspend fun updateExtensionToggles(
        autoLint: Boolean,
        secretGuard: Boolean,
        liveConsole: Boolean,
        formatOnSave: Boolean
    ) {
        context.dataStore.edit {
            it[KEY_EXT_AUTO_LINT] = autoLint
            it[KEY_EXT_SECRET_GUARD] = secretGuard
            it[KEY_EXT_LIVE_CONSOLE] = liveConsole
            it[KEY_EXT_FORMAT_ON_SAVE] = formatOnSave
        }
    }

    suspend fun updateCloudSandbox(enabled: Boolean, endpointUrl: String) {
        context.dataStore.edit {
            it[KEY_CLOUD_SANDBOX_ENABLED] = enabled
            it[KEY_CLOUD_SANDBOX_URL] = endpointUrl.trim().ifBlank { "https://emkc.org/api/v2/piston/execute" }
        }
    }
}


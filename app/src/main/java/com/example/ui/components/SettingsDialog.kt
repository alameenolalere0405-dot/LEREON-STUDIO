package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import com.example.ui.theme.LereonIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.ai.AiConnectionTestResult
import com.example.ai.AiRouteMode
import com.example.auth.EmailOtpService
import com.example.auth.OtpChallengeSummary
import com.example.auth.OtpPurpose
import com.example.auth.OtpVerifyResult
import com.example.data.local.UserSettings
import com.example.model.AiProvider
import com.example.ui.theme.LereonThemeEngine
import com.example.ui.theme.ThemeSurfaceMode
import com.example.util.ExternalLinks

enum class SettingsSection(val label: String) {
    AI_MODELS("AI Models"),
    ACCOUNT("Account & GitHub"),
    CLOUD_SYNC("Cloud Sync"),
    THEME("Theme & Palettes"),
    SYNTAX("Syntax Colors"),
    EDITOR("Editor"),
    ABOUT("About")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(
    settings: UserSettings,
    onDismiss: () -> Unit,
    onUpdateThemeColors: (Long, Long, String) -> Unit,
    onUpdateThemeSettings: (Long, Long, String, String) -> Unit = { prim, sec, preset, _ ->
        onUpdateThemeColors(prim, sec, preset)
    },
    onUpdateAutoSave: (Boolean) -> Unit,
    onUpdateAutoSaveDebounce: (Long) -> Unit,
    onUpdateEditorPreferences: (Boolean, Boolean, Boolean, Float) -> Unit,
    onUpdateAiConfig: (String, String, String, String) -> Unit,
    onSaveProviderCredentialOnly: (AiProvider, String, String, String) -> Unit = { _, _, _, _ -> },
    onUpdateSyntaxHighlighting: (String, Long, Long, Long, Long, Long) -> Unit = { _, _, _, _, _, _ -> },
    onUpdateCloudSync: (Boolean, String, String, Int, Boolean) -> Unit = { _, _, _, _, _ -> },
    onTriggerManualSync: () -> Unit = {},
    onPullFromCloud: () -> Unit = {},
    syncStatus: com.example.util.SyncStatus? = null,
    signedInName: String = "",
    signedInEmail: String = "",
    signedInPhotoUrl: String = "",
    isEmailVerified: Boolean = true,
    authProvider: String = "google",
    isFirebaseBacked: Boolean = true,
    profileSyncError: String? = null,
    isAdmin: Boolean = false,
    githubRepos: List<com.example.util.GitHubRepoSummary> = emptyList(),
    isLinkingGitHub: Boolean = false,
    githubStatusMessage: String? = null,
    initialSection: SettingsSection = SettingsSection.AI_MODELS,
    onLinkGitHubToken: (String) -> Unit = {},
    onDisconnectGitHub: () -> Unit = {},
    onRefreshGitHubRepos: () -> Unit = {},
    onSendPasswordReset: (String) -> Unit = {},
    onSendVerificationEmail: ((String) -> Unit) -> Unit = {},
    signedInOtpChallenge: OtpChallengeSummary? = null,
    signedInOtpVerifiedForReset: Boolean = false,
    onVerifySignedInOtp: (String, OtpPurpose, String, (OtpVerifyResult) -> Unit) -> Unit = { _, _, _, _ -> },
    onUpdateSignedInPassword: (String, (Result<String>) -> Unit) -> Unit = { _, _ -> },
    onSaveOtpMailerConfig: (String, String, String, String, String, String, String) -> Unit = { _, _, _, _, _, _, _ -> },
    onDeleteAccount: ((Result<Unit>) -> Unit) -> Unit = {},
    onOpenLegalPolicy: (LegalPolicyTab) -> Unit = {},
    onOpenSetupGuide: () -> Unit = {},
    onOpenSupport: () -> Unit = {},
    onOpenAdminBackend: () -> Unit = {},
    onOpenPermissionsPrompt: () -> Unit = {},
    onSignOut: () -> Unit = {},
    onUpdateAiRouting: (String, Boolean) -> Unit = { _, _ -> },
    onTestAiConnection: (AiProvider, String, String, String) -> Unit = { _, _, _, _ -> },
    aiTestResult: AiConnectionTestResult? = null,
    isTestingAiConnection: Boolean = false
) {
    val context = LocalContext.current
    var currentSection by remember(initialSection) { mutableStateOf(initialSection) }
    var githubTokenInput by remember(settings.githubAccessToken) { mutableStateOf(settings.githubAccessToken) }
    var isGithubTokenVisible by remember { mutableStateOf(false) }
    var resetMessageLocal by remember { mutableStateOf<String?>(null) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var isDeletingAccount by remember { mutableStateOf(false) }
    var deleteAccountError by remember { mutableStateOf<String?>(null) }

    // Cloud Sync state
    var cloudAutoSync by remember { mutableStateOf(settings.cloudAutoSync) }
    var selectedCloudProvider by remember { mutableStateOf(settings.cloudProvider) }
    var cloudEndpointInput by remember { mutableStateOf(settings.cloudEndpointUrl) }
    var cloudSyncInterval by remember { mutableStateOf(settings.cloudSyncIntervalMinutes) }
    var syncOnWifiOnly by remember { mutableStateOf(settings.syncOnWifiOnly) }

    // Theme state
    var selectedPreset by remember(settings.themePreset) { mutableStateOf(settings.themePreset) }
    var primaryColorVal by remember(settings.primaryColor) { mutableStateOf(settings.primaryColor) }
    var secondaryColorVal by remember(settings.secondaryColor) { mutableStateOf(settings.secondaryColor) }
    var selectedSurfaceMode by remember(settings.themeSurfaceMode) {
        mutableStateOf(ThemeSurfaceMode.fromRaw(settings.themeSurfaceMode))
    }
    var customPrimaryHex by remember(settings.primaryColor) {
        mutableStateOf(LereonThemeEngine.formatHexRgb(settings.primaryColor))
    }
    var customSecondaryHex by remember(settings.secondaryColor) {
        mutableStateOf(LereonThemeEngine.formatHexRgb(settings.secondaryColor))
    }
    var hexValidationError by remember { mutableStateOf<String?>(null) }

    // Syntax colors state
    var syntaxTheme by remember { mutableStateOf(settings.syntaxTheme) }
    var kwColor by remember { mutableStateOf(settings.customKeywordColor) }
    var strColor by remember { mutableStateOf(settings.customStringColor) }
    var commColor by remember { mutableStateOf(settings.customCommentColor) }
    var numColor by remember { mutableStateOf(settings.customNumberColor) }
    var fnColor by remember { mutableStateOf(settings.customFunctionColor) }

    // Editor state
    var autoSaveEnabled by remember { mutableStateOf(settings.autoSaveEnabled) }
    var debounceMs by remember { mutableStateOf(settings.autoSaveDebounceMs) }
    var showLineNumbers by remember { mutableStateOf(settings.showLineNumbers) }
    var codeFolding by remember { mutableStateOf(settings.codeFoldingEnabled) }
    var wordWrap by remember { mutableStateOf(settings.wordWrap) }
    var fontSize by remember { mutableStateOf(settings.fontSizeSp) }

    // AI state
    var selectedProvider by remember { mutableStateOf(settings.aiProviderEnum) }
    val initialCred = remember(settings) { settings.credentialFor(settings.aiProviderEnum) }
    var apiKeyInput by remember { mutableStateOf(initialCred.apiKey) }
    var isApiKeyVisible by remember { mutableStateOf(false) }
    var modelInput by remember { mutableStateOf(initialCred.model) }
    var endpointInput by remember { mutableStateOf(initialCred.endpointUrl) }
    var keySavedFeedback by remember { mutableStateOf<String?>(null) }

    val presetPalettes = listOf(
        Triple("Metallic Cobalt (Logo)", 0xFF00D8FF, 0xFF7C4DFF),
        Triple("Brushed Titanium", 0xFFCFD8DC, 0xFF00E5FF),
        Triple("Obsidian Chrome", 0xFFE0E7FF, 0xFF2979FF),
        Triple("Cyberpunk Dark", 0xFF00E5FF, 0xFFFF7043),
        Triple("Sakura Blossom (Pink & White)", 0xFFFF69B4, 0xFFFFFFFF),
        Triple("Strawberry Milk (Pastel Pink)", 0xFFFF80AB, 0xFFFFF0F5),
        Triple("Rose Gold & Champagne", 0xFFF06292, 0xFFFFE0B2),
        Triple("Lavender Blossom", 0xFFBA68C8, 0xFFF3E5F5),
        Triple("Clean Pearl White (Light)", 0xFFE0E0E0, 0xFFFF4081),
        Triple("Mint & Cotton Candy", 0xFF26A69A, 0xFFFF80AB),
        Triple("Peach & Sunset Coral", 0xFFFF7043, 0xFFFFE082),
        Triple("Sky Blue & Cloud White", 0xFF00B0FF, 0xFFFFFFFF),
        Triple("AMOLED True Black", 0xFF00E5FF, 0xFFFF7043),
        Triple("VS Code Dark", 0xFF007ACC, 0xFF4EC9B0),
        Triple("Dracula", 0xFFBD93F9, 0xFFFF79C6),
        Triple("Monokai Pro", 0xFFA6E22E, 0xFFFD971F),
        Triple("Nordic Frost", 0xFF88C0D0, 0xFF81A1C1)
    )

    val syntaxPresets = listOf(
        "Cyberpunk" to listOf(0xFF00E5FF, 0xFF69F0AE, 0xFF7986CB, 0xFFFF8A80, 0xFFFFD54F),
        "Sakura Pink" to listOf(0xFFFF69B4, 0xFFFFF0F5, 0xFFBA68C8, 0xFFFF4081, 0xFFFF80AB),
        "Dracula" to listOf(0xFFFF79C6, 0xFFF1FA8C, 0xFF6272A4, 0xFFBD93F9, 0xFF50FA7B),
        "Monokai" to listOf(0xFFFF6188, 0xFFA9DC76, 0xFF727072, 0xFFAB9DF2, 0xFF78DCE8),
        "VS Code" to listOf(0xFF569CD6, 0xFFCE9178, 0xFF6A9955, 0xFFB5CEA8, 0xFFDCDCAA),
        "Nordic" to listOf(0xFF81A1C1, 0xFFA3BE8C, 0xFF4C566A, 0xFFB48EAD, 0xFF88C0D0)
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.92f),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Header
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Lereon Studio Settings",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp).testTag("close_settings_btn")) {
                            Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Section Tabs
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SettingsSection.entries.forEach { section ->
                            val isSelected = currentSection == section
                            Surface(
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .clickable { currentSection = section }
                                    .testTag("settings_tab_${section.name.lowercase()}")
                            ) {
                                Text(
                                    text = section.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }

                // Section Content
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    when (currentSection) {
                        SettingsSection.AI_MODELS -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                            ) {
                                Text(
                                    text = "Select AI Provider",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(8.dp))

                                // Provider Chips (14 Active AI Providers)
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(AiProvider.entries) { prov ->
                                        val isChosen = selectedProvider == prov
                                        val hasAuth = settings.hasUsableAuth(prov)
                                        Surface(
                                            color = if (isChosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                            shape = RoundedCornerShape(8.dp),
                                            border = if (hasAuth && !isChosen) BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.65f)) else null,
                                            modifier = Modifier
                                                .clickable {
                                                    selectedProvider = prov
                                                    val cred = settings.credentialFor(prov)
                                                    apiKeyInput = cred.apiKey
                                                    endpointInput = cred.endpointUrl
                                                    modelInput = cred.model
                                                    keySavedFeedback = null
                                                }
                                                .testTag("settings_ai_provider_${prov.name.lowercase()}")
                                        ) {
                                            Text(
                                                text = if (hasAuth && prov.requiresApiKey) "${prov.displayName} ✓" else prov.displayName,
                                                fontSize = 11.sp,
                                                fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isChosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = selectedProvider.description,
                                        style = TextStyle(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant),
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                // API Key Field
                                Text(
                                    text = if (!selectedProvider.requiresApiKey) {
                                        "${selectedProvider.displayName} (No API Key Needed)"
                                    } else {
                                        "API Key (${selectedProvider.displayName})"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                if (selectedProvider == AiProvider.OLLAMA) {
                                    Text(
                                        text = "Ollama runs locally with zero API keys required.",
                                        style = TextStyle(fontSize = 11.sp, color = Color(0xFF69F0AE))
                                    )
                                } else if (selectedProvider.apiKeyHelpUrl.isNotBlank()) {
                                    Text(
                                        text = "Get an API key at ${selectedProvider.apiKeyHelpUrl} (stored encrypted per provider for Arena & routing).",
                                        style = TextStyle(fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                    )
                                }

                                if (selectedProvider.requiresApiKey) {
                                    Spacer(modifier = Modifier.height(6.dp))

                                    OutlinedTextField(
                                        value = apiKeyInput,
                                        onValueChange = { apiKeyInput = it },
                                        singleLine = true,
                                        visualTransformation = if (isApiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                        trailingIcon = {
                                            IconButton(onClick = { isApiKeyVisible = !isApiKeyVisible }) {
                                                Icon(
                                                    imageVector = if (isApiKeyVisible) LereonIcons.VisibilityOff else LereonIcons.Visibility,
                                                    contentDescription = "Toggle API key visibility",
                                                    tint = Color.Gray
                                                )
                                            }
                                        },
                                        placeholder = { Text("Paste your ${selectedProvider.displayName} API key...") },
                                        modifier = Modifier.fillMaxWidth().testTag("ai_api_key_input")
                                    )
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                // Model Name Field with Active Recommended Chips
                                Text(
                                    text = "Model ID / Name",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )

                                Spacer(modifier = Modifier.height(6.dp))

                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(selectedProvider.recommendedModels) { recModel ->
                                        Surface(
                                            color = if (modelInput == recModel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.clickable { modelInput = recModel }
                                        ) {
                                            Text(
                                                text = recModel.substringAfterLast('/'),
                                                fontSize = 11.sp,
                                                fontWeight = if (modelInput == recModel) FontWeight.Bold else FontWeight.Normal,
                                                color = if (modelInput == recModel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                OutlinedTextField(
                                    value = modelInput,
                                    onValueChange = { modelInput = it },
                                    singleLine = true,
                                    placeholder = {
                                        Text("e.g. ${selectedProvider.recommendedModels.firstOrNull().orEmpty()}")
                                    },
                                    modifier = Modifier.fillMaxWidth().testTag("ai_model_input")
                                )

                                Spacer(modifier = Modifier.height(14.dp))

                                // Endpoint URL
                                Text(
                                    text = "Base API URL",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                OutlinedTextField(
                                    value = endpointInput,
                                    onValueChange = { endpointInput = it },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("ai_endpoint_input")
                                )

                                Spacer(modifier = Modifier.height(14.dp))

                                // Routing Mode & Automatic Fallback
                                var routeModeState by remember(settings.aiRouteMode) {
                                    mutableStateOf(AiRouteMode.fromString(settings.aiRouteMode))
                                }
                                var fallbackState by remember(settings.aiFallbackEnabled) {
                                    mutableStateOf(settings.aiFallbackEnabled)
                                }

                                Text(
                                    text = "Intelligent Model Routing",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(AiRouteMode.entries) { mode ->
                                        val isModeSelected = routeModeState == mode
                                        FilterChip(
                                            selected = isModeSelected,
                                            onClick = {
                                                routeModeState = mode
                                                onUpdateAiRouting(mode.name, fallbackState)
                                            },
                                            label = { Text(mode.displayName, fontSize = 11.sp) }
                                        )
                                    }
                                }
                                Text(
                                    text = routeModeState.description,
                                    style = TextStyle(fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Auto-Fallback to Gemini", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                        Text("Automatically retry with your configured Gemini API key if another provider fails", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = fallbackState,
                                        onCheckedChange = {
                                            fallbackState = it
                                            onUpdateAiRouting(routeModeState.name, it)
                                        }
                                    )
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            onTestAiConnection(
                                                selectedProvider,
                                                apiKeyInput.trim(),
                                                modelInput.trim(),
                                                endpointInput.trim()
                                            )
                                        },
                                        enabled = !isTestingAiConnection,
                                        modifier = Modifier.weight(1f).testTag("test_ai_connection_btn")
                                    ) {
                                        Text(if (isTestingAiConnection) "Testing..." else "Test", fontSize = 12.sp)
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            onSaveProviderCredentialOnly(
                                                selectedProvider,
                                                apiKeyInput.trim(),
                                                modelInput.trim(),
                                                endpointInput.trim()
                                            )
                                            keySavedFeedback = "Saved ${selectedProvider.displayName} key for Arena & Multi-AI."
                                        },
                                        modifier = Modifier.weight(1f).testTag("save_ai_key_only_btn")
                                    ) {
                                        Text("Save Key", fontSize = 12.sp)
                                    }

                                    Button(
                                        onClick = {
                                            onUpdateAiConfig(
                                                selectedProvider.name,
                                                apiKeyInput.trim(),
                                                modelInput.trim(),
                                                endpointInput.trim()
                                            )
                                            keySavedFeedback = "${selectedProvider.displayName} set as primary active AI."
                                        },
                                        modifier = Modifier.weight(1.2f).testTag("save_ai_config_btn")
                                    ) {
                                        Text("Set Active", fontSize = 12.sp)
                                    }
                                }

                                keySavedFeedback?.let { msg ->
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(msg, fontSize = 11.sp, color = Color(0xFF69F0AE))
                                }

                                aiTestResult?.let { test ->
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Surface(
                                        color = if (test.isReachable) Color(0xFF132A1F) else Color(0xFF3E1818),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "${if (test.isReachable) "PASS" else "FAIL"} • ${test.detail}",
                                            fontSize = 11.sp,
                                            color = if (test.isReachable) Color(0xFF69F0AE) else Color(0xFFFF8A80),
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }
                            }
                        }

                        SettingsSection.ACCOUNT -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                                                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), CircleShape)
                                            ) {
                                                val initial = signedInName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "L"
                                                Text(
                                                    text = initial,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontSize = 17.sp
                                                )
                                                if (signedInPhotoUrl.isNotBlank()) {
                                                    AsyncImage(
                                                        model = signedInPhotoUrl,
                                                        contentDescription = "User avatar",
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                                                    )
                                                }
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = signedInName.ifBlank { "Lereon Developer" },
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 15.sp,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = signedInEmail.ifBlank { "Signed-in Account" },
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            Surface(
                                                color = if (isAdmin) Color(0xFF4A148C) else Color(0xFF263238),
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = "${authProvider.uppercase()} • ${if (isAdmin) "ADMIN" else "DEV"}",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }

                                        if (!profileSyncError.isNullOrBlank()) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = profileSyncError,
                                                    color = MaterialTheme.colorScheme.error,
                                                    fontSize = 11.sp,
                                                    modifier = Modifier.padding(10.dp)
                                                )
                                            }
                                        }

                                        Text(
                                            text = if (isFirebaseBacked) {
                                                "Your profile login metadata & synced files are automatically stored in Firestore (/users/{uid})."
                                            } else {
                                                "Signed in with ${authProvider.uppercase()} session. Projects stay cached locally in Room & auto-save to device."
                                            },
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )

                                        var otpInputAccount by remember { mutableStateOf("") }
                                        var newPasswordInput by remember { mutableStateOf("") }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (signedInEmail.isNotBlank() && isFirebaseBacked) {
                                                OutlinedButton(
                                                    onClick = {
                                                        onSendPasswordReset(signedInEmail)
                                                        resetMessageLocal = "Sending branded Lereon Studio 6-digit OTP to $signedInEmail..."
                                                    },
                                                    modifier = Modifier.weight(1f).testTag("settings_reset_pw_btn")
                                                ) {
                                                    Icon(LereonIcons.LockReset, contentDescription = null, modifier = Modifier.size(15.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("OTP Reset", fontSize = 11.sp)
                                                }
                                            }
                                            OutlinedButton(
                                                onClick = onSignOut,
                                                modifier = Modifier.weight(1f).testTag("account_sign_out_btn")
                                            ) {
                                                Text("Sign Out", fontSize = 11.sp)
                                            }
                                        }

                                        if (!isEmailVerified && authProvider == "email") {
                                            OutlinedButton(
                                                onClick = {
                                                    onSendVerificationEmail { msg -> resetMessageLocal = msg }
                                                },
                                                modifier = Modifier.fillMaxWidth().testTag("settings_verify_email_btn")
                                            ) {
                                                Text("Send 6-Digit Email Verification OTP", fontSize = 11.sp, color = Color(0xFFFFD54F))
                                            }
                                        }

                                        if (signedInOtpChallenge != null) {
                                            OutlinedTextField(
                                                value = otpInputAccount,
                                                onValueChange = { otpInputAccount = it.filter { ch -> ch.isDigit() }.take(6) },
                                                label = { Text("Enter 6-Digit Lereon OTP") },
                                                placeholder = { Text("123456") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth().testTag("settings_otp_code_input")
                                            )
                                            Button(
                                                enabled = otpInputAccount.length == 6,
                                                onClick = {
                                                    onVerifySignedInOtp(
                                                        signedInOtpChallenge.email,
                                                        signedInOtpChallenge.purpose,
                                                        otpInputAccount
                                                    ) { res ->
                                                        resetMessageLocal = when (res) {
                                                            is OtpVerifyResult.Verified -> "6-digit OTP verified for ${res.email}!"
                                                            is OtpVerifyResult.Failed -> res.reason
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.fillMaxWidth().testTag("settings_verify_otp_btn")
                                            ) {
                                                Text("Verify 6-Digit Code")
                                            }
                                        }

                                        if (signedInOtpVerifiedForReset && isFirebaseBacked) {
                                            OutlinedTextField(
                                                value = newPasswordInput,
                                                onValueChange = { newPasswordInput = it },
                                                label = { Text("New Account Password (min 6 chars)") },
                                                singleLine = true,
                                                visualTransformation = PasswordVisualTransformation(),
                                                modifier = Modifier.fillMaxWidth().testTag("settings_new_password_input")
                                            )
                                            Button(
                                                enabled = newPasswordInput.length >= 6,
                                                onClick = {
                                                    onUpdateSignedInPassword(newPasswordInput) { res ->
                                                        resetMessageLocal = res.getOrElse { it.localizedMessage ?: "Failed to update password." }
                                                        if (res.isSuccess) newPasswordInput = ""
                                                    }
                                                },
                                                modifier = Modifier.fillMaxWidth().testTag("settings_update_password_btn")
                                            ) {
                                                Text("Update Password")
                                            }
                                        }

                                        if (!resetMessageLocal.isNullOrBlank()) {
                                            Text(resetMessageLocal!!, fontSize = 11.sp, color = Color(0xFF69F0AE))
                                        }
                                    }
                                }

                                // Branded Lereon OTP Mailer & GitHub OAuth Client Config Card
                                var mailerProviderCfg by remember(settings) {
                                    mutableStateOf(EmailOtpService.resolveMailerConfig(settings).preferredProvider)
                                }
                                var resendKeyCfg by remember(settings.resendApiKey) { mutableStateOf(settings.resendApiKey) }
                                var otpFromCfg by remember(settings.otpFromEmail) { mutableStateOf(settings.otpFromEmail) }
                                var ejServiceCfg by remember(settings.emailJsServiceId) { mutableStateOf(settings.emailJsServiceId) }
                                var ejTplCfg by remember(settings.emailJsTemplateId) { mutableStateOf(settings.emailJsTemplateId) }
                                var ejPubCfg by remember(settings.emailJsPublicKey) { mutableStateOf(settings.emailJsPublicKey) }
                                var ghClientIdCfg by remember(settings.githubOAuthClientId) { mutableStateOf(settings.githubOAuthClientId) }
                                var mailerSavedMsg by remember { mutableStateOf<String?>(null) }

                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text("Lereon Branded OTP & GitHub OAuth Config", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
                                        Text(
                                            text = "Configure Resend or EmailJS for Lereon Studio 6-digit OTP emails, plus your optional GitHub OAuth App Client ID for Device Flow.",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            FilterChip(
                                                selected = mailerProviderCfg == "RESEND",
                                                onClick = { mailerProviderCfg = "RESEND" },
                                                label = { Text("Resend API", fontSize = 11.sp) }
                                            )
                                            FilterChip(
                                                selected = mailerProviderCfg == "EMAILJS",
                                                onClick = { mailerProviderCfg = "EMAILJS" },
                                                label = { Text("EmailJS", fontSize = 11.sp) }
                                            )
                                        }
                                        if (mailerProviderCfg == "RESEND") {
                                            OutlinedTextField(
                                                value = resendKeyCfg,
                                                onValueChange = { resendKeyCfg = it },
                                                label = { Text("Resend API Key") },
                                                singleLine = true,
                                                visualTransformation = PasswordVisualTransformation(),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            OutlinedTextField(
                                                value = otpFromCfg,
                                                onValueChange = { otpFromCfg = it },
                                                label = { Text("Sender From Email (Resend only, optional)") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        } else {
                                            OutlinedTextField(
                                                value = ejServiceCfg,
                                                onValueChange = { ejServiceCfg = it },
                                                label = { Text("EmailJS Service ID") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            OutlinedTextField(
                                                value = ejTplCfg,
                                                onValueChange = { ejTplCfg = it },
                                                label = { Text("EmailJS Template ID") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            OutlinedTextField(
                                                value = ejPubCfg,
                                                onValueChange = { ejPubCfg = it },
                                                label = { Text("EmailJS Public Key") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        OutlinedTextField(
                                            value = ghClientIdCfg,
                                            onValueChange = { ghClientIdCfg = it },
                                            label = { Text("GitHub OAuth Client ID (Device Flow)") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        mailerSavedMsg?.let { Text(it, fontSize = 11.sp, color = Color(0xFF10B981)) }
                                        OutlinedButton(
                                            onClick = {
                                                onSaveOtpMailerConfig(
                                                    mailerProviderCfg,
                                                    resendKeyCfg,
                                                    otpFromCfg,
                                                    ejServiceCfg,
                                                    ejTplCfg,
                                                    ejPubCfg,
                                                    ghClientIdCfg
                                                )
                                                mailerSavedMsg = "OTP Mailer & GitHub OAuth configuration saved."
                                            },
                                            modifier = Modifier.fillMaxWidth().testTag("settings_save_otp_mailer_btn")
                                        ) {
                                            Text("Save OTP & OAuth Config", fontSize = 11.sp)
                                        }
                                    }
                                }

                                // GitHub Integration Card
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                GitHubLogoIcon(size = 18.dp, tint = MaterialTheme.colorScheme.onSurface)
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("GitHub Account & Repos", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
                                            }
                                            if (settings.githubUsername.isNotBlank()) {
                                                Surface(color = Color(0xFF1B5E20), shape = RoundedCornerShape(8.dp)) {
                                                    Text(
                                                        text = "@${settings.githubUsername}",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                        }

                                        Text(
                                            text = "Paste a GitHub Personal Access Token (repo + read:user) to link @username to your cloud profile and browse your repositories directly.",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )

                                        OutlinedTextField(
                                            value = githubTokenInput,
                                            onValueChange = { githubTokenInput = it },
                                            singleLine = true,
                                            visualTransformation = if (isGithubTokenVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                            trailingIcon = {
                                                IconButton(onClick = { isGithubTokenVisible = !isGithubTokenVisible }) {
                                                    Icon(
                                                        imageVector = if (isGithubTokenVisible) LereonIcons.VisibilityOff else LereonIcons.Visibility,
                                                        contentDescription = "Toggle GitHub token visibility"
                                                    )
                                                }
                                            },
                                            placeholder = { Text("ghp_xxxxxxxxxxxxxxxxxxxx") },
                                            modifier = Modifier.fillMaxWidth().testTag("github_pat_input")
                                        )

                                        if (!githubStatusMessage.isNullOrBlank()) {
                                            Text(githubStatusMessage, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(
                                                onClick = { onLinkGitHubToken(githubTokenInput) },
                                                enabled = !isLinkingGitHub && githubTokenInput.isNotBlank(),
                                                modifier = Modifier.weight(1f).testTag("link_github_pat_btn")
                                            ) {
                                                Text(if (isLinkingGitHub) "Verifying..." else "Verify & Link GitHub", fontSize = 11.sp)
                                            }
                                            if (settings.githubUsername.isNotBlank() || settings.githubAccessToken.isNotBlank()) {
                                                OutlinedButton(onClick = onRefreshGitHubRepos) {
                                                    Text("Repos", fontSize = 11.sp)
                                                }
                                                OutlinedButton(onClick = onDisconnectGitHub) {
                                                    Text("Unlink", fontSize = 11.sp)
                                                }
                                            }
                                        }

                                        if (githubRepos.isNotEmpty()) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                            Text("Recent GitHub Repositories (${githubRepos.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                            githubRepos.take(6).forEach { repo ->
                                                Surface(
                                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Column(modifier = Modifier.padding(8.dp)) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween
                                                        ) {
                                                            Text(repo.fullName, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                                            Text(if (repo.privateRepo) "Private" else "Public", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                        }
                                                        Text(
                                                            text = "${repo.language} • branch: ${repo.defaultBranch}",
                                                            fontSize = 10.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // Quick Actions: Setup Guide, Support, Admin Backend
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            onDismiss()
                                            onOpenSetupGuide()
                                        },
                                        modifier = Modifier.weight(1f).testTag("settings_open_guide_btn")
                                    ) {
                                        Icon(LereonIcons.HelpOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Setup Guide", fontSize = 11.sp)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            onDismiss()
                                            onOpenSupport()
                                        },
                                        modifier = Modifier.weight(1f).testTag("settings_open_support_btn")
                                    ) {
                                        Icon(LereonIcons.SupportAgent, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Support Ticket", fontSize = 11.sp)
                                    }
                                }

                                OutlinedButton(
                                    onClick = {
                                        onDismiss()
                                        onOpenPermissionsPrompt()
                                    },
                                    modifier = Modifier.fillMaxWidth().testTag("settings_review_permissions_btn")
                                ) {
                                    Icon(LereonIcons.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Review Device Permissions", fontSize = 12.sp)
                                }

                                OutlinedButton(
                                    onClick = {
                                        onDismiss()
                                        onOpenLegalPolicy(LegalPolicyTab.PRIVACY)
                                    },
                                    modifier = Modifier.fillMaxWidth().testTag("settings_privacy_policy_btn")
                                ) {
                                    Icon(LereonIcons.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Privacy Policy, Terms & Data Safety", fontSize = 12.sp)
                                }

                                OutlinedButton(
                                    onClick = {
                                        deleteAccountError = null
                                        showDeleteAccountDialog = true
                                    },
                                    border = BorderStroke(1.dp, Color(0xFFFF5252).copy(alpha = 0.6f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF8A80)),
                                    modifier = Modifier.fillMaxWidth().testTag("settings_delete_account_btn")
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Delete Account & Cloud Data", fontSize = 12.sp)
                                }

                                if (isAdmin) {
                                    Button(
                                        onClick = {
                                            onDismiss()
                                            onOpenAdminBackend()
                                        },
                                        modifier = Modifier.fillMaxWidth().testTag("settings_open_admin_btn")
                                    ) {
                                        Icon(LereonIcons.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Open Admin Backend Console")
                                    }
                                }
                            }
                        }

                        SettingsSection.CLOUD_SYNC -> {
                            val cloudProviders = listOf(
                                "Firebase Firestore" to "Authenticated real-time cloud backup scoped to your Google account",
                                "Google Drive" to "Sync project files to Google Drive app data storage",
                                "Dropbox" to "Direct cloud backup to Dropbox /Apps/LereonStudio",
                                "Microsoft OneDrive" to "Sync code files to Microsoft OneDrive personal or work drive",
                                "GitHub Cloud" to "Automated commit synchronization with remote GitHub repo",
                                "Nextcloud / WebDAV" to "Self-hosted private cloud storage via WebDAV",
                                "AWS S3 / MinIO" to "S3 compatible object storage bucket backup"
                            )

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                            ) {
                                if (signedInEmail.isNotBlank() || signedInName.isNotBlank()) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                                                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), CircleShape)
                                            ) {
                                                val initial = signedInName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "L"
                                                Text(
                                                    text = initial,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontSize = 15.sp
                                                )
                                                if (signedInPhotoUrl.isNotBlank()) {
                                                    AsyncImage(
                                                        model = signedInPhotoUrl,
                                                        contentDescription = "User avatar",
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                                                    )
                                                }
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = signedInName.ifBlank { "Signed-in Developer" },
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                if (signedInEmail.isNotBlank()) {
                                                    Text(
                                                        text = signedInEmail,
                                                        fontSize = 11.sp,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                            OutlinedButton(
                                                onClick = onSignOut,
                                                modifier = Modifier.testTag("settings_sign_out_btn")
                                            ) {
                                                Text("Sign Out", fontSize = 11.sp)
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(14.dp))
                                }

                                Text(
                                    text = "Cloud Synchronization",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Edits automatically save to device storage, Room SQLite, and sync via Firebase Firestore & DataStore.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Spacer(modifier = Modifier.height(14.dp))

                                // Auto-Sync Toggle Card
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = LereonIcons.CloudSync,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "Auto-Sync Project Files",
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = "Keep local Room database code files automatically synchronized with the cloud",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        Switch(
                                            checked = cloudAutoSync,
                                            onCheckedChange = {
                                                cloudAutoSync = it
                                                onUpdateCloudSync(
                                                    it,
                                                    selectedCloudProvider,
                                                    cloudEndpointInput,
                                                    cloudSyncInterval,
                                                    syncOnWifiOnly
                                                )
                                            },
                                            modifier = Modifier.testTag("toggle_auto_sync")
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                // Cloud Storage Provider Selection
                                Text(
                                    text = "Preferred Cloud Storage Provider",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Select where your project files and backups are stored",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                cloudProviders.forEach { (providerName, desc) ->
                                    val isSelected = selectedCloudProvider == providerName
                                    Surface(
                                        color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainer,
                                        shape = RoundedCornerShape(8.dp),
                                        border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp)
                                            .clickable {
                                                selectedCloudProvider = providerName
                                                onUpdateCloudSync(
                                                    cloudAutoSync,
                                                    providerName,
                                                    cloudEndpointInput,
                                                    cloudSyncInterval,
                                                    syncOnWifiOnly
                                                )
                                            }
                                            .testTag("provider_${providerName.replace(" ", "_").lowercase()}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = providerName,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = desc,
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            RadioButton(
                                                selected = isSelected,
                                                onClick = {
                                                    selectedCloudProvider = providerName
                                                    onUpdateCloudSync(
                                                        cloudAutoSync,
                                                        providerName,
                                                        cloudEndpointInput,
                                                        cloudSyncInterval,
                                                        syncOnWifiOnly
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                // Cloud Endpoint / Custom URI Field
                                Text(
                                    text = "Remote Path / Endpoint / Bucket URL (Optional)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                OutlinedTextField(
                                    value = cloudEndpointInput,
                                    onValueChange = {
                                        cloudEndpointInput = it
                                        onUpdateCloudSync(
                                            cloudAutoSync,
                                            selectedCloudProvider,
                                            it,
                                            cloudSyncInterval,
                                            syncOnWifiOnly
                                        )
                                    },
                                    placeholder = { Text("e.g. https://s3.amazonaws.com/my-lereon-bucket or /Apps/LereonStudio") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("cloud_endpoint_input")
                                )

                                Spacer(modifier = Modifier.height(14.dp))

                                // Sync Interval Selection
                                Text(
                                    text = "Auto-Sync Interval",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    listOf(5 to "5 min", 15 to "15 min", 30 to "30 min", 60 to "1 hour").forEach { (interval, label) ->
                                        val isChosen = cloudSyncInterval == interval
                                        Surface(
                                            color = if (isChosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier
                                                .clickable {
                                                    cloudSyncInterval = interval
                                                    onUpdateCloudSync(
                                                        cloudAutoSync,
                                                        selectedCloudProvider,
                                                        cloudEndpointInput,
                                                        interval,
                                                        syncOnWifiOnly
                                                    )
                                                }
                                                .testTag("sync_interval_$interval")
                                        ) {
                                            Text(
                                                text = label,
                                                fontSize = 11.sp,
                                                fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isChosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                // Wi-Fi Only Switch
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Sync on Wi-Fi Only", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                            Text("Prevent background auto-sync over cellular mobile data", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Switch(
                                            checked = syncOnWifiOnly,
                                            onCheckedChange = {
                                                syncOnWifiOnly = it
                                                onUpdateCloudSync(
                                                    cloudAutoSync,
                                                    selectedCloudProvider,
                                                    cloudEndpointInput,
                                                    cloudSyncInterval,
                                                    it
                                                )
                                            },
                                            modifier = Modifier.testTag("toggle_wifi_only")
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                // Local Room Cache & Cloud Sync Status Card
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Local Cache Status",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Surface(
                                                color = if (syncStatus?.isOnline == true) Color(0xFF1B5E20) else Color(0xFFB71C1C),
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Text(
                                                    text = if (syncStatus?.isOnline == true) "● Online" else "● Offline",
                                                    fontSize = 9.sp,
                                                    color = Color.White,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = syncStatus?.statusMessage ?: "All files cached locally in Room database",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "Cached files: ${syncStatus?.localCachedFilesCount ?: 0}",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = "Cache size: ${syncStatus?.cacheSizeDisplay ?: "0 B"}",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(12.dp))

                                        // Manual Trigger Sync & Pull Buttons
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(
                                                onClick = onTriggerManualSync,
                                                enabled = syncStatus?.isSyncing != true,
                                                modifier = Modifier.weight(1f).testTag("btn_sync_now")
                                            ) {
                                                if (syncStatus?.isSyncing == true) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(16.dp),
                                                        strokeWidth = 2.dp,
                                                        color = MaterialTheme.colorScheme.onPrimary
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text("Syncing...", fontSize = 12.sp)
                                                } else {
                                                    Icon(
                                                        imageVector = LereonIcons.Sync,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text("Push Sync", fontSize = 12.sp)
                                                }
                                            }

                                            OutlinedButton(
                                                onClick = onPullFromCloud,
                                                enabled = syncStatus?.isSyncing != true,
                                                modifier = Modifier.weight(1f).testTag("btn_pull_cloud")
                                            ) {
                                                Icon(
                                                    imageVector = LereonIcons.CloudDownload,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Pull Cloud", fontSize = 12.sp)
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(16.dp))
                            }
                        }

                        SettingsSection.THEME -> {
                            val groupedPresets = remember {
                                LereonThemeEngine.curatedPresets.groupBy { it.category }
                            }
                            val previewScheme = remember(primaryColorVal, secondaryColorVal, selectedPreset, selectedSurfaceMode) {
                                LereonThemeEngine.buildWorkspaceColorScheme(
                                    primaryColor = primaryColorVal,
                                    secondaryColor = secondaryColorVal,
                                    themePreset = selectedPreset,
                                    surfaceModeRaw = selectedSurfaceMode.name
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Workspace Theme Studio",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Applies to the IDE workspace only; Sign-In stays Metallic Cobalt.",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            selectedPreset = "Metallic Cobalt (Logo)"
                                            primaryColorVal = 0xFF00D8FFL
                                            secondaryColorVal = 0xFF7C4DFFL
                                            selectedSurfaceMode = ThemeSurfaceMode.AUTO
                                            customPrimaryHex = LereonThemeEngine.formatHexRgb(0xFF00D8FFL)
                                            customSecondaryHex = LereonThemeEngine.formatHexRgb(0xFF7C4DFFL)
                                            hexValidationError = null
                                            onUpdateThemeSettings(0xFF00D8FFL, 0xFF7C4DFFL, "Metallic Cobalt (Logo)", "AUTO")
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("reset_theme_btn")
                                    ) {
                                        Text("Reset Default", fontSize = 11.sp)
                                    }
                                }

                                // 1. Surface Mode Selector
                                Text(
                                    text = "Surface Mode",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    ThemeSurfaceMode.entries.forEach { mode ->
                                        val isModeSelected = selectedSurfaceMode == mode
                                        Surface(
                                            color = if (isModeSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                            shape = RoundedCornerShape(10.dp),
                                            border = if (isModeSelected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .clickable {
                                                    selectedSurfaceMode = mode
                                                    onUpdateThemeSettings(primaryColorVal, secondaryColorVal, selectedPreset, mode.name)
                                                }
                                                .testTag("theme_surface_mode_${mode.name.lowercase()}")
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)) {
                                                Text(
                                                    text = mode.label,
                                                    fontSize = 11.sp,
                                                    fontWeight = if (isModeSelected) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (isModeSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                }
                                Text(
                                    text = selectedSurfaceMode.subtitle,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                // 2. Live Mini IDE Preview
                                MaterialTheme(colorScheme = previewScheme) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.background,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = selectedPreset,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Surface(
                                                    color = MaterialTheme.colorScheme.primary,
                                                    shape = RoundedCornerShape(6.dp)
                                                ) {
                                                    Text(
                                                        text = "Run",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onPrimary,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
                                                    .padding(8.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text("1  fun build() =", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
                                                Text("\"Lereon\"", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.secondary)
                                            }
                                        }
                                    }
                                }

                                // 3. Custom Accent Colors & Swatches
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Custom Accent Colors",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text("Primary Accent Swatches", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            items(LereonThemeEngine.customColorSwatches) { hex ->
                                                val isChosen = primaryColorVal == hex
                                                Box(
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .background(Color(hex), CircleShape)
                                                        .border(
                                                            width = if (isChosen) 2.5.dp else 1.dp,
                                                            color = if (isChosen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                                                            shape = CircleShape
                                                        )
                                                        .clickable {
                                                            primaryColorVal = hex
                                                            customPrimaryHex = LereonThemeEngine.formatHexRgb(hex)
                                                            selectedPreset = "Custom Theme"
                                                            hexValidationError = null
                                                            onUpdateThemeSettings(hex, secondaryColorVal, "Custom Theme", selectedSurfaceMode.name)
                                                        }
                                                        .testTag("swatch_primary_$hex")
                                                )
                                            }
                                        }

                                        Text("Secondary Accent Swatches", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            items(LereonThemeEngine.customColorSwatches) { hex ->
                                                val isChosen = secondaryColorVal == hex
                                                Box(
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .background(Color(hex), CircleShape)
                                                        .border(
                                                            width = if (isChosen) 2.5.dp else 1.dp,
                                                            color = if (isChosen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                                                            shape = CircleShape
                                                        )
                                                        .clickable {
                                                            secondaryColorVal = hex
                                                            customSecondaryHex = LereonThemeEngine.formatHexRgb(hex)
                                                            selectedPreset = "Custom Theme"
                                                            hexValidationError = null
                                                            onUpdateThemeSettings(primaryColorVal, hex, "Custom Theme", selectedSurfaceMode.name)
                                                        }
                                                        .testTag("swatch_secondary_$hex")
                                                )
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedTextField(
                                                value = customPrimaryHex,
                                                onValueChange = { customPrimaryHex = it },
                                                label = { Text("Primary #RRGGBB", fontSize = 11.sp) },
                                                singleLine = true,
                                                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("custom_primary_hex_input")
                                            )
                                            OutlinedTextField(
                                                value = customSecondaryHex,
                                                onValueChange = { customSecondaryHex = it },
                                                label = { Text("Secondary #RRGGBB", fontSize = 11.sp) },
                                                singleLine = true,
                                                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("custom_secondary_hex_input")
                                            )
                                        }
                                        hexValidationError?.let { err ->
                                            Text(err, fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                                        }
                                        Button(
                                            onClick = {
                                                val p = LereonThemeEngine.parseHexColorOrNull(customPrimaryHex)
                                                val s = LereonThemeEngine.parseHexColorOrNull(customSecondaryHex)
                                                if (p == null || s == null) {
                                                    hexValidationError = "Enter valid 6-digit hex colors (e.g. #00D8FF)."
                                                } else {
                                                    hexValidationError = null
                                                    primaryColorVal = p
                                                    secondaryColorVal = s
                                                    selectedPreset = "Custom Theme"
                                                    onUpdateThemeSettings(p, s, "Custom Theme", selectedSurfaceMode.name)
                                                }
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("apply_custom_theme_btn")
                                        ) {
                                            Text("Apply Custom Hex Colors", fontSize = 12.sp)
                                        }
                                    }
                                }

                                // 4. Curated Preset Gallery by Category
                                groupedPresets.forEach { (category, specs) ->
                                    Text(
                                        text = "$category Presets",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    specs.forEach { spec ->
                                        val isChosen = selectedPreset == spec.name
                                        Surface(
                                            color = if (isChosen) Color(spec.primary).copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainer,
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(
                                                width = if (isChosen) 1.5.dp else 1.dp,
                                                color = if (isChosen) Color(spec.primary) else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    selectedPreset = spec.name
                                                    primaryColorVal = spec.primary
                                                    secondaryColorVal = spec.secondary
                                                    customPrimaryHex = LereonThemeEngine.formatHexRgb(spec.primary)
                                                    customSecondaryHex = LereonThemeEngine.formatHexRgb(spec.secondary)
                                                    hexValidationError = null
                                                    onUpdateThemeSettings(
                                                        spec.primary,
                                                        spec.secondary,
                                                        spec.name,
                                                        selectedSurfaceMode.name
                                                    )
                                                }
                                                .testTag("preset_${spec.name}")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = spec.name,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = "Default surface: ${spec.defaultSurfaceMode.label}",
                                                        fontSize = 10.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Box(modifier = Modifier.size(20.dp).background(Color(spec.primary), CircleShape))
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Box(modifier = Modifier.size(20.dp).background(Color(spec.secondary), CircleShape))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        SettingsSection.SYNTAX -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                            ) {
                                Text(
                                    text = "Syntax Highlighting Themes",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Select a syntax color scheme or customize individual token colors below.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(10.dp))

                                // Syntax theme presets
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(syntaxPresets) { (pName, colors) ->
                                        val isSelected = syntaxTheme == pName
                                        Surface(
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.clickable {
                                                syntaxTheme = pName
                                                kwColor = colors[0]
                                                strColor = colors[1]
                                                commColor = colors[2]
                                                numColor = colors[3]
                                                fnColor = colors[4]
                                                onUpdateSyntaxHighlighting(pName, colors[0], colors[1], colors[2], colors[3], colors[4])
                                            }
                                        ) {
                                            Text(
                                                text = pName,
                                                fontSize = 11.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                // Live Syntax Preview Card
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = "// Live Token Preview",
                                            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(commColor))
                                        )
                                        Row {
                                            Text("fun ", style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(kwColor), fontWeight = FontWeight.Bold))
                                            Text("calculateScore", style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(fnColor)))
                                            Text("(name: ", style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface))
                                            Text("String", style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(kwColor)))
                                            Text("): Int {", style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface))
                                        }
                                        Row(modifier = Modifier.padding(start = 12.dp)) {
                                            Text("val ", style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(kwColor), fontWeight = FontWeight.Bold))
                                            Text("greeting = ", style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface))
                                            Text("\"Hello \"", style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(strColor)))
                                        }
                                        Row(modifier = Modifier.padding(start = 12.dp)) {
                                            Text("return ", style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(kwColor), fontWeight = FontWeight.Bold))
                                            Text("42", style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(numColor), fontWeight = FontWeight.SemiBold))
                                        }
                                        Text("}", style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface))
                                    }
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                // Individual token color customizers
                                Text(
                                    text = "Custom Token Colors",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(6.dp))

                                val tokenSwatches = listOf(
                                    0xFF00E5FF, 0xFFFF69B4, 0xFFFF79C6, 0xFF69F0AE, 0xFFFFD54F,
                                    0xFFFF8A80, 0xFF81A1C1, 0xFFBD93F9, 0xFFBA68C8, 0xFFFFFFFF
                                )

                                // 1. Keywords
                                Text("Keyword Color:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(modifier = Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    tokenSwatches.forEach { colorVal ->
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .background(Color(colorVal), CircleShape)
                                                .border(if (kwColor == colorVal) 2.dp else 0.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                                .clickable {
                                                    kwColor = colorVal
                                                    onUpdateSyntaxHighlighting(syntaxTheme, colorVal, strColor, commColor, numColor, fnColor)
                                                }
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                // 2. Strings
                                Text("String Color:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(modifier = Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    tokenSwatches.forEach { colorVal ->
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .background(Color(colorVal), CircleShape)
                                                .border(if (strColor == colorVal) 2.dp else 0.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                                .clickable {
                                                    strColor = colorVal
                                                    onUpdateSyntaxHighlighting(syntaxTheme, kwColor, colorVal, commColor, numColor, fnColor)
                                                }
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                // 3. Comments
                                Text("Comment Color:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(modifier = Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    tokenSwatches.forEach { colorVal ->
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .background(Color(colorVal), CircleShape)
                                                .border(if (commColor == colorVal) 2.dp else 0.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                                .clickable {
                                                    commColor = colorVal
                                                    onUpdateSyntaxHighlighting(syntaxTheme, kwColor, strColor, colorVal, numColor, fnColor)
                                                }
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                // 4. Numbers
                                Text("Number Color:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(modifier = Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    tokenSwatches.forEach { colorVal ->
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .background(Color(colorVal), CircleShape)
                                                .border(if (numColor == colorVal) 2.dp else 0.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                                .clickable {
                                                    numColor = colorVal
                                                    onUpdateSyntaxHighlighting(syntaxTheme, kwColor, strColor, commColor, colorVal, fnColor)
                                                }
                                        )
                                    }
                                }
                            }
                        }

                        SettingsSection.EDITOR -> {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Editor Preferences",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(12.dp))

                                // Code Folding Toggle
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Code Folding", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                        Text("Enable collapsible functions, classes, and blocks", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = codeFolding,
                                        onCheckedChange = {
                                            codeFolding = it
                                            onUpdateEditorPreferences(showLineNumbers, it, wordWrap, fontSize)
                                        }
                                    )
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 8.dp))

                                // Show Line Numbers
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Line Numbers Gutter", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                        Text("Show line index next to code editor", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = showLineNumbers,
                                        onCheckedChange = {
                                            showLineNumbers = it
                                            onUpdateEditorPreferences(it, codeFolding, wordWrap, fontSize)
                                        }
                                    )
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 8.dp))

                                // Word Wrap Toggle
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Word Wrap", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                        Text("Wrap long lines or scroll horizontally", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = wordWrap,
                                        onCheckedChange = {
                                            wordWrap = it
                                            onUpdateEditorPreferences(showLineNumbers, codeFolding, it, fontSize)
                                        }
                                    )
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 8.dp))

                                // Auto Save Toggle
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Auto Save", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                        Text("Save changes to Room database automatically", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = autoSaveEnabled,
                                        onCheckedChange = {
                                            autoSaveEnabled = it
                                            onUpdateAutoSave(it)
                                        }
                                    )
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 8.dp))

                                // Font Size Slider
                                Text("Font Size: ${fontSize.toInt()} sp", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                Slider(
                                    value = fontSize,
                                    onValueChange = {
                                        fontSize = it
                                        onUpdateEditorPreferences(showLineNumbers, codeFolding, wordWrap, it)
                                    },
                                    valueRange = 10f..22f,
                                    steps = 6
                                )
                            }
                        }

                        SettingsSection.ABOUT -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Spacer(modifier = Modifier.height(16.dp))
                                Image(
                                    painter = painterResource(id = com.example.R.drawable.img_lereon_app_logo),
                                    contentDescription = "Lereon Studio Logo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "Lereon Studio",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "by LEREON Technologies",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(
                                        text = "Version 2.0.0 (Production Release)",
                                        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = "A full-featured mobile IDE designed for software engineers on Android.\n\n" +
                                            "• Offline-First Room Persistence: Complete file system structure and code files cached locally in SQLite so you can develop anytime without internet\n" +
                                            "• Direct Device Folder Sync: Open local device folders & edit files directly on device via Storage Access Framework\n" +
                                            "• Git Version Control: Staging, committing, branch management (create, switch, delete), and push workflow\n" +
                                            "• Global Find in Files: Fast project-wide search & regex replace with instant line navigation\n" +
                                            "• Custom Workspace Theme Studio: Curated presets, custom hex colors, and Preset / Dark / AMOLED / Light surface modes\n" +
                                            "• Multi-AI Assistant with Room Session History: Gemini, Anthropic, OpenAI, Groq, OpenRouter, Ollama & Parallel Team/Arena modes\n" +
                                            "• On-device Code Runner, Interactive Terminal & 1-tap ZIP/Web IDE Export",
                                    style = TextStyle(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 20.sp),
                                    modifier = Modifier.padding(horizontal = 14.dp)
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(
                                    onClick = { ExternalLinks.openLereonWebsite(context) },
                                    modifier = Modifier.testTag("about_website_btn")
                                ) {
                                    Icon(LereonIcons.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Visit ${ExternalLinks.LEREON_WEBSITE_LABEL}")
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(onClick = {
                                        onDismiss()
                                        onOpenLegalPolicy(LegalPolicyTab.PRIVACY)
                                    }) {
                                        Text("Privacy Policy", fontSize = 11.sp)
                                    }
                                    OutlinedButton(onClick = {
                                        onDismiss()
                                        onOpenLegalPolicy(LegalPolicyTab.TERMS)
                                    }) {
                                        Text("Terms", fontSize = 11.sp)
                                    }
                                    OutlinedButton(onClick = {
                                        onDismiss()
                                        onOpenLegalPolicy(LegalPolicyTab.DATA_SAFETY)
                                    }) {
                                        Text("Data Safety", fontSize = 11.sp)
                                    }
                                }
                                Spacer(modifier = Modifier.height(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDeleteAccountDialog) {
        DeleteAccountConfirmDialog(
            email = signedInEmail,
            isDeleting = isDeletingAccount,
            errorMessage = deleteAccountError,
            onConfirmDelete = {
                isDeletingAccount = true
                deleteAccountError = null
                onDeleteAccount { result ->
                    isDeletingAccount = false
                    result.onSuccess {
                        showDeleteAccountDialog = false
                        onDismiss()
                    }.onFailure { err ->
                        deleteAccountError = err.message ?: "Could not delete account."
                    }
                }
            },
            onDismiss = {
                if (!isDeletingAccount) {
                    showDeleteAccountDialog = false
                }
            }
        )
    }
}

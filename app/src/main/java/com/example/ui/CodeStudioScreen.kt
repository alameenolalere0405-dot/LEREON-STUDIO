package com.example.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.example.ui.theme.LereonIcons
import com.example.ui.theme.LereonThemeEngine
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.admin.AdminAnalyticsEngine
import com.example.admin.ReportExportFormat
import com.example.auth.OtpChallengeSummary
import com.example.auth.OtpPurpose
import com.example.auth.OtpVerifyResult
import com.example.data.local.FileEntity
import com.example.model.CodeLanguage
import com.example.ui.companion.CompanionContextBuilder
import com.example.ui.companion.FloatingCompanionOverlay
import com.example.ui.components.*
import com.example.util.ExternalLinks
import com.example.util.SymbolOutlineEngine
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CodeStudioScreen(
    viewModel: CodeStudioViewModel,
    signedInName: String = "",
    signedInEmail: String = "",
    signedInPhotoUrl: String = "",
    isEmailVerified: Boolean = true,
    profileSyncError: String? = null,
    onRetryProfileSync: () -> Unit = {},
    onDismissProfileSyncError: () -> Unit = {},
    onSignOut: () -> Unit = {},
    onSendPasswordReset: (String) -> Unit = {},
    onSendVerificationEmail: ((String) -> Unit) -> Unit = {},
    signedInOtpChallenge: OtpChallengeSummary? = null,
    signedInOtpVerifiedForReset: Boolean = false,
    onVerifySignedInOtp: (String, OtpPurpose, String, (OtpVerifyResult) -> Unit) -> Unit = { _, _, _, _ -> },
    onUpdateSignedInPassword: (String, (Result<String>) -> Unit) -> Unit = { _, _ -> },
    onDeleteAccount: ((Result<Unit>) -> Unit) -> Unit = {},
    onOpenPermissionsPrompt: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showTopMoreMenu by remember { mutableStateOf(false) }
    var showAccountProfileDialog by remember { mutableStateOf(false) }
    var filePendingSaveCopy by remember { mutableStateOf<FileEntity?>(null) }
    var pendingAdminExportFormat by remember { mutableStateOf(ReportExportFormat.CSV) }
    val resolvedPhotoUrl = signedInPhotoUrl.ifBlank { uiState.userProfile?.photoURL.orEmpty() }
    val resolvedDisplayName = signedInName.ifBlank {
        uiState.userProfile?.displayName.orEmpty().ifBlank { "Lereon Developer" }
    }
    val resolvedEmail = signedInEmail.ifBlank { uiState.userProfile?.email.orEmpty() }

    val zipPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importProjectZipFromUri(context, uri)
        }
    }

    val deviceFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importDeviceFilesFromUris(context, uris)
        }
    }

    val deviceFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.importDeviceFolderFromTreeUri(context, treeUri)
        }
    }

    val saveCopyToDeviceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        if (uri != null) {
            filePendingSaveCopy?.let { target ->
                viewModel.selectFile(target)
            }
            filePendingSaveCopy = null
            viewModel.linkActiveFileToDeviceUri(context, uri)
        }
    }

    val adminReportSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        if (uri != null && uiState.isAdmin) {
            val (_, content) = viewModel.buildAdminReportExport(pendingAdminExportFormat)
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                viewModel.recordAdminReportExport(pendingAdminExportFormat, "SAF Save")
            }
        }
    }

    val customColorScheme = remember(
        uiState.settings.primaryColor,
        uiState.settings.secondaryColor,
        uiState.settings.themePreset,
        uiState.settings.themeSurfaceMode
    ) {
        LereonThemeEngine.buildWorkspaceColorScheme(
            primaryColor = uiState.settings.primaryColor,
            secondaryColor = uiState.settings.secondaryColor,
            themePreset = uiState.settings.themePreset,
            surfaceModeRaw = uiState.settings.themeSurfaceMode
        )
    }

    if (uiState.currentTab != NavigationTab.PROJECTS) {
        BackHandler {
            viewModel.switchTab(NavigationTab.PROJECTS)
        }
    }

    MaterialTheme(colorScheme = customColorScheme) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
            topBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    tonalElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_lereon_app_logo),
                                    contentDescription = "Lereon Studio Logo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .testTag("top_app_logo")
                                )
                                Spacer(modifier = Modifier.width(7.dp))
                                Text(
                                    text = "Lereon Studio",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                if (uiState.activeFile != null) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                        shape = MaterialTheme.shapes.extraSmall
                                    ) {
                                        Text(
                                            text = uiState.activeFile?.name ?: "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "LEREON Technologies",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    color = if (uiState.syncStatus.isOnline) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                    else MaterialTheme.colorScheme.error.copy(alpha = 0.15f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (uiState.syncStatus.isOnline) LereonIcons.CloudDone else LereonIcons.CloudOff,
                                            contentDescription = if (uiState.syncStatus.isOnline) "Cloud Synced" else "Offline Cached",
                                            tint = if (uiState.syncStatus.isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(11.dp)
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(
                                            text = if (uiState.syncStatus.isSyncing) "Syncing" else if (uiState.syncStatus.isOnline) "Synced" else "Offline",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 9.sp,
                                            color = if (uiState.syncStatus.isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    if (uiState.companionState.isHidden) {
                                        viewModel.restoreCompanion()
                                    } else {
                                        viewModel.toggleCompanionExpanded()
                                    }
                                },
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("top_companion_btn")
                            ) {
                                BadgedBox(
                                    badge = {
                                        if (uiState.companionState.isHidden) {
                                            Badge(
                                                containerColor = Color(0xFF00E5FF),
                                                modifier = Modifier.size(7.dp)
                                            )
                                        }
                                    }
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.img_ai_companion_head),
                                        contentDescription = if (uiState.companionState.isHidden) {
                                            "Restore Floating AI Companion"
                                        } else {
                                            "Toggle Floating AI Companion"
                                        },
                                        contentScale = ContentScale.Fit,
                                        alpha = if (uiState.companionState.isHidden) 0.72f else 1f,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }

                            IconButton(
                                onClick = { viewModel.togglePreview() },
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("top_preview_btn")
                            ) {
                                Icon(
                                    imageVector = LereonIcons.Visibility,
                                    contentDescription = "Live Preview",
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(
                                onClick = { viewModel.toggleCommandPalette() },
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("top_command_palette_btn")
                            ) {
                                Icon(
                                    imageVector = LereonIcons.Bolt,
                                    contentDescription = "Command Palette",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(
                                onClick = { showAccountProfileDialog = true },
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("top_profile_btn")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f), CircleShape)
                                ) {
                                    Text(
                                        text = resolvedDisplayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "L",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (resolvedPhotoUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = resolvedPhotoUrl,
                                            contentDescription = "Account Profile Avatar",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                                        )
                                    }
                                }
                            }

                            Box {
                                IconButton(
                                    onClick = { showTopMoreMenu = true },
                                    modifier = Modifier.minimumInteractiveComponentSize().testTag("top_more_menu_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MoreVert,
                                        contentDescription = "More Studio Actions",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }

                                DropdownMenu(
                                    expanded = showTopMoreMenu,
                                    onDismissRequest = { showTopMoreMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Bring File(s) from Device") },
                                        leadingIcon = { Icon(LereonIcons.NoteAdd, contentDescription = null) },
                                        onClick = {
                                            showTopMoreMenu = false
                                            deviceFilesLauncher.launch(arrayOf("*/*"))
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Open Folder from Device") },
                                        leadingIcon = { Icon(LereonIcons.FolderOpen, contentDescription = null) },
                                        onClick = {
                                            showTopMoreMenu = false
                                            deviceFolderLauncher.launch(null)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Workspace Dashboard") },
                                        leadingIcon = { Icon(LereonIcons.Dashboard, contentDescription = null) },
                                        onClick = {
                                            showTopMoreMenu = false
                                            viewModel.switchTab(NavigationTab.PROJECTS)
                                        },
                                        modifier = Modifier.testTag("nav_tab_projects")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Find in Files") },
                                        leadingIcon = { Icon(LereonIcons.FindInPage, contentDescription = null) },
                                        onClick = {
                                            showTopMoreMenu = false
                                            viewModel.toggleProjectSearch()
                                        },
                                        modifier = Modifier.testTag("top_search_btn")
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text("Web Edition (PC / Browser)") },
                                        leadingIcon = { Icon(LereonIcons.Public, contentDescription = null) },
                                        onClick = {
                                            showTopMoreMenu = false
                                            viewModel.openWebIdePreview()
                                        },
                                        modifier = Modifier.testTag("top_web_ide_btn")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Quality & Diagnostics") },
                                        leadingIcon = { Icon(Icons.Default.CheckCircle, contentDescription = null) },
                                        onClick = {
                                            showTopMoreMenu = false
                                            viewModel.openQualityDialog()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Extensions") },
                                        leadingIcon = { Icon(LereonIcons.DashboardCustomize, contentDescription = null) },
                                        onClick = {
                                            showTopMoreMenu = false
                                            viewModel.openExtensionsDialog()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("AI Project Memory") },
                                        leadingIcon = { Icon(LereonIcons.SmartToy, contentDescription = null) },
                                        onClick = {
                                            showTopMoreMenu = false
                                            viewModel.openProjectMemoryDialog()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Deploy & Export") },
                                        leadingIcon = { Icon(LereonIcons.CloudUpload, contentDescription = null) },
                                        onClick = {
                                            showTopMoreMenu = false
                                            viewModel.openDeploymentDialog()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Developer Toolbox") },
                                        leadingIcon = { Icon(Icons.Default.Build, contentDescription = null) },
                                        onClick = {
                                            showTopMoreMenu = false
                                            viewModel.openDevToolbox()
                                        },
                                        modifier = Modifier.testTag("top_dev_toolbox_btn")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Project Settings") },
                                        leadingIcon = { Icon(LereonIcons.Tune, contentDescription = null) },
                                        onClick = {
                                            showTopMoreMenu = false
                                            viewModel.openProjectSettings()
                                        },
                                        modifier = Modifier.testTag("top_project_settings_btn")
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text("Setup Guide") },
                                        leadingIcon = { Icon(LereonIcons.HelpOutline, contentDescription = null) },
                                        onClick = {
                                            showTopMoreMenu = false
                                            viewModel.openSetupGuide()
                                        },
                                        modifier = Modifier.testTag("top_setup_guide_btn")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Support & Feedback") },
                                        leadingIcon = { Icon(LereonIcons.SupportAgent, contentDescription = null) },
                                        onClick = {
                                            showTopMoreMenu = false
                                            viewModel.openSupportDialog()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Settings") },
                                        leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                        onClick = {
                                            showTopMoreMenu = false
                                            viewModel.toggleSettings()
                                        },
                                        modifier = Modifier.testTag("top_settings_btn")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Privacy & Terms") },
                                        leadingIcon = { Icon(LereonIcons.Security, contentDescription = null) },
                                        onClick = {
                                            showTopMoreMenu = false
                                            viewModel.openLegalDialog(LegalPolicyTab.PRIVACY)
                                        },
                                        modifier = Modifier.testTag("top_privacy_policy_btn")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("lereontech.netlify.app") },
                                        leadingIcon = { Icon(LereonIcons.Public, contentDescription = null) },
                                        onClick = {
                                            showTopMoreMenu = false
                                            ExternalLinks.openLereonWebsite(context)
                                        }
                                    )
                                    if (uiState.isAdmin) {
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text("Admin Backend", color = Color(0xFFFFD54F), fontWeight = FontWeight.Bold) },
                                            leadingIcon = {
                                                Icon(
                                                    LereonIcons.AdminPanelSettings,
                                                    contentDescription = null,
                                                    tint = Color(0xFFFFD54F)
                                                )
                                            },
                                            onClick = {
                                                showTopMoreMenu = false
                                                viewModel.openAdminBackend()
                                            },
                                            modifier = Modifier.testTag("top_admin_backend_btn")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            bottomBar = {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.navigationBarsPadding()
                ) {
                    val totalGitChanges = uiState.stagedFiles.size + uiState.unstagedFiles.size

                    NavigationBarItem(
                        selected = uiState.currentTab == NavigationTab.EDITOR,
                        onClick = { viewModel.switchTab(NavigationTab.EDITOR) },
                        icon = { Icon(LereonIcons.Code, contentDescription = "Editor") },
                        label = { Text("Editor", fontSize = 10.sp, maxLines = 1, softWrap = false) },
                        modifier = Modifier.testTag("nav_tab_editor")
                    )

                    NavigationBarItem(
                        selected = uiState.currentTab == NavigationTab.EXPLORER || uiState.currentTab == NavigationTab.PROJECTS,
                        onClick = {
                            if (uiState.currentTab == NavigationTab.EXPLORER) {
                                viewModel.switchTab(NavigationTab.PROJECTS)
                            } else {
                                viewModel.switchTab(NavigationTab.EXPLORER)
                            }
                        },
                        icon = { Icon(LereonIcons.Folder, contentDescription = "Files & Workspace") },
                        label = { Text("Files", fontSize = 10.sp, maxLines = 1, softWrap = false) },
                        modifier = Modifier.testTag("nav_tab_explorer")
                    )

                    NavigationBarItem(
                        selected = uiState.currentTab == NavigationTab.GIT,
                        onClick = { viewModel.switchTab(NavigationTab.GIT) },
                        icon = {
                            BadgedBox(
                                badge = {
                                    if (totalGitChanges > 0) {
                                        Badge(containerColor = MaterialTheme.colorScheme.primary) {
                                            Text("$totalGitChanges")
                                        }
                                    }
                                }
                            ) {
                                Icon(LereonIcons.Commit, contentDescription = "Git")
                            }
                        },
                        label = { Text("Git", fontSize = 10.sp, maxLines = 1, softWrap = false) },
                        modifier = Modifier.testTag("nav_tab_git")
                    )

                    NavigationBarItem(
                        selected = uiState.currentTab == NavigationTab.AI,
                        onClick = { viewModel.switchTab(NavigationTab.AI) },
                        icon = {
                            BadgedBox(
                                badge = {
                                    Badge(containerColor = MaterialTheme.colorScheme.secondary) {
                                        Text(
                                            if (uiState.workspaceIssues.isNotEmpty()) "${uiState.workspaceIssues.size}" else "AI"
                                        )
                                    }
                                }
                            ) {
                                Icon(LereonIcons.SmartToy, contentDescription = "AI Assistant")
                            }
                        },
                        label = { Text("AI", fontSize = 10.sp, maxLines = 1, softWrap = false) },
                        modifier = Modifier.testTag("nav_tab_ai")
                    )

                    NavigationBarItem(
                        selected = uiState.currentTab == NavigationTab.TERMINAL,
                        onClick = { viewModel.switchTab(NavigationTab.TERMINAL) },
                        icon = { Icon(LereonIcons.Terminal, contentDescription = "Terminal") },
                        label = { Text("Terminal", fontSize = 10.sp, maxLines = 1, softWrap = false) },
                        modifier = Modifier.testTag("nav_tab_terminal")
                    )
                }
            }
        ) { paddingValues ->
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                if (uiState.userProfile?.status == "suspended") {
                    Surface(color = Color(0xFF7F1D1D), modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Account suspended by admin. Local editing remains offline; cloud changes paused.",
                                color = Color.White,
                                fontSize = 11.sp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { viewModel.openSupportDialog() }) {
                                Text("Appeal", color = Color(0xFFFFD54F), fontSize = 11.sp)
                            }
                        }
                    }
                }

                if (uiState.globalConfig?.maintenanceMode == true) {
                    Surface(color = Color(0xFF4A2800), modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFFFB74D), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = uiState.globalConfig?.maintenanceMessage?.ifBlank { "Scheduled maintenance in progress." }
                                    ?: "Scheduled maintenance in progress.",
                                color = Color(0xFFFFE0B2),
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                val latestAnnouncement = uiState.activeAnnouncements.firstOrNull {
                    !uiState.dismissedAnnouncementIds.contains(it.id)
                }
                if (latestAnnouncement != null) {
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(LereonIcons.Campaign, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "${latestAnnouncement.title}: ${latestAnnouncement.message}",
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    fontSize = 11.sp,
                                    maxLines = 2
                                )
                            }
                            IconButton(
                                onClick = { viewModel.dismissAnnouncement(latestAnnouncement.id) },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Dismiss announcement", tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }

                val combinedCloudError = profileSyncError ?: uiState.cloudErrorMessage
                if (!combinedCloudError.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("firestore_error_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = "Firestore Error",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = combinedCloudError,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                fontSize = 11.sp,
                                modifier = Modifier.weight(1f)
                            )
                            if (profileSyncError != null) {
                                TextButton(
                                    onClick = onRetryProfileSync,
                                    modifier = Modifier.testTag("firestore_error_retry_btn")
                                ) {
                                    Text("Retry", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            IconButton(
                                onClick = {
                                    onDismissProfileSyncError()
                                    viewModel.clearCloudError()
                                },
                                modifier = Modifier.size(28.dp).testTag("firestore_error_dismiss_btn")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Dismiss error", tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }

                val hasLinkedDeviceFolder = !uiState.activeProject?.deviceTreeUri.isNullOrBlank()
                val activeBaseline = uiState.activeFile?.let { file ->
                    uiState.savedBaselineByFileId[file.id] ?: file.content
                }
                val hasActiveUnsavedDiff = uiState.activeFile != null && activeBaseline != uiState.currentEditorText

                BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    val isTablet = maxWidth > 600.dp

                    if (isTablet) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .width(280.dp)
                                    .fillMaxHeight()
                            ) {
                                FileExplorerView(
                                    files = uiState.files,
                                    directories = uiState.directories,
                                    activeFile = uiState.activeFile,
                                    activeProjectName = uiState.activeProject?.name ?: "LEREON WORKSPACE",
                                    searchQuery = uiState.searchQuery,
                                    dirtyFiles = uiState.dirtyFiles,
                                    isCreatingFileDialog = uiState.isCreatingFileDialog,
                                    isCreatingFolder = uiState.isCreatingFolder,
                                    newFileInput = uiState.newFileInput,
                                    renamingFile = uiState.renamingFile,
                                    renameInput = uiState.renameInput,
                                    deletingFile = uiState.deletingFile,
                                    onSearchChange = viewModel::setSearchQuery,
                                    onSelectFile = viewModel::selectFile,
                                    onToggleDirectoryExpanded = viewModel::toggleDirectoryExpanded,
                                    onOpenProjectsDashboard = { viewModel.switchTab(NavigationTab.PROJECTS) },
                                    onStartCreateFile = viewModel::startCreateFile,
                                    onCancelCreateFile = viewModel::cancelCreateFile,
                                    onNewFileInputChange = viewModel::updateNewFileInput,
                                    onConfirmCreateFile = viewModel::confirmCreateFile,
                                    onStartRename = viewModel::startRenameFile,
                                    onCancelRename = viewModel::cancelRenameFile,
                                    onRenameInputChange = viewModel::updateRenameInput,
                                    onConfirmRename = viewModel::confirmRenameFile,
                                    onStartDelete = viewModel::startDeleteFile,
                                    onCancelDelete = viewModel::cancelDeleteFile,
                                    onConfirmDelete = viewModel::confirmDeleteFile,
                                    onDuplicateFile = viewModel::duplicateFile,
                                    onToggleStar = viewModel::toggleStar,
                                    onShareFile = { file -> viewModel.shareFile(context, file) },
                                    onExportZip = { viewModel.exportWorkspaceZip(context) },
                                    onOpenProjectSearch = viewModel::toggleProjectSearch,
                                    onImportDeviceFiles = { deviceFilesLauncher.launch(arrayOf("*/*")) },
                                    onSaveCopyToDevice = { file ->
                                        filePendingSaveCopy = file
                                        saveCopyToDeviceLauncher.launch(file.name)
                                    },
                                    openTabs = uiState.openTabs,
                                    hasLinkedDeviceFolder = hasLinkedDeviceFolder,
                                    isRefreshingDeviceFolder = uiState.isRefreshingDeviceFolder,
                                    onOpenDeviceFolder = { deviceFolderLauncher.launch(null) },
                                    onRefreshDeviceFolder = { viewModel.refreshActiveProjectFromDeviceFolder(context) },
                                    onCloseTab = viewModel::closeTab
                                )
                            }

                            VerticalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant,
                                thickness = 1.dp,
                                modifier = Modifier.fillMaxHeight()
                            )

                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                when (uiState.currentTab) {
                                    NavigationTab.PROJECTS -> {
                                        ProjectDashboardScreen(
                                            projects = uiState.projects,
                                            allFilesUnfiltered = uiState.allFilesUnfiltered,
                                            isSyncingProjectId = uiState.syncingProjectId,
                                            dashboardStatusMessage = uiState.dashboardStatusMessage,
                                            onOpenProject = viewModel::openProject,
                                            onGitSyncProject = viewModel::gitSyncProject,
                                            onDeleteProject = viewModel::deleteProject,
                                            onCreateProject = viewModel::createProject,
                                            deletedCount = uiState.deletedProjects.size,
                                            onImportZip = { zipPickerLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed")) },
                                            onCloneGitHub = viewModel::openGitHubModal,
                                            onOpenTrashRecovery = viewModel::openTrashDialog,
                                            onOpenDeployment = viewModel::openDeploymentDialog,
                                            onImportDeviceFiles = { deviceFilesLauncher.launch(arrayOf("*/*")) },
                                            onImportDeviceFolder = { deviceFolderLauncher.launch(null) },
                                            onOpenWebIde = viewModel::openWebIdePreview,
                                            onOpenProjectSettings = { proj -> viewModel.openProjectSettings(proj) },
                                            onOpenDevToolbox = viewModel::openDevToolbox
                                        )
                                    }
                                    NavigationTab.GIT -> {
                                        GitPanel(
                                            stagedFiles = uiState.stagedFiles,
                                            unstagedFiles = uiState.unstagedFiles,
                                            commits = uiState.gitCommits,
                                            unpushedCount = uiState.unpushedCount,
                                            commitMessage = uiState.commitMessage,
                                            isPushing = uiState.isPushingGit,
                                            onCommitMessageChange = viewModel::setCommitMessage,
                                            onStageFile = viewModel::stageFile,
                                            onUnstageFile = viewModel::unstageFile,
                                            onStageAll = viewModel::stageAll,
                                            onUnstageAll = viewModel::unstageAll,
                                            onCommit = viewModel::commitGitChanges,
                                            onPush = viewModel::pushGitCommits,
                                            onRevertFile = viewModel::revertFile,
                                            onSelectFile = viewModel::selectFile,
                                            branches = uiState.gitBranches,
                                            currentBranchName = uiState.currentBranchName,
                                            onCreateBranch = viewModel::createGitBranch,
                                            onSwitchBranch = viewModel::switchGitBranch,
                                            onDeleteBranch = viewModel::deleteGitBranch,
                                            githubUsername = uiState.settings.githubUsername,
                                            githubRepos = uiState.githubRepos,
                                            onOpenGitHubActions = viewModel::openGitHubModal,
                                            onGenerateReadme = viewModel::generateReadmeFile,
                                            onPushFileToGitHub = viewModel::pushFileToGitHub
                                        )
                                    }
                                    NavigationTab.AI -> {
                                        AiAssistantPanel(
                                            messages = uiState.chatMessages,
                                            isLoading = uiState.isAiLoading,
                                            activeFile = uiState.activeFile,
                                            settings = uiState.settings,
                                            workspaceIssuesCount = uiState.workspaceIssues.size,
                                            onSendMessage = viewModel::sendAiMessage,
                                            onClearChat = viewModel::clearAiChat,
                                            onInsertCode = viewModel::insertAiCode,
                                            onReplaceCode = viewModel::replaceAiCode,
                                            onOpenAiSettings = viewModel::toggleSettings,
                                            onScanAndFixProject = viewModel::scanAndFixWorkspaceIssues,
                                            onToggleAutoApply = viewModel::updateAiAutoApply,
                                            onApplyAction = viewModel::applyAiAction,
                                            selectedRole = uiState.selectedAgentRole,
                                            onSelectRole = viewModel::selectAgentRole,
                                            telemetry = uiState.aiTelemetry,
                                            onOpenProjectMemory = viewModel::openProjectMemoryDialog,
                                            agentProgress = uiState.agentProgress,
                                            onCancelAgentTask = viewModel::cancelAiAgentTask
                                        )
                                    }
                                    NavigationTab.TERMINAL -> {
                                        val activeSess = uiState.terminalSessions.find { it.id == uiState.activeTerminalSessionId }
                                        TerminalPanel(
                                            terminalLines = uiState.terminalLines,
                                            terminalInput = uiState.terminalInput,
                                            onInputChange = viewModel::updateTerminalInput,
                                            onExecuteCommand = viewModel::executeTerminalCommand,
                                            onCloseTerminal = { viewModel.switchTab(NavigationTab.EDITOR) },
                                            onHistoryUp = viewModel::historyPrevious,
                                            onHistoryDown = viewModel::historyNext,
                                            availableFiles = uiState.files.filter { !it.isFolder }.map { it.name },
                                            workingDirectory = uiState.terminalWorkingDir,
                                            isRunning = uiState.isTerminalRunning,
                                            onStopProcess = viewModel::stopTerminalProcess,
                                            sessions = uiState.terminalSessions,
                                            activeSessionId = uiState.activeTerminalSessionId,
                                            onSelectSession = viewModel::selectTerminalSession,
                                            onNewSession = viewModel::createNewTerminalSession,
                                            onCloseSession = viewModel::closeTerminalSession,
                                            envCount = activeSess?.envVars?.size ?: 3,
                                            isExpanded = uiState.isTerminalExpanded,
                                            onToggleExpand = viewModel::toggleTerminalExpanded,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    else -> {
                                        EditorView(
                                            activeFile = uiState.activeFile,
                                            openTabs = uiState.openTabs,
                                            editorText = uiState.currentEditorText,
                                            settings = uiState.settings,
                                            isAutoSaving = uiState.isAutoSaving,
                                            saveStatusText = uiState.lastSaveStatus,
                                            suggestions = uiState.suggestions,
                                            showSuggestions = uiState.showSuggestions,
                                            onEditorTextChange = { viewModel.onEditorTextChange(it) },
                                            onSelectTab = viewModel::selectFile,
                                            onCloseTab = viewModel::closeTab,
                                            onSaveExplicitly = viewModel::saveActiveFileExplicitly,
                                            onTogglePreview = viewModel::togglePreview,
                                            onShareFile = { viewModel.shareActiveFile(context) },
                                            onInsertSnippet = viewModel::insertSnippet,
                                            targetLine = uiState.targetEditorLine,
                                            onTargetLineConsumed = viewModel::clearTargetEditorLine,
                                            onOpenProjectSearch = viewModel::toggleProjectSearch,
                                            onToggleWordWrap = {
                                                val s = uiState.settings
                                                viewModel.updateEditorPreferences(
                                                    showLineNumbers = s.showLineNumbers,
                                                    codeFolding = s.codeFoldingEnabled,
                                                    wordWrap = !s.wordWrap,
                                                    fontSize = s.fontSizeSp
                                                )
                                            },
                                            canUndo = uiState.canUndo,
                                            canRedo = uiState.canRedo,
                                            onUndo = viewModel::undoEditorChange,
                                            onRedo = viewModel::redoEditorChange,
                                            onFormatCode = viewModel::formatActiveFile,
                                            onOpenHistory = viewModel::openFileHistoryDialog,
                                            onOpenQuality = viewModel::openQualityDialog,
                                            issueCount = uiState.workspaceIssues.size,
                                            onLinkToDevice = {
                                                uiState.activeFile?.let { f ->
                                                    filePendingSaveCopy = f
                                                    saveCopyToDeviceLauncher.launch(f.name)
                                                }
                                            },
                                            isCopilotDrawerOpen = uiState.isCopilotDrawerOpen,
                                            copilotPromptInput = uiState.copilotPromptInput,
                                            isCopilotBusy = uiState.isCopilotBusy,
                                            copilotModeLabel = uiState.copilotModeLabel,
                                            copilotError = uiState.copilotError,
                                            copilotCompletion = uiState.copilotCompletion,
                                            copilotDiagnostics = uiState.copilotDiagnostics,
                                            copilotGeneration = uiState.copilotGeneration,
                                            onToggleCopilot = viewModel::toggleCopilotDrawer,
                                            onCopilotPromptChange = viewModel::updateCopilotPrompt,
                                            onRequestCopilotCompletion = viewModel::requestCopilotCompletion,
                                            onAcceptCopilotCompletion = viewModel::acceptCopilotCompletion,
                                            onDismissCopilotCompletion = viewModel::dismissCopilotCompletion,
                                            onRunCopilotBugScan = viewModel::runCopilotBugScan,
                                            onApplyCopilotBugFix = viewModel::applyCopilotBugFix,
                                            onRunCopilotGenerate = viewModel::runCopilotGenerate,
                                            onApplyCopilotGeneration = viewModel::applyCopilotGeneration,
                                            onDismissCopilotGeneration = viewModel::dismissCopilotGeneration,
                                            runConsoleState = uiState.runConsoleState,
                                            onRunFile = viewModel::runActiveFile,
                                            onRunStdinChange = viewModel::updateRunStdin,
                                            onClearRunConsole = viewModel::clearRunConsole,
                                            onCloseRunConsole = viewModel::closeRunConsole,
                                            onFixRunErrorWithAi = viewModel::debugLastRunErrorWithAi,
                                            onOpenSymbolOutline = viewModel::openSymbolOutline,
                                            onOpenSnippetLibrary = viewModel::openSnippetLibrary,
                                            onToggleLineComment = viewModel::toggleActiveFileLineComment,
                                            onDuplicateLine = viewModel::duplicateActiveFileLine,
                                            onToggleRunConsole = viewModel::toggleRunConsole,
                                            allWorkspaceFiles = uiState.files,
                                            hasUnsavedDiff = hasActiveUnsavedDiff,
                                            currentBranchName = uiState.currentBranchName,
                                            hasLinkedDeviceFolder = hasLinkedDeviceFolder,
                                            onOpenDiff = viewModel::openDiffDialog,
                                            onOpenGitTab = { viewModel.switchTab(NavigationTab.GIT) },
                                            onNewFile = {
                                                viewModel.switchTab(NavigationTab.EXPLORER)
                                                viewModel.startCreateFile(false)
                                            },
                                            onOpenDeviceFolder = { deviceFolderLauncher.launch(null) },
                                            onOpenDeviceFiles = { deviceFilesLauncher.launch(arrayOf("*/*")) },
                                            onOpenCommandPalette = viewModel::toggleCommandPalette,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        when (uiState.currentTab) {
                            NavigationTab.PROJECTS -> {
                                ProjectDashboardScreen(
                                    projects = uiState.projects,
                                    allFilesUnfiltered = uiState.allFilesUnfiltered,
                                    isSyncingProjectId = uiState.syncingProjectId,
                                    dashboardStatusMessage = uiState.dashboardStatusMessage,
                                    onOpenProject = viewModel::openProject,
                                    onGitSyncProject = viewModel::gitSyncProject,
                                    onDeleteProject = viewModel::deleteProject,
                                    onCreateProject = viewModel::createProject,
                                    deletedCount = uiState.deletedProjects.size,
                                    onImportZip = { zipPickerLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed")) },
                                    onCloneGitHub = viewModel::openGitHubModal,
                                    onOpenTrashRecovery = viewModel::openTrashDialog,
                                    onOpenDeployment = viewModel::openDeploymentDialog,
                                    onImportDeviceFiles = { deviceFilesLauncher.launch(arrayOf("*/*")) },
                                    onImportDeviceFolder = { deviceFolderLauncher.launch(null) },
                                    onOpenWebIde = viewModel::openWebIdePreview,
                                    onOpenProjectSettings = { proj -> viewModel.openProjectSettings(proj) },
                                    onOpenDevToolbox = viewModel::openDevToolbox,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            NavigationTab.EDITOR -> {
                                EditorView(
                                    activeFile = uiState.activeFile,
                                    openTabs = uiState.openTabs,
                                    editorText = uiState.currentEditorText,
                                    settings = uiState.settings,
                                    isAutoSaving = uiState.isAutoSaving,
                                    saveStatusText = uiState.lastSaveStatus,
                                    suggestions = uiState.suggestions,
                                    showSuggestions = uiState.showSuggestions,
                                    onEditorTextChange = { viewModel.onEditorTextChange(it) },
                                    onSelectTab = viewModel::selectFile,
                                    onCloseTab = viewModel::closeTab,
                                    onSaveExplicitly = viewModel::saveActiveFileExplicitly,
                                    onTogglePreview = viewModel::togglePreview,
                                    onShareFile = { viewModel.shareActiveFile(context) },
                                    onInsertSnippet = viewModel::insertSnippet,
                                    targetLine = uiState.targetEditorLine,
                                    onTargetLineConsumed = viewModel::clearTargetEditorLine,
                                    onOpenProjectSearch = viewModel::toggleProjectSearch,
                                    onToggleWordWrap = {
                                        val s = uiState.settings
                                        viewModel.updateEditorPreferences(
                                            showLineNumbers = s.showLineNumbers,
                                            codeFolding = s.codeFoldingEnabled,
                                            wordWrap = !s.wordWrap,
                                            fontSize = s.fontSizeSp
                                        )
                                    },
                                    canUndo = uiState.canUndo,
                                    canRedo = uiState.canRedo,
                                    onUndo = viewModel::undoEditorChange,
                                    onRedo = viewModel::redoEditorChange,
                                    onFormatCode = viewModel::formatActiveFile,
                                    onOpenHistory = viewModel::openFileHistoryDialog,
                                    onOpenQuality = viewModel::openQualityDialog,
                                    issueCount = uiState.workspaceIssues.size,
                                    onLinkToDevice = {
                                        uiState.activeFile?.let { f ->
                                            filePendingSaveCopy = f
                                            saveCopyToDeviceLauncher.launch(f.name)
                                        }
                                    },
                                    isCopilotDrawerOpen = uiState.isCopilotDrawerOpen,
                                    copilotPromptInput = uiState.copilotPromptInput,
                                    isCopilotBusy = uiState.isCopilotBusy,
                                    copilotModeLabel = uiState.copilotModeLabel,
                                    copilotError = uiState.copilotError,
                                    copilotCompletion = uiState.copilotCompletion,
                                    copilotDiagnostics = uiState.copilotDiagnostics,
                                    copilotGeneration = uiState.copilotGeneration,
                                    onToggleCopilot = viewModel::toggleCopilotDrawer,
                                    onCopilotPromptChange = viewModel::updateCopilotPrompt,
                                    onRequestCopilotCompletion = viewModel::requestCopilotCompletion,
                                    onAcceptCopilotCompletion = viewModel::acceptCopilotCompletion,
                                    onDismissCopilotCompletion = viewModel::dismissCopilotCompletion,
                                    onRunCopilotBugScan = viewModel::runCopilotBugScan,
                                    onApplyCopilotBugFix = viewModel::applyCopilotBugFix,
                                    onRunCopilotGenerate = viewModel::runCopilotGenerate,
                                    onApplyCopilotGeneration = viewModel::applyCopilotGeneration,
                                    onDismissCopilotGeneration = viewModel::dismissCopilotGeneration,
                                    runConsoleState = uiState.runConsoleState,
                                    onRunFile = viewModel::runActiveFile,
                                    onRunStdinChange = viewModel::updateRunStdin,
                                    onClearRunConsole = viewModel::clearRunConsole,
                                    onCloseRunConsole = viewModel::closeRunConsole,
                                    onFixRunErrorWithAi = viewModel::debugLastRunErrorWithAi,
                                    onOpenSymbolOutline = viewModel::openSymbolOutline,
                                    onOpenSnippetLibrary = viewModel::openSnippetLibrary,
                                    onToggleLineComment = viewModel::toggleActiveFileLineComment,
                                    onDuplicateLine = viewModel::duplicateActiveFileLine,
                                    onToggleRunConsole = viewModel::toggleRunConsole,
                                    allWorkspaceFiles = uiState.files,
                                    hasUnsavedDiff = hasActiveUnsavedDiff,
                                    currentBranchName = uiState.currentBranchName,
                                    hasLinkedDeviceFolder = hasLinkedDeviceFolder,
                                    onOpenDiff = viewModel::openDiffDialog,
                                    onOpenGitTab = { viewModel.switchTab(NavigationTab.GIT) },
                                    onNewFile = {
                                        viewModel.switchTab(NavigationTab.EXPLORER)
                                        viewModel.startCreateFile(false)
                                    },
                                    onOpenDeviceFolder = { deviceFolderLauncher.launch(null) },
                                    onOpenDeviceFiles = { deviceFilesLauncher.launch(arrayOf("*/*")) },
                                    onOpenCommandPalette = viewModel::toggleCommandPalette,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            NavigationTab.EXPLORER -> {
                                FileExplorerView(
                                    files = uiState.files,
                                    directories = uiState.directories,
                                    activeFile = uiState.activeFile,
                                    activeProjectName = uiState.activeProject?.name ?: "LEREON WORKSPACE",
                                    searchQuery = uiState.searchQuery,
                                    dirtyFiles = uiState.dirtyFiles,
                                    isCreatingFileDialog = uiState.isCreatingFileDialog,
                                    isCreatingFolder = uiState.isCreatingFolder,
                                    newFileInput = uiState.newFileInput,
                                    renamingFile = uiState.renamingFile,
                                    renameInput = uiState.renameInput,
                                    deletingFile = uiState.deletingFile,
                                    onSearchChange = viewModel::setSearchQuery,
                                    onSelectFile = viewModel::selectFile,
                                    onToggleDirectoryExpanded = viewModel::toggleDirectoryExpanded,
                                    onOpenProjectsDashboard = { viewModel.switchTab(NavigationTab.PROJECTS) },
                                    onStartCreateFile = viewModel::startCreateFile,
                                    onCancelCreateFile = viewModel::cancelCreateFile,
                                    onNewFileInputChange = viewModel::updateNewFileInput,
                                    onConfirmCreateFile = viewModel::confirmCreateFile,
                                    onStartRename = viewModel::startRenameFile,
                                    onCancelRename = viewModel::cancelRenameFile,
                                    onRenameInputChange = viewModel::updateRenameInput,
                                    onConfirmRename = viewModel::confirmRenameFile,
                                    onStartDelete = viewModel::startDeleteFile,
                                    onCancelDelete = viewModel::cancelDeleteFile,
                                    onConfirmDelete = viewModel::confirmDeleteFile,
                                    onDuplicateFile = viewModel::duplicateFile,
                                    onToggleStar = viewModel::toggleStar,
                                    onShareFile = { file -> viewModel.shareFile(context, file) },
                                    onExportZip = { viewModel.exportWorkspaceZip(context) },
                                    onOpenProjectSearch = viewModel::toggleProjectSearch,
                                    onImportDeviceFiles = { deviceFilesLauncher.launch(arrayOf("*/*")) },
                                    onSaveCopyToDevice = { file ->
                                        filePendingSaveCopy = file
                                        saveCopyToDeviceLauncher.launch(file.name)
                                    },
                                    openTabs = uiState.openTabs,
                                    hasLinkedDeviceFolder = hasLinkedDeviceFolder,
                                    isRefreshingDeviceFolder = uiState.isRefreshingDeviceFolder,
                                    onOpenDeviceFolder = { deviceFolderLauncher.launch(null) },
                                    onRefreshDeviceFolder = { viewModel.refreshActiveProjectFromDeviceFolder(context) },
                                    onCloseTab = viewModel::closeTab,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            NavigationTab.GIT -> {
                                GitPanel(
                                    stagedFiles = uiState.stagedFiles,
                                    unstagedFiles = uiState.unstagedFiles,
                                    commits = uiState.gitCommits,
                                    unpushedCount = uiState.unpushedCount,
                                    commitMessage = uiState.commitMessage,
                                    isPushing = uiState.isPushingGit,
                                    onCommitMessageChange = viewModel::setCommitMessage,
                                    onStageFile = viewModel::stageFile,
                                    onUnstageFile = viewModel::unstageFile,
                                    onStageAll = viewModel::stageAll,
                                    onUnstageAll = viewModel::unstageAll,
                                    onCommit = viewModel::commitGitChanges,
                                    onPush = viewModel::pushGitCommits,
                                    onRevertFile = viewModel::revertFile,
                                    onSelectFile = viewModel::selectFile,
                                    branches = uiState.gitBranches,
                                    currentBranchName = uiState.currentBranchName,
                                    onCreateBranch = viewModel::createGitBranch,
                                    onSwitchBranch = viewModel::switchGitBranch,
                                    onDeleteBranch = viewModel::deleteGitBranch,
                                    githubUsername = uiState.settings.githubUsername,
                                    githubRepos = uiState.githubRepos,
                                    onOpenGitHubActions = viewModel::openGitHubModal,
                                    onGenerateReadme = viewModel::generateReadmeFile,
                                    onPushFileToGitHub = viewModel::pushFileToGitHub,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            NavigationTab.AI -> {
                                AiAssistantPanel(
                                    messages = uiState.chatMessages,
                                    isLoading = uiState.isAiLoading,
                                    activeFile = uiState.activeFile,
                                    settings = uiState.settings,
                                    workspaceIssuesCount = uiState.workspaceIssues.size,
                                    onSendMessage = viewModel::dispatchPromptByMode,
                                    onClearChat = viewModel::clearAiChat,
                                    onInsertCode = viewModel::insertAiCode,
                                    onReplaceCode = viewModel::replaceAiCode,
                                    onOpenAiSettings = viewModel::toggleSettings,
                                    onScanAndFixProject = viewModel::scanAndFixWorkspaceIssues,
                                    onToggleAutoApply = viewModel::updateAiAutoApply,
                                    onApplyAction = viewModel::applyAiAction,
                                    selectedRole = uiState.selectedAgentRole,
                                    onSelectRole = viewModel::selectAgentRole,
                                    telemetry = uiState.aiTelemetry,
                                    onOpenProjectMemory = viewModel::openProjectMemoryDialog,
                                    agentProgress = uiState.agentProgress,
                                    onCancelAgentTask = viewModel::cancelAiAgentTask,
                                    multiAiMode = uiState.multiAiMode,
                                    onSelectMultiAiMode = viewModel::setMultiAiMode,
                                    selectedTeamRoles = uiState.selectedTeamRoles,
                                    onToggleTeamRole = viewModel::toggleTeamRole,
                                    selectedArenaSlots = uiState.selectedArenaSlots,
                                    onToggleArenaContender = viewModel::toggleArenaContender,
                                    multiAiRunState = uiState.multiAiRunState,
                                    onApplyBranchAction = viewModel::applyMultiAiBranchAction,
                                    onClearMultiAiRun = viewModel::clearMultiAiRun,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            NavigationTab.TERMINAL -> {
                                val activeSess = uiState.terminalSessions.find { it.id == uiState.activeTerminalSessionId }
                                TerminalPanel(
                                    terminalLines = uiState.terminalLines,
                                    terminalInput = uiState.terminalInput,
                                    onInputChange = viewModel::updateTerminalInput,
                                    onExecuteCommand = viewModel::executeTerminalCommand,
                                    onCloseTerminal = { viewModel.switchTab(NavigationTab.EDITOR) },
                                    onHistoryUp = viewModel::historyPrevious,
                                    onHistoryDown = viewModel::historyNext,
                                    availableFiles = uiState.files.filter { !it.isFolder }.map { it.name },
                                    workingDirectory = uiState.terminalWorkingDir,
                                    isRunning = uiState.isTerminalRunning,
                                    onStopProcess = viewModel::stopTerminalProcess,
                                    sessions = uiState.terminalSessions,
                                    activeSessionId = uiState.activeTerminalSessionId,
                                    onSelectSession = viewModel::selectTerminalSession,
                                    onNewSession = viewModel::createNewTerminalSession,
                                    onCloseSession = viewModel::closeTerminalSession,
                                    envCount = activeSess?.envVars?.size ?: 3,
                                    isExpanded = uiState.isTerminalExpanded,
                                    onToggleExpand = viewModel::toggleTerminalExpanded,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
        }

            FloatingCompanionOverlay(
                state = uiState.companionState,
                settings = uiState.settings,
                isOnline = uiState.syncStatus.isOnline,
                is3DDetected = CompanionContextBuilder.detectIs3DWorkspace(
                    files = uiState.files,
                    activeFile = uiState.activeFile
                ),
                onToggleExpanded = viewModel::toggleCompanionExpanded,
                onMinimize = viewModel::minimizeCompanion,
                onHide = viewModel::hideCompanion,
                onRestore = viewModel::restoreCompanion,
                onPositionChanged = viewModel::updateCompanionPosition,
                onSendMessage = viewModel::sendCompanionMessage,
                onToggleContextAccess = viewModel::toggleCompanionContextAccess,
                onSelectContextMode = viewModel::setCompanionContextMode,
                onClearHistory = viewModel::clearCompanionChat,
                onOpenAiSettings = { viewModel.openSettings(SettingsSection.AI_MODELS) },
                onApplyAction = viewModel::applyCompanionAction
            )

            if (uiState.isPreviewOpen) {
                CodePreviewDialog(
                    file = uiState.activeFile,
                    allFiles = uiState.files,
                    showConsoleByDefault = uiState.settings.extLiveConsole,
                    onDismiss = viewModel::togglePreview,
                    onShare = { viewModel.shareActiveFile(context) }
                )
            }

            if (uiState.isSettingsOpen) {
                SettingsDialog(
                    settings = uiState.settings,
                    onDismiss = viewModel::toggleSettings,
                    onUpdateThemeColors = viewModel::updateThemeColors,
                    onUpdateThemeSettings = viewModel::updateThemeSettings,
                    onUpdateAutoSave = viewModel::updateAutoSave,
                    onUpdateAutoSaveDebounce = viewModel::updateAutoSaveDebounce,
                    onUpdateEditorPreferences = viewModel::updateEditorPreferences,
                    onUpdateAiConfig = viewModel::updateAiConfig,
                    onSaveProviderCredentialOnly = viewModel::saveProviderCredentialOnly,
                    onUpdateSyntaxHighlighting = viewModel::updateSyntaxHighlighting,
                    onUpdateCloudSync = viewModel::updateCloudSync,
                    onTriggerManualSync = viewModel::triggerManualSync,
                    onPullFromCloud = viewModel::pullFromCloud,
                    syncStatus = uiState.syncStatus,
                    signedInName = resolvedDisplayName,
                    signedInEmail = resolvedEmail,
                    signedInPhotoUrl = resolvedPhotoUrl,
                    isEmailVerified = isEmailVerified,
                    authProvider = uiState.authProvider,
                    isFirebaseBacked = uiState.isFirebaseBacked,
                    profileSyncError = profileSyncError,
                    isAdmin = uiState.isAdmin,
                    githubRepos = uiState.githubRepos,
                    isLinkingGitHub = uiState.isLinkingGitHub,
                    githubStatusMessage = uiState.githubStatusMessage,
                    initialSection = uiState.initialSettingsSection,
                    onLinkGitHubToken = viewModel::linkGitHubToken,
                    onDisconnectGitHub = viewModel::disconnectGitHub,
                    onRefreshGitHubRepos = viewModel::refreshGitHubRepos,
                    onSendPasswordReset = onSendPasswordReset,
                    onSendVerificationEmail = onSendVerificationEmail,
                    signedInOtpChallenge = signedInOtpChallenge,
                    signedInOtpVerifiedForReset = signedInOtpVerifiedForReset,
                    onVerifySignedInOtp = onVerifySignedInOtp,
                    onUpdateSignedInPassword = onUpdateSignedInPassword,
                    onSaveOtpMailerConfig = viewModel::updateOtpMailerConfig,
                    onDeleteAccount = onDeleteAccount,
                    onOpenLegalPolicy = viewModel::openLegalDialog,
                    onOpenSetupGuide = viewModel::openSetupGuide,
                    onOpenSupport = viewModel::openSupportDialog,
                    onOpenAdminBackend = viewModel::openAdminBackend,
                    onOpenPermissionsPrompt = onOpenPermissionsPrompt,
                    onSignOut = onSignOut,
                    onUpdateAiRouting = viewModel::updateAiRoutingPreferences,
                    onTestAiConnection = viewModel::testAiConnection,
                    aiTestResult = uiState.aiConnectionTestResult,
                    isTestingAiConnection = uiState.isTestingAiConnection
                )
            }

            if (uiState.isProjectSearchOpen) {
                ProjectSearchDialog(
                    files = uiState.files,
                    onDismiss = viewModel::closeProjectSearch,
                    onNavigateToMatch = viewModel::navigateToProjectMatch,
                    onReplaceInFile = viewModel::replaceInSingleFile,
                    onReplaceAll = viewModel::replaceAllInProject
                )
            }

            if (uiState.isSetupGuideOpen) {
                SetupGuideDialog(
                    signedInEmail = signedInEmail,
                    isAdmin = uiState.isAdmin,
                    onDismiss = viewModel::dismissSetupGuide,
                    onOpenAccountSettings = { viewModel.openSettings(SettingsSection.ACCOUNT) },
                    onOpenFeedback = viewModel::openSupportDialog
                )
            }

            if (uiState.isSupportDialogOpen) {
                SupportFeedbackDialog(
                    myTickets = uiState.myFeedbackTickets,
                    isSubmitting = uiState.isSubmittingFeedback,
                    statusMessage = uiState.supportStatusMessage,
                    onSubmitTicket = viewModel::submitSupportTicket,
                    onDismiss = viewModel::closeSupportDialog
                )
            }

            if (uiState.isAdminBackendOpen && uiState.isAdmin) {
                AdminBackendDialog(
                    currentUid = uiState.signedInUid,
                    isSuperAdmin = uiState.isSuperAdmin,
                    globalConfig = uiState.globalConfig,
                    users = uiState.adminUsers,
                    admins = uiState.adminMembers,
                    announcements = uiState.adminAllAnnouncements,
                    feedbackTickets = uiState.adminAllFeedback,
                    auditLogs = uiState.adminAuditLogs,
                    inspectedUser = uiState.inspectedUser,
                    inspectedUserFiles = uiState.inspectedUserFiles,
                    isLoadingUserFiles = uiState.isLoadingUserFiles,
                    adminStatusMessage = uiState.adminStatusMessage,
                    onDismiss = viewModel::closeAdminBackend,
                    onSaveGlobalConfig = viewModel::saveAdminGlobalConfig,
                    onUpdateUserStatus = viewModel::updateUserStatus,
                    onGrantAdmin = viewModel::grantAdminRole,
                    onRevokeAdmin = viewModel::revokeAdminRole,
                    onDeleteUser = viewModel::deleteAdminUser,
                    onSendPasswordReset = onSendPasswordReset,
                    onInspectUserFiles = viewModel::inspectUserCloudFiles,
                    onCloseInspectFiles = viewModel::closeInspectUserFiles,
                    onCreateAnnouncement = viewModel::createAdminAnnouncement,
                    onToggleAnnouncementActive = viewModel::toggleAdminAnnouncement,
                    onDeleteAnnouncement = viewModel::deleteAdminAnnouncement,
                    onUpdateFeedback = viewModel::updateFeedbackTicket,
                    onExportReport = { format, useShareSheet ->
                        val suggested = AdminAnalyticsEngine.suggestedFileName(format)
                        if (useShareSheet) {
                            runCatching {
                                val (_, content) = viewModel.buildAdminReportExport(format)
                                val outFile = File(context.cacheDir, suggested)
                                outFile.writeText(content, Charsets.UTF_8)
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    outFile
                                )
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = format.mimeType
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    putExtra(Intent.EXTRA_SUBJECT, "Lereon Studio ${format.label}")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share Admin Report"))
                            }.onSuccess {
                                viewModel.recordAdminReportExport(format, "Share Sheet")
                            }
                        } else {
                            pendingAdminExportFormat = format
                            adminReportSaveLauncher.launch(suggested)
                        }
                    }
                )
            }

            if (uiState.isCommandPaletteOpen) {
                CommandPaletteDialog(
                    files = uiState.files,
                    onDismiss = viewModel::toggleCommandPalette,
                    onSelectFile = viewModel::selectFile,
                    onFormatActiveFile = viewModel::formatActiveFile,
                    onOpenQualitySuite = viewModel::openQualityDialog,
                    onOpenExtensions = viewModel::openExtensionsDialog,
                    onOpenProjectMemory = viewModel::openProjectMemoryDialog,
                    onOpenFileHistory = viewModel::openFileHistoryDialog,
                    onOpenTrashRecovery = viewModel::openTrashDialog,
                    onOpenDeployment = viewModel::openDeploymentDialog,
                    onOpenGitHubWorkspace = viewModel::openGitHubModal,
                    onNewTerminalSession = {
                        viewModel.createNewTerminalSession()
                        viewModel.switchTab(NavigationTab.TERMINAL)
                    },
                    onOpenProjectSearch = viewModel::toggleProjectSearch,
                    onOpenSettings = viewModel::toggleSettings,
                    onOpenDevToolbox = viewModel::openDevToolbox,
                    onOpenProjectSettings = { viewModel.openProjectSettings() },
                    onRunActiveFile = viewModel::runActiveFile,
                    onToggleRunConsole = viewModel::toggleRunConsole,
                    onOpenSymbolOutline = viewModel::openSymbolOutline,
                    onOpenSnippetLibrary = viewModel::openSnippetLibrary,
                    activeLanguage = uiState.activeFile?.language ?: CodeLanguage.TEXT,
                    editorText = uiState.currentEditorText,
                    onJumpToLine = viewModel::jumpToEditorLine,
                    onOpenDeviceFolder = { deviceFolderLauncher.launch(null) },
                    onOpenDeviceFiles = { deviceFilesLauncher.launch(arrayOf("*/*")) },
                    onRefreshDeviceFolder = { viewModel.refreshActiveProjectFromDeviceFolder(context) },
                    hasLinkedDeviceFolder = !uiState.activeProject?.deviceTreeUri.isNullOrBlank(),
                    onOpenDiff = viewModel::openDiffDialog,
                    hasActiveFile = uiState.activeFile != null
                )
            }

            if (uiState.isDiffDialogOpen && uiState.activeFile != null) {
                val active = uiState.activeFile!!
                CodeDiffDialog(
                    filePath = active.path,
                    baselineText = uiState.savedBaselineByFileId[active.id] ?: active.content,
                    currentText = uiState.currentEditorText,
                    onRevertToBaseline = viewModel::revertActiveFileToBaseline,
                    onDismiss = viewModel::closeDiffDialog
                )
            }

            if (uiState.isSymbolOutlineOpen && uiState.activeFile != null) {
                val active = uiState.activeFile!!
                val symbols = remember(uiState.currentEditorText, active.language) {
                    SymbolOutlineEngine.extractSymbols(uiState.currentEditorText, active.language)
                }
                SymbolOutlineDialog(
                    fileName = active.name,
                    language = active.language,
                    symbols = symbols,
                    onSelectSymbolLine = viewModel::jumpToEditorLine,
                    onDismiss = viewModel::closeSymbolOutline
                )
            }

            if (uiState.isSnippetLibraryOpen) {
                SnippetLibraryDialog(
                    language = uiState.activeFile?.language ?: CodeLanguage.PYTHON,
                    onInsertSnippet = viewModel::insertSnippet,
                    onDismiss = viewModel::closeSnippetLibrary
                )
            }

            if (uiState.isQualityDialogOpen) {
                QualityTestDialog(
                    report = uiState.qualityReport,
                    onRunTests = viewModel::runQualitySuite,
                    onNavigateToIssue = viewModel::navigateToCodeIssue,
                    onDebugWithCopilot = viewModel::debugIssueWithCopilot,
                    onFixAllWithAi = {
                        viewModel.switchTab(NavigationTab.AI)
                        viewModel.scanAndFixWorkspaceIssues()
                    },
                    onDismiss = viewModel::closeQualityDialog
                )
            }

            if (uiState.isExtensionsDialogOpen) {
                ExtensionsDialog(
                    settings = uiState.settings,
                    onUpdateExtensions = viewModel::updateExtensionToggles,
                    onDismiss = viewModel::closeExtensionsDialog
                )
            }

            if (uiState.isMemoryDialogOpen) {
                ProjectMemoryDialog(
                    intelligenceReport = viewModel.currentIntelligenceReport(),
                    memory = uiState.projectMemory,
                    onSaveMemory = viewModel::saveProjectMemory,
                    onDismiss = viewModel::closeProjectMemoryDialog
                )
            }

            if (uiState.isTrashDialogOpen) {
                TrashRecoveryDialog(
                    deletedProjects = uiState.deletedProjects,
                    onRestore = viewModel::restoreTrashProject,
                    onPurge = viewModel::purgeTrashProject,
                    onDismiss = viewModel::closeTrashDialog
                )
            }

            if (uiState.isFileHistoryDialogOpen) {
                FileHistoryDialog(
                    activeFile = uiState.activeFile,
                    snapshots = uiState.fileHistory,
                    onRestoreSnapshot = viewModel::restoreFileHistoryVersion,
                    onDismiss = viewModel::closeFileHistoryDialog
                )
            }

            if (uiState.isDeploymentDialogOpen) {
                DeploymentDialog(
                    summary = viewModel.currentDeploymentSummary(),
                    statusMessage = uiState.deploymentStatusMessage,
                    onExportWebDist = { viewModel.shareWebDist(context) },
                    onExportWebIdeForPc = { viewModel.shareWebIdeForPc(context) },
                    onPreviewWebIde = viewModel::openWebIdePreview,
                    onExportProjectZip = { viewModel.exportWorkspaceZip(context) },
                    onImportZip = { zipPickerLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed")) },
                    onExportApk = { viewModel.shareInstalledApk(context) },
                    onDismiss = viewModel::closeDeploymentDialog
                )
            }

            if (uiState.isWebIdePreviewOpen) {
                WebIdePreviewDialog(
                    onExportForPc = { viewModel.shareWebIdeForPc(context) },
                    onDismiss = viewModel::closeWebIdePreview
                )
            }

            if (uiState.isGitHubModalOpen) {
                GitHubWorkspaceDialog(
                    githubUsername = uiState.settings.githubUsername,
                    githubRepos = uiState.githubRepos,
                    isBusy = uiState.isLinkingGitHub,
                    statusMessage = uiState.githubStatusMessage,
                    onCloneRepo = viewModel::cloneGitHubRepo,
                    onCreateRepo = viewModel::createGitHubRepo,
                    onOpenAccountSettings = { viewModel.openSettings(SettingsSection.ACCOUNT) },
                    onDismiss = viewModel::closeGitHubModal
                )
            }

            if (uiState.isLegalDialogOpen) {
                LegalPolicyDialog(
                    initialTab = uiState.legalDialogInitialTab,
                    onDismiss = viewModel::closeLegalDialog
                )
            }

            if (uiState.isDevToolboxOpen) {
                DevToolboxDialog(
                    initialInput = uiState.currentEditorText,
                    hasActiveFile = uiState.activeFile != null,
                    onInsertIntoEditor = viewModel::insertAiCode,
                    onDismiss = viewModel::closeDevToolbox
                )
            }

            if (uiState.isProjectSettingsOpen) {
                ProjectSettingsDialog(
                    project = uiState.editingProjectTarget ?: uiState.activeProject,
                    intelligence = viewModel.currentIntelligenceReport(),
                    dependencies = viewModel.currentProjectDependencies(),
                    qualityReport = uiState.qualityReport,
                    branches = uiState.gitBranches,
                    settings = uiState.settings,
                    onSaveMetadata = viewModel::saveProjectSettings,
                    onSwitchBranch = viewModel::switchGitBranch,
                    onRunQualitySuite = viewModel::openQualityDialog,
                    onOpenDeployment = viewModel::openDeploymentDialog,
                    onDismiss = viewModel::closeProjectSettings
                )
            }

            if (showAccountProfileDialog) {
                AccountProfileDialog(
                    displayName = resolvedDisplayName,
                    email = resolvedEmail,
                    photoUrl = resolvedPhotoUrl,
                    authProvider = uiState.authProvider,
                    isFirebaseBacked = uiState.isFirebaseBacked,
                    profileSyncError = profileSyncError ?: uiState.cloudErrorMessage,
                    onRetryProfileSync = onRetryProfileSync,
                    onOpenAccountSettings = {
                        showAccountProfileDialog = false
                        viewModel.openSettings(SettingsSection.ACCOUNT)
                    },
                    onSignOut = {
                        showAccountProfileDialog = false
                        onSignOut()
                    },
                    onDismiss = { showAccountProfileDialog = false }
                )
            }
        }
    }
}

@Composable
private fun AccountProfileDialog(
    displayName: String,
    email: String,
    photoUrl: String,
    authProvider: String,
    isFirebaseBacked: Boolean,
    profileSyncError: String?,
    onRetryProfileSync: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "Signed-In Account",
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("account_profile_dialog"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                            .border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                    ) {
                        Text(
                            text = displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "L",
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (photoUrl.isNotBlank()) {
                            AsyncImage(
                                model = photoUrl,
                                contentDescription = "Signed-in profile avatar",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(CircleShape)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayName.ifBlank { "Lereon Developer" },
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        if (email.isNotBlank()) {
                            Text(
                                text = email,
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "${authProvider.uppercase()} • ${if (isFirebaseBacked) "Firestore Synced" else "Local Session"}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                if (!profileSyncError.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(profileSyncError, color = MaterialTheme.colorScheme.onErrorContainer, fontSize = 11.sp)
                            TextButton(onClick = onRetryProfileSync, contentPadding = PaddingValues(0.dp)) {
                                Text("Retry Firestore Save", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp)
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onOpenAccountSettings,
                    modifier = Modifier.fillMaxWidth().testTag("profile_dialog_settings_btn")
                ) {
                    Text("Account & GitHub Settings")
                }

                Button(
                    onClick = onSignOut,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("profile_dialog_sign_out_btn")
                ) {
                    Text("Sign out", fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = MaterialTheme.colorScheme.primary)
            }
        }
    )
}

package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.FileEntity
import com.example.data.local.ProjectEntity
import com.example.model.GitStatus
import com.example.ui.theme.LereonIcons
import com.example.util.ExternalLinks
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class DashboardSortMode(val label: String) {
    RECENT("Recent First"),
    NAME("Name (A–Z)")
}

@Composable
fun ProjectDashboardScreen(
    projects: List<ProjectEntity>,
    allFilesUnfiltered: List<FileEntity>,
    isSyncingProjectId: Long? = null,
    dashboardStatusMessage: String? = null,
    onOpenProject: (ProjectEntity) -> Unit,
    onGitSyncProject: (ProjectEntity) -> Unit,
    onDeleteProject: (ProjectEntity) -> Unit,
    onCreateProject: (name: String, description: String, template: String) -> Unit,
    deletedCount: Int = 0,
    onImportZip: () -> Unit = {},
    onCloneGitHub: () -> Unit = {},
    onOpenTrashRecovery: () -> Unit = {},
    onOpenDeployment: () -> Unit = {},
    onImportDeviceFiles: () -> Unit = {},
    onImportDeviceFolder: () -> Unit = {},
    onOpenWebIde: () -> Unit = {},
    onOpenProjectSettings: (ProjectEntity) -> Unit = {},
    onOpenDevToolbox: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(DashboardSortMode.RECENT) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showHeaderMoreMenu by remember { mutableStateOf(false) }
    var showFabMenu by remember { mutableStateOf(false) }
    var projectPendingDelete by remember { mutableStateOf<ProjectEntity?>(null) }

    val dateFormatter = remember { SimpleDateFormat("MMM d", Locale.getDefault()) }

    val filteredProjects = remember(projects, searchQuery, sortMode) {
        val base = if (searchQuery.isBlank()) projects
        else projects.filter {
            it.name.contains(searchQuery, ignoreCase = true) ||
                it.description.contains(searchQuery, ignoreCase = true) ||
                it.activeBranch.contains(searchQuery, ignoreCase = true)
        }
        when (sortMode) {
            DashboardSortMode.RECENT -> base.sortedByDescending { it.updatedAt }
            DashboardSortMode.NAME -> base.sortedBy { it.name.lowercase() }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Minimalist Workspace Header (TrebEdit style)
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Workspace",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${projects.size} project(s) • Device & Cloud Ready",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                sortMode = if (sortMode == DashboardSortMode.RECENT) {
                                    DashboardSortMode.NAME
                                } else {
                                    DashboardSortMode.RECENT
                                }
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("dashboard_sort_btn")
                        ) {
                            Icon(
                                imageVector = LereonIcons.Tune,
                                contentDescription = "Sort: ${sortMode.label}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { showHeaderMoreMenu = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("dashboard_more_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "Workspace Options",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(21.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showHeaderMoreMenu,
                                onDismissRequest = { showHeaderMoreMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("New Room Project") },
                                    leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                                    onClick = {
                                        showHeaderMoreMenu = false
                                        showCreateDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Bring File(s) from Device") },
                                    leadingIcon = { Icon(LereonIcons.NoteAdd, contentDescription = null) },
                                    onClick = {
                                        showHeaderMoreMenu = false
                                        onImportDeviceFiles()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Open Folder from Device") },
                                    leadingIcon = { Icon(LereonIcons.FolderOpen, contentDescription = null) },
                                    onClick = {
                                        showHeaderMoreMenu = false
                                        onImportDeviceFolder()
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Import ZIP Archive") },
                                    leadingIcon = { Icon(LereonIcons.Archive, contentDescription = null) },
                                    onClick = {
                                        showHeaderMoreMenu = false
                                        onImportZip()
                                    },
                                    modifier = Modifier.testTag("dashboard_import_zip_btn")
                                )
                                DropdownMenuItem(
                                    text = { Text("Clone GitHub Repo") },
                                    leadingIcon = { Icon(LereonIcons.Hub, contentDescription = null) },
                                    onClick = {
                                        showHeaderMoreMenu = false
                                        onCloneGitHub()
                                    },
                                    modifier = Modifier.testTag("dashboard_clone_repo_btn")
                                )
                                DropdownMenuItem(
                                    text = { Text("Trash Recovery ($deletedCount)") },
                                    leadingIcon = { Icon(LereonIcons.History, contentDescription = null) },
                                    onClick = {
                                        showHeaderMoreMenu = false
                                        onOpenTrashRecovery()
                                    },
                                    modifier = Modifier.testTag("dashboard_trash_btn")
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Web Edition (PC / Browser)") },
                                    leadingIcon = { Icon(LereonIcons.Dashboard, contentDescription = null) },
                                    onClick = {
                                        showHeaderMoreMenu = false
                                        onOpenWebIde()
                                    },
                                    modifier = Modifier.testTag("dashboard_web_ide_btn")
                                )
                                DropdownMenuItem(
                                    text = { Text("Deploy & Export") },
                                    leadingIcon = { Icon(LereonIcons.CloudUpload, contentDescription = null) },
                                    onClick = {
                                        showHeaderMoreMenu = false
                                        onOpenDeployment()
                                    },
                                    modifier = Modifier.testTag("dashboard_deploy_btn")
                                )
                                DropdownMenuItem(
                                    text = { Text("lereontech.netlify.app") },
                                    leadingIcon = { Icon(LereonIcons.Public, contentDescription = null) },
                                    onClick = {
                                        showHeaderMoreMenu = false
                                        ExternalLinks.openLereonWebsite(context)
                                    },
                                    modifier = Modifier.testTag("dashboard_website_link")
                                )
                            }
                        }
                    }
                }
            }

            // Minimalist Pill Search Bar (matching TrebEdit screenshot)
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Search : ",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Enter title... e.g portfolio",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dashboard_search_input")
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear Search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { searchQuery = "" }
                        )
                    }
                }
            }

            // Minimalist Quick Actions Pill Bar
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    AssistChip(
                        onClick = { showCreateDialog = true },
                        label = { Text("New", fontSize = 11.sp) },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp)) },
                        modifier = Modifier.height(30.dp).testTag("quick_action_new")
                    )
                }
                item {
                    AssistChip(
                        onClick = onImportDeviceFiles,
                        label = { Text("Bring Files", fontSize = 11.sp) },
                        leadingIcon = { Icon(LereonIcons.NoteAdd, contentDescription = null, modifier = Modifier.size(14.dp)) },
                        modifier = Modifier.height(30.dp).testTag("quick_action_bring_files")
                    )
                }
                item {
                    AssistChip(
                        onClick = onImportDeviceFolder,
                        label = { Text("Open Folder", fontSize = 11.sp) },
                        leadingIcon = { Icon(LereonIcons.FolderOpen, contentDescription = null, modifier = Modifier.size(14.dp)) },
                        modifier = Modifier.height(30.dp).testTag("quick_action_open_folder")
                    )
                }
                item {
                    AssistChip(
                        onClick = onImportZip,
                        label = { Text("Import ZIP", fontSize = 11.sp) },
                        leadingIcon = { Icon(LereonIcons.Archive, contentDescription = null, modifier = Modifier.size(14.dp)) },
                        modifier = Modifier.height(30.dp)
                    )
                }
                item {
                    AssistChip(
                        onClick = onCloneGitHub,
                        label = { Text("Clone Repo", fontSize = 11.sp) },
                        leadingIcon = { Icon(LereonIcons.Hub, contentDescription = null, modifier = Modifier.size(14.dp)) },
                        modifier = Modifier.height(30.dp)
                    )
                }
                item {
                    AssistChip(
                        onClick = onOpenDevToolbox,
                        label = { Text("Dev Toolbox", fontSize = 11.sp) },
                        leadingIcon = { Icon(LereonIcons.Tune, contentDescription = null, modifier = Modifier.size(14.dp)) },
                        modifier = Modifier.height(30.dp).testTag("quick_action_dev_toolbox")
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))

            if (!dashboardStatusMessage.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = dashboardStatusMessage,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }

            if (filteredProjects.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = LereonIcons.FolderCopy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                            modifier = Modifier.size(52.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (searchQuery.isNotBlank()) "No projects matching '$searchQuery'" else "Your Workspace is Clean",
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (searchQuery.isNotBlank()) {
                                "Try another project title or branch keyword."
                            } else {
                                "Only projects or files you create or bring from your device appear here."
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                        )
                        if (searchQuery.isBlank()) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { showCreateDialog = true },
                                    modifier = Modifier.testTag("empty_new_project_btn")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("New Project", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = onImportDeviceFiles,
                                    modifier = Modifier.testTag("empty_bring_files_btn")
                                ) {
                                    Icon(LereonIcons.NoteAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Bring Files", fontSize = 12.sp)
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TextButton(onClick = onImportDeviceFolder) {
                                    Text("Open Folder", fontSize = 11.sp)
                                }
                                TextButton(onClick = onImportZip) {
                                    Text("Import ZIP", fontSize = 11.sp)
                                }
                                TextButton(onClick = onCloneGitHub) {
                                    Text("Clone GitHub", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 88.dp)
                ) {
                    items(filteredProjects, key = { it.id }) { project ->
                        val projectFiles = remember(allFilesUnfiltered, project.id) {
                            allFilesUnfiltered.filter { it.projectId == project.id && !it.isFolder }
                        }
                        val previewNames = remember(projectFiles) {
                            projectFiles.take(5).joinToString(", ") { it.name }
                        }
                        val dirtyCount = remember(projectFiles) {
                            projectFiles.count { it.gitStatus != GitStatus.COMMITTED.name }
                        }
                        val isSyncingThis = isSyncingProjectId == project.id

                        MinimalWorkspaceProjectRow(
                            project = project,
                            fileCount = projectFiles.size,
                            previewNames = previewNames,
                            dirtyCount = dirtyCount,
                            updatedLabel = dateFormatter.format(Date(project.updatedAt)),
                            isSyncing = isSyncingThis,
                            onOpen = { onOpenProject(project) },
                            onGitSync = { onGitSyncProject(project) },
                            onSettings = { onOpenProjectSettings(project) },
                            onDelete = { projectPendingDelete = project }
                        )
                    }
                }
            }
        }

        // Bottom-Right Circular + FAB (TrebEdit style, opens quick creation/import choices)
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
        ) {
            FloatingActionButton(
                onClick = { showFabMenu = true },
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("dashboard_new_project_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "New Project or Bring Device File"
                )
            }

            DropdownMenu(
                expanded = showFabMenu,
                onDismissRequest = { showFabMenu = false }
            ) {
                DropdownMenuItem(
                    text = { Text("New Room Project") },
                    leadingIcon = { Icon(LereonIcons.CreateNewFolder, contentDescription = null) },
                    onClick = {
                        showFabMenu = false
                        showCreateDialog = true
                    },
                    modifier = Modifier.testTag("fab_new_project_item")
                )
                DropdownMenuItem(
                    text = { Text("Bring File(s) from Device") },
                    leadingIcon = { Icon(LereonIcons.NoteAdd, contentDescription = null) },
                    onClick = {
                        showFabMenu = false
                        onImportDeviceFiles()
                    },
                    modifier = Modifier.testTag("fab_bring_device_files_item")
                )
                DropdownMenuItem(
                    text = { Text("Open Folder from Device") },
                    leadingIcon = { Icon(LereonIcons.FolderOpen, contentDescription = null) },
                    onClick = {
                        showFabMenu = false
                        onImportDeviceFolder()
                    },
                    modifier = Modifier.testTag("fab_open_device_folder_item")
                )
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("Import ZIP Archive") },
                    leadingIcon = { Icon(LereonIcons.Archive, contentDescription = null) },
                    onClick = {
                        showFabMenu = false
                        onImportZip()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Clone GitHub Repo") },
                    leadingIcon = { Icon(LereonIcons.Hub, contentDescription = null) },
                    onClick = {
                        showFabMenu = false
                        onCloneGitHub()
                    }
                )
            }
        }
    }

    if (showCreateDialog) {
        CreateProjectDialog(
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, desc, template ->
                showCreateDialog = false
                onCreateProject(name, desc, template)
            }
        )
    }

    projectPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { projectPendingDelete = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text("Delete Project?", fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "Delete '${target.name}'? A recovery snapshot will be kept in Trash before permanent removal."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        projectPendingDelete = null
                        onDeleteProject(target)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_project_btn")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { projectPendingDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun MinimalWorkspaceProjectRow(
    project: ProjectEntity,
    fileCount: Int,
    previewNames: String,
    dirtyCount: Int,
    updatedLabel: String,
    isSyncing: Boolean,
    onOpen: () -> Unit,
    onGitSync: () -> Unit,
    onSettings: () -> Unit,
    onDelete: () -> Unit
) {
    var rowMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("project_card_${project.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen)
                .padding(start = 18.dp, end = 6.dp, top = 12.dp, bottom = 12.dp)
                .testTag("project_open_${project.id}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(contentAlignment = Alignment.TopEnd) {
                Icon(
                    imageVector = LereonIcons.Folder,
                    contentDescription = null,
                    tint = if (project.isActive) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(28.dp)
                )
                if (project.isActive) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = project.name,
                        fontSize = 15.sp,
                        fontWeight = if (project.isActive) FontWeight.SemiBold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isSyncing) {
                        Spacer(modifier = Modifier.width(8.dp))
                        CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp)
                    } else if (dirtyCount > 0) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "• $dirtyCount modified",
                            fontSize = 10.sp,
                            color = Color(0xFFFFB74D)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                val subtitle = buildString {
                    append("Files ($fileCount)")
                    if (previewNames.isNotBlank()) {
                        append(" - $previewNames")
                    } else {
                        append(" • $updatedLabel")
                    }
                }
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = Color(0xFF4CAF7D),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box {
                IconButton(
                    onClick = { rowMenuExpanded = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("project_menu_${project.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Project Actions",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(19.dp)
                    )
                }

                DropdownMenu(
                    expanded = rowMenuExpanded,
                    onDismissRequest = { rowMenuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Open Workspace") },
                        leadingIcon = { Icon(LereonIcons.FolderOpen, contentDescription = null) },
                        onClick = {
                            rowMenuExpanded = false
                            onOpen()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(if (isSyncing) "Syncing..." else "Git Sync (${project.activeBranch})") },
                        leadingIcon = { Icon(LereonIcons.Sync, contentDescription = null) },
                        enabled = !isSyncing,
                        onClick = {
                            rowMenuExpanded = false
                            onGitSync()
                        },
                        modifier = Modifier.testTag("project_git_sync_${project.id}")
                    )
                    DropdownMenuItem(
                        text = { Text("Project Settings") },
                        leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        onClick = {
                            rowMenuExpanded = false
                            onSettings()
                        },
                        modifier = Modifier.testTag("project_settings_${project.id}")
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Delete Project", color = Color(0xFFFF8A80)) },
                        leadingIcon = { Icon(LereonIcons.DeleteOutline, contentDescription = null, tint = Color(0xFFFF8A80)) },
                        onClick = {
                            rowMenuExpanded = false
                            onDelete()
                        },
                        modifier = Modifier.testTag("project_delete_${project.id}")
                    )
                }
            }
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
            modifier = Modifier.padding(start = 62.dp, end = 16.dp)
        )
    }
}

@Composable
private fun CreateProjectDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, description: String, template: String) -> Unit
) {
    var projectName by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var selectedTemplate by remember { mutableStateOf("Empty Workspace") }
    val templates = listOf("Empty Workspace", "HTML / Web", "Kotlin Compose", "Python")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text("Create New Room Project", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = projectName,
                    onValueChange = { projectName = it },
                    label = { Text("Project Name") },
                    placeholder = { Text("e.g. portfolio") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_project_name_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (Optional)") },
                    placeholder = { Text("Short workspace summary") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Starter Template:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(templates) { tmpl ->
                        FilterChip(
                            selected = selectedTemplate == tmpl,
                            onClick = { selectedTemplate = tmpl },
                            label = { Text(tmpl, fontSize = 11.sp) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(projectName, description, selectedTemplate) },
                enabled = projectName.isNotBlank(),
                modifier = Modifier.testTag("confirm_create_project_btn")
            ) {
                Text("Create Project")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

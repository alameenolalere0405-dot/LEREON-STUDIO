package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.DirectoryEntity
import com.example.data.local.FileEntity
import com.example.model.GitStatus
import com.example.ui.theme.LereonIcons

private data class TreeNode(
    val name: String,
    val path: String,
    val parentPath: String,
    val isFolder: Boolean,
    val isExpanded: Boolean,
    val fileEntity: FileEntity? = null
)

@Composable
fun FileExplorerView(
    files: List<FileEntity>,
    directories: List<DirectoryEntity> = emptyList(),
    activeFile: FileEntity?,
    activeProjectName: String = "Workspace",
    searchQuery: String,
    dirtyFiles: List<FileEntity>,
    isCreatingFileDialog: Boolean,
    isCreatingFolder: Boolean,
    newFileInput: String,
    renamingFile: FileEntity?,
    renameInput: String,
    deletingFile: FileEntity?,
    onSearchChange: (String) -> Unit,
    onSelectFile: (FileEntity) -> Unit,
    onToggleDirectoryExpanded: (String, Boolean) -> Unit = { _, _ -> },
    onOpenProjectsDashboard: () -> Unit = {},
    onStartCreateFile: (Boolean) -> Unit,
    onCancelCreateFile: () -> Unit,
    onNewFileInputChange: (String) -> Unit,
    onConfirmCreateFile: () -> Unit,
    onStartRename: (FileEntity) -> Unit,
    onCancelRename: () -> Unit,
    onRenameInputChange: (String) -> Unit,
    onConfirmRename: () -> Unit,
    onStartDelete: (FileEntity) -> Unit,
    onCancelDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onDuplicateFile: (FileEntity) -> Unit,
    onToggleStar: (FileEntity) -> Unit,
    onShareFile: (FileEntity) -> Unit,
    onExportZip: () -> Unit = {},
    onOpenProjectSearch: () -> Unit = {},
    onImportDeviceFiles: () -> Unit = {},
    onSaveCopyToDevice: (FileEntity) -> Unit = {},
    openTabs: List<FileEntity> = emptyList(),
    hasLinkedDeviceFolder: Boolean = false,
    isRefreshingDeviceFolder: Boolean = false,
    onOpenDeviceFolder: () -> Unit = {},
    onRefreshDeviceFolder: () -> Unit = {},
    onCloseTab: (FileEntity) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var sortFoldersFirst by remember { mutableStateOf(true) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showFabMenu by remember { mutableStateOf(false) }
    var isOpenEditorsExpanded by remember { mutableStateOf(true) }

    val allNodes = remember(files, directories, sortFoldersFirst) {
        val dirStateByPath = directories.associateBy { it.path }
        val fileFoldersByPath = files.filter { it.isFolder }.associateBy { it.path }
        val merged = mutableListOf<TreeNode>()

        val allFolderPaths = (dirStateByPath.keys + fileFoldersByPath.keys).distinct().sorted()
        allFolderPaths.forEach { folderPath ->
            val dirRec = dirStateByPath[folderPath]
            val fileRec = fileFoldersByPath[folderPath]
            merged.add(
                TreeNode(
                    name = fileRec?.name ?: dirRec?.name ?: folderPath.substringAfterLast('/'),
                    path = folderPath,
                    parentPath = fileRec?.parentPath ?: dirRec?.parentPath ?: folderPath.substringBeforeLast('/', ""),
                    isFolder = true,
                    isExpanded = dirRec?.isExpanded ?: true,
                    fileEntity = fileRec
                )
            )
        }

        files.filter { !it.isFolder }.forEach { f ->
            merged.add(
                TreeNode(
                    name = f.name,
                    path = f.path,
                    parentPath = f.parentPath,
                    isFolder = false,
                    isExpanded = false,
                    fileEntity = f
                )
            )
        }
        if (sortFoldersFirst) {
            merged.sortedWith(compareBy<TreeNode>({ !it.isFolder }, { it.name.lowercase() }))
        } else {
            merged.sortedBy { it.name.lowercase() }
        }
    }

    val filteredNodes = remember(allNodes, searchQuery) {
        if (searchQuery.isBlank()) {
            allNodes
        } else {
            allNodes.filter {
                it.name.contains(searchQuery, ignoreCase = true) ||
                    it.path.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    val rootNodes = remember(filteredNodes, searchQuery) {
        if (searchQuery.isNotBlank()) {
            filteredNodes
        } else {
            filteredNodes.filter { it.parentPath.isEmpty() }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Minimalist TrebEdit-style Header
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onOpenProjectsDashboard,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("explorer_projects_link")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Workspace",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeProjectName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (dirtyFiles.isNotEmpty()) {
                            Text(
                                text = "${files.count { !it.isFolder }} files • ${dirtyFiles.size} modified",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                    }

                    IconButton(
                        onClick = { sortFoldersFirst = !sortFoldersFirst },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("explorer_sort_btn")
                    ) {
                        Icon(
                            imageVector = LereonIcons.Tune,
                            contentDescription = "Toggle Sort Order",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showMoreMenu = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("explorer_more_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Explorer Menu",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("New File") },
                                leadingIcon = { Icon(LereonIcons.NoteAdd, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    onStartCreateFile(false)
                                },
                                modifier = Modifier.testTag("action_new_file")
                            )
                            DropdownMenuItem(
                                text = { Text("New Folder") },
                                leadingIcon = { Icon(LereonIcons.CreateNewFolder, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    onStartCreateFile(true)
                                },
                                modifier = Modifier.testTag("action_new_folder")
                            )
                            DropdownMenuItem(
                                text = { Text("Open Folder from Device") },
                                leadingIcon = { Icon(LereonIcons.FolderCopy, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    onOpenDeviceFolder()
                                },
                                modifier = Modifier.testTag("action_open_device_folder")
                            )
                            DropdownMenuItem(
                                text = { Text("Bring File(s) from Device") },
                                leadingIcon = { Icon(LereonIcons.FolderOpen, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    onImportDeviceFiles()
                                },
                                modifier = Modifier.testTag("explorer_bring_device_btn")
                            )
                            if (hasLinkedDeviceFolder) {
                                DropdownMenuItem(
                                    text = { Text("Refresh from Device Folder") },
                                    leadingIcon = { Icon(LereonIcons.Sync, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        onRefreshDeviceFolder()
                                    },
                                    modifier = Modifier.testTag("action_refresh_device_folder")
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Find in All Files") },
                                leadingIcon = { Icon(LereonIcons.FindInPage, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    onOpenProjectSearch()
                                },
                                modifier = Modifier.testTag("action_project_search")
                            )
                            DropdownMenuItem(
                                text = { Text("Export Project ZIP") },
                                leadingIcon = { Icon(LereonIcons.Archive, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    onExportZip()
                                },
                                modifier = Modifier.testTag("action_export_zip")
                            )
                            DropdownMenuItem(
                                text = { Text("Switch Workspace") },
                                leadingIcon = { Icon(LereonIcons.Dashboard, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    onOpenProjectsDashboard()
                                }
                            )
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
                                text = "Enter title... e.g index.html",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchChange,
                            singleLine = true,
                            textStyle = TextStyle(
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("file_search_input")
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { onSearchChange("") }
                        )
                    }
                }
            }

            // Quick Device Folder & File Action Strip (VS Code mobile workbench)
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    AssistChip(
                        onClick = onOpenDeviceFolder,
                        label = { Text("Open Folder", fontSize = 11.sp) },
                        leadingIcon = {
                            Icon(
                                LereonIcons.FolderCopy,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .testTag("explorer_open_folder_btn")
                    )
                }
                item {
                    AssistChip(
                        onClick = onImportDeviceFiles,
                        label = { Text("Bring File(s)", fontSize = 11.sp) },
                        leadingIcon = {
                            Icon(
                                LereonIcons.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .testTag("explorer_quick_bring_files_btn")
                    )
                }
                if (hasLinkedDeviceFolder) {
                    item {
                        AssistChip(
                            onClick = { if (!isRefreshingDeviceFolder) onRefreshDeviceFolder() },
                            enabled = !isRefreshingDeviceFolder,
                            label = {
                                Text(
                                    if (isRefreshingDeviceFolder) "Syncing..." else "Refresh Device",
                                    fontSize = 11.sp
                                )
                            },
                            leadingIcon = {
                                if (isRefreshingDeviceFolder) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(13.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        LereonIcons.Sync,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            },
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .testTag("explorer_refresh_device_btn")
                        )
                    }
                }
            }

            // VS Code OPEN EDITORS Collapsible Strip
            if (openTabs.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { isOpenEditorsExpanded = !isOpenEditorsExpanded }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                                .testTag("explorer_open_editors_header"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (isOpenEditorsExpanded) LereonIcons.ExpandMore else LereonIcons.ChevronRight,
                                    contentDescription = if (isOpenEditorsExpanded) "Collapse Open Editors" else "Expand Open Editors",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "OPEN EDITORS (${openTabs.size})",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.5.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = if (isOpenEditorsExpanded) "Hide" else "Show",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isOpenEditorsExpanded) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            openTabs.forEach { tab ->
                                val isCurrent = tab.id == activeFile?.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                            else Color.Transparent
                                        )
                                        .clickable { onSelectFile(tab) }
                                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                                        .testTag("open_editor_item_${tab.name}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .background(tab.language.color, CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = tab.name + if (tab.isDirty) " •" else "",
                                        fontSize = 12.sp,
                                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onCloseTab(tab) },
                                        modifier = Modifier
                                            .size(32.dp)
                                            .testTag("close_open_editor_${tab.name}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Close ${tab.name}",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Clean Minimalist File Tree
            Box(modifier = Modifier.weight(1f)) {
                if (filteredNodes.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = LereonIcons.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = if (searchQuery.isNotBlank()) "No files matching '$searchQuery'" else "Workspace has no files yet",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                            )
                            if (searchQuery.isBlank()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = onImportDeviceFiles) {
                                        Text("Bring from Device", fontSize = 11.sp)
                                    }
                                    Button(onClick = { onStartCreateFile(false) }) {
                                        Text("+ New File", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 84.dp)
                    ) {
                        items(rootNodes, key = { "${it.isFolder}_${it.path}" }) { node ->
                            HierarchicalTreeItem(
                                node = node,
                                allNodes = filteredNodes,
                                activeFile = activeFile,
                                depth = 0,
                                isSearchActive = searchQuery.isNotBlank(),
                                searchQuery = searchQuery,
                                onSelectFile = onSelectFile,
                                onToggleDirectoryExpanded = onToggleDirectoryExpanded,
                                onStartRename = onStartRename,
                                onStartDelete = onStartDelete,
                                onDuplicateFile = onDuplicateFile,
                                onToggleStar = onToggleStar,
                                onShareFile = onShareFile,
                                onSaveCopyToDevice = onSaveCopyToDevice
                            )
                        }
                    }
                }
            }
        }

        // Bottom-Right Circular + FAB (New File / Folder / Bring from Device)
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
                modifier = Modifier.testTag("explorer_fab_add_btn")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add or Bring File")
            }

            DropdownMenu(
                expanded = showFabMenu,
                onDismissRequest = { showFabMenu = false }
            ) {
                DropdownMenuItem(
                    text = { Text("New File") },
                    leadingIcon = { Icon(LereonIcons.NoteAdd, contentDescription = null) },
                    onClick = {
                        showFabMenu = false
                        onStartCreateFile(false)
                    }
                )
                DropdownMenuItem(
                    text = { Text("New Folder") },
                    leadingIcon = { Icon(LereonIcons.CreateNewFolder, contentDescription = null) },
                    onClick = {
                        showFabMenu = false
                        onStartCreateFile(true)
                    }
                )
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("Open Folder from Device") },
                    leadingIcon = { Icon(LereonIcons.FolderCopy, contentDescription = null) },
                    onClick = {
                        showFabMenu = false
                        onOpenDeviceFolder()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Bring File(s) from Device") },
                    leadingIcon = { Icon(LereonIcons.FolderOpen, contentDescription = null) },
                    onClick = {
                        showFabMenu = false
                        onImportDeviceFiles()
                    }
                )
            }
        }
    }

    // Create File / Folder Dialog
    if (isCreatingFileDialog) {
        val templateChips = listOf(
            ".html" to "index.html",
            ".css" to "style.css",
            ".js" to "app.js",
            ".kt" to "Screen.kt",
            ".py" to "main.py",
            ".json" to "config.json",
            ".md" to "README.md"
        )

        AlertDialog(
            onDismissRequest = onCancelCreateFile,
            title = {
                Text(
                    text = if (isCreatingFolder) "Create New Folder" else "Create New File",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column {
                    Text(
                        text = if (isCreatingFolder) "Enter folder name:" else "Enter file name or pick a template:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )

                    if (!isCreatingFolder) {
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(templateChips) { (ext, sample) ->
                                Surface(
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.clickable {
                                        onNewFileInputChange(sample)
                                    }
                                ) {
                                    Text(
                                        text = ext,
                                        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = newFileInput,
                        onValueChange = onNewFileInputChange,
                        singleLine = true,
                        placeholder = { Text(if (isCreatingFolder) "assets" else "page.html") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("new_file_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onConfirmCreateFile,
                    enabled = newFileInput.isNotBlank(),
                    modifier = Modifier.testTag("confirm_create_file")
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelCreateFile) {
                    Text("Cancel")
                }
            }
        )
    }

    if (renamingFile != null) {
        AlertDialog(
            onDismissRequest = onCancelRename,
            title = {
                Text(
                    text = "Rename ${renamingFile.name}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = onRenameInputChange,
                    singleLine = true,
                    label = { Text("New name") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = onConfirmRename,
                    enabled = renameInput.isNotBlank() && renameInput != renamingFile.name,
                    modifier = Modifier.testTag("confirm_rename_button")
                ) {
                    Text("Rename")
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelRename) {
                    Text("Cancel")
                }
            }
        )
    }

    if (deletingFile != null) {
        AlertDialog(
            onDismissRequest = onCancelDelete,
            title = {
                Text("Delete Confirmation", fontWeight = FontWeight.Bold)
            },
            text = {
                Text("Are you sure you want to delete '${deletingFile.name}' from Room database and device workspace?")
            },
            confirmButton = {
                Button(
                    onClick = onConfirmDelete,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelDelete) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun FileTypeBadge(name: String) {
    val ext = name.substringAfterLast('.', "").lowercase()
    when (ext) {
        "html", "htm", "xml" -> {
            Text(
                text = "< >",
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
                color = Color(0xFFFF7043),
                modifier = Modifier.width(30.dp)
            )
        }
        "css", "scss" -> {
            Surface(
                color = Color(0xFF1B5E20).copy(alpha = 0.25f),
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, Color(0xFF4CAF50)),
                modifier = Modifier.width(30.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 3.dp)) {
                    Text("CSS", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF69F0AE))
                }
            }
        }
        "js", "ts", "jsx", "tsx" -> {
            Surface(
                color = Color(0xFF4A3D00).copy(alpha = 0.35f),
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, Color(0xFFFFD54F)),
                modifier = Modifier.width(30.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 3.dp)) {
                    Text(ext.uppercase(), fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFFFD54F))
                }
            }
        }
        "kt", "java" -> {
            Surface(
                color = Color(0xFF4A148C).copy(alpha = 0.3f),
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, Color(0xFFCE93D8)),
                modifier = Modifier.width(30.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 3.dp)) {
                    Text(if (ext == "kt") "KT" else "JV", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFE1BEE7))
                }
            }
        }
        "py" -> {
            Surface(
                color = Color(0xFF0D47A1).copy(alpha = 0.3f),
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, Color(0xFF64B5F6)),
                modifier = Modifier.width(30.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 3.dp)) {
                    Text("PY", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF90CAF9))
                }
            }
        }
        else -> {
            Icon(
                imageVector = LereonIcons.Description,
                contentDescription = "File",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

private fun formatReadableSize(file: FileEntity?): String {
    if (file == null) return "0 B"
    val bytes = if (file.size > 0L) file.size else file.content.toByteArray().size.toLong()
    return when {
        bytes >= 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f))
        bytes >= 1024 -> "${(bytes / 1024).coerceAtLeast(1)} kB"
        else -> "$bytes B"
    }
}

@Composable
private fun HierarchicalTreeItem(
    node: TreeNode,
    allNodes: List<TreeNode>,
    activeFile: FileEntity?,
    depth: Int,
    isSearchActive: Boolean,
    searchQuery: String = "",
    onSelectFile: (FileEntity) -> Unit,
    onToggleDirectoryExpanded: (String, Boolean) -> Unit,
    onStartRename: (FileEntity) -> Unit,
    onStartDelete: (FileEntity) -> Unit,
    onDuplicateFile: (FileEntity) -> Unit,
    onToggleStar: (FileEntity) -> Unit,
    onShareFile: (FileEntity) -> Unit,
    onSaveCopyToDevice: (FileEntity) -> Unit
) {
    val file = node.fileEntity
    val isExpanded = if (isSearchActive) true else node.isExpanded
    val isSelected = !node.isFolder && file != null && activeFile?.id == file.id
    var rowMenuExpanded by remember { mutableStateOf(false) }

    val children = remember(node.path, allNodes) {
        if (node.isFolder) allNodes.filter { it.parentPath == node.path } else emptyList()
    }

    val matchHighlightColor = MaterialTheme.colorScheme.primary
    val matchHighlightBg = matchHighlightColor.copy(alpha = 0.28f)
    val highlightedName = remember(node.name, searchQuery, matchHighlightColor) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            AnnotatedString(node.name)
        } else {
            val name = node.name
            val builder = AnnotatedString.Builder()
            var cur = 0
            while (cur < name.length) {
                val idx = name.indexOf(q, cur, ignoreCase = true)
                if (idx == -1) {
                    builder.append(name.substring(cur))
                    break
                }
                if (idx > cur) builder.append(name.substring(cur, idx))
                val end = idx + q.length
                builder.pushStyle(
                    SpanStyle(
                        background = matchHighlightBg,
                        color = matchHighlightColor,
                        fontWeight = FontWeight.Bold
                    )
                )
                builder.append(name.substring(idx, end))
                builder.pop()
                cur = end
            }
            builder.toAnnotatedString()
        }
    }

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    else Color.Transparent
                )
                .clickable {
                    if (node.isFolder) {
                        onToggleDirectoryExpanded(node.path, !node.isExpanded)
                    } else if (file != null) {
                        onSelectFile(file)
                    }
                }
                .padding(
                    start = (16 + depth * 18).dp,
                    end = 4.dp,
                    top = 10.dp,
                    bottom = 10.dp
                )
                .testTag(if (node.isFolder) "tree_dir_${node.path}" else "tree_file_${node.path}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (node.isFolder) {
                Icon(
                    imageVector = if (isExpanded) LereonIcons.FolderOpen else LereonIcons.Folder,
                    contentDescription = "Folder",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    modifier = Modifier.size(26.dp)
                )
            } else {
                FileTypeBadge(node.name)
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = highlightedName,
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (file?.isStarred == true) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = "Starred",
                            tint = Color(0xFFFFD54F),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    if (file != null && !file.isFolder && file.gitStatus != GitStatus.COMMITTED.name) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = file.gitStatusEnum.symbol,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = file.gitStatusEnum.color
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                val subText = if (node.isFolder) {
                    val preview = children.take(4).joinToString(", ") { it.name }
                    if (preview.isNotBlank()) "Files (${children.size}) - $preview" else "Empty folder"
                } else {
                    val deviceTag = if (file?.deviceUri?.isNotBlank() == true) " • Device-linked" else ""
                    "${formatReadableSize(file)}$deviceTag"
                }
                Text(
                    text = subText,
                    fontSize = 11.5.sp,
                    color = if (node.isFolder) Color(0xFF4CAF7D) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (file != null) {
                Box {
                    IconButton(
                        onClick = { rowMenuExpanded = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("file_row_menu_${file.name}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "File Options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = rowMenuExpanded,
                        onDismissRequest = { rowMenuExpanded = false }
                    ) {
                        if (!file.isFolder) {
                            DropdownMenuItem(
                                text = { Text("Save Copy / Link to Device") },
                                leadingIcon = { Icon(LereonIcons.Save, contentDescription = null) },
                                onClick = {
                                    rowMenuExpanded = false
                                    onSaveCopyToDevice(file)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Duplicate") },
                                leadingIcon = { Icon(LereonIcons.ContentCopy, contentDescription = null) },
                                onClick = {
                                    rowMenuExpanded = false
                                    onDuplicateFile(file)
                                },
                                modifier = Modifier.testTag("action_duplicate_${file.name}")
                            )
                            DropdownMenuItem(
                                text = { Text(if (file.isStarred) "Remove Star" else "Star File") },
                                leadingIcon = { Icon(Icons.Default.Star, contentDescription = null) },
                                onClick = {
                                    rowMenuExpanded = false
                                    onToggleStar(file)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Share") },
                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                onClick = {
                                    rowMenuExpanded = false
                                    onShareFile(file)
                                },
                                modifier = Modifier.testTag("action_share_${file.name}")
                            )
                            HorizontalDivider()
                        }
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                            onClick = {
                                rowMenuExpanded = false
                                onStartRename(file)
                            },
                            modifier = Modifier.testTag("action_rename_${file.name}")
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = Color(0xFFFF8A80)) },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFFF8A80)) },
                            onClick = {
                                rowMenuExpanded = false
                                onStartDelete(file)
                            },
                            modifier = Modifier.testTag("action_delete_${file.name}")
                        )
                    }
                }
            }
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f),
            modifier = Modifier.padding(start = (60 + depth * 18).dp, end = 14.dp)
        )

        if (node.isFolder && isExpanded) {
            children.forEach { child ->
                HierarchicalTreeItem(
                    node = child,
                    allNodes = allNodes,
                    activeFile = activeFile,
                    depth = depth + 1,
                    isSearchActive = isSearchActive,
                    searchQuery = searchQuery,
                    onSelectFile = onSelectFile,
                    onToggleDirectoryExpanded = onToggleDirectoryExpanded,
                    onStartRename = onStartRename,
                    onStartDelete = onStartDelete,
                    onDuplicateFile = onDuplicateFile,
                    onToggleStar = onToggleStar,
                    onShareFile = onShareFile,
                    onSaveCopyToDevice = onSaveCopyToDevice
                )
            }
        }
    }
}

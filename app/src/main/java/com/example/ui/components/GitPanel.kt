package com.example.ui.components

import androidx.compose.foundation.background
import com.example.ui.theme.LereonIcons
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.example.data.local.FileEntity
import com.example.data.local.GitCommitEntity
import com.example.model.GitStatus
import com.example.util.GitHubRepoSummary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GitPanel(
    stagedFiles: List<FileEntity>,
    unstagedFiles: List<FileEntity>,
    commits: List<GitCommitEntity>,
    unpushedCount: Int,
    commitMessage: String,
    isPushing: Boolean,
    onCommitMessageChange: (String) -> Unit,
    onStageFile: (FileEntity) -> Unit,
    onUnstageFile: (FileEntity) -> Unit,
    onStageAll: () -> Unit,
    onUnstageAll: () -> Unit,
    onCommit: () -> Unit,
    onPush: () -> Unit,
    onRevertFile: (FileEntity) -> Unit,
    onSelectFile: (FileEntity) -> Unit,
    branches: List<com.example.data.local.GitBranchEntity> = emptyList(),
    currentBranchName: String = "main",
    onCreateBranch: (String) -> Unit = {},
    onSwitchBranch: (String) -> Unit = {},
    onDeleteBranch: (String) -> Unit = {},
    githubUsername: String = "",
    githubRepos: List<GitHubRepoSummary> = emptyList(),
    onOpenGitHubActions: () -> Unit = {},
    onGenerateReadme: () -> Unit = {},
    onPushFileToGitHub: (FileEntity, String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    var showCommitLog by remember { mutableStateOf(false) }
    var fileToRevert by remember { mutableStateOf<FileEntity?>(null) }
    var fileForDiff by remember { mutableStateOf<FileEntity?>(null) }
    var showBranchDialog by remember { mutableStateOf(false) }
    var newBranchName by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // --- Top Bar: Branch & Remote Status ---
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = LereonIcons.Commit,
                        contentDescription = "Git Branch",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "SOURCE CONTROL",
                            style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clickable { showBranchDialog = true }
                                .padding(vertical = 2.dp)
                        ) {
                            Text(
                                text = currentBranchName,
                                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            )
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = "Switch Branch",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                color = if (unpushedCount > 0) Color(0xFFF59E0B).copy(alpha = 0.18f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    text = if (unpushedCount > 0) "$unpushedCount unpushed" else "Synced",
                                    style = TextStyle(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (unpushedCount > 0) Color(0xFFD97706) else MaterialTheme.colorScheme.primary
                                    ),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                // Push Button
                Button(
                    onClick = onPush,
                    enabled = !isPushing,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.height(34.dp).testTag("git_push_button")
                ) {
                    if (isPushing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pushing...", fontSize = 11.sp)
                    } else {
                        Icon(LereonIcons.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (unpushedCount > 0) "Push ($unpushedCount)" else "Push", fontSize = 11.sp)
                    }
                }
            }
        }

        // --- Commit Message Box ---
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                OutlinedTextField(
                    value = commitMessage,
                    onValueChange = onCommitMessageChange,
                    placeholder = {
                        Text(
                            "Message (Enter to commit on main)...",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    textStyle = TextStyle(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, fontFamily = FontFamily.Monospace),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("git_commit_input")
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val totalChanges = stagedFiles.size + unstagedFiles.size
                    Text(
                        text = "$totalChanges changed files (${stagedFiles.size} staged)",
                        style = TextStyle(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )

                    Button(
                        onClick = onCommit,
                        enabled = commitMessage.isNotBlank() && (stagedFiles.isNotEmpty() || unstagedFiles.isNotEmpty()),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp).testTag("git_commit_button")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (stagedFiles.isNotEmpty()) "Commit Staged" else "Commit All", fontSize = 11.sp)
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // --- GitHub Workspace Actions Bar ---
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenGitHubActions,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .testTag("git_github_workspace_btn")
                ) {
                    Icon(LereonIcons.Hub, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (githubUsername.isNotBlank()) "GitHub @$githubUsername (${githubRepos.size})" else "GitHub Clone / Push",
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = onGenerateReadme,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(34.dp)
                        .testTag("git_generate_readme_btn")
                ) {
                    Icon(LereonIcons.Description, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Auto README", fontSize = 11.sp)
                }
            }
        }

        // --- View Selector: Changes vs History ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = !showCommitLog,
                onClick = { showCommitLog = false },
                label = { Text("Changes (${stagedFiles.size + unstagedFiles.size})", fontSize = 11.sp) },
                leadingIcon = { Icon(LereonIcons.Difference, contentDescription = null, modifier = Modifier.size(14.dp)) },
                modifier = Modifier.testTag("tab_git_changes")
            )

            FilterChip(
                selected = showCommitLog,
                onClick = { showCommitLog = true },
                label = { Text("Log (${commits.size})", fontSize = 11.sp) },
                leadingIcon = { Icon(LereonIcons.History, contentDescription = null, modifier = Modifier.size(14.dp)) },
                modifier = Modifier.testTag("tab_git_history")
            )
        }

        // --- Body: Changes Tree or Commit History ---
        if (!showCommitLog) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp)
            ) {
                // Section 1: Staged Changes
                if (stagedFiles.isNotEmpty()) {
                    item {
                        SectionHeader(
                            title = "STAGED CHANGES",
                            count = stagedFiles.size,
                            actionLabel = "Unstage All",
                            onAction = onUnstageAll
                        )
                    }

                    items(stagedFiles, key = { "staged_${it.id}" }) { file ->
                        GitFileRow(
                            file = file,
                            statusBadge = "S",
                            statusColor = Color(0xFF00E5FF),
                            actionIcon = LereonIcons.Remove,
                            actionTooltip = "Unstage file",
                            onAction = { onUnstageFile(file) },
                            onRowClick = { onSelectFile(file) },
                            onInspectDiff = { fileForDiff = file },
                            onRevert = null
                        )
                    }
                }

                // Section 2: Changes (Unstaged)
                item {
                    SectionHeader(
                        title = "CHANGES",
                        count = unstagedFiles.size,
                        actionLabel = if (unstagedFiles.isNotEmpty()) "Stage All" else null,
                        onAction = onStageAll
                    )
                }

                if (unstagedFiles.isEmpty() && stagedFiles.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                "Working Tree Clean",
                                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                            )
                            Text(
                                "On branch $currentBranchName • No pending changes",
                                style = TextStyle(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            val quickBranches = if (branches.isEmpty()) {
                                listOf(com.example.data.local.GitBranchEntity(name = currentBranchName, isCurrent = true))
                            } else branches.take(4)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                quickBranches.forEach { b ->
                                    val active = b.name == currentBranchName
                                    FilterChip(
                                        selected = active,
                                        onClick = { if (!active) onSwitchBranch(b.name) },
                                        label = { Text(b.name, fontSize = 11.sp, fontFamily = FontFamily.Monospace) },
                                        leadingIcon = if (active) {
                                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(13.dp)) }
                                        } else null,
                                        modifier = Modifier.testTag("git_quick_branch_${b.name}")
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = { showBranchDialog = true },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                modifier = Modifier.height(32.dp).testTag("git_manage_branches_btn")
                            ) {
                                Text("Manage Branches", fontSize = 11.sp)
                            }
                        }
                    }
                } else {
                    items(unstagedFiles, key = { "unstaged_${it.id}" }) { file ->
                        val isUntracked = file.gitStatus == GitStatus.UNTRACKED.name
                        GitFileRow(
                            file = file,
                            statusBadge = if (isUntracked) "U" else "M",
                            statusColor = if (isUntracked) Color(0xFF4CAF50) else Color(0xFFFFA000),
                            actionIcon = Icons.Default.Add,
                            actionTooltip = "Stage file",
                            onAction = { onStageFile(file) },
                            onRowClick = { onSelectFile(file) },
                            onInspectDiff = { fileForDiff = file },
                            onRevert = { fileToRevert = file }
                        )
                    }
                }
            }
        } else {
            // Commit Log History
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp)
            ) {
                if (commits.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("No commits recorded yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        }
                    }
                } else {
                    items(commits, key = { it.id }) { commit ->
                        val dateFormatted = remember(commit.timestamp) {
                            SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault()).format(Date(commit.timestamp))
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Text(
                                                text = commit.sha,
                                                style = TextStyle(
                                                    fontSize = 11.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                ),
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = commit.author,
                                            style = TextStyle(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        )
                                    }

                                    Surface(
                                        color = if (commit.isPushed) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else Color(0xFFF59E0B).copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(4.dp)
                                    ) {
                                        Text(
                                            text = if (commit.isPushed) "pushed" else "local",
                                            style = TextStyle(
                                                fontSize = 10.sp,
                                                color = if (commit.isPushed) MaterialTheme.colorScheme.primary else Color(0xFFD97706)
                                            ),
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                Text(
                                    text = commit.message,
                                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                )

                                Spacer(modifier = Modifier.height(4.dp))

                                Text(
                                    text = "$dateFormatted • ${commit.filesChangedCount} files affected",
                                    style = TextStyle(fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // --- Discard Changes Confirmation Dialog ---
    if (fileToRevert != null) {
        AlertDialog(
            onDismissRequest = { fileToRevert = null },
            title = { Text("Discard Changes?") },
            text = { Text("Are you sure you want to revert changes in '${fileToRevert?.name}'? Uncommitted changes will be permanently discarded.") },
            confirmButton = {
                Button(
                    onClick = {
                        fileToRevert?.let { onRevertFile(it) }
                        fileToRevert = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Discard Changes")
                }
            },
            dismissButton = {
                TextButton(onClick = { fileToRevert = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // --- Branch Management Dialog ---
    if (showBranchDialog) {
        AlertDialog(
            onDismissRequest = {
                showBranchDialog = false
                newBranchName = ""
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = LereonIcons.Commit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Git Branches", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Current: $currentBranchName",
                        style = TextStyle(fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "Active Branches",
                        style = TextStyle(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                    )
                    Spacer(modifier = Modifier.height(4.dp))

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 140.dp)
                    ) {
                        val allBranches = if (branches.isEmpty()) {
                            listOf(com.example.data.local.GitBranchEntity(name = "main", isCurrent = true))
                        } else branches

                        items(allBranches) { branch ->
                            val isCurrent = branch.name == currentBranchName
                            Surface(
                                color = if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                                    .clickable {
                                        if (!isCurrent) {
                                            onSwitchBranch(branch.name)
                                            showBranchDialog = false
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (isCurrent) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = "Current branch",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                        }
                                        Text(
                                            text = branch.name,
                                            style = TextStyle(
                                                fontSize = 12.sp,
                                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        )
                                    }

                                    if (!isCurrent && branch.name != "main") {
                                        IconButton(
                                            onClick = { onDeleteBranch(branch.name) },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                imageVector = LereonIcons.DeleteOutline,
                                                contentDescription = "Delete branch",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "Create New Branch",
                        style = TextStyle(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                    )
                    Spacer(modifier = Modifier.height(4.dp))

                    OutlinedTextField(
                        value = newBranchName,
                        onValueChange = { newBranchName = it },
                        placeholder = { Text("e.g. feature/auth", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("new_branch_input")
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Button(
                        onClick = {
                            val clean = newBranchName.trim()
                            if (clean.isNotBlank()) {
                                onCreateBranch(clean)
                                showBranchDialog = false
                                newBranchName = ""
                            }
                        },
                        enabled = newBranchName.trim().isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(38.dp)
                            .testTag("create_branch_btn")
                    ) {
                        Text("Create & Switch", fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = {
                    showBranchDialog = false
                    newBranchName = ""
                }) {
                    Text("Close")
                }
            }
        )
    }

    // --- File Diff / Snapshot Inspection Dialog ---
    fileForDiff?.let { target ->
        var pushRepoInput by remember(target.id) {
            mutableStateOf(githubRepos.firstOrNull()?.fullName ?: "")
        }
        AlertDialog(
            onDismissRequest = { fileForDiff = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text("Inspect Change: ${target.name}", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${target.path} • Status: ${target.gitStatus} • ${target.content.lines().size} lines",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                    ) {
                        Column(
                            modifier = Modifier
                                .padding(10.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            target.content.lines().take(120).forEachIndexed { idx, line ->
                                Text(
                                    text = "${idx + 1} | $line",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    if (githubUsername.isNotBlank()) {
                        OutlinedTextField(
                            value = pushRepoInput,
                            onValueChange = { pushRepoInput = it },
                            label = { Text("Push to owner/repo", fontSize = 11.sp) },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (githubUsername.isNotBlank() && pushRepoInput.isNotBlank()) {
                        Button(
                            onClick = {
                                onPushFileToGitHub(target, pushRepoInput.trim())
                                fileForDiff = null
                            }
                        ) {
                            Text("Push File", fontSize = 11.sp)
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            onSelectFile(target)
                            fileForDiff = null
                        }
                    ) {
                        Text("Open Editor", fontSize = 11.sp)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { fileForDiff = null }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun SectionHeader(
    title: String,
    count: Int,
    actionLabel: String?,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 4.dp, start = 4.dp, end = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$title ($count)",
            style = TextStyle(
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        )
        if (actionLabel != null) {
            Text(
                text = actionLabel,
                style = TextStyle(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .clickable { onAction() }
                    .padding(4.dp)
            )
        }
    }
}

@Composable
private fun GitFileRow(
    file: FileEntity,
    statusBadge: String,
    statusColor: Color,
    actionIcon: androidx.compose.ui.graphics.vector.ImageVector,
    actionTooltip: String,
    onAction: () -> Unit,
    onRowClick: () -> Unit,
    onInspectDiff: () -> Unit,
    onRevert: (() -> Unit)?
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clickable { onRowClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                // Status Badge
                Surface(
                    color = statusColor.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(3.dp),
                    modifier = Modifier.size(18.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = statusBadge,
                            style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = statusColor)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Column {
                    Text(
                        text = file.name,
                        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                    )
                    Text(
                        text = file.path,
                        style = TextStyle(fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = FontFamily.Monospace)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onInspectDiff,
                    modifier = Modifier.size(28.dp).testTag("git_diff_${file.name}")
                ) {
                    Icon(
                        imageVector = LereonIcons.Difference,
                        contentDescription = "Inspect changes",
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(15.dp)
                    )
                }

                if (onRevert != null) {
                    IconButton(
                        onClick = onRevert,
                        modifier = Modifier.size(28.dp).testTag("git_revert_${file.name}")
                    ) {
                        Icon(
                            imageVector = LereonIcons.Undo,
                            contentDescription = "Discard changes",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onAction,
                    modifier = Modifier.size(28.dp).testTag("git_action_${file.name}")
                ) {
                    Icon(
                        imageVector = actionIcon,
                        contentDescription = actionTooltip,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

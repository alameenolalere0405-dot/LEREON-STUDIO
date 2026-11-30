package com.example.ui.components

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ai.ProjectIntelligenceReport
import com.example.data.local.DeletedProjectEntity
import com.example.data.local.FileEntity
import com.example.data.local.FileHistoryEntity
import com.example.data.local.ProjectMemoryEntity
import com.example.data.local.UserSettings
import com.example.deployment.DeploymentSummary
import com.example.model.CodeIssue
import com.example.quality.QualityTestReport
import com.example.ui.theme.LereonIcons
import com.example.util.GitHubRepoSummary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun QualityTestDialog(
    report: QualityTestReport?,
    onRunTests: () -> Unit,
    onNavigateToIssue: (CodeIssue) -> Unit,
    onFixAllWithAi: () -> Unit,
    onDebugWithCopilot: (CodeIssue) -> Unit = {},
    onDismiss: () -> Unit
) {
    var issueFilter by remember { mutableStateOf("ALL") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.86f)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Problems & Quality Suite", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(18.dp))
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (report == null) {
                    Text("Run automated checks on your project workspace.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val isLightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
                    val successAccent = if (isLightSurface) Color(0xFF1B873F) else Color(0xFF69F0AE)
                    val warnAccent = if (isLightSurface) Color(0xFFB45309) else Color(0xFFFFD54F)
                    val errorsCount = report.issues.count { it.severity == "ERROR" }
                    val warningsCount = report.issues.count { it.severity != "ERROR" }
                    val filteredIssues = remember(report.issues, issueFilter) {
                        when (issueFilter) {
                            "ERROR" -> report.issues.filter { it.severity == "ERROR" }
                            "WARNING" -> report.issues.filter { it.severity != "ERROR" }
                            else -> report.issues
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Workspace Health Score", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "${report.healthScore}/100",
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (report.healthScore >= 80) successAccent else warnAccent
                                    )
                                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(6.dp)) {
                                        Text(
                                            "$errorsCount Err",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Surface(color = warnAccent.copy(alpha = 0.18f), shape = RoundedCornerShape(6.dp)) {
                                        Text(
                                            "$warningsCount Warn",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = warnAccent,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(report.summary, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Button(
                                onClick = onRunTests,
                                modifier = Modifier.testTag("rerun_quality_suite_btn")
                            ) {
                                Text("Re-Run", fontSize = 11.sp)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "ALL" to "All (${report.issues.size})",
                            "ERROR" to "Errors ($errorsCount)",
                            "WARNING" to "Warnings ($warningsCount)"
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = issueFilter == key,
                                onClick = { issueFilter = key },
                                label = { Text(label, fontSize = 11.sp) },
                                modifier = Modifier.height(30.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item {
                            Text("AUTOMATED WORKSPACE CHECKS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                        items(report.checks) { check ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (check.passed) Icons.Default.CheckCircle else Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = if (check.passed) successAccent else MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(check.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Text(check.detail, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }

                        item {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "PROBLEMS (${filteredIssues.size})",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }

                        if (filteredIssues.isEmpty()) {
                            item {
                                Text("No matching syntax, JSON, conflict, or secret issues found.", fontSize = 11.sp, color = successAccent)
                            }
                        } else {
                            items(filteredIssues) { issue ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onDismiss()
                                            onNavigateToIssue(issue)
                                        }
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${issue.filePath}:${issue.lineNumber}",
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = issue.severity,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (issue.severity == "ERROR") MaterialTheme.colorScheme.error else warnAccent
                                            )
                                        }
                                        Text(issue.message, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TextButton(
                                                onClick = {
                                                    onDismiss()
                                                    onNavigateToIssue(issue)
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                                modifier = Modifier.height(26.dp)
                                            ) {
                                                Text("Open Line", fontSize = 10.sp)
                                            }
                                            TextButton(
                                                onClick = {
                                                    onDismiss()
                                                    onDebugWithCopilot(issue)
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                                modifier = Modifier.height(26.dp)
                                            ) {
                                                Text("Debug with Copilot", fontSize = 10.sp, color = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if ((report?.issues?.isNotEmpty() == true)) {
                        Button(
                            onClick = {
                                onDismiss()
                                onFixAllWithAi()
                            },
                            modifier = Modifier.weight(1f).testTag("quality_fix_with_ai_btn")
                        ) {
                            Icon(LereonIcons.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Fix Issues with AI", fontSize = 12.sp)
                        }
                    } else {
                        Button(onClick = onRunTests, modifier = Modifier.weight(1f)) {
                            Text("Run Suite Again", fontSize = 12.sp)
                        }
                    }
                    OutlinedButton(onClick = onDismiss) {
                        Text("Close", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

private data class ExtensionCatalogEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val version: String,
    val checked: Boolean,
    val builtInCore: Boolean = false,
    val onToggle: (Boolean) -> Unit = {}
)

@Composable
fun ExtensionsDialog(
    settings: UserSettings,
    onUpdateExtensions: (autoLint: Boolean, secretGuard: Boolean, liveConsole: Boolean, formatOnSave: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var autoLint by remember(settings.extAutoLint) { mutableStateOf(settings.extAutoLint) }
    var secretGuard by remember(settings.extSecretGuard) { mutableStateOf(settings.extSecretGuard) }
    var liveConsole by remember(settings.extLiveConsole) { mutableStateOf(settings.extLiveConsole) }
    var formatOnSave by remember(settings.extFormatOnSave) { mutableStateOf(settings.extFormatOnSave) }
    var selectedTab by remember { mutableStateOf("FEATURED") }
    var searchQuery by remember { mutableStateOf("") }

    val catalog = listOf(
        ExtensionCatalogEntry(
            id = "auto_lint",
            title = "Auto-Lint Language Service",
            subtitle = "Continuously inspect Kotlin, Java, Python, JSON & merge conflicts",
            version = "v2.0 • Core",
            checked = autoLint,
            onToggle = {
                autoLint = it
                onUpdateExtensions(it, secretGuard, liveConsole, formatOnSave)
            }
        ),
        ExtensionCatalogEntry(
            id = "secret_guard",
            title = "Secret Leak Guard",
            subtitle = "Detect API keys/tokens in workspace files & redact AI outbound prompts",
            version = "v2.0 • Security",
            checked = secretGuard,
            onToggle = {
                secretGuard = it
                onUpdateExtensions(autoLint, it, liveConsole, formatOnSave)
            }
        ),
        ExtensionCatalogEntry(
            id = "live_console",
            title = "Live WebView Console",
            subtitle = "Capture console.log/warn/error automatically inside Web Preview",
            version = "v2.0 • Web",
            checked = liveConsole,
            onToggle = {
                liveConsole = it
                onUpdateExtensions(autoLint, secretGuard, it, formatOnSave)
            }
        ),
        ExtensionCatalogEntry(
            id = "format_save",
            title = "Format on Explicit Save",
            subtitle = "Clean trailing spaces & auto-format supported files on manual save",
            version = "v2.0 • Editor",
            checked = formatOnSave,
            onToggle = {
                formatOnSave = it
                onUpdateExtensions(autoLint, secretGuard, liveConsole, it)
            }
        ),
        ExtensionCatalogEntry(
            id = "ai_copilot",
            title = "Lereon AI Code Copilot",
            subtitle = "Multi-language inline completions, natural generation & bug fixes",
            version = "v2.0 • Built-in",
            checked = true,
            builtInCore = true
        ),
        ExtensionCatalogEntry(
            id = "syntax_highlights",
            title = "Tree Syntax & Code Folding",
            subtitle = "Kotlin, Java, Python, TypeScript, HTML, CSS & JSON highlighting",
            version = "v2.0 • Built-in",
            checked = true,
            builtInCore = true
        )
    )

    val filtered = catalog.filter { entry ->
        val matchesTab = if (selectedTab == "INSTALLED") entry.checked else true
        val matchesQuery = searchQuery.isBlank() ||
            entry.title.contains(searchQuery, ignoreCase = true) ||
            entry.subtitle.contains(searchQuery, ignoreCase = true)
        matchesTab && matchesQuery
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(LereonIcons.DashboardCustomize, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Extensions", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search extensions...", fontSize = 11.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 12.sp),
                    modifier = Modifier.fillMaxWidth().testTag("extensions_search_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = selectedTab == "FEATURED",
                        onClick = { selectedTab = "FEATURED" },
                        label = { Text("Featured (${catalog.size})", fontSize = 11.sp) },
                        modifier = Modifier.height(30.dp)
                    )
                    FilterChip(
                        selected = selectedTab == "INSTALLED",
                        onClick = { selectedTab = "INSTALLED" },
                        label = { Text("Installed (${catalog.count { it.checked }})", fontSize = 11.sp) },
                        modifier = Modifier.height(30.dp)
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 310.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    filtered.forEach { entry ->
                        ExtensionToggleRow(
                            title = entry.title,
                            subtitle = "${entry.version} • ${entry.subtitle}",
                            checked = entry.checked,
                            enabled = !entry.builtInCore,
                            onCheckedChange = entry.onToggle
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}

@Composable
private fun ExtensionToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                Text(subtitle, fontSize = 10.sp, color = Color.Gray)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled
            )
        }
    }
}

@Composable
fun ProjectMemoryDialog(
    intelligenceReport: ProjectIntelligenceReport,
    memory: ProjectMemoryEntity?,
    onSaveMemory: (techStack: String, architectureNotes: String, conventions: String, pinnedFacts: String) -> Unit,
    onDismiss: () -> Unit
) {
    var stack by remember(memory?.techStack) {
        mutableStateOf(memory?.techStack?.ifBlank { intelligenceReport.detectedStack.joinToString(", ") } ?: intelligenceReport.detectedStack.joinToString(", "))
    }
    var arch by remember(memory?.architectureNotes) { mutableStateOf(memory?.architectureNotes ?: "") }
    var conventions by remember(memory?.conventions) { mutableStateOf(memory?.conventions ?: "") }
    var pinned by remember(memory?.pinnedFacts) { mutableStateOf(memory?.pinnedFacts ?: "") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.86f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Codebase Intelligence & Memory", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(18.dp))
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("AUTO-INDEXED PROJECT CONTEXT", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = "Files: ${intelligenceReport.totalFiles} • Stack: ${intelligenceReport.detectedStack.joinToString(", ").ifBlank { "General" }}",
                            fontSize = 11.sp
                        )
                        if (intelligenceReport.keySymbols.isNotEmpty()) {
                            Text(
                                text = "Symbols: ${intelligenceReport.keySymbols.take(10).joinToString(", ")}",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = stack,
                    onValueChange = { stack = it },
                    label = { Text("Tech Stack & Frameworks") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("memory_stack_input")
                )
                OutlinedTextField(
                    value = arch,
                    onValueChange = { arch = it },
                    label = { Text("Architecture Notes") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = conventions,
                    onValueChange = { conventions = it },
                    label = { Text("Coding Conventions & Constraints") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pinned,
                    onValueChange = { pinned = it },
                    label = { Text("Pinned Facts for AI Agents") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        onSaveMemory(stack, arch, conventions, pinned)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth().testTag("save_project_memory_btn")
                ) {
                    Text("Save Project AI Memory")
                }
            }
        }
    }
}

@Composable
fun TrashRecoveryDialog(
    deletedProjects: List<DeletedProjectEntity>,
    onRestore: (Long) -> Unit,
    onPurge: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val formatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(LereonIcons.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Trash & Project Recovery", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        },
        text = {
            if (deletedProjects.isEmpty()) {
                Text("Trash is empty. Deleted projects are automatically backed up here before permanent removal.", fontSize = 12.sp, color = Color.Gray)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(deletedProjects, key = { it.id }) { item ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(item.name, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(
                                    text = "${item.fileCount} files • Deleted ${formatter.format(Date(item.deletedAt))}",
                                    fontSize = 10.sp,
                                    color = Color.Gray
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { onRestore(item.id) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.height(32.dp)
                                    ) {
                                        Text("Restore", fontSize = 11.sp)
                                    }
                                    OutlinedButton(
                                        onClick = { onPurge(item.id) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.height(32.dp)
                                    ) {
                                        Text("Delete Forever", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun FileHistoryDialog(
    activeFile: FileEntity?,
    snapshots: List<FileHistoryEntity>,
    onRestoreSnapshot: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val formatter = remember { SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text("Version History: ${activeFile?.name ?: "File"}", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        },
        text = {
            if (snapshots.isEmpty()) {
                Text("No previous snapshots recorded yet. Edit and save the file to build version history.", fontSize = 12.sp, color = Color.Gray)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(snapshots, key = { it.id }) { snap ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(snap.summary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                    Text(snap.changeSource, fontSize = 10.sp, color = MaterialTheme.colorScheme.primary)
                                }
                                Text(
                                    text = "${formatter.format(Date(snap.createdAt))} • ${snap.content.lines().size} lines",
                                    fontSize = 10.sp,
                                    color = Color.Gray
                                )
                                Text(
                                    text = snap.content.take(120).replace("\n", " "),
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                                Button(
                                    onClick = {
                                        onRestoreSnapshot(snap.id)
                                        onDismiss()
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Text("Restore This Version", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun DeploymentDialog(
    summary: DeploymentSummary,
    statusMessage: String?,
    onExportWebDist: () -> Unit,
    onExportWebIdeForPc: () -> Unit = {},
    onPreviewWebIde: () -> Unit = {},
    onExportProjectZip: () -> Unit,
    onImportZip: () -> Unit,
    onExportApk: () -> Unit,
    onDismiss: () -> Unit
) {
    val isLightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val successAccent = if (isLightSurface) Color(0xFF1B873F) else Color(0xFF69F0AE)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(LereonIcons.CloudUpload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Deployment & Export", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${summary.projectName} • Health ${summary.healthScore}/100", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(summary.artifactNote, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Text(statusMessage, fontSize = 11.sp, color = successAccent, fontWeight = FontWeight.Medium)
                }

                Button(
                    onClick = onExportWebIdeForPc,
                    modifier = Modifier.fillMaxWidth().testTag("deploy_web_ide_pc_btn")
                ) {
                    Icon(LereonIcons.Dashboard, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export Web IDE for PC / Any Browser (.zip)", fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onPreviewWebIde()
                    },
                    modifier = Modifier.fillMaxWidth().testTag("deploy_preview_web_ide_btn")
                ) {
                    Icon(LereonIcons.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Launch Web IDE Companion Preview", fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = onExportWebDist,
                    modifier = Modifier.fillMaxWidth().testTag("deploy_web_dist_btn")
                ) {
                    Icon(LereonIcons.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Package Web Dist ZIP (Netlify / Pages)", fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = onExportProjectZip,
                    modifier = Modifier.fillMaxWidth().testTag("deploy_project_zip_btn")
                ) {
                    Icon(LereonIcons.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export Full Project Source ZIP", fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = onImportZip,
                    modifier = Modifier.fillMaxWidth().testTag("deploy_import_zip_btn")
                ) {
                    Icon(LereonIcons.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Import Project from ZIP Archive", fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = onExportApk,
                    modifier = Modifier.fillMaxWidth().testTag("deploy_export_apk_btn")
                ) {
                    Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Share Installed Lereon Studio APK", fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebIdePreviewDialog(
    onExportForPc: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.90f)
                .testTag("web_ide_preview_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Lereon Studio Web (PC / Browser)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            text = "Offline HTML5 IDE • Works on Windows, macOS, Linux & iOS",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = onExportForPc,
                            modifier = Modifier.testTag("web_ide_dialog_export_btn")
                        ) {
                            Text("Export ZIP", fontSize = 12.sp)
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(36.dp).testTag("web_ide_dialog_close_btn")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close Web IDE", modifier = Modifier.size(18.dp))
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = true
                            webViewClient = WebViewClient()
                            loadUrl("file:///android_asset/lereon_web/index.html")
                        }
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun GitHubWorkspaceDialog(
    githubUsername: String,
    githubRepos: List<GitHubRepoSummary>,
    isBusy: Boolean,
    statusMessage: String?,
    onCloneRepo: (fullName: String, branch: String) -> Unit,
    onCreateRepo: (name: String, description: String, privateRepo: Boolean) -> Unit,
    onOpenAccountSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    var cloneFullName by remember { mutableStateOf("") }
    var cloneBranch by remember { mutableStateOf("main") }
    var newRepoName by remember { mutableStateOf("") }
    var newRepoDesc by remember { mutableStateOf("") }
    var isPrivate by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.86f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(LereonIcons.Hub, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("GitHub Clone & Repo Manager", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(18.dp))
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Text(statusMessage, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                }

                if (githubUsername.isBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Public repos can be cloned anytime. Link your PAT in Settings -> Account to clone private repos, create repos, or push commits.", fontSize = 11.sp)
                            OutlinedButton(onClick = {
                                onDismiss()
                                onOpenAccountSettings()
                            }) {
                                Text("Link GitHub PAT", fontSize = 11.sp)
                            }
                        }
                    }
                }

                Text("Clone Repository into New Room Project", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                OutlinedTextField(
                    value = cloneFullName,
                    onValueChange = { cloneFullName = it },
                    label = { Text("owner/repo or URL") },
                    placeholder = { Text("e.g. octocat/Hello-World") },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                    modifier = Modifier.fillMaxWidth().testTag("github_clone_input")
                )
                OutlinedTextField(
                    value = cloneBranch,
                    onValueChange = { cloneBranch = it },
                    label = { Text("Branch") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { onCloneRepo(cloneFullName, cloneBranch.ifBlank { "main" }) },
                    enabled = !isBusy && cloneFullName.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().testTag("github_clone_confirm_btn")
                ) {
                    Text(if (isBusy) "Cloning..." else "Clone into Workspace")
                }

                if (githubRepos.isNotEmpty()) {
                    Text("Your Linked Repositories (Tap to Clone)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    githubRepos.take(6).forEach { repo ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onCloneRepo(repo.fullName, repo.defaultBranch.ifBlank { "main" })
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(repo.fullName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                    Text("${repo.language} • ${repo.defaultBranch}", fontSize = 10.sp, color = Color.Gray)
                                }
                                Text("Clone", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                if (githubUsername.isNotBlank()) {
                    HorizontalDivider()
                    Text("Create New GitHub Repository", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    OutlinedTextField(
                        value = newRepoName,
                        onValueChange = { newRepoName = it },
                        label = { Text("New Repo Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newRepoDesc,
                        onValueChange = { newRepoDesc = it },
                        label = { Text("Description") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isPrivate, onCheckedChange = { isPrivate = it })
                        Text("Private Repository", fontSize = 12.sp)
                    }
                    Button(
                        onClick = { onCreateRepo(newRepoName, newRepoDesc, isPrivate) },
                        enabled = !isBusy && newRepoName.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Create Repo on GitHub")
                    }
                }
            }
        }
    }
}

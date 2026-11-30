package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.FileEntity
import com.example.model.CodeLanguage
import com.example.ui.theme.LereonIcons
import com.example.util.CodeSymbol
import com.example.util.SymbolOutlineEngine

data class PaletteCommandItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: String,
    val icon: ImageVector,
    val onRun: () -> Unit
)

enum class QuickOpenMode(val label: String) {
    ALL("All"),
    FILES("Files"),
    COMMANDS("> Commands"),
    SYMBOLS("@ Symbols"),
    LINE(": Line")
}

@Composable
fun CommandPaletteDialog(
    files: List<FileEntity>,
    onDismiss: () -> Unit,
    onSelectFile: (FileEntity) -> Unit,
    onFormatActiveFile: () -> Unit,
    onOpenQualitySuite: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenProjectMemory: () -> Unit,
    onOpenFileHistory: () -> Unit,
    onOpenTrashRecovery: () -> Unit,
    onOpenDeployment: () -> Unit,
    onOpenGitHubWorkspace: () -> Unit,
    onNewTerminalSession: () -> Unit,
    onOpenProjectSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDevToolbox: () -> Unit = {},
    onOpenProjectSettings: () -> Unit = {},
    onRunActiveFile: () -> Unit = {},
    onToggleRunConsole: () -> Unit = {},
    onOpenSymbolOutline: () -> Unit = {},
    onOpenSnippetLibrary: () -> Unit = {},
    activeLanguage: CodeLanguage = CodeLanguage.TEXT,
    editorText: String = "",
    onJumpToLine: (Int) -> Unit = {},
    onOpenDeviceFolder: () -> Unit = {},
    onOpenDeviceFiles: () -> Unit = {},
    onRefreshDeviceFolder: () -> Unit = {},
    hasLinkedDeviceFolder: Boolean = false,
    onOpenDiff: () -> Unit = {},
    hasActiveFile: Boolean = false
) {
    var query by remember { mutableStateOf("") }
    var selectedMode by remember { mutableStateOf(QuickOpenMode.ALL) }

    val effectiveMode = remember(query, selectedMode) {
        when {
            query.startsWith(">") -> QuickOpenMode.COMMANDS
            query.startsWith("@") -> QuickOpenMode.SYMBOLS
            query.startsWith(":") -> QuickOpenMode.LINE
            else -> selectedMode
        }
    }

    val cleanTerm = remember(query) {
        query.trimStart('>', '@', ':', ' ').trim()
    }

    val commands = remember(hasLinkedDeviceFolder, hasActiveFile) {
        buildList {
            add(
                PaletteCommandItem(
                    id = "run_active_file",
                    title = "Run Active File (On-Device)",
                    subtitle = "Execute Python, SQL, Kotlin, Java, JS/TS, Shell, or JSON immediately",
                    category = "RUNTIME",
                    icon = Icons.Default.PlayArrow,
                    onRun = onRunActiveFile
                )
            )
            add(
                PaletteCommandItem(
                    id = "toggle_run_console",
                    title = "Toggle Run Output Console",
                    subtitle = "Show or hide the collapsible code execution console & stdin",
                    category = "RUNTIME",
                    icon = LereonIcons.Terminal,
                    onRun = onToggleRunConsole
                )
            )
            if (hasActiveFile) {
                add(
                    PaletteCommandItem(
                        id = "working_tree_diff",
                        title = "View Working Tree Diff",
                        subtitle = "Compare active editor buffer against last saved baseline or revert",
                        category = "SOURCE CONTROL",
                        icon = LereonIcons.Difference,
                        onRun = onOpenDiff
                    )
                )
            }
            add(
                PaletteCommandItem(
                    id = "open_device_folder",
                    title = "Open Folder from Device",
                    subtitle = "Mount a device directory with two-way Storage Access Framework sync",
                    category = "DEVICE SYNC",
                    icon = LereonIcons.FolderCopy,
                    onRun = onOpenDeviceFolder
                )
            )
            add(
                PaletteCommandItem(
                    id = "open_device_files",
                    title = "Bring File(s) from Device",
                    subtitle = "Pick individual local files to edit directly with live writeback",
                    category = "DEVICE SYNC",
                    icon = LereonIcons.FolderOpen,
                    onRun = onOpenDeviceFiles
                )
            )
            if (hasLinkedDeviceFolder) {
                add(
                    PaletteCommandItem(
                        id = "refresh_device_folder",
                        title = "Refresh from Linked Device Folder",
                        subtitle = "Pull external changes and new files from the linked device tree",
                        category = "DEVICE SYNC",
                        icon = LereonIcons.Sync,
                        onRun = onRefreshDeviceFolder
                    )
                )
            }
            add(
                PaletteCommandItem(
                    id = "symbol_outline",
                    title = "Code Outline & Symbols",
                    subtitle = "Jump directly to any class, function, component, table, or heading",
                    category = "NAVIGATION",
                    icon = LereonIcons.FormatListNumbered,
                    onRun = onOpenSymbolOutline
                )
            )
            add(
                PaletteCommandItem(
                    id = "snippet_library",
                    title = "Insert Code Snippet",
                    subtitle = "Browse language templates and insert reusable code blocks",
                    category = "WORKBENCH",
                    icon = LereonIcons.Bolt,
                    onRun = onOpenSnippetLibrary
                )
            )
            add(
                PaletteCommandItem(
                    id = "quality_suite",
                    title = "Run Quality & Test Suite",
                    subtitle = "Run static analyzer, delimiter checks, JSON validation & Secret Guard",
                    category = "DEVELOPMENT",
                    icon = Icons.Default.CheckCircle,
                    onRun = onOpenQualitySuite
                )
            )
            add(
                PaletteCommandItem(
                    id = "dev_toolbox",
                    title = "Developer Toolbox (JSON / Regex / Hash)",
                    subtitle = "Format JSON, test regex groups, Base64/URL encode & generate UUID/SHA-256",
                    category = "DEVELOPMENT",
                    icon = LereonIcons.Tune,
                    onRun = onOpenDevToolbox
                )
            )
            add(
                PaletteCommandItem(
                    id = "project_settings",
                    title = "Project Settings & Dependencies",
                    subtitle = "Configure project name, branch, build health & parsed dependencies",
                    category = "WORKBENCH",
                    icon = Icons.Default.Settings,
                    onRun = onOpenProjectSettings
                )
            )
            add(
                PaletteCommandItem(
                    id = "format_file",
                    title = "Format Active File",
                    subtitle = "Auto-indent braces, HTML/XML tags & pretty-print JSON",
                    category = "WORKBENCH",
                    icon = LereonIcons.Code,
                    onRun = onFormatActiveFile
                )
            )
            add(
                PaletteCommandItem(
                    id = "project_search",
                    title = "Find & Replace in Workspace",
                    subtitle = "Search and replace across all project files",
                    category = "WORKBENCH",
                    icon = LereonIcons.FindReplace,
                    onRun = onOpenProjectSearch
                )
            )
            add(
                PaletteCommandItem(
                    id = "extensions",
                    title = "Extensions & Modules Manager",
                    subtitle = "Configure Auto-Lint, Secret Guard, Live Console & Format-on-Save",
                    category = "WORKBENCH",
                    icon = LereonIcons.DashboardCustomize,
                    onRun = onOpenExtensions
                )
            )
            add(
                PaletteCommandItem(
                    id = "project_memory",
                    title = "AI Project Memory & Codebase Intelligence",
                    subtitle = "Inspect detected stack, symbols & persistent architectural memory",
                    category = "AI INTELLIGENCE",
                    icon = LereonIcons.SmartToy,
                    onRun = onOpenProjectMemory
                )
            )
            add(
                PaletteCommandItem(
                    id = "file_history",
                    title = "File Version History",
                    subtitle = "Browse and restore saved snapshots of the active file",
                    category = "WORKBENCH",
                    icon = LereonIcons.History,
                    onRun = onOpenFileHistory
                )
            )
            add(
                PaletteCommandItem(
                    id = "new_terminal",
                    title = "New Terminal Session",
                    subtitle = "Open an isolated shell tab with persistent working directory & env",
                    category = "DEVELOPMENT",
                    icon = LereonIcons.Terminal,
                    onRun = onNewTerminalSession
                )
            )
            add(
                PaletteCommandItem(
                    id = "github_workspace",
                    title = "GitHub Clone / Create / Push",
                    subtitle = "Clone repositories, create repos & push files via GitHub API",
                    category = "SOURCE CONTROL",
                    icon = LereonIcons.Hub,
                    onRun = onOpenGitHubWorkspace
                )
            )
            add(
                PaletteCommandItem(
                    id = "trash_recovery",
                    title = "Trash & Project Recovery",
                    subtitle = "Restore previously deleted projects from local JSON snapshots",
                    category = "CLOUD & RECOVERY",
                    icon = LereonIcons.DeleteOutline,
                    onRun = onOpenTrashRecovery
                )
            )
            add(
                PaletteCommandItem(
                    id = "deploy_export",
                    title = "Deployment & Export Center",
                    subtitle = "Build Netlify/Web dist ZIP, export project ZIP, or share APK",
                    category = "DEPLOYMENT",
                    icon = LereonIcons.CloudUpload,
                    onRun = onOpenDeployment
                )
            )
            add(
                PaletteCommandItem(
                    id = "settings",
                    title = "Open IDE Settings",
                    subtitle = "Configure AI routing, workspace Appearance theme, syntax colors & Cloud Sync",
                    category = "WORKBENCH",
                    icon = Icons.Default.Settings,
                    onRun = onOpenSettings
                )
            )
        }
    }

    val extractedSymbols = remember(editorText, activeLanguage) {
        if (editorText.isBlank()) emptyList()
        else SymbolOutlineEngine.extractSymbols(editorText, activeLanguage)
    }

    val filteredCommands = remember(cleanTerm, commands, effectiveMode) {
        if (effectiveMode != QuickOpenMode.ALL && effectiveMode != QuickOpenMode.COMMANDS) {
            emptyList()
        } else if (cleanTerm.isBlank()) {
            commands
        } else {
            commands.filter {
                it.title.contains(cleanTerm, ignoreCase = true) ||
                    it.subtitle.contains(cleanTerm, ignoreCase = true) ||
                    it.category.contains(cleanTerm, ignoreCase = true)
            }
        }
    }

    val filteredFiles = remember(cleanTerm, files, effectiveMode) {
        if (effectiveMode != QuickOpenMode.ALL && effectiveMode != QuickOpenMode.FILES) {
            emptyList()
        } else {
            val sources = files.filter { !it.isFolder }
            if (cleanTerm.isBlank()) sources.take(if (effectiveMode == QuickOpenMode.FILES) 40 else 10)
            else sources.filter {
                it.name.contains(cleanTerm, ignoreCase = true) ||
                    it.path.contains(cleanTerm, ignoreCase = true)
            }.take(30)
        }
    }

    val filteredSymbols = remember(cleanTerm, extractedSymbols, effectiveMode) {
        if (effectiveMode != QuickOpenMode.SYMBOLS) emptyList()
        else if (cleanTerm.isBlank()) extractedSymbols
        else extractedSymbols.filter {
            it.name.contains(cleanTerm, ignoreCase = true) ||
                it.detail.contains(cleanTerm, ignoreCase = true)
        }
    }

    val totalLines = remember(editorText) {
        if (editorText.isEmpty()) 1 else editorText.count { it == '\n' } + 1
    }
    val parsedLineNumber = remember(cleanTerm, totalLines) {
        cleanTerm.toIntOrNull()?.coerceIn(1, totalLines.coerceAtLeast(1))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.82f)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(LereonIcons.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Quick Open & Command Palette",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Close Command Palette",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(QuickOpenMode.entries) { mode ->
                        FilterChip(
                            selected = effectiveMode == mode,
                            onClick = {
                                selectedMode = mode
                                val stripped = query.trimStart('>', '@', ':')
                                query = when (mode) {
                                    QuickOpenMode.COMMANDS -> if (query.startsWith(">")) query else ">$stripped"
                                    QuickOpenMode.SYMBOLS -> if (query.startsWith("@")) query else "@$stripped"
                                    QuickOpenMode.LINE -> if (query.startsWith(":")) query else ":$stripped"
                                    QuickOpenMode.FILES, QuickOpenMode.ALL -> stripped
                                }
                            },
                            label = { Text(mode.label, fontSize = 11.sp) },
                            modifier = Modifier.testTag("palette_mode_${mode.name.lowercase()}")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(
                            text = when (effectiveMode) {
                                QuickOpenMode.FILES -> "Filter workspace files..."
                                QuickOpenMode.COMMANDS -> "Type a command (>run, >diff, >folder)..."
                                QuickOpenMode.SYMBOLS -> "Jump to @symbol in active file..."
                                QuickOpenMode.LINE -> "Enter line number (1–$totalLines)..."
                                QuickOpenMode.ALL -> "Search files, >commands, @symbols, or :line..."
                            },
                            fontSize = 12.sp
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("command_palette_search")
                )

                Spacer(modifier = Modifier.height(10.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (effectiveMode == QuickOpenMode.LINE) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = parsedLineNumber != null) {
                                        if (parsedLineNumber != null) {
                                            onDismiss()
                                            onJumpToLine(parsedLineNumber)
                                        }
                                    }
                                    .testTag("palette_go_to_line_row")
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (parsedLineNumber != null) {
                                                "Go to Line $parsedLineNumber"
                                            } else {
                                                "Type a line number (1–$totalLines)"
                                            },
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (hasActiveFile) {
                                                "Current buffer has $totalLines line(s)"
                                            } else {
                                                "Open a file first to jump to a line"
                                            },
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            if (parsedLineNumber != null) {
                                                onDismiss()
                                                onJumpToLine(parsedLineNumber)
                                            }
                                        },
                                        enabled = parsedLineNumber != null && hasActiveFile,
                                        modifier = Modifier.testTag("palette_go_to_line_btn")
                                    ) {
                                        Text("Jump", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }

                    if (effectiveMode == QuickOpenMode.SYMBOLS) {
                        if (filteredSymbols.isEmpty()) {
                            item {
                                Text(
                                    text = if (!hasActiveFile) {
                                        "Open a code file to browse @symbols."
                                    } else {
                                        "No symbols matched \"$cleanTerm\"."
                                    },
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            }
                        } else {
                            item {
                                Text(
                                    text = "ACTIVE FILE SYMBOLS (${filteredSymbols.size})",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            items(filteredSymbols, key = { "sym_${it.lineNumber}_${it.name}" }) { sym: CodeSymbol ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onDismiss()
                                            onJumpToLine(sym.lineNumber)
                                        }
                                        .testTag("palette_symbol_${sym.lineNumber}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Text(
                                                text = sym.kind.shortTag,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = FontFamily.Monospace,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = sym.name,
                                                fontSize = 12.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (sym.detail.isNotBlank()) {
                                                Text(
                                                    text = sym.detail,
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Text(
                                            text = ":${sym.lineNumber}",
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (filteredFiles.isNotEmpty()) {
                        item {
                            Text(
                                text = "WORKSPACE FILES",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        items(filteredFiles, key = { "file_${it.id}" }) { file ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onDismiss()
                                        onSelectFile(file)
                                    }
                                    .testTag("palette_file_${file.name}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(LereonIcons.Description, contentDescription = null, tint = file.language.color, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = file.name,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = file.path,
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (filteredCommands.isNotEmpty()) {
                        item {
                            if (filteredFiles.isNotEmpty()) Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "IDE COMMANDS",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        items(filteredCommands, key = { "cmd_${it.id}" }) { cmd ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onDismiss()
                                        cmd.onRun()
                                    }
                                    .testTag("palette_cmd_${cmd.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(cmd.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = cmd.title,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = cmd.subtitle,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = cmd.category,
                                        fontSize = 9.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

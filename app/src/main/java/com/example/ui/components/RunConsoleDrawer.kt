package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.CodeLanguage
import com.example.model.CodeSnippet
import com.example.model.TerminalLineType
import com.example.runtime.RunConsoleState
import com.example.ui.theme.LereonIcons
import com.example.util.CodeSymbol
import com.example.util.SnippetService
import com.example.util.SymbolKind

@Composable
fun RunConsoleDrawer(
    state: RunConsoleState,
    onStdinChange: (String) -> Unit,
    onRunAgain: () -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit,
    onFixErrorWithAi: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current
    val result = state.lastResult
    var showStdinField by remember(state.activeFilePath) { mutableStateOf(false) }
    val isLightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val successAccent = if (isLightSurface) Color(0xFF1B873F) else Color(0xFF69F0AE)
    val errorAccent = MaterialTheme.colorScheme.error
    val systemAccent = MaterialTheme.colorScheme.secondary

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            when {
                state.isRunning -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                result == null -> MaterialTheme.colorScheme.outlineVariant
                result.success -> successAccent.copy(alpha = 0.65f)
                else -> errorAccent.copy(alpha = 0.75f)
            }
        ),
        shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 148.dp, max = 260.dp)
            .testTag("run_console_drawer")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header Strip
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(
                                    color = when {
                                        state.isRunning -> MaterialTheme.colorScheme.primary
                                        result == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                        result.success -> successAccent
                                        else -> errorAccent
                                    },
                                    shape = RoundedCornerShape(4.dp)
                                )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = result?.engineLabel ?: "On-Device Code Runner",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subText = when {
                                state.isRunning -> "Executing ${state.activeFilePath}..."
                                result != null -> "Exit ${result.exitCode} • ${result.durationMs}ms • ${result.filePath}"
                                else -> state.activeFilePath.ifBlank { "Ready" }
                            }
                            Text(
                                text = subText,
                                fontSize = 9.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = if (result != null && !result.success) errorAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Surface(
                            color = if (showStdinField) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .clickable { showStdinField = !showStdinField }
                                .testTag("run_console_stdin_toggle")
                        ) {
                            Text(
                                text = "stdin",
                                fontSize = 9.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = if (showStdinField) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }

                        if (result != null && !result.success) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, errorAccent.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .clickable(onClick = onFixErrorWithAi)
                                    .testTag("run_console_fix_ai_btn")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                ) {
                                    Icon(
                                        imageVector = LereonIcons.AutoAwesome,
                                        contentDescription = "Fix error with AI",
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = "Fix AI",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = onRunAgain,
                            enabled = !state.isRunning,
                            modifier = Modifier.size(28.dp).testTag("run_console_rerun_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Re-run active file",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                val outText = result?.combinedOutput.orEmpty()
                                if (outText.isNotEmpty()) {
                                    clipboardManager.setText(AnnotatedString(outText))
                                }
                            },
                            modifier = Modifier.size(28.dp).testTag("run_console_copy_btn")
                        ) {
                            Icon(
                                imageVector = LereonIcons.ContentCopy,
                                contentDescription = "Copy run output",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                        }

                        IconButton(
                            onClick = onClear,
                            modifier = Modifier.size(28.dp).testTag("run_console_clear_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = "Clear output",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                        }

                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.size(28.dp).testTag("run_console_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close run console",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            if (showStdinField) {
                OutlinedTextField(
                    value = state.stdinInput,
                    onValueChange = onStdinChange,
                    placeholder = { Text("stdin lines for input() / readln()...", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    textStyle = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface),
                    maxLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("run_console_stdin_input")
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)

            if (state.isRunning) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(15.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Running ${state.activeFilePath}...",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            } else if (result == null) {
                Text(
                    text = "Tap Run to execute ${state.activeLanguage.displayName} directly on your device.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("run_console_output_list"),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    val displayLines = result.outputLines.ifEmpty {
                        buildList {
                            result.stdout.takeIf { it.isNotBlank() }?.lines()?.forEach {
                                add(com.example.model.TerminalLine(it, TerminalLineType.OUTPUT))
                            }
                            result.stderr.takeIf { it.isNotBlank() }?.lines()?.forEach {
                                add(com.example.model.TerminalLine(it, TerminalLineType.ERROR))
                            }
                            if (isEmpty()) {
                                add(com.example.model.TerminalLine("(Program finished with no output)", TerminalLineType.SYSTEM))
                            }
                        }
                    }
                    items(displayLines) { line ->
                        val color = when (line.type) {
                            TerminalLineType.ERROR -> errorAccent
                            TerminalLineType.SUCCESS -> successAccent
                            TerminalLineType.SYSTEM -> systemAccent
                            TerminalLineType.INPUT -> MaterialTheme.colorScheme.primary
                            TerminalLineType.OUTPUT -> MaterialTheme.colorScheme.onSurface
                        }
                        Text(
                            text = line.text,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 16.sp,
                            color = color
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SymbolOutlineDialog(
    fileName: String,
    language: CodeLanguage,
    symbols: List<CodeSymbol>,
    onSelectSymbolLine: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, symbols) {
        if (query.isBlank()) symbols
        else symbols.filter {
            it.name.contains(query, ignoreCase = true) ||
                it.detail.contains(query, ignoreCase = true) ||
                it.kind.name.contains(query, ignoreCase = true)
        }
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
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.75f)
                .testTag("symbol_outline_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = LereonIcons.FormatListNumbered,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text("Symbol Outline", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(
                                text = "$fileName • ${language.displayName} (${symbols.size})",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close symbol outline", modifier = Modifier.size(18.dp))
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Filter classes, functions, headings...", fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(17.dp)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("symbol_outline_search")
                )

                Spacer(modifier = Modifier.height(10.dp))

                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (symbols.isEmpty()) "No classes, functions, or symbols found in $fileName." else "No symbols matching \"$query\".",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filtered, key = { "${it.lineNumber}_${it.name}" }) { sym ->
                            val badgeColor = when (sym.kind) {
                                SymbolKind.CLASS -> Color(0xFFF59E0B)
                                SymbolKind.FUNCTION -> MaterialTheme.colorScheme.primary
                                SymbolKind.INTERFACE -> Color(0xFF9C27B0)
                                SymbolKind.COMPONENT -> Color(0xFF10B981)
                                SymbolKind.TABLE -> Color(0xFFE91E63)
                                SymbolKind.SELECTOR -> MaterialTheme.colorScheme.secondary
                                SymbolKind.HEADING -> MaterialTheme.colorScheme.primary
                                SymbolKind.VARIABLE -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelectSymbolLine(sym.lineNumber)
                                        onDismiss()
                                    }
                                    .testTag("symbol_item_${sym.lineNumber}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        color = badgeColor.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(5.dp)
                                    ) {
                                        Text(
                                            text = sym.kind.shortTag,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = badgeColor,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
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
                                        text = ":L${sym.lineNumber}",
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.primary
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

@Composable
fun SnippetLibraryDialog(
    language: CodeLanguage,
    onInsertSnippet: (CodeSnippet) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val allSnippets = remember(language) { SnippetService.getSnippetsForLanguage(language) }
    val filtered = remember(query, allSnippets) {
        if (query.isBlank()) allSnippets
        else allSnippets.filter {
            it.trigger.contains(query, ignoreCase = true) ||
                it.label.contains(query, ignoreCase = true) ||
                it.detail.contains(query, ignoreCase = true)
        }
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
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.75f)
                .testTag("snippet_library_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = LereonIcons.Bolt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text("Snippet Library", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(
                                text = "${language.displayName} snippets (${allSnippets.size})",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close snippet library", modifier = Modifier.size(18.dp))
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search snippets (def, comp, try, flex...)", fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(17.dp)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("snippet_library_search")
                )

                Spacer(modifier = Modifier.height(10.dp))

                val isLightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered, key = { it.trigger + it.label }) { snippet ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onInsertSnippet(snippet)
                                    onDismiss()
                                }
                                .testTag("snippet_library_item_${snippet.trigger}")
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = snippet.label,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        shape = RoundedCornerShape(4.dp)
                                    ) {
                                        Text(
                                            text = snippet.trigger,
                                            fontSize = 9.5.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = if (isLightSurface) Color(0xFF1B873F) else Color(0xFF69F0AE),
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = snippet.detail,
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = snippet.template,
                                        fontSize = 10.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(8.dp)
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

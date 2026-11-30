package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.TerminalLine
import com.example.model.TerminalLineType
import com.example.ui.theme.LereonIcons
import com.example.util.TerminalSessionState

@Composable
fun TerminalPanel(
    terminalLines: List<TerminalLine>,
    terminalInput: String,
    onInputChange: (String) -> Unit,
    onExecuteCommand: (String) -> Unit,
    onCloseTerminal: () -> Unit,
    onHistoryUp: () -> Unit = {},
    onHistoryDown: () -> Unit = {},
    availableFiles: List<String> = emptyList(),
    workingDirectory: String = "~/workspace",
    isRunning: Boolean = false,
    onStopProcess: () -> Unit = {},
    sessions: List<TerminalSessionState> = emptyList(),
    activeSessionId: String = "",
    onSelectSession: (String) -> Unit = {},
    onNewSession: () -> Unit = {},
    onCloseSession: (String) -> Unit = {},
    envCount: Int = 3,
    isExpanded: Boolean = false,
    onToggleExpand: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val clipboardManager = LocalClipboardManager.current
    var showEnvNotice by remember { mutableStateOf(false) }

    LaunchedEffect(terminalLines.size) {
        if (terminalLines.isNotEmpty()) {
            listState.animateScrollToItem(terminalLines.size - 1)
        }
    }

    val standardCommands = remember {
        listOf(
            "python3 ", "python ", "py ", "node ", "js ", "ts ", "sql ", "sqlite ",
            "kotlin ", "kt ", "java ", "run", "test", "format", "pip list",
            "ls -la", "pwd", "find .", "git status", "git branch", "git add .",
            "git commit -m \"Update\"", "git push", "cat ", "grep -rn ", "touch ",
            "mkdir ", "rm ", "wc -l ", "echo ", "date", "uname -a", "env",
            "export ", "unset ", "sync", "pull", "ai ", "open ", "clear", "help"
        )
    }

    val completions = remember(terminalInput, availableFiles) {
        val clean = terminalInput.trim().lowercase()
        if (clean.isEmpty()) {
            listOf("python3 ", "run", "test", "sql ", "ls -la", "git status", "format", "help")
        } else {
            val matchedCmds = standardCommands.filter { it.startsWith(clean) && it != clean }
            val fileCmds = listOf("cat ", "rm ", "wc ", "open ", "python3 ", "python ", "py ", "node ", "js ", "ts ", "sql ", "sqlite ", "kotlin ", "kt ", "java ", "run ")
            val matchedPrefix = fileCmds.firstOrNull { clean.startsWith(it) }
            val fileCompletions = if (matchedPrefix != null) {
                val target = clean.removePrefix(matchedPrefix)
                availableFiles.filter { it.startsWith(target, ignoreCase = true) }.map { matchedPrefix + it }
            } else emptyList()
            (matchedCmds + fileCompletions).distinct().take(6)
        }
    }

    val isLightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val successAccent = if (isLightSurface) Color(0xFF1B873F) else Color(0xFF69F0AE)
    val errorAccent = MaterialTheme.colorScheme.error
    val systemAccent = MaterialTheme.colorScheme.secondary

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (isExpanded) 420.dp else 250.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header Bar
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
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = LereonIcons.Terminal,
                            contentDescription = "Terminal",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "TERMINAL",
                            style = TextStyle(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(
                                    if (isRunning) Color(0xFFFFA000) else Color(0xFF4CAF50),
                                    RoundedCornerShape(4.dp)
                                )
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (isRunning) "running..." else "sh • $workingDirectory",
                            style = TextStyle(fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant),
                            maxLines = 1
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .clickable { onExecuteCommand("env") }
                                .padding(end = 4.dp)
                                .testTag("terminal_env_pill")
                        ) {
                            Text(
                                text = "ENV ($envCount)",
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }

                        if (isRunning) {
                            IconButton(
                                onClick = onStopProcess,
                                modifier = Modifier.size(28.dp).testTag("terminal_stop_btn")
                            ) {
                                Icon(
                                    imageVector = LereonIcons.Stop,
                                    contentDescription = "Stop running process",
                                    tint = errorAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                val allText = terminalLines.joinToString("\n") { it.text }
                                clipboardManager.setText(AnnotatedString(allText))
                                showEnvNotice = true
                            },
                            modifier = Modifier.size(28.dp).testTag("terminal_copy_all_btn")
                        ) {
                            Icon(
                                imageVector = LereonIcons.ContentCopy,
                                contentDescription = "Copy terminal output",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                        }

                        IconButton(
                            onClick = onToggleExpand,
                            modifier = Modifier.size(28.dp).testTag("terminal_resize_btn")
                        ) {
                            Icon(
                                imageVector = if (isExpanded) LereonIcons.UnfoldLess else LereonIcons.UnfoldMore,
                                contentDescription = "Resize terminal",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }

                        IconButton(
                            onClick = { onExecuteCommand("clear") },
                            modifier = Modifier.size(28.dp).testTag("terminal_clear_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = "Clear terminal",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }

                        IconButton(
                            onClick = onCloseTerminal,
                            modifier = Modifier.size(28.dp).testTag("terminal_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close terminal",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            // Multi-session tabs bar
            if (sessions.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(sessions, key = { it.id }) { session ->
                            val isSelected = session.id == activeSessionId
                            Surface(
                                color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .clickable { onSelectSession(session.id) }
                                    .testTag("terminal_session_tab_${session.title}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = session.title,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (sessions.size > 1) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Close session",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .size(12.dp)
                                                .clickable { onCloseSession(session.id) }
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .clickable { onNewSession() }
                                    .testTag("terminal_new_session_btn")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = "New terminal session",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text("New", fontSize = 10.sp, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }

            if (showEnvNotice) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Copied terminal log to clipboard.", fontSize = 10.sp, color = successAccent)
                        Text(
                            "Dismiss",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.clickable { showEnvNotice = false }
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Scrollable Streamed Output Log Area
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("terminal_output_list")
            ) {
                items(terminalLines) { line ->
                    val color = when (line.type) {
                        TerminalLineType.INPUT -> MaterialTheme.colorScheme.primary
                        TerminalLineType.OUTPUT -> MaterialTheme.colorScheme.onSurface
                        TerminalLineType.ERROR -> errorAccent
                        TerminalLineType.SUCCESS -> successAccent
                        TerminalLineType.SYSTEM -> systemAccent
                    }
                    Text(
                        text = line.text,
                        style = TextStyle(
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = color,
                            lineHeight = 16.sp
                        )
                    )
                }
            }

            // Auto-Completion & Command Suggestion Chips
            if (completions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "TAB: ",
                        style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                    completions.forEach { suggestion ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(10.dp),
                            onClick = { onInputChange(suggestion) },
                            modifier = Modifier.padding(end = 5.dp).testTag("completion_$suggestion")
                        ) {
                            Text(
                                text = suggestion,
                                style = TextStyle(
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // Command Input Row with History Arrows
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$ ",
                        style = TextStyle(
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    )
                    OutlinedTextField(
                        value = terminalInput,
                        onValueChange = onInputChange,
                        placeholder = { Text("Run shell command (e.g. ls -la, env, git status)...", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = {
                            if (terminalInput.isNotBlank()) {
                                onExecuteCommand(terminalInput)
                            }
                        }),
                        textStyle = TextStyle(
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            cursorColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("terminal_command_input")
                    )

                    IconButton(
                        onClick = onHistoryUp,
                        modifier = Modifier.size(30.dp).testTag("terminal_history_up")
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = "Previous command",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    IconButton(
                        onClick = onHistoryDown,
                        modifier = Modifier.size(30.dp).testTag("terminal_history_down")
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Next command",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            if (terminalInput.isNotBlank()) {
                                onExecuteCommand(terminalInput)
                            }
                        },
                        modifier = Modifier.size(32.dp).testTag("terminal_send_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Run command",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

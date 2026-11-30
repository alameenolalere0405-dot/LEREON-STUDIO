package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import com.example.ai.CopilotBugDiagnostic
import com.example.ai.CopilotCompletionResult
import com.example.ai.CopilotGenerationResult
import com.example.ai.CopilotSuggestionSeverity
import com.example.ui.theme.LereonIcons
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.FileEntity
import com.example.data.local.UserSettings
import com.example.model.CodeLanguage
import com.example.model.CodeSnippet
import com.example.runtime.RunConsoleState
import com.example.util.CodeFoldingEngine
import com.example.util.SyntaxVisualTransformation
import kotlinx.coroutines.launch

@Composable
fun EditorView(
    activeFile: FileEntity?,
    openTabs: List<FileEntity>,
    editorText: String,
    settings: UserSettings,
    isAutoSaving: Boolean,
    saveStatusText: String,
    suggestions: List<CodeSnippet>,
    showSuggestions: Boolean,
    onEditorTextChange: (String) -> Unit,
    onSelectTab: (FileEntity) -> Unit,
    onCloseTab: (FileEntity) -> Unit,
    onSaveExplicitly: () -> Unit,
    onTogglePreview: () -> Unit,
    onShareFile: () -> Unit,
    onInsertSnippet: (CodeSnippet) -> Unit,
    targetLine: Int? = null,
    onTargetLineConsumed: () -> Unit = {},
    onOpenProjectSearch: () -> Unit = {},
    onToggleWordWrap: () -> Unit = {},
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onFormatCode: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenQuality: () -> Unit = {},
    issueCount: Int = 0,
    onLinkToDevice: () -> Unit = {},
    isCopilotDrawerOpen: Boolean = false,
    copilotPromptInput: String = "",
    isCopilotBusy: Boolean = false,
    copilotModeLabel: String = "",
    copilotError: String? = null,
    copilotCompletion: CopilotCompletionResult? = null,
    copilotDiagnostics: List<CopilotBugDiagnostic> = emptyList(),
    copilotGeneration: CopilotGenerationResult? = null,
    onToggleCopilot: () -> Unit = {},
    onCopilotPromptChange: (String) -> Unit = {},
    onRequestCopilotCompletion: () -> Unit = {},
    onAcceptCopilotCompletion: () -> Unit = {},
    onDismissCopilotCompletion: () -> Unit = {},
    onRunCopilotBugScan: (Boolean) -> Unit = {},
    onApplyCopilotBugFix: (CopilotBugDiagnostic) -> Unit = {},
    onRunCopilotGenerate: (String?) -> Unit = {},
    onApplyCopilotGeneration: (Boolean) -> Unit = {},
    onDismissCopilotGeneration: () -> Unit = {},
    runConsoleState: RunConsoleState = RunConsoleState(),
    onRunFile: () -> Unit = {},
    onRunStdinChange: (String) -> Unit = {},
    onClearRunConsole: () -> Unit = {},
    onCloseRunConsole: () -> Unit = {},
    onFixRunErrorWithAi: () -> Unit = {},
    onOpenSymbolOutline: () -> Unit = {},
    onOpenSnippetLibrary: () -> Unit = {},
    onToggleLineComment: (Int) -> Unit = {},
    onDuplicateLine: (Int) -> Unit = {},
    onToggleRunConsole: () -> Unit = {},
    allWorkspaceFiles: List<FileEntity> = emptyList(),
    hasUnsavedDiff: Boolean = false,
    currentBranchName: String = "main",
    hasLinkedDeviceFolder: Boolean = false,
    onOpenDiff: () -> Unit = {},
    onOpenGitTab: () -> Unit = {},
    onNewFile: () -> Unit = {},
    onOpenDeviceFolder: () -> Unit = {},
    onOpenDeviceFiles: () -> Unit = {},
    onOpenCommandPalette: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isDarkSurface = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var collapsedLines by remember(activeFile?.id) { mutableStateOf(setOf<Int>()) }
    var showEditorMoreMenu by remember { mutableStateOf(false) }
    var showAccessoryBar by remember { mutableStateOf(true) }
    var showBreadcrumbSiblingMenu by remember { mutableStateOf(false) }

    // Find and Replace state
    var isFindReplaceOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var currentMatchIndex by remember { mutableIntStateOf(0) }

    // Go to line state
    var showGoToLineDialog by remember { mutableStateOf(false) }
    var goToLineInput by remember { mutableStateOf("") }

    val coroutineScope = rememberCoroutineScope()
    val verticalScrollState = rememberScrollState()
    val horizontalScrollState = rememberScrollState()
    val density = LocalDensity.current

    var textLayoutResult by remember(activeFile?.id) { mutableStateOf<TextLayoutResult?>(null) }
    var textFieldValue by remember(activeFile?.id) {
        mutableStateOf(TextFieldValue(text = editorText, selection = TextRange(0)))
    }
    if (textFieldValue.text != editorText) {
        textFieldValue = TextFieldValue(
            text = editorText,
            selection = TextRange(
                textFieldValue.selection.start.coerceIn(0, editorText.length),
                textFieldValue.selection.end.coerceIn(0, editorText.length)
            )
        )
    }

    val lines = remember(editorText) {
        editorText.split("\n")
    }

    val lineStarts = remember(editorText) {
        EditorGutterCalculator.computeLineStartOffsets(editorText)
    }

    val activeCursorLine = remember(lineStarts, textFieldValue.selection.start) {
        EditorGutterCalculator.lineNumberForOffset(lineStarts, textFieldValue.selection.start)
    }
    val activeCursorCol = remember(lineStarts, textFieldValue.selection.start) {
        EditorGutterCalculator.columnNumberForOffset(lineStarts, textFieldValue.selection.start)
    }
    val diagnosticsByLine = remember(copilotDiagnostics, activeFile?.path) {
        copilotDiagnostics
            .filter { activeFile == null || it.filePath.isBlank() || it.filePath == activeFile.path }
            .groupBy { it.lineNumber }
            .mapValues { (_, items) ->
                items.minByOrNull { diag ->
                    when (diag.severity) {
                        CopilotSuggestionSeverity.ERROR -> 0
                        CopilotSuggestionSeverity.WARNING -> 1
                        CopilotSuggestionSeverity.OPTIMIZATION -> 2
                    }
                }?.severity ?: CopilotSuggestionSeverity.OPTIMIZATION
            }
    }

    val foldRegions = remember(lines, activeFile?.language) {
        if (activeFile != null) {
            CodeFoldingEngine.findFoldRegions(lines, activeFile.language)
        } else {
            emptyList()
        }
    }

    val foldRegionMap = remember(foldRegions) {
        foldRegions.associateBy { it.startLine }
    }

    val activeCollapsedLines = if (settings.codeFoldingEnabled) collapsedLines else emptySet()
    val hiddenLineSet = remember(activeCollapsedLines, foldRegions) {
        if (activeCollapsedLines.isEmpty()) emptySet()
        else CodeFoldingEngine.getHiddenLineIndices(activeCollapsedLines, foldRegions)
    }

    // Calculate match indices
    val matchIndices = remember(editorText, searchQuery) {
        if (searchQuery.isBlank()) {
            emptyList()
        } else {
            val list = mutableListOf<Int>()
            var idx = 0
            while (idx < editorText.length) {
                val found = editorText.indexOf(searchQuery, idx, ignoreCase = true)
                if (found == -1) break
                list.add(found)
                idx = found + searchQuery.length
            }
            list
        }
    }

    // Keep active match index in bounds
    LaunchedEffect(matchIndices.size) {
        if (matchIndices.isEmpty()) {
            currentMatchIndex = 0
        } else if (currentMatchIndex >= matchIndices.size) {
            currentMatchIndex = matchIndices.size - 1
        }
    }

    val visualTransformation = remember(
        activeFile?.language,
        searchQuery,
        currentMatchIndex,
        settings.syntaxTheme,
        settings.customKeywordColor,
        settings.customStringColor,
        settings.customCommentColor,
        settings.customNumberColor,
        settings.customFunctionColor,
        activeCollapsedLines,
        foldRegions
    ) {
        SyntaxVisualTransformation(
            language = activeFile?.language ?: CodeLanguage.TEXT,
            searchQuery = searchQuery,
            activeMatchIndex = if (matchIndices.isNotEmpty()) currentMatchIndex else -1,
            syntaxThemeName = settings.syntaxTheme,
            customKeywordColor = Color(settings.customKeywordColor),
            customStringColor = Color(settings.customStringColor),
            customCommentColor = Color(settings.customCommentColor),
            customNumberColor = Color(settings.customNumberColor),
            customFunctionColor = Color(settings.customFunctionColor),
            collapsedStartLines = activeCollapsedLines,
            foldRegions = foldRegions
        )
    }

    val transformedPreview = remember(editorText, visualTransformation) {
        visualTransformation.filter(AnnotatedString(editorText))
    }

    // Smoothly scroll to target line using measured TextLayoutResult coordinates
    LaunchedEffect(targetLine, activeFile?.id, textLayoutResult) {
        val target = targetLine
        if (target != null && target > 0) {
            val lineIdx = (target - 1).coerceIn(0, (lineStarts.size - 1).coerceAtLeast(0))
            val layout = textLayoutResult
            val scrollOffset = if (layout != null && lineStarts.isNotEmpty()) {
                val transOffset = transformedPreview.offsetMapping
                    .originalToTransformed(lineStarts[lineIdx].coerceIn(0, editorText.length))
                    .coerceIn(0, layout.layoutInput.text.length)
                val visualLine = layout.getLineForOffset(transOffset)
                    .coerceIn(0, (layout.lineCount - 1).coerceAtLeast(0))
                layout.getLineTop(visualLine).toInt().coerceAtLeast(0)
            } else {
                (lineIdx * 54).coerceAtLeast(0)
            }
            verticalScrollState.animateScrollTo(scrollOffset)
            if (layout != null) {
                val targetStart = lineStarts[lineIdx].coerceIn(0, editorText.length)
                textFieldValue = textFieldValue.copy(selection = TextRange(targetStart))
                onTargetLineConsumed()
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // --- Open Tabs Bar ---
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(openTabs, key = { it.id }) { tab ->
                    val isSelected = tab.id == activeFile?.id
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.background
                                else MaterialTheme.colorScheme.surfaceContainerLow
                            )
                            .clickable { onSelectTab(tab) }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(tab.language.color, RoundedCornerShape(2.dp))
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tab.name + if (tab.isDirty) " •" else "",
                            style = TextStyle(
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close tab",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(14.dp)
                                .clickable { onCloseTab(tab) }
                        )
                    }
                    VerticalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        thickness = 1.dp,
                        modifier = Modifier.fillMaxHeight()
                    )
                }
            }
        }

        // --- Minimalist Status / Action Bar ---
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isAutoSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(11.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Auto-saving...",
                            style = TextStyle(fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                        )
                    } else {
                        if (activeFile?.deviceUri?.isNotBlank() == true) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(Color(0xFF10B981), RoundedCornerShape(50))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = saveStatusText,
                            style = TextStyle(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (issueCount > 0) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .clickable { onOpenQuality() }
                                .testTag("action_diagnostics_pill")
                        ) {
                            Text(
                                text = "$issueCount!",
                                style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (activeFile != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(14.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                            ),
                            modifier = Modifier
                                .clickable(onClick = onRunFile)
                                .testTag("action_run_code")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Run ${activeFile.name}",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "Run",
                                    style = TextStyle(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(5.dp))
                    }

                    if (activeFile != null) {
                        Surface(
                            color = if (isCopilotDrawerOpen) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isCopilotDrawerOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .clickable(onClick = onToggleCopilot)
                                .testTag("editor_copilot_toggle_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = LereonIcons.AutoAwesome,
                                    contentDescription = "AI Code Copilot",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (copilotDiagnostics.isNotEmpty()) "Copilot (${copilotDiagnostics.size})" else "Copilot",
                                    style = TextStyle(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                    }

                    IconButton(
                        onClick = onUndo,
                        enabled = canUndo,
                        modifier = Modifier.size(34.dp).testTag("action_undo")
                    ) {
                        Icon(
                            imageVector = LereonIcons.Undo,
                            contentDescription = "Undo",
                            tint = if (canUndo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    IconButton(
                        onClick = onSaveExplicitly,
                        modifier = Modifier.size(34.dp).testTag("action_save")
                    ) {
                        Icon(
                            imageVector = LereonIcons.Save,
                            contentDescription = "Save file",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showEditorMoreMenu = true },
                            modifier = Modifier.size(34.dp).testTag("editor_more_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "More Editor Actions",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showEditorMoreMenu,
                            onDismissRequest = { showEditorMoreMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("AI Code Copilot") },
                                leadingIcon = { Icon(LereonIcons.AutoAwesome, contentDescription = null) },
                                enabled = activeFile != null,
                                onClick = {
                                    showEditorMoreMenu = false
                                    onToggleCopilot()
                                },
                                modifier = Modifier.testTag("action_open_copilot")
                            )
                            DropdownMenuItem(
                                text = { Text("Smart Complete Next Block") },
                                leadingIcon = { Icon(LereonIcons.Bolt, contentDescription = null) },
                                enabled = activeFile != null,
                                onClick = {
                                    showEditorMoreMenu = false
                                    onRequestCopilotCompletion()
                                },
                                modifier = Modifier.testTag("action_copilot_complete")
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Run File Output Console") },
                                leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null) },
                                enabled = activeFile != null,
                                onClick = {
                                    showEditorMoreMenu = false
                                    onToggleRunConsole()
                                },
                                modifier = Modifier.testTag("action_toggle_run_console")
                            )
                            DropdownMenuItem(
                                text = { Text("Live Preview") },
                                leadingIcon = { Icon(LereonIcons.Visibility, contentDescription = null) },
                                onClick = {
                                    showEditorMoreMenu = false
                                    onTogglePreview()
                                },
                                modifier = Modifier.testTag("action_preview")
                            )
                            DropdownMenuItem(
                                text = { Text("Symbol Outline") },
                                leadingIcon = { Icon(LereonIcons.FormatListNumbered, contentDescription = null) },
                                enabled = activeFile != null,
                                onClick = {
                                    showEditorMoreMenu = false
                                    onOpenSymbolOutline()
                                },
                                modifier = Modifier.testTag("action_symbol_outline")
                            )
                            DropdownMenuItem(
                                text = { Text("Snippet Library") },
                                leadingIcon = { Icon(LereonIcons.Bolt, contentDescription = null) },
                                enabled = activeFile != null,
                                onClick = {
                                    showEditorMoreMenu = false
                                    onOpenSnippetLibrary()
                                },
                                modifier = Modifier.testTag("action_snippet_library")
                            )
                            DropdownMenuItem(
                                text = { Text("Toggle Line Comment") },
                                leadingIcon = { Icon(LereonIcons.Code, contentDescription = null) },
                                enabled = activeFile != null,
                                onClick = {
                                    showEditorMoreMenu = false
                                    onToggleLineComment((activeCursorLine - 1).coerceAtLeast(0))
                                },
                                modifier = Modifier.testTag("action_toggle_comment")
                            )
                            DropdownMenuItem(
                                text = { Text("Duplicate Line") },
                                leadingIcon = { Icon(LereonIcons.ContentCopy, contentDescription = null) },
                                enabled = activeFile != null,
                                onClick = {
                                    showEditorMoreMenu = false
                                    onDuplicateLine((activeCursorLine - 1).coerceAtLeast(0))
                                },
                                modifier = Modifier.testTag("action_duplicate_line")
                            )
                            DropdownMenuItem(
                                text = { Text("Find & Replace") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                onClick = {
                                    showEditorMoreMenu = false
                                    isFindReplaceOpen = !isFindReplaceOpen
                                },
                                modifier = Modifier.testTag("action_find_replace")
                            )
                            DropdownMenuItem(
                                text = { Text("Find in All Files") },
                                leadingIcon = { Icon(LereonIcons.FindInPage, contentDescription = null) },
                                onClick = {
                                    showEditorMoreMenu = false
                                    onOpenProjectSearch()
                                },
                                modifier = Modifier.testTag("action_find_in_files")
                            )
                            DropdownMenuItem(
                                text = { Text("Format Code") },
                                leadingIcon = { Icon(LereonIcons.AutoAwesome, contentDescription = null) },
                                enabled = activeFile != null,
                                onClick = {
                                    showEditorMoreMenu = false
                                    onFormatCode()
                                },
                                modifier = Modifier.testTag("action_format")
                            )
                            if (canRedo) {
                                DropdownMenuItem(
                                    text = { Text("Redo") },
                                    leadingIcon = { Icon(LereonIcons.Undo, contentDescription = null) },
                                    onClick = {
                                        showEditorMoreMenu = false
                                        onRedo()
                                    }
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Save Copy / Link to Device") },
                                leadingIcon = { Icon(LereonIcons.FolderOpen, contentDescription = null) },
                                enabled = activeFile != null,
                                onClick = {
                                    showEditorMoreMenu = false
                                    onLinkToDevice()
                                },
                                modifier = Modifier.testTag("action_link_device")
                            )
                            DropdownMenuItem(
                                text = { Text("Working Tree Diff") },
                                leadingIcon = { Icon(LereonIcons.Difference, contentDescription = null) },
                                enabled = activeFile != null,
                                onClick = {
                                    showEditorMoreMenu = false
                                    onOpenDiff()
                                },
                                modifier = Modifier.testTag("action_open_diff")
                            )
                            DropdownMenuItem(
                                text = { Text("Version History") },
                                leadingIcon = { Icon(LereonIcons.History, contentDescription = null) },
                                enabled = activeFile != null,
                                onClick = {
                                    showEditorMoreMenu = false
                                    onOpenHistory()
                                },
                                modifier = Modifier.testTag("action_file_history")
                            )
                            DropdownMenuItem(
                                text = { Text(if (issueCount > 0) "Diagnostics ($issueCount issues)" else "Quality Diagnostics") },
                                leadingIcon = { Icon(Icons.Default.CheckCircle, contentDescription = null) },
                                onClick = {
                                    showEditorMoreMenu = false
                                    onOpenQuality()
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(if (settings.wordWrap) "Word Wrap: On" else "Word Wrap: Off") },
                                leadingIcon = { Icon(LereonIcons.WrapText, contentDescription = null) },
                                onClick = {
                                    showEditorMoreMenu = false
                                    onToggleWordWrap()
                                },
                                modifier = Modifier.testTag("action_word_wrap")
                            )
                            DropdownMenuItem(
                                text = { Text("Go to Line") },
                                leadingIcon = { Icon(LereonIcons.FormatListNumbered, contentDescription = null) },
                                onClick = {
                                    showEditorMoreMenu = false
                                    showGoToLineDialog = true
                                },
                                modifier = Modifier.testTag("action_go_to_line")
                            )
                            if (settings.codeFoldingEnabled && foldRegions.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text(if (collapsedLines.isEmpty()) "Fold All Blocks" else "Unfold All Blocks") },
                                    leadingIcon = {
                                        Icon(
                                            if (collapsedLines.isEmpty()) LereonIcons.UnfoldLess else LereonIcons.UnfoldMore,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        showEditorMoreMenu = false
                                        collapsedLines = if (collapsedLines.isEmpty()) {
                                            foldRegions.map { it.startLine }.toSet()
                                        } else {
                                            emptySet()
                                        }
                                    },
                                    modifier = Modifier.testTag("action_toggle_folds")
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Share File") },
                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                enabled = activeFile != null,
                                onClick = {
                                    showEditorMoreMenu = false
                                    onShareFile()
                                },
                                modifier = Modifier.testTag("action_share_active")
                            )
                        }
                    }
                }
            }
        }

        // --- Interactive VS Code Breadcrumbs Strip ---
        if (activeFile != null) {
            val segments = remember(activeFile.path) {
                activeFile.path.split('/').filter { it.isNotBlank() }
            }
            val siblingFiles = remember(allWorkspaceFiles, openTabs, activeFile.parentPath) {
                val pool = if (allWorkspaceFiles.isNotEmpty()) allWorkspaceFiles else openTabs
                pool.filter { !it.isFolder && it.parentPath == activeFile.parentPath }
                    .sortedBy { it.name.lowercase() }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f), thickness = 1.dp)
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_breadcrumbs_bar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .clickable(enabled = siblingFiles.isNotEmpty()) {
                                    showBreadcrumbSiblingMenu = true
                                }
                                .padding(vertical = 2.dp)
                                .testTag("breadcrumb_path_btn")
                        ) {
                            Icon(
                                imageVector = LereonIcons.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            segments.forEachIndexed { idx, part ->
                                val isLast = idx == segments.lastIndex
                                Text(
                                    text = part,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isLast) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!isLast) {
                                    Icon(
                                        imageVector = LereonIcons.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                            if (siblingFiles.size > 1) {
                                Icon(
                                    imageVector = LereonIcons.ExpandMore,
                                    contentDescription = "Switch sibling file",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showBreadcrumbSiblingMenu,
                            onDismissRequest = { showBreadcrumbSiblingMenu = false }
                        ) {
                            siblingFiles.forEach { sibling ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = sibling.name,
                                            fontWeight = if (sibling.id == activeFile.id) FontWeight.Bold else FontWeight.Normal,
                                            color = if (sibling.id == activeFile.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(LereonIcons.Description, contentDescription = null, tint = sibling.language.color)
                                    },
                                    onClick = {
                                        showBreadcrumbSiblingMenu = false
                                        onSelectTab(sibling)
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = if (hasUnsavedDiff || activeFile.isDirty) {
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (hasUnsavedDiff || activeFile.isDirty) MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .clickable(onClick = onOpenDiff)
                            .testTag("editor_diff_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Icon(
                                imageVector = LereonIcons.Difference,
                                contentDescription = "Open Working Tree Diff",
                                tint = if (hasUnsavedDiff || activeFile.isDirty) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (hasUnsavedDiff || activeFile.isDirty) "Diff •" else "Diff",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (hasUnsavedDiff || activeFile.isDirty) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // --- Find & Replace Expandable Panel ---
        if (isFindReplaceOpen) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().testTag("find_replace_panel")
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Find...", fontSize = 11.sp) },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("find_input")
                        )

                        Spacer(modifier = Modifier.width(6.dp))

                        Text(
                            text = if (searchQuery.isEmpty()) "" else if (matchIndices.isEmpty()) "0/0" else "${currentMatchIndex + 1}/${matchIndices.size}",
                            style = TextStyle(fontSize = 11.sp, color = if (matchIndices.isEmpty()) MaterialTheme.colorScheme.error else Color(0xFF10B981)),
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )

                        IconButton(
                            onClick = {
                                if (matchIndices.isNotEmpty()) {
                                    currentMatchIndex = if (currentMatchIndex <= 0) matchIndices.size - 1 else currentMatchIndex - 1
                                }
                            },
                            enabled = matchIndices.isNotEmpty(),
                            modifier = Modifier.size(28.dp).testTag("find_prev")
                        ) {
                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Prev match", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }

                        IconButton(
                            onClick = {
                                if (matchIndices.isNotEmpty()) {
                                    currentMatchIndex = (currentMatchIndex + 1) % matchIndices.size
                                }
                            },
                            enabled = matchIndices.isNotEmpty(),
                            modifier = Modifier.size(28.dp).testTag("find_next")
                        ) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next match", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }

                        IconButton(
                            onClick = {
                                isFindReplaceOpen = false
                                searchQuery = ""
                                replaceQuery = ""
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close search", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = replaceQuery,
                            onValueChange = { replaceQuery = it },
                            placeholder = { Text("Replace with...", fontSize = 11.sp) },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("replace_input")
                        )

                        Spacer(modifier = Modifier.width(6.dp))

                        Button(
                            onClick = {
                                if (matchIndices.isNotEmpty() && currentMatchIndex in matchIndices.indices) {
                                    val pos = matchIndices[currentMatchIndex]
                                    val newText = editorText.substring(0, pos) + replaceQuery + editorText.substring(pos + searchQuery.length)
                                    onEditorTextChange(newText)
                                }
                            },
                            enabled = matchIndices.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(34.dp).testTag("button_replace")
                        ) {
                            Text("Replace", fontSize = 11.sp)
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        Button(
                            onClick = {
                                if (searchQuery.isNotEmpty()) {
                                    val newText = editorText.replace(searchQuery, replaceQuery, ignoreCase = true)
                                    onEditorTextChange(newText)
                                }
                            },
                            enabled = matchIndices.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(34.dp).testTag("button_replace_all")
                        ) {
                            Text("All", fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // --- Collapsible AI Code Copilot Panel ---
        AnimatedVisibility(visible = isCopilotDrawerOpen && activeFile != null) {
            if (activeFile != null) {
                CopilotEditorDrawer(
                    activeFile = activeFile,
                    promptInput = copilotPromptInput,
                    isBusy = isCopilotBusy,
                    modeLabel = copilotModeLabel,
                    error = copilotError,
                    completion = copilotCompletion,
                    diagnostics = copilotDiagnostics,
                    generation = copilotGeneration,
                    onPromptChange = onCopilotPromptChange,
                    onClose = onToggleCopilot,
                    onRequestCompletion = onRequestCopilotCompletion,
                    onAcceptCompletion = onAcceptCopilotCompletion,
                    onDismissCompletion = onDismissCopilotCompletion,
                    onRunBugScan = onRunCopilotBugScan,
                    onApplyBugFix = onApplyCopilotBugFix,
                    onRunGenerate = onRunCopilotGenerate,
                    onApplyGeneration = onApplyCopilotGeneration,
                    onDismissGeneration = onDismissCopilotGeneration,
                    onJumpToLine = { lineNum ->
                        coroutineScope.launch {
                            val layout = textLayoutResult
                            val safeLine = lineNum.coerceIn(1, lines.size.coerceAtLeast(1))
                            val targetPx = if (layout != null && lineStarts.isNotEmpty()) {
                                val transOffset = transformedPreview.offsetMapping
                                    .originalToTransformed(lineStarts[safeLine - 1].coerceIn(0, editorText.length))
                                    .coerceIn(0, layout.layoutInput.text.length)
                                val vLine = layout.getLineForOffset(transOffset)
                                    .coerceIn(0, (layout.lineCount - 1).coerceAtLeast(0))
                                layout.getLineTop(vLine).toInt().coerceAtLeast(0)
                            } else {
                                (safeLine - 1) * 50
                            }
                            verticalScrollState.animateScrollTo(targetPx)
                        }
                    }
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 1.dp)

        // --- Full-Bleed Editor & Synchronized Line Gutter Body ---
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        if (activeFile == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
                    .testTag("editor_welcome_view"),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = LereonIcons.Code,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Lereon Studio Workbench",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Start coding, mount a folder from your device, or jump directly to any file with Quick Open.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onNewFile,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("welcome_new_file_btn")
                            ) {
                                Icon(LereonIcons.NoteAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("New File", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = onOpenDeviceFolder,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("welcome_open_folder_btn")
                            ) {
                                Icon(LereonIcons.FolderCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open Folder", fontSize = 12.sp)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onOpenDeviceFiles,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("welcome_open_files_btn")
                            ) {
                                Icon(LereonIcons.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open File(s)", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = onOpenCommandPalette,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("welcome_quick_open_btn")
                            ) {
                                Icon(LereonIcons.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Quick Open", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        } else {
            val codeLineHeightSp = (settings.fontSizeSp * 1.45f)
            val verticalPaddingDp = 12.dp
            val topPaddingPx = with(density) { verticalPaddingDp.toPx() }
            val primaryColor = MaterialTheme.colorScheme.primary
            val activeLineHighlightColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDarkSurface) 0.09f else 0.07f)
            val codeTextStyle = TextStyle(
                fontSize = settings.fontSizeSp.sp,
                lineHeight = codeLineHeightSp.sp,
                fontFamily = FontFamily.Monospace,
                color = if (isDarkSurface) Color(0xFFEEEEFF) else Color(0xFF1E293B)
            )

            Box(modifier = Modifier.fillMaxSize()) {
                Row(modifier = Modifier.fillMaxSize()) {
                    // --- Viewport-Synchronized Dynamic Line Number & Folding Gutter ---
                    if (settings.showLineNumbers) {
                        EditorGutter(
                            lineCount = lines.size,
                            lineStarts = lineStarts,
                            editorTextLength = editorText.length,
                            transformedTextLength = transformedPreview.text.text.length,
                            offsetMapping = transformedPreview.offsetMapping,
                            textLayoutResult = textLayoutResult,
                            verticalScrollState = verticalScrollState,
                            topPaddingDp = verticalPaddingDp,
                            fontSizeSp = settings.fontSizeSp,
                            codeLineHeightSp = codeLineHeightSp,
                            codeFoldingEnabled = settings.codeFoldingEnabled,
                            foldRegionMap = foldRegionMap,
                            collapsedLines = collapsedLines,
                            onToggleFold = { lineNum ->
                                collapsedLines = if (collapsedLines.contains(lineNum)) {
                                    collapsedLines - lineNum
                                } else {
                                    collapsedLines + lineNum
                                }
                            },
                            onSelectLine = { lineNum ->
                                val offset = lineStarts[(lineNum - 1).coerceIn(0, lineStarts.size - 1)]
                                    .coerceIn(0, editorText.length)
                                textFieldValue = textFieldValue.copy(selection = TextRange(offset))
                            },
                            hiddenLineSet = hiddenLineSet,
                            activeCursorLine = activeCursorLine,
                            targetLine = targetLine,
                            diagnosticsByLine = diagnosticsByLine,
                            primaryColor = primaryColor
                        )

                        VerticalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            thickness = 1.dp,
                            modifier = Modifier.fillMaxHeight()
                        )
                    }

                    // --- Code Input Area with Exact Baseline/Scroll Sync ---
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(verticalScrollState)
                            .let { mod ->
                                if (settings.wordWrap) mod else mod.horizontalScroll(horizontalScrollState)
                            }
                    ) {
                        val minFieldWidth = if (settings.wordWrap) maxWidth else maxOf(maxWidth, 900.dp)
                        BasicTextField(
                            value = textFieldValue,
                            onValueChange = { updatedValue ->
                                val oldText = textFieldValue.text
                                val newText = updatedValue.text
                                val cursor = updatedValue.selection.start
                                val adjustedValue = if (
                                    newText.length == oldText.length + 1 &&
                                    cursor > 0 &&
                                    cursor <= newText.length &&
                                    newText[cursor - 1] == '\n'
                                ) {
                                    val prevLineStart = newText.lastIndexOf('\n', (cursor - 2).coerceAtLeast(0))
                                        .let { if (it < 0) 0 else it + 1 }
                                    val prevLine = newText.substring(prevLineStart, cursor - 1)
                                    val baseIndent = prevLine.takeWhile { it == ' ' || it == '\t' }
                                    val trimmedPrev = prevLine.trimEnd()
                                    val extraIndent = if (trimmedPrev.endsWith(":") || trimmedPrev.endsWith("{")) "    " else ""
                                    val indentToInsert = baseIndent + extraIndent
                                    if (indentToInsert.isNotEmpty()) {
                                        val finalText = newText.substring(0, cursor) + indentToInsert + newText.substring(cursor)
                                        TextFieldValue(finalText, TextRange(cursor + indentToInsert.length))
                                    } else {
                                        updatedValue
                                    }
                                } else {
                                    updatedValue
                                }
                                textFieldValue = adjustedValue
                                if (adjustedValue.text != editorText) {
                                    onEditorTextChange(adjustedValue.text)
                                }
                            },
                            visualTransformation = visualTransformation,
                            textStyle = codeTextStyle,
                            cursorBrush = SolidColor(primaryColor),
                            onTextLayout = { layout -> textLayoutResult = layout },
                            modifier = Modifier
                                .widthIn(min = minFieldWidth)
                                .then(if (settings.wordWrap) Modifier.fillMaxWidth() else Modifier)
                                .drawBehind {
                                    val layout = textLayoutResult
                                    if (layout != null && layout.lineCount > 0 && lineStarts.isNotEmpty()) {
                                        val lineIdx = (activeCursorLine - 1).coerceIn(0, lineStarts.size - 1)
                                        val origStart = lineStarts[lineIdx].coerceIn(0, editorText.length)
                                        val origEnd = if (lineIdx + 1 < lineStarts.size) {
                                            (lineStarts[lineIdx + 1] - 1).coerceIn(origStart, editorText.length)
                                        } else {
                                            editorText.length
                                        }
                                        val layoutLen = layout.layoutInput.text.length
                                        val maxVis = layout.lineCount - 1
                                        val transStart = transformedPreview.offsetMapping
                                            .originalToTransformed(origStart)
                                            .coerceIn(0, layoutLen)
                                        val transEnd = transformedPreview.offsetMapping
                                            .originalToTransformed(origEnd)
                                            .coerceIn(transStart, layoutLen)
                                        val visStart = layout.getLineForOffset(transStart).coerceIn(0, maxVis)
                                        val visEnd = layout.getLineForOffset(transEnd).coerceIn(visStart, maxVis)
                                        val highlightTop = topPaddingPx + layout.getLineTop(visStart)
                                        val highlightBottom = topPaddingPx + layout.getLineBottom(visEnd)
                                        drawRect(
                                            color = activeLineHighlightColor,
                                            topLeft = Offset(0f, highlightTop),
                                            size = Size(size.width, (highlightBottom - highlightTop).coerceAtLeast(1f))
                                        )
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = verticalPaddingDp)
                                .testTag("code_editor_input")
                        )
                    }
                }

                // --- Floating Auto-Complete Suggestion Box ---
                if (showSuggestions && suggestions.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(8.dp),
                        tonalElevation = 8.dp,
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .padding(start = 56.dp, top = 20.dp, end = 16.dp)
                            .widthIn(max = 300.dp)
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .testTag("autocomplete_box")
                    ) {
                        Column(modifier = Modifier.padding(6.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "SUGGESTIONS (${activeFile.language.displayName})",
                                    style = TextStyle(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 4.dp))
                            suggestions.take(5).forEach { snippet ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onInsertSnippet(snippet) }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = LereonIcons.Bolt,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = snippet.label,
                                            style = TextStyle(
                                                fontSize = 12.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        )
                                        Text(
                                            text = snippet.detail,
                                            style = TextStyle(
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                // --- Inline AI Smart Completion Overlay ---
                if (copilotCompletion != null && !isCopilotDrawerOpen) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(10.dp),
                        tonalElevation = 8.dp,
                        shadowElevation = 8.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .fillMaxWidth()
                            .widthIn(max = 540.dp)
                            .testTag("copilot_inline_completion_card")
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = LereonIcons.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "AI Completion • ${copilotCompletion.providerSummary}",
                                        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(
                                        onClick = onDismissCopilotCompletion,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.height(28.dp)
                                    ) {
                                        Text("Dismiss", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Button(
                                        onClick = onAcceptCopilotCompletion,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                        modifier = Modifier.height(28.dp).testTag("accept_copilot_completion_btn")
                                    ) {
                                        Text("Accept", fontSize = 11.sp)
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.background,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = copilotCompletion.completionText,
                                    style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface),
                                    maxLines = 6,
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

        // --- Collapsible On-Device Code Run Output Console ---
        if (runConsoleState.isOpen) {
            RunConsoleDrawer(
                state = runConsoleState,
                onStdinChange = onRunStdinChange,
                onRunAgain = onRunFile,
                onClear = onClearRunConsole,
                onClose = onCloseRunConsole,
                onFixErrorWithAi = onFixRunErrorWithAi
            )
        }

        // --- Interactive Editor Footer Status Strip & TrebEdit Accessory Bar ---
        if (activeFile != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .testTag("editor_footer_status_bar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState())
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clickable(onClick = onOpenGitTab)
                            .testTag("status_branch_btn")
                    ) {
                        Icon(
                            imageVector = LereonIcons.Commit,
                            contentDescription = "Current Git Branch",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = currentBranchName,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clickable(onClick = onOpenQuality)
                            .testTag("status_problems_btn")
                    ) {
                        Icon(
                            imageVector = if (issueCount > 0) Icons.Default.Warning else Icons.Default.CheckCircle,
                            contentDescription = "Workspace Problems",
                            tint = if (issueCount > 0) MaterialTheme.colorScheme.error else Color(0xFF10B981),
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "$issueCount",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (activeFile.deviceUri.isNotBlank() || hasLinkedDeviceFolder) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clickable(onClick = onLinkToDevice)
                                .testTag("status_device_btn")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(Color(0xFF10B981), RoundedCornerShape(3.dp))
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (activeFile.deviceUri.isNotBlank()) "Device Live" else "Folder Linked",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFF10B981)
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Ln $activeCursorLine, Col $activeCursorCol",
                        style = TextStyle(
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier
                            .clickable { showGoToLineDialog = true }
                            .testTag("status_line_col_btn")
                    )
                    Text(
                        text = activeFile.language.displayName,
                        style = TextStyle(
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }
            TrebEditBottomBar(
                language = activeFile.language,
                expanded = showAccessoryBar,
                onToggleExpanded = { showAccessoryBar = !showAccessoryBar },
                onInsertText = { inserted ->
                    val current = textFieldValue
                    val start = current.selection.min.coerceIn(0, current.text.length)
                    val end = current.selection.max.coerceIn(start, current.text.length)
                    val updated = current.text.substring(0, start) + inserted + current.text.substring(end)
                    val newCursor = start + inserted.length
                    textFieldValue = TextFieldValue(text = updated, selection = TextRange(newCursor))
                    onEditorTextChange(updated)
                },
                onUnindentLine = {
                    val current = textFieldValue
                    val cursor = current.selection.start.coerceIn(0, current.text.length)
                    val lineStart = current.text.lastIndexOf('\n', (cursor - 1).coerceAtLeast(0))
                        .let { if (it < 0 || cursor == 0) 0 else it + 1 }
                    val lineEnd = current.text.indexOf('\n', cursor).let { if (it < 0) current.text.length else it }
                    val lineText = current.text.substring(lineStart, lineEnd)
                    val removeCount = when {
                        lineText.startsWith("    ") -> 4
                        lineText.startsWith("\t") -> 1
                        else -> lineText.takeWhile { it == ' ' }.length.coerceAtMost(4)
                    }
                    if (removeCount > 0) {
                        val updated = current.text.removeRange(lineStart, lineStart + removeCount)
                        val newCursor = (cursor - removeCount).coerceAtLeast(lineStart)
                        textFieldValue = TextFieldValue(text = updated, selection = TextRange(newCursor))
                        onEditorTextChange(updated)
                    }
                },
                onToggleLineComment = {
                    onToggleLineComment((activeCursorLine - 1).coerceAtLeast(0))
                },
                onDuplicateLine = {
                    onDuplicateLine((activeCursorLine - 1).coerceAtLeast(0))
                }
            )
        }
    }

    // --- Go To Line Dialog ---
    if (showGoToLineDialog) {
        AlertDialog(
            onDismissRequest = { showGoToLineDialog = false },
            title = { Text("Go to Line") },
            text = {
                Column {
                    Text(
                        text = "Enter line number between 1 and ${lines.size}:",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Gray
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = goToLineInput,
                        onValueChange = { goToLineInput = it.filter { ch -> ch.isDigit() } },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        placeholder = { Text("e.g. 25") },
                        modifier = Modifier.fillMaxWidth().testTag("go_to_line_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = goToLineInput.toIntOrNull()
                        if (target != null && target in 1..lines.size) {
                            coroutineScope.launch {
                                val layout = textLayoutResult
                                val targetPx = if (layout != null && lineStarts.isNotEmpty()) {
                                    val transOffset = transformedPreview.offsetMapping
                                        .originalToTransformed(lineStarts[target - 1].coerceIn(0, editorText.length))
                                        .coerceIn(0, layout.layoutInput.text.length)
                                    val vLine = layout.getLineForOffset(transOffset)
                                        .coerceIn(0, (layout.lineCount - 1).coerceAtLeast(0))
                                    layout.getLineTop(vLine).toInt().coerceAtLeast(0)
                                } else {
                                    (target - 1) * 50
                                }
                                verticalScrollState.animateScrollTo(targetPx)
                                val targetStart = lineStarts[target - 1].coerceIn(0, editorText.length)
                                textFieldValue = textFieldValue.copy(selection = TextRange(targetStart))
                            }
                        }
                        showGoToLineDialog = false
                        goToLineInput = ""
                    },
                    modifier = Modifier.testTag("confirm_go_to_line")
                ) {
                    Text("Go")
                }
            },
            dismissButton = {
                TextButton(onClick = { showGoToLineDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun TrebEditBottomBar(
    language: CodeLanguage,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onInsertText: (String) -> Unit,
    onUnindentLine: () -> Unit = {},
    onToggleLineComment: () -> Unit = {},
    onDuplicateLine: () -> Unit = {}
) {
    val snippets = remember(language) {
        when (language) {
            CodeLanguage.HTML, CodeLanguage.XML -> listOf(
                "<div>" to "<div></div>",
                "<a>" to "<a href=\"\"></a>",
                "<img>" to "<img src=\"\" alt=\"\" />",
                "[class]" to " class=\"\"",
                "[id]" to " id=\"\"",
                "html:5" to "<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n  <meta charset=\"UTF-8\" />\n  <title>Document</title>\n</head>\n<body>\n  \n</body>\n</html>"
            )
            CodeLanguage.CSS -> listOf(
                "flex" to "display: flex;\nalign-items: center;\njustify-content: center;",
                "color:" to "color: ",
                "padding:" to "padding: 12px;",
                ":root" to ":root {\n  --primary: #00e5ff;\n}",
                "@media" to "@media (max-width: 768px) {\n  \n}"
            )
            CodeLanguage.JAVASCRIPT, CodeLanguage.TYPESCRIPT -> listOf(
                "const" to "const ",
                "fn()" to "function () {\n  \n}",
                "log" to "console.log()",
                "=>" to " => {\n  \n}",
                "return" to "return "
            )
            CodeLanguage.KOTLIN, CodeLanguage.JAVA -> listOf(
                "@Comp" to "@Composable\nfun Component() {\n    \n}",
                "fun" to "fun name() {\n    \n}",
                "val" to "val ",
                "println" to "println(\"\")",
                "class" to "class "
            )
            CodeLanguage.PYTHON -> listOf(
                "def" to "def main():\n    ",
                "class" to "class App:\n    ",
                "print" to "print(\"\")",
                "__main__" to "if __name__ == \"__main__\":\n    "
            )
            else -> listOf(
                "{" to "{\n  \n}",
                "[]" to "[]",
                "()" to "()"
            )
        }
    }

    val quickSymbols = remember(language) {
        listOf(
            "{" to "{",
            "}" to "}",
            "(" to "(",
            ")" to ")",
            "[" to "[",
            "]" to "]",
            "\"" to "\"",
            "'" to "'",
            ";" to ";",
            "=" to "=",
            ":" to ":",
            "<" to "<",
            ">" to ">",
            "/" to "/"
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().testTag("trebedit_accessory_bar")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .width(28.dp)
                    .clickable(onClick = onToggleExpanded)
                    .padding(vertical = 6.dp)
                    .testTag("trebedit_bar_toggle")
            ) {
                Icon(
                    imageVector = if (expanded) LereonIcons.ExpandMore else LereonIcons.ExpandLess,
                    contentDescription = if (expanded) "Collapse quick keys" else "Expand quick keys",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = language.displayName.take(4).uppercase(),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (expanded) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 6.dp, top = 5.dp, bottom = 5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // Row 1: Action keys (Tab, Unindent, // Comment, Dup) + Language-aware snippet keys
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .clickable { onInsertText("    ") }
                                    .testTag("accessory_tab_btn")
                            ) {
                                Text(
                                    text = "Tab",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                        }
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .clickable(onClick = onUnindentLine)
                                    .testTag("accessory_unindent_btn")
                            ) {
                                Text(
                                    text = "⇤",
                                    fontSize = 11.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                        }
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .clickable(onClick = onToggleLineComment)
                                    .testTag("accessory_comment_btn")
                            ) {
                                Text(
                                    text = "//",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                        }
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .clickable(onClick = onDuplicateLine)
                                    .testTag("accessory_duplicate_btn")
                            ) {
                                Text(
                                    text = "Dup",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                        }
                        items(snippets) { (label, value) ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .clickable { onInsertText(value) }
                                    .testTag("snippet_key_$label")
                            ) {
                                Text(
                                    text = label,
                                    style = TextStyle(
                                        fontSize = 11.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    // Row 2: Crisp symbol keys
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(quickSymbols) { (label, value) ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .clickable { onInsertText(value) }
                                    .testTag("symbol_key_$label")
                            ) {
                                Text(
                                    text = label,
                                    style = TextStyle(
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = "Quick snippets & symbols collapsed (tap to expand)",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onToggleExpanded)
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                )
            }
        }
    }
}

private enum class CopilotDrawerTab(val label: String) {
    GENERATE("Generate"),
    COMPLETE("Complete"),
    BUGS("Bugs")
}

@Composable
private fun CopilotEditorDrawer(
    activeFile: FileEntity,
    promptInput: String,
    isBusy: Boolean,
    modeLabel: String,
    error: String?,
    completion: CopilotCompletionResult?,
    diagnostics: List<CopilotBugDiagnostic>,
    generation: CopilotGenerationResult?,
    onPromptChange: (String) -> Unit,
    onClose: () -> Unit,
    onRequestCompletion: () -> Unit,
    onAcceptCompletion: () -> Unit,
    onDismissCompletion: () -> Unit,
    onRunBugScan: (Boolean) -> Unit,
    onApplyBugFix: (CopilotBugDiagnostic) -> Unit,
    onRunGenerate: (String?) -> Unit,
    onApplyGeneration: (Boolean) -> Unit,
    onDismissGeneration: () -> Unit,
    onJumpToLine: (Int) -> Unit
) {
    var selectedTab by remember { mutableStateOf(CopilotDrawerTab.GENERATE) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("copilot_editor_drawer")
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = LereonIcons.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "AI Code Copilot • ${activeFile.language.displayName}",
                        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isBusy) {
                        Spacer(modifier = Modifier.width(8.dp))
                        CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                        if (modeLabel.isNotBlank()) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = modeLabel,
                                style = TextStyle(fontSize = 10.sp, color = MaterialTheme.colorScheme.primary),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(28.dp).testTag("close_copilot_drawer_btn")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close Copilot", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
            }

            if (!error.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = error,
                    style = TextStyle(fontSize = 11.sp, color = Color(0xFFFF8A80)),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CopilotDrawerTab.entries.forEach { tab ->
                    val label = if (tab == CopilotDrawerTab.BUGS && diagnostics.isNotEmpty()) {
                        "Bugs (${diagnostics.size})"
                    } else {
                        tab.label
                    }
                    FilterChip(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        label = { Text(label, fontSize = 11.sp) },
                        modifier = Modifier.height(30.dp).testTag("copilot_tab_${tab.name.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            when (selectedTab) {
                CopilotDrawerTab.GENERATE -> {
                    val quickPrompts = remember(activeFile.language) {
                        listOf(
                            "Add error handling",
                            "Write unit test",
                            "Optimize this code",
                            "Add doc comments"
                        )
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(quickPrompts) { preset ->
                            SuggestionChip(
                                onClick = {
                                    onPromptChange(preset)
                                    onRunGenerate(preset)
                                },
                                label = { Text(preset, fontSize = 10.sp) },
                                modifier = Modifier.height(26.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = promptInput,
                            onValueChange = onPromptChange,
                            placeholder = { Text("Describe a ${activeFile.language.displayName} function or change...", fontSize = 11.sp) },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface),
                            modifier = Modifier.weight(1f).testTag("copilot_prompt_input")
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Button(
                            onClick = { onRunGenerate(null) },
                            enabled = !isBusy && promptInput.isNotBlank(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("copilot_generate_btn")
                        ) {
                            Text("Generate", fontSize = 11.sp)
                        }
                    }

                    if (generation != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth().testTag("copilot_generation_card")
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "${generation.title} • ${generation.providerSummary}",
                                    style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                )
                                Text(
                                    text = generation.explanation,
                                    style = TextStyle(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 120.dp)
                                        .verticalScroll(rememberScrollState())
                                        .background(MaterialTheme.colorScheme.background, RoundedCornerShape(6.dp))
                                        .padding(8.dp)
                                ) {
                                    Text(
                                        text = generation.code,
                                        style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface)
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(
                                        onClick = { onApplyGeneration(false) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.height(30.dp).testTag("copilot_insert_generated_btn")
                                    ) {
                                        Text("Insert", fontSize = 11.sp)
                                    }
                                    OutlinedButton(
                                        onClick = { onApplyGeneration(true) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.height(30.dp).testTag("copilot_replace_generated_btn")
                                    ) {
                                        Text("Replace File", fontSize = 11.sp)
                                    }
                                    TextButton(
                                        onClick = onDismissGeneration,
                                        modifier = Modifier.height(30.dp)
                                    ) {
                                        Text("Dismiss", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }

                CopilotDrawerTab.COMPLETE -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Workspace-aware ${activeFile.language.displayName} continuation",
                            style = TextStyle(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = onRequestCompletion,
                            enabled = !isBusy,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("copilot_complete_now_btn")
                        ) {
                            Text("Complete Next Block", fontSize = 11.sp)
                        }
                    }

                    if (completion != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = completion.providerSummary,
                                    style = TextStyle(fontSize = 10.sp, color = MaterialTheme.colorScheme.primary)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = completion.completionText,
                                    style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface),
                                    maxLines = 8,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = onAcceptCompletion,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        modifier = Modifier.height(30.dp)
                                    ) {
                                        Text("Accept & Save", fontSize = 11.sp)
                                    }
                                    TextButton(onClick = onDismissCompletion, modifier = Modifier.height(30.dp)) {
                                        Text("Dismiss", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }

                CopilotDrawerTab.BUGS -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onRunBugScan(false) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text("Quick Check", fontSize = 11.sp)
                        }
                        Button(
                            onClick = { onRunBugScan(true) },
                            enabled = !isBusy,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.height(32.dp).testTag("copilot_deep_bug_scan_btn")
                        ) {
                            Text("Deep AI Bug Audit", fontSize = 11.sp)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))

                    if (diagnostics.isEmpty()) {
                        Text(
                            text = "No obvious issues detected locally in ${activeFile.name}. Run Deep AI Bug Audit for logic review.",
                            style = TextStyle(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant),
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    } else {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            diagnostics.forEach { diag ->
                                val badgeColor = when (diag.severity) {
                                    CopilotSuggestionSeverity.ERROR -> Color(0xFFFF6E6E)
                                    CopilotSuggestionSeverity.WARNING -> Color(0xFFFFB74D)
                                    CopilotSuggestionSeverity.OPTIMIZATION -> Color(0xFF10B981)
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.35f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable { onJumpToLine(diag.lineNumber) }
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = "L${diag.lineNumber} • ${diag.severity.label}",
                                                    style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = badgeColor)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = diag.title,
                                                    style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = "${diag.explanation} — ${diag.suggestedFixSummary}",
                                                style = TextStyle(fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant),
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Button(
                                            onClick = { onApplyBugFix(diag) },
                                            enabled = !isBusy,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier.height(28.dp)
                                        ) {
                                            Text("Fix", fontSize = 10.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


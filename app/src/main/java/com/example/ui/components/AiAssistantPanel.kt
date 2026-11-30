package com.example.ui.components

import android.Manifest
import com.example.ui.theme.LereonIcons
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.AgentRole
import com.example.ai.AiTelemetrySnapshot
import com.example.ai.MultiAiBranchResult
import com.example.ai.MultiAiMode
import com.example.ai.MultiAiRunState
import com.example.ai.MultiAiSlotSpec
import com.example.data.local.FileEntity
import com.example.data.local.UserSettings
import com.example.model.AiAgentAction
import com.example.model.AiProvider
import com.example.model.ChatMessage
import com.example.model.MessageSender
import com.example.ui.AgentProgressState

@Composable
fun AiAssistantPanel(
    messages: List<ChatMessage>,
    isLoading: Boolean,
    activeFile: FileEntity?,
    settings: UserSettings,
    workspaceIssuesCount: Int = 0,
    onSendMessage: (String) -> Unit,
    onClearChat: () -> Unit,
    onInsertCode: (String) -> Unit,
    onReplaceCode: (String) -> Unit,
    onOpenAiSettings: () -> Unit,
    onScanAndFixProject: () -> Unit = {},
    onToggleAutoApply: (Boolean) -> Unit = {},
    onApplyAction: (messageId: String, actionId: String) -> Unit = { _, _ -> },
    selectedRole: AgentRole = AgentRole.GENERAL,
    onSelectRole: (AgentRole) -> Unit = {},
    telemetry: AiTelemetrySnapshot = AiTelemetrySnapshot(),
    onOpenProjectMemory: () -> Unit = {},
    agentProgress: AgentProgressState = AgentProgressState(),
    onCancelAgentTask: () -> Unit = {},
    multiAiMode: MultiAiMode = MultiAiMode.SINGLE,
    onSelectMultiAiMode: (MultiAiMode) -> Unit = {},
    selectedTeamRoles: List<AgentRole> = listOf(AgentRole.PLANNING, AgentRole.CODING, AgentRole.REVIEW),
    onToggleTeamRole: (AgentRole) -> Unit = {},
    selectedArenaSlots: List<MultiAiSlotSpec> = emptyList(),
    onToggleArenaContender: (AiProvider, String) -> Unit = { _, _ -> },
    multiAiRunState: MultiAiRunState = MultiAiRunState(),
    onApplyBranchAction: (slotId: String, actionId: String) -> Unit = { _, _ -> },
    onClearMultiAiRun: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var inputText by remember { mutableStateOf("") }
    var pendingConfirmation by remember { mutableStateOf<Pair<String, AiAgentAction>?>(null) }
    val listState = rememberLazyListState()
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrBlank()) {
                inputText = if (inputText.isBlank()) spoken else "$inputText $spoken"
            }
        }
    }

    val launchSpeechPrompt = {
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your coding instruction...")
            }
            speechLauncher.launch(intent)
        } catch (_: Exception) {
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchSpeechPrompt()
    }

    LaunchedEffect(messages.size, messages.lastOrNull()?.text?.length) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    val isLightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val successAccent = if (isLightSurface) Color(0xFF1B873F) else Color(0xFF69F0AE)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // --- Header: Provider, Model, Auto-Apply Switch ---
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = LereonIcons.SmartToy,
                            contentDescription = "AI Assistant",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "LEREON AGENTIC AI",
                                style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = settings.aiProviderEnum.displayName,
                                    style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface),
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                    shape = RoundedCornerShape(4.dp),
                                    modifier = Modifier.clickable { onOpenAiSettings() }
                                ) {
                                    Text(
                                        text = settings.aiModel.substringAfterLast('/'),
                                        style = TextStyle(
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontFamily = FontFamily.Monospace
                                        ),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onOpenAiSettings,
                            modifier = Modifier.size(34.dp).testTag("ai_settings_btn")
                        ) {
                            Icon(LereonIcons.Tune, contentDescription = "AI Model Settings", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
                        }

                        IconButton(
                            onClick = onClearChat,
                            modifier = Modifier.size(34.dp).testTag("ai_clear_chat_btn")
                        ) {
                            Icon(LereonIcons.DeleteOutline, contentDescription = "Clear Chat", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (workspaceIssuesCount > 0) {
                            "$workspaceIssuesCount workspace issue(s) detected"
                        } else {
                            "Auto-apply writes & saves fixes straight to device"
                        },
                        style = TextStyle(
                            fontSize = 10.sp,
                            color = if (workspaceIssuesCount > 0) Color(0xFFD97706) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Auto-Apply",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Switch(
                            checked = settings.aiAutoApplyEnabled,
                            onCheckedChange = onToggleAutoApply,
                            modifier = Modifier.testTag("ai_auto_apply_switch")
                        )
                    }
                }

                // Telemetry & Project Memory Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val totalTokens = telemetry.estimatedPromptTokens + telemetry.estimatedCompletionTokens
                    Text(
                        text = "${telemetry.activeRoutedModel} • ${totalTokens} tok • ${telemetry.lastLatencyMs}ms",
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .clickable { onOpenProjectMemory() }
                            .testTag("ai_project_memory_btn")
                    ) {
                        Text(
                            text = "Memory & Stack",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                // Multi-AI Execution Mode Switcher (Single / Team / Arena)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MultiAiMode.entries.forEach { mode ->
                        val active = multiAiMode == mode
                        Surface(
                            color = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onSelectMultiAiMode(mode) }
                                .testTag("ai_mode_${mode.shortLabel.lowercase()}")
                        ) {
                            Text(
                                text = mode.displayName,
                                fontSize = 10.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                color = if (active) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                // Role / Contender Selector Strip depending on Multi-AI Mode
                when (multiAiMode) {
                    MultiAiMode.SINGLE -> {
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(AgentRole.entries) { role ->
                                val isSelected = selectedRole == role
                                Surface(
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .clickable { onSelectRole(role) }
                                        .testTag("ai_role_${role.name.lowercase()}")
                                ) {
                                    Text(
                                        text = role.shortLabel,
                                        fontSize = 10.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                    MultiAiMode.TEAM_RUN -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Select 2–4 specialist agents to run concurrently:",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 2.dp)
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(AgentRole.entries.filter { it != AgentRole.GENERAL }) { role ->
                                    val isSelected = selectedTeamRoles.contains(role)
                                    Surface(
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .clickable { onToggleTeamRole(role) }
                                            .testTag("ai_team_role_${role.name.lowercase()}")
                                    ) {
                                        Text(
                                            text = if (isSelected) "✓ ${role.shortLabel}" else role.shortLabel,
                                            fontSize = 10.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    MultiAiMode.ARENA_COMPARE -> {
                        val candidatePairs = remember(settings) {
                            buildList {
                                add(AiProvider.GEMINI to "gemini-3.8-flash")
                                add(AiProvider.GEMINI to "gemini-4-argon")
                                AiProvider.entries
                                    .filter { it != AiProvider.GEMINI }
                                    .forEach { prov ->
                                        val cred = settings.credentialFor(prov)
                                        val model = cred.model.ifBlank { prov.recommendedModels.first() }
                                        add(prov to model)
                                    }
                            }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Select 2–4 models to run side-by-side (${selectedArenaSlots.size} active):",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 2.dp)
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(candidatePairs) { (prov, model) ->
                                    val slotId = "${prov.name}:$model"
                                    val isChosen = selectedArenaSlots.any { it.id == slotId }
                                    val hasAuth = settings.hasUsableAuth(prov)
                                    Surface(
                                        color = if (isChosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        shape = RoundedCornerShape(12.dp),
                                        border = if (!hasAuth && !isChosen) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                                        modifier = Modifier
                                            .clickable { onToggleArenaContender(prov, model) }
                                            .testTag("ai_arena_pick_${prov.name.lowercase()}")
                                    ) {
                                        Text(
                                            text = "${if (isChosen) "✓ " else ""}${prov.displayName.substringBefore(' ')}: ${model.substringAfterLast('/')}${if (!hasAuth) " (key)" else ""}",
                                            fontSize = 10.sp,
                                            fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Normal,
                                            color = when {
                                                isChosen -> MaterialTheme.colorScheme.onPrimary
                                                hasAuth -> MaterialTheme.colorScheme.onSurface
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- Quick Agentic Action Chips ---
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .clickable(enabled = !isLoading) { onScanAndFixProject() }
                            .testTag("ai_chip_scan_fix")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Build, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (workspaceIssuesCount > 0) "Fix $workspaceIssuesCount Issues" else "Scan & Fix Workspace",
                                style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                            )
                        }
                    }
                }

                val quickActions = listOf(
                    "Fix Active File" to "Analyze ${activeFile?.path ?: "the active file"} for any bugs, edge cases, or improvements and apply the complete fixed code using <lereon_action type=\"write_file\" path=\"${activeFile?.path ?: ""}\">.",
                    "Write New Feature" to "Create a clean, useful helper file or feature module for this project using <lereon_action type=\"create_file\" ...>.",
                    "Explain File" to "Please explain ${activeFile?.path ?: "the active file"} and its components clearly.",
                    "Add Tests" to "Write unit tests for ${activeFile?.path ?: "the active file"} and save them as a new test file using <lereon_action type=\"create_file\" ...>."
                )

                items(quickActions) { (label, prompt) ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .clickable(enabled = !isLoading) { onSendMessage(prompt) }
                            .testTag("ai_chip_$label")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(LereonIcons.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = label, style = TextStyle(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface))
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // --- Live Multi-Step AI Agent Execution Pipeline ---
        AnimatedVisibility(visible = agentProgress.active) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("ai_agent_pipeline_card")
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "Agent: ${agentProgress.roleLabel.ifBlank { selectedRole.shortLabel }}",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                            Text(
                                text = "${(agentProgress.progressFraction * 100).toInt().coerceIn(0, 100)}%",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = successAccent,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        TextButton(
                            onClick = onCancelAgentTask,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(26.dp).testTag("ai_agent_cancel_btn")
                        ) {
                            Text("Cancel", fontSize = 10.sp, color = MaterialTheme.colorScheme.error)
                        }
                    }

                    LinearProgressIndicator(
                        progress = { agentProgress.progressFraction.coerceIn(0f, 1f) },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().height(4.dp)
                    )

                    if (agentProgress.summary.isNotBlank()) {
                        Text(
                            text = agentProgress.summary,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    agentProgress.steps.forEach { step ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            when {
                                step.done -> Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = successAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                                step.inProgress -> CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.8.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                else -> Box(
                                    modifier = Modifier
                                        .size(11.dp)
                                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(50))
                                )
                            }
                            Text(
                                text = step.label,
                                fontSize = 11.sp,
                                color = when {
                                    step.done -> successAccent
                                    step.inProgress -> MaterialTheme.colorScheme.onSurface
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }
        }

        // --- Simultaneous Multi-AI Parallel Result Cards (Team / Arena) ---
        if (multiAiMode != MultiAiMode.SINGLE && multiAiRunState.branches.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (multiAiRunState.mode == MultiAiMode.TEAM_RUN) {
                            "Parallel Team (${multiAiRunState.branches.size} Specialists)"
                        } else {
                            "Model Arena Comparison (${multiAiRunState.branches.size} Models)"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (multiAiRunState.isRunning) {
                            TextButton(
                                onClick = onCancelAgentTask,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.height(24.dp)
                            ) {
                                Text("Stop", fontSize = 10.sp, color = MaterialTheme.colorScheme.error)
                            }
                        } else {
                            TextButton(
                                onClick = onClearMultiAiRun,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.height(24.dp)
                            ) {
                                Text("Clear", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(multiAiRunState.branches, key = { it.slotId }) { branch ->
                        MultiAiBranchCard(
                            branch = branch,
                            onCopy = { txt -> clipboardManager.setText(AnnotatedString(txt)) },
                            onInsertCode = onInsertCode,
                            onReplaceCode = onReplaceCode,
                            onApplyAction = { actionId ->
                                onApplyBranchAction(branch.slotId, actionId)
                            }
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }

        // --- Chat Messages List ---
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(LereonIcons.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                            Spacer(modifier = Modifier.height(12.dp))
                            Text("Lereon AI Agent Ready", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "Connected to ${settings.aiProviderEnum.displayName}",
                                style = TextStyle(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                "Ask me to create files, fix bugs, inspect your codebase, or run commands.",
                                style = TextStyle(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant),
                                modifier = Modifier.padding(horizontal = 32.dp)
                            )
                        }
                    }
                }
            }

            items(messages, key = { it.id }) { message ->
                ChatMessageItem(
                    message = message,
                    onInsertCode = onInsertCode,
                    onReplaceCode = onReplaceCode,
                    onCopyCode = { code -> clipboardManager.setText(AnnotatedString(code)) },
                    onApplyAction = { actionId ->
                        val target = message.actions.find { it.id == actionId }
                        if (target != null && target.requiresConfirmation) {
                            pendingConfirmation = message.id to target
                        } else {
                            onApplyAction(message.id, actionId)
                        }
                    }
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (isLoading) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "Lereon AI is working with ${settings.aiModel}...",
                            style = TextStyle(fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }
        }

        // --- Bottom Input Bar ---
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text("Ask AI to write, fix, scan issues, or run commands...", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    textStyle = TextStyle(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface),
                    maxLines = 4,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_input_field")
                )

                Spacer(modifier = Modifier.width(6.dp))

                IconButton(
                    onClick = {
                        val hasMic = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasMic) {
                            launchSpeechPrompt()
                        } else {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    enabled = !isLoading,
                    modifier = Modifier
                        .size(48.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(10.dp))
                        .testTag("ai_voice_prompt_btn")
                ) {
                    Icon(
                        imageVector = LereonIcons.Mic,
                        contentDescription = "Voice coding prompt",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                IconButton(
                    onClick = {
                        val trimmed = inputText.trim()
                        if (trimmed.isNotBlank() && !isLoading) {
                            onSendMessage(trimmed)
                            inputText = ""
                        }
                    },
                    enabled = inputText.isNotBlank() && !isLoading,
                    modifier = Modifier
                        .size(48.dp)
                        .background(
                            if (inputText.isNotBlank() && !isLoading) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                            RoundedCornerShape(10.dp)
                        )
                        .testTag("ai_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send",
                        tint = if (inputText.isNotBlank() && !isLoading) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }

    pendingConfirmation?.let { (messageId, action) ->
        AlertDialog(
            onDismissRequest = { pendingConfirmation = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text("Confirm Agent Action", fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${action.type.label} requires explicit confirmation before execution:",
                        fontSize = 12.sp
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = action.content.ifBlank { action.targetPath }.ifBlank { action.summary },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onApplyAction(messageId, action.id)
                        pendingConfirmation = null
                    },
                    modifier = Modifier.testTag("confirm_agent_action_btn")
                ) {
                    Text("Confirm & Run")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirmation = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ChatMessageItem(
    message: ChatMessage,
    onInsertCode: (String) -> Unit,
    onReplaceCode: (String) -> Unit,
    onCopyCode: (String) -> Unit,
    onApplyAction: (String) -> Unit
) {
    val isUser = message.sender == MessageSender.USER

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = 2.dp)
        ) {
            Text(
                text = if (isUser) "You" else "Lereon AI Agent",
                style = TextStyle(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isUser) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                )
            )
        }

        Surface(
            color = if (isUser) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .widthIn(max = 360.dp)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                val blocks = remember(message.text) { parseMessageBlocks(message.text) }

                blocks.forEach { block ->
                    when (block) {
                        is MessageBlock.Text -> {
                            Text(
                                text = block.content,
                                style = TextStyle(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, lineHeight = 18.sp)
                            )
                        }
                        is MessageBlock.Code -> {
                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = block.language.ifBlank { "code" },
                                            style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        )

                                        Row {
                                            IconButton(
                                                onClick = { onCopyCode(block.code) },
                                                modifier = Modifier.size(26.dp)
                                            ) {
                                                Icon(LereonIcons.ContentCopy, contentDescription = "Copy", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(13.dp))
                                            }

                                            IconButton(
                                                onClick = { onInsertCode(block.code) },
                                                modifier = Modifier.size(26.dp)
                                            ) {
                                                Icon(LereonIcons.Input, contentDescription = "Insert in Editor", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                                            }

                                            IconButton(
                                                onClick = { onReplaceCode(block.code) },
                                                modifier = Modifier.size(26.dp)
                                            ) {
                                                Icon(LereonIcons.FileDownload, contentDescription = "Replace active file", tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(13.dp))
                                            }
                                        }
                                    }

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 4.dp))

                                    Text(
                                        text = block.code,
                                        style = TextStyle(
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            lineHeight = 16.sp
                                        )
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }
                }

                if (message.actions.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    message.actions.forEach { action ->
                        AgentActionCard(
                            action = action,
                            onApply = { onApplyAction(action.id) }
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentActionCard(
    action: AiAgentAction,
    onApply: () -> Unit
) {
    val isLightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val successAccent = if (isLightSurface) Color(0xFF1B873F) else Color(0xFF69F0AE)
    Surface(
        color = if (action.applied) successAccent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(
            1.dp,
            if (action.applied) successAccent.copy(alpha = 0.6f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${action.type.label}${if (action.targetPath.isNotBlank()) " • ${action.targetPath}" else ""}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (action.applied) successAccent else MaterialTheme.colorScheme.primary
                )
                if (action.summary.isNotBlank()) {
                    Text(
                        text = action.summary,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (action.applied) {
                Surface(
                    color = successAccent,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "Done",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            } else {
                Button(
                    onClick = onApply,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Text("Execute", fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
private fun MultiAiBranchCard(
    branch: MultiAiBranchResult,
    onCopy: (String) -> Unit,
    onInsertCode: (String) -> Unit,
    onReplaceCode: (String) -> Unit,
    onApplyAction: (String) -> Unit
) {
    val isLightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val successAccent = if (isLightSurface) Color(0xFF1B873F) else Color(0xFF69F0AE)
    val firstCodeBlock = remember(branch.content) {
        parseMessageBlocks(branch.content).filterIsInstance<MessageBlock.Code>().firstOrNull()?.code
            ?: branch.content
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            when {
                branch.error != null -> MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
                branch.isRunning -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier
            .width(305.dp)
            .heightIn(min = 170.dp, max = 330.dp)
            .testTag("multi_ai_branch_${branch.slotId}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${branch.provider.displayName} • ${branch.role.shortLabel}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                    Text(
                        text = branch.model.substringAfterLast('/'),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                if (branch.isRunning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Text(
                        text = "${branch.latencyMs}ms • ${branch.estimatedTokens}t",
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        color = successAccent
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
            ) {
                if (branch.error != null) {
                    Text(
                        text = branch.error,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error,
                        lineHeight = 15.sp
                    )
                } else {
                    Text(
                        text = branch.content.ifBlank { "Generating response..." },
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 16.sp,
                        maxLines = 10
                    )
                }
            }

            if (branch.actions.isNotEmpty()) {
                branch.actions.take(2).forEach { action ->
                    AgentActionCard(
                        action = action,
                        onApply = { onApplyAction(action.id) }
                    )
                }
            }

            if (!branch.isRunning && branch.error == null && branch.content.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = { onCopy(firstCodeBlock) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.weight(1f).height(28.dp)
                    ) {
                        Text("Copy", fontSize = 10.sp)
                    }
                    OutlinedButton(
                        onClick = { onInsertCode(firstCodeBlock) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.weight(1f).height(28.dp)
                    ) {
                        Text("Insert", fontSize = 10.sp)
                    }
                    Button(
                        onClick = { onReplaceCode(firstCodeBlock) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.weight(1f).height(28.dp)
                    ) {
                        Text("Use File", fontSize = 10.sp)
                    }
                }
            }
        }
    }
}

sealed class MessageBlock {
    data class Text(val content: String) : MessageBlock()
    data class Code(val language: String, val code: String) : MessageBlock()
}

private fun parseMessageBlocks(raw: String): List<MessageBlock> {
    val blocks = mutableListOf<MessageBlock>()
    val parts = raw.split("```")

    for (i in parts.indices) {
        val segment = parts[i]
        if (i % 2 == 0) {
            if (segment.isNotBlank()) {
                blocks.add(MessageBlock.Text(segment.trim()))
            }
        } else {
            val lang = segment.substringBefore('\n', "").trim()
            val code = segment.substringAfter('\n', segment).trim()
            blocks.add(MessageBlock.Code(lang, code))
        }
    }

    if (blocks.isEmpty() && raw.isNotBlank()) {
        blocks.add(MessageBlock.Text(raw))
    }
    return blocks
}

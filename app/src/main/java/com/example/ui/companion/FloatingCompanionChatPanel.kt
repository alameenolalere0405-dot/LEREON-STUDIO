package com.example.ui.companion

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.local.UserSettings
import com.example.model.AiAgentAction
import com.example.model.MessageSender
import com.example.ui.theme.LereonIcons

@Composable
fun FloatingCompanionChatPanel(
    state: FloatingCompanionState,
    settings: UserSettings,
    isOnline: Boolean,
    is3DDetected: Boolean,
    onSendMessage: (String) -> Unit,
    onToggleContextAccess: (Boolean) -> Unit,
    onSelectContextMode: (CompanionContextMode) -> Unit,
    onMinimize: () -> Unit,
    onHide: () -> Unit,
    onClearHistory: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onApplyAction: (messageId: String, actionId: String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var inputText by remember { mutableStateOf("") }
    var isListeningVoice by remember { mutableStateOf(false) }
    var voiceStatusHint by remember { mutableStateOf<String?>(null) }
    var pendingConfirmation by remember { mutableStateOf<Pair<String, AiAgentAction>?>(null) }
    val listState = rememberLazyListState()

    val hasConfiguredProvider = remember(settings) {
        CompanionContextBuilder.hasAnyConfiguredProvider(settings)
    }

    val activeRecognizer = remember { mutableStateOf<SpeechRecognizer?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            activeRecognizer.value?.destroy()
            activeRecognizer.value = null
        }
    }

    fun startVoiceCapture() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            voiceStatusHint = "Voice recognition unavailable on this device."
            return
        }
        activeRecognizer.value?.destroy()
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        activeRecognizer.value = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                isListeningVoice = true
                voiceStatusHint = "Listening..."
            }
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() {
                isListeningVoice = false
            }
            override fun onError(error: Int) {
                isListeningVoice = false
                voiceStatusHint = "Voice input canceled or timed out."
            }
            override fun onResults(results: Bundle?) {
                isListeningVoice = false
                voiceStatusHint = null
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (text.isNotEmpty()) {
                    inputText = if (inputText.isBlank()) text else "$inputText $text"
                }
            }
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Ask Lereon Studio AI")
        }
        recognizer.startListening(intent)
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceCapture()
        } else {
            voiceStatusHint = "Microphone permission is required for voice input."
        }
    }

    LaunchedEffect(state.messages.size, state.messages.lastOrNull()?.text?.length) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xEA11131F),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF00E5FF).copy(alpha = 0.55f),
                    Color(0xFF448AFF).copy(alpha = 0.25f)
                )
            )
        ),
        shadowElevation = 18.dp,
        modifier = modifier.testTag("floating_companion_chat_panel")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF1A1E33).copy(alpha = 0.70f),
                            Color(0xFF0D0F18).copy(alpha = 0.94f)
                        )
                    )
                )
        ) {
            // Minimalist header without character name badge (per user design choice)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_ai_companion_head),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(22.dp)
                    )
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(
                                color = when {
                                    !hasConfiguredProvider -> Color(0xFFFFB74D)
                                    !isOnline -> Color(0xFFFF5252)
                                    state.isResponding -> Color(0xFF00E5FF)
                                    else -> Color(0xFF69F0AE)
                                },
                                shape = CircleShape
                            )
                    )
                    Text(
                        text = when {
                            !hasConfiguredProvider -> "Provider setup required"
                            !isOnline -> "Offline • ${settings.aiProviderEnum.displayName}"
                            state.isResponding -> "Thinking • ${settings.aiProviderEnum.displayName}"
                            else -> settings.aiProviderEnum.displayName
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFE6ECFF),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.messages.size > 1) {
                        IconButton(
                            onClick = onClearHistory,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(36.dp)
                                .testTag("companion_clear_btn")
                        ) {
                            Icon(
                                imageVector = LereonIcons.DeleteOutline,
                                contentDescription = "Clear conversation",
                                tint = Color(0xFF9EA6C4),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onMinimize,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .testTag("companion_minimize_btn")
                    ) {
                        Icon(
                            imageVector = LereonIcons.ExpandMore,
                            contentDescription = stringResource(R.string.companion_minimize_assistant),
                            tint = Color(0xFF00E5FF),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    IconButton(
                        onClick = onHide,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .testTag("companion_hide_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.companion_hide_assistant),
                            tint = Color(0xFFB4BCD6),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Permission-gated Context Toggle + Domain Focus Pills
            Surface(
                color = Color(0xFF171B2C).copy(alpha = 0.85f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = LereonIcons.Security,
                                contentDescription = null,
                                tint = if (state.allowContextAccess) Color(0xFF69F0AE) else Color(0xFF8C94B0),
                                modifier = Modifier.size(14.dp)
                            )
                            Column {
                                Text(
                                    text = if (state.allowContextAccess) "Context shared" else "Share project context",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (state.allowContextAccess) Color(0xFFE8FFF4) else Color(0xFFD0D6EC)
                                )
                                Text(
                                    text = if (state.allowContextAccess) {
                                        if (is3DDetected || state.contextMode == CompanionContextMode.SCENE_3D) {
                                            "Active file, diagnostics & 3D scene cues"
                                        } else {
                                            "Active file & diagnostics enabled"
                                        }
                                    } else {
                                        "Off — files & project data stay private"
                                    },
                                    fontSize = 9.sp,
                                    color = Color(0xFF8C94B0),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Switch(
                            checked = state.allowContextAccess,
                            onCheckedChange = onToggleContextAccess,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = Color(0xFF00E5FF)
                            ),
                            modifier = Modifier
                                .scale(0.76f)
                                .testTag("companion_context_toggle")
                        )
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(CompanionContextMode.entries) { mode ->
                            val selected = state.contextMode == mode
                            Surface(
                                color = if (selected) Color(0xFF00E5FF).copy(alpha = 0.22f) else Color(0xFF22263C),
                                border = if (selected) BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.7f)) else null,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .clickable { onSelectContextMode(mode) }
                                    .testTag("companion_mode_${mode.name.lowercase()}")
                            ) {
                                Text(
                                    text = mode.label,
                                    fontSize = 10.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selected) Color(0xFF00E5FF) else Color(0xFFC2C8E0),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = Color(0xFF242942), thickness = 0.8.dp)

            // Unconfigured AI provider banner (never pretends the AI works without setup)
            if (state.isProviderMissing || !hasConfiguredProvider) {
                Surface(
                    color = Color(0xFF2E2212),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFFFB74D).copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Add a Gemini, Groq, OpenRouter, or other API key in Settings.",
                            fontSize = 10.sp,
                            color = Color(0xFFFFE0B2),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onOpenAiSettings,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("companion_open_settings_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = null,
                                tint = Color(0xFF00E5FF),
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Setup", fontSize = 11.sp, color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Conversation History
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.messages, key = { it.id }) { msg ->
                    val isUser = msg.sender == MessageSender.USER
                    val bubbleColor = when {
                        msg.isError -> Color(0xFF3A1A20)
                        isUser -> Color(0xFF005B7F).copy(alpha = 0.85f)
                        else -> Color(0xFF1C2034).copy(alpha = 0.92f)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                    ) {
                        Surface(
                            color = bubbleColor,
                            shape = RoundedCornerShape(
                                topStart = 14.dp,
                                topEnd = 14.dp,
                                bottomStart = if (isUser) 14.dp else 4.dp,
                                bottomEnd = if (isUser) 4.dp else 14.dp
                            ),
                            border = if (!isUser && !msg.isError) {
                                BorderStroke(0.6.dp, Color(0xFF00E5FF).copy(alpha = 0.22f))
                            } else null,
                            modifier = Modifier.fillMaxWidth(0.90f)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                SelectionContainer {
                                    Text(
                                        text = msg.text,
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp,
                                        color = if (msg.isError) Color(0xFFFFB4AB) else Color(0xFFF2F5FF)
                                    )
                                }
                                if (!isUser && msg.actions.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        msg.actions.forEach { action ->
                                            Surface(
                                                color = if (action.applied) Color(0xFF153023) else Color(0xFF162038),
                                                shape = RoundedCornerShape(8.dp),
                                                border = BorderStroke(
                                                    0.8.dp,
                                                    if (action.applied) Color(0xFF69F0AE).copy(alpha = 0.55f) else Color(0xFF00E5FF).copy(alpha = 0.45f)
                                                ),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = "${action.type.label}${if (action.targetPath.isNotBlank()) " • ${action.targetPath}" else ""}",
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (action.applied) Color(0xFF69F0AE) else Color(0xFF00E5FF),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        if (action.summary.isNotBlank()) {
                                                            Text(
                                                                text = action.summary,
                                                                fontSize = 9.5.sp,
                                                                color = Color(0xFFD0D8EC),
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    if (action.applied) {
                                                        Text(
                                                            text = "Done",
                                                            fontSize = 9.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = Color(0xFF69F0AE),
                                                            modifier = Modifier.padding(horizontal = 6.dp)
                                                        )
                                                    } else {
                                                        Button(
                                                            onClick = {
                                                                if (action.requiresConfirmation) {
                                                                    pendingConfirmation = msg.id to action
                                                                } else {
                                                                    onApplyAction(msg.id, action.id)
                                                                }
                                                            },
                                                            colors = ButtonDefaults.buttonColors(
                                                                containerColor = Color(0xFF00E5FF),
                                                                contentColor = Color.Black
                                                            ),
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                            modifier = Modifier
                                                                .height(26.dp)
                                                                .testTag("companion_apply_action_${action.id}")
                                                        ) {
                                                            Text("Run", fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                if (!isUser && !msg.isError && msg.id != "companion_welcome") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 4.dp),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .clickable {
                                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    clipboard.setPrimaryClip(ClipData.newPlainText("Companion Reply", msg.text))
                                                    Toast.makeText(context, "Copied reply", Toast.LENGTH_SHORT).show()
                                                }
                                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                        ) {
                                            Icon(
                                                imageVector = LereonIcons.ContentCopy,
                                                contentDescription = "Copy reply",
                                                tint = Color(0xFF8BE9FD),
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text("Copy", fontSize = 9.5.sp, color = Color(0xFF8BE9FD))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.isResponding) {
                    item(key = "companion_loading") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 2.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFF00E5FF)
                            )
                            Text("Generating response...", fontSize = 10.5.sp, color = Color(0xFF9EA6C4))
                        }
                    }
                }
            }

            // Voice hint / quick prompts when conversation hasn't started yet
            voiceStatusHint?.let { hint ->
                Text(
                    text = hint,
                    fontSize = 10.sp,
                    color = Color(0xFF00E5FF),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                )
            }

            if (state.messages.size <= 1 && !state.isResponding) {
                val quickStarters = if (state.contextMode == CompanionContextMode.SCENE_3D || is3DDetected) {
                    listOf("Fix lighting & materials", "Explain camera animation", "Debug WebGL scene")
                } else {
                    listOf("Explain active code", "Find bugs & fixes", "Navigate Lereon IDE")
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(quickStarters) { starter ->
                        Surface(
                            color = Color(0xFF1D2236),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.8.dp, Color(0xFF00E5FF).copy(alpha = 0.28f)),
                            modifier = Modifier.clickable {
                                if (!state.isResponding) onSendMessage(starter)
                            }
                        ) {
                            Text(
                                text = starter,
                                fontSize = 10.sp,
                                color = Color(0xFFCDEEFF),
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = Color(0xFF242942), thickness = 0.8.dp)

            // Input Row + Voice + Send
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            text = if (state.contextMode == CompanionContextMode.SCENE_3D || is3DDetected) {
                                "Ask about 3D tools, lighting, or code..."
                            } else {
                                "Ask about code, bugs, or 3D..."
                            },
                            fontSize = 11.sp,
                            color = Color(0xFF7D85A2),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    textStyle = TextStyle(fontSize = 12.sp, color = Color.White),
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF00E5FF).copy(alpha = 0.7f),
                        unfocusedBorderColor = Color(0xFF2D334D),
                        focusedContainerColor = Color(0xFF161928),
                        unfocusedContainerColor = Color(0xFF161928)
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("companion_input_field")
                )

                Spacer(modifier = Modifier.width(6.dp))

                IconButton(
                    onClick = {
                        val hasMic = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasMic) startVoiceCapture() else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    enabled = !state.isResponding,
                    modifier = Modifier
                        .size(48.dp)
                        .background(
                            if (isListeningVoice) Color(0xFF00E5FF).copy(alpha = 0.25f) else Color(0xFF1F2438),
                            RoundedCornerShape(12.dp)
                        )
                        .testTag("companion_voice_btn")
                ) {
                    Icon(
                        imageVector = LereonIcons.Mic,
                        contentDescription = stringResource(R.string.companion_voice_prompt),
                        tint = if (isListeningVoice) Color(0xFF69F0AE) else Color(0xFF00E5FF),
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                IconButton(
                    onClick = {
                        val clean = inputText.trim()
                        if (clean.isNotEmpty() && !state.isResponding) {
                            onSendMessage(clean)
                            inputText = ""
                        }
                    },
                    enabled = inputText.isNotBlank() && !state.isResponding,
                    modifier = Modifier
                        .size(48.dp)
                        .background(
                            if (inputText.isNotBlank() && !state.isResponding) Color(0xFF00E5FF) else Color(0xFF23273B),
                            RoundedCornerShape(12.dp)
                        )
                        .testTag("companion_send_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send prompt",
                        tint = if (inputText.isNotBlank() && !state.isResponding) Color.Black else Color.Gray,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }

    pendingConfirmation?.let { (messageId, action) ->
        AlertDialog(
            onDismissRequest = { pendingConfirmation = null },
            containerColor = Color(0xFF161A28),
            title = {
                Text("Confirm Companion Action", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${action.type.label} requires confirmation before executing:",
                        fontSize = 12.sp,
                        color = Color(0xFFD0D6EB)
                    )
                    Surface(
                        color = Color(0xFF0E1019),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = action.content.ifBlank { action.targetPath }.ifBlank { action.summary },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = Color(0xFF00E5FF),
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
                    modifier = Modifier.testTag("confirm_companion_action_btn")
                ) {
                    Text("Confirm")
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

package com.example.ui.auth

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.example.R
import com.example.auth.EmailOtpService
import com.example.auth.GitHubDeviceCodeChallenge
import com.example.auth.OtpChallengeSummary
import com.example.auth.OtpPurpose
import com.example.data.local.UserSettings
import com.example.ui.components.EmailBrandIcon
import com.example.ui.components.GitHubLogoIcon
import com.example.ui.components.GoogleLogoIcon
import com.example.ui.components.LegalPolicyDialog
import com.example.ui.components.LegalPolicyTab
import com.example.ui.components.LereonMetallicPalette
import com.example.ui.theme.LereonIcons
import com.example.util.ExternalLinks
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun AuthScreen(
    isBusy: Boolean,
    errorMessage: String?,
    resetStatusMessage: String? = null,
    isResetSuccess: Boolean = false,
    otpChallenge: OtpChallengeSummary? = null,
    otpVerifiedEmail: String? = null,
    otpMailerMissingHint: Boolean = false,
    githubModalOpen: Boolean = false,
    githubDeviceChallenge: GitHubDeviceCodeChallenge? = null,
    isGitHubPolling: Boolean = false,
    githubMissingClientIdHint: Boolean = false,
    savedSettings: UserSettings? = null,
    onGoogleSignIn: () -> Unit,
    onGitHubSignIn: () -> Unit = {},
    onOpenGitHubModal: () -> Unit = {},
    onCloseGitHubModal: () -> Unit = {},
    onStartGitHubDeviceFlow: (clientIdOverride: String) -> Unit = {},
    onSignInWithGitHubPat: (token: String) -> Unit = {},
    onEmailSignIn: (email: String, password: String) -> Unit = { _, _ -> },
    onEmailRegister: (displayName: String, email: String, password: String) -> Unit = { _, _, _ -> },
    onRequestOtp: (email: String, purpose: OtpPurpose) -> Unit = { _, _ -> },
    onVerifyOtp: (email: String, purpose: OtpPurpose, code: String) -> Unit = { _, _, _ -> },
    onCompleteOtpRecoveryWorkspaceSignIn: (email: String) -> Unit = {},
    onSaveOtpMailerConfig: (
        mailerProvider: String,
        resendApiKey: String,
        fromEmail: String,
        emailJsServiceId: String,
        emailJsTemplateId: String,
        emailJsPublicKey: String,
        githubOAuthClientId: String
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onClearResetStatus: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isCreateAccountMode by remember { mutableStateOf(false) }
    var displayNameInput by remember { mutableStateOf("") }
    var emailInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var isPasswordVisible by remember { mutableStateOf(false) }

    var showSetupGuide by remember { mutableStateOf(false) }
    var showOtpRecoveryDialog by remember { mutableStateOf(false) }
    var resetEmailInput by remember { mutableStateOf("") }
    var otpCodeInput by remember { mutableStateOf("") }
    var showMailerConfigForm by remember { mutableStateOf(false) }
    var legalDialogTab by remember { mutableStateOf<LegalPolicyTab?>(null) }

    // Continuous programming animations
    val infiniteTransition = rememberInfiniteTransition(label = "auth_code_anim")
    val ringRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "logo_ring_rotation"
    )
    val driftPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ambient_code_drift"
    )
    val cursorAlpha by infiniteTransition.animateFloat(
        initialValue = 0.15f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "terminal_cursor_blink"
    )

    val codeSnippets = remember {
        listOf(
            "fun deployWorkspace() = cloudSync.push(\"main\")",
            "git commit -m \"Ship mobile IDE release\"",
            "val arena = MultiAiOrchestrator.runModelArena()",
            "println(\"Welcome to Lereon Studio IDE\")"
        )
    }
    var snippetIndex by remember { mutableIntStateOf(0) }
    var typedChars by remember { mutableIntStateOf(0) }
    val activeSnippet = codeSnippets[snippetIndex]

    LaunchedEffect(snippetIndex) {
        typedChars = 0
        for (i in 1..activeSnippet.length) {
            delay(38L)
            typedChars = i
        }
        delay(1500L)
        snippetIndex = (snippetIndex + 1) % codeSnippets.size
    }

    LaunchedEffect(otpMailerMissingHint) {
        if (otpMailerMissingHint) {
            showMailerConfigForm = true
        }
    }

    val accentPrimary = Color(savedSettings?.primaryColor ?: 0xFF00D8FF)
    val accentSecondary = Color(savedSettings?.secondaryColor ?: 0xFF7C4DFF)
    val activePresetLabel = savedSettings?.themePreset?.ifBlank { "Metallic Cobalt (Logo)" } ?: "Metallic Cobalt (Logo)"
    val authColorScheme = remember(accentPrimary, accentSecondary) {
        darkColorScheme(
            primary = accentPrimary,
            secondary = accentSecondary,
            surface = LereonMetallicPalette.BrushedSlateDark,
            surfaceVariant = LereonMetallicPalette.BrushedSlateMid,
            background = LereonMetallicPalette.DeepObsidian,
            onPrimary = Color(0xFF041022),
            onSecondary = Color.White,
            onSurface = Color(0xFFF2F6FF),
            onSurfaceVariant = Color(0xFFB8C7E8),
            outline = LereonMetallicPalette.ChromeMid.copy(alpha = 0.45f)
        )
    }
    val metallicFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color(0xFFF4F8FF),
        unfocusedTextColor = Color(0xFFE6EEFF),
        focusedBorderColor = accentPrimary,
        unfocusedBorderColor = LereonMetallicPalette.ChromeMid.copy(alpha = 0.42f),
        focusedLabelColor = accentPrimary,
        unfocusedLabelColor = Color(0xFFA7B8D9),
        focusedPlaceholderColor = Color(0xFF7E92B8),
        unfocusedPlaceholderColor = Color(0xFF7E92B8),
        cursorColor = accentPrimary,
        focusedContainerColor = Color(0xFF0A1122).copy(alpha = 0.72f),
        unfocusedContainerColor = Color(0xFF090F1E).copy(alpha = 0.56f)
    )

    MaterialTheme(colorScheme = authColorScheme) {
    Surface(
        color = LereonMetallicPalette.DeepObsidian,
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(LereonMetallicPalette.screenBackdropBrush(accentPrimary, accentSecondary))
                .systemBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                // Subtle brushed-steel diagonal sheen lines echoing the metallic logo
                val stripeCount = 14
                for (i in 0..stripeCount) {
                    val xStart = (w / stripeCount) * i - w * 0.2f
                    drawLine(
                        color = LereonMetallicPalette.ChromeHighlight.copy(alpha = 0.03f),
                        start = Offset(xStart, 0f),
                        end = Offset(xStart + w * 0.45f, h),
                        strokeWidth = 2f
                    )
                }
                val nodes = listOf(
                    Triple(0.14f, 0.16f, accentPrimary),
                    Triple(0.86f, 0.14f, accentSecondary),
                    Triple(0.12f, 0.52f, LereonMetallicPalette.ChromeHighlight),
                    Triple(0.88f, 0.48f, accentSecondary),
                    Triple(0.22f, 0.84f, accentPrimary),
                    Triple(0.82f, 0.82f, LereonMetallicPalette.CobaltBlue)
                )
                nodes.forEachIndexed { idx, (rx, ry, tint) ->
                    val offsetX = cos(driftPhase + idx * 1.1f) * 18f
                    val offsetY = sin(driftPhase * 0.9f + idx * 1.4f) * 16f
                    val center = Offset(w * rx + offsetX, h * ry + offsetY)
                    drawCircle(
                        color = tint.copy(alpha = 0.09f),
                        radius = 48f + (idx % 3) * 14f,
                        center = center
                    )
                    drawCircle(
                        color = tint.copy(alpha = 0.28f),
                        radius = 3.5f,
                        center = center
                    )
                }
            }

            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(92.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        rotate(degrees = ringRotation, pivot = center) {
                            drawCircle(
                                brush = LereonMetallicPalette.metallicBorderBrush(accentPrimary, accentSecondary),
                                radius = size.minDimension * 0.46f,
                                style = Stroke(width = 3.5f)
                            )
                            drawArc(
                                color = accentPrimary,
                                startAngle = 0f,
                                sweepAngle = 86f,
                                useCenter = false,
                                style = Stroke(width = 5f)
                            )
                            drawArc(
                                color = LereonMetallicPalette.ChromeHighlight,
                                startAngle = 120f,
                                sweepAngle = 42f,
                                useCenter = false,
                                style = Stroke(width = 3.5f)
                            )
                            drawArc(
                                color = accentSecondary,
                                startAngle = 190f,
                                sweepAngle = 70f,
                                useCenter = false,
                                style = Stroke(width = 5f)
                            )
                        }
                    }
                    Image(
                        painter = painterResource(id = R.drawable.img_lereon_app_logo),
                        contentDescription = "Lereon Studio Logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(68.dp)
                            .clip(RoundedCornerShape(17.dp))
                            .testTag("auth_app_logo")
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFFF4F8FF)
                )
                Text(
                    text = "by LEREON Technologies",
                    style = MaterialTheme.typography.labelLarge,
                    color = LereonMetallicPalette.ChromeHighlight.copy(alpha = 0.88f)
                )

                Spacer(modifier = Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(LereonMetallicPalette.metallicCardBrush(isHighlighted = false))
                ) {
                    Surface(
                        color = Color.Transparent,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, LereonMetallicPalette.metallicBorderBrush(accentPrimary, accentSecondary)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(modifier = Modifier.size(7.dp).background(Color(0xFFFF5F56), CircleShape))
                                Box(modifier = Modifier.size(7.dp).background(Color(0xFFFFBD2E), CircleShape))
                                Box(modifier = Modifier.size(7.dp).background(Color(0xFF27C93F), CircleShape))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "lereon_studio.kt",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = LereonMetallicPalette.ChromeMid
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "> ",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = accentPrimary
                                )
                                Text(
                                    text = activeSnippet.take(typedChars),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = Color(0xFF8BF5FF),
                                    maxLines = 1
                                )
                                Text(
                                    text = "▌",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = accentPrimary.copy(alpha = cursorAlpha)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = stringResource(R.string.auth_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFC2D0EA),
                    textAlign = TextAlign.Center
                )

                if (!errorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = Color(0xFFB71C1C).copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, Color(0xFFFF5252)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_error_banner")
                    ) {
                        Text(
                            text = errorMessage,
                            color = Color(0xFFFF8A80),
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (!resetStatusMessage.isNullOrBlank() && !showOtpRecoveryDialog && !githubModalOpen) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = if (isResetSuccess) Color(0xFF1B5E20).copy(alpha = 0.25f) else Color(0xFFB71C1C).copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, if (isResetSuccess) Color(0xFF69F0AE) else Color(0xFFFF5252)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = resetStatusMessage,
                            color = if (isResetSuccess) Color(0xFFA5D6A7) else Color(0xFFFF8A80),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Email & Password Authentication Card (Brushed Metallic Steel)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(LereonMetallicPalette.metallicCardBrush(isHighlighted = true))
                ) {
                    Surface(
                        color = Color.Transparent,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, LereonMetallicPalette.metallicBorderBrush(accentPrimary, accentSecondary)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = !isCreateAccountMode,
                                    onClick = { isCreateAccountMode = false },
                                    label = { Text("Email Sign In", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accentPrimary.copy(alpha = 0.22f),
                                        selectedLabelColor = Color(0xFFF4F8FF),
                                        containerColor = Color(0xFF0B1224),
                                        labelColor = Color(0xFFA7B8D9)
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = !isCreateAccountMode,
                                        selectedBorderColor = accentPrimary.copy(alpha = 0.75f),
                                        borderColor = LereonMetallicPalette.ChromeMid.copy(alpha = 0.25f)
                                    ),
                                    modifier = Modifier.weight(1f).testTag("auth_mode_sign_in_tab")
                                )
                                FilterChip(
                                    selected = isCreateAccountMode,
                                    onClick = { isCreateAccountMode = true },
                                    label = { Text("Create Account", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accentPrimary.copy(alpha = 0.22f),
                                        selectedLabelColor = Color(0xFFF4F8FF),
                                        containerColor = Color(0xFF0B1224),
                                        labelColor = Color(0xFFA7B8D9)
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = isCreateAccountMode,
                                        selectedBorderColor = accentPrimary.copy(alpha = 0.75f),
                                        borderColor = LereonMetallicPalette.ChromeMid.copy(alpha = 0.25f)
                                    ),
                                    modifier = Modifier.weight(1f).testTag("auth_mode_register_tab")
                                )
                            }

                            AnimatedVisibility(visible = isCreateAccountMode) {
                                OutlinedTextField(
                                    value = displayNameInput,
                                    onValueChange = { displayNameInput = it },
                                    label = { Text("Developer Name") },
                                    placeholder = { Text("e.g. Alex Developer") },
                                    colors = metallicFieldColors,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                    modifier = Modifier.fillMaxWidth().testTag("auth_name_input")
                                )
                            }

                            OutlinedTextField(
                                value = emailInput,
                                onValueChange = { emailInput = it },
                                label = { Text("Email Address") },
                                placeholder = { Text("you@example.com") },
                                leadingIcon = {
                                    EmailBrandIcon(tint = accentPrimary, size = 19.dp)
                                },
                                colors = metallicFieldColors,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier.fillMaxWidth().testTag("auth_email_input")
                            )

                            OutlinedTextField(
                                value = passwordInput,
                                onValueChange = { passwordInput = it },
                                label = { Text("Password") },
                                placeholder = { Text(if (isCreateAccountMode) "At least 6 characters" else "Enter password") },
                                colors = metallicFieldColors,
                                singleLine = true,
                                visualTransformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                                        Icon(
                                            imageVector = if (isPasswordVisible) LereonIcons.VisibilityOff else LereonIcons.Visibility,
                                            contentDescription = "Toggle password visibility",
                                            tint = Color(0xFFA7B8D9)
                                        )
                                    }
                                },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done
                                ),
                                modifier = Modifier.fillMaxWidth().testTag("auth_password_input")
                            )

                            Button(
                                onClick = {
                                    if (isCreateAccountMode) {
                                        onEmailRegister(displayNameInput, emailInput, passwordInput)
                                    } else {
                                        onEmailSignIn(emailInput, passwordInput)
                                    }
                                },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(0.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.Transparent,
                                    contentColor = Color(0xFF041022),
                                    disabledContainerColor = Color(0xFF1F2B42),
                                    disabledContentColor = Color(0xFF8CA0C4)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        LereonMetallicPalette.brushedButtonBrush(
                                            topColor = Color(0xFFA6F2FF),
                                            midColor = accentPrimary,
                                            bottomColor = Color(0xFF1D8BFF)
                                        )
                                    )
                                    .testTag("email_auth_submit_btn")
                            ) {
                                if (isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = Color(0xFF041022)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Please wait...", fontWeight = FontWeight.Bold)
                                } else {
                                    EmailBrandIcon(tint = Color(0xFF041022), size = 19.dp)
                                    Spacer(modifier = Modifier.width(9.dp))
                                    Text(
                                        text = stringResource(
                                            if (isCreateAccountMode) R.string.action_create_account
                                            else R.string.action_sign_in_email
                                        ),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    HorizontalDivider(modifier = Modifier.weight(1f), color = LereonMetallicPalette.ChromeMid.copy(alpha = 0.25f))
                    Text(
                        text = "  OR CONTINUE WITH  ",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = LereonMetallicPalette.ChromeMid
                    )
                    HorizontalDivider(modifier = Modifier.weight(1f), color = LereonMetallicPalette.ChromeMid.copy(alpha = 0.25f))
                }

                Spacer(modifier = Modifier.height(10.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    OutlinedButton(
                        onClick = onGitHubSignIn,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            Brush.horizontalGradient(
                                listOf(
                                    LereonMetallicPalette.ChromeHighlight.copy(alpha = 0.65f),
                                    accentSecondary.copy(alpha = 0.72f)
                                )
                            )
                        ),
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color.Transparent,
                            contentColor = Color(0xFFF4F8FF)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                LereonMetallicPalette.brushedButtonBrush(
                                    topColor = Color(0xFF202A42),
                                    midColor = Color(0xFF131B2E),
                                    bottomColor = Color(0xFF0C1220)
                                )
                            )
                            .testTag("github_sign_in_btn")
                    ) {
                        GitHubLogoIcon(size = 20.dp, tint = Color(0xFFF4F8FF))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.action_github_device_login),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    }

                    OutlinedButton(
                        onClick = onGoogleSignIn,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            Brush.horizontalGradient(
                                listOf(
                                    LereonMetallicPalette.ChromeHighlight.copy(alpha = 0.6f),
                                    accentPrimary.copy(alpha = 0.75f)
                                )
                            )
                        ),
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color.Transparent,
                            contentColor = Color(0xFFF4F8FF)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                LereonMetallicPalette.brushedButtonBrush(
                                    topColor = Color(0xFF1A2844),
                                    midColor = Color(0xFF101B32),
                                    bottomColor = Color(0xFF0A1224)
                                )
                            )
                            .testTag("google_sign_in_btn")
                    ) {
                        GoogleLogoIcon(size = 22.dp, withWhiteBadge = true)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.action_sign_in_google),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    }

                    TextButton(
                        onClick = onOpenGitHubModal,
                        enabled = !isBusy,
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .testTag("github_device_pat_link")
                    ) {
                        Text(
                            text = "Or use GitHub Device Code / Personal Access Token",
                            fontSize = 11.sp,
                            color = LereonMetallicPalette.ChromeHighlight.copy(alpha = 0.85f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            onClearResetStatus()
                            resetEmailInput = emailInput
                            otpCodeInput = ""
                            showOtpRecoveryDialog = true
                        },
                        modifier = Modifier.testTag("forgot_password_btn")
                    ) {
                        Icon(
                            imageVector = LereonIcons.LockReset,
                            contentDescription = null,
                            tint = Color(0xFFFFAB40),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("OTP Verification / Reset", fontSize = 12.sp, color = Color(0xFFFFAB40))
                    }

                    TextButton(
                        onClick = { showSetupGuide = !showSetupGuide },
                        modifier = Modifier.testTag("toggle_auth_setup_guide_btn")
                    ) {
                        Icon(
                            imageVector = if (showSetupGuide) LereonIcons.ExpandLess else LereonIcons.HelpOutline,
                            contentDescription = null,
                            tint = Color(0xFF00E5FF),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Setup Guide", fontSize = 12.sp, color = Color(0xFF00E5FF))
                    }
                }

                AnimatedVisibility(visible = showSetupGuide) {
                    Surface(
                        color = Color(0xFF151522),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0xFF2E3352)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 6.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Lereon Studio Auth & Setup Guide",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = Color(0xFF00E5FF)
                            )
                            Text(
                                text = "1. Branded 6-Digit OTP Emails: Lereon Studio sends branded 6-digit OTP verification and recovery emails directly from Lereon Studio (Resend / EmailJS) — never unbranded action links.",
                                fontSize = 11.sp,
                                color = Color(0xFFD0D0E6),
                                lineHeight = 16.sp
                            )
                            Text(
                                text = "2. GitHub OAuth Sign-In: Tap Sign in with GitHub for Firebase GitHub OAuth login and Firestore profile sync, or use the Device Code / PAT option.",
                                fontSize = 11.sp,
                                color = Color(0xFFD0D0E6),
                                lineHeight = 16.sp
                            )
                            Text(
                                text = "3. Privacy & User-Owned Workspace: Your workspace starts clean with zero default filler. Bring device files or sync projects securely.",
                                fontSize = 11.sp,
                                color = Color(0xFFD0D0E6),
                                lineHeight = 16.sp
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.action_privacy_policy),
                        fontSize = 11.sp,
                        color = Color(0xFF00E5FF),
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clickable { legalDialogTab = LegalPolicyTab.PRIVACY }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("auth_privacy_policy_link")
                    )
                    Text("•", color = Color(0xFF666680), fontSize = 11.sp)
                    Text(
                        text = stringResource(R.string.action_terms_service),
                        fontSize = 11.sp,
                        color = Color(0xFF00E5FF),
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clickable { legalDialogTab = LegalPolicyTab.TERMS }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("auth_terms_link")
                    )
                    Text("•", color = Color(0xFF666680), fontSize = 11.sp)
                    Text(
                        text = "Data Safety",
                        fontSize = 11.sp,
                        color = Color(0xFF00E5FF),
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clickable { legalDialogTab = LegalPolicyTab.DATA_SAFETY }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("auth_data_safety_link")
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Surface(
                    color = Color(0xFF0D1528),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, LereonMetallicPalette.metallicBorderBrush(accentPrimary, accentSecondary)),
                    modifier = Modifier
                        .clickable { ExternalLinks.openLereonWebsite(context) }
                        .testTag("auth_website_link")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = LereonIcons.Public,
                            contentDescription = "Official Website",
                            tint = accentPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "LEREON Technologies • ${ExternalLinks.LEREON_WEBSITE_LABEL}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = LereonMetallicPalette.ChromeHighlight
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Theme: $activePresetLabel • Customize anytime in Settings",
                    fontSize = 10.sp,
                    color = LereonMetallicPalette.ChromeMid.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }

    if (showOtpRecoveryDialog) {
        BrandedOtpDialog(
            initialEmail = resetEmailInput,
            otpChallenge = otpChallenge,
            otpVerifiedEmail = otpVerifiedEmail,
            statusMessage = resetStatusMessage,
            isStatusSuccess = isResetSuccess,
            isBusy = isBusy,
            otpCodeInput = otpCodeInput,
            onOtpCodeChange = { otpCodeInput = it.filter { ch -> ch.isDigit() }.take(6) },
            onEmailChange = { resetEmailInput = it },
            showMailerConfig = showMailerConfigForm,
            onToggleMailerConfig = { showMailerConfigForm = !showMailerConfigForm },
            savedSettings = savedSettings,
            onSendOtp = { targetEmail -> onRequestOtp(targetEmail, OtpPurpose.PASSWORD_RESET) },
            onVerifyOtp = { targetEmail, code -> onVerifyOtp(targetEmail, OtpPurpose.PASSWORD_RESET, code) },
            onContinueVerified = { verified ->
                showOtpRecoveryDialog = false
                onCompleteOtpRecoveryWorkspaceSignIn(verified)
            },
            onSaveMailerConfig = onSaveOtpMailerConfig,
            onDismiss = {
                showOtpRecoveryDialog = false
                onClearResetStatus()
            }
        )
    }

    if (githubModalOpen) {
        GitHubSignInDialog(
            isBusy = isBusy,
            isPolling = isGitHubPolling,
            deviceChallenge = githubDeviceChallenge,
            missingClientIdHint = githubMissingClientIdHint,
            statusMessage = resetStatusMessage,
            isStatusSuccess = isResetSuccess,
            initialClientId = savedSettings?.githubOAuthClientId.orEmpty(),
            onStartDeviceFlow = onStartGitHubDeviceFlow,
            onSignInWithPat = onSignInWithGitHubPat,
            onDismiss = onCloseGitHubModal
        )
    }

    legalDialogTab?.let { tab ->
        LegalPolicyDialog(
            initialTab = tab,
            onDismiss = { legalDialogTab = null }
        )
    }
    }
}

@Composable
private fun BrandedOtpDialog(
    initialEmail: String,
    otpChallenge: OtpChallengeSummary?,
    otpVerifiedEmail: String?,
    statusMessage: String?,
    isStatusSuccess: Boolean,
    isBusy: Boolean,
    otpCodeInput: String,
    onOtpCodeChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    showMailerConfig: Boolean,
    onToggleMailerConfig: () -> Unit,
    savedSettings: UserSettings?,
    onSendOtp: (String) -> Unit,
    onVerifyOtp: (String, String) -> Unit,
    onContinueVerified: (String) -> Unit,
    onSaveMailerConfig: (
        mailerProvider: String,
        resendApiKey: String,
        fromEmail: String,
        emailJsServiceId: String,
        emailJsTemplateId: String,
        emailJsPublicKey: String,
        githubOAuthClientId: String
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(otpChallenge) {
        if (otpChallenge != null) {
            while (true) {
                nowMs = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    val resendRemainingSec = remember(otpChallenge, nowMs) {
        if (otpChallenge == null) 0L
        else ((otpChallenge.resendAvailableAtMs - nowMs) / 1000L).coerceAtLeast(0L)
    }
    val expiresRemainingSec = remember(otpChallenge, nowMs) {
        if (otpChallenge == null) 0L
        else ((otpChallenge.expiresAtMs - nowMs) / 1000L).coerceAtLeast(0L)
    }

    val resolvedInitialMailer = remember(savedSettings) {
        EmailOtpService.resolveMailerConfig(savedSettings).preferredProvider
    }
    var mailerProvider by remember(savedSettings) { mutableStateOf(resolvedInitialMailer) }
    var resendKey by remember(savedSettings) { mutableStateOf(savedSettings?.resendApiKey.orEmpty()) }
    var fromEmail by remember(savedSettings) { mutableStateOf(savedSettings?.otpFromEmail.orEmpty()) }
    var ejService by remember(savedSettings) { mutableStateOf(savedSettings?.emailJsServiceId.orEmpty()) }
    var ejTemplate by remember(savedSettings) { mutableStateOf(savedSettings?.emailJsTemplateId.orEmpty()) }
    var ejPublicKey by remember(savedSettings) { mutableStateOf(savedSettings?.emailJsPublicKey.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF191926),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(LereonIcons.LockReset, contentDescription = null, tint = Color(0xFFFFAB40))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Lereon Studio 6-Digit OTP", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!statusMessage.isNullOrBlank()) {
                    Surface(
                        color = if (isStatusSuccess) Color(0xFF1B5E20).copy(alpha = 0.28f) else Color(0xFFB71C1C).copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, if (isStatusSuccess) Color(0xFF69F0AE) else Color(0xFFFF5252)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = statusMessage,
                            color = if (isStatusSuccess) Color(0xFFA5D6A7) else Color(0xFFFF8A80),
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (!otpVerifiedEmail.isNullOrBlank()) {
                    Text(
                        text = "Verified $otpVerifiedEmail with Lereon Studio OTP. Continue straight into your IDE workspace or sign in with your password.",
                        fontSize = 12.sp,
                        color = Color(0xFFC8E6C9)
                    )
                    Button(
                        onClick = { onContinueVerified(otpVerifiedEmail) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF), contentColor = Color.Black),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("otp_continue_workspace_btn")
                    ) {
                        Text("Enter Lereon Workspace", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Text(
                        text = "Receive a branded 6-digit verification code from Lereon Studio (LEREON Technologies) — never personal Gmail link emails.",
                        fontSize = 12.sp,
                        color = Color(0xFFC0C0D8),
                        lineHeight = 17.sp
                    )
                    OutlinedTextField(
                        value = initialEmail,
                        onValueChange = onEmailChange,
                        label = { Text("Email Address") },
                        placeholder = { Text("developer@example.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("reset_email_input")
                    )

                    if (otpChallenge != null) {
                        OutlinedTextField(
                            value = otpCodeInput,
                            onValueChange = onOtpCodeChange,
                            label = { Text("6-Digit Verification Code") },
                            placeholder = { Text("123456") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth().testTag("otp_code_input")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Attempts left: ${otpChallenge.remainingAttempts}",
                                fontSize = 11.sp,
                                color = Color(0xFF9EA0B8)
                            )
                            Text(
                                text = "Expires in ${expiresRemainingSec / 60}m ${expiresRemainingSec % 60}s",
                                fontSize = 11.sp,
                                color = Color(0xFF00E5FF)
                            )
                        }
                    }

                    TextButton(
                        onClick = onToggleMailerConfig,
                        modifier = Modifier.testTag("toggle_otp_mailer_config_btn")
                    ) {
                        Text(
                            text = if (showMailerConfig) "Hide OTP Mailer Settings" else "Configure Resend / EmailJS OTP Mailer",
                            fontSize = 11.sp,
                            color = Color(0xFF00E5FF)
                        )
                    }

                    AnimatedVisibility(visible = showMailerConfig) {
                        Surface(
                            color = Color(0xFF12121D),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color(0xFF2D2D46)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = mailerProvider == "RESEND",
                                        onClick = { mailerProvider = "RESEND" },
                                        label = { Text("Resend", fontSize = 11.sp) }
                                    )
                                    FilterChip(
                                        selected = mailerProvider == "EMAILJS",
                                        onClick = { mailerProvider = "EMAILJS" },
                                        label = { Text("EmailJS", fontSize = 11.sp) }
                                    )
                                }
                                if (mailerProvider == "RESEND") {
                                    OutlinedTextField(
                                        value = resendKey,
                                        onValueChange = { resendKey = it },
                                        label = { Text("Resend API Key") },
                                        placeholder = { Text("re_...") },
                                        singleLine = true,
                                        visualTransformation = PasswordVisualTransformation(),
                                        modifier = Modifier.fillMaxWidth().testTag("otp_resend_key_input")
                                    )
                                    OutlinedTextField(
                                        value = fromEmail,
                                        onValueChange = { fromEmail = it },
                                        label = { Text("Sender From Email (Resend only, optional)") },
                                        placeholder = { Text("Lereon Studio <onboarding@resend.dev>") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("otp_from_email_input")
                                    )
                                } else {
                                    OutlinedTextField(
                                        value = ejService,
                                        onValueChange = { ejService = it },
                                        label = { Text("EmailJS Service ID") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = ejTemplate,
                                        onValueChange = { ejTemplate = it },
                                        label = { Text("EmailJS Template ID") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = ejPublicKey,
                                        onValueChange = { ejPublicKey = it },
                                        label = { Text("EmailJS Public Key") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        onSaveMailerConfig(
                                            mailerProvider,
                                            resendKey,
                                            fromEmail,
                                            ejService,
                                            ejTemplate,
                                            ejPublicKey,
                                            savedSettings?.githubOAuthClientId.orEmpty()
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth().testTag("save_otp_mailer_btn")
                                ) {
                                    Text("Save OTP Mailer")
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (otpVerifiedEmail.isNullOrBlank()) {
                if (otpChallenge != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            enabled = !isBusy && resendRemainingSec == 0L,
                            onClick = { onSendOtp(initialEmail) }
                        ) {
                            Text(
                                if (resendRemainingSec > 0L) "Resend (${resendRemainingSec}s)" else "Resend Code"
                            )
                        }
                        Button(
                            enabled = !isBusy && otpCodeInput.length == 6,
                            onClick = { onVerifyOtp(initialEmail, otpCodeInput) },
                            modifier = Modifier.testTag("verify_otp_code_btn")
                        ) {
                            Text(stringResource(R.string.action_verify_otp))
                        }
                    }
                } else {
                    Button(
                        enabled = !isBusy,
                        onClick = { onSendOtp(initialEmail) },
                        modifier = Modifier.testTag("confirm_password_reset_btn")
                    ) {
                        Text("Send 6-Digit Code")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = Color.LightGray)
            }
        }
    )
}

@Composable
private fun GitHubSignInDialog(
    isBusy: Boolean,
    isPolling: Boolean,
    deviceChallenge: GitHubDeviceCodeChallenge?,
    missingClientIdHint: Boolean,
    statusMessage: String?,
    isStatusSuccess: Boolean,
    initialClientId: String,
    onStartDeviceFlow: (clientIdOverride: String) -> Unit,
    onSignInWithPat: (token: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var usePatTab by remember { mutableStateOf(false) }
    var clientIdInput by remember(initialClientId) { mutableStateOf(initialClientId) }
    var patInput by remember { mutableStateOf("") }

    LaunchedEffect(missingClientIdHint) {
        if (missingClientIdHint) {
            // Keep Device Flow tab visible with Client ID prompt while PAT tab is one tap away
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF191926),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GitHubLogoIcon(size = 22.dp, tint = Color(0xFFF4F8FF))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Sign in with GitHub", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !usePatTab,
                        onClick = { usePatTab = false },
                        label = { Text("Device Flow", fontSize = 11.sp) },
                        modifier = Modifier.weight(1f).testTag("github_tab_device_flow")
                    )
                    FilterChip(
                        selected = usePatTab,
                        onClick = { usePatTab = true },
                        label = { Text("Access Token (PAT)", fontSize = 11.sp) },
                        modifier = Modifier.weight(1f).testTag("github_tab_pat")
                    )
                }

                if (!statusMessage.isNullOrBlank()) {
                    Surface(
                        color = if (isStatusSuccess) Color(0xFF1B5E20).copy(alpha = 0.28f) else Color(0xFFB71C1C).copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, if (isStatusSuccess) Color(0xFF69F0AE) else Color(0xFFFF5252)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = statusMessage,
                            color = if (isStatusSuccess) Color(0xFFA5D6A7) else Color(0xFFFF8A80),
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (!usePatTab) {
                    if (deviceChallenge == null) {
                        Text(
                            text = stringResource(R.string.action_github_device_login) +
                                ": authorize directly on github.com/login/device using a one-time code.",
                            fontSize = 12.sp,
                            color = Color(0xFFC0C0D8),
                            lineHeight = 17.sp
                        )
                        if (missingClientIdHint || clientIdInput.isNotBlank()) {
                            OutlinedTextField(
                                value = clientIdInput,
                                onValueChange = { clientIdInput = it },
                                label = { Text("GitHub OAuth Client ID") },
                                placeholder = { Text("Ov23li...") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("github_client_id_input")
                            )
                        }
                    } else {
                        Surface(
                            color = Color(0xFF101320),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFF00E5FF)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "ENTER THIS CODE ON GITHUB",
                                    fontSize = 10.sp,
                                    color = Color(0xFF9EA0B8),
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = deviceChallenge.userCode,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 3.sp,
                                    color = Color(0xFF00E5FF)
                                )
                                Button(
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        clipboard.setPrimaryClip(ClipData.newPlainText("GitHub Code", deviceChallenge.userCode))
                                        Toast.makeText(context, "Code copied: ${deviceChallenge.userCode}", Toast.LENGTH_SHORT).show()
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, deviceChallenge.verificationUri.toUri())
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF), contentColor = Color.Black),
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("github_copy_open_btn")
                                ) {
                                    Icon(LereonIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Copy Code & Open GitHub", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                                if (isPolling) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = Color(0xFF69F0AE))
                                        Text("Waiting for GitHub approval...", fontSize = 11.sp, color = Color(0xFF69F0AE))
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Paste a GitHub Personal Access Token (classic or fine-grained with repo & user:email scopes) to authenticate your Lereon workspace.",
                        fontSize = 12.sp,
                        color = Color(0xFFC0C0D8),
                        lineHeight = 17.sp
                    )
                    OutlinedTextField(
                        value = patInput,
                        onValueChange = { patInput = it },
                        label = { Text("GitHub Personal Access Token") },
                        placeholder = { Text("ghp_... or github_pat_...") },
                        leadingIcon = { Icon(LereonIcons.Security, contentDescription = null, tint = Color(0xFF8C9EFF)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("github_pat_input")
                    )
                }
            }
        },
        confirmButton = {
            if (usePatTab) {
                Button(
                    enabled = !isBusy && patInput.isNotBlank(),
                    onClick = { onSignInWithPat(patInput) },
                    modifier = Modifier.testTag("github_pat_submit_btn")
                ) {
                    Text("Sign In with Token")
                }
            } else if (deviceChallenge == null) {
                Button(
                    enabled = !isBusy,
                    onClick = { onStartDeviceFlow(clientIdInput) },
                    modifier = Modifier.testTag("github_start_device_flow_btn")
                ) {
                    Text("Get GitHub Code")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.LightGray)
            }
        }
    )
}

package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import com.example.ui.theme.LereonIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.util.ExternalLinks

private data class GuideStep(
    val title: String,
    val badge: String,
    val icon: ImageVector,
    val summary: String,
    val bullets: List<String>
)

@Composable
fun SetupGuideDialog(
    signedInEmail: String,
    isAdmin: Boolean,
    onDismiss: (markCompleted: Boolean) -> Unit,
    onOpenAccountSettings: () -> Unit,
    onOpenFeedback: () -> Unit
) {
    val context = LocalContext.current
    val steps = remember(isAdmin, signedInEmail) {
        listOf(
            GuideStep(
                title = "Welcome to Lereon Studio",
                badge = "STEP 1 OF 5 • CLOUD & AUTO-SAVE",
                icon = LereonIcons.CloudSync,
                summary = "Your code, folder tree, and login details are stored automatically on your device and backed up to your Firestore cloud workspace.",
                bullets = listOf(
                    "Instant Device Auto-Save: Every edit saves automatically to device storage and Room SQLite so you can code offline anytime.",
                    "Cloud Profile & Files: Your profile (${signedInEmail.ifBlank { "signed-in account" }}) stores safe login metadata under /users/{uid} and syncs all project files under /users/{uid}/files.",
                    "Manual Sync Controls: Tap Sync / Pull anytime in Settings -> Cloud Sync or type 'sync' / 'pull' in the Terminal."
                )
            ),
            GuideStep(
                title = "GitHub Login & Repository Linking",
                badge = "STEP 2 OF 5 • GITHUB SETUP",
                icon = LereonIcons.Hub,
                summary = "Connect GitHub in two ways so your repositories and @githubUsername stay linked to your cloud profile.",
                bullets = listOf(
                    "Option A (GitHub OAuth Sign-In): On the login screen, tap 'Continue with GitHub'. (Requires GitHub OAuth enabled in Firebase Console -> Authentication -> Sign-in method).",
                    "Option B (Personal Access Token - Ready Immediately): Go to Settings -> Account & GitHub, paste a GitHub Personal Access Token (repo + read:user scopes), and tap 'Verify & Link GitHub'.",
                    "Your verified @githubUsername syncs to your cloud profile while your token stays encrypted locally in DataStore."
                )
            ),
            GuideStep(
                title = "Email Login & Forgot Password",
                badge = "STEP 3 OF 5 • EMAIL & PASSWORD RESET",
                icon = LereonIcons.LockReset,
                summary = "Manage password resets and enable Email/Password sign-in in Firebase Console for your users.",
                bullets = listOf(
                    "Forgot Password (Self-Service): Tap 'Forgot Password?' on the Sign-In screen (or inside Settings -> Account & GitHub) to send a Firebase Auth password reset email.",
                    "Firebase Console Step for Project Owners: Open Firebase Console -> project 'gen-lang-client-0321784822' -> Authentication -> Sign-in method -> enable 'Email/Password' and 'GitHub'.",
                    "Google Sign-In is already pre-configured and works immediately with zero extra console steps."
                )
            ),
            GuideStep(
                title = "Editor, Themes & Agentic AI",
                badge = "STEP 4 OF 5 • IDE POWER TOOLS",
                icon = LereonIcons.AutoAwesome,
                summary = "Code faster with syntax highlighting, collapsible functions/classes, custom color themes, and multi-provider AI.",
                bullets = listOf(
                    "Editor & Code Folding: Collapse/expand functions & classes from the line gutter, toggle Word Wrap, or open Global Find & Replace across all files.",
                    "Themes & Syntax Colors: Pick Sakura Blossom Pink & White, Strawberry Milk, Clean Pearl White, or Cyberpunk Dark in Settings -> Theme & Syntax Colors.",
                    "Agentic AI + Terminal: Use built-in Google Gemini (no API key required), Groq, OpenRouter, or Ollama to write/fix files automatically, or run live shell commands."
                )
            ),
            GuideStep(
                title = if (isAdmin) "Admin Console & Support" else "Help Center & Community",
                badge = "STEP 5 OF 5 • SUPPORT & WEBSITE",
                icon = if (isAdmin) LereonIcons.AdminPanelSettings else LereonIcons.SupportAgent,
                summary = if (isAdmin) {
                    "Admin access is unlocked for your account! Open the Admin Console anytime from the Shield icon in the top bar."
                } else {
                    "Need help or want to request a feature? Send a support ticket or visit lereontech.netlify.app anytime."
                },
                bullets = if (isAdmin) {
                    listOf(
                        "User Login Directory & File Audit: Inspect registered user login metadata, linked @githubUsername handles, suspend, help, or delete accounts, and grant/revoke admin access.",
                        "Broadcast Announcements & Maintenance Mode: Push live announcements and maintenance notices directly to all active IDE users.",
                        "Support Tickets: Review developer tickets and send official replies."
                    )
                } else {
                    listOf(
                        "Direct Support Tickets: Open Support Ticket anytime from Settings or the button below to ask login or coding questions.",
                        "Multi-Project Room Dashboard: Manage recent projects with instant Open, Git Sync, and Delete buttons.",
                        "Official Portal: Visit https://lereontech.netlify.app for LEREON Technologies documentation and updates."
                    )
                }
            )
        )
    }

    var currentIndex by remember { mutableIntStateOf(0) }
    val step = steps[currentIndex]

    Dialog(
        onDismissRequest = { onDismiss(true) },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 540.dp),
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF141420),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = step.icon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = step.badge,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = step.title,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }

                    IconButton(
                        onClick = { onDismiss(true) },
                        modifier = Modifier.testTag("close_setup_guide_btn")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close Setup Guide", tint = Color.LightGray)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Progress indicator dots
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    steps.indices.forEach { idx ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .background(
                                    if (idx <= currentIndex) MaterialTheme.colorScheme.primary else Color(0xFF2B2B3F),
                                    RoundedCornerShape(2.dp)
                                )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .heightIn(min = 190.dp, max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = step.summary,
                        fontSize = 13.sp,
                        color = Color(0xFFE0E0F5),
                        lineHeight = 19.sp
                    )

                    step.bullets.forEach { bullet ->
                        Surface(
                            color = Color(0xFF1B1B2B),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color(0xFF2B2B40)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(11.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = LereonIcons.CheckCircleOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = bullet,
                                    fontSize = 12.sp,
                                    color = Color(0xFFC4C4DC),
                                    lineHeight = 17.sp
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Quick shortcuts row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismiss(true)
                            onOpenAccountSettings()
                        },
                        modifier = Modifier.weight(1f).testTag("guide_open_account_btn")
                    ) {
                        Icon(LereonIcons.Hub, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Account & GitHub", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss(true)
                            onOpenFeedback()
                        },
                        modifier = Modifier.weight(1f).testTag("guide_open_feedback_btn")
                    ) {
                        Icon(LereonIcons.SupportAgent, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Support Ticket", fontSize = 11.sp)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                TextButton(
                    onClick = { ExternalLinks.openLereonWebsite(context) },
                    modifier = Modifier.align(Alignment.CenterHorizontally).testTag("guide_website_link")
                ) {
                    Icon(LereonIcons.Public, contentDescription = "LEREON Website", modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Visit ${ExternalLinks.LEREON_WEBSITE_LABEL}", fontSize = 11.sp)
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            if (currentIndex > 0) currentIndex -= 1 else onDismiss(true)
                        }
                    ) {
                        Text(if (currentIndex > 0) "Back" else "Skip", color = Color.LightGray)
                    }

                    Button(
                        onClick = {
                            if (currentIndex < steps.lastIndex) {
                                currentIndex += 1
                            } else {
                                onDismiss(true)
                            }
                        },
                        modifier = Modifier.testTag("setup_guide_next_btn")
                    ) {
                        Text(if (currentIndex < steps.lastIndex) "Next Step" else "Start Coding")
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = if (currentIndex < steps.lastIndex) Icons.AutoMirrored.Filled.ArrowForward else Icons.Default.Done,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

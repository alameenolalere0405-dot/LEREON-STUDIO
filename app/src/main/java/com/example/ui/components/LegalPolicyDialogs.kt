package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.LereonIcons
import com.example.util.ExternalLinks

enum class LegalPolicyTab(val label: String) {
    PRIVACY("Privacy Policy"),
    TERMS("Terms of Service"),
    DATA_SAFETY("Data Safety")
}

@Composable
fun LegalPolicyDialog(
    initialTab: LegalPolicyTab = LegalPolicyTab.PRIVACY,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.86f)
                .widthIn(max = 560.dp),
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF141420),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(color = Color(0xFF1C1C2B), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = LereonIcons.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Legal, Privacy & Play Safety",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = Color.White
                                )
                                Text(
                                    text = "LEREON Technologies • ${ExternalLinks.LEREON_WEBSITE_LABEL}",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("close_legal_dialog_btn")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.LightGray)
                        }
                    }
                }

                TabRow(
                    selectedTabIndex = activeTab.ordinal,
                    containerColor = Color(0xFF181826),
                    contentColor = MaterialTheme.colorScheme.primary
                ) {
                    LegalPolicyTab.entries.forEach { tab ->
                        Tab(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            text = { Text(tab.label, fontSize = 11.sp, maxLines = 1) },
                            modifier = Modifier.testTag("legal_tab_${tab.name.lowercase()}")
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (activeTab) {
                        LegalPolicyTab.PRIVACY -> {
                            LegalHeading("Lereon Studio Privacy Policy")
                            LegalMeta("Effective: November 2026 • Publisher: LEREON Technologies")
                            LegalParagraph(
                                "LEREON Technologies respects your privacy and keeps your source code under your control. Lereon Studio is an offline-first mobile and web development environment."
                            )
                            LegalSectionTitle("1. Information We Collect")
                            LegalParagraph(
                                "• Account Details: When you sign in using Email & Password, Google Sign-In, or GitHub, Firebase Authentication stores your UID, display name, and email address so you can access cloud sync and support tickets.\n" +
                                "• Workspace Files: Files you explicitly create or import are stored locally on your device (Room SQLite & Storage Access Framework URIs). Cloud backup to /users/{uid}/files happens when you are signed in and Cloud Auto-Sync is enabled.\n" +
                                "• Optional AI Prompts: Code snippets sent to the AI Assistant or Code Copilot are processed only to answer your request via your configured AI provider (Google Gemini, Anthropic, OpenAI, Groq, OpenRouter, Ollama). Secrets and tokens are scrubbed client-side before sending."
                            )
                            LegalSectionTitle("2. Permissions & Zero Storage Snooping")
                            LegalParagraph(
                                "• Files & Folders: Accessed exclusively through Android's user-picked Storage Access Framework (SAF). We never request broad external storage permissions.\n" +
                                "• Microphone (Optional): Used solely when you tap voice coding dictation.\n" +
                                "• Notifications (Optional): Used solely for build, Git sync, and backup completion alerts."
                            )
                            LegalSectionTitle("3. Data Retention & Account Deletion")
                            LegalParagraph(
                                "You can delete any local project, file, or clear AI history anytime inside Lereon Studio. To permanently delete your Firebase account and all synced cloud files, open Settings -> Account & GitHub -> Delete Account, or contact lereontechnologies@gmail.com."
                            )
                        }
                        LegalPolicyTab.TERMS -> {
                            LegalHeading("Terms of Service")
                            LegalMeta("Lereon Studio (Android & Web Companion)")
                            LegalSectionTitle("1. Your Code Ownership")
                            LegalParagraph(
                                "You retain 100% copyright and ownership over every project, file, snippet, and export you create, open, or edit in Lereon Studio."
                            )
                            LegalSectionTitle("2. Acceptable Use")
                            LegalParagraph(
                                "You agree to use Lereon Studio and its integrated AI Copilot, terminal sandbox, and cloud sync in compliance with applicable laws and third-party provider terms (GitHub, Firebase, Groq, OpenRouter)."
                            )
                            LegalSectionTitle("3. AI Copilot & Execution Responsibility")
                            LegalParagraph(
                                "AI-generated completions, bug fixes, and code snippets are provided as engineering assistance. Always review and test generated code before deploying to production systems."
                            )
                            LegalSectionTitle("4. Support & Official Website")
                            LegalParagraph(
                                "Official updates, Web Edition access, documentation, and publisher notices are maintained at https://lereontech.netlify.app."
                            )
                        }
                        LegalPolicyTab.DATA_SAFETY -> {
                            LegalHeading("Google Play Data Safety Summary")
                            LegalMeta("Transparent breakdown of SDKs & device handling")
                            LegalParagraph(
                                "• Encryption in Transit: All Firebase Auth, Cloud Firestore, GitHub HTTPS, and AI requests use TLS/HTTPS encryption.\n" +
                                "• On-Device Secret Protection: GitHub Personal Access Tokens and third-party AI keys are stored locally in Jetpack DataStore with secret-redaction guards.\n" +
                                "• No Ad Tracking / No Data Selling: Lereon Studio contains zero third-party ad networks and never sells user data or source code.\n" +
                                "• Self-Service Deletion: Signed-in users can permanently delete their cloud profile, files, and Firebase Authentication account directly inside the app."
                            )
                        }
                    }
                }

                HorizontalDivider(color = Color(0xFF28283A))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { ExternalLinks.openLereonWebsite(context) },
                        modifier = Modifier.testTag("legal_website_btn")
                    ) {
                        Icon(LereonIcons.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("lereontech.netlify.app", fontSize = 12.sp)
                    }
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("legal_close_confirm_btn")
                    ) {
                        Text("Close", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun DeleteAccountConfirmDialog(
    email: String,
    isDeleting: Boolean,
    errorMessage: String?,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!isDeleting) onDismiss() },
        containerColor = Color(0xFF191926),
        icon = {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = Color(0xFFFF8A80)
            )
        },
        title = {
            Text("Delete Account & Cloud Data?", color = Color.White, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "This permanently deletes your Lereon Studio account (${email.ifBlank { "current user" }}), Firestore user profile, and all cloud-synced files. Local device files are untouched.",
                    fontSize = 12.sp,
                    color = Color(0xFFD0D0E6),
                    lineHeight = 17.sp
                )
                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        color = Color(0xFF4A1818),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = errorMessage,
                            fontSize = 11.sp,
                            color = Color(0xFFFF8A80),
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                enabled = !isDeleting,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F)),
                modifier = Modifier.testTag("confirm_delete_own_account_btn")
            ) {
                Text(if (isDeleting) "Deleting..." else "Delete Permanently", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isDeleting
            ) {
                Text("Cancel", color = Color.LightGray)
            }
        }
    )
}

@Composable
private fun LegalHeading(text: String) {
    Text(text, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Color.White)
}

@Composable
private fun LegalMeta(text: String) {
    Text(text, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
}

@Composable
private fun LegalSectionTitle(text: String) {
    Text(text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Color(0xFFE5E9F8))
}

@Composable
private fun LegalParagraph(text: String) {
    Text(text, fontSize = 12.sp, color = Color(0xFFC2C6DC), lineHeight = 18.sp)
}

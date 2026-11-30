package com.example.ui.components

import android.Manifest
import com.example.ui.theme.LereonIcons
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.core.content.ContextCompat

@Composable
fun PermissionsPromptDialog(
    onCompleted: () -> Unit
) {
    val context = LocalContext.current

    var hasNotifications by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }
    var hasMicrophone by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionsToRequest = remember {
        buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            add(Manifest.permission.RECORD_AUDIO)
        }.toTypedArray()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasNotifications = results[Manifest.permission.POST_NOTIFICATIONS] ?: hasNotifications
        }
        hasMicrophone = results[Manifest.permission.RECORD_AUDIO] ?: hasMicrophone
        onCompleted()
    }

    Dialog(
        onDismissRequest = onCompleted,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.93f)
                .widthIn(max = 500.dp),
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF141422),
            border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF00E5FF).copy(alpha = 0.16f),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = LereonIcons.VerifiedUser,
                                contentDescription = "Device Permissions",
                                tint = Color(0xFF00E5FF),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Device Permissions Setup",
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = Color.White
                        )
                        Text(
                            text = "Before you start coding in Lereon Studio",
                            fontSize = 11.sp,
                            color = Color(0xFF00E5FF)
                        )
                    }
                }

                Text(
                    text = "Lereon Studio only asks for the runtime device permissions needed for notifications and voice AI coding. Workspace storage uses Android's private scoped sandbox with zero broad storage permissions required.",
                    fontSize = 12.sp,
                    color = Color(0xFFC8C8E0),
                    lineHeight = 18.sp
                )

                PermissionItemRow(
                    icon = LereonIcons.NotificationsActive,
                    title = "Notifications (Git Sync & Cloud Alerts)",
                    description = "Shows build, Git Push, and Firestore cloud sync status notifications.",
                    isGranted = hasNotifications
                )

                PermissionItemRow(
                    icon = LereonIcons.Mic,
                    title = "Microphone (Voice AI Coding Prompts)",
                    description = "Lets you dictate code fixes and questions directly to the AI Assistant.",
                    isGranted = hasMicrophone
                )

                PermissionItemRow(
                    icon = LereonIcons.FolderShared,
                    title = "Scoped Workspace & File Sharing",
                    description = "Ready automatically — saves code files locally on device and exports ZIPs safely.",
                    isGranted = true
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onCompleted,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("permissions_skip_btn")
                    ) {
                        Text("Not Now", fontSize = 12.sp, color = Color(0xFFD0D0E4))
                    }

                    Button(
                        onClick = {
                            if (hasNotifications && hasMicrophone) {
                                onCompleted()
                            } else {
                                permissionLauncher.launch(permissionsToRequest)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF00E5FF),
                            contentColor = Color.Black
                        ),
                        modifier = Modifier
                            .weight(1.4f)
                            .height(48.dp)
                            .testTag("permissions_allow_btn")
                    ) {
                        Icon(
                            imageVector = LereonIcons.Security,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (hasNotifications && hasMicrophone) "Continue" else "Grant Permissions",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionItemRow(
    icon: ImageVector,
    title: String,
    description: String,
    isGranted: Boolean
) {
    Surface(
        color = Color(0xFF1A1A2A),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            if (isGranted) Color(0xFF69F0AE).copy(alpha = 0.45f) else Color(0xFF2D2D44)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isGranted) Color(0xFF69F0AE) else Color(0xFF00E5FF),
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = Color.White,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        color = if (isGranted) Color(0xFF1B5E20) else Color(0xFF28283D),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = if (isGranted) "Allowed" else "Ask",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isGranted) Color(0xFFA5D6A7) else Color(0xFF00E5FF),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = description,
                    fontSize = 11.sp,
                    color = Color(0xFFA4A4C0),
                    lineHeight = 15.sp
                )
            }
        }
    }
}

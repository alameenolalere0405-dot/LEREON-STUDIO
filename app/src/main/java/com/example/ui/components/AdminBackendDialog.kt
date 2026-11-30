package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.admin.AdminAnalyticsEngine
import com.example.admin.AuthProviderMetric
import com.example.admin.DailyActivePoint
import com.example.admin.ReportExportFormat
import com.example.data.remote.AdminAuditLogDoc
import com.example.data.remote.AdminConfigDoc
import com.example.data.remote.AdminMemberDoc
import com.example.data.remote.AnnouncementDoc
import com.example.data.remote.CloudFileDoc
import com.example.data.remote.FeedbackDoc
import com.example.data.remote.UserProfileDoc
import com.example.ui.theme.LereonIcons
import java.text.SimpleDateFormat
import java.util.Locale

private enum class AdminTab(val label: String) {
    ANALYTICS("Analytics"),
    USERS("Users"),
    AUDIT_LOGS("Audit Logs"),
    ANNOUNCEMENTS("Broadcast"),
    FEEDBACK("Tickets")
}

private val AdminBg = Color(0xFF0A101F)
private val AdminHeaderBg = Color(0xFF111A30)
private val AdminCardBg = Color(0xFF141E36)
private val AdminCardAltBg = Color(0xFF0E1629)
private val AdminBorder = Color(0xFF24355B)
private val AdminCyan = Color(0xFF38BDF8)
private val AdminViolet = Color(0xFFA855F7)
private val AdminEmerald = Color(0xFF34D399)
private val AdminAmber = Color(0xFFFBBF24)
private val AdminRed = Color(0xFFF87171)

@Composable
fun AdminBackendDialog(
    currentUid: String,
    isSuperAdmin: Boolean,
    globalConfig: AdminConfigDoc?,
    users: List<UserProfileDoc>,
    admins: List<AdminMemberDoc>,
    announcements: List<AnnouncementDoc>,
    feedbackTickets: List<FeedbackDoc>,
    auditLogs: List<AdminAuditLogDoc> = emptyList(),
    inspectedUser: UserProfileDoc?,
    inspectedUserFiles: List<CloudFileDoc>,
    isLoadingUserFiles: Boolean,
    adminStatusMessage: String?,
    onDismiss: () -> Unit,
    onSaveGlobalConfig: (Boolean, String, String, Boolean, Boolean) -> Unit,
    onUpdateUserStatus: (String, String) -> Unit,
    onGrantAdmin: (String, String) -> Unit,
    onRevokeAdmin: (String) -> Unit,
    onDeleteUser: (String) -> Unit = {},
    onSendPasswordReset: (String) -> Unit = {},
    onInspectUserFiles: (UserProfileDoc) -> Unit,
    onCloseInspectFiles: () -> Unit,
    onCreateAnnouncement: (String, String, String) -> Unit,
    onToggleAnnouncementActive: (AnnouncementDoc) -> Unit,
    onDeleteAnnouncement: (String) -> Unit,
    onUpdateFeedback: (String, String, String) -> Unit,
    onExportReport: (ReportExportFormat, Boolean) -> Unit = { _, _ -> }
) {
    var selectedTab by remember { mutableStateOf(AdminTab.ANALYTICS) }
    var userPendingDelete by remember { mutableStateOf<UserProfileDoc?>(null) }
    var userBeingHelped by remember { mutableStateOf<UserProfileDoc?>(null) }
    var showExportModal by remember { mutableStateOf(false) }

    // Global Config form state
    var maintenanceMode by remember(globalConfig) { mutableStateOf(globalConfig?.maintenanceMode ?: false) }
    var maintenanceMessage by remember(globalConfig) { mutableStateOf(globalConfig?.maintenanceMessage ?: "") }
    var recommendedGeminiModel by remember(globalConfig) { mutableStateOf(globalConfig?.recommendedGeminiModel ?: "gemini-3.8-flash") }
    var githubGuideEnabled by remember(globalConfig) { mutableStateOf(globalConfig?.githubLoginGuideEnabled ?: true) }
    var emailGuideEnabled by remember(globalConfig) { mutableStateOf(globalConfig?.emailLoginGuideEnabled ?: true) }

    // Users filter
    var userSearchQuery by remember { mutableStateOf("") }
    var userFilterChip by remember { mutableStateOf("ALL") }

    // Audit Logs filter
    var auditFilterChip by remember { mutableStateOf("ALL") }

    // Announcements composer state
    var annTitle by remember { mutableStateOf("") }
    var annMessage by remember { mutableStateOf("") }
    var annSeverity by remember { mutableStateOf("INFO") }

    // Feedback filter
    var feedbackFilter by remember { mutableStateOf("ALL") }

    val dateFormatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    val analyticsSummary = remember(users, admins, feedbackTickets, announcements) {
        AdminAnalyticsEngine.computeAnalytics(
            users = users,
            admins = admins,
            feedback = feedbackTickets,
            announcements = announcements
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.93f),
            shape = RoundedCornerShape(18.dp),
            color = AdminBg,
            border = BorderStroke(1.dp, AdminCyan.copy(alpha = 0.45f))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Surface(
                    color = AdminHeaderBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(
                                        Brush.linearGradient(listOf(AdminCyan.copy(alpha = 0.25f), AdminViolet.copy(alpha = 0.25f))),
                                        RoundedCornerShape(10.dp)
                                    )
                            ) {
                                Icon(
                                    imageVector = LereonIcons.AdminPanelSettings,
                                    contentDescription = "Admin Command Center",
                                    tint = AdminCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Lereon Command Center",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isSuperAdmin) "Super-Admin Console • Full Access" else "Authorized Admin Console",
                                    fontSize = 10.sp,
                                    color = AdminCyan,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { showExportModal = true },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = Color(0xFF182442),
                                    contentColor = AdminCyan
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("admin_export_report_btn")
                            ) {
                                Icon(
                                    imageVector = LereonIcons.FileDownload,
                                    contentDescription = "Export Admin Report",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Export", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }

                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("close_admin_backend_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close Admin Backend",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }

                // Scrollable Navigation Tab Bar
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0D1528))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(AdminTab.entries) { tab ->
                        val active = selectedTab == tab
                        val countBadge = when (tab) {
                            AdminTab.USERS -> users.size.toString()
                            AdminTab.AUDIT_LOGS -> auditLogs.size.toString()
                            AdminTab.FEEDBACK -> analyticsSummary.openTickets.takeIf { it > 0 }?.toString()
                            else -> null
                        }
                        Surface(
                            color = if (active) AdminCyan else Color(0xFF182442),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (active) AdminCyan else AdminBorder
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable { selectedTab = tab }
                                .testTag("admin_tab_${tab.name.lowercase()}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = tab.label,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) Color(0xFF061020) else Color(0xFFD6E0F5)
                                )
                                if (countBadge != null) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Surface(
                                        color = if (active) Color(0xFF061020).copy(alpha = 0.18f) else AdminCyan.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = countBadge,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (active) Color(0xFF061020) else AdminCyan,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (!adminStatusMessage.isNullOrBlank()) {
                    Surface(
                        color = AdminCyan.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, AdminCyan.copy(alpha = 0.3f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = adminStatusMessage,
                            fontSize = 11.sp,
                            color = AdminCyan,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                // Content area
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(14.dp)
                ) {
                    when (selectedTab) {
                        AdminTab.ANALYTICS -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Row 1: DAU / WAU / MAU
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    AdminStatCard(
                                        label = "DAU (24h)",
                                        value = "${analyticsSummary.dau}",
                                        sub = "Active today",
                                        accent = AdminCyan,
                                        modifier = Modifier.weight(1f)
                                    )
                                    AdminStatCard(
                                        label = "WAU (7d)",
                                        value = "${analyticsSummary.wau}",
                                        sub = "Weekly devs",
                                        accent = AdminViolet,
                                        modifier = Modifier.weight(1f)
                                    )
                                    AdminStatCard(
                                        label = "MAU (30d)",
                                        value = "${analyticsSummary.mau}",
                                        sub = "Monthly active",
                                        accent = AdminEmerald,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                // Row 2: Stickiness / Cloud Files / Open Tickets
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    AdminStatCard(
                                        label = "Stickiness",
                                        value = "${String.format(Locale.US, "%.0f", analyticsSummary.stickinessPercent)}%",
                                        sub = "DAU / MAU ratio",
                                        accent = AdminCyan,
                                        modifier = Modifier.weight(1f)
                                    )
                                    AdminStatCard(
                                        label = "Cloud Files",
                                        value = "${analyticsSummary.totalCloudFiles}",
                                        sub = "${analyticsSummary.totalUsers} accounts",
                                        accent = AdminViolet,
                                        modifier = Modifier.weight(1f)
                                    )
                                    AdminStatCard(
                                        label = "Open Tickets",
                                        value = "${analyticsSummary.openTickets}",
                                        sub = "${analyticsSummary.activeAnnouncements} live alerts",
                                        accent = if (analyticsSummary.openTickets > 0) AdminAmber else AdminEmerald,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                // 7-Day Active Trend Chart
                                SevenDayActivityBarChartCard(
                                    points = analyticsSummary.dailyTrend7d,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                // Auth Provider Breakdown Donut Chart
                                AuthProviderBreakdownCard(
                                    metrics = analyticsSummary.providerBreakdown,
                                    totalUsers = analyticsSummary.totalUsers,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                // Account Health & Role Split
                                AccountHealthSplitCard(
                                    activeUsers = analyticsSummary.activeUsers,
                                    suspendedUsers = analyticsSummary.suspendedUsers,
                                    adminCount = analyticsSummary.adminCount,
                                    developerCount = analyticsSummary.developerCount,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                // Global Remote IDE Controls
                                Surface(
                                    color = AdminCardBg,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, AdminBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "Global Remote IDE Controls",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = Color.White
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Maintenance Banner Mode", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                Text("Display urgent notice across all active Lereon Studio sessions", fontSize = 11.sp, color = Color(0xFF94A3B8))
                                            }
                                            Switch(
                                                checked = maintenanceMode,
                                                onCheckedChange = { maintenanceMode = it },
                                                modifier = Modifier.testTag("admin_maintenance_switch")
                                            )
                                        }

                                        OutlinedTextField(
                                            value = maintenanceMessage,
                                            onValueChange = { maintenanceMessage = it },
                                            label = { Text("Maintenance Banner Message") },
                                            placeholder = { Text("Scheduled maintenance at 02:00 UTC...") },
                                            modifier = Modifier.fillMaxWidth()
                                        )

                                        OutlinedTextField(
                                            value = recommendedGeminiModel,
                                            onValueChange = { recommendedGeminiModel = it },
                                            label = { Text("Default Recommended Gemini Model") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Show GitHub Login Guide", color = Color(0xFFD6E0F5), fontSize = 12.sp)
                                            Switch(checked = githubGuideEnabled, onCheckedChange = { githubGuideEnabled = it })
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Show Email & Password Reset Guide", color = Color(0xFFD6E0F5), fontSize = 12.sp)
                                            Switch(checked = emailGuideEnabled, onCheckedChange = { emailGuideEnabled = it })
                                        }

                                        Button(
                                            onClick = {
                                                onSaveGlobalConfig(
                                                    maintenanceMode,
                                                    maintenanceMessage,
                                                    recommendedGeminiModel,
                                                    githubGuideEnabled,
                                                    emailGuideEnabled
                                                )
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("admin_save_config_btn")
                                        ) {
                                            Icon(LereonIcons.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Save Global Configuration")
                                        }
                                    }
                                }
                            }
                        }

                        AdminTab.USERS -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                OutlinedTextField(
                                    value = userSearchQuery,
                                    onValueChange = { userSearchQuery = it },
                                    placeholder = { Text("Search users by email, name, or @github...") },
                                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("admin_user_search")
                                )
                                Spacer(modifier = Modifier.height(8.dp))

                                val userFilters = listOf("ALL", "ACTIVE", "SUSPENDED", "ADMINS", "GOOGLE", "GITHUB", "EMAIL")
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    userFilters.forEach { chip ->
                                        FilterChip(
                                            selected = userFilterChip == chip,
                                            onClick = { userFilterChip = chip },
                                            label = { Text(chip, fontSize = 10.sp) },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("admin_user_filter_${chip.lowercase()}")
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))

                                val adminUids = remember(admins) { admins.map { it.uid }.toSet() }
                                val filtered = remember(users, admins, userSearchQuery, userFilterChip) {
                                    users.filter { u ->
                                        val isListedAdmin = u.role == "admin" || adminUids.contains(u.uid)
                                        val matchesFilter = when (userFilterChip) {
                                            "ACTIVE" -> u.status != "suspended"
                                            "SUSPENDED" -> u.status == "suspended"
                                            "ADMINS" -> isListedAdmin
                                            "GOOGLE" -> u.authProvider.equals("google", ignoreCase = true)
                                            "GITHUB" -> u.authProvider.equals("github", ignoreCase = true)
                                            "EMAIL" -> u.authProvider.equals("email", ignoreCase = true)
                                            else -> true
                                        }
                                        val matchesQuery = userSearchQuery.isBlank() ||
                                            u.displayName.contains(userSearchQuery, true) ||
                                            u.email.contains(userSearchQuery, true) ||
                                            u.githubUsername.contains(userSearchQuery, true)
                                        matchesFilter && matchesQuery
                                    }
                                }

                                if (filtered.isEmpty()) {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "No developer accounts match the current filter.",
                                            color = Color(0xFF94A3B8),
                                            fontSize = 12.sp
                                        )
                                    }
                                } else {
                                    LazyColumn(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        items(filtered, key = { it.uid }) { user ->
                                            val isListedAdmin = user.role == "admin" || adminUids.contains(user.uid)
                                            val isSuspended = user.status == "suspended"
                                            Surface(
                                                color = AdminCardBg,
                                                shape = RoundedCornerShape(12.dp),
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (isSuspended) AdminRed.copy(alpha = 0.5f) else AdminBorder
                                                ),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(12.dp)) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = user.displayName.ifBlank { "Developer" },
                                                                fontWeight = FontWeight.Bold,
                                                                color = Color.White,
                                                                fontSize = 13.sp
                                                            )
                                                            Text(
                                                                text = user.email.ifBlank { user.uid },
                                                                fontSize = 11.sp,
                                                                color = AdminCyan
                                                            )
                                                        }
                                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                            if (isSuspended) {
                                                                Surface(
                                                                    color = Color(0xFF45141B),
                                                                    shape = RoundedCornerShape(6.dp)
                                                                ) {
                                                                    Text(
                                                                        text = "SUSPENDED",
                                                                        fontSize = 9.sp,
                                                                        fontWeight = FontWeight.Bold,
                                                                        color = AdminRed,
                                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                    )
                                                                }
                                                            }
                                                            Surface(
                                                                color = if (isListedAdmin) Color(0xFF4A148C) else Color(0xFF1E293B),
                                                                shape = RoundedCornerShape(6.dp)
                                                            ) {
                                                                Text(
                                                                    text = if (isListedAdmin) "ADMIN" else "DEV",
                                                                    fontSize = 10.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = Color.White,
                                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                        }
                                                    }

                                                    Spacer(modifier = Modifier.height(6.dp))

                                                    Text(
                                                        text = buildString {
                                                            append("Auth: ${user.authProvider.uppercase()}")
                                                            if (user.githubUsername.isNotBlank()) append(" • GitHub: @${user.githubUsername}")
                                                            append(" • Files: ${user.fileCount}")
                                                            user.lastLoginAt?.toDate()?.let {
                                                                append(" • Seen: ${dateFormatter.format(it)}")
                                                            }
                                                        },
                                                        fontSize = 10.sp,
                                                        color = Color(0xFFA8B8D8)
                                                    )

                                                    Spacer(modifier = Modifier.height(8.dp))

                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        OutlinedButton(
                                                            onClick = { onInspectUserFiles(user) },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                                        ) {
                                                            Text("Files", fontSize = 11.sp)
                                                        }

                                                        OutlinedButton(
                                                            onClick = { userBeingHelped = user },
                                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AdminCyan),
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .heightIn(min = 48.dp)
                                                                .testTag("admin_help_user_${user.uid}")
                                                        ) {
                                                            Text("Help", fontSize = 11.sp)
                                                        }

                                                        if (user.uid != currentUid) {
                                                            OutlinedButton(
                                                                onClick = {
                                                                    val nextStatus = if (isSuspended) "active" else "suspended"
                                                                    onUpdateUserStatus(user.uid, nextStatus)
                                                                },
                                                                colors = ButtonDefaults.outlinedButtonColors(
                                                                    contentColor = if (isSuspended) AdminEmerald else AdminAmber
                                                                ),
                                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                                modifier = Modifier
                                                                    .weight(1f)
                                                                    .heightIn(min = 48.dp)
                                                                    .testTag("admin_suspend_user_${user.uid}")
                                                            ) {
                                                                Text(if (isSuspended) "Activate" else "Suspend", fontSize = 11.sp)
                                                            }
                                                        }
                                                    }

                                                    if (user.uid != currentUid) {
                                                        Spacer(modifier = Modifier.height(6.dp))
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                        ) {
                                                            if (isSuperAdmin) {
                                                                OutlinedButton(
                                                                    onClick = {
                                                                        if (isListedAdmin) onRevokeAdmin(user.uid)
                                                                        else onGrantAdmin(user.uid, user.email)
                                                                    },
                                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                                    modifier = Modifier
                                                                        .weight(1f)
                                                                        .heightIn(min = 48.dp)
                                                                        .testTag("admin_toggle_role_${user.uid}")
                                                                ) {
                                                                    Text(if (isListedAdmin) "Remove Admin" else "Make Admin", fontSize = 11.sp)
                                                                }
                                                            }

                                                            OutlinedButton(
                                                                onClick = { userPendingDelete = user },
                                                                colors = ButtonDefaults.outlinedButtonColors(contentColor = AdminRed),
                                                                border = BorderStroke(1.dp, AdminRed.copy(alpha = 0.5f)),
                                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                                modifier = Modifier
                                                                    .weight(1f)
                                                                    .heightIn(min = 48.dp)
                                                                    .testTag("admin_delete_user_${user.uid}")
                                                            ) {
                                                                Icon(LereonIcons.DeleteForever, contentDescription = null, modifier = Modifier.size(14.dp))
                                                                Spacer(modifier = Modifier.width(4.dp))
                                                                Text("Delete User", fontSize = 11.sp)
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

                        AdminTab.AUDIT_LOGS -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                val categories = listOf(
                                    "ALL",
                                    "STATUS_CHANGE",
                                    "ROLE_CHANGE",
                                    "CONFIG_UPDATE",
                                    "USER_DELETE",
                                    "ANNOUNCEMENT",
                                    "TICKET_UPDATE",
                                    "REPORT_EXPORT"
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    categories.forEach { cat ->
                                        FilterChip(
                                            selected = auditFilterChip == cat,
                                            onClick = { auditFilterChip = cat },
                                            label = { Text(cat.replace('_', ' '), fontSize = 10.sp) },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("admin_audit_filter_${cat.lowercase()}")
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))

                                val visibleLogs = remember(auditLogs, auditFilterChip) {
                                    if (auditFilterChip == "ALL") auditLogs
                                    else auditLogs.filter { it.actionType.equals(auditFilterChip, ignoreCase = true) }
                                }

                                if (visibleLogs.isEmpty()) {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(
                                                imageVector = LereonIcons.History,
                                                contentDescription = null,
                                                tint = AdminCyan,
                                                modifier = Modifier.size(32.dp)
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(
                                                text = "No immutable audit log entries for '$auditFilterChip'.",
                                                color = Color(0xFF94A3B8),
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                } else {
                                    LazyColumn(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        items(visibleLogs, key = { it.id.ifBlank { "${it.actorUid}_${it.actionType}_${it.targetUid}_${it.details.hashCode()}" } }) { log ->
                                            val badgeColor = when (log.actionType) {
                                                "USER_DELETE" -> AdminRed
                                                "STATUS_CHANGE" -> AdminAmber
                                                "ROLE_CHANGE" -> AdminViolet
                                                "REPORT_EXPORT" -> AdminEmerald
                                                else -> AdminCyan
                                            }
                                            Surface(
                                                color = AdminCardBg,
                                                shape = RoundedCornerShape(12.dp),
                                                border = BorderStroke(1.dp, AdminBorder),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(12.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Surface(
                                                            color = badgeColor.copy(alpha = 0.16f),
                                                            shape = RoundedCornerShape(6.dp)
                                                        ) {
                                                            Text(
                                                                text = log.actionType,
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = badgeColor,
                                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                        val whenStr = log.createdAt?.toDate()?.let { dateFormatter.format(it) } ?: "Just now"
                                                        Text(
                                                            text = whenStr,
                                                            fontSize = 10.sp,
                                                            color = Color(0xFF94A3B8),
                                                            fontFamily = FontFamily.Monospace
                                                        )
                                                    }
                                                    Text(
                                                        text = log.details.ifBlank { log.actionType },
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = Color.White
                                                    )
                                                    Text(
                                                        text = "By ${log.actorEmail.ifBlank { log.actorUid }}${if (log.targetLabel.isNotBlank()) " -> ${log.targetLabel}" else ""}",
                                                        fontSize = 10.sp,
                                                        color = Color(0xFFA8B8D8)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        AdminTab.ANNOUNCEMENTS -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Surface(
                                    color = AdminCardBg,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, AdminBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text("Publish Broadcast Announcement", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                                        OutlinedTextField(
                                            value = annTitle,
                                            onValueChange = { annTitle = it },
                                            label = { Text("Headline") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth().testTag("admin_ann_title_input")
                                        )
                                        OutlinedTextField(
                                            value = annMessage,
                                            onValueChange = { annMessage = it },
                                            label = { Text("Message") },
                                            maxLines = 3,
                                            modifier = Modifier.fillMaxWidth().testTag("admin_ann_msg_input")
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            listOf("INFO", "WARNING", "MAINTENANCE").forEach { sev ->
                                                FilterChip(
                                                    selected = annSeverity == sev,
                                                    onClick = { annSeverity = sev },
                                                    label = { Text(sev, fontSize = 10.sp) },
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                )
                                            }
                                        }
                                        Button(
                                            onClick = {
                                                if (annTitle.isNotBlank() && annMessage.isNotBlank()) {
                                                    onCreateAnnouncement(annTitle, annMessage, annSeverity)
                                                    annTitle = ""
                                                    annMessage = ""
                                                }
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("admin_publish_ann_btn")
                                        ) {
                                            Text("Publish Announcement")
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    items(announcements, key = { it.id }) { ann ->
                                        Surface(
                                            color = AdminCardBg,
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, AdminBorder),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(12.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "[${ann.severity}] ${ann.title}",
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White,
                                                        fontSize = 13.sp,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Switch(
                                                        checked = ann.active,
                                                        onCheckedChange = { onToggleAnnouncementActive(ann) }
                                                    )
                                                    IconButton(
                                                        onClick = { onDeleteAnnouncement(ann.id) },
                                                        modifier = Modifier.minimumInteractiveComponentSize()
                                                    ) {
                                                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = AdminRed)
                                                    }
                                                }
                                                Text(ann.message, fontSize = 12.sp, color = Color(0xFFC4D0E8))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        AdminTab.FEEDBACK -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf("ALL", "OPEN", "IN_PROGRESS", "RESOLVED").forEach { status ->
                                        FilterChip(
                                            selected = feedbackFilter == status,
                                            onClick = { feedbackFilter = status },
                                            label = { Text(status, fontSize = 10.sp) },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))

                                val visibleTickets = remember(feedbackTickets, feedbackFilter) {
                                    if (feedbackFilter == "ALL") feedbackTickets
                                    else feedbackTickets.filter { it.status == feedbackFilter }
                                }

                                if (visibleTickets.isEmpty()) {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text("No support tickets matching '$feedbackFilter'.", color = Color(0xFF94A3B8))
                                    }
                                } else {
                                    LazyColumn(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        items(visibleTickets, key = { it.id }) { ticket ->
                                            var replyText by remember(ticket.id, ticket.adminReply) {
                                                mutableStateOf(ticket.adminReply)
                                            }
                                            var nextStatus by remember(ticket.id, ticket.status) {
                                                mutableStateOf(ticket.status)
                                            }
                                            Surface(
                                                color = AdminCardBg,
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(1.dp, AdminBorder),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(12.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Text(
                                                            text = "${ticket.userName.ifBlank { "Dev" }} (${ticket.userEmail})",
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 12.sp,
                                                            color = Color.White,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        Text(
                                                            text = "${ticket.category} • ${ticket.status}",
                                                            fontSize = 10.sp,
                                                            color = AdminCyan,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                    Text(ticket.message, fontSize = 12.sp, color = Color(0xFFD0DCF4))

                                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        listOf("OPEN", "IN_PROGRESS", "RESOLVED").forEach { st ->
                                                            FilterChip(
                                                                selected = nextStatus == st,
                                                                onClick = { nextStatus = st },
                                                                label = { Text(st, fontSize = 10.sp) },
                                                                modifier = Modifier.heightIn(min = 48.dp)
                                                            )
                                                        }
                                                    }

                                                    OutlinedTextField(
                                                        value = replyText,
                                                        onValueChange = { replyText = it },
                                                        label = { Text("Official Admin Reply") },
                                                        maxLines = 2,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )

                                                    Button(
                                                        onClick = { onUpdateFeedback(ticket.id, nextStatus, replyText) },
                                                        modifier = Modifier
                                                            .align(Alignment.End)
                                                            .heightIn(min = 48.dp)
                                                    ) {
                                                        Text("Save Ticket Update", fontSize = 11.sp)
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
        }
    }

    if (showExportModal) {
        AlertDialog(
            onDismissRequest = { showExportModal = false },
            containerColor = AdminHeaderBg,
            title = {
                Column {
                    Text(
                        text = "Export Admin Report",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    Text(
                        text = "Download analytics, user telemetry & audit history",
                        fontSize = 11.sp,
                        color = AdminCyan
                    )
                }
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    ReportExportFormat.entries.forEach { fmt ->
                        Surface(
                            color = AdminCardBg,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, AdminBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = fmt.label,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Surface(
                                        color = AdminCyan.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = ".${fmt.extension.uppercase()}",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = AdminCyan,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = fmt.description,
                                    fontSize = 11.sp,
                                    color = Color(0xFF94A3B8)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            showExportModal = false
                                            onExportReport(fmt, false)
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("export_save_device_${fmt.name.lowercase()}")
                                    ) {
                                        Icon(LereonIcons.FileDownload, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Save to Device", fontSize = 11.sp)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            showExportModal = false
                                            onExportReport(fmt, true)
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("export_share_${fmt.name.lowercase()}")
                                    ) {
                                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Share", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showExportModal = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = Color.LightGray)
                }
            }
        )
    }

    if (inspectedUser != null) {
        AlertDialog(
            onDismissRequest = onCloseInspectFiles,
            containerColor = AdminHeaderBg,
            title = {
                Text(
                    text = "Cloud Files: ${inspectedUser.displayName.ifBlank { inspectedUser.email }}",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Box(modifier = Modifier.heightIn(min = 120.dp, max = 360.dp)) {
                    if (isLoadingUserFiles) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else if (inspectedUserFiles.isEmpty()) {
                        Text("No cloud-synced files found for this user yet.", color = Color.Gray, fontSize = 12.sp)
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(inspectedUserFiles, key = { it.id.ifBlank { it.path } }) { file ->
                                Surface(
                                    color = AdminCardAltBg,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = file.path,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = AdminCyan,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = "${file.size} B • ${file.gitStatus}",
                                                fontSize = 10.sp,
                                                color = Color(0xFF94A3B8)
                                            )
                                        }
                                        if (file.content.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = file.content.take(180),
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.sp,
                                                color = Color(0xFFB8C6E4),
                                                maxLines = 3,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = onCloseInspectFiles,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Close")
                }
            }
        )
    }

    userPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { userPendingDelete = null },
            containerColor = AdminHeaderBg,
            title = {
                Text("Delete User Account?", color = Color.White, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    text = "This permanently removes ${target.displayName.ifBlank { target.email }} (${target.email}) along with their Firestore profile and cloud-synced files.",
                    fontSize = 12.sp,
                    color = Color(0xFFD0DCE4)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        userPendingDelete = null
                        onDeleteUser(target.uid)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_admin_delete_user_btn")
                ) {
                    Text("Delete Permanently", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { userPendingDelete = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = Color.LightGray)
                }
            }
        )
    }

    userBeingHelped?.let { target ->
        val userTickets = remember(feedbackTickets, target.uid) {
            feedbackTickets.filter { it.userId == target.uid }
        }
        AlertDialog(
            onDismissRequest = { userBeingHelped = null },
            containerColor = AdminHeaderBg,
            title = {
                Column {
                    Text(
                        text = "Help User: ${target.displayName.ifBlank { "Developer" }}",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = target.email.ifBlank { target.uid },
                        fontSize = 11.sp,
                        color = AdminCyan
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(min = 120.dp, max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (target.email.isNotBlank()) {
                            OutlinedButton(
                                onClick = { onSendPasswordReset(target.email) },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text("Send Reset Email", fontSize = 10.sp)
                            }
                        }
                        if (target.status == "suspended") {
                            Button(
                                onClick = { onUpdateUserStatus(target.uid, "active") },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text("Restore Access", fontSize = 10.sp)
                            }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    userBeingHelped = null
                                    onInspectUserFiles(target)
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text("Inspect Workspace", fontSize = 10.sp)
                            }
                        }
                    }

                    Text(
                        text = "Support Tickets (${userTickets.size})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = Color.White
                    )

                    if (userTickets.isEmpty()) {
                        Text(
                            text = "This user has not submitted any support tickets yet. Use 'Send Reset Email' above or switch to Broadcast to publish guidance.",
                            fontSize = 11.sp,
                            color = Color(0xFF94A3B8)
                        )
                    } else {
                        userTickets.forEach { ticket ->
                            var draftReply by remember(ticket.id, ticket.adminReply) {
                                mutableStateOf(ticket.adminReply)
                            }
                            Surface(
                                color = AdminCardAltBg,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "${ticket.category} • ${ticket.status}",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = AdminCyan
                                    )
                                    Text(ticket.message, fontSize = 11.sp, color = Color.White)
                                    OutlinedTextField(
                                        value = draftReply,
                                        onValueChange = { draftReply = it },
                                        label = { Text("Reply to user") },
                                        maxLines = 2,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedButton(
                                            onClick = { onUpdateFeedback(ticket.id, "IN_PROGRESS", draftReply) },
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                        ) {
                                            Text("Mark In Progress", fontSize = 10.sp)
                                        }
                                        Button(
                                            onClick = { onUpdateFeedback(ticket.id, "RESOLVED", draftReply) },
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                        ) {
                                            Text("Resolve & Reply", fontSize = 10.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { userBeingHelped = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Done")
                }
            }
        )
    }
}

@Composable
private fun SevenDayActivityBarChartCard(
    points: List<DailyActivePoint>,
    modifier: Modifier = Modifier
) {
    val maxVal = remember(points) { (points.maxOfOrNull { it.activeCount } ?: 1).coerceAtLeast(1) }
    Surface(
        color = AdminCardBg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, AdminBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "7-Day Active Users Trend",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = Color.White
                    )
                    Text(
                        text = "Daily authenticated logins over the past week",
                        fontSize = 10.sp,
                        color = Color(0xFF94A3B8)
                    )
                }
                Text(
                    text = "Peak: $maxVal",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = AdminCyan
                )
            }

            // Values row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                points.forEach { pt ->
                    Text(
                        text = pt.activeCount.toString(),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = if (pt.activeCount > 0) AdminCyan else Color(0xFF64748B),
                        modifier = Modifier.weight(1f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
            ) {
                val count = points.size.coerceAtLeast(1)
                val slotWidth = size.width / count
                val barWidth = (slotWidth * 0.48f).coerceAtLeast(12f)
                val baselineY = size.height - 4f

                // Grid lines
                listOf(0.25f, 0.5f, 0.75f).forEach { frac ->
                    val y = baselineY * frac
                    drawLine(
                        color = AdminBorder.copy(alpha = 0.5f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.5f
                    )
                }
                drawLine(
                    color = AdminBorder,
                    start = Offset(0f, baselineY),
                    end = Offset(size.width, baselineY),
                    strokeWidth = 2f
                )

                points.forEachIndexed { idx, pt ->
                    val ratio = (pt.activeCount.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                    val barHeight = (ratio * (baselineY - 8f)).coerceAtLeast(if (pt.activeCount > 0) 10f else 4f)
                    val left = idx * slotWidth + (slotWidth - barWidth) / 2f
                    val top = baselineY - barHeight
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = if (pt.activeCount > 0) {
                                listOf(AdminCyan, AdminViolet)
                            } else {
                                listOf(AdminBorder.copy(alpha = 0.7f), AdminBorder.copy(alpha = 0.35f))
                            }
                        ),
                        topLeft = Offset(left, top),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                points.forEach { pt ->
                    Text(
                        text = pt.label,
                        fontSize = 10.sp,
                        color = Color(0xFFA8B8D8),
                        modifier = Modifier.weight(1f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun AuthProviderBreakdownCard(
    metrics: List<AuthProviderMetric>,
    totalUsers: Int,
    modifier: Modifier = Modifier
) {
    val palette = listOf(AdminCyan, AdminViolet, AdminEmerald)
    Surface(
        color = AdminCardBg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, AdminBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Authentication Provider Breakdown",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = Color.White
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(116.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                        val strokePx = 16.dp.toPx()
                        val total = metrics.sumOf { it.count }
                        if (total <= 0) {
                            drawArc(
                                color = AdminBorder,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round)
                            )
                        } else {
                            var startAngle = -90f
                            metrics.forEachIndexed { idx, item ->
                                if (item.count > 0) {
                                    val sweep = (item.count.toFloat() / total.toFloat()) * 360f
                                    drawArc(
                                        color = palette[idx % palette.size],
                                        startAngle = startAngle,
                                        sweepAngle = (sweep - 3f).coerceAtLeast(2f),
                                        useCenter = false,
                                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                                    )
                                    startAngle += sweep
                                }
                            }
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = totalUsers.toString(),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "USERS",
                            fontSize = 9.sp,
                            color = Color(0xFF94A3B8)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    metrics.forEachIndexed { idx, item ->
                        val dotColor = palette[idx % palette.size]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .background(dotColor, CircleShape)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = item.displayLabel,
                                    fontSize = 12.sp,
                                    color = Color(0xFFE2E8F0)
                                )
                            }
                            Text(
                                text = "${item.count} (${String.format(Locale.US, "%.0f", item.percentage)}%)",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = dotColor
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountHealthSplitCard(
    activeUsers: Int,
    suspendedUsers: Int,
    adminCount: Int,
    developerCount: Int,
    modifier: Modifier = Modifier
) {
    val total = (activeUsers + suspendedUsers).coerceAtLeast(1)
    val totalRoles = (adminCount + developerCount).coerceAtLeast(1)
    Surface(
        color = AdminCardBg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, AdminBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Account Health & Role Split",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = Color.White
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Active vs Suspended", fontSize = 11.sp, color = Color(0xFFA8B8D8))
                    Text("$activeUsers active / $suspendedUsers suspended", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = AdminEmerald)
                }
                LinearProgressIndicator(
                    progress = { (activeUsers.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                    color = AdminEmerald,
                    trackColor = AdminRed.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth().height(6.dp)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Developers vs Admins", fontSize = 11.sp, color = Color(0xFFA8B8D8))
                    Text("$developerCount devs / $adminCount admins", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = AdminViolet)
                }
                LinearProgressIndicator(
                    progress = { (developerCount.toFloat() / totalRoles.toFloat()).coerceIn(0f, 1f) },
                    color = AdminCyan,
                    trackColor = AdminViolet.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth().height(6.dp)
                )
            }
        }
    }
}

@Composable
private fun AdminStatCard(
    label: String,
    value: String,
    sub: String,
    accent: Color = AdminCyan,
    modifier: Modifier = Modifier
) {
    Surface(
        color = AdminCardBg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, AdminBorder),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label, fontSize = 10.sp, color = Color(0xFF94A3B8), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = accent)
            Text(sub, fontSize = 10.sp, color = Color(0xFFC0CCE4), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

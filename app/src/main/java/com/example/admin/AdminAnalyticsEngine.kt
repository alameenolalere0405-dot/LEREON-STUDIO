package com.example.admin

import com.example.data.remote.AdminAuditLogDoc
import com.example.data.remote.AdminMemberDoc
import com.example.data.remote.AnnouncementDoc
import com.example.data.remote.FeedbackDoc
import com.example.data.remote.UserProfileDoc
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class ReportExportFormat(
    val label: String,
    val extension: String,
    val mimeType: String,
    val description: String
) {
    CSV(
        label = "CSV Telemetry Table",
        extension = "csv",
        mimeType = "text/csv",
        description = "Spreadsheet-ready user directory, activity metrics, and login metadata"
    ),
    JSON(
        label = "JSON Full Snapshot",
        extension = "json",
        mimeType = "application/json",
        description = "Structured analytics, provider distribution, users, tickets, and audit logs"
    ),
    SUMMARY_REPORT(
        label = "Executive Summary Report",
        extension = "md",
        mimeType = "text/markdown",
        description = "Formatted briefing covering DAU/WAU/MAU, stickiness, health, and audit trail"
    )
}

data class DailyActivePoint(
    val label: String,
    val dayStartMs: Long,
    val activeCount: Int
)

data class AuthProviderMetric(
    val provider: String,
    val displayLabel: String,
    val count: Int,
    val percentage: Float
)

data class AdminAnalyticsSummary(
    val totalUsers: Int,
    val activeUsers: Int,
    val suspendedUsers: Int,
    val adminCount: Int,
    val developerCount: Int,
    val totalCloudFiles: Long,
    val openTickets: Int,
    val inProgressTickets: Int,
    val resolvedTickets: Int,
    val activeAnnouncements: Int,
    val dau: Int,
    val wau: Int,
    val mau: Int,
    val stickinessPercent: Float,
    val dailyTrend7d: List<DailyActivePoint>,
    val providerBreakdown: List<AuthProviderMetric>
)

object AdminAnalyticsEngine {

    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private const val WEEK_MS = 7L * DAY_MS
    private const val MONTH_MS = 30L * DAY_MS

    fun userActivityEpochMs(user: UserProfileDoc): Long {
        val ts = user.lastLoginAt ?: user.lastLogin ?: user.updatedAt ?: return 0L
        return ts.seconds * 1000L + ts.nanoseconds / 1_000_000L
    }

    fun computeAnalytics(
        users: List<UserProfileDoc>,
        admins: List<AdminMemberDoc>,
        feedback: List<FeedbackDoc>,
        announcements: List<AnnouncementDoc>,
        nowMs: Long = System.currentTimeMillis()
    ): AdminAnalyticsSummary {
        val adminUids = admins.map { it.uid }.toSet()
        val activeUsers = users.count { it.status != "suspended" }
        val suspendedUsers = users.count { it.status == "suspended" }
        val adminCount = users.count { it.role == "admin" || adminUids.contains(it.uid) }
        val developerCount = (users.size - adminCount).coerceAtLeast(0)
        val totalCloudFiles = users.sumOf { it.fileCount.coerceAtLeast(0L) }

        val openTickets = feedback.count { it.status == "OPEN" }
        val inProgressTickets = feedback.count { it.status == "IN_PROGRESS" }
        val resolvedTickets = feedback.count { it.status == "RESOLVED" }
        val activeAnnouncements = announcements.count { it.active }

        val activityTimes = users.mapNotNull { u ->
            val ms = userActivityEpochMs(u)
            if (ms > 0L) ms else null
        }

        val dau = activityTimes.count { it >= nowMs - DAY_MS && it <= nowMs + 60_000L }
        val wau = activityTimes.count { it >= nowMs - WEEK_MS && it <= nowMs + 60_000L }
        val mau = activityTimes.count { it >= nowMs - MONTH_MS && it <= nowMs + 60_000L }
        val stickinessPercent = if (mau > 0) ((dau * 100f) / mau).coerceIn(0f, 100f) else 0f

        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dayFormatter = SimpleDateFormat("EEE", Locale.US)
        val todayStart = cal.timeInMillis
        val dailyTrend = (6 downTo 0).map { daysAgo ->
            val start = todayStart - daysAgo * DAY_MS
            val end = start + DAY_MS
            val label = if (daysAgo == 0) "Today" else dayFormatter.format(Date(start))
            val count = activityTimes.count { it in start until end }
            DailyActivePoint(label = label, dayStartMs = start, activeCount = count)
        }

        val totalForShare = users.size.coerceAtLeast(1)
        val providerOrder = listOf(
            "google" to "Google",
            "github" to "GitHub",
            "email" to "Email"
        )
        val providerBreakdown = providerOrder.map { (key, label) ->
            val count = users.count { it.authProvider.equals(key, ignoreCase = true) }
            AuthProviderMetric(
                provider = key,
                displayLabel = label,
                count = count,
                percentage = if (users.isEmpty()) 0f else (count * 100f) / totalForShare
            )
        }

        return AdminAnalyticsSummary(
            totalUsers = users.size,
            activeUsers = activeUsers,
            suspendedUsers = suspendedUsers,
            adminCount = adminCount,
            developerCount = developerCount,
            totalCloudFiles = totalCloudFiles,
            openTickets = openTickets,
            inProgressTickets = inProgressTickets,
            resolvedTickets = resolvedTickets,
            activeAnnouncements = activeAnnouncements,
            dau = dau,
            wau = wau,
            mau = mau,
            stickinessPercent = stickinessPercent,
            dailyTrend7d = dailyTrend,
            providerBreakdown = providerBreakdown
        )
    }

    fun suggestedFileName(format: ReportExportFormat, nowMs: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date(nowMs))
        return "lereon_admin_report_$stamp.${format.extension}"
    }

    fun buildReportContent(
        format: ReportExportFormat,
        summary: AdminAnalyticsSummary,
        users: List<UserProfileDoc>,
        feedback: List<FeedbackDoc>,
        auditLogs: List<AdminAuditLogDoc>,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        return when (format) {
            ReportExportFormat.CSV -> buildCsvReport(summary, users, nowMs)
            ReportExportFormat.JSON -> buildJsonReport(summary, users, feedback, auditLogs, nowMs)
            ReportExportFormat.SUMMARY_REPORT -> buildSummaryReport(summary, users, feedback, auditLogs, nowMs)
        }
    }

    fun buildCsvReport(
        summary: AdminAnalyticsSummary,
        users: List<UserProfileDoc>,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val iso = isoFormatter()
        val sb = StringBuilder()
        sb.appendLine("# Lereon Studio Admin Telemetry Export (${iso.format(Date(nowMs))})")
        sb.appendLine("# DAU=${summary.dau},WAU=${summary.wau},MAU=${summary.mau},Stickiness=${String.format(Locale.US, "%.1f", summary.stickinessPercent)}%,TotalUsers=${summary.totalUsers},CloudFiles=${summary.totalCloudFiles}")
        sb.appendLine("uid,displayName,email,authProvider,githubUsername,role,status,fileCount,lastLoginIso")
        users.forEach { user ->
            val loginMs = userActivityEpochMs(user)
            val loginIso = if (loginMs > 0L) iso.format(Date(loginMs)) else ""
            sb.appendLine(
                listOf(
                    csvEscape(user.uid),
                    csvEscape(user.displayName),
                    csvEscape(user.email),
                    csvEscape(user.authProvider),
                    csvEscape(user.githubUsername),
                    csvEscape(user.role),
                    csvEscape(user.status),
                    user.fileCount.toString(),
                    csvEscape(loginIso)
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    fun buildJsonReport(
        summary: AdminAnalyticsSummary,
        users: List<UserProfileDoc>,
        feedback: List<FeedbackDoc>,
        auditLogs: List<AdminAuditLogDoc>,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val iso = isoFormatter()
        val root = JSONObject()
        root.put("generatedAt", iso.format(Date(nowMs)))
        root.put("metrics", JSONObject().apply {
            put("totalUsers", summary.totalUsers)
            put("activeUsers", summary.activeUsers)
            put("suspendedUsers", summary.suspendedUsers)
            put("adminCount", summary.adminCount)
            put("developerCount", summary.developerCount)
            put("totalCloudFiles", summary.totalCloudFiles)
            put("dau", summary.dau)
            put("wau", summary.wau)
            put("mau", summary.mau)
            put("stickinessPercent", String.format(Locale.US, "%.1f", summary.stickinessPercent).toDouble())
            put("openTickets", summary.openTickets)
            put("inProgressTickets", summary.inProgressTickets)
            put("resolvedTickets", summary.resolvedTickets)
            put("activeAnnouncements", summary.activeAnnouncements)
        })
        root.put("dailyTrend7d", JSONArray().apply {
            summary.dailyTrend7d.forEach { pt ->
                put(JSONObject().apply {
                    put("label", pt.label)
                    put("dateIso", iso.format(Date(pt.dayStartMs)))
                    put("activeUsers", pt.activeCount)
                })
            }
        })
        root.put("providerBreakdown", JSONArray().apply {
            summary.providerBreakdown.forEach { item ->
                put(JSONObject().apply {
                    put("provider", item.provider)
                    put("count", item.count)
                    put("percentage", String.format(Locale.US, "%.1f", item.percentage).toDouble())
                })
            }
        })
        root.put("users", JSONArray().apply {
            users.forEach { user ->
                val loginMs = userActivityEpochMs(user)
                put(JSONObject().apply {
                    put("uid", user.uid)
                    put("displayName", user.displayName)
                    put("email", user.email)
                    put("authProvider", user.authProvider)
                    put("githubUsername", user.githubUsername)
                    put("role", user.role)
                    put("status", user.status)
                    put("fileCount", user.fileCount)
                    put("lastLoginIso", if (loginMs > 0L) iso.format(Date(loginMs)) else "")
                })
            }
        })
        root.put("recentTickets", JSONArray().apply {
            feedback.take(50).forEach { ticket ->
                put(JSONObject().apply {
                    put("id", ticket.id)
                    put("userEmail", ticket.userEmail)
                    put("category", ticket.category)
                    put("status", ticket.status)
                    put("message", ticket.message)
                    put("adminReply", ticket.adminReply)
                })
            }
        })
        root.put("recentAuditLogs", JSONArray().apply {
            auditLogs.take(50).forEach { log ->
                put(JSONObject().apply {
                    put("id", log.id)
                    put("actorEmail", log.actorEmail)
                    put("actionType", log.actionType)
                    put("targetLabel", log.targetLabel)
                    put("details", log.details)
                    val tsMs = (log.createdAt?.seconds ?: 0L) * 1000L
                    put("createdAtIso", if (tsMs > 0L) iso.format(Date(tsMs)) else "")
                })
            }
        })
        return root.toString(2)
    }

    fun buildSummaryReport(
        summary: AdminAnalyticsSummary,
        users: List<UserProfileDoc>,
        feedback: List<FeedbackDoc>,
        auditLogs: List<AdminAuditLogDoc>,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val iso = isoFormatter()
        val sb = StringBuilder()
        sb.appendLine("# Lereon Studio — Admin Executive Report")
        sb.appendLine("Generated: ${iso.format(Date(nowMs))}")
        sb.appendLine()
        sb.appendLine("## 1. Active User Telemetry")
        sb.appendLine("- **Daily Active Users (DAU - 24h)**: ${summary.dau}")
        sb.appendLine("- **Weekly Active Users (WAU - 7d)**: ${summary.wau}")
        sb.appendLine("- **Monthly Active Users (MAU - 30d)**: ${summary.mau}")
        sb.appendLine("- **Stickiness (DAU / MAU)**: ${String.format(Locale.US, "%.1f", summary.stickinessPercent)}%")
        sb.appendLine()
        sb.appendLine("## 2. Workspace & Account Health")
        sb.appendLine("- **Total Registered Users**: ${summary.totalUsers} (${summary.activeUsers} active, ${summary.suspendedUsers} suspended)")
        sb.appendLine("- **Roles**: ${summary.adminCount} admins, ${summary.developerCount} developers")
        sb.appendLine("- **Synced Cloud Files**: ${summary.totalCloudFiles}")
        sb.appendLine("- **Support Tickets**: ${summary.openTickets} open, ${summary.inProgressTickets} in progress, ${summary.resolvedTickets} resolved")
        sb.appendLine("- **Active Announcements**: ${summary.activeAnnouncements}")
        sb.appendLine()
        sb.appendLine("## 3. Authentication Provider Breakdown")
        summary.providerBreakdown.forEach { item ->
            sb.appendLine("- **${item.displayLabel}**: ${item.count} (${String.format(Locale.US, "%.1f", item.percentage)}%)")
        }
        sb.appendLine()
        sb.appendLine("## 4. 7-Day Activity Trend")
        summary.dailyTrend7d.forEach { pt ->
            sb.appendLine("- ${pt.label}: ${pt.activeCount} user(s)")
        }
        sb.appendLine()
        sb.appendLine("## 5. Recent Admin Audit Logs (${auditLogs.size})")
        if (auditLogs.isEmpty()) {
            sb.appendLine("- No audit log entries recorded yet.")
        } else {
            auditLogs.take(15).forEach { log ->
                val tsMs = (log.createdAt?.seconds ?: 0L) * 1000L
                val whenStr = if (tsMs > 0L) iso.format(Date(tsMs)) else "pending"
                sb.appendLine("- [$whenStr] `${log.actionType}` by ${log.actorEmail.ifBlank { log.actorUid }} -> ${log.targetLabel}: ${log.details}")
            }
        }
        if (feedback.any { it.status != "RESOLVED" }) {
            sb.appendLine()
            sb.appendLine("## 6. Open Support Queue")
            feedback.filter { it.status != "RESOLVED" }.take(10).forEach { ticket ->
                sb.appendLine("- [${ticket.status}] (${ticket.category}) ${ticket.userEmail}: ${ticket.message}")
            }
        }
        if (users.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("## 7. Most Recently Active Developers")
            users.sortedByDescending { userActivityEpochMs(it) }.take(10).forEach { u ->
                val ms = userActivityEpochMs(u)
                val seen = if (ms > 0L) iso.format(Date(ms)) else "unknown"
                sb.appendLine("- ${u.displayName.ifBlank { "Developer" }} (${u.email}) • ${u.authProvider} • ${u.fileCount} files • $seen")
            }
        }
        return sb.toString()
    }

    private fun csvEscape(raw: String): String {
        val escaped = raw.replace("\"", "\"\"")
        return "\"$escaped\""
    }

    private fun isoFormatter(): SimpleDateFormat {
        return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
    }
}

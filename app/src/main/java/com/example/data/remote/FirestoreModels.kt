package com.example.data.remote

import android.util.Log
import androidx.annotation.Keep
import com.example.data.local.FileEntity
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.security.MessageDigest

enum class OperationType {
    GET,
    LIST,
    CREATE,
    UPDATE,
    DELETE,
    WRITE
}

fun handleFirestoreError(
    error: Exception,
    operationType: OperationType,
    path: String?
) {
    val user = try {
        Firebase.auth.currentUser
    } catch (_: Exception) {
        null
    }
    val errInfo = "Firestore ${operationType.name} error on '${path ?: "unknown"}' " +
        "(uid=${user?.uid ?: "none"}): ${error.message}"
    Log.e("LereonFirestore", errInfo, error)
}

@Keep
@IgnoreExtraProperties
data class UserProfileDoc(
    val uid: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoURL: String = "",
    val authProvider: String = "google",
    val githubUsername: String = "",
    val role: String = "developer",
    val status: String = "active",
    val fileCount: Long = 0L,
    @ServerTimestamp
    val lastLogin: Timestamp? = null,
    @ServerTimestamp
    val lastLoginAt: Timestamp? = null,
    @ServerTimestamp
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudFileDoc(
    @DocumentId
    val id: String = "",
    val ownerId: String = "",
    val name: String = "",
    val path: String = "",
    val parentPath: String = "",
    val folder: Boolean = false,
    val starred: Boolean = false,
    val content: String = "",
    val extension: String = "",
    val size: Long = 0L,
    val gitStatus: String = "COMMITTED",
    @ServerTimestamp
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AdminMemberDoc(
    @DocumentId
    val id: String = "",
    val uid: String = "",
    val email: String = "",
    val grantedBy: String = "",
    @ServerTimestamp
    val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AnnouncementDoc(
    @DocumentId
    val id: String = "",
    val title: String = "",
    val message: String = "",
    val severity: String = "INFO",
    val authorUid: String = "",
    val active: Boolean = true,
    @ServerTimestamp
    val createdAt: Timestamp? = null,
    @ServerTimestamp
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FeedbackDoc(
    @DocumentId
    val id: String = "",
    val userId: String = "",
    val userEmail: String = "",
    val userName: String = "",
    val category: String = "BUG",
    val message: String = "",
    val status: String = "OPEN",
    val adminReply: String = "",
    @ServerTimestamp
    val createdAt: Timestamp? = null,
    @ServerTimestamp
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AdminConfigDoc(
    @DocumentId
    val id: String = "",
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = "",
    val recommendedGeminiModel: String = "gemini-3.8-flash",
    val githubLoginGuideEnabled: Boolean = true,
    val emailLoginGuideEnabled: Boolean = true,
    val updatedByUid: String = "",
    @ServerTimestamp
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AdminAuditLogDoc(
    @DocumentId
    val id: String = "",
    val actorUid: String = "",
    val actorEmail: String = "",
    val actionType: String = "CONFIG_UPDATE",
    val targetUid: String = "",
    val targetLabel: String = "",
    val details: String = "",
    @ServerTimestamp
    val createdAt: Timestamp? = null
)

object FirestoreMapper {
    fun docIdForPath(path: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(path.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun toCloudFileMap(ownerId: String, file: FileEntity): Map<String, Any> {
        val validStatus = when (file.gitStatus) {
            "UNTRACKED", "MODIFIED", "STAGED", "COMMITTED", "DELETED" -> file.gitStatus
            else -> "COMMITTED"
        }
        val safeContent = if (file.content.length > 850_000) {
            file.content.take(850_000)
        } else {
            file.content
        }
        return mapOf(
            "ownerId" to ownerId,
            "name" to file.name.take(200).ifBlank { "untitled" },
            "path" to file.path.take(500).ifBlank { file.name.take(200).ifBlank { "untitled" } },
            "parentPath" to file.parentPath.take(500),
            "folder" to file.isFolder,
            "starred" to file.isStarred,
            "content" to safeContent,
            "extension" to file.extension.take(32),
            "size" to file.size.coerceAtLeast(0L),
            "gitStatus" to validStatus,
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    fun toUserProfileCreateMap(
        uid: String,
        displayName: String,
        email: String,
        photoURL: String = "",
        authProvider: String = "google",
        githubUsername: String = "",
        role: String = "developer",
        status: String = "active",
        fileCount: Int = 0
    ): Map<String, Any> {
        val safeProvider = if (authProvider in setOf("google", "github", "email")) authProvider else "google"
        val safeRole = if (role in setOf("developer", "admin")) role else "developer"
        val safeStatus = if (status in setOf("active", "suspended")) status else "active"
        return mapOf(
            "uid" to uid,
            "displayName" to displayName.take(120),
            "email" to email.take(200),
            "photoURL" to photoURL.take(500),
            "authProvider" to safeProvider,
            "githubUsername" to githubUsername.take(80),
            "role" to safeRole,
            "status" to safeStatus,
            "fileCount" to fileCount.coerceAtLeast(0),
            "lastLogin" to FieldValue.serverTimestamp(),
            "lastLoginAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    fun toUserProfileOwnerUpdateMap(
        uid: String = "",
        displayName: String,
        email: String,
        photoURL: String = "",
        authProvider: String,
        githubUsername: String,
        fileCount: Int
    ): Map<String, Any> {
        val safeProvider = if (authProvider in setOf("google", "github", "email")) authProvider else "google"
        val base = mutableMapOf<String, Any>(
            "displayName" to displayName.take(120),
            "email" to email.take(200),
            "photoURL" to photoURL.take(500),
            "authProvider" to safeProvider,
            "githubUsername" to githubUsername.take(80),
            "fileCount" to fileCount.coerceAtLeast(0),
            "lastLogin" to FieldValue.serverTimestamp(),
            "lastLoginAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (uid.isNotBlank()) {
            base["uid"] = uid
        }
        return base
    }

    fun toAdminMemberMap(
        uid: String,
        email: String,
        grantedBy: String
    ): Map<String, Any> = mapOf(
        "uid" to uid,
        "email" to email.take(200),
        "grantedBy" to grantedBy.take(128),
        "createdAt" to FieldValue.serverTimestamp()
    )

    fun toAnnouncementCreateMap(
        title: String,
        message: String,
        severity: String,
        authorUid: String,
        active: Boolean = true
    ): Map<String, Any> {
        val safeSeverity = if (severity in setOf("INFO", "WARNING", "MAINTENANCE")) severity else "INFO"
        return mapOf(
            "title" to title.trim().take(160).ifBlank { "Announcement" },
            "message" to message.trim().take(2000).ifBlank { "Update from Lereon Studio" },
            "severity" to safeSeverity,
            "authorUid" to authorUid,
            "active" to active,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    fun toAnnouncementUpdateMap(
        title: String,
        message: String,
        severity: String,
        active: Boolean
    ): Map<String, Any> {
        val safeSeverity = if (severity in setOf("INFO", "WARNING", "MAINTENANCE")) severity else "INFO"
        return mapOf(
            "title" to title.trim().take(160).ifBlank { "Announcement" },
            "message" to message.trim().take(2000).ifBlank { "Update from Lereon Studio" },
            "severity" to safeSeverity,
            "active" to active,
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    fun toFeedbackCreateMap(
        userId: String,
        userEmail: String,
        userName: String,
        category: String,
        message: String
    ): Map<String, Any> {
        val safeCategory = if (category in setOf("BUG", "FEATURE", "AUTH", "OTHER")) category else "OTHER"
        return mapOf(
            "userId" to userId,
            "userEmail" to userEmail.take(200),
            "userName" to userName.take(120),
            "category" to safeCategory,
            "message" to message.trim().take(4000).ifBlank { "Feedback submitted" },
            "status" to "OPEN",
            "adminReply" to "",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    fun toFeedbackAdminUpdateMap(
        status: String,
        adminReply: String
    ): Map<String, Any> {
        val safeStatus = if (status in setOf("OPEN", "IN_PROGRESS", "RESOLVED")) status else "OPEN"
        return mapOf(
            "status" to safeStatus,
            "adminReply" to adminReply.trim().take(2000),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    fun toAdminConfigMap(
        maintenanceMode: Boolean,
        maintenanceMessage: String,
        recommendedGeminiModel: String,
        githubLoginGuideEnabled: Boolean,
        emailLoginGuideEnabled: Boolean,
        updatedByUid: String
    ): Map<String, Any> = mapOf(
        "maintenanceMode" to maintenanceMode,
        "maintenanceMessage" to maintenanceMessage.trim().take(500),
        "recommendedGeminiModel" to recommendedGeminiModel.trim().take(120).ifBlank { "gemini-3.8-flash" },
        "githubLoginGuideEnabled" to githubLoginGuideEnabled,
        "emailLoginGuideEnabled" to emailLoginGuideEnabled,
        "updatedByUid" to updatedByUid,
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toAdminAuditLogCreateMap(
        actorUid: String,
        actorEmail: String,
        actionType: String,
        targetUid: String = "",
        targetLabel: String = "",
        details: String = ""
    ): Map<String, Any> {
        val validTypes = setOf(
            "STATUS_CHANGE",
            "ROLE_CHANGE",
            "CONFIG_UPDATE",
            "USER_DELETE",
            "ANNOUNCEMENT",
            "TICKET_UPDATE",
            "REPORT_EXPORT"
        )
        val safeType = if (actionType in validTypes) actionType else "CONFIG_UPDATE"
        return mapOf(
            "actorUid" to actorUid.take(128),
            "actorEmail" to actorEmail.take(200),
            "actionType" to safeType,
            "targetUid" to targetUid.take(128),
            "targetLabel" to targetLabel.take(200),
            "details" to details.trim().take(1000).ifBlank { safeType },
            "createdAt" to FieldValue.serverTimestamp()
        )
    }
}

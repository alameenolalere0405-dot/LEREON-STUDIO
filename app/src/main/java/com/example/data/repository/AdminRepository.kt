package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.remote.AdminAuditLogDoc
import com.example.data.remote.AdminConfigDoc
import com.example.data.remote.AdminMemberDoc
import com.example.data.remote.AnnouncementDoc
import com.example.data.remote.CloudFileDoc
import com.example.data.remote.FeedbackDoc
import com.example.data.remote.FirestoreMapper
import com.example.data.remote.OperationType
import com.example.data.remote.UserProfileDoc
import com.example.data.remote.handleFirestoreError
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.UUID

class AdminRepository(
    context: Context,
    databaseId: String = context.getString(R.string.firestore_database_id)
) {
    companion object {
        const val SUPER_ADMIN_EMAIL = "lereontechnologies@gmail.com"
        const val GLOBAL_CONFIG_DOC_ID = "global"
    }

    private val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(databaseId)
    }

    suspend fun checkIsAdmin(uid: String, email: String?, isEmailVerified: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            if (email.equals(SUPER_ADMIN_EMAIL, ignoreCase = true) && isEmailVerified) {
                return@withContext true
            }
            try {
                db.collection("admins").document(uid).get().await().exists()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        }

    fun isSuperAdmin(email: String?, isEmailVerified: Boolean): Boolean {
        return email.equals(SUPER_ADMIN_EMAIL, ignoreCase = true) && isEmailVerified
    }

    fun observeGlobalConfig(): Flow<Result<AdminConfigDoc?>> = callbackFlow {
        val path = "admin_config/$GLOBAL_CONFIG_DOC_ID"
        val registration = db.collection("admin_config")
            .document(GLOBAL_CONFIG_DOC_ID)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.GET, path)
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                val doc = snapshot?.toObject(
                    AdminConfigDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                trySend(Result.success(doc))
            }
        awaitClose { registration.remove() }
    }.catchAsResult()

    fun observeActiveAnnouncements(): Flow<Result<List<AnnouncementDoc>>> = callbackFlow {
        val path = "announcements"
        val registration = db.collection("announcements")
            .whereEqualTo("active", true)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, path)
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                val list = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(
                        AnnouncementDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }?.sortedByDescending { it.createdAt?.seconds ?: 0L }.orEmpty()
                trySend(Result.success(list))
            }
        awaitClose { registration.remove() }
    }.catchAsResult()

    fun observeAllAnnouncements(): Flow<Result<List<AnnouncementDoc>>> = callbackFlow {
        val path = "announcements"
        val registration = db.collection("announcements")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, path)
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                val list = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(
                        AnnouncementDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }?.sortedByDescending { it.createdAt?.seconds ?: 0L }.orEmpty()
                trySend(Result.success(list))
            }
        awaitClose { registration.remove() }
    }.catchAsResult()

    fun observeMyUserProfile(uid: String): Flow<Result<UserProfileDoc?>> = callbackFlow {
        val path = "users/$uid"
        val registration = db.collection("users")
            .document(uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.GET, path)
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                val profile = snapshot?.toObject(
                    UserProfileDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                trySend(Result.success(profile))
            }
        awaitClose { registration.remove() }
    }.catchAsResult()

    fun observeAllUsers(): Flow<Result<List<UserProfileDoc>>> = callbackFlow {
        val path = "users"
        val registration = db.collection("users")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, path)
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                val users = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(
                        UserProfileDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }?.sortedByDescending { it.lastLoginAt?.seconds ?: 0L }.orEmpty()
                trySend(Result.success(users))
            }
        awaitClose { registration.remove() }
    }.catchAsResult()

    fun observeAdmins(): Flow<Result<List<AdminMemberDoc>>> = callbackFlow {
        val path = "admins"
        val registration = db.collection("admins")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, path)
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                val admins = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(
                        AdminMemberDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }.orEmpty()
                trySend(Result.success(admins))
            }
        awaitClose { registration.remove() }
    }.catchAsResult()

    fun observeMyFeedback(uid: String): Flow<Result<List<FeedbackDoc>>> = callbackFlow {
        val path = "feedback"
        val registration = db.collection("feedback")
            .whereEqualTo("userId", uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, path)
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                val items = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(
                        FeedbackDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }?.sortedByDescending { it.createdAt?.seconds ?: 0L }.orEmpty()
                trySend(Result.success(items))
            }
        awaitClose { registration.remove() }
    }.catchAsResult()

    fun observeAllFeedback(): Flow<Result<List<FeedbackDoc>>> = callbackFlow {
        val path = "feedback"
        val registration = db.collection("feedback")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, path)
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                val items = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(
                        FeedbackDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }?.sortedByDescending { it.createdAt?.seconds ?: 0L }.orEmpty()
                trySend(Result.success(items))
            }
        awaitClose { registration.remove() }
    }.catchAsResult()

    suspend fun submitFeedback(
        userId: String,
        userEmail: String,
        userName: String,
        category: String,
        message: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val docId = "fb_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val path = "feedback/$docId"
        try {
            val payload = FirestoreMapper.toFeedbackCreateMap(
                userId = userId,
                userEmail = userEmail,
                userName = userName,
                category = category,
                message = message
            )
            db.collection("feedback").document(docId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateFeedbackTicket(
        feedbackId: String,
        status: String,
        adminReply: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val path = "feedback/$feedbackId"
        try {
            val payload = FirestoreMapper.toFeedbackAdminUpdateMap(status, adminReply)
            db.collection("feedback").document(feedbackId).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun createAnnouncement(
        title: String,
        message: String,
        severity: String,
        authorUid: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val docId = "ann_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val path = "announcements/$docId"
        try {
            val payload = FirestoreMapper.toAnnouncementCreateMap(
                title = title,
                message = message,
                severity = severity,
                authorUid = authorUid,
                active = true
            )
            db.collection("announcements").document(docId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateAnnouncement(
        announcementId: String,
        title: String,
        message: String,
        severity: String,
        active: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val path = "announcements/$announcementId"
        try {
            val payload = FirestoreMapper.toAnnouncementUpdateMap(title, message, severity, active)
            db.collection("announcements").document(announcementId).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAnnouncement(announcementId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val path = "announcements/$announcementId"
        try {
            db.collection("announcements").document(announcementId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun updateGlobalConfig(
        maintenanceMode: Boolean,
        maintenanceMessage: String,
        recommendedGeminiModel: String,
        githubLoginGuideEnabled: Boolean,
        emailLoginGuideEnabled: Boolean,
        updatedByUid: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val path = "admin_config/$GLOBAL_CONFIG_DOC_ID"
        try {
            val payload = FirestoreMapper.toAdminConfigMap(
                maintenanceMode = maintenanceMode,
                maintenanceMessage = maintenanceMessage,
                recommendedGeminiModel = recommendedGeminiModel,
                githubLoginGuideEnabled = githubLoginGuideEnabled,
                emailLoginGuideEnabled = emailLoginGuideEnabled,
                updatedByUid = updatedByUid
            )
            db.collection("admin_config").document(GLOBAL_CONFIG_DOC_ID).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUserStatus(targetUid: String, status: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val path = "users/$targetUid"
            val safeStatus = if (status in setOf("active", "suspended")) status else "active"
            try {
                db.collection("users").document(targetUid).update(
                    mapOf(
                        "status" to safeStatus,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, path)
                Result.failure(e)
            }
        }

    suspend fun grantAdminRole(
        targetUid: String,
        targetEmail: String,
        grantedByUid: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val path = "admins/$targetUid"
        try {
            val adminPayload = FirestoreMapper.toAdminMemberMap(
                uid = targetUid,
                email = targetEmail,
                grantedBy = grantedByUid
            )
            db.collection("admins").document(targetUid).set(adminPayload).await()
            db.collection("users").document(targetUid).update(
                mapOf(
                    "role" to "admin",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun revokeAdminRole(targetUid: String): Result<Unit> = withContext(Dispatchers.IO) {
        val path = "admins/$targetUid"
        try {
            db.collection("admins").document(targetUid).delete().await()
            db.collection("users").document(targetUid).update(
                mapOf(
                    "role" to "developer",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteUserAccount(targetUid: String): Result<Unit> = withContext(Dispatchers.IO) {
        val path = "users/$targetUid"
        try {
            val filesSnapshot = db.collection("users")
                .document(targetUid)
                .collection("files")
                .get()
                .await()
            filesSnapshot.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc -> batch.delete(doc.reference) }
                batch.commit().await()
            }
            try {
                db.collection("admins").document(targetUid).delete().await()
            } catch (_: Exception) {
                // Only super-admin can delete /admins/{uid}; non-fatal if target is not an admin
            }
            db.collection("users").document(targetUid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun fetchUserCloudFiles(targetUid: String): Result<List<CloudFileDoc>> =
        withContext(Dispatchers.IO) {
            val path = "users/$targetUid/files"
            try {
                val snapshot = db.collection("users")
                    .document(targetUid)
                    .collection("files")
                    .get()
                    .await()
                val files = snapshot.documents.mapNotNull { doc ->
                    doc.toObject(
                        CloudFileDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                Result.success(files)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.LIST, path)
                Result.failure(e)
            }
        }

    fun observeAuditLogs(limitCount: Long = 100L): Flow<Result<List<AdminAuditLogDoc>>> = callbackFlow {
        val path = "admin_audit_logs"
        val registration = db.collection("admin_audit_logs")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(limitCount.coerceIn(1L, 250L))
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, path)
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                val logs = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(
                        AdminAuditLogDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }.orEmpty()
                trySend(Result.success(logs))
            }
        awaitClose { registration.remove() }
    }.catchAsResult()

    suspend fun recordAuditLog(
        actorUid: String,
        actorEmail: String,
        actionType: String,
        targetUid: String = "",
        targetLabel: String = "",
        details: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (actorUid.isBlank()) return@withContext Result.failure(IllegalArgumentException("Missing actor UID"))
        val docId = "log_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val path = "admin_audit_logs/$docId"
        try {
            val payload = FirestoreMapper.toAdminAuditLogCreateMap(
                actorUid = actorUid,
                actorEmail = actorEmail,
                actionType = actionType,
                targetUid = targetUid,
                targetLabel = targetLabel,
                details = details
            )
            db.collection("admin_audit_logs").document(docId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    private fun <T> Flow<Result<T>>.catchAsResult(): Flow<Result<T>> = catch { error ->
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (error is CancellationException && fsError == null) throw error
        emit(Result.failure(fsError ?: error))
    }
}

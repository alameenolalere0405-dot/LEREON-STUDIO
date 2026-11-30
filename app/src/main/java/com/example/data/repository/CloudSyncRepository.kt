package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.local.FileEntity
import com.example.data.remote.CloudFileDoc
import com.example.data.remote.FirestoreMapper
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class CloudSyncRepository(
    context: Context,
    databaseId: String = context.getString(R.string.firestore_database_id)
) {
    private val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(databaseId)
    }

    private fun requireUserId(): String {
        return Firebase.auth.currentUser?.uid
            ?: throw IllegalStateException("Authentication is required for Cloud Sync")
    }

    fun currentUserIdOrNull(): String? = Firebase.auth.currentUser?.uid

    private fun resolveAuthProvider(user: FirebaseUser, explicit: String?): String {
        if (!explicit.isNullOrBlank()) return explicit
        val providers = user.providerData.map { it.providerId }
        return when {
            providers.contains("github.com") -> "github"
            providers.contains("password") -> "email"
            else -> "google"
        }
    }

    suspend fun upsertUserProfile(
        user: FirebaseUser,
        authProvider: String? = null,
        githubUsername: String = "",
        fileCount: Int? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val path = "users/${user.uid}"
        try {
            val docRef = db.collection("users").document(user.uid)
            val existingSnap = docRef.get().await()
            val resolvedProvider = resolveAuthProvider(user, authProvider)
            val resolvedDisplayName = user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
                ?: "Lereon Developer"

            val resolvedPhotoUrl = user.photoUrl?.toString().orEmpty()

            if (!existingSnap.exists()) {
                val initialRole = if (
                    user.email.equals(AdminRepository.SUPER_ADMIN_EMAIL, ignoreCase = true) &&
                    user.isEmailVerified
                ) "admin" else "developer"
                val payload = FirestoreMapper.toUserProfileCreateMap(
                    uid = user.uid,
                    displayName = resolvedDisplayName,
                    email = user.email ?: "",
                    photoURL = resolvedPhotoUrl,
                    authProvider = resolvedProvider,
                    githubUsername = githubUsername,
                    role = initialRole,
                    status = "active",
                    fileCount = fileCount ?: 0
                )
                docRef.set(payload, SetOptions.merge()).await()
            } else {
                val currentGithub = existingSnap.getString("githubUsername").orEmpty()
                val currentPhoto = existingSnap.getString("photoURL").orEmpty()
                val currentCount = (existingSnap.getLong("fileCount") ?: 0L).toInt()
                val payload = FirestoreMapper.toUserProfileOwnerUpdateMap(
                    uid = user.uid,
                    displayName = resolvedDisplayName,
                    email = user.email ?: existingSnap.getString("email").orEmpty(),
                    photoURL = resolvedPhotoUrl.ifBlank { currentPhoto },
                    authProvider = resolvedProvider,
                    githubUsername = githubUsername.ifBlank { currentGithub },
                    fileCount = fileCount ?: currentCount
                )
                docRef.set(payload, SetOptions.merge()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateLinkedGitHubHandle(uid: String, githubUsername: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val path = "users/$uid"
            try {
                val user = Firebase.auth.currentUser
                val docRef = db.collection("users").document(uid)
                val snap = docRef.get().await()
                if (!snap.exists() && user != null) {
                    upsertUserProfile(user = user, githubUsername = githubUsername)
                } else {
                    docRef.update(
                        mapOf(
                            "githubUsername" to githubUsername.take(80),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    Result.success(Unit)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, path)
                Result.failure(e)
            }
        }

    suspend fun syncFilesToCloud(files: List<FileEntity>): Result<Int> = withContext(Dispatchers.IO) {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val basePath = "users/$uid/files"
        try {
            val collectionRef = db.collection("users").document(uid).collection("files")
            // Commit in chunks of 400 to respect Firestore 500-operation WriteBatch limit
            files.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { file ->
                    val docId = FirestoreMapper.docIdForPath(file.path)
                    val payload = FirestoreMapper.toCloudFileMap(uid, file)
                    batch.set(collectionRef.document(docId), payload)
                }
                batch.commit().await()
            }
            try {
                db.collection("users").document(uid).update(
                    mapOf(
                        "fileCount" to files.size,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } catch (_: Exception) {
                // Non-fatal if profile doc isn't initialized yet
            }
            Result.success(files.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, basePath)
            Result.failure(e)
        }
    }

    suspend fun pullCloudFiles(): Result<List<CloudFileDoc>> = withContext(Dispatchers.IO) {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val path = "users/$uid/files"
        try {
            val snapshot = db.collection("users")
                .document(uid)
                .collection("files")
                .get()
                .await()
            val docs = snapshot.documents.mapNotNull { doc ->
                doc.toObject(
                    CloudFileDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            Result.success(docs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCloudFile(filePath: String): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = Firebase.auth.currentUser?.uid ?: return@withContext Result.success(Unit)
        val docId = FirestoreMapper.docIdForPath(filePath)
        val fullPath = "users/$uid/files/$docId"
        try {
            db.collection("users")
                .document(uid)
                .collection("files")
                .document(docId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, fullPath)
            Result.failure(e)
        }
    }

    fun observeCloudFiles(uid: String): Flow<Result<List<CloudFileDoc>>> = callbackFlow {
        val path = "users/$uid/files"
        val registration = db.collection("users")
            .document(uid)
            .collection("files")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, path)
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val items = snapshot.documents.mapNotNull { doc ->
                        doc.toObject(
                            CloudFileDoc::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    }
                    trySend(Result.success(items))
                }
            }
        awaitClose { registration.remove() }
    }.catch { error ->
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (error is CancellationException && fsError == null) throw error
        emit(Result.failure(fsError ?: error))
    }

    suspend fun deleteOwnCloudData(uid: String): Result<Unit> = withContext(Dispatchers.IO) {
        val path = "users/$uid"
        try {
            val filesSnapshot = db.collection("users")
                .document(uid)
                .collection("files")
                .get()
                .await()
            filesSnapshot.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc -> batch.delete(doc.reference) }
                batch.commit().await()
            }
            val feedbackSnapshot = db.collection("feedback")
                .whereEqualTo("userId", uid)
                .get()
                .await()
            feedbackSnapshot.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc -> batch.delete(doc.reference) }
                batch.commit().await()
            }
            db.collection("users").document(uid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}

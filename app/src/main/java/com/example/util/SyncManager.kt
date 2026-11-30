package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.example.data.local.FileEntity
import com.example.data.local.SettingsDataStore
import com.example.data.repository.CloudSyncRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SyncStatus(
    val isOnline: Boolean = true,
    val isSyncing: Boolean = false,
    val localCachedFilesCount: Int = 0,
    val dirtyFilesCount: Int = 0,
    val lastSyncTimeFormatted: String = "Ready",
    val cacheSizeBytes: Long = 0L,
    val statusMessage: String = "All files cached on device & Room SQLite",
    val lastCloudSyncSucceeded: Boolean = true
) {
    val cacheSizeDisplay: String
        get() = when {
            cacheSizeBytes < 1024 -> "$cacheSizeBytes B"
            cacheSizeBytes < 1024 * 1024 -> "${cacheSizeBytes / 1024} KB"
            else -> "${String.format(Locale.US, "%.1f", cacheSizeBytes / (1024.0 * 1024.0))} MB"
        }
}

class SyncManager(
    private val context: Context,
    private val settingsDataStore: SettingsDataStore? = null,
    private val cloudSyncRepository: CloudSyncRepository? = null
) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _syncStatus = MutableStateFlow(
        SyncStatus(isOnline = checkCurrentNetworkStatus())
    )
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    init {
        registerNetworkCallback()
    }

    fun applyPersistedSyncState(
        timestamp: Long,
        statusMessage: String,
        syncedFilesCount: Int,
        succeeded: Boolean
    ) {
        if (timestamp <= 0L) return
        val formatted = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(timestamp))
        _syncStatus.value = _syncStatus.value.copy(
            lastSyncTimeFormatted = formatted,
            statusMessage = statusMessage,
            localCachedFilesCount = maxOf(_syncStatus.value.localCachedFilesCount, syncedFilesCount),
            lastCloudSyncSucceeded = succeeded
        )
    }

    private fun checkCurrentNetworkStatus(): Boolean {
        return try {
            val network = connectivityManager.activeNetwork ?: return false
            val caps = connectivityManager.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    fun isOnWifi(): Boolean {
        return try {
            val network = connectivityManager.activeNetwork ?: return false
            val caps = connectivityManager.getNetworkCapabilities(network) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        } catch (_: Exception) {
            true
        }
    }

    private fun registerNetworkCallback() {
        try {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()

            connectivityManager.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    _syncStatus.value = _syncStatus.value.copy(
                        isOnline = true,
                        statusMessage = "Online - Device & Cloud sync ready"
                    )
                }

                override fun onLost(network: Network) {
                    _syncStatus.value = _syncStatus.value.copy(
                        isOnline = false,
                        statusMessage = "Offline Mode - Edits auto-saved on device & Room"
                    )
                }
            })
        } catch (_: Exception) {
        }
    }

    fun updateCacheStats(files: List<FileEntity>) {
        val totalSize = files.sumOf { it.size }
        val dirtyCount = files.count { it.isDirty }

        _syncStatus.value = _syncStatus.value.copy(
            localCachedFilesCount = files.size,
            dirtyFilesCount = dirtyCount,
            cacheSizeBytes = totalSize,
            statusMessage = if (_syncStatus.value.isOnline) {
                if (dirtyCount > 0) {
                    "$dirtyCount local change(s) auto-saved on device"
                } else {
                    "Device & Room cache up to date ($totalSize bytes)"
                }
            } else {
                "Offline: $dirtyCount edit(s) safely saved to device & Room"
            }
        )
    }

    suspend fun triggerManualSync(provider: String, files: List<FileEntity>): Result<String> {
        _syncStatus.value = _syncStatus.value.copy(
            isSyncing = true,
            statusMessage = "Synchronizing ${files.size} file(s) with $provider..."
        )

        val nowMs = System.currentTimeMillis()
        val nowFormatted = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(nowMs))
        val totalBytes = files.sumOf { it.size }

        val cloudRepo = cloudSyncRepository
        val cloudResult = if (cloudRepo != null && cloudRepo.currentUserIdOrNull() != null) {
            cloudRepo.syncFilesToCloud(files)
        } else {
            null
        }

        return if (cloudResult != null && cloudResult.isFailure) {
            val err = cloudResult.exceptionOrNull()
            val failMsg = "Cloud sync failed (${err?.message ?: "network error"}). Saved safely on device."
            _syncStatus.value = _syncStatus.value.copy(
                isSyncing = false,
                lastSyncTimeFormatted = nowFormatted,
                statusMessage = failMsg,
                lastCloudSyncSucceeded = false
            )
            settingsDataStore?.updateSyncState(nowMs, failMsg, files.size, false)
            Result.failure(err ?: RuntimeException(failMsg))
        } else {
            val syncedCount = cloudResult?.getOrNull() ?: files.size
            val msg = "Synchronized $syncedCount file(s) ($totalBytes bytes) with $provider at $nowFormatted"
            _syncStatus.value = _syncStatus.value.copy(
                isSyncing = false,
                dirtyFilesCount = 0,
                lastSyncTimeFormatted = nowFormatted,
                statusMessage = msg,
                lastCloudSyncSucceeded = true
            )
            settingsDataStore?.updateSyncState(nowMs, msg, syncedCount, true)
            Result.success(msg)
        }
    }
}

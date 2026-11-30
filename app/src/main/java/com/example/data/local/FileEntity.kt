package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.model.CodeLanguage
import com.example.model.GitStatus

@Entity(
    tableName = "files",
    indices = [
        Index(value = ["projectId", "path"], unique = true),
        Index(value = ["parentPath"]),
        Index(value = ["isFolder"]),
        Index(value = ["projectId"]),
        Index(value = ["directoryId"])
    ]
)
data class FileEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val projectId: Long = 1L,
    val directoryId: Long? = null,
    val name: String,
    val path: String,
    val parentPath: String,
    val isFolder: Boolean,
    val content: String = "",
    val extension: String = "",
    val size: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val gitStatus: String = GitStatus.COMMITTED.name,
    val isStarred: Boolean = false,
    val deviceUri: String = ""
) {
    val language: CodeLanguage
        get() = if (isFolder) CodeLanguage.TEXT else CodeLanguage.fromExtension(extension)

    val gitStatusEnum: GitStatus
        get() = try {
            GitStatus.valueOf(gitStatus)
        } catch (_: Exception) {
            GitStatus.COMMITTED
        }

    val isDirty: Boolean
        get() = gitStatus == GitStatus.MODIFIED.name || gitStatus == GitStatus.UNTRACKED.name || gitStatus == GitStatus.STAGED.name

    val isStaged: Boolean
        get() = gitStatus == GitStatus.STAGED.name
}

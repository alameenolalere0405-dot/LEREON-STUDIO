package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "file_history",
    indices = [
        Index(value = ["fileId"]),
        Index(value = ["projectId", "filePath"])
    ]
)
data class FileHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val fileId: Long,
    val projectId: Long,
    val filePath: String,
    val content: String,
    val changeSource: String = "USER",
    val summary: String = "Saved snapshot",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "project_memory",
    indices = [Index(value = ["projectId"], unique = true)]
)
data class ProjectMemoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val projectId: Long,
    val techStack: String = "",
    val architectureNotes: String = "",
    val conventions: String = "",
    val pinnedFacts: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "deleted_projects")
data class DeletedProjectEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val originalProjectId: Long,
    val name: String,
    val description: String,
    val activeBranch: String = "main",
    val filesJsonSnapshot: String,
    val fileCount: Int = 0,
    val deletedAt: Long = System.currentTimeMillis()
)

@Dao
interface FileHistoryDao {
    @Query("SELECT * FROM file_history WHERE fileId = :fileId ORDER BY createdAt DESC LIMIT 25")
    fun getHistoryForFile(fileId: Long): Flow<List<FileHistoryEntity>>

    @Query("SELECT * FROM file_history WHERE id = :id LIMIT 1")
    suspend fun getSnapshotById(id: Long): FileHistoryEntity?

    @Query("SELECT * FROM file_history WHERE fileId = :fileId ORDER BY createdAt DESC LIMIT 1")
    suspend fun getLatestForFile(fileId: Long): FileHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSnapshot(snapshot: FileHistoryEntity): Long

    @Query("DELETE FROM file_history WHERE fileId = :fileId AND id NOT IN (SELECT id FROM file_history WHERE fileId = :fileId ORDER BY createdAt DESC LIMIT 25)")
    suspend fun trimOldSnapshots(fileId: Long)

    @Query("DELETE FROM file_history WHERE projectId = :projectId")
    suspend fun deleteHistoryForProject(projectId: Long)
}

@Dao
interface ProjectMemoryDao {
    @Query("SELECT * FROM project_memory WHERE projectId = :projectId LIMIT 1")
    fun observeMemory(projectId: Long): Flow<ProjectMemoryEntity?>

    @Query("SELECT * FROM project_memory WHERE projectId = :projectId LIMIT 1")
    suspend fun getMemorySnapshot(projectId: Long): ProjectMemoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemory(memory: ProjectMemoryEntity): Long

    @Query("DELETE FROM project_memory WHERE projectId = :projectId")
    suspend fun deleteMemoryForProject(projectId: Long)
}

@Dao
interface DeletedProjectDao {
    @Query("SELECT * FROM deleted_projects ORDER BY deletedAt DESC")
    fun getAllDeletedProjects(): Flow<List<DeletedProjectEntity>>

    @Query("SELECT * FROM deleted_projects WHERE id = :id LIMIT 1")
    suspend fun getDeletedProjectById(id: Long): DeletedProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDeletedProject(entity: DeletedProjectEntity): Long

    @Query("DELETE FROM deleted_projects WHERE id = :id")
    suspend fun removeDeletedProject(id: Long)

    @Query("DELETE FROM deleted_projects")
    suspend fun emptyTrash()
}

package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY updatedAt DESC")
    fun getAllProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE isActive = 1 LIMIT 1")
    fun getActiveProject(): Flow<ProjectEntity?>

    @Query("SELECT * FROM projects WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveProjectSnapshot(): ProjectEntity?

    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1")
    suspend fun getProjectById(id: Long): ProjectEntity?

    @Query("SELECT * FROM projects WHERE rootPath = :rootPath LIMIT 1")
    suspend fun getProjectByRootPath(rootPath: String): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProject(project: ProjectEntity): Long

    @Update
    suspend fun updateProject(project: ProjectEntity)

    @Query("UPDATE projects SET isActive = 0")
    suspend fun clearActiveProject()

    @Query("UPDATE projects SET isActive = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun activateProject(id: Long, updatedAt: Long = System.currentTimeMillis())

    @Transaction
    suspend fun setActiveProject(id: Long) {
        clearActiveProject()
        activateProject(id)
    }

    @Query("SELECT * FROM projects ORDER BY updatedAt DESC")
    suspend fun getAllProjectsSnapshot(): List<ProjectEntity>

    @Query("UPDATE projects SET updatedAt = :updatedAt WHERE id = :projectId")
    suspend fun touchProject(projectId: Long, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE projects SET activeBranch = :branchName, updatedAt = :updatedAt WHERE id = :projectId")
    suspend fun updateActiveBranch(projectId: Long, branchName: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE projects SET deviceTreeUri = :deviceTreeUri, updatedAt = :updatedAt WHERE id = :projectId")
    suspend fun updateDeviceTreeUri(projectId: Long, deviceTreeUri: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteProjectById(id: Long)
}

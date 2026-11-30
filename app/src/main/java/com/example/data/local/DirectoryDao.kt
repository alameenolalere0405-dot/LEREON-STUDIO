package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DirectoryDao {
    @Query("SELECT * FROM directories ORDER BY path ASC")
    fun getAllDirectories(): Flow<List<DirectoryEntity>>

    @Query("SELECT * FROM directories WHERE projectId = :projectId ORDER BY path ASC")
    fun getDirectoriesByProject(projectId: Long): Flow<List<DirectoryEntity>>

    @Query("SELECT * FROM directories WHERE parentPath = :parentPath ORDER BY name ASC")
    fun getDirectoriesByParent(parentPath: String): Flow<List<DirectoryEntity>>

    @Query("SELECT * FROM directories WHERE path = :path LIMIT 1")
    suspend fun getDirectoryByPath(path: String): DirectoryEntity?

    @Query("SELECT * FROM directories WHERE projectId = :projectId AND path = :path LIMIT 1")
    suspend fun getDirectoryByPathInProject(projectId: Long, path: String): DirectoryEntity?

    @Query("SELECT COUNT(*) FROM directories WHERE projectId = :projectId")
    suspend fun getDirectoryCountForProject(projectId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDirectory(directory: DirectoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDirectories(directories: List<DirectoryEntity>)

    @Update
    suspend fun updateDirectory(directory: DirectoryEntity)

    @Query("UPDATE directories SET name = :newName, path = :newPath, updatedAt = :updatedAt WHERE path = :oldPath")
    suspend fun renameDirectory(oldPath: String, newName: String, newPath: String, updatedAt: Long)

    @Query("UPDATE directories SET name = :newName, path = :newPath, updatedAt = :updatedAt WHERE projectId = :projectId AND path = :oldPath")
    suspend fun renameDirectoryInProject(projectId: Long, oldPath: String, newName: String, newPath: String, updatedAt: Long)

    @Query("UPDATE directories SET isExpanded = :expanded WHERE id = :id")
    suspend fun setExpanded(id: Long, expanded: Boolean)

    @Query("UPDATE directories SET isExpanded = :expanded WHERE projectId = :projectId AND path = :path")
    suspend fun setExpandedByPath(projectId: Long, path: String, expanded: Boolean)

    @Query("DELETE FROM directories WHERE path = :path OR path LIKE :path || '/%'")
    suspend fun deleteDirectoryAndDescendants(path: String)

    @Query("DELETE FROM directories WHERE projectId = :projectId AND (path = :path OR path LIKE :path || '/%')")
    suspend fun deleteDirectoryAndDescendantsInProject(projectId: Long, path: String)

    @Query("DELETE FROM directories WHERE projectId = :projectId")
    suspend fun deleteDirectoriesForProject(projectId: Long)
}

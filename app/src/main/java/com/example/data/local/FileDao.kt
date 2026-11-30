package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface FileDao {
    @Query("SELECT * FROM files ORDER BY isFolder DESC, name ASC")
    fun getAllFiles(): Flow<List<FileEntity>>

    @Query("SELECT * FROM files WHERE projectId = :projectId ORDER BY isFolder DESC, name ASC")
    fun getFilesForProject(projectId: Long): Flow<List<FileEntity>>

    @Query("SELECT * FROM files WHERE parentPath = :parentPath ORDER BY isFolder DESC, name ASC")
    fun getFilesByParent(parentPath: String): Flow<List<FileEntity>>

    @Query("SELECT * FROM files WHERE id = :id LIMIT 1")
    suspend fun getFileById(id: Long): FileEntity?

    @Query("SELECT * FROM files WHERE id = :id LIMIT 1")
    fun observeFileById(id: Long): Flow<FileEntity?>

    @Query("SELECT * FROM files WHERE path = :path LIMIT 1")
    suspend fun getFileByPath(path: String): FileEntity?

    @Query("SELECT * FROM files WHERE projectId = :projectId AND path = :path LIMIT 1")
    suspend fun getFileByPathInProject(projectId: Long, path: String): FileEntity?

    @Query("SELECT * FROM files WHERE name LIKE '%' || :query || '%' OR path LIKE '%' || :query || '%' ORDER BY isFolder DESC, name ASC")
    fun searchFiles(query: String): Flow<List<FileEntity>>

    @Query("SELECT * FROM files WHERE isFolder = 0 AND content LIKE '%' || :query || '%' ORDER BY path ASC")
    fun searchContentAcrossFiles(query: String): Flow<List<FileEntity>>

    @Query("SELECT * FROM files WHERE isFolder = 0 ORDER BY path ASC")
    suspend fun getAllSourceFiles(): List<FileEntity>

    @Query("SELECT * FROM files WHERE projectId = :projectId AND isFolder = 0 ORDER BY path ASC")
    suspend fun getSourceFilesForProject(projectId: Long): List<FileEntity>

    @Query("SELECT * FROM files WHERE gitStatus != 'COMMITTED'")
    fun getDirtyFiles(): Flow<List<FileEntity>>

    @Query("SELECT * FROM files WHERE projectId = :projectId AND gitStatus != 'COMMITTED'")
    fun getDirtyFilesForProject(projectId: Long): Flow<List<FileEntity>>

    @Query("SELECT * FROM files WHERE gitStatus = 'STAGED'")
    fun getStagedFiles(): Flow<List<FileEntity>>

    @Query("SELECT * FROM files WHERE projectId = :projectId AND gitStatus = 'STAGED'")
    fun getStagedFilesForProject(projectId: Long): Flow<List<FileEntity>>

    @Query("SELECT * FROM files WHERE gitStatus IN ('MODIFIED', 'UNTRACKED')")
    fun getUnstagedChanges(): Flow<List<FileEntity>>

    @Query("SELECT * FROM files WHERE projectId = :projectId AND gitStatus IN ('MODIFIED', 'UNTRACKED')")
    fun getUnstagedChangesForProject(projectId: Long): Flow<List<FileEntity>>

    @Query("SELECT COUNT(*) FROM files")
    suspend fun getFileCount(): Int

    @Query("SELECT COUNT(*) FROM files WHERE projectId = :projectId")
    suspend fun getFileCountForProject(projectId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFile(file: FileEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFiles(files: List<FileEntity>)

    @Update
    suspend fun updateFile(file: FileEntity)

    @Query("UPDATE files SET content = :content, size = :size, updatedAt = :updatedAt, gitStatus = :gitStatus WHERE id = :id")
    suspend fun updateContent(id: Long, content: String, size: Long, updatedAt: Long, gitStatus: String)

    @Query("UPDATE files SET name = :newName, path = :newPath, extension = :newExtension, updatedAt = :updatedAt, gitStatus = :gitStatus WHERE id = :id")
    suspend fun renameFile(id: Long, newName: String, newPath: String, newExtension: String, updatedAt: Long, gitStatus: String)

    @Query("UPDATE files SET path = :newPath, parentPath = :newParentPath WHERE id = :id")
    suspend fun updatePaths(id: Long, newPath: String, newParentPath: String)

    @Query("UPDATE files SET gitStatus = :status WHERE id = :id")
    suspend fun updateGitStatus(id: Long, status: String)

    @Query("UPDATE files SET gitStatus = 'STAGED' WHERE id = :id")
    suspend fun stageFile(id: Long)

    @Query("UPDATE files SET gitStatus = 'MODIFIED' WHERE id = :id AND gitStatus = 'STAGED'")
    suspend fun unstageFile(id: Long)

    @Query("SELECT COUNT(*) FROM files WHERE projectId = :projectId AND gitStatus != 'COMMITTED'")
    suspend fun getDirtyCountForProject(projectId: Long): Int

    @Query("UPDATE files SET gitStatus = 'STAGED' WHERE gitStatus IN ('MODIFIED', 'UNTRACKED')")
    suspend fun stageAllFiles()

    @Query("UPDATE files SET gitStatus = 'STAGED' WHERE projectId = :projectId AND gitStatus IN ('MODIFIED', 'UNTRACKED')")
    suspend fun stageAllFilesForProject(projectId: Long)

    @Query("UPDATE files SET gitStatus = 'MODIFIED' WHERE gitStatus = 'STAGED'")
    suspend fun unstageAllFiles()

    @Query("UPDATE files SET gitStatus = 'MODIFIED' WHERE projectId = :projectId AND gitStatus = 'STAGED'")
    suspend fun unstageAllFilesForProject(projectId: Long)

    @Query("UPDATE files SET gitStatus = 'COMMITTED' WHERE gitStatus = 'STAGED'")
    suspend fun commitStagedFiles()

    @Query("UPDATE files SET gitStatus = 'COMMITTED'")
    suspend fun commitAllChanges()

    @Query("UPDATE files SET gitStatus = 'COMMITTED' WHERE projectId = :projectId")
    suspend fun commitAllChangesForProject(projectId: Long)

    @Query("UPDATE files SET isStarred = NOT isStarred WHERE id = :id")
    suspend fun toggleStar(id: Long)

    @Query("UPDATE files SET deviceUri = :deviceUri WHERE id = :id")
    suspend fun updateDeviceUri(id: Long, deviceUri: String)

    @Delete
    suspend fun deleteFile(file: FileEntity)

    @Query("DELETE FROM files WHERE id = :id")
    suspend fun deleteFileById(id: Long)

    @Query("DELETE FROM files WHERE path = :path OR path LIKE :path || '/%'")
    suspend fun deleteFolderAndDescendants(path: String)

    @Query("DELETE FROM files WHERE projectId = :projectId AND (path = :path OR path LIKE :path || '/%')")
    suspend fun deleteFolderAndDescendantsInProject(projectId: Long, path: String)

    @Query("DELETE FROM files WHERE projectId = :projectId")
    suspend fun deleteFilesForProject(projectId: Long)

    @Query("DELETE FROM files")
    suspend fun clearAllFiles()
}

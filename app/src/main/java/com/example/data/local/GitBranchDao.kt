package com.example.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface GitBranchDao {
    @Query("SELECT * FROM git_branches ORDER BY createdAt ASC")
    fun getAllBranches(): Flow<List<GitBranchEntity>>

    @Query("SELECT * FROM git_branches WHERE isCurrent = 1 LIMIT 1")
    suspend fun getCurrentBranch(): GitBranchEntity?

    @Query("SELECT * FROM git_branches WHERE name = :name LIMIT 1")
    suspend fun getBranchByName(name: String): GitBranchEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBranch(branch: GitBranchEntity): Long

    @Query("UPDATE git_branches SET isCurrent = 0")
    suspend fun clearCurrentBranch()

    @Query("UPDATE git_branches SET isCurrent = 1 WHERE name = :name")
    suspend fun setCurrentBranch(name: String)

    @Query("DELETE FROM git_branches WHERE name = :name AND name != 'main'")
    suspend fun deleteBranch(name: String)
}

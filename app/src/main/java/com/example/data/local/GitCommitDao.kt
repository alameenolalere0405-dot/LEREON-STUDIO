package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GitCommitDao {
    @Query("SELECT * FROM git_commits ORDER BY timestamp DESC")
    fun getAllCommits(): Flow<List<GitCommitEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCommit(commit: GitCommitEntity): Long

    @Query("SELECT COUNT(*) FROM git_commits WHERE isPushed = 0")
    fun getUnpushedCount(): Flow<Int>

    @Query("UPDATE git_commits SET isPushed = 1 WHERE isPushed = 0")
    suspend fun markAllAsPushed()

    @Query("DELETE FROM git_commits")
    suspend fun clearHistory()
}

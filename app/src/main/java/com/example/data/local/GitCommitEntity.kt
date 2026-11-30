package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "git_commits")
data class GitCommitEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val sha: String,
    val message: String,
    val author: String = "LEREON Developer",
    val timestamp: Long = System.currentTimeMillis(),
    val filesChangedCount: Int = 1,
    val isPushed: Boolean = false
)

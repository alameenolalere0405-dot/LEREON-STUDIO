package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "git_branches")
data class GitBranchEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val isCurrent: Boolean = false,
    val commitSha: String = "HEAD",
    val createdAt: Long = System.currentTimeMillis()
)

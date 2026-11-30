package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ProjectEntity::class,
        DirectoryEntity::class,
        FileEntity::class,
        GitCommitEntity::class,
        GitBranchEntity::class,
        ChatMessageEntity::class,
        FileHistoryEntity::class,
        ProjectMemoryEntity::class,
        DeletedProjectEntity::class
    ],
    version = 8,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun directoryDao(): DirectoryDao
    abstract fun fileDao(): FileDao
    abstract fun gitCommitDao(): GitCommitDao
    abstract fun gitBranchDao(): GitBranchDao
    abstract fun chatMessageDao(): ChatMessageDao
    abstract fun fileHistoryDao(): FileHistoryDao
    abstract fun projectMemoryDao(): ProjectMemoryDao
    abstract fun deletedProjectDao(): DeletedProjectDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `file_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `fileId` INTEGER NOT NULL,
                        `projectId` INTEGER NOT NULL,
                        `filePath` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `changeSource` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_file_history_fileId` ON `file_history` (`fileId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_file_history_projectId_filePath` ON `file_history` (`projectId`, `filePath`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `project_memory` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `projectId` INTEGER NOT NULL,
                        `techStack` TEXT NOT NULL,
                        `architectureNotes` TEXT NOT NULL,
                        `conventions` TEXT NOT NULL,
                        `pinnedFacts` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_project_memory_projectId` ON `project_memory` (`projectId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `deleted_projects` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `originalProjectId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `activeBranch` TEXT NOT NULL,
                        `filesJsonSnapshot` TEXT NOT NULL,
                        `fileCount` INTEGER NOT NULL,
                        `deletedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `files` ADD COLUMN `deviceUri` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `projects` ADD COLUMN `deviceTreeUri` TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "lereon_studio.db"
                )
                    .addMigrations(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}

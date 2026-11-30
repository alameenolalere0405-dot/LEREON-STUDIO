package com.example.data.repository

import com.example.data.local.ChatMessageDao
import com.example.data.local.ChatMessageEntity
import com.example.data.local.DeletedProjectDao
import com.example.data.local.DeletedProjectEntity
import com.example.data.local.DirectoryDao
import com.example.data.local.DirectoryEntity
import com.example.data.local.FileDao
import com.example.data.local.FileEntity
import com.example.data.local.FileHistoryDao
import com.example.data.local.FileHistoryEntity
import com.example.data.local.GitBranchDao
import com.example.data.local.GitBranchEntity
import com.example.data.local.GitCommitDao
import com.example.data.local.GitCommitEntity
import com.example.data.local.ProjectDao
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectMemoryDao
import com.example.data.local.ProjectMemoryEntity
import com.example.data.remote.CloudFileDoc
import com.example.model.GitStatus
import com.example.security.SecurityEngine
import com.example.util.DeviceFileBridge
import com.example.util.DeviceWorkspaceManager
import com.example.util.DiskFileSnapshot
import com.example.util.ImportedDeviceFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class FileRepository(
    private val fileDao: FileDao,
    private val gitCommitDao: GitCommitDao,
    private val gitBranchDao: GitBranchDao,
    private val chatMessageDao: ChatMessageDao,
    private val workspaceManager: DeviceWorkspaceManager? = null,
    private val projectDao: ProjectDao? = null,
    private val directoryDao: DirectoryDao? = null,
    private val fileHistoryDao: FileHistoryDao? = null,
    private val projectMemoryDao: ProjectMemoryDao? = null,
    private val deletedProjectDao: DeletedProjectDao? = null
) {

    val allProjects: Flow<List<ProjectEntity>> = projectDao?.getAllProjects() ?: flowOf(emptyList())
    val activeProject: Flow<ProjectEntity?> = projectDao?.getActiveProject() ?: flowOf(null)
    val allFilesUnfiltered: Flow<List<FileEntity>> = fileDao.getAllFiles()

    val allDirectories: Flow<List<DirectoryEntity>> = if (directoryDao == null) {
        flowOf(emptyList())
    } else if (projectDao == null) {
        directoryDao.getAllDirectories()
    } else {
        projectDao.getActiveProject().flatMapLatest { project ->
            if (project == null) flowOf(emptyList()) else directoryDao.getDirectoriesByProject(project.id)
        }
    }

    val allFiles: Flow<List<FileEntity>> = if (projectDao == null) {
        fileDao.getAllFiles()
    } else {
        projectDao.getActiveProject().flatMapLatest { project ->
            if (project == null) flowOf(emptyList()) else fileDao.getFilesForProject(project.id)
        }
    }

    val dirtyFiles: Flow<List<FileEntity>> = if (projectDao == null) {
        fileDao.getDirtyFiles()
    } else {
        projectDao.getActiveProject().flatMapLatest { project ->
            if (project == null) flowOf(emptyList()) else fileDao.getDirtyFilesForProject(project.id)
        }
    }

    val stagedFiles: Flow<List<FileEntity>> = if (projectDao == null) {
        fileDao.getStagedFiles()
    } else {
        projectDao.getActiveProject().flatMapLatest { project ->
            if (project == null) flowOf(emptyList()) else fileDao.getStagedFilesForProject(project.id)
        }
    }

    val unstagedChanges: Flow<List<FileEntity>> = if (projectDao == null) {
        fileDao.getUnstagedChanges()
    } else {
        projectDao.getActiveProject().flatMapLatest { project ->
            if (project == null) flowOf(emptyList()) else fileDao.getUnstagedChangesForProject(project.id)
        }
    }

    val gitCommits: Flow<List<GitCommitEntity>> = gitCommitDao.getAllCommits()
    val unpushedCount: Flow<Int> = gitCommitDao.getUnpushedCount()
    val allBranches: Flow<List<GitBranchEntity>> = gitBranchDao.getAllBranches()

    private suspend fun activeProjectIdOrNull(): Long? {
        val dao = projectDao ?: return 1L
        val existing = dao.getActiveProjectSnapshot()
        if (existing != null) return existing.id
        val anyExisting = dao.getAllProjectsSnapshot().firstOrNull() ?: return null
        dao.setActiveProject(anyExisting.id)
        return anyExisting.id
    }

    private suspend fun ensureActiveProjectId(defaultName: String = "My Workspace"): Long {
        val dao = projectDao ?: return 1L
        val existing = activeProjectIdOrNull()
        if (existing != null) return existing
        val defaultRoot = workspaceManager?.workspaceDir?.absolutePath ?: "lereon_workspace"
        val currentBranch = gitBranchDao.getCurrentBranch()?.name ?: "main"
        return dao.insertProject(
            ProjectEntity(
                name = defaultName,
                rootPath = defaultRoot,
                activeBranch = currentBranch,
                description = "User workspace backed by Room Database & Device Storage",
                isActive = true
            )
        )
    }

    suspend fun ensureDefaultBranchOnly() = withContext(Dispatchers.IO) {
        if (gitBranchDao.getCurrentBranch() == null) {
            gitBranchDao.insertBranch(
                GitBranchEntity(
                    name = "main",
                    isCurrent = true,
                    commitSha = "HEAD",
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    private suspend fun ensureDirectoryRecord(dirPath: String, projectId: Long): Long? {
        val dao = directoryDao ?: return null
        val clean = dirPath.trim().trimStart('/').trimEnd('/')
        if (clean.isEmpty()) return null

        val segments = clean.split("/").filter { it.isNotBlank() }
        var runningPath = ""
        var leafId: Long? = null
        val now = System.currentTimeMillis()
        for (segment in segments) {
            val parent = runningPath
            runningPath = if (runningPath.isEmpty()) segment else "$runningPath/$segment"
            val existing = dao.getDirectoryByPathInProject(projectId, runningPath)
            leafId = existing?.id ?: dao.insertDirectory(
                DirectoryEntity(
                    projectId = projectId,
                    name = segment,
                    path = runningPath,
                    parentPath = parent,
                    isExpanded = true,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }
        return leafId
    }

    suspend fun setDirectoryExpanded(dirPath: String, expanded: Boolean) = withContext(Dispatchers.IO) {
        val projectId = activeProjectIdOrNull() ?: return@withContext
        val dao = directoryDao ?: return@withContext
        val existing = dao.getDirectoryByPathInProject(projectId, dirPath)
        if (existing != null) {
            dao.setExpandedByPath(projectId, dirPath, expanded)
        } else {
            val dirId = ensureDirectoryRecord(dirPath, projectId)
            if (dirId != null) {
                dao.setExpanded(dirId, expanded)
            }
        }
    }

    fun searchFiles(query: String): Flow<List<FileEntity>> = fileDao.searchFiles(query)

    fun observeFileById(id: Long): Flow<FileEntity?> = fileDao.observeFileById(id)

    suspend fun getFileById(id: Long): FileEntity? = withContext(Dispatchers.IO) {
        fileDao.getFileById(id)
    }

    suspend fun getFileByPath(path: String): FileEntity? = withContext(Dispatchers.IO) {
        val projectId = activeProjectIdOrNull() ?: return@withContext fileDao.getFileByPath(path)
        fileDao.getFileByPathInProject(projectId, path) ?: fileDao.getFileByPath(path)
    }

    suspend fun getAllSourceFilesSnapshot(): List<FileEntity> = withContext(Dispatchers.IO) {
        if (projectDao == null) {
            fileDao.getAllSourceFiles()
        } else {
            val projectId = activeProjectIdOrNull() ?: return@withContext emptyList()
            fileDao.getSourceFilesForProject(projectId)
        }
    }

    suspend fun ensureDiskWorkspaceSynced() = withContext(Dispatchers.IO) {
        val all = getAllSourceFilesSnapshot()
        if (all.isEmpty()) {
            workspaceManager?.replaceWorkspaceWithFiles(emptyList())
        } else {
            workspaceManager?.syncAllToDisk(all)
        }
    }

    // --- Project Dashboard Operations ---
    suspend fun createProject(
        name: String,
        description: String = "",
        template: String = "Kotlin Compose"
    ): Result<ProjectEntity> = withContext(Dispatchers.IO) {
        try {
            val dao = projectDao ?: return@withContext Result.failure(IllegalStateException("Project DAO unavailable"))
            val cleanName = name.trim()
            if (cleanName.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Project name cannot be empty"))
            }
            val now = System.currentTimeMillis()
            val slug = cleanName.lowercase().replace("[^a-z0-9]+".toRegex(), "-").trim('-').ifBlank { "project" }
            val uniqueRoot = "workspace/${slug}_${now.toString().takeLast(5)}"
            val currentBranch = gitBranchDao.getCurrentBranch()?.name ?: "main"

            dao.clearActiveProject()
            val newId = dao.insertProject(
                ProjectEntity(
                    name = cleanName,
                    rootPath = uniqueRoot,
                    activeBranch = currentBranch,
                    description = description.trim().ifBlank { "$template workspace created in Lereon Studio" },
                    isActive = true,
                    createdAt = now,
                    updatedAt = now
                )
            )
            val createdProject = dao.getProjectById(newId)!!

            if (!template.contains("Empty", ignoreCase = true)) {
                val srcDirId = ensureDirectoryRecord("src", newId)
                val starterFiles = buildTemplateFiles(newId, srcDirId, cleanName, template, now)
                fileDao.insertFiles(starterFiles)
                workspaceManager?.replaceWorkspaceWithFiles(starterFiles)
            } else {
                workspaceManager?.replaceWorkspaceWithFiles(emptyList())
            }

            Result.success(createdProject)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildTemplateFiles(
        projectId: Long,
        srcDirId: Long?,
        projectName: String,
        template: String,
        now: Long
    ): List<FileEntity> = com.example.model.ProjectTemplates.buildFilesForTemplate(
        projectId = projectId,
        srcDirId = srcDirId,
        projectName = projectName,
        template = template,
        now = now
    )

    suspend fun openProject(projectId: Long): Result<ProjectEntity> = withContext(Dispatchers.IO) {
        try {
            val dao = projectDao ?: return@withContext Result.failure(IllegalStateException("Project DAO unavailable"))
            val project = dao.getProjectById(projectId)
                ?: return@withContext Result.failure(NoSuchElementException("Project not found"))
            dao.setActiveProject(projectId)
            val sourceFiles = fileDao.getSourceFilesForProject(projectId)
            workspaceManager?.replaceWorkspaceWithFiles(sourceFiles)
            Result.success(dao.getProjectById(projectId) ?: project.copy(isActive = true))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateProjectMetadata(
        projectId: Long,
        newName: String,
        newDescription: String
    ): Result<ProjectEntity> = withContext(Dispatchers.IO) {
        try {
            val dao = projectDao ?: return@withContext Result.failure(IllegalStateException("Project DAO unavailable"))
            val existing = dao.getProjectById(projectId)
                ?: return@withContext Result.failure(NoSuchElementException("Project not found"))
            val cleanName = newName.trim()
            if (cleanName.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Project name cannot be empty"))
            }
            val updated = existing.copy(
                name = cleanName,
                description = newDescription.trim(),
                updatedAt = System.currentTimeMillis()
            )
            dao.updateProject(updated)
            Result.success(updated)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteProject(projectId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val dao = projectDao ?: return@withContext Result.failure(IllegalStateException("Project DAO unavailable"))
            val target = dao.getProjectById(projectId)
                ?: return@withContext Result.failure(NoSuchElementException("Project not found"))

            // Snapshot into Trash & Recovery before deletion
            val projectFiles = fileDao.getSourceFilesForProject(projectId)
            val jsonArray = JSONArray().apply {
                for (f in projectFiles) {
                    put(
                        JSONObject().apply {
                            put("path", f.path)
                            put("content", f.content)
                            put("isFolder", f.isFolder)
                        }
                    )
                }
            }
            deletedProjectDao?.insertDeletedProject(
                DeletedProjectEntity(
                    originalProjectId = target.id,
                    name = target.name,
                    description = target.description,
                    activeBranch = target.activeBranch,
                    filesJsonSnapshot = jsonArray.toString(),
                    fileCount = projectFiles.size,
                    deletedAt = System.currentTimeMillis()
                )
            )

            fileHistoryDao?.deleteHistoryForProject(projectId)
            projectMemoryDao?.deleteMemoryForProject(projectId)
            fileDao.deleteFilesForProject(projectId)
            directoryDao?.deleteDirectoriesForProject(projectId)
            dao.deleteProjectById(projectId)

            val remaining = dao.getAllProjectsSnapshot()
            if (target.isActive && remaining.isNotEmpty()) {
                val next = remaining.first()
                dao.setActiveProject(next.id)
                workspaceManager?.replaceWorkspaceWithFiles(fileDao.getSourceFilesForProject(next.id))
            } else if (remaining.isEmpty()) {
                workspaceManager?.replaceWorkspaceWithFiles(emptyList())
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun syncProjectGit(
        projectId: Long,
        authorName: String = "LEREON Developer"
    ): Result<List<FileEntity>> = withContext(Dispatchers.IO) {
        try {
            val dao = projectDao
            val project = dao?.getProjectById(projectId)
            val projectName = project?.name ?: "Workspace"
            val now = System.currentTimeMillis()
            val dirty = fileDao.getDirtyCountForProject(projectId)
            if (dirty > 0) {
                fileDao.commitAllChangesForProject(projectId)
                val shortSha = UUID.randomUUID().toString().replace("-", "").take(7)
                gitCommitDao.insertCommit(
                    GitCommitEntity(
                        sha = shortSha,
                        message = "Git Sync: $projectName",
                        author = authorName,
                        timestamp = now,
                        filesChangedCount = dirty,
                        isPushed = true
                    )
                )
            }
            gitCommitDao.markAllAsPushed()
            dao?.touchProject(projectId, now)
            val files = fileDao.getSourceFilesForProject(projectId)
            Result.success(files)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createFile(
        name: String,
        parentPath: String,
        isFolder: Boolean,
        initialContent: String = ""
    ): Result<FileEntity> = withContext(Dispatchers.IO) {
        try {
            val cleanName = name.trim().removePrefix("/").removeSuffix("/")
            if (cleanName.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Name cannot be blank"))
            }

            val cleanParent = parentPath.trim().removePrefix("/").removeSuffix("/")
            val fullPath = if (cleanParent.isEmpty()) cleanName else "$cleanParent/$cleanName"
            if (!SecurityEngine.isSafeRelativePath(fullPath)) {
                return@withContext Result.failure(SecurityException("Unsafe file path rejected: $fullPath"))
            }
            val projectId = ensureActiveProjectId()

            val existing = fileDao.getFileByPathInProject(projectId, fullPath)
            if (existing != null) {
                return@withContext Result.failure(IllegalStateException("File or folder '$fullPath' already exists"))
            }

            val extension = if (isFolder) "" else cleanName.substringAfterLast('.', "")
            val now = System.currentTimeMillis()
            val directoryId = if (isFolder) {
                ensureDirectoryRecord(fullPath, projectId)
            } else {
                ensureDirectoryRecord(cleanParent, projectId)
            }

            val entity = FileEntity(
                projectId = projectId,
                directoryId = directoryId,
                name = cleanName,
                path = fullPath,
                parentPath = cleanParent,
                isFolder = isFolder,
                content = initialContent,
                extension = extension,
                size = initialContent.toByteArray().size.toLong(),
                createdAt = now,
                updatedAt = now,
                gitStatus = GitStatus.UNTRACKED.name
            )

            val id = fileDao.insertFile(entity)
            projectDao?.touchProject(projectId, now)
            workspaceManager?.writeFile(fullPath, initialContent, isFolder)

            var finalEntity = entity.copy(id = id)
            val activeProj = projectDao?.getProjectById(projectId)
            if (activeProj != null && activeProj.deviceTreeUri.isNotBlank() && workspaceManager != null) {
                val createdDocUri = if (isFolder) {
                    DeviceFileBridge.createChildDirectoryInTree(workspaceManager.appContext, activeProj.deviceTreeUri, fullPath)
                } else {
                    DeviceFileBridge.createChildFileInTree(workspaceManager.appContext, activeProj.deviceTreeUri, fullPath, initialContent)
                }
                if (!createdDocUri.isNullOrBlank()) {
                    fileDao.updateDeviceUri(id, createdDocUri)
                    finalEntity = finalEntity.copy(deviceUri = createdDocUri)
                }
            }

            Result.success(finalEntity)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun writeOrCreateFileByPath(
        relativePath: String,
        content: String
    ): Result<FileEntity> = withContext(Dispatchers.IO) {
        try {
            val normalized = relativePath.trim().trimStart('/').replace("\\", "/")
            if (normalized.isBlank() || !SecurityEngine.isSafeRelativePath(normalized)) {
                return@withContext Result.failure(IllegalArgumentException("Invalid or unsafe file path: '$relativePath'"))
            }

            val projectId = ensureActiveProjectId()
            val existing = fileDao.getFileByPathInProject(projectId, normalized)
            if (existing != null && !existing.isFolder) {
                updateContent(existing.id, content)
                val updated = fileDao.getFileById(existing.id) ?: existing.copy(content = content)
                return@withContext Result.success(updated)
            }

            // Ensure parent directories exist in Room
            val segments = normalized.split("/").filter { it.isNotBlank() }
            if (segments.size > 1) {
                var runningParent = ""
                for (i in 0 until segments.size - 1) {
                    val dirName = segments[i]
                    val dirPath = if (runningParent.isEmpty()) dirName else "$runningParent/$dirName"
                    if (fileDao.getFileByPathInProject(projectId, dirPath) == null) {
                        createFile(dirName, runningParent, isFolder = true)
                    }
                    runningParent = dirPath
                }
            }

            val fileName = segments.last()
            val parentPath = if (segments.size > 1) segments.dropLast(1).joinToString("/") else ""
            createFile(
                name = fileName,
                parentPath = parentPath,
                isFolder = false,
                initialContent = content
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun duplicateFile(id: Long): Result<FileEntity> = withContext(Dispatchers.IO) {
        try {
            val file = fileDao.getFileById(id) ?: return@withContext Result.failure(NoSuchElementException("File not found"))
            val baseName = if (file.extension.isNotEmpty()) file.name.substringBeforeLast('.') else file.name
            val ext = if (file.extension.isNotEmpty()) ".${file.extension}" else ""
            var copyIndex = 1
            var newName = "${baseName}_copy$ext"
            var newPath = if (file.parentPath.isEmpty()) newName else "${file.parentPath}/$newName"

            while (fileDao.getFileByPathInProject(file.projectId, newPath) != null) {
                copyIndex++
                newName = "${baseName}_copy$copyIndex$ext"
                newPath = if (file.parentPath.isEmpty()) newName else "${file.parentPath}/$newName"
            }

            createFile(
                name = newName,
                parentPath = file.parentPath,
                isFolder = file.isFolder,
                initialContent = file.content
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun renameFile(id: Long, newName: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val file = fileDao.getFileById(id) ?: return@withContext Result.failure(NoSuchElementException("File not found"))
            val cleanName = newName.trim().removePrefix("/").removeSuffix("/")
            if (cleanName.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Name cannot be blank"))
            }

            val oldPath = file.path
            val newPath = if (file.parentPath.isEmpty()) cleanName else "${file.parentPath}/$cleanName"

            if (newPath != oldPath) {
                val existing = fileDao.getFileByPathInProject(file.projectId, newPath)
                if (existing != null && existing.id != id) {
                    return@withContext Result.failure(IllegalStateException("File '$newPath' already exists"))
                }
            }

            val extension = if (file.isFolder) "" else cleanName.substringAfterLast('.', "")
            val now = System.currentTimeMillis()

            fileDao.renameFile(
                id = id,
                newName = cleanName,
                newPath = newPath,
                newExtension = extension,
                updatedAt = now,
                gitStatus = GitStatus.MODIFIED.name
            )
            if (file.isFolder) {
                directoryDao?.renameDirectoryInProject(file.projectId, oldPath, cleanName, newPath, now)
            }
            projectDao?.touchProject(file.projectId, now)
            workspaceManager?.renamePath(oldPath, newPath)
            if (file.deviceUri.isNotBlank() && workspaceManager != null) {
                val renamedUri = DeviceFileBridge.renameDocumentByUri(workspaceManager.appContext, file.deviceUri, cleanName)
                if (!renamedUri.isNullOrBlank() && renamedUri != file.deviceUri) {
                    fileDao.updateDeviceUri(id, renamedUri)
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateContent(
        id: Long,
        newContent: String,
        changeSource: String = "USER",
        summary: String = "Saved edit"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val file = fileDao.getFileById(id) ?: return@withContext Result.failure(NoSuchElementException("File not found"))
            val now = System.currentTimeMillis()
            val size = newContent.toByteArray().size.toLong()
            val newGitStatus = if (file.gitStatus == GitStatus.UNTRACKED.name) {
                GitStatus.UNTRACKED.name
            } else {
                GitStatus.MODIFIED.name
            }

            if (!file.isFolder && file.content != newContent) {
                val latestHist = fileHistoryDao?.getLatestForFile(id)
                if (latestHist == null || latestHist.content != file.content) {
                    fileHistoryDao?.insertSnapshot(
                        FileHistoryEntity(
                            fileId = file.id,
                            projectId = file.projectId,
                            filePath = file.path,
                            content = file.content,
                            changeSource = changeSource,
                            summary = summary,
                            createdAt = now
                        )
                    )
                    fileHistoryDao?.trimOldSnapshots(id)
                }
            }

            fileDao.updateContent(
                id = id,
                content = newContent,
                size = size,
                updatedAt = now,
                gitStatus = newGitStatus
            )
            projectDao?.touchProject(file.projectId, now)
            workspaceManager?.writeFile(file.path, newContent, file.isFolder)
            if (!file.isFolder && file.deviceUri.isNotBlank() && workspaceManager != null) {
                DeviceFileBridge.writeTextToUri(workspaceManager.appContext, file.deviceUri, newContent)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun moveFile(id: Long, newParentPath: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val file = fileDao.getFileById(id) ?: return@withContext Result.failure(NoSuchElementException("File not found"))
            if (file.isFolder) {
                return@withContext Result.failure(IllegalArgumentException("Moving entire directories is not supported yet; move individual files."))
            }
            val cleanParent = newParentPath.trim().trimStart('/').trimEnd('/').replace("\\", "/")
            val newPath = if (cleanParent.isEmpty()) file.name else "$cleanParent/${file.name}"
            if (!SecurityEngine.isSafeRelativePath(newPath)) {
                return@withContext Result.failure(SecurityException("Unsafe destination path: $newPath"))
            }
            val existing = fileDao.getFileByPathInProject(file.projectId, newPath)
            if (existing != null && existing.id != id) {
                return@withContext Result.failure(IllegalStateException("Destination '$newPath' already exists"))
            }
            val dirId = ensureDirectoryRecord(cleanParent, file.projectId)
            val now = System.currentTimeMillis()
            fileDao.updateFile(
                file.copy(
                    path = newPath,
                    parentPath = cleanParent,
                    directoryId = dirId,
                    updatedAt = now,
                    gitStatus = GitStatus.MODIFIED.name
                )
            )
            projectDao?.touchProject(file.projectId, now)
            workspaceManager?.renamePath(file.path, newPath)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteFile(id: Long): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val file = fileDao.getFileById(id) ?: return@withContext Result.failure(NoSuchElementException("File not found"))
            if (file.isFolder) {
                fileDao.deleteFolderAndDescendantsInProject(file.projectId, file.path)
                directoryDao?.deleteDirectoryAndDescendantsInProject(file.projectId, file.path)
            } else {
                fileDao.deleteFileById(id)
            }
            projectDao?.touchProject(file.projectId, System.currentTimeMillis())
            workspaceManager?.deletePath(file.path)
            if (file.deviceUri.isNotBlank() && workspaceManager != null) {
                DeviceFileBridge.deleteDocumentByUri(workspaceManager.appContext, file.deviceUri)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun syncFromDiskSnapshots(snapshots: List<DiskFileSnapshot>) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val diskPathSet = snapshots.map { it.path }.toSet()
        val projectId = ensureActiveProjectId()

        for (snap in snapshots.sortedBy { if (it.isFolder) 0 else 1 }) {
            val existing = fileDao.getFileByPathInProject(projectId, snap.path)
            if (existing == null) {
                val ext = if (snap.isFolder) "" else snap.name.substringAfterLast('.', "")
                val dirId = if (snap.isFolder) {
                    ensureDirectoryRecord(snap.path, projectId)
                } else {
                    ensureDirectoryRecord(snap.parentPath, projectId)
                }
                fileDao.insertFile(
                    FileEntity(
                        projectId = projectId,
                        directoryId = dirId,
                        name = snap.name,
                        path = snap.path,
                        parentPath = snap.parentPath,
                        isFolder = snap.isFolder,
                        content = snap.content,
                        extension = ext,
                        size = snap.content.toByteArray().size.toLong(),
                        createdAt = now,
                        updatedAt = now,
                        gitStatus = GitStatus.UNTRACKED.name
                    )
                )
            } else if (!existing.isFolder && !snap.isFolder && existing.content != snap.content) {
                val status = if (existing.gitStatus == GitStatus.UNTRACKED.name) {
                    GitStatus.UNTRACKED.name
                } else {
                    GitStatus.MODIFIED.name
                }
                fileDao.updateContent(
                    id = existing.id,
                    content = snap.content,
                    size = snap.content.toByteArray().size.toLong(),
                    updatedAt = now,
                    gitStatus = status
                )
            }
        }

        // Remove Room entries deleted on disk via shell commands
        val existingSourceFiles = if (projectDao == null) {
            fileDao.getAllSourceFiles()
        } else {
            fileDao.getSourceFilesForProject(projectId)
        }
        for (entity in existingSourceFiles) {
            if (entity.path !in diskPathSet) {
                fileDao.deleteFileById(entity.id)
            }
        }
    }

    suspend fun mergeCloudFiles(cloudDocs: List<CloudFileDoc>): Int = withContext(Dispatchers.IO) {
        if (cloudDocs.isEmpty()) return@withContext 0
        var restored = 0
        val now = System.currentTimeMillis()
        val projectId = ensureActiveProjectId()
        for (doc in cloudDocs.sortedBy { if (it.folder) 0 else 1 }) {
            val existing = fileDao.getFileByPathInProject(projectId, doc.path)
            if (existing == null) {
                val dirId = if (doc.folder) {
                    ensureDirectoryRecord(doc.path, projectId)
                } else {
                    ensureDirectoryRecord(doc.parentPath, projectId)
                }
                fileDao.insertFile(
                    FileEntity(
                        projectId = projectId,
                        directoryId = dirId,
                        name = doc.name,
                        path = doc.path,
                        parentPath = doc.parentPath,
                        isFolder = doc.folder,
                        content = doc.content,
                        extension = doc.extension,
                        size = doc.size,
                        createdAt = now,
                        updatedAt = now,
                        gitStatus = doc.gitStatus,
                        isStarred = doc.starred
                    )
                )
                workspaceManager?.writeFile(doc.path, doc.content, doc.folder)
                restored++
            } else if (!doc.folder && existing.content != doc.content) {
                fileDao.updateContent(
                    id = existing.id,
                    content = doc.content,
                    size = doc.content.toByteArray().size.toLong(),
                    updatedAt = now,
                    gitStatus = doc.gitStatus
                )
                workspaceManager?.writeFile(doc.path, doc.content, false)
                restored++
            }
        }
        restored
    }

    suspend fun toggleStar(id: Long): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            fileDao.toggleStar(id)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- Git Operations ---
    suspend fun stageFile(id: Long): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            fileDao.stageFile(id)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun unstageFile(id: Long): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            fileDao.unstageFile(id)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun stageAll(): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (projectDao == null) {
                fileDao.stageAllFiles()
            } else {
                val pid = activeProjectIdOrNull() ?: return@withContext Result.success(Unit)
                fileDao.stageAllFilesForProject(pid)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun unstageAll(): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (projectDao == null) {
                fileDao.unstageAllFiles()
            } else {
                val pid = activeProjectIdOrNull() ?: return@withContext Result.success(Unit)
                fileDao.unstageAllFilesForProject(pid)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun commitStaged(message: String, author: String = "LEREON Developer"): Result<GitCommitEntity> = withContext(Dispatchers.IO) {
        try {
            val shortSha = UUID.randomUUID().toString().replace("-", "").take(7)
            val commit = GitCommitEntity(
                sha = shortSha,
                message = message,
                author = author,
                timestamp = System.currentTimeMillis(),
                filesChangedCount = 1,
                isPushed = false
            )
            if (projectDao == null) {
                fileDao.commitStagedFiles()
                fileDao.commitAllChanges()
            } else {
                val pid = activeProjectIdOrNull()
                    ?: return@withContext Result.failure(IllegalStateException("Create or open a project before committing."))
                fileDao.commitAllChangesForProject(pid)
                projectDao.touchProject(pid)
            }
            val id = gitCommitDao.insertCommit(commit)
            Result.success(commit.copy(id = id))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun pushCommits(): Result<Int> = withContext(Dispatchers.IO) {
        try {
            gitCommitDao.markAllAsPushed()
            Result.success(0)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun revertFile(id: Long): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val file = fileDao.getFileById(id) ?: return@withContext Result.failure(NoSuchElementException("File not found"))
            if (file.gitStatus == GitStatus.UNTRACKED.name) {
                deleteFile(id)
            } else {
                fileDao.updateGitStatus(id, GitStatus.COMMITTED.name)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun replaceInAllFiles(
        searchQuery: String,
        replaceQuery: String,
        matchCase: Boolean = false,
        wholeWord: Boolean = false,
        fileFilter: String = "",
        useRegex: Boolean = false
    ): Result<Pair<Int, Int>> = withContext(Dispatchers.IO) {
        try {
            val allSourceFiles = getAllSourceFilesSnapshot()
            var filesAffected = 0
            var totalReplacements = 0
            val now = System.currentTimeMillis()
            val cleanFilter = fileFilter.trim().lowercase().removePrefix("*")

            for (file in allSourceFiles) {
                if (cleanFilter.isNotEmpty() && !file.name.lowercase().endsWith(cleanFilter)) {
                    continue
                }
                val (newContent, count) = com.example.util.ProjectSearchEngine.replaceInText(
                    file.content, searchQuery, replaceQuery, matchCase, wholeWord, useRegex
                )
                if (count > 0) {
                    filesAffected++
                    totalReplacements += count
                    fileDao.updateContent(
                        id = file.id,
                        content = newContent,
                        size = newContent.toByteArray().size.toLong(),
                        updatedAt = now,
                        gitStatus = GitStatus.MODIFIED.name
                    )
                    workspaceManager?.writeFile(file.path, newContent, false)
                }
            }
            Result.success(Pair(filesAffected, totalReplacements))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun replaceInSingleFile(
        fileId: Long,
        searchQuery: String,
        replaceQuery: String,
        matchCase: Boolean = false,
        wholeWord: Boolean = false,
        useRegex: Boolean = false
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val file = fileDao.getFileById(fileId) ?: return@withContext Result.failure(NoSuchElementException("File not found"))
            val (newContent, count) = com.example.util.ProjectSearchEngine.replaceInText(
                file.content, searchQuery, replaceQuery, matchCase, wholeWord, useRegex
            )
            if (count > 0) {
                val now = System.currentTimeMillis()
                fileDao.updateContent(
                    id = file.id,
                    content = newContent,
                    size = newContent.toByteArray().size.toLong(),
                    updatedAt = now,
                    gitStatus = GitStatus.MODIFIED.name
                )
                workspaceManager?.writeFile(file.path, newContent, false)
            }
            Result.success(count)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun seedDefaultProjectIfEmpty() = withContext(Dispatchers.IO) {
        val projectId = ensureActiveProjectId("Lereon Studio Project")
        if (fileDao.getFileCountForProject(projectId) > 0) {
            val existing = getAllSourceFilesSnapshot()
            existing.map { it.parentPath }.filter { it.isNotBlank() }.distinct().forEach { dir ->
                ensureDirectoryRecord(dir, projectId)
            }
            workspaceManager?.syncAllToDisk(existing)
            return@withContext
        }
        if (projectDao == null && fileDao.getFileCount() > 0) {
            val existing = fileDao.getAllSourceFiles()
            workspaceManager?.syncAllToDisk(existing)
            return@withContext
        }

        val now = System.currentTimeMillis()
        val srcDirId = ensureDirectoryRecord("src", projectId)
        val defaultFiles = listOf(
            FileEntity(
                projectId = projectId,
                directoryId = srcDirId,
                name = "src",
                path = "src",
                parentPath = "",
                isFolder = true,
                createdAt = now,
                updatedAt = now,
                gitStatus = GitStatus.COMMITTED.name
            ),
            FileEntity(
                projectId = projectId,
                directoryId = srcDirId,
                name = "MainActivity.kt",
                path = "src/MainActivity.kt",
                parentPath = "src",
                isFolder = false,
                extension = "kt",
                content = """
                    package com.lereon.app

                    import androidx.compose.foundation.layout.*
                    import androidx.compose.material3.*
                    import androidx.compose.runtime.*
                    import androidx.compose.ui.Modifier
                    import androidx.compose.ui.unit.dp

                    @Composable
                    fun AppScreen() {
                        var counter by remember { mutableStateOf(0) }

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp)
                        ) {
                            Text(
                                text = "Welcome to Lereon Studio!",
                                style = MaterialTheme.typography.headlineMedium
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Professional mobile IDE built by LEREON Technologies.")
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(onClick = { counter++ }) {
                                Text("Clicks: ${'$'}counter")
                            }
                        }
                    }
                """.trimIndent(),
                size = 860L,
                createdAt = now,
                updatedAt = now,
                gitStatus = GitStatus.COMMITTED.name
            ),
            FileEntity(
                projectId = projectId,
                directoryId = srcDirId,
                name = "styles.css",
                path = "src/styles.css",
                parentPath = "src",
                isFolder = false,
                extension = "css",
                content = """
                    :root {
                        --primary: #00E5FF;
                        --accent: #FF7043;
                        --background: #12121A;
                        --surface: #1E1E2E;
                        --text: #F8F8F2;
                    }
                    body {
                        margin: 0;
                        font-family: 'JetBrains Mono', monospace;
                        background: var(--background);
                        color: var(--text);
                        padding: 16px;
                    }
                """.trimIndent(),
                size = 340L,
                createdAt = now,
                updatedAt = now,
                gitStatus = GitStatus.COMMITTED.name
            ),
            FileEntity(
                projectId = projectId,
                directoryId = null,
                name = "index.html",
                path = "index.html",
                parentPath = "",
                isFolder = false,
                extension = "html",
                content = """
                    <!DOCTYPE html>
                    <html lang="en">
                    <head>
                        <meta charset="UTF-8" />
                        <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                        <title>Lereon Studio Project</title>
                        <link rel="stylesheet" href="src/styles.css" />
                    </head>
                    <body>
                        <main>
                            <h1>Lereon Studio</h1>
                            <p>Mobile IDE developed by LEREON Technologies.</p>
                            <button onclick="alert('Lereon Studio JavaScript active!')">Test Script</button>
                        </main>
                    </body>
                    </html>
                """.trimIndent(),
                size = 520L,
                createdAt = now,
                updatedAt = now,
                gitStatus = GitStatus.COMMITTED.name
            ),
            FileEntity(
                projectId = projectId,
                directoryId = srcDirId,
                name = "app.py",
                path = "src/app.py",
                parentPath = "src",
                isFolder = false,
                extension = "py",
                content = """
                    # Lereon Studio Python Engine
                    def calculate_stats(numbers):
                        total = sum(numbers)
                        avg = total / len(numbers) if numbers else 0
                        return {"total": total, "average": avg}

                    if __name__ == "__main__":
                        data = [10, 20, 30, 40, 50]
                        print("Stats:", calculate_stats(data))
                """.trimIndent(),
                size = 350L,
                createdAt = now,
                updatedAt = now,
                gitStatus = GitStatus.COMMITTED.name
            ),
            FileEntity(
                projectId = projectId,
                directoryId = null,
                name = "package.json",
                path = "package.json",
                parentPath = "",
                isFolder = false,
                extension = "json",
                content = """
                    {
                      "name": "lereon-mobile-project",
                      "version": "1.0.0",
                      "description": "Mobile workspace managed with Room Database & Device Storage",
                      "author": "LEREON Technologies",
                      "main": "src/index.js",
                      "scripts": {
                        "build": "gradle build",
                        "test": "gradle test"
                      }
                    }
                """.trimIndent(),
                size = 320L,
                createdAt = now,
                updatedAt = now,
                gitStatus = GitStatus.COMMITTED.name
            ),
            FileEntity(
                projectId = projectId,
                directoryId = null,
                name = "README.md",
                path = "README.md",
                parentPath = "",
                isFolder = false,
                extension = "md",
                content = """
                    # Lereon Studio

                    *Made by LEREON Technologies* — https://lereontech.netlify.app

                    Lereon Studio is a complete, production-grade mobile IDE featuring:
                    - **Project Dashboard & Room Persistence**: Manage multiple projects offline & online
                    - **Real Process Terminal**: Execute system shell commands with live streamed output
                    - **Git Version Control**: Full staging, committing, branch management, and push workflow
                    - **Agentic Multi-AI Assistant**: Google Gemini, Anthropic, OpenAI, Groq, OpenRouter, Ollama & Grok that can inspect, write, and fix files
                    - **Code Folding & Syntax Highlighting**: Collapse blocks and customize syntax tokens & themes
                """.trimIndent(),
                size = 850L,
                createdAt = now,
                updatedAt = now,
                gitStatus = GitStatus.COMMITTED.name
            )
        )
        fileDao.insertFiles(defaultFiles)
        workspaceManager?.syncAllToDisk(defaultFiles)

        val initialCommit = GitCommitEntity(
            sha = "7f3a9b1",
            message = "Initial project commit (Lereon Studio v2.0)",
            author = "LEREON Technologies",
            timestamp = now,
            filesChangedCount = defaultFiles.size,
            isPushed = true
        )
        gitCommitDao.insertCommit(initialCommit)

        val currentBranch = gitBranchDao.getCurrentBranch()
        if (currentBranch == null) {
            val mainBranch = GitBranchEntity(
                name = "main",
                isCurrent = true,
                commitSha = initialCommit.sha,
                createdAt = now
            )
            gitBranchDao.insertBranch(mainBranch)
        }
    }

    // --- Git Branch Operations ---
    suspend fun getCurrentBranch(): GitBranchEntity? = withContext(Dispatchers.IO) {
        gitBranchDao.getCurrentBranch()
    }

    suspend fun createBranch(name: String): Result<GitBranchEntity> = withContext(Dispatchers.IO) {
        try {
            val clean = name.trim().replace("\\s+".toRegex(), "-")
            if (clean.isBlank()) return@withContext Result.failure(IllegalArgumentException("Branch name cannot be empty"))
            val existing = gitBranchDao.getBranchByName(clean)
            if (existing != null) return@withContext Result.failure(IllegalStateException("Branch '$clean' already exists"))

            gitBranchDao.clearCurrentBranch()
            val branch = GitBranchEntity(
                name = clean,
                isCurrent = true,
                commitSha = "HEAD",
                createdAt = System.currentTimeMillis()
            )
            val id = gitBranchDao.insertBranch(branch)
            projectDao?.getActiveProjectSnapshot()?.let { projectDao.updateActiveBranch(it.id, clean) }
            Result.success(branch.copy(id = id))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun switchBranch(name: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val target = gitBranchDao.getBranchByName(name)
                ?: return@withContext Result.failure(NoSuchElementException("Branch '$name' not found"))
            gitBranchDao.clearCurrentBranch()
            gitBranchDao.setCurrentBranch(target.name)
            projectDao?.getActiveProjectSnapshot()?.let { projectDao.updateActiveBranch(it.id, target.name) }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteBranch(name: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (name == "main") return@withContext Result.failure(IllegalArgumentException("Cannot delete main branch"))
            val current = gitBranchDao.getCurrentBranch()
            if (current?.name == name) {
                gitBranchDao.setCurrentBranch("main")
            }
            gitBranchDao.deleteBranch(name)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- AI Chat History Persistence ---
    fun getChatMessagesForProvider(provider: String): Flow<List<ChatMessageEntity>> {
        return chatMessageDao.getMessagesForProvider(provider)
    }

    suspend fun getChatMessagesSnapshot(provider: String): List<ChatMessageEntity> = withContext(Dispatchers.IO) {
        chatMessageDao.getMessagesSnapshot(provider)
    }

    suspend fun saveChatMessage(
        provider: String,
        sender: String,
        text: String,
        model: String = ""
    ): Result<Long> = withContext(Dispatchers.IO) {
        try {
            val entity = ChatMessageEntity(
                provider = provider,
                sender = sender,
                text = text,
                model = model,
                timestamp = System.currentTimeMillis()
            )
            val id = chatMessageDao.insertMessage(entity)
            Result.success(id)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun clearChatMessages(provider: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            chatMessageDao.clearMessagesForProvider(provider)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- File Version History ---
    fun observeFileHistory(fileId: Long): Flow<List<FileHistoryEntity>> {
        return fileHistoryDao?.getHistoryForFile(fileId) ?: flowOf(emptyList())
    }

    suspend fun restoreFileVersion(historyId: Long): Result<FileEntity> = withContext(Dispatchers.IO) {
        try {
            val snap = fileHistoryDao?.getSnapshotById(historyId)
                ?: return@withContext Result.failure(NoSuchElementException("History snapshot not found"))
            val file = fileDao.getFileById(snap.fileId)
                ?: return@withContext Result.failure(NoSuchElementException("Original file no longer exists"))
            updateContent(
                id = file.id,
                newContent = snap.content,
                changeSource = "RESTORE",
                summary = "Restored snapshot #${snap.id}"
            )
            val updated = fileDao.getFileById(file.id) ?: file.copy(content = snap.content)
            Result.success(updated)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- Project AI Memory ---
    fun observeProjectMemory(projectId: Long): Flow<ProjectMemoryEntity?> {
        return projectMemoryDao?.observeMemory(projectId) ?: flowOf(null)
    }

    suspend fun getProjectMemorySnapshot(projectId: Long): ProjectMemoryEntity? = withContext(Dispatchers.IO) {
        projectMemoryDao?.getMemorySnapshot(projectId)
    }

    suspend fun saveProjectMemory(
        projectId: Long,
        techStack: String,
        architectureNotes: String,
        conventions: String,
        pinnedFacts: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val dao = projectMemoryDao ?: return@withContext Result.failure(IllegalStateException("ProjectMemoryDao unavailable"))
            val existing = dao.getMemorySnapshot(projectId)
            dao.upsertMemory(
                ProjectMemoryEntity(
                    id = existing?.id ?: 0L,
                    projectId = projectId,
                    techStack = techStack.trim(),
                    architectureNotes = architectureNotes.trim(),
                    conventions = conventions.trim(),
                    pinnedFacts = pinnedFacts.trim(),
                    updatedAt = System.currentTimeMillis()
                )
            )
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- Trash & Project Recovery ---
    fun observeDeletedProjects(): Flow<List<DeletedProjectEntity>> {
        return deletedProjectDao?.getAllDeletedProjects() ?: flowOf(emptyList())
    }

    suspend fun restoreDeletedProject(deletedId: Long): Result<ProjectEntity> = withContext(Dispatchers.IO) {
        try {
            val trash = deletedProjectDao?.getDeletedProjectById(deletedId)
                ?: return@withContext Result.failure(NoSuchElementException("Deleted project record not found"))
            val arr = JSONArray(trash.filesJsonSnapshot)
            val entries = mutableListOf<Pair<String, String>>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                if (!obj.optBoolean("isFolder", false)) {
                    entries.add(obj.optString("path") to obj.optString("content"))
                }
            }
            val imported = importFilesToNewProject(
                projectName = trash.name,
                description = trash.description.ifBlank { "Restored from Lereon Trash" },
                entries = entries
            )
            if (imported.isSuccess) {
                deletedProjectDao.removeDeletedProject(deletedId)
            }
            imported
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun permanentlyDeleteTrashItem(deletedId: Long) = withContext(Dispatchers.IO) {
        deletedProjectDao?.removeDeletedProject(deletedId)
    }

    suspend fun importFilesToNewProject(
        projectName: String,
        description: String,
        entries: List<Pair<String, String>>
    ): Result<ProjectEntity> = withContext(Dispatchers.IO) {
        try {
            val dao = projectDao ?: return@withContext Result.failure(IllegalStateException("Project DAO unavailable"))
            val cleanName = projectName.trim().ifBlank { "Imported Project" }
            val now = System.currentTimeMillis()
            val slug = cleanName.lowercase().replace("[^a-z0-9]+".toRegex(), "-").trim('-').ifBlank { "import" }
            val uniqueRoot = "workspace/${slug}_${now.toString().takeLast(5)}"

            dao.clearActiveProject()
            val newId = dao.insertProject(
                ProjectEntity(
                    name = cleanName,
                    rootPath = uniqueRoot,
                    activeBranch = "main",
                    description = description.trim().ifBlank { "Imported into Lereon Studio" },
                    isActive = true,
                    createdAt = now,
                    updatedAt = now
                )
            )

            val entities = mutableListOf<FileEntity>()
            val seenPaths = mutableSetOf<String>()
            for ((rawPath, content) in entries) {
                val normalized = rawPath.trim().trimStart('/').replace("\\", "/")
                if (normalized.isBlank() || !SecurityEngine.isSafeRelativePath(normalized)) continue
                if (!seenPaths.add(normalized)) continue

                val segments = normalized.split("/").filter { it.isNotBlank() }
                var runningParent = ""
                for (i in 0 until segments.size - 1) {
                    val dirName = segments[i]
                    val dirPath = if (runningParent.isEmpty()) dirName else "$runningParent/$dirName"
                    if (seenPaths.add("__dir__$dirPath")) {
                        val dirId = ensureDirectoryRecord(dirPath, newId)
                        entities.add(
                            FileEntity(
                                projectId = newId,
                                directoryId = dirId,
                                name = dirName,
                                path = dirPath,
                                parentPath = runningParent,
                                isFolder = true,
                                createdAt = now,
                                updatedAt = now,
                                gitStatus = GitStatus.COMMITTED.name
                            )
                        )
                    }
                    runningParent = dirPath
                }

                val fileName = segments.last()
                val parentPath = if (segments.size > 1) segments.dropLast(1).joinToString("/") else ""
                val dirId = if (parentPath.isNotBlank()) ensureDirectoryRecord(parentPath, newId) else null
                val ext = fileName.substringAfterLast('.', "")
                entities.add(
                    FileEntity(
                        projectId = newId,
                        directoryId = dirId,
                        name = fileName,
                        path = normalized,
                        parentPath = parentPath,
                        isFolder = false,
                        content = content,
                        extension = ext,
                        size = content.toByteArray().size.toLong(),
                        createdAt = now,
                        updatedAt = now,
                        gitStatus = GitStatus.COMMITTED.name
                    )
                )
            }

            if (entities.isNotEmpty()) {
                fileDao.insertFiles(entities)
            }
            workspaceManager?.replaceWorkspaceWithFiles(entities)
            val created = dao.getProjectById(newId)!!
            Result.success(created)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun importDeviceFilesToActiveProject(
        importedFiles: List<ImportedDeviceFile>,
        parentPath: String = ""
    ): Result<List<FileEntity>> = withContext(Dispatchers.IO) {
        try {
            val projectId = ensureActiveProjectId(defaultName = "Device Files")
            val cleanParent = parentPath.trim().trimStart('/').trimEnd('/').replace("\\", "/")
            val now = System.currentTimeMillis()
            val savedEntities = mutableListOf<FileEntity>()

            for (item in importedFiles) {
                val baseRel = if (cleanParent.isEmpty()) item.relativePath else "$cleanParent/${item.name}"
                val normalized = baseRel.trim().trimStart('/').replace("\\", "/")
                if (!SecurityEngine.isSafeRelativePath(normalized)) continue

                val existing = fileDao.getFileByPathInProject(projectId, normalized)
                if (existing != null && !existing.isFolder) {
                    fileDao.updateContent(
                        id = existing.id,
                        content = item.content,
                        size = item.sizeBytes,
                        updatedAt = now,
                        gitStatus = GitStatus.MODIFIED.name
                    )
                    fileDao.updateDeviceUri(existing.id, item.uriString)
                    workspaceManager?.writeFile(normalized, item.content, false)
                    fileDao.getFileById(existing.id)?.let { savedEntities.add(it) }
                } else {
                    val createdRes = writeOrCreateFileByPath(normalized, item.content)
                    createdRes.getOrNull()?.let { entity ->
                        fileDao.updateDeviceUri(entity.id, item.uriString)
                        fileDao.getFileById(entity.id)?.let { savedEntities.add(it) }
                    }
                }
            }
            Result.success(savedEntities)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun importDeviceTreeToNewProject(
        folderName: String,
        importedFiles: List<ImportedDeviceFile>,
        treeUriString: String = "",
        emptyOrExtraFolderPaths: List<String> = emptyList()
    ): Result<ProjectEntity> = withContext(Dispatchers.IO) {
        try {
            val res = importFilesToNewProject(
                projectName = folderName,
                description = "Device Folder (Two-Way Auto-Sync)",
                entries = importedFiles.map { it.relativePath to it.content }
            )
            var createdProj = res.getOrElse { return@withContext Result.failure(it) }
            if (treeUriString.isNotBlank()) {
                projectDao?.updateDeviceTreeUri(createdProj.id, treeUriString)
                createdProj = createdProj.copy(deviceTreeUri = treeUriString)
            }
            val now = System.currentTimeMillis()
            for (folderPath in emptyOrExtraFolderPaths) {
                val normalized = folderPath.trim().trimStart('/').trimEnd('/').replace("\\", "/")
                if (normalized.isBlank() || !SecurityEngine.isSafeRelativePath(normalized)) continue
                val existing = fileDao.getFileByPathInProject(createdProj.id, normalized)
                if (existing == null) {
                    val dirId = ensureDirectoryRecord(normalized, createdProj.id)
                    val name = normalized.substringAfterLast('/')
                    val parent = normalized.substringBeforeLast('/', "")
                    fileDao.insertFile(
                        FileEntity(
                            projectId = createdProj.id,
                            directoryId = dirId,
                            name = name,
                            path = normalized,
                            parentPath = parent,
                            isFolder = true,
                            createdAt = now,
                            updatedAt = now,
                            gitStatus = GitStatus.COMMITTED.name
                        )
                    )
                    workspaceManager?.writeFile(normalized, "", true)
                }
            }
            for (item in importedFiles) {
                val entity = fileDao.getFileByPathInProject(createdProj.id, item.relativePath)
                if (entity != null) {
                    fileDao.updateDeviceUri(entity.id, item.uriString)
                }
            }
            Result.success(createdProj)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun refreshProjectFromDeviceFiles(
        projectId: Long,
        importedFiles: List<ImportedDeviceFile>,
        folderPaths: List<String>
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val now = System.currentTimeMillis()
            var updatedOrAdded = 0
            for (folderPath in folderPaths) {
                val normalized = folderPath.trim().trimStart('/').trimEnd('/').replace("\\", "/")
                if (normalized.isBlank() || !SecurityEngine.isSafeRelativePath(normalized)) continue
                if (fileDao.getFileByPathInProject(projectId, normalized) == null) {
                    val dirId = ensureDirectoryRecord(normalized, projectId)
                    fileDao.insertFile(
                        FileEntity(
                            projectId = projectId,
                            directoryId = dirId,
                            name = normalized.substringAfterLast('/'),
                            path = normalized,
                            parentPath = normalized.substringBeforeLast('/', ""),
                            isFolder = true,
                            createdAt = now,
                            updatedAt = now,
                            gitStatus = GitStatus.COMMITTED.name
                        )
                    )
                    workspaceManager?.writeFile(normalized, "", true)
                }
            }

            for (item in importedFiles) {
                val normalized = item.relativePath.trim().trimStart('/').replace("\\", "/")
                if (!SecurityEngine.isSafeRelativePath(normalized)) continue
                val existing = fileDao.getFileByPathInProject(projectId, normalized)
                if (existing != null && !existing.isFolder) {
                    if (existing.content != item.content || existing.deviceUri != item.uriString) {
                        fileDao.updateContent(
                            id = existing.id,
                            content = item.content,
                            size = item.sizeBytes,
                            updatedAt = now,
                            gitStatus = if (existing.content != item.content) GitStatus.MODIFIED.name else existing.gitStatus
                        )
                        fileDao.updateDeviceUri(existing.id, item.uriString)
                        workspaceManager?.writeFile(normalized, item.content, false)
                        updatedOrAdded++
                    }
                } else if (existing == null) {
                    val parent = normalized.substringBeforeLast('/', "")
                    val name = normalized.substringAfterLast('/')
                    val dirId = if (parent.isNotBlank()) ensureDirectoryRecord(parent, projectId) else null
                    val id = fileDao.insertFile(
                        FileEntity(
                            projectId = projectId,
                            directoryId = dirId,
                            name = name,
                            path = normalized,
                            parentPath = parent,
                            isFolder = false,
                            content = item.content,
                            extension = name.substringAfterLast('.', ""),
                            size = item.sizeBytes,
                            deviceUri = item.uriString,
                            createdAt = now,
                            updatedAt = now,
                            gitStatus = GitStatus.COMMITTED.name
                        )
                    )
                    if (id > 0L) {
                        workspaceManager?.writeFile(normalized, item.content, false)
                        updatedOrAdded++
                    }
                }
            }
            projectDao?.touchProject(projectId, now)
            Result.success(updatedOrAdded)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun linkFileToDeviceUri(fileId: Long, deviceUri: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            fileDao.updateDeviceUri(fileId, deviceUri)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

package com.example.util

import android.content.Context
import com.example.data.local.FileEntity
import java.io.File

data class DiskFileSnapshot(
    val name: String,
    val path: String,
    val parentPath: String,
    val isFolder: Boolean,
    val content: String,
    val lastModified: Long
)

class DeviceWorkspaceManager(context: Context) {

    val appContext: Context = context.applicationContext

    val workspaceDir: File = File(context.filesDir, "lereon_workspace").apply {
        if (!exists()) mkdirs()
    }

    private fun resolveSafe(relativePath: String): File? {
        val clean = relativePath.trim().trimStart('/').replace("\\", "/")
        if (clean.isEmpty()) return workspaceDir
        val candidate = File(workspaceDir, clean)
        val rootCanonical = workspaceDir.canonicalFile
        val targetCanonical = candidate.canonicalFile
        return if (targetCanonical.path == rootCanonical.path ||
            targetCanonical.path.startsWith(rootCanonical.path + File.separator)
        ) {
            targetCanonical
        } else {
            null
        }
    }

    fun writeFile(relativePath: String, content: String, isFolder: Boolean): Boolean {
        return try {
            val target = resolveSafe(relativePath) ?: return false
            if (isFolder) {
                target.mkdirs()
            } else {
                target.parentFile?.let { if (!it.exists()) it.mkdirs() }
                target.writeText(content, Charsets.UTF_8)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun renamePath(oldRelativePath: String, newRelativePath: String): Boolean {
        return try {
            val src = resolveSafe(oldRelativePath) ?: return false
            val dst = resolveSafe(newRelativePath) ?: return false
            if (!src.exists()) return false
            dst.parentFile?.let { if (!it.exists()) it.mkdirs() }
            src.renameTo(dst)
        } catch (_: Exception) {
            false
        }
    }

    fun deletePath(relativePath: String): Boolean {
        return try {
            val target = resolveSafe(relativePath) ?: return false
            if (target == workspaceDir) return false
            if (target.exists()) target.deleteRecursively() else true
        } catch (_: Exception) {
            false
        }
    }

    fun syncAllToDisk(files: List<FileEntity>) {
        if (!workspaceDir.exists()) workspaceDir.mkdirs()
        files.sortedBy { if (it.isFolder) 0 else 1 }.forEach { entity ->
            writeFile(entity.path, entity.content, entity.isFolder)
        }
    }

    fun replaceWorkspaceWithFiles(files: List<FileEntity>) {
        if (!workspaceDir.exists()) {
            workspaceDir.mkdirs()
        } else {
            workspaceDir.listFiles()?.forEach { child ->
                child.deleteRecursively()
            }
        }
        syncAllToDisk(files)
    }

    fun scanDiskFiles(): List<DiskFileSnapshot> {
        if (!workspaceDir.exists()) return emptyList()
        val snapshots = mutableListOf<DiskFileSnapshot>()
        val rootPath = workspaceDir.canonicalPath

        fun walk(dir: File) {
            val children = dir.listFiles()?.sortedBy { it.name } ?: return
            for (child in children) {
                val relPath = child.canonicalPath
                    .removePrefix(rootPath)
                    .trimStart(File.separatorChar)
                    .replace(File.separatorChar, '/')
                if (relPath.isBlank()) continue
                val parent = relPath.substringBeforeLast('/', "")
                if (child.isDirectory) {
                    snapshots.add(
                        DiskFileSnapshot(
                            name = child.name,
                            path = relPath,
                            parentPath = parent,
                            isFolder = true,
                            content = "",
                            lastModified = child.lastModified()
                        )
                    )
                    walk(child)
                } else {
                    val text = if (child.length() <= 512_000L) {
                        try {
                            child.readText(Charsets.UTF_8)
                        } catch (_: Exception) {
                            ""
                        }
                    } else {
                        "// File too large to preview in editor (${child.length()} bytes)"
                    }
                    snapshots.add(
                        DiskFileSnapshot(
                            name = child.name,
                            path = relPath,
                            parentPath = parent,
                            isFolder = false,
                            content = text,
                            lastModified = child.lastModified()
                        )
                    )
                }
            }
        }

        walk(workspaceDir)
        return snapshots
    }
}

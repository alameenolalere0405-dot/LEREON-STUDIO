package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.security.SecurityEngine
import java.io.ByteArrayOutputStream

data class ImportedDeviceFile(
    val name: String,
    val relativePath: String,
    val content: String,
    val uriString: String,
    val sizeBytes: Long
)

data class DeviceTreeReadResult(
    val folderTitle: String,
    val files: List<ImportedDeviceFile>,
    val folderPaths: List<String>
)

object DeviceFileBridge {

    private val binaryExtensions = setOf(
        "png", "jpg", "jpeg", "gif", "webp", "ico", "jar", "dex", "so", "apk", "aab",
        "zip", "tar", "gz", "7z", "pdf", "mp3", "mp4", "mov", "ttf", "otf", "woff", "woff2"
    )

    private const val MAX_EDITABLE_BYTES = 512_000

    fun takePersistableReadWrite(context: Context, uri: Uri) {
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: Exception) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
                // Provider may not offer persistable permissions; immediate read/write still works
            }
        }
    }

    fun queryDisplayName(context: Context, uri: Uri): String {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)?.trim()
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "device_file.txt" } ?: "device_file.txt"
    }

    fun readSingleDocument(context: Context, uri: Uri): Result<ImportedDeviceFile> {
        return try {
            takePersistableReadWrite(context, uri)
            val name = queryDisplayName(context, uri)
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext in binaryExtensions) {
                return Result.failure(IllegalArgumentException("'$name' is a binary asset; only text/code files can be edited directly."))
            }

            val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                val baos = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                var read: Int
                while (input.read(buf).also { read = it } != -1) {
                    total += read
                    if (total > MAX_EDITABLE_BYTES) {
                        return Result.failure(IllegalArgumentException("'$name' exceeds 512 KB editable limit."))
                    }
                    baos.write(buf, 0, read)
                }
                baos.toByteArray()
            } ?: return Result.failure(IllegalStateException("Could not open selected device file."))

            val content = bytes.toString(Charsets.UTF_8)
            val safePath = name.replace("\\", "/").substringAfterLast('/')
            Result.success(
                ImportedDeviceFile(
                    name = safePath,
                    relativePath = safePath,
                    content = content,
                    uriString = uri.toString(),
                    sizeBytes = bytes.size.toLong()
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun readDocumentTree(context: Context, treeUri: Uri, maxFiles: Int = 120): Result<Pair<String, List<ImportedDeviceFile>>> {
        return readDocumentTreeWithFolders(context, treeUri, maxFiles).map { res ->
            res.folderTitle to res.files
        }
    }

    fun readDocumentTreeWithFolders(
        context: Context,
        treeUri: Uri,
        maxFiles: Int = 180
    ): Result<DeviceTreeReadResult> {
        return try {
            takePersistableReadWrite(context, treeUri)
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            val folderTitle = queryDisplayName(context, rootDocUri)
                .ifBlank { treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/') ?: "Device Folder" }

            val collected = mutableListOf<ImportedDeviceFile>()
            val collectedDirs = mutableListOf<String>()

            fun walk(parentDocId: String, currentRelDir: String) {
                if (collected.size >= maxFiles) return
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
                val projection = arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE
                )
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)

                    while (cursor.moveToNext() && collected.size < maxFiles) {
                        val docId = cursor.getString(idIdx) ?: continue
                        val name = cursor.getString(nameIdx) ?: continue
                        val mime = cursor.getString(mimeIdx) ?: ""
                        val size = if (!cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L

                        if (name.startsWith(".git") || name == "node_modules" || name == "build" || name == ".gradle") {
                            continue
                        }

                        val relPath = if (currentRelDir.isEmpty()) name else "$currentRelDir/$name"
                        if (!SecurityEngine.isSafeRelativePath(relPath)) continue

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            collectedDirs.add(relPath)
                            walk(docId, relPath)
                        } else {
                            val ext = name.substringAfterLast('.', "").lowercase()
                            if (ext in binaryExtensions || size > MAX_EDITABLE_BYTES) continue
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            val text = readTextSafely(context, docUri) ?: continue
                            collected.add(
                                ImportedDeviceFile(
                                    name = name,
                                    relativePath = relPath,
                                    content = text,
                                    uriString = docUri.toString(),
                                    sizeBytes = text.toByteArray(Charsets.UTF_8).size.toLong()
                                )
                            )
                        }
                    }
                }
            }

            walk(rootDocId, "")
            Result.success(
                DeviceTreeReadResult(
                    folderTitle = folderTitle,
                    files = collected,
                    folderPaths = collectedDirs.distinct()
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun createChildDirectoryInTree(
        context: Context,
        treeUriString: String,
        relativeDirPath: String
    ): String? {
        if (treeUriString.isBlank()) return null
        val clean = relativeDirPath.trim().trimStart('/').trimEnd('/').replace("\\", "/")
        if (clean.isBlank() || !SecurityEngine.isSafeRelativePath(clean)) return null
        return try {
            val treeUri = Uri.parse(treeUriString)
            val parentDocUri = ensureFolderChainInTree(context, treeUri, clean)
            parentDocUri?.toString()
        } catch (_: Exception) {
            null
        }
    }

    fun createChildFileInTree(
        context: Context,
        treeUriString: String,
        relativeFilePath: String,
        content: String
    ): String? {
        if (treeUriString.isBlank()) return null
        val clean = relativeFilePath.trim().trimStart('/').trimEnd('/').replace("\\", "/")
        if (clean.isBlank() || !SecurityEngine.isSafeRelativePath(clean)) return null
        return try {
            val treeUri = Uri.parse(treeUriString)
            val parentRel = clean.substringBeforeLast('/', "")
            val fileName = clean.substringAfterLast('/')
            val parentDocUri = if (parentRel.isBlank()) {
                val rootId = DocumentsContract.getTreeDocumentId(treeUri)
                DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId)
            } else {
                ensureFolderChainInTree(context, treeUri, parentRel)
            } ?: return null

            val existingChild = findChildUri(context, treeUri, DocumentsContract.getDocumentId(parentDocUri), fileName, expectDir = false)
            val targetUri = existingChild ?: DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                guessMimeType(fileName),
                fileName
            ) ?: return null

            writeTextToUri(context, targetUri.toString(), content)
            targetUri.toString()
        } catch (_: Exception) {
            null
        }
    }

    fun renameDocumentByUri(
        context: Context,
        uriString: String,
        newDisplayName: String
    ): String? {
        if (uriString.isBlank() || newDisplayName.isBlank()) return null
        return try {
            val uri = Uri.parse(uriString)
            DocumentsContract.renameDocument(context.contentResolver, uri, newDisplayName)?.toString()
        } catch (_: Exception) {
            null
        }
    }

    fun deleteDocumentByUri(
        context: Context,
        uriString: String
    ): Boolean {
        if (uriString.isBlank()) return false
        return try {
            val uri = Uri.parse(uriString)
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        } catch (_: Exception) {
            false
        }
    }

    private fun ensureFolderChainInTree(context: Context, treeUri: Uri, relativeDirPath: String): Uri? {
        var currentDocId = DocumentsContract.getTreeDocumentId(treeUri)
        var currentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, currentDocId)
        val segments = relativeDirPath.split("/").filter { it.isNotBlank() }
        for (segment in segments) {
            val existing = findChildUri(context, treeUri, currentDocId, segment, expectDir = true)
            currentDocUri = existing ?: DocumentsContract.createDocument(
                context.contentResolver,
                currentDocUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                segment
            ) ?: return null
            currentDocId = DocumentsContract.getDocumentId(currentDocUri)
        }
        return currentDocUri
    }

    private fun findChildUri(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        targetName: String,
        expectDir: Boolean
    ): Uri? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                val name = cursor.getString(nameIdx) ?: continue
                if (name == targetName) {
                    val mime = cursor.getString(mimeIdx) ?: ""
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    if (isDir == expectDir) {
                        val docId = cursor.getString(idIdx) ?: return null
                        return DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    }
                }
            }
        }
        return null
    }

    private fun guessMimeType(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "html", "htm" -> "text/html"
            "css" -> "text/css"
            "js", "mjs" -> "application/javascript"
            "json" -> "application/json"
            "md" -> "text/markdown"
            "xml" -> "application/xml"
            "py" -> "text/x-python"
            else -> "text/plain"
        }
    }

    private fun readTextSafely(context: Context, docUri: Uri): String? {
        return try {
            context.contentResolver.openInputStream(docUri)?.use { input ->
                val baos = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                var read: Int
                while (input.read(buf).also { read = it } != -1) {
                    total += read
                    if (total > MAX_EDITABLE_BYTES) return null
                    baos.write(buf, 0, read)
                }
                baos.toString("UTF-8")
            }
        } catch (_: Exception) {
            null
        }
    }

    fun writeTextToUri(context: Context, uriString: String, content: String): Boolean {
        if (uriString.isBlank()) return false
        val uri = try {
            Uri.parse(uriString)
        } catch (_: Exception) {
            return false
        }
        val modes = listOf("wt", "rwt", "w")
        for (mode in modes) {
            try {
                context.contentResolver.openOutputStream(uri, mode)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                    out.flush()
                    return true
                }
            } catch (_: Exception) {
                // Try fallback open mode
            }
        }
        return false
    }
}

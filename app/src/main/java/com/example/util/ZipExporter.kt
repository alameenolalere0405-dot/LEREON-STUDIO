package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.local.FileEntity
import com.example.security.SecurityEngine
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object ZipExporter {

    private val binaryExtensions = setOf(
        "png", "jpg", "jpeg", "gif", "webp", "ico", "jar", "dex", "so", "apk", "aab", "zip", "pdf", "mp3", "mp4", "ttf", "otf"
    )

    fun exportProjectZip(
        context: Context,
        files: List<FileEntity>,
        projectName: String = "LereonProject"
    ): File? {
        return try {
            val slug = projectName.lowercase().replace("[^a-z0-9]+".toRegex(), "_").trim('_').ifBlank { "lereon_project" }
            val cacheDir = context.cacheDir
            val zipFile = File(cacheDir, "${slug}_export.zip")
            if (zipFile.exists()) {
                zipFile.delete()
            }

            ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
                for (file in files) {
                    if (!SecurityEngine.isSafeRelativePath(file.path)) continue
                    if (file.isFolder) {
                        val dirPath = if (file.path.endsWith("/")) file.path else "${file.path}/"
                        zos.putNextEntry(ZipEntry(dirPath))
                        zos.closeEntry()
                    } else {
                        val entry = ZipEntry(file.path)
                        zos.putNextEntry(entry)
                        zos.write(file.content.toByteArray(Charsets.UTF_8))
                        zos.closeEntry()
                    }
                }
            }
            zipFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun shareProjectZip(context: Context, files: List<FileEntity>, projectName: String = "Lereon Project") {
        val zipFile = exportProjectZip(context, files, projectName) ?: return
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            zipFile
        )

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Lereon Studio Project Export: $projectName")
            putExtra(Intent.EXTRA_TEXT, "Exported workspace project archive from Lereon Studio (https://lereontech.netlify.app).")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val chooser = Intent.createChooser(intent, "Export Project Archive (.zip)").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun importZipFromUri(context: Context, uri: Uri): Result<Pair<String, List<Pair<String, String>>>> {
        return try {
            val rawName = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
                ?.replace("[^A-Za-z0-9_\\- ]+".toRegex(), " ")?.trim()
                ?.ifBlank { "Imported ZIP Project" } ?: "Imported ZIP Project"

            val importedEntries = mutableListOf<Pair<String, String>>()
            val stream = context.contentResolver.openInputStream(uri)
                ?: return Result.failure(IllegalStateException("Unable to open selected ZIP archive."))

            stream.use { input ->
                ZipInputStream(input).use { zis ->
                    val buffer = ByteArray(8192)
                    var entry: ZipEntry? = zis.nextEntry
                    while (entry != null && importedEntries.size < 120) {
                        val rawEntryPath = entry.name.trimStart('/').replace("\\", "/")
                        val ext = rawEntryPath.substringAfterLast('.', "").lowercase()
                        if (!entry.isDirectory &&
                            SecurityEngine.isSafeRelativePath(rawEntryPath) &&
                            !rawEntryPath.startsWith("__MACOSX") &&
                            !rawEntryPath.contains("/.git/") &&
                            ext !in binaryExtensions
                        ) {
                            val baos = ByteArrayOutputStream()
                            var totalRead = 0
                            var count: Int
                            while (zis.read(buffer).also { count = it } != -1) {
                                totalRead += count
                                if (totalRead > 250_000) break
                                baos.write(buffer, 0, count)
                            }
                            if (totalRead <= 250_000) {
                                importedEntries.add(rawEntryPath to baos.toString("UTF-8"))
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }

            if (importedEntries.isEmpty()) {
                return Result.failure(IllegalStateException("No readable source files found inside ZIP archive."))
            }
            Result.success(rawName to importedEntries)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

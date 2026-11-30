package com.example.deployment

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.data.local.FileEntity
import com.example.model.CodeLanguage
import com.example.quality.QualityEngine
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class DeploymentSummary(
    val projectName: String,
    val hasWebTarget: Boolean,
    val hasAndroidTarget: Boolean,
    val healthScore: Int,
    val artifactNote: String
)

object DeploymentEngine {

    fun inspectDeploymentReadiness(projectName: String, files: List<FileEntity>): DeploymentSummary {
        val sources = files.filter { !it.isFolder }
        val hasWeb = sources.any {
            it.language in setOf(CodeLanguage.HTML, CodeLanguage.CSS, CodeLanguage.JAVASCRIPT, CodeLanguage.TYPESCRIPT)
        }
        val hasAndroid = sources.any {
            it.language == CodeLanguage.KOTLIN || it.language == CodeLanguage.JAVA || it.name.contains("build.gradle")
        }
        val quality = QualityEngine.analyzeAndRunTests(sources, enableSecretGuard = true)
        val note = buildString {
            if (hasWeb) append("Web target detected (ready for standalone Netlify / GitHub Pages dist bundle). ")
            if (hasAndroid) append("Kotlin/Java files detected (Android SDK compilation requires desktop Gradle or CI; Lereon Studio installed APK can be shared directly). ")
            if (!hasWeb && !hasAndroid) append("Generic project ready for ZIP / Cloud / GitHub export.")
        }.trim()
        return DeploymentSummary(
            projectName = projectName,
            hasWebTarget = hasWeb,
            hasAndroidTarget = hasAndroid,
            healthScore = quality.healthScore,
            artifactNote = note
        )
    }

    fun buildStandaloneHtmlBundle(files: List<FileEntity>, projectName: String): String {
        val sources = files.filter { !it.isFolder }
        val htmlFile = sources.find { it.name.equals("index.html", true) }
            ?: sources.find { it.language == CodeLanguage.HTML }
        val cssContent = sources.filter { it.language == CodeLanguage.CSS }
            .joinToString("\n\n") { "/* ${it.path} */\n${it.content}" }
        val jsContent = sources.filter { it.language == CodeLanguage.JAVASCRIPT }
            .joinToString("\n\n") { "// ${it.path}\n${it.content}" }

        if (htmlFile != null) {
            var html = htmlFile.content
            if (cssContent.isNotBlank() && !html.contains("<style>")) {
                html = if (html.contains("</head>", ignoreCase = true)) {
                    html.replace("</head>", "<style>\n$cssContent\n</style>\n</head>", ignoreCase = true)
                } else {
                    "<style>\n$cssContent\n</style>\n$html"
                }
            }
            if (jsContent.isNotBlank() && !html.contains("<script>")) {
                html = if (html.contains("</body>", ignoreCase = true)) {
                    html.replace("</body>", "<script>\n$jsContent\n</script>\n</body>", ignoreCase = true)
                } else {
                    "$html\n<script>\n$jsContent\n</script>"
                }
            }
            return html
        }

        val mdOrText = sources.firstOrNull { it.language == CodeLanguage.MARKDOWN }?.content ?: ""
        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>$projectName — Lereon Web Build</title>
              <style>
                body { font-family: system-ui, sans-serif; background: #0f0f16; color: #f0f0ff; margin: 0; padding: 24px; }
                .card { max-width: 780px; margin: 0 auto; background: #181826; border: 1px solid #2b2b42; border-radius: 12px; padding: 20px; }
                pre { background: #11111a; padding: 12px; border-radius: 8px; overflow-x: auto; color: #00e5ff; }
                $cssContent
              </style>
            </head>
            <body>
              <div class="card">
                <h1>$projectName</h1>
                <p>Built and packaged with Lereon Studio 2.0 by LEREON Technologies.</p>
                ${if (mdOrText.isNotBlank()) "<pre>${mdOrText.replace("<", "&lt;")}</pre>" else ""}
              </div>
              <script>$jsContent</script>
            </body>
            </html>
        """.trimIndent()
    }

    fun exportWebDistZip(context: Context, files: List<FileEntity>, projectName: String): Result<File> {
        return try {
            val slug = projectName.lowercase().replace("[^a-z0-9]+".toRegex(), "_").trim('_').ifBlank { "web_dist" }
            val outZip = File(context.cacheDir, "${slug}_web_dist.zip")
            if (outZip.exists()) outZip.delete()

            val bundledHtml = buildStandaloneHtmlBundle(files, projectName)
            val netlifyToml = "[build]\n  publish = \".\"\n  command = \"echo Lereon Static Dist Ready\"\n"

            ZipOutputStream(FileOutputStream(outZip)).use { zos ->
                zos.putNextEntry(ZipEntry("index.html"))
                zos.write(bundledHtml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("netlify.toml"))
                zos.write(netlifyToml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                files.filter { !it.isFolder && it.name != "index.html" }.forEach { f ->
                    zos.putNextEntry(ZipEntry("src/${f.name}"))
                    zos.write(f.content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            }
            Result.success(outZip)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun shareWebDistZip(context: Context, files: List<FileEntity>, projectName: String): Result<String> {
        val zipRes = exportWebDistZip(context, files, projectName)
        val zipFile = zipRes.getOrElse { return Result.failure(it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", zipFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Lereon Web Deploy Bundle ($projectName)")
            putExtra(Intent.EXTRA_TEXT, "Upload this dist ZIP directly to Netlify Drop or GitHub Pages.")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share Web Deployment Bundle").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        return Result.success("Exported ${zipFile.name} (Netlify/GitHub Pages ready)")
    }

    fun exportBaseApkAndShare(context: Context): Result<String> {
        return try {
            val sourcePath = context.applicationInfo?.sourceDir
                ?: return Result.failure(IllegalStateException("APK source path unavailable in this environment."))
            val srcFile = File(sourcePath)
            if (!srcFile.exists()) {
                return Result.failure(IllegalStateException("Installed base APK could not be read from device."))
            }
            val outApk = File(context.cacheDir, "LereonStudio-installed.apk")
            srcFile.copyTo(outApk, overwrite = true)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outApk)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Lereon Studio Android APK")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share Lereon Studio APK").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            Result.success("Shared installed Lereon Studio APK (${outApk.length() / 1024} KB)")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportWebIdeBundleZip(
        context: Context,
        files: List<FileEntity>,
        projectName: String
    ): Result<File> {
        return try {
            val baseHtml = context.assets.open("lereon_web/index.html").bufferedReader().use { it.readText() }
            val jsonArr = org.json.JSONArray()
            files.filter { !it.isFolder && com.example.security.SecurityEngine.isSafeRelativePath(it.path) }
                .take(80)
                .forEach { f ->
                    jsonArr.put(
                        org.json.JSONObject().apply {
                            put("path", f.path)
                            put("content", f.content)
                        }
                    )
                }

            val injectedScript = if (jsonArr.length() > 0) {
                val safeJson = jsonArr.toString().replace("</script>", "<\\/script>")
                baseHtml.replace(
                    "// Optional pre-bundled workspace injected by Lereon Studio Android export:",
                    "window.__LEREON_INITIAL_FILES__ = $safeJson;\n    // Pre-bundled workspace injected by Lereon Studio Android:"
                )
            } else {
                baseHtml
            }

            val slug = projectName.lowercase().replace("[^a-z0-9]+".toRegex(), "_").trim('_').ifBlank { "lereon_web" }
            val outZip = File(context.cacheDir, "${slug}_lereon_web_studio.zip")
            if (outZip.exists()) outZip.delete()

            ZipOutputStream(FileOutputStream(outZip)).use { zos ->
                zos.putNextEntry(ZipEntry("index.html"))
                zos.write(injectedScript.toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                val readme = """
                    # Lereon Studio Web Edition
                    Open `index.html` in Chrome, Edge, Safari, or host directly on Netlify Drop (https://lereontech.netlify.app) or GitHub Pages.
                    - Click **Open PC Folder** (Chrome/Edge) to edit files on your computer with automatic save-back to disk.
                    - Or export a `.zip` and open it inside Lereon Studio Android.
                """.trimIndent()
                zos.putNextEntry(ZipEntry("README_WEB_IDE.txt"))
                zos.write(readme.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            Result.success(outZip)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun shareWebIdeBundleZip(
        context: Context,
        files: List<FileEntity>,
        projectName: String
    ): Result<String> {
        val zipFile = exportWebIdeBundleZip(context, files, projectName).getOrElse { return Result.failure(it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", zipFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Lereon Studio Web Edition (PC / Mac / Any Browser)")
            putExtra(Intent.EXTRA_TEXT, "Extract and open index.html on PC/Mac/iOS or deploy to https://lereontech.netlify.app.")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share Lereon Web IDE Bundle (.zip)").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        return Result.success("Exported ${zipFile.name} for PC / Web browsers!")
    }
}

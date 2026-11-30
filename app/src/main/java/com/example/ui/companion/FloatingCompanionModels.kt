package com.example.ui.companion

import com.example.data.local.FileEntity
import com.example.data.local.ProjectEntity
import com.example.data.local.UserSettings
import com.example.model.AiAgentAction
import com.example.model.AiProvider
import com.example.model.CodeIssue
import com.example.model.MessageSender
import com.example.security.SecurityEngine
import com.example.ui.NavigationTab
import com.example.util.AiAgentEngine

enum class CompanionContextMode(val label: String) {
    AUTO("Auto"),
    CODING("Code IDE"),
    SCENE_3D("3D Scene")
}

data class CompanionMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val sender: MessageSender,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isError: Boolean = false,
    val actions: List<AiAgentAction> = emptyList()
)

data class FloatingCompanionState(
    val isHidden: Boolean = false,
    val isExpanded: Boolean = false,
    val offsetXFraction: Float = 0.96f,
    val offsetYFraction: Float = 0.92f,
    val allowContextAccess: Boolean = false,
    val contextMode: CompanionContextMode = CompanionContextMode.AUTO,
    val messages: List<CompanionMessage> = listOf(
        CompanionMessage(
            id = "companion_welcome",
            sender = MessageSender.AI,
            text = "Ready to assist across coding and 3D scene creation. Turn on Share Context above whenever you want me to inspect your files or take direct IDE actions."
        )
    ),
    val isResponding: Boolean = false,
    val errorMessage: String? = null,
    val isProviderMissing: Boolean = false,
    val reactionPulseId: Long = 0L
)

object CompanionContextBuilder {

    private val scene3dRegex = Regex(
        """\b(THREE|three\.js|WebGL|GLSL|PerspectiveCamera|OrthographicCamera|MeshStandardMaterial|MeshPhysicalMaterial|DirectionalLight|PointLight|AmbientLight|AnimationMixer|KeyframeTrack|OrbitControls|gltf|glb|obj|shader|vertexShader|fragmentShader|requestAnimationFrame|scene\.add|geometry|mesh)\b""",
        RegexOption.IGNORE_CASE
    )

    fun clampFractionPosition(fractionX: Float, fractionY: Float): Pair<Float, Float> {
        return fractionX.coerceIn(0.02f, 0.98f) to fractionY.coerceIn(0.02f, 0.98f)
    }

    fun hasAnyConfiguredProvider(settings: UserSettings): Boolean {
        val active = settings.aiProviderEnum
        if (settings.hasUsableAuth(active)) return true
        return AiProvider.entries.any { it.requiresApiKey && settings.hasUsableAuth(it) }
    }

    fun detectIs3DWorkspace(files: List<FileEntity>, activeFile: FileEntity?): Boolean {
        val activeExt = activeFile?.extension?.lowercase().orEmpty()
        if (activeExt in setOf("glsl", "vert", "frag", "obj", "gltf", "glb")) return true
        if (activeFile != null && scene3dRegex.containsMatchIn(activeFile.content.take(3000))) {
            return true
        }
        return files.any { file ->
            !file.isFolder && (
                file.extension.lowercase() in setOf("glsl", "vert", "frag", "obj", "gltf", "glb") ||
                    scene3dRegex.containsMatchIn(file.content.take(1500))
                )
        }
    }

    fun buildCompanionSystemPrompt(
        allowContextAccess: Boolean,
        contextMode: CompanionContextMode,
        currentTab: NavigationTab,
        activeFile: FileEntity?,
        files: List<FileEntity>,
        issues: List<CodeIssue>,
        project: ProjectEntity?
    ): String {
        val basePersona = buildString {
            appendLine("You are the floating intelligent companion inside Lereon Studio (by LEREON Technologies).")
            appendLine("Respond concisely, accurately, and practically with clear formatting tailored for a compact mobile overlay.")
            appendLine("Cover two creative domains seamlessly:")
            appendLine("1) Software & Mobile/Web Coding: explain code, diagnose bugs, suggest improvements, generate clean snippets, execute Python/SQL/Kotlin/Java/JS/Shell code, run tests, manage Git, change themes/settings, and navigate Lereon Studio.")
            appendLine("2) 3D Creation & WebGL/Three.js Scenes: explain modeling tools, topology, PBR materials, lighting rigs, cameras, keyframe animation, scene composition, shaders, and object/workflow troubleshooting.")
        }

        if (!allowContextAccess) {
            return buildString {
                append(basePersona)
                appendLine()
                appendLine("PRIVACY BOUNDARY: Workspace file and project inspection permission is OFF.")
                appendLine("Do NOT claim to read the user's files, project names, or secrets. Ask the user to enable the Share Context toggle if workspace inspection or file actions are needed.")
                if (contextMode == CompanionContextMode.SCENE_3D) {
                    appendLine("Current focus mode: 3D Scene & Modeling Assistant.")
                } else if (contextMode == CompanionContextMode.CODING) {
                    appendLine("Current focus mode: Code IDE & Debugging Assistant.")
                }
            }
        }

        val is3D = when (contextMode) {
            CompanionContextMode.SCENE_3D -> true
            CompanionContextMode.CODING -> false
            CompanionContextMode.AUTO -> detectIs3DWorkspace(files, activeFile)
        }

        return buildString {
            append(basePersona)
            appendLine()
            appendLine("USER-GRANTED WORKSPACE CONTEXT:")
            appendLine("- Active Studio Screen: ${currentTab.label}")
            appendLine("- Project: ${SecurityEngine.redactSecrets(project?.name ?: "Scratch Workspace")}")
            appendLine("- Workspace Mode: ${if (is3D) "3D Creation / WebGL Scene" else "Software Development IDE"}")

            val sourceFiles = files.filter { !it.isFolder }
            appendLine("- Total Workspace Files: ${sourceFiles.size}")
            if (sourceFiles.isNotEmpty()) {
                val previewPaths = sourceFiles.take(12).joinToString(", ") { it.path }
                appendLine("- Key Paths: ${SecurityEngine.redactSecrets(previewPaths)}")
            }

            if (activeFile != null && !activeFile.isFolder) {
                val scrubbedSnippet = SecurityEngine.redactSecrets(activeFile.content.take(2800))
                appendLine("- Selected File: ${activeFile.path} (${activeFile.extension.ifBlank { "text" }})")
                appendLine("```${activeFile.extension}")
                appendLine(scrubbedSnippet)
                appendLine("```")
            } else {
                appendLine("- Selected File: None currently open.")
            }

            if (issues.isNotEmpty()) {
                appendLine("- Detected Diagnostics (${issues.size}):")
                issues.take(6).forEach { issue ->
                    appendLine("  • [${issue.severity}] ${issue.filePath}:${issue.lineNumber} - ${SecurityEngine.redactSecrets(issue.message)}")
                }
            }

            appendLine()
            appendLine(AiAgentEngine.toolCatalogDocumentation)
        }
    }
}

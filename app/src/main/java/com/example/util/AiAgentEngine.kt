package com.example.util

import com.example.ai.AgentRole
import com.example.ai.CodebaseIntelligence
import com.example.data.local.FileEntity
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectMemoryEntity
import com.example.model.AiActionType
import com.example.model.AiAgentAction
import com.example.model.CodeIssue
import com.example.quality.QualityEngine

object AiAgentEngine {

    private val actionRegex = Regex(
        """<lereon_action\s+([^>]*?)(?:/>|>([\s\S]*?)</lereon_action>)""",
        RegexOption.IGNORE_CASE
    )
    private val attrRegex = Regex("""(\w+)\s*=\s*"([^"]*)"""")

    fun scanWorkspaceIssues(files: List<FileEntity>, enableSecretGuard: Boolean = true): List<CodeIssue> {
        return QualityEngine.analyzeAndRunTests(files, enableSecretGuard).issues
    }

    val toolCatalogDocumentation: String = """
Embed structured `<lereon_action ...>` tags in your reply so Lereon Studio can execute any IDE action directly:
1) Write / update a file with complete code:
<lereon_action type="write_file" path="src/app.py" summary="Update app.py">...complete code...</lereon_action>
2) Create a new file or folder:
<lereon_action type="create_file" path="src/utils.py" summary="Create utils.py">...complete code...</lereon_action>
<lereon_action type="create_folder" path="src/helpers" summary="Create helpers folder" />
3) Rename or delete a file (delete_file asks confirmation):
<lereon_action type="rename_file" path="src/old.py" target="new.py" summary="Rename old.py to new.py" />
<lereon_action type="delete_file" path="src/OldFile.kt" summary="Remove unused file"></lereon_action>
4) Format a file or run Search & Replace:
<lereon_action type="format_file" path="src/app.py" summary="Format app.py" />
<lereon_action type="search_replace" path="ALL" find="oldName" replace="newName" summary="Rename symbol across project" />
5) Execute code on-device (Python 3, SQLite SQL, Kotlin, Java, JS/TS, Shell, JSON) or open Live Preview:
<lereon_action type="run_file" path="src/main.py" summary="Run main.py on-device" />
<lereon_action type="run_command" summary="Run terminal command">python3 src/main.py</lereon_action>
<lereon_action type="run_tests" summary="Run workspace problems & quality suite" />
<lereon_action type="open_preview" path="index.html" summary="Open Live Run & Web Preview" />
6) Git version control:
<lereon_action type="git_stage" summary="Stage all workspace changes" />
<lereon_action type="git_commit" summary="Fix bugs and add tests" />
<lereon_action type="git_create_branch" target="feature/runtime" summary="Create & switch branch" />
<lereon_action type="git_switch_branch" target="main" summary="Switch to main branch" />
<lereon_action type="git_push" summary="Push commits to remote" />
7) IDE Navigation, Themes, Settings, Projects & Panels:
<lereon_action type="open_file" path="src/main.py" summary="Open main.py in Editor" />
<lereon_action type="switch_tab" target="EDITOR" summary="Open Editor tab (PROJECTS|EDITOR|EXPLORER|GIT|AI|TERMINAL)" />
<lereon_action type="change_theme" preset="Dracula" summary="Switch theme (Metallic Cobalt, Cyberpunk Dark, Sakura Blossom, Dracula, Monokai Pro, Nordic Frost, Clean Pearl White, VS Code Dark)" />
<lereon_action type="update_setting" key="font_size" value="15" summary="Update setting (font_size, word_wrap, line_numbers, auto_save, auto_apply, code_folding)" />
<lereon_action type="create_project" name="AnalyticsApp" template="Python" summary="Create new Python project" />
<lereon_action type="switch_project" target="Lereon Studio Project" summary="Open existing project" />
<lereon_action type="open_dialog" target="RUN_CONSOLE" summary="Open panel (RUN_CONSOLE|SETTINGS|QUALITY|SEARCH|COMMAND_PALETTE|EXTENSIONS|GITHUB|DEPLOY|DEV_TOOLS|SYMBOL_OUTLINE|SNIPPETS)" />
    """.trimIndent()

    fun buildWorkspaceSystemContext(
        files: List<FileEntity>,
        activeFile: FileEntity?,
        issues: List<CodeIssue>,
        role: AgentRole = AgentRole.GENERAL,
        project: ProjectEntity? = null,
        memory: ProjectMemoryEntity? = null
    ): String {
        val intelReport = CodebaseIntelligence.analyzeProject(
            project = project,
            files = files,
            memory = memory,
            issues = issues
        )
        val treeSummary = files.take(50).joinToString("\n") { f ->
            if (f.isFolder) "- [DIR] ${f.path}" else "- ${f.path} (${f.size} bytes, ${f.gitStatus})"
        }
        val activeSnippet = if (activeFile != null && !activeFile.isFolder) {
            val numbered = activeFile.content.lines().take(250).mapIndexed { i, line ->
                "${i + 1}: $line"
            }.joinToString("\n")
            "\nACTIVE FILE (${activeFile.path}):\n```${activeFile.extension}\n$numbered\n```\n"
        } else ""

        val issuesSummary = if (issues.isNotEmpty()) {
            "\nDETECTED WORKSPACE DIAGNOSTICS:\n" + issues.take(20).joinToString("\n") {
                "- [${it.severity}] ${it.filePath}:${it.lineNumber}: ${it.message}"
            } + "\n"
        } else {
            "\nDETECTED WORKSPACE DIAGNOSTICS: None.\n"
        }

        return """
You are Lereon Studio AI Agent (${role.displayName}), built by LEREON Technologies.
ROLE DIRECTIVE: ${role.promptDirective}
You have full control over Lereon Studio: you can read/write/create/rename/delete/format files, create folders, search & replace, run Python/SQL/Kotlin/Java/JS/TS/Shell code on-device, run quality tests, manage Git branches/commits/push, switch IDE tabs, change app themes & settings, create/switch projects, and open IDE panels.

${intelReport.formattedSummary}

WORKSPACE FILES:
$treeSummary
$activeSnippet$issuesSummary
$toolCatalogDocumentation

Always provide COMPLETE working file contents inside write_file / create_file actions (never placeholders or ellipsis), and explain clearly what you changed or executed.
        """.trimIndent()
    }

    fun parseActions(rawResponse: String): List<AiAgentAction> {
        val actions = mutableListOf<AiAgentAction>()
        for (match in actionRegex.findAll(rawResponse)) {
            val attrsRaw = match.groupValues[1]
            val body = match.groupValues.getOrElse(2) { "" }.trim('\n', '\r')
            val attrs = mutableMapOf<String, String>()
            for (attr in attrRegex.findAll(attrsRaw)) {
                attrs[attr.groupValues[1].lowercase()] = attr.groupValues[2]
            }
            val typeStr = attrs["type"]?.lowercase() ?: continue
            val actionType = when (typeStr) {
                "write_file", "edit_file", "fix_file" -> AiActionType.WRITE_FILE
                "create_file", "new_file" -> AiActionType.CREATE_FILE
                "create_folder", "mkdir", "new_folder" -> AiActionType.CREATE_FOLDER
                "rename_file", "rename" -> AiActionType.RENAME_FILE
                "delete_file" -> AiActionType.DELETE_FILE
                "format_file", "format" -> AiActionType.FORMAT_FILE
                "search_replace", "replace" -> AiActionType.SEARCH_REPLACE
                "run_file", "execute_file", "run_python", "run_code" -> AiActionType.RUN_FILE
                "run_command", "terminal", "shell" -> AiActionType.RUN_COMMAND
                "run_tests", "quality_suite", "scan_issues" -> AiActionType.RUN_TESTS
                "open_preview", "preview" -> AiActionType.OPEN_PREVIEW
                "git_stage", "git_add" -> AiActionType.GIT_STAGE_ALL
                "git_commit", "commit" -> AiActionType.GIT_COMMIT
                "git_create_branch", "create_branch" -> AiActionType.GIT_CREATE_BRANCH
                "git_switch_branch", "switch_branch", "git_checkout" -> AiActionType.GIT_SWITCH_BRANCH
                "git_push" -> AiActionType.GIT_PUSH
                "open_file" -> AiActionType.OPEN_FILE
                "switch_tab", "navigate" -> AiActionType.SWITCH_TAB
                "change_theme", "set_theme" -> AiActionType.CHANGE_THEME
                "update_setting", "set_setting" -> AiActionType.UPDATE_SETTING
                "create_project", "new_project" -> AiActionType.CREATE_PROJECT
                "switch_project", "open_project" -> AiActionType.SWITCH_PROJECT
                "open_dialog", "open_panel" -> AiActionType.OPEN_DIALOG
                else -> continue
            }

            val resolvedPath = attrs["path"]
                ?: attrs["name"]
                ?: attrs["target"]
                ?: ""
            val resolvedContent = if (body.isNotBlank()) body else {
                attrs["target"] ?: attrs["preset"] ?: attrs["value"] ?: ""
            }
            val defaultSummary = "${actionType.label}: ${resolvedPath.ifBlank { resolvedContent.take(40) }}".trimEnd(':', ' ')

            actions.add(
                AiAgentAction(
                    type = actionType,
                    targetPath = resolvedPath,
                    content = resolvedContent,
                    summary = attrs["summary"] ?: defaultSummary,
                    requiresConfirmation = actionType in setOf(AiActionType.DELETE_FILE, AiActionType.RUN_COMMAND),
                    metadata = attrs
                )
            )
        }
        return actions
    }

    fun formatResponseForDisplay(rawResponse: String): String {
        return actionRegex.replace(rawResponse) { match ->
            val attrsRaw = match.groupValues[1]
            val body = match.groupValues.getOrElse(2) { "" }.trim()
            val attrs = mutableMapOf<String, String>()
            for (attr in attrRegex.findAll(attrsRaw)) {
                attrs[attr.groupValues[1].lowercase()] = attr.groupValues[2]
            }
            val typeStr = attrs["type"]?.lowercase() ?: ""
            val path = attrs["path"] ?: attrs["target"] ?: attrs["name"] ?: ""
            val summary = attrs["summary"] ?: ""
            when (typeStr) {
                "write_file", "edit_file", "fix_file", "create_file", "new_file" -> {
                    val ext = path.substringAfterLast('.', "")
                    "\n**Action (`$typeStr` -> `$path`)** ${if (summary.isNotBlank()) "— $summary" else ""}\n```$ext\n$body\n```\n"
                }
                "run_command", "terminal", "shell" -> {
                    "\n**Terminal Command**: `$body`\n"
                }
                "run_file", "execute_file", "run_python", "run_code" -> {
                    "\n**Run File**: `$path` ${if (summary.isNotBlank()) "— $summary" else ""}\n"
                }
                else -> {
                    if (summary.isNotBlank()) "\n**Action**: $summary\n" else ""
                }
            }
        }.trim()
    }
}

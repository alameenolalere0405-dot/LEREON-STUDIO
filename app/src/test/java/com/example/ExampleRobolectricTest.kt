package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.FileEntity
import com.example.data.repository.FileRepository
import com.example.model.CodeLanguage
import com.example.util.CodeFoldingEngine
import com.example.util.SyntaxVisualTransformation
import com.example.util.ZipExporter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var database: AppDatabase
    private lateinit var repository: FileRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = FileRepository(
            database.fileDao(),
            database.gitCommitDao(),
            database.gitBranchDao(),
            database.chatMessageDao(),
            workspaceManager = null,
            projectDao = database.projectDao(),
            directoryDao = database.directoryDao(),
            fileHistoryDao = database.fileHistoryDao(),
            projectMemoryDao = database.projectMemoryDao(),
            deletedProjectDao = database.deletedProjectDao()
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Lereon Studio", appName)
    }

    @Test
    fun `test file CRUD operations in Room`() = runBlocking {
        // Create file
        val createResult = repository.createFile("TestFile.kt", "", false, "val greeting = \"hello\"")
        assertTrue(createResult.isSuccess)
        val created = createResult.getOrNull()
        assertNotNull(created)
        assertEquals("TestFile.kt", created?.name)

        // Read all files
        val files = repository.allFiles.first()
        assertEquals(1, files.size)

        // Update content
        repository.updateContent(created!!.id, "val greeting = \"updated\"")
        val updated = repository.getFileById(created.id)
        assertEquals("val greeting = \"updated\"", updated?.content)

        // Rename file
        repository.renameFile(created.id, "RenamedFile.kt")
        val renamed = repository.getFileById(created.id)
        assertEquals("RenamedFile.kt", renamed?.name)

        // Delete file
        repository.deleteFile(created.id)
        val remaining = repository.allFiles.first()
        assertTrue(remaining.isEmpty())
    }

    @Test
    fun `test git staging and commit workflow`() = runBlocking {
        val createResult = repository.createFile("Feature.kt", "", false, "fun feature() = true")
        assertTrue(createResult.isSuccess)
        val created = createResult.getOrNull()!!

        // Initially untracked
        val unstaged = repository.unstagedChanges.first()
        assertEquals(1, unstaged.size)

        // Stage file
        repository.stageFile(created.id)
        val staged = repository.stagedFiles.first()
        assertEquals(1, staged.size)

        // Commit staged
        val commitResult = repository.commitStaged("Add Feature", "LEREON Technologies")
        assertTrue(commitResult.isSuccess)

        // Verify commit log
        val commits = repository.gitCommits.first()
        assertEquals(1, commits.size)
        assertEquals("Add Feature", commits[0].message)
        assertEquals("LEREON Technologies", commits[0].author)
    }

    @Test
    fun `test code folding engine detects regions`() {
        val lines = listOf(
            "class MyComponent {",
            "    fun doAction() {",
            "        println(\"action\")",
            "    }",
            "}"
        )
        val regions = CodeFoldingEngine.findFoldRegions(lines, CodeLanguage.KOTLIN)
        assertTrue(regions.isNotEmpty())
        val classRegion = regions.find { it.startLine == 1 }
        assertNotNull(classRegion)
        assertEquals(5, classRegion?.endLine)
    }

    @Test
    fun `test syntax highlighter transformation`() {
        val sampleCode = androidx.compose.ui.text.AnnotatedString("fun main() { val msg = \"hello\" }")
        val highlighter = SyntaxVisualTransformation(
            language = CodeLanguage.KOTLIN,
            searchQuery = "hello"
        )
        val transformed = highlighter.filter(sampleCode)
        assertNotNull(transformed)
        assertEquals(sampleCode.text, transformed.text.text)
        assertTrue(transformed.text.spanStyles.isNotEmpty())
    }

    @Test
    fun `test zip exporter creates archive`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val files = listOf(
            FileEntity(
                name = "index.html",
                path = "index.html",
                parentPath = "",
                isFolder = false,
                content = "<h1>Hello Lereon</h1>"
            )
        )
        val zipFile = ZipExporter.exportProjectZip(context, files)
        assertNotNull(zipFile)
        assertTrue(zipFile!!.exists())
        assertTrue(zipFile.length() > 0)
    }

    @Test
    fun `test git branch operations in Room`() = runBlocking {
        // Create initial branch
        val branchResult = repository.createBranch("develop")
        assertTrue(branchResult.isSuccess)
        val developBranch = branchResult.getOrNull()
        assertNotNull(developBranch)
        assertEquals("develop", developBranch?.name)
        assertTrue(developBranch!!.isCurrent)

        // Verify current branch
        val currentBranch = repository.getCurrentBranch()
        assertEquals("develop", currentBranch?.name)

        // Create feature branch
        repository.createBranch("feature/auth")
        val allBranches = repository.allBranches.first()
        assertTrue(allBranches.any { it.name == "feature/auth" })

        // Switch branch back to develop
        val switchResult = repository.switchBranch("develop")
        assertTrue(switchResult.isSuccess)
        val activeBranch = repository.getCurrentBranch()
        assertEquals("develop", activeBranch?.name)

        // Delete feature branch
        repository.deleteBranch("feature/auth")
        val remaining = repository.allBranches.first()
        assertTrue(remaining.none { it.name == "feature/auth" })
    }

    @Test
    fun `test AI chat message persistence in Room`() = runBlocking {
        val provider = "GROQ"
        repository.saveChatMessage(provider, "USER", "How to optimize Room in Android?", "llama-3.3-70b-versatile")
        repository.saveChatMessage(provider, "AI", "Use indices and transactions.", "llama-3.3-70b-versatile")

        val messages = repository.getChatMessagesSnapshot(provider)
        assertEquals(2, messages.size)
        assertEquals("How to optimize Room in Android?", messages[0].text)
        assertEquals("USER", messages[0].sender)
        assertEquals("Use indices and transactions.", messages[1].text)
        assertEquals("AI", messages[1].sender)

        // Clear messages for provider
        repository.clearChatMessages(provider)
        val cleared = repository.getChatMessagesSnapshot(provider)
        assertTrue(cleared.isEmpty())
    }

    @Test
    fun `test project search and replace operations`() = runBlocking {
        val file1 = repository.createFile("Service.kt", "", false, "fun computeValue(): Int = 42").getOrNull()!!
        val file2 = repository.createFile("Utils.kt", "", false, "val defaultValue = 42").getOrNull()!!

        // Single file replace
        val singleReplace = repository.replaceInSingleFile(file1.id, "42", "100", false, false)
        assertTrue(singleReplace.isSuccess)
        val updatedFile1 = repository.getFileById(file1.id)
        assertEquals("fun computeValue(): Int = 100", updatedFile1?.content)

        // All files replace
        val allReplace = repository.replaceInAllFiles("100", "999", false, false, "")
        assertTrue(allReplace.isSuccess)
        val (filesChanged, totalOccurrences) = allReplace.getOrNull()!!
        assertEquals(1, filesChanged)
        assertEquals(1, totalOccurrences)

        val finalFile1 = repository.getFileById(file1.id)
        assertEquals("fun computeValue(): Int = 999", finalFile1?.content)
    }

    @Test
    fun `test Groq AI provider configuration`() {
        val groq = com.example.model.AiProvider.GROQ
        assertEquals("Groq Cloud (Ultra Fast)", groq.displayName)
        assertEquals("https://api.groq.com/openai/v1", groq.defaultBaseUrl)
        assertTrue(groq.recommendedModels.contains("qwen/qwen3.8-27b"))
        assertTrue(groq.recommendedModels.contains("openai/gpt-oss-120b"))
    }

    @Test
    fun `test cloud sync preferences in SettingsDataStore`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dataStore = com.example.data.local.SettingsDataStore(context)

        dataStore.updateCloudSyncPreferences(
            autoSync = true,
            provider = "Dropbox",
            endpoint = "/Apps/LereonStudio/backup",
            intervalMinutes = 30,
            wifiOnly = true
        )

        val settings = dataStore.settingsFlow.first()
        assertTrue(settings.cloudAutoSync)
        assertEquals("Dropbox", settings.cloudProvider)
        assertEquals("/Apps/LereonStudio/backup", settings.cloudEndpointUrl)
        assertEquals(30, settings.cloudSyncIntervalMinutes)
        assertTrue(settings.syncOnWifiOnly)
    }

    @Test
    fun `test SyncManager manual sync simulation`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val syncManager = com.example.util.SyncManager(context)
        val testFiles = listOf(
            FileEntity(name = "App.kt", path = "App.kt", parentPath = "", isFolder = false, content = "fun main() {}")
        )

        val result = syncManager.triggerManualSync("Google Drive", testFiles)
        assertTrue(result.isSuccess)
        val status = syncManager.syncStatus.value
        assertFalse(status.isSyncing)
        assertEquals(0, status.dirtyFilesCount)
        assertTrue(status.statusMessage.contains("Google Drive"))
    }

    @Test
    fun `test file search filtering on Room database files`() = runBlocking {
        repository.createFile("HomeScreen.kt", "", false, "class HomeScreen")
        repository.createFile("ProfileScreen.kt", "", false, "class ProfileScreen")
        repository.createFile("Styles.css", "", false, "body {}")

        val allFiles = repository.allFiles.first()
        assertEquals(3, allFiles.size)

        // Filter query "Screen"
        val query = "Screen"
        val filtered = allFiles.filter { it.name.contains(query, ignoreCase = true) }
        assertEquals(2, filtered.size)
        assertTrue(filtered.any { it.name == "HomeScreen.kt" })
        assertTrue(filtered.any { it.name == "ProfileScreen.kt" })
        assertTrue(filtered.none { it.name == "Styles.css" })
    }

    @Test
    fun `test automatic device workspace persistence on edits`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val workspaceManager = com.example.util.DeviceWorkspaceManager(context)
        val diskRepo = FileRepository(
            database.fileDao(),
            database.gitCommitDao(),
            database.gitBranchDao(),
            database.chatMessageDao(),
            workspaceManager
        )

        val created = diskRepo.writeOrCreateFileByPath("src/Helper.kt", "fun help() = 1").getOrNull()!!
        val diskFile = java.io.File(workspaceManager.workspaceDir, "src/Helper.kt")
        assertTrue(diskFile.exists())
        assertEquals("fun help() = 1", diskFile.readText())

        diskRepo.updateContent(created.id, "fun help() = 2")
        assertEquals("fun help() = 2", diskFile.readText())

        diskRepo.deleteFile(created.id)
        assertFalse(diskFile.exists())
    }

    @Test
    fun `test real TerminalExecutor process streaming`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val workspaceManager = com.example.util.DeviceWorkspaceManager(context)
        val executor = com.example.util.TerminalExecutor(workspaceManager.workspaceDir)
        val outputs = mutableListOf<com.example.model.TerminalLine>()

        executor.executeProcess("echo lereon_process_ok").collect { line ->
            outputs.add(line)
        }
        assertTrue(outputs.any { it.text.contains("lereon_process_ok") })
    }

    @Test
    fun `test SettingsDataStore persists sync state and ai auto-apply`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dataStore = com.example.data.local.SettingsDataStore(context)

        dataStore.updateSyncState(
            timestamp = 1700000000000L,
            statusMessage = "Synchronized 5 files",
            syncedFilesCount = 5,
            succeeded = true
        )
        dataStore.updateAiAutoApply(false)

        val loaded = dataStore.settingsFlow.first()
        assertEquals(1700000000000L, loaded.lastSyncTimestamp)
        assertEquals("Synchronized 5 files", loaded.lastSyncStatusMessage)
        assertEquals(5, loaded.lastSyncedFilesCount)
        assertTrue(loaded.lastSyncSucceeded)
        assertFalse(loaded.aiAutoApplyEnabled)
    }

    @Test
    fun `test AiAgentEngine detects code issues and parses actions`() {
        val buggyFile = FileEntity(
            id = 1L,
            name = "Broken.kt",
            path = "src/Broken.kt",
            parentPath = "src",
            isFolder = false,
            extension = "kt",
            content = "fun broken() {\n    // TODO: finish\n"
        )
        val issues = com.example.util.AiAgentEngine.scanWorkspaceIssues(listOf(buggyFile))
        assertTrue(issues.any { it.message.contains("unclosed") })
        assertTrue(issues.any { it.message.contains("TODO") })

        val aiReply = """
            I fixed Broken.kt:
            <lereon_action type="write_file" path="src/Broken.kt" summary="Close brace">
            fun fixed() {
                println("ok")
            }
            </lereon_action>
            <lereon_action type="run_command" summary="List files">ls -la</lereon_action>
        """.trimIndent()

        val actions = com.example.util.AiAgentEngine.parseActions(aiReply)
        assertEquals(2, actions.size)
        assertEquals(com.example.model.AiActionType.WRITE_FILE, actions[0].type)
        assertEquals("src/Broken.kt", actions[0].targetPath)
        assertTrue(actions[0].content.contains("fun fixed()"))
        assertEquals(com.example.model.AiActionType.RUN_COMMAND, actions[1].type)
        assertEquals("ls -la", actions[1].content)
    }

    @Test
    fun `test Room project and directory schema with file relations`() = runBlocking {
        repository.seedDefaultProjectIfEmpty()

        val activeProject = repository.activeProject.first()
        assertNotNull(activeProject)
        assertEquals("Lereon Studio Project", activeProject?.name)
        assertEquals("main", activeProject?.activeBranch)

        val dirs = repository.allDirectories.first()
        assertTrue(dirs.any { it.path == "src" && it.projectId == activeProject?.id })

        // Create nested file inside new directory; repository auto-creates DirectoryEntity
        val nestedResult = repository.writeOrCreateFileByPath("app/utils/MathUtils.kt", "fun add(a: Int, b: Int) = a + b")
        assertTrue(nestedResult.isSuccess)
        val nestedFile = nestedResult.getOrNull()!!
        assertEquals(activeProject?.id, nestedFile.projectId)
        assertNotNull(nestedFile.directoryId)

        val updatedDirs = repository.allDirectories.first()
        assertTrue(updatedDirs.any { it.path == "app" })
        assertTrue(updatedDirs.any { it.path == "app/utils" })

        // Deleting project cascades to directories via ForeignKey.CASCADE
        database.projectDao().deleteProjectById(activeProject!!.id)
        val remainingDirs = repository.allDirectories.first()
        assertTrue(remainingDirs.isEmpty())
    }

    @Test
    fun `test Highlights library syntax highlighting for Kotlin Java and Python`() {
        val ktCode = "package com.lereon\nfun greet(name: String): Int {\n    // comment\n    return 42\n}"
        val ktTransformed = SyntaxVisualTransformation(CodeLanguage.KOTLIN)
            .filter(androidx.compose.ui.text.AnnotatedString(ktCode))
        assertEquals(ktCode, ktTransformed.text.text)
        assertTrue(ktTransformed.text.spanStyles.isNotEmpty())
        assertTrue(ktTransformed.text.spanStyles.all { span ->
            span.item.color == androidx.compose.ui.graphics.Color.Unspecified || span.item.color.alpha > 0f
        })

        val javaCode = "public class Main {\n    public static void main(String[] args) {\n        String s = \"hi\";\n    }\n}"
        val javaTransformed = SyntaxVisualTransformation(CodeLanguage.JAVA)
            .filter(androidx.compose.ui.text.AnnotatedString(javaCode))
        assertEquals(javaCode, javaTransformed.text.text)
        assertTrue(javaTransformed.text.spanStyles.isNotEmpty())

        val pyCode = "# Python test\ndef compute(x):\n    msg = \"lereon\"\n    return x + 1\n"
        val pyTransformed = SyntaxVisualTransformation(CodeLanguage.PYTHON)
            .filter(androidx.compose.ui.text.AnnotatedString(pyCode))
        assertEquals(pyCode, pyTransformed.text.text)
        assertTrue(pyTransformed.text.spanStyles.isNotEmpty())
    }

    @Test
    fun `test code folding VisualTransformation preserves monotonic OffsetMapping`() {
        val code = listOf(
            "package com.lereon",
            "fun firstBlock() {",
            "    val a = 1",
            "    val b = 2",
            "}",
            "fun secondBlock() {",
            "    println(\"ok\")",
            "}"
        ).joinToString("\n")

        val regions = CodeFoldingEngine.findFoldRegions(code.split("\n"), CodeLanguage.KOTLIN)
        val transformation = SyntaxVisualTransformation(
            language = CodeLanguage.KOTLIN,
            collapsedStartLines = setOf(2),
            foldRegions = regions
        )
        val result = transformation.filter(androidx.compose.ui.text.AnnotatedString(code))

        assertTrue(result.text.text.contains("⋯ [3 lines]"))
        assertFalse(result.text.text.contains("val a = 1"))
        assertTrue(result.text.text.contains("fun secondBlock()"))

        val mapping = result.offsetMapping
        assertEquals(0, mapping.originalToTransformed(0))
        assertEquals(result.text.length, mapping.originalToTransformed(code.length))
        assertEquals(0, mapping.transformedToOriginal(0))
        assertEquals(code.length, mapping.transformedToOriginal(result.text.length))

        var prevTrans = -1
        for (o in 0..code.length) {
            val t = mapping.originalToTransformed(o)
            assertTrue("origToTrans must be in bounds at $o", t in 0..result.text.length)
            assertTrue("origToTrans must be monotonic at $o", t >= prevTrans)
            prevTrans = t
        }

        var prevOrig = -1
        for (t in 0..result.text.length) {
            val o = mapping.transformedToOriginal(t)
            assertTrue("transToOrig must be in bounds at $t", o in 0..code.length)
            assertTrue("transToOrig must be monotonic at $t", o >= prevOrig)
            prevOrig = o
        }
    }

    @Test
    fun `test FirestoreMapper generates rule-compliant profile feedback and admin maps`() {
        val profileMap = com.example.data.remote.FirestoreMapper.toUserProfileCreateMap(
            uid = "uid_123",
            displayName = "Tawa Dev",
            email = "tawa@lereon.dev",
            photoURL = "https://avatars.githubusercontent.com/u/123?v=4",
            authProvider = "github",
            githubUsername = "tawadev",
            role = "developer",
            status = "active",
            fileCount = 7
        )
        assertEquals(
            setOf(
                "uid", "displayName", "email", "photoURL", "authProvider", "githubUsername",
                "role", "status", "fileCount", "lastLogin", "lastLoginAt", "updatedAt"
            ),
            profileMap.keys
        )
        assertEquals("https://avatars.githubusercontent.com/u/123?v=4", profileMap["photoURL"])
        assertEquals("github", profileMap["authProvider"])
        assertEquals("tawadev", profileMap["githubUsername"])
        assertEquals("developer", profileMap["role"])
        assertEquals("active", profileMap["status"])

        val mergeMap = com.example.data.remote.FirestoreMapper.toUserProfileOwnerUpdateMap(
            uid = "uid_123",
            displayName = "Tawa Dev",
            email = "tawa@lereon.dev",
            photoURL = "https://avatars.githubusercontent.com/u/123?v=4",
            authProvider = "github",
            githubUsername = "tawadev",
            fileCount = 7
        )
        assertEquals("uid_123", mergeMap["uid"])
        assertEquals("https://avatars.githubusercontent.com/u/123?v=4", mergeMap["photoURL"])
        assertTrue(mergeMap.containsKey("lastLogin"))

        val feedbackMap = com.example.data.remote.FirestoreMapper.toFeedbackCreateMap(
            userId = "uid_123",
            userEmail = "tawa@lereon.dev",
            userName = "Tawa",
            category = "AUTH",
            message = "Need GitHub OAuth setup tip"
        )
        assertEquals("OPEN", feedbackMap["status"])
        assertEquals("", feedbackMap["adminReply"])
        assertEquals("AUTH", feedbackMap["category"])

        val configMap = com.example.data.remote.FirestoreMapper.toAdminConfigMap(
            maintenanceMode = true,
            maintenanceMessage = "Upgrading cluster",
            recommendedGeminiModel = "gemini-3.8-flash",
            githubLoginGuideEnabled = true,
            emailLoginGuideEnabled = true,
            updatedByUid = "admin_1"
        )
        assertEquals(true, configMap["maintenanceMode"])
        assertEquals("admin_1", configMap["updatedByUid"])
    }

    @Test
    fun `test SettingsDataStore persists onboarding and GitHub account state`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dataStore = com.example.data.local.SettingsDataStore(context)

        dataStore.setOnboardingCompleted(true)
        dataStore.updateGitHubAccount(
            token = "ghp_test_token_123",
            username = "lereon_dev",
            avatarUrl = "https://avatars.githubusercontent.com/u/1"
        )
        dataStore.updateLastAuthProvider("github")

        val loaded = dataStore.settingsFlow.first()
        assertTrue(loaded.hasCompletedOnboarding)
        assertEquals("ghp_test_token_123", loaded.githubAccessToken)
        assertEquals("lereon_dev", loaded.githubUsername)
        assertEquals("github", loaded.lastAuthProvider)

        dataStore.clearGitHubAccount()
        val cleared = dataStore.settingsFlow.first()
        assertEquals("", cleared.githubAccessToken)
        assertEquals("", cleared.githubUsername)
    }

    @Test
    fun `test multi-project dashboard CRUD and directory expand persistence in Room`() = runBlocking {
        // Seed initial default project
        repository.seedDefaultProjectIfEmpty()
        val firstProject = repository.activeProject.first()
        assertNotNull(firstProject)

        // Create second project with Python template
        val createResult = repository.createProject(
            name = "DataPipeline",
            description = "Python ETL",
            template = "Python Script"
        )
        assertTrue(createResult.isSuccess)
        val secondProject = createResult.getOrNull()!!
        assertEquals("DataPipeline", secondProject.name)
        assertTrue(secondProject.isActive)

        // Verify both projects allow the exact same relative file path without collision
        val fileInSecond = repository.writeOrCreateFileByPath("src/shared/Config.kt", "val env = \"prod\"")
        assertTrue(fileInSecond.isSuccess)

        repository.openProject(firstProject!!.id)
        val fileInFirst = repository.writeOrCreateFileByPath("src/shared/Config.kt", "val env = \"dev\"")
        assertTrue(fileInFirst.isSuccess)
        assertEquals("val env = \"dev\"", repository.getFileByPath("src/shared/Config.kt")?.content)

        // Switch back to second project and verify isolated content
        repository.openProject(secondProject.id)
        assertEquals("val env = \"prod\"", repository.getFileByPath("src/shared/Config.kt")?.content)

        // Persist directory collapse & expand state in Room
        repository.setDirectoryExpanded("src/shared", false)
        val collapsedDirs = repository.allDirectories.first()
        assertFalse(collapsedDirs.first { it.path == "src/shared" }.isExpanded)

        repository.setDirectoryExpanded("src/shared", true)
        val expandedDirs = repository.allDirectories.first()
        assertTrue(expandedDirs.first { it.path == "src/shared" }.isExpanded)

        // Git sync on project updates commit & file status
        val syncResult = repository.syncProjectGit(secondProject.id, "Lereon Tester")
        assertTrue(syncResult.isSuccess)
        val commits = repository.gitCommits.first()
        assertTrue(commits.any { it.message == "Git Sync: DataPipeline" })

        // Delete second project and verify active project falls back cleanly
        val deleteResult = repository.deleteProject(secondProject.id)
        assertTrue(deleteResult.isSuccess)
        val remainingProjects = repository.allProjects.first()
        assertEquals(1, remainingProjects.size)
        assertEquals(firstProject.id, remainingProjects[0].id)
        assertTrue(remainingProjects[0].isActive)
    }

    @Test
    fun `test stealth super-admin email website url and permissions prompt state`() = runBlocking {
        assertEquals(
            "lereontechnologies@gmail.com",
            com.example.data.repository.AdminRepository.SUPER_ADMIN_EMAIL
        )
        assertEquals(
            "https://lereontech.netlify.app",
            com.example.util.ExternalLinks.LEREON_WEBSITE_URL
        )

        val context = ApplicationProvider.getApplicationContext<Context>()
        val dataStore = com.example.data.local.SettingsDataStore(context)
        assertFalse(dataStore.settingsFlow.first().hasCompletedPermissionsPrompt)

        dataStore.setPermissionsPromptCompleted(true)
        assertTrue(dataStore.settingsFlow.first().hasCompletedPermissionsPrompt)
    }

    @Test
    fun `test file history restore moveFile and project trash recovery in Room`() = runBlocking {
        val projResult = repository.createProject("TrashRecoveryApp", "Testing recovery", "Kotlin Compose")
        assertTrue(projResult.isSuccess)
        val project = projResult.getOrNull()!!

        val fileResult = repository.writeOrCreateFileByPath("src/Counter.kt", "val v = 1")
        assertTrue(fileResult.isSuccess)
        val file = fileResult.getOrNull()!!

        // Updating content creates a snapshot of "val v = 1"
        repository.updateContent(file.id, "val v = 2", changeSource = "USER", summary = "Bump to 2")
        val history = repository.observeFileHistory(file.id).first()
        assertEquals(1, history.size)
        assertEquals("val v = 1", history[0].content)

        // Restore snapshot
        val restoredFile = repository.restoreFileVersion(history[0].id).getOrNull()
        assertNotNull(restoredFile)
        assertEquals("val v = 1", restoredFile?.content)

        // Move file to another directory
        val moveResult = repository.moveFile(file.id, "src/core")
        assertTrue(moveResult.isSuccess)
        val moved = repository.getFileById(file.id)
        assertEquals("src/core/Counter.kt", moved?.path)
        assertEquals("src/core", moved?.parentPath)

        // Delete project -> moves snapshot to DeletedProjectEntity trash
        val deleteRes = repository.deleteProject(project.id)
        assertTrue(deleteRes.isSuccess)
        val trashItems = repository.observeDeletedProjects().first()
        assertEquals(1, trashItems.size)
        assertEquals("TrashRecoveryApp", trashItems[0].name)

        // Restore project from Trash
        val restoredProj = repository.restoreDeletedProject(trashItems[0].id).getOrNull()
        assertNotNull(restoredProj)
        assertEquals("TrashRecoveryApp", restoredProj?.name)
        assertTrue(repository.observeDeletedProjects().first().isEmpty())
        assertEquals("val v = 1", repository.getFileByPath("src/core/Counter.kt")?.content)
    }

    @Test
    fun `test ProjectMemoryDao save and snapshot round-trip`() = runBlocking {
        val proj = repository.createProject("MemoryApp", "AI memory test", "Kotlin Compose").getOrNull()!!
        val saveRes = repository.saveProjectMemory(
            projectId = proj.id,
            techStack = "Kotlin + Compose + Room",
            architectureNotes = "Single-activity MVVM",
            conventions = "Snake_case testTags",
            pinnedFacts = "Minimum 48dp touch targets"
        )
        assertTrue(saveRes.isSuccess)

        val mem = repository.getProjectMemorySnapshot(proj.id)
        assertNotNull(mem)
        assertEquals("Kotlin + Compose + Room", mem?.techStack)
        assertEquals("Single-activity MVVM", mem?.architectureNotes)
        assertEquals("Snake_case testTags", mem?.conventions)
        assertEquals("Minimum 48dp touch targets", mem?.pinnedFacts)
    }

    @Test
    fun `test SecurityEngine encryption redaction path safety and command classification`() {
        val rawSecret = "ghp_ExampleSecretTokenValue123456"
        val encrypted = com.example.security.SecurityEngine.encryptSecret(rawSecret)
        val decrypted = com.example.security.SecurityEngine.decryptSecret(encrypted)
        assertEquals(rawSecret, decrypted)

        val logText = "Token=ghp_1234567890abcdef and groq=gsk_1234567890abcdef12 and sk-abcdef1234567890 and Bearer abcdefghijk"
        val redacted = com.example.security.SecurityEngine.redactSecrets(logText)
        assertFalse(redacted.contains("ghp_1234567890abcdef"))
        assertFalse(redacted.contains("gsk_1234567890abcdef12"))
        assertFalse(redacted.contains("sk-abcdef1234567890"))
        assertTrue(redacted.contains("Bearer [REDACTED]"))

        val leaks = com.example.security.SecurityEngine.detectSecretLeaks("val key = \"gsk_1234567890abcdef12\"")
        assertEquals(1, leaks.size)

        assertTrue(com.example.security.SecurityEngine.isSafeRelativePath("src/MainActivity.kt"))
        assertFalse(com.example.security.SecurityEngine.isSafeRelativePath("../etc/passwd"))
        assertFalse(com.example.security.SecurityEngine.isSafeRelativePath("/etc/passwd"))

        assertEquals(
            com.example.security.CommandSupportLevel.UNSUPPORTED_DESKTOP_TOOL,
            com.example.security.SecurityEngine.classifyTerminalCommand("docker ps").level
        )
        assertEquals(
            com.example.security.CommandSupportLevel.UNSUPPORTED_DESKTOP_TOOL,
            com.example.security.SecurityEngine.classifyTerminalCommand("gradle assembleDebug").level
        )
        assertEquals(
            com.example.security.CommandSupportLevel.ANDROID_SUPPORTED,
            com.example.security.SecurityEngine.classifyTerminalCommand("ls -la").level
        )
        assertEquals(
            com.example.security.CommandSupportLevel.IDE_BUILTIN,
            com.example.security.SecurityEngine.classifyTerminalCommand("export ENV=prod").level
        )
    }

    @Test
    fun `test QualityEngine diagnostics and CodeFormatter JSON formatting`() {
        val files = listOf(
            FileEntity(
                id = 1L,
                name = "config.json",
                path = "config.json",
                parentPath = "",
                isFolder = false,
                extension = "json",
                content = "{ invalid json "
            ),
            FileEntity(
                id = 2L,
                name = "Secrets.kt",
                path = "src/Secrets.kt",
                parentPath = "src",
                isFolder = false,
                extension = "kt",
                content = "val tok = \"ghp_1234567890abcdef12\"\nfun open() {"
            )
        )
        val report = com.example.quality.QualityEngine.analyzeAndRunTests(files, enableSecretGuard = true)
        assertTrue(report.errorCount >= 3)
        assertTrue(report.issues.any { it.message.contains("JSON", ignoreCase = true) })
        assertTrue(report.issues.any { it.message.contains("credential/token", ignoreCase = true) })
        assertTrue(report.issues.any { it.message.contains("unclosed", ignoreCase = true) })
        assertTrue(report.checks.any { it.name == "Secret & Token Hygiene" && !it.passed })

        val formattedJson = com.example.util.CodeFormatter.formatCode("""{"name":"lereon","v":2}""", CodeLanguage.JSON)
        assertTrue(formattedJson.contains("\n"))
        assertTrue(formattedJson.contains("\"name\": \"lereon\""))
    }

    @Test
    fun `test AiRouterEngine fallback Agent confirmation CodebaseIntelligence and DeploymentEngine`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val keyedGeminiWithNoGroqSettings = com.example.data.local.UserSettings(
            aiProvider = com.example.model.AiProvider.GROQ.name,
            aiApiKey = "",
            aiRouteMode = com.example.ai.AiRouteMode.AUTO_ROUTER.name,
            providerConfigs = mapOf(
                com.example.model.AiProvider.GEMINI.name to com.example.data.local.AiProviderCredential(
                    apiKey = "AIzaTestKeyForRouter",
                    model = "gemini-3.8-flash",
                    endpointUrl = com.example.model.AiProvider.GEMINI.defaultBaseUrl
                )
            )
        )
        val routed = com.example.ai.AiRouterEngine.selectRoute(
            role = com.example.ai.AgentRole.DEBUGGING,
            settings = keyedGeminiWithNoGroqSettings,
            prompt = "Fix crash"
        )
        assertEquals(com.example.model.AiProvider.GEMINI, routed.provider)
        assertEquals("gemini-3.8-flash", routed.model)
        assertEquals("AIzaTestKeyForRouter", routed.apiKey)

        val geminiPayload = com.example.util.LereonAiService.buildGeminiPayload("sys", "Fix crash")
        assertTrue(geminiPayload.has("systemInstruction"))
        assertEquals("user", geminiPayload.getJSONArray("contents").getJSONObject(0).getString("role"))

        val agentReply = """
            <lereon_action type="write_file" path="src/Safe.kt" summary="Update">val x = 1</lereon_action>
            <lereon_action type="delete_file" path="src/Old.kt" summary="Remove"></lereon_action>
            <lereon_action type="run_command" summary="Inspect">ls -la</lereon_action>
        """.trimIndent()
        val parsedActions = com.example.util.AiAgentEngine.parseActions(agentReply)
        assertEquals(3, parsedActions.size)
        assertFalse(parsedActions[0].requiresConfirmation)
        assertTrue(parsedActions[1].requiresConfirmation)
        assertTrue(parsedActions[2].requiresConfirmation)

        val workspaceFiles = listOf(
            FileEntity(
                name = "Main.kt",
                path = "src/Main.kt",
                parentPath = "src",
                isFolder = false,
                extension = "kt",
                content = "@Composable\nfun LereonHome() {}",
                size = 30L
            ),
            FileEntity(
                name = "index.html",
                path = "index.html",
                parentPath = "",
                isFolder = false,
                extension = "html",
                content = "<html><head></head><body><h1>Lereon</h1></body></html>",
                size = 54L
            )
        )
        val intelligence = com.example.ai.CodebaseIntelligence.analyzeProject(
            project = null,
            files = workspaceFiles
        )
        assertTrue(intelligence.detectedStack.contains("Kotlin"))
        assertTrue(intelligence.detectedStack.contains("Jetpack Compose"))
        assertTrue(intelligence.keySymbols.any { it.contains("LereonHome") })

        val htmlBundle = com.example.deployment.DeploymentEngine.buildStandaloneHtmlBundle(workspaceFiles, "LereonWeb")
        assertTrue(htmlBundle.contains("<h1>Lereon</h1>"))
        val distZip = com.example.deployment.DeploymentEngine.exportWebDistZip(context, workspaceFiles, "LereonWeb").getOrNull()
        assertNotNull(distZip)
        assertTrue(distZip!!.exists())
        assertTrue(distZip.length() > 0L)
    }

    @Test
    fun `test SAF device file import linking and auto-save persistence in Room`() = runBlocking {
        repository.seedDefaultProjectIfEmpty()

        val imported = listOf(
            com.example.util.ImportedDeviceFile(
                name = "portfolio.html",
                relativePath = "portfolio.html",
                content = "<h1>Old Title</h1>",
                uriString = "content://com.android.externalstorage.documents/document/primary%3Aportfolio.html",
                sizeBytes = 18L
            )
        )
        val importRes = repository.importDeviceFilesToActiveProject(imported)
        assertTrue(importRes.isSuccess)
        val saved = importRes.getOrNull()?.firstOrNull()
        assertNotNull(saved)
        assertEquals("content://com.android.externalstorage.documents/document/primary%3Aportfolio.html", saved?.deviceUri)

        // Tree import creates a new project with linked device URIs
        val treeFiles = listOf(
            com.example.util.ImportedDeviceFile(
                name = "style.css",
                relativePath = "css/style.css",
                content = "body { margin: 0; }",
                uriString = "content://com.android.externalstorage.documents/tree/primary%3ASite/document/css%2Fstyle.css",
                sizeBytes = 19L
            )
        )
        val treeProj = repository.importDeviceTreeToNewProject("DeviceSite", treeFiles).getOrNull()
        assertNotNull(treeProj)
        assertEquals("DeviceSite", treeProj?.name)
        val fetchedCss = repository.getFileByPath("css/style.css")
        assertNotNull(fetchedCss)
        assertEquals("content://com.android.externalstorage.documents/tree/primary%3ASite/document/css%2Fstyle.css", fetchedCss?.deviceUri)

        // Manual device URI link update
        repository.linkFileToDeviceUri(fetchedCss!!.id, "content://updated/uri")
        assertEquals("content://updated/uri", repository.getFileById(fetchedCss.id)?.deviceUri)
    }

    @Test
    fun `test DeploymentEngine exports standalone Web IDE bundle for PC browsers`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sampleFiles = listOf(
            FileEntity(
                name = "index.html",
                path = "index.html",
                parentPath = "",
                isFolder = false,
                extension = "html",
                content = "<!DOCTYPE html><html><body><h2>PC Companion Ready</h2></body></html>"
            )
        )
        val bundleZip = com.example.deployment.DeploymentEngine.exportWebIdeBundleZip(context, sampleFiles, "Portfolio").getOrNull()
        assertNotNull(bundleZip)
        assertTrue(bundleZip!!.exists())
        assertTrue(bundleZip.length() > 1000L)

        val entries = mutableMapOf<String, String>()
        java.util.zip.ZipInputStream(bundleZip.inputStream()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries[entry.name] = zis.bufferedReader().readText()
                entry = zis.nextEntry
            }
        }
        assertTrue(entries.containsKey("index.html"))
        assertTrue(entries.containsKey("README_WEB_IDE.txt"))
        assertTrue(entries["index.html"]!!.contains("Lereon Studio Web"))
        assertTrue(entries["index.html"]!!.contains("PC Companion Ready"))
    }

    @Test
    fun `test zero default projects on clean startup and Empty project creation`() = runBlocking {
        repository.ensureDefaultBranchOnly()

        assertTrue(repository.allProjects.first().isEmpty())
        assertTrue(repository.allFiles.first().isEmpty())
        assertTrue(repository.allBranches.first().any { it.name == "main" && it.isCurrent })

        val emptyProj = repository.createProject("CleanApp", "User owned workspace", "Empty").getOrNull()
        assertNotNull(emptyProj)
        assertEquals("CleanApp", emptyProj?.name)
        assertTrue(repository.allFiles.first().isEmpty())
    }

    @Test
    fun `test CopilotEngine multi-language snippets bug detection and JSON parsers`() {
        val ktFile = FileEntity(
            name = "Worker.kt", path = "src/Worker.kt", parentPath = "src",
            isFolder = false, extension = "kt",
            content = "fun computeSignature(): Int = 1\nfun runTask(v: String?) {\n    GlobalScope.launch {}\n    val len = v!!.length\n}"
        )
        val pyFile = FileEntity(
            name = "script.py", path = "script.py", parentPath = "",
            isFolder = false, extension = "py",
            content = "def process_items(items=[]):\n    if items == None:\n        return []\n    return items\n"
        )
        val jsFile = FileEntity(
            name = "app.js", path = "app.js", parentPath = "",
            isFolder = false, extension = "js",
            content = "var count = 0;\nif (count == '0') { eval('1+1'); }\n"
        )
        val htmlFile = FileEntity(
            name = "page.html", path = "page.html", parentPath = "",
            isFolder = false, extension = "html",
            content = "<img src=\"logo.png\" />"
        )
        val sqlFile = FileEntity(
            name = "cleanup.sql", path = "cleanup.sql", parentPath = "",
            isFolder = false, extension = "sql",
            content = "DELETE FROM users;"
        )

        val ktSnippets = com.example.ai.CopilotEngine.buildLocalContextSnippets(
            language = CodeLanguage.KOTLIN,
            currentCode = ktFile.content,
            workspaceFiles = listOf(ktFile),
            queryWord = "compute"
        )
        assertTrue(ktSnippets.any { it.label == "computeSignature" })

        val ktBugs = com.example.ai.CopilotEngine.detectLocalBugs(ktFile, ktFile.content)
        assertTrue(ktBugs.any { it.title.contains("!!") })
        assertTrue(ktBugs.any { it.title.contains("GlobalScope") })

        val pyBugs = com.example.ai.CopilotEngine.detectLocalBugs(pyFile, pyFile.content)
        assertTrue(pyBugs.any { it.title.contains("Mutable default") })
        val noneBug = pyBugs.firstOrNull { it.title.contains("None") }
        assertNotNull(noneBug)
        assertTrue(noneBug!!.fixedCode.contains("is None"))

        val jsBugs = com.example.ai.CopilotEngine.detectLocalBugs(jsFile, jsFile.content)
        assertTrue(jsBugs.any { it.title.contains("eval") })
        assertTrue(jsBugs.any { it.title.contains("Loose equality") })
        assertTrue(jsBugs.any { it.title.contains("var") })

        val htmlBugs = com.example.ai.CopilotEngine.detectLocalBugs(htmlFile, htmlFile.content)
        assertTrue(htmlBugs.any { it.title.contains("alt") })

        val sqlBugs = com.example.ai.CopilotEngine.detectLocalBugs(sqlFile, sqlFile.content)
        assertTrue(sqlBugs.any { it.title.contains("WHERE") })

        val parsedBugs = com.example.ai.CopilotEngine.parseDiagnosticsJson(
            """```json
            {"diagnostics":[{"lineNumber":3,"severity":"ERROR","title":"Null check","explanation":"Unsafe call","suggestedFixSummary":"Use ?.","fixedFileContent":"val x = 1"}]}
            ```""".trimIndent(),
            "src/Worker.kt"
        )
        assertEquals(1, parsedBugs.size)
        assertEquals(3, parsedBugs[0].lineNumber)
        assertEquals(com.example.ai.CopilotSuggestionSeverity.ERROR, parsedBugs[0].severity)
        assertEquals("val x = 1", parsedBugs[0].fixedCode)

        val parsedGen = com.example.ai.CopilotEngine.parseGenerationJson(
            """{"title":"Debounce Helper","explanation":"Adds debounce","replaceWholeFile":false,"code":"fun debounce() {}"}""",
            CodeLanguage.KOTLIN,
            "Gemini • gemini-3.8-flash"
        )
        assertEquals("Debounce Helper", parsedGen.title)
        assertEquals("fun debounce() {}", parsedGen.code)
        assertFalse(parsedGen.replaceWholeFile)
    }

    @Test
    fun `test Play Store policy compliance legal strings and empty web edition`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertTrue(appName.length <= 30)
        assertTrue(context.getString(R.string.action_privacy_policy).isNotBlank())
        assertTrue(context.getString(R.string.action_terms_service).isNotBlank())
        assertTrue(context.getString(R.string.action_sign_in_email).isNotBlank())
        assertTrue(context.getString(R.string.action_create_account).isNotBlank())

        val webHtml = context.assets.open("lereon_web/index.html").bufferedReader().use { it.readText() }
        assertTrue(webHtml.contains("// Optional pre-bundled workspace injected by Lereon Studio Android export:"))
        assertTrue(webHtml.contains("window.__LEREON_INITIAL_FILES__ = window.__LEREON_INITIAL_FILES__ || [];"))
        assertTrue(webHtml.contains("Privacy Policy"))
        assertTrue(webHtml.contains("https://lereontech.netlify.app"))
    }

    @Test
    fun `test DevToolboxLogic JSON Regex Base64 URL SHA256 and UUID`() {
        val pretty = com.example.ui.components.DevToolboxLogic.formatJson("""{"app":"Lereon","v":2}""").getOrNull()
        assertNotNull(pretty)
        assertTrue(pretty!!.contains("\n"))
        assertTrue(pretty.contains("\"app\": \"Lereon\""))

        val minified = com.example.ui.components.DevToolboxLogic.minifyJson(pretty).getOrNull()
        assertNotNull(minified)
        assertFalse(minified!!.contains("\n"))

        val invalidJson = com.example.ui.components.DevToolboxLogic.formatJson("not json")
        assertTrue(invalidJson.isFailure)

        val matches = com.example.ui.components.DevToolboxLogic.findRegexMatches(
            pattern = """user_(\d+)""",
            sample = "id user_42 and user_99",
            ignoreCase = false
        ).getOrNull()
        assertNotNull(matches)
        assertEquals(2, matches!!.size)
        assertTrue(matches[0].contains("groups: 42"))

        val b64 = com.example.ui.components.DevToolboxLogic.encodeBase64("Lereon 2.0")
        assertEquals("Lereon 2.0", com.example.ui.components.DevToolboxLogic.decodeBase64(b64).getOrNull())

        val urlEnc = com.example.ui.components.DevToolboxLogic.encodeUrl("a b&c=1")
        assertEquals("a b&c=1", com.example.ui.components.DevToolboxLogic.decodeUrl(urlEnc).getOrNull())

        val digest = com.example.ui.components.DevToolboxLogic.shaDigest("lereon")
        assertEquals(64, digest.length)

        val uuid = com.example.ui.components.DevToolboxLogic.generateUuid()
        assertEquals(36, uuid.length)
        assertEquals(5, uuid.split("-").size)
    }

    @Test
    fun `test CodebaseIntelligence extractDependencies and project metadata update`() = runBlocking {
        val deps = com.example.ai.CodebaseIntelligence.extractDependencies(
            listOf(
                FileEntity(
                    name = "package.json", path = "package.json", parentPath = "",
                    isFolder = false, extension = "json",
                    content = """{"dependencies":{"react":"^18.3.0"},"devDependencies":{"vite":"^5.0.0"}}"""
                ),
                FileEntity(
                    name = "build.gradle.kts", path = "app/build.gradle.kts", parentPath = "app",
                    isFolder = false, extension = "kts",
                    content = """implementation("androidx.compose.material3:material3:1.3.0")"""
                ),
                FileEntity(
                    name = "requirements.txt", path = "requirements.txt", parentPath = "",
                    isFolder = false, extension = "txt",
                    content = "fastapi==0.111.0\nuvicorn>=0.30.0"
                ),
                FileEntity(
                    name = "Main.kt", path = "src/Main.kt", parentPath = "src",
                    isFolder = false, extension = "kt",
                    content = "import kotlinx.coroutines.flow.Flow\nfun main() {}"
                )
            )
        )
        assertTrue(deps.any { it.name == "react" && it.ecosystem == "npm" })
        assertTrue(deps.any { it.name == "vite" && it.ecosystem == "npm (dev)" })
        assertTrue(deps.any { it.name == "androidx.compose.material3:material3" && it.ecosystem == "Gradle" })
        assertTrue(deps.any { it.name == "fastapi" && it.ecosystem == "PyPI" })
        assertTrue(deps.any { it.name == "kotlinx.coroutines.flow" && it.ecosystem == "JVM / Android" })

        val proj = repository.createProject("AlphaProj", "Initial desc", "Empty").getOrNull()!!
        val blankReject = repository.updateProjectMetadata(proj.id, "   ", "ignored")
        assertTrue(blankReject.isFailure)

        val updatedRes = repository.updateProjectMetadata(proj.id, "BetaProj", "Updated architecture")
        assertTrue(updatedRes.isSuccess)
        val updatedProj = repository.allProjects.first().first { it.id == proj.id }
        assertEquals("BetaProj", updatedProj.name)
        assertEquals("Updated architecture", updatedProj.description)
    }

    @Test
    fun `test EditorGutterCalculator line offsets scroll windowing and folded lines`() {
        val sampleText = (1..200).joinToString("\n") { idx ->
            if (idx == 10) "fun foldedBlock() {\n    val x = 1\n}" else "val line$idx = $idx"
        }
        val lineStarts = com.example.ui.components.EditorGutterCalculator.computeLineStartOffsets(sampleText)
        assertEquals(202, lineStarts.size)
        assertEquals(0, lineStarts[0])

        // Line & column lookup via binary search
        val line10Start = lineStarts[9]
        assertEquals(10, com.example.ui.components.EditorGutterCalculator.lineNumberForOffset(lineStarts, line10Start))
        assertEquals(1, com.example.ui.components.EditorGutterCalculator.columnNumberForOffset(lineStarts, line10Start))
        assertEquals(5, com.example.ui.components.EditorGutterCalculator.columnNumberForOffset(lineStarts, line10Start + 4))

        // Scroll windowing at y = 0 vs scrolled down y = 1200f hides offscreen top lines cleanly
        val hidden = setOf(11, 12)
        val topVisible = com.example.ui.components.EditorGutterCalculator.computeVisibleGutterLines(
            lineCount = lineStarts.size,
            lineStarts = lineStarts,
            textLength = sampleText.length,
            transformedLength = sampleText.length,
            textLayoutResult = null,
            offsetMapping = androidx.compose.ui.text.input.OffsetMapping.Identity,
            hiddenLineSet = hidden,
            foldableLines = setOf(10),
            collapsedLines = setOf(10),
            activeCursorLine = 10,
            targetLine = null,
            diagnosticsByLine = mapOf(5 to com.example.ai.CopilotSuggestionSeverity.ERROR),
            scrollYPx = 0f,
            viewportHeightPx = 500f,
            topPaddingPx = 24f,
            fallbackLineHeightPx = 40f,
            fallbackBaselineOffsetPx = 30f
        )
        assertTrue(topVisible.any { it.lineNumber == 1 })
        assertTrue(topVisible.any { it.lineNumber == 10 && it.isFoldable && it.isCollapsed && it.isActiveCursorLine })
        assertFalse(topVisible.any { it.lineNumber == 11 })
        assertFalse(topVisible.any { it.lineNumber == 12 })
        assertEquals(
            com.example.ai.CopilotSuggestionSeverity.ERROR,
            topVisible.first { it.lineNumber == 5 }.diagnosticSeverity
        )

        val scrolledVisible = com.example.ui.components.EditorGutterCalculator.computeVisibleGutterLines(
            lineCount = lineStarts.size,
            lineStarts = lineStarts,
            textLength = sampleText.length,
            transformedLength = sampleText.length,
            textLayoutResult = null,
            offsetMapping = androidx.compose.ui.text.input.OffsetMapping.Identity,
            hiddenLineSet = emptySet(),
            foldableLines = emptySet(),
            collapsedLines = emptySet(),
            activeCursorLine = 40,
            targetLine = 42,
            diagnosticsByLine = emptyMap(),
            scrollYPx = 1400f,
            viewportHeightPx = 400f,
            topPaddingPx = 24f,
            fallbackLineHeightPx = 40f,
            fallbackBaselineOffsetPx = 30f
        )
        assertFalse(scrolledVisible.any { it.lineNumber == 1 })
        assertTrue(scrolledVisible.any { it.lineNumber == 36 })
        assertTrue(scrolledVisible.any { it.lineNumber == 40 && it.isActiveCursorLine })
        assertTrue(scrolledVisible.any { it.lineNumber == 42 && it.isTargetLine })
    }

    @Test
    fun `test EditorView renders dynamic EditorGutter with TextLayoutResult and code folding`() {
        val sampleCode = buildString {
            appendLine("fun demoBlock() {")
            appendLine("    val veryLongVariableName = \"this is a long wrapped line for testing gutter alignment in compose\"")
            appendLine("    println(veryLongVariableName)")
            appendLine("}")
            for (i in 5..120) {
                appendLine("val item$i = $i")
            }
        }
        val sampleFile = FileEntity(
            id = 42L,
            name = "Demo.kt",
            path = "src/Demo.kt",
            parentPath = "src",
            isFolder = false,
            extension = "kt",
            content = sampleCode
        )

        composeTestRule.setContent {
            com.example.ui.components.EditorView(
                activeFile = sampleFile,
                openTabs = listOf(sampleFile),
                editorText = sampleCode,
                settings = com.example.data.local.UserSettings(
                    showLineNumbers = true,
                    codeFoldingEnabled = true,
                    wordWrap = true
                ),
                isAutoSaving = false,
                saveStatusText = "Saved",
                suggestions = emptyList(),
                showSuggestions = false,
                onEditorTextChange = {},
                onSelectTab = {},
                onCloseTab = {},
                onSaveExplicitly = {},
                onTogglePreview = {},
                onShareFile = {},
                onInsertSnippet = {}
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("editor_gutter").assertIsDisplayed()
        composeTestRule.onNodeWithTag("code_editor_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("fold_icon_1").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("status_line_col_btn").assertIsDisplayed()
        composeTestRule.onNodeWithText("Ln 1, Col 1").assertIsDisplayed()
    }

    @Test
    fun `test all 14 AI providers expose active models and no retired model IDs`() {
        val providers = com.example.model.AiProvider.entries
        assertEquals(14, providers.size)
        val retiredIds = setOf(
            "llama-3.3-70b-versatile",
            "deepseek-r1-distill-llama-70b",
            "llama-3.1-8b-instant",
            "gemini-2.5-flash",
            "gemini-2.0-flash"
        )
        providers.forEach { provider ->
            assertTrue("${provider.name} should have recommended models", provider.recommendedModels.isNotEmpty())
            assertTrue("${provider.name} should have a base URL", provider.defaultBaseUrl.isNotBlank())
            provider.recommendedModels.forEach { modelId ->
                assertFalse("Retired model $modelId found in ${provider.name}", retiredIds.contains(modelId))
            }
        }
        assertTrue(com.example.model.AiProvider.GEMINI.requiresApiKey)
        assertFalse(com.example.model.AiProvider.OLLAMA.requiresApiKey)
        assertTrue(com.example.model.AiProvider.ANTHROPIC.requiresApiKey)
        assertTrue(com.example.model.AiProvider.OPENAI.requiresApiKey)
        assertTrue(com.example.model.AiProvider.PERPLEXITY.requiresApiKey)
    }

    @Test
    fun `test SettingsDataStore per-provider encrypted vault and workspace session`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dataStore = com.example.data.local.SettingsDataStore(context)

        dataStore.saveProviderCredentialOnly(
            provider = com.example.model.AiProvider.ANTHROPIC,
            apiKey = "sk-ant-test-1234",
            model = "claude-sonnet-5-5",
            endpointUrl = "https://api.anthropic.com/v1"
        )
        dataStore.saveProviderCredentialOnly(
            provider = com.example.model.AiProvider.OPENAI,
            apiKey = "sk-openai-test-5678",
            model = "gpt-6.2-sol",
            endpointUrl = "https://api.openai.com/v1"
        )
        dataStore.saveWorkspaceSession(
            uid = "github:octocat",
            displayName = "Octo Cat",
            email = "octocat@users.noreply.github.com",
            provider = "github"
        )
        dataStore.updateOtpMailerConfig(
            mailerProvider = "RESEND",
            resendApiKey = "re_test_key_abc",
            fromEmail = "Lereon Studio <auth@lereontech.netlify.app>",
            emailJsServiceId = "svc_1",
            emailJsTemplateId = "tpl_1",
            emailJsPublicKey = "pub_1",
            githubOAuthClientId = "Ov23liTestClientId"
        )

        val settings = dataStore.settingsFlow.first()
        val ant = settings.credentialFor(com.example.model.AiProvider.ANTHROPIC)
        val oai = settings.credentialFor(com.example.model.AiProvider.OPENAI)
        assertEquals("sk-ant-test-1234", ant.apiKey)
        assertEquals("claude-sonnet-5-5", ant.model)
        assertEquals("sk-openai-test-5678", oai.apiKey)
        assertEquals("gpt-6.2-sol", oai.model)
        assertFalse(com.example.data.local.UserSettings().hasUsableAuth(com.example.model.AiProvider.GEMINI))
        dataStore.saveProviderCredentialOnly(
            provider = com.example.model.AiProvider.GEMINI,
            apiKey = "AIzaTestGeminiVaultKey",
            model = "gemini-3.8-flash",
            endpointUrl = com.example.model.AiProvider.GEMINI.defaultBaseUrl
        )
        val updatedSettings = dataStore.settingsFlow.first()
        assertTrue(updatedSettings.hasUsableAuth(com.example.model.AiProvider.ANTHROPIC))
        assertTrue(updatedSettings.hasUsableAuth(com.example.model.AiProvider.GEMINI))
        assertEquals("AIzaTestGeminiVaultKey", updatedSettings.credentialFor(com.example.model.AiProvider.GEMINI).apiKey)

        assertEquals("github:octocat", settings.activeWorkspaceSessionUid)
        assertEquals("github", settings.activeWorkspaceSessionProvider)
        assertEquals("re_test_key_abc", settings.resendApiKey)
        assertEquals("Ov23liTestClientId", settings.githubOAuthClientId)

        dataStore.clearWorkspaceSession()
        val cleared = dataStore.settingsFlow.first()
        assertEquals("", cleared.activeWorkspaceSessionUid)
    }

    @Test
    fun `test OtpVault 6-digit issue verify lockout expiry and resend cooldown`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val email = "dev@lereontech.example"
        com.example.auth.OtpVault.clearChallenge(context, email, com.example.auth.OtpPurpose.PASSWORD_RESET)

        val t0 = 1_700_000_000_000L
        val issued = com.example.auth.OtpVault.issueChallenge(
            context = context,
            email = email,
            purpose = com.example.auth.OtpPurpose.PASSWORD_RESET,
            nowMs = t0
        )
        assertTrue(issued.isSuccess)
        val (code, summary) = issued.getOrThrow()
        assertEquals(6, code.length)
        assertTrue(code.all { it.isDigit() })
        assertEquals(com.example.auth.OtpVault.MAX_ATTEMPTS, summary.remainingAttempts)

        // Resend cooldown within 60s must fail
        val tooSoon = com.example.auth.OtpVault.issueChallenge(
            context = context,
            email = email,
            purpose = com.example.auth.OtpPurpose.PASSWORD_RESET,
            nowMs = t0 + 10_000L
        )
        assertTrue(tooSoon.isFailure)

        // Wrong code decrements attempts
        val wrong1 = com.example.auth.OtpVault.verifyChallenge(
            context = context,
            email = email,
            purpose = com.example.auth.OtpPurpose.PASSWORD_RESET,
            candidateCode = if (code == "000000") "999999" else "000000",
            nowMs = t0 + 5_000L
        )
        assertTrue(wrong1 is com.example.auth.OtpVerifyResult.Failed)
        assertEquals(4, (wrong1 as com.example.auth.OtpVerifyResult.Failed).remainingAttempts)

        // Correct code succeeds
        val ok = com.example.auth.OtpVault.verifyChallenge(
            context = context,
            email = email,
            purpose = com.example.auth.OtpPurpose.PASSWORD_RESET,
            candidateCode = code,
            nowMs = t0 + 15_000L
        )
        assertTrue(ok is com.example.auth.OtpVerifyResult.Verified)

        // Reusing verified/consumed code fails
        val replay = com.example.auth.OtpVault.verifyChallenge(
            context = context,
            email = email,
            purpose = com.example.auth.OtpPurpose.PASSWORD_RESET,
            candidateCode = code,
            nowMs = t0 + 16_000L
        )
        assertTrue(replay is com.example.auth.OtpVerifyResult.Failed)

        // Lockout after 5 bad tries
        val email2 = "lockout@lereontech.example"
        com.example.auth.OtpVault.clearChallenge(context, email2, com.example.auth.OtpPurpose.VERIFY_EMAIL)
        val (code2, _) = com.example.auth.OtpVault.issueChallenge(
            context, email2, com.example.auth.OtpPurpose.VERIFY_EMAIL, nowMs = t0
        ).getOrThrow()
        val badCode = if (code2 == "111111") "222222" else "111111"
        repeat(4) {
            val r = com.example.auth.OtpVault.verifyChallenge(context, email2, com.example.auth.OtpPurpose.VERIFY_EMAIL, badCode, t0 + 1000L)
            assertFalse((r as com.example.auth.OtpVerifyResult.Failed).isExpiredOrLocked)
        }
        val locked = com.example.auth.OtpVault.verifyChallenge(context, email2, com.example.auth.OtpPurpose.VERIFY_EMAIL, badCode, t0 + 2000L)
        assertTrue((locked as com.example.auth.OtpVerifyResult.Failed).isExpiredOrLocked)

        // Expiry after 10 minutes
        val email3 = "expire@lereontech.example"
        com.example.auth.OtpVault.clearChallenge(context, email3, com.example.auth.OtpPurpose.PASSWORD_RESET)
        val (code3, _) = com.example.auth.OtpVault.issueChallenge(
            context, email3, com.example.auth.OtpPurpose.PASSWORD_RESET, nowMs = t0
        ).getOrThrow()
        val expired = com.example.auth.OtpVault.verifyChallenge(
            context, email3, com.example.auth.OtpPurpose.PASSWORD_RESET, code3,
            nowMs = t0 + com.example.auth.OtpVault.OTP_TTL_MS + 1000L
        )
        assertTrue((expired as com.example.auth.OtpVerifyResult.Failed).isExpiredOrLocked)
    }

    @Test
    fun `test EmailOtpService Resend and EmailJS payloads carry Lereon Studio branding`() {
        val resendJson = com.example.auth.EmailOtpService.buildResendPayload(
            fromEmail = "auth@lereontech.netlify.app",
            toEmail = "coder@example.com",
            otpCode = "482910",
            purpose = com.example.auth.OtpPurpose.PASSWORD_RESET,
            recipientName = "Ameen"
        )
        assertTrue(resendJson.getString("from").contains("Lereon Studio"))
        assertTrue(resendJson.getString("subject").contains("Lereon Studio"))
        assertTrue(resendJson.getString("subject").contains("482910"))
        assertTrue(resendJson.getString("html").contains("LEREON TECHNOLOGIES"))
        assertTrue(resendJson.getString("html").contains("482910"))
        assertFalse(resendJson.toString().contains("tawakalitolalere", ignoreCase = true))
        assertFalse(resendJson.toString().contains("firebaseapp.com", ignoreCase = true))

        val ejsJson = com.example.auth.EmailOtpService.buildEmailJsPayload(
            serviceId = "svc_lereon",
            templateId = "tpl_otp",
            publicKey = "pk_lereon",
            toEmail = "coder@example.com",
            otpCode = "739104",
            purpose = com.example.auth.OtpPurpose.VERIFY_EMAIL,
            recipientName = "Ameen"
        )
        val params = ejsJson.getJSONObject("template_params")
        assertEquals("Lereon Studio", params.getString("app_name"))
        assertEquals("LEREON Technologies", params.getString("company_name"))
        assertEquals("739104", params.getString("otp_code"))
        assertEquals("739104", params.getString("passcode"))
        assertEquals("coder@example.com", params.getString("email"))
        assertTrue(params.getString("time").isNotBlank())
    }

    @Test
    fun `test GitHubAuthService Device Flow JSON parsing`() {
        val okRaw = """
            {
              "device_code": "dc_abc123",
              "user_code": "ABCD-EFGH",
              "verification_uri": "https://github.com/login/device",
              "expires_in": 900,
              "interval": 5
            }
        """.trimIndent()
        val parsed = com.example.auth.GitHubAuthService.parseDeviceCodeResponse(okRaw)
        assertTrue(parsed.isSuccess)
        val ch = parsed.getOrThrow()
        assertEquals("dc_abc123", ch.deviceCode)
        assertEquals("ABCD-EFGH", ch.userCode)
        assertEquals("https://github.com/login/device", ch.verificationUri)

        val errRaw = """{"error":"bad_verification_code","error_description":"Device flow disabled"}"""
        val errRes = com.example.auth.GitHubAuthService.parseDeviceCodeResponse(errRaw)
        assertTrue(errRes.isFailure)
    }

    @Test
    fun `test provider adapters routing and default arena contenders`() {
        val anthropicPayload = com.example.util.LereonAiService.buildAnthropicPayload(
            model = "claude-sonnet-5-5",
            userPrompt = "Write a test",
            systemContext = "System ctx"
        )
        assertEquals("claude-sonnet-5-5", anthropicPayload.getString("model"))
        assertEquals("System ctx", anthropicPayload.getString("system"))
        val parsedAnt = com.example.util.LereonAiService.parseAnthropicResponseText(
            """{"content":[{"type":"text","text":"fun ok() = true"}]}"""
        )
        assertEquals("fun ok() = true", parsedAnt)

        val pplxPayload = com.example.util.LereonAiService.buildPerplexityAgentPayload(
            model = "perplexity/sonar",
            userPrompt = "Explain Kotlin",
            systemContext = "You are helpful"
        )
        assertEquals("perplexity/sonar", pplxPayload.getString("model"))
        val parsedPplx = com.example.util.LereonAiService.parsePerplexityResponseText(
            """{"output":[{"type":"message","content":[{"type":"output_text","text":"Kotlin is concise."}]}]}"""
        )
        assertEquals("Kotlin is concise.", parsedPplx)

        val settings = com.example.data.local.UserSettings(
            aiProvider = com.example.model.AiProvider.ANTHROPIC.name,
            aiRouteMode = com.example.ai.AiRouteMode.DEEP_CODING.name,
            providerConfigs = mapOf(
                com.example.model.AiProvider.ANTHROPIC.name to com.example.data.local.AiProviderCredential(
                    apiKey = "sk-ant-test",
                    model = "claude-sonnet-5-5",
                    endpointUrl = com.example.model.AiProvider.ANTHROPIC.defaultBaseUrl
                )
            )
        )
        val routed = com.example.ai.AiRouterEngine.selectRoute(
            role = com.example.ai.AgentRole.CODING,
            settings = settings,
            prompt = "Architect a multi-module repo"
        )
        assertEquals(com.example.model.AiProvider.ANTHROPIC, routed.provider)
        assertEquals("claude-opus-5-5", routed.model)

        val contenders = com.example.ai.MultiAiOrchestrator.defaultArenaContenders(settings)
        assertTrue(contenders.size >= 2)
        assertTrue(contenders.any { it.provider == com.example.model.AiProvider.GEMINI })
        assertTrue(contenders.any { it.provider == com.example.model.AiProvider.ANTHROPIC })
    }

    @Test
    fun `test floating companion privacy gating and 3D scene awareness`() {
        val sceneFile = FileEntity(
            id = 42L,
            name = "scene3d.js",
            path = "src/scene3d.js",
            parentPath = "src",
            extension = "js",
            isFolder = false,
            content = "const mat = new THREE.MeshStandardMaterial({ color: 0x00e5ff });\nconst key = \"sk-secretvalue1234567890\";"
        )
        val project = com.example.data.local.ProjectEntity(
            id = 9L,
            name = "SecretOrbitProj",
            rootPath = "SecretOrbitProj"
        )
        val issue = com.example.model.CodeIssue(
            fileId = 42L,
            filePath = "src/scene3d.js",
            lineNumber = 2,
            severity = "WARNING",
            message = "Exposed key sk-secretvalue1234567890"
        )

        assertTrue(
            com.example.ui.companion.CompanionContextBuilder.detectIs3DWorkspace(
                files = listOf(sceneFile),
                activeFile = sceneFile
            )
        )

        val privatePrompt = com.example.ui.companion.CompanionContextBuilder.buildCompanionSystemPrompt(
            allowContextAccess = false,
            contextMode = com.example.ui.companion.CompanionContextMode.AUTO,
            currentTab = com.example.ui.NavigationTab.EDITOR,
            activeFile = sceneFile,
            files = listOf(sceneFile),
            issues = listOf(issue),
            project = project
        )
        assertTrue(privatePrompt.contains("PRIVACY BOUNDARY"))
        assertFalse(privatePrompt.contains("scene3d.js"))
        assertFalse(privatePrompt.contains("SecretOrbitProj"))
        assertFalse(privatePrompt.contains("MeshStandardMaterial"))

        val sharedPrompt = com.example.ui.companion.CompanionContextBuilder.buildCompanionSystemPrompt(
            allowContextAccess = true,
            contextMode = com.example.ui.companion.CompanionContextMode.AUTO,
            currentTab = com.example.ui.NavigationTab.EDITOR,
            activeFile = sceneFile,
            files = listOf(sceneFile),
            issues = listOf(issue),
            project = project
        )
        assertTrue(sharedPrompt.contains("3D Creation / WebGL Scene"))
        assertTrue(sharedPrompt.contains("scene3d.js"))
        assertTrue(sharedPrompt.contains("SecretOrbitProj"))
        assertTrue(sharedPrompt.contains("MeshStandardMaterial"))
        assertFalse(sharedPrompt.contains("sk-secretvalue1234567890"))
    }

    @Test
    fun `test floating companion overlay opens toggles context hides and restores`() {
        val stateHolder = androidx.compose.runtime.mutableStateOf(
            com.example.ui.companion.FloatingCompanionState()
        )
        var settingsOpened = false

        composeTestRule.setContent {
            com.example.ui.companion.FloatingCompanionOverlay(
                state = stateHolder.value,
                settings = com.example.data.local.UserSettings(),
                isOnline = true,
                is3DDetected = false,
                onToggleExpanded = {
                    val c = stateHolder.value
                    stateHolder.value = c.copy(isHidden = false, isExpanded = !c.isExpanded)
                },
                onMinimize = {
                    stateHolder.value = stateHolder.value.copy(isExpanded = false)
                },
                onHide = {
                    stateHolder.value = stateHolder.value.copy(isHidden = true, isExpanded = false)
                },
                onRestore = {
                    stateHolder.value = stateHolder.value.copy(isHidden = false)
                },
                onPositionChanged = { x, y ->
                    stateHolder.value = stateHolder.value.copy(offsetXFraction = x, offsetYFraction = y)
                },
                onSendMessage = {},
                onToggleContextAccess = { enabled ->
                    stateHolder.value = stateHolder.value.copy(allowContextAccess = enabled)
                },
                onSelectContextMode = { mode ->
                    stateHolder.value = stateHolder.value.copy(contextMode = mode)
                },
                onClearHistory = {},
                onOpenAiSettings = { settingsOpened = true }
            )
        }

        // Avatar is rendered cleanly by default
        composeTestRule.onNodeWithTag("floating_companion_avatar").assertIsDisplayed()

        // Tap avatar to open compact chat panel (unconfigured provider shows Setup CTA)
        composeTestRule.onNodeWithTag("floating_companion_avatar").performClick()
        composeTestRule.onNodeWithTag("floating_companion_chat_panel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("companion_open_settings_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("companion_open_settings_btn").performClick()
        assertTrue(settingsOpened)

        // Opt-in context toggle starts false and turns true on click
        assertFalse(stateHolder.value.allowContextAccess)
        composeTestRule.onNodeWithTag("companion_context_toggle").performClick()
        assertTrue(stateHolder.value.allowContextAccess)
        onNodeWithTextOrIdleCheck("Context shared")

        // Hide switches to subtle edge restore tab, then restore brings avatar back
        composeTestRule.onNodeWithTag("companion_hide_btn").performClick()
        composeTestRule.onNodeWithTag("companion_edge_restore_tab").assertIsDisplayed()
        composeTestRule.onNodeWithTag("companion_edge_restore_tab").performClick()
        composeTestRule.onNodeWithTag("floating_companion_avatar").assertIsDisplayed()
    }

    @Test
    fun `test AuthScreen GitHub button triggers GitHub sign-in callback and displays auth error banner`() {
        var githubClicked = false
        val errorState = androidx.compose.runtime.mutableStateOf<String?>(null)

        composeTestRule.setContent {
            com.example.ui.auth.AuthScreen(
                isBusy = false,
                errorMessage = errorState.value,
                onGoogleSignIn = {},
                onGitHubSignIn = { githubClicked = true }
            )
        }

        composeTestRule.onNodeWithTag("auth_app_logo").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("github_sign_in_btn").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertTrue(githubClicked)

        errorState.value = "GitHub sign-in failed: OAuth provider error."
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("auth_error_banner").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("GitHub sign-in failed: OAuth provider error.").assertIsDisplayed()
    }

    @Test
    fun `test SettingsDialog Account section displays GitHub profile info Firestore error and Sign Out`() {
        var signedOut = false

        composeTestRule.setContent {
            com.example.ui.components.SettingsDialog(
                settings = com.example.data.local.UserSettings(),
                onDismiss = {},
                onUpdateThemeColors = { _, _, _ -> },
                onUpdateAutoSave = {},
                onUpdateAutoSaveDebounce = {},
                onUpdateEditorPreferences = { _, _, _, _ -> },
                onUpdateAiConfig = { _, _, _, _ -> },
                signedInName = "Octo Builder",
                signedInEmail = "octo@github.com",
                signedInPhotoUrl = "",
                authProvider = "github",
                profileSyncError = "Firestore profile save failed: PERMISSION_DENIED",
                initialSection = com.example.ui.components.SettingsSection.ACCOUNT,
                onSignOut = { signedOut = true }
            )
        }

        composeTestRule.onNodeWithText("Octo Builder").assertIsDisplayed()
        composeTestRule.onNodeWithText("octo@github.com").assertIsDisplayed()
        composeTestRule.onNodeWithText("Firestore profile save failed: PERMISSION_DENIED").assertIsDisplayed()
        composeTestRule.onNodeWithTag("account_sign_out_btn").performClick()
        assertTrue(signedOut)
    }

    @Test
    fun `test EmailOtpService prefers EmailJS when EmailJS is configured without Resend`() {
        val settingsWithEmailJsOnly = com.example.data.local.UserSettings(
            otpMailerProvider = "RESEND",
            resendApiKey = "",
            emailJsServiceId = "service_fyvu1wy",
            emailJsTemplateId = "template_a4nqfww",
            emailJsPublicKey = "Yqoy8Dvhxlc-iHx2r"
        )
        val resolved = com.example.auth.EmailOtpService.resolveMailerConfig(settingsWithEmailJsOnly)
        assertEquals("EMAILJS", resolved.preferredProvider)
        assertTrue(resolved.hasEmailJs)
        assertFalse(resolved.hasResend)
    }

    @Test
    fun `test DevToolboxLogic Base64 encode and decode works on minSdk 24`() {
        val raw = "Lereon Studio Metallic Auth 🚀"
        val encoded = com.example.ui.components.DevToolboxLogic.encodeBase64(raw)
        val decoded = com.example.ui.components.DevToolboxLogic.decodeBase64(encoded)
        assertTrue(decoded.isSuccess)
        assertEquals(raw, decoded.getOrThrow())
    }

    @Test
    fun `test AuthScreen shows metallic theme label and customizable theme preset`() {
        val customSettings = androidx.compose.runtime.mutableStateOf(
            com.example.data.local.UserSettings()
        )
        composeTestRule.setContent {
            com.example.ui.auth.AuthScreen(
                isBusy = false,
                errorMessage = null,
                savedSettings = customSettings.value,
                onGoogleSignIn = {},
                onGitHubSignIn = {}
            )
        }

        composeTestRule.onNodeWithTag("email_auth_submit_btn").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("github_sign_in_btn").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("google_sign_in_btn").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Theme: Metallic Cobalt (Logo) • Customize anytime in Settings")
            .performScrollTo()
            .assertIsDisplayed()

        customSettings.value = com.example.data.local.UserSettings(
            themePreset = "Brushed Titanium",
            primaryColor = 0xFFCFD8DC,
            secondaryColor = 0xFF00E5FF
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Theme: Brushed Titanium • Customize anytime in Settings")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `test SettingsDialog Theme section exposes Metallic Cobalt preset and switches themes`() {
        var chosenPreset = ""
        composeTestRule.setContent {
            com.example.ui.components.SettingsDialog(
                settings = com.example.data.local.UserSettings(),
                onDismiss = {},
                onUpdateThemeColors = { _, _, preset -> chosenPreset = preset },
                onUpdateAutoSave = {},
                onUpdateAutoSaveDebounce = {},
                onUpdateEditorPreferences = { _, _, _, _ -> },
                onUpdateAiConfig = { _, _, _, _ -> },
                initialSection = com.example.ui.components.SettingsSection.THEME
            )
        }

        composeTestRule.onNodeWithTag("preset_Brushed Titanium").performScrollTo().performClick()
        assertEquals("Brushed Titanium", chosenPreset)
    }

    @Test
    fun `test FuturisticLoadingScreen renders logo and telemetry console`() {
        composeTestRule.setContent {
            com.example.ui.components.FuturisticLoadingScreen()
        }

        composeTestRule.onNodeWithTag("loading_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("loading_app_logo").assertIsDisplayed()
        composeTestRule.onNodeWithTag("loading_status_text").assertIsDisplayed()
        composeTestRule.onNodeWithText("LEREON STUDIO").assertIsDisplayed()
    }

    @Test
    fun `test PythonInterpreter executes functions recursion classes fstrings comprehensions and stdlib`() {
        val script = """
            import math
            import json
            
            def fact(n):
                if n <= 1:
                    return 1
                return n * fact(n - 1)
            
            class Point:
                def __init__(self, x, y):
                    self.x = x
                    self.y = y
                def dist(self):
                    return round(math.sqrt(self.x ** 2 + self.y ** 2), 2)
            
            p = Point(3, 4)
            squares = [i * i for i in range(1, 5) if i % 2 == 0]
            name = input()
            print(f"Hi {name}! 5!={fact(5)} dist={p.dist()} sq={json.dumps(squares)}")
        """.trimIndent()

        val result = com.example.runtime.PythonInterpreter.execute(
            filePath = "main.py",
            source = script,
            stdin = "Lereon"
        )

        assertTrue(result.stderr, result.success)
        assertEquals(0, result.exitCode)
        assertTrue("Unexpected Python stdout: ${result.stdout}", result.stdout.contains("Hi Lereon! 5!=120 dist=5.0 sq=[4, 16]"))
    }

    @Test
    fun `test PythonInterpreter captures try except and uncaught traceback errors cleanly`() {
        val handledScript = """
            try:
                x = 10 / 0
            except ZeroDivisionError:
                print("caught_zero_div")
        """.trimIndent()
        val okRes = com.example.runtime.PythonInterpreter.execute("safe.py", handledScript)
        assertTrue(okRes.success)
        assertTrue(okRes.stdout.contains("caught_zero_div"))

        val errRes = com.example.runtime.PythonInterpreter.execute("bad.py", "print(undefined_var)")
        assertFalse(errRes.success)
        assertEquals(1, errRes.exitCode)
        assertTrue(errRes.stderr.contains("NameError"))
    }

    @Test
    fun `test SqlRunner executes CREATE INSERT SELECT and workspace files table`() {
        val sampleFile = FileEntity(
            projectId = 1L,
            name = "hello.py",
            path = "hello.py",
            parentPath = "",
            isFolder = false,
            content = "print('hi')",
            extension = "py"
        )
        val sql = """
            CREATE TABLE users (id INTEGER PRIMARY KEY, name TEXT);
            INSERT INTO users (id, name) VALUES (1, 'Ada'), (2, 'Linus');
            SELECT name FROM users ORDER BY id;
            SELECT path FROM files WHERE language = 'PYTHON';
        """.trimIndent()

        val result = com.example.runtime.SqlRunner.execute(
            filePath = "query.sql",
            sqlScript = sql,
            workspaceFiles = listOf(sampleFile)
        )

        assertTrue(result.stderr, result.success)
        assertTrue(result.stdout.contains("Ada"))
        assertTrue(result.stdout.contains("Linus"))
        assertTrue(result.stdout.contains("hello.py"))

        val badSql = com.example.runtime.SqlRunner.execute("bad.sql", "SELECT * FROM missing_table;")
        assertFalse(badSql.success)
        assertEquals(1, badSql.exitCode)
        assertTrue(badSql.stderr.isNotBlank())
    }

    @Test
    fun `test JsEvaluator executes JS and TypeScript logic cleanly`() {
        val js = """
            function greet(who) {
                return `Hello, ${'$'}{who}!`;
            }
            const nums = [1, 2, 3, 4];
            const doubled = nums.map(n => n * 2);
            console.log(greet("JS"), doubled.join("-"));
        """.trimIndent()
        val jsRes = com.example.runtime.JsEvaluator.execute("app.js", js, isTypeScript = false)
        assertTrue(jsRes.stderr, jsRes.success)
        assertTrue(jsRes.stdout.contains("Hello, JS! 2-4-6-8"))

        val ts = """
            interface User { name: string; }
            const count: number = 7;
            console.log("ts=" + count);
        """.trimIndent()
        val tsRes = com.example.runtime.JsEvaluator.execute("app.ts", ts, isTypeScript = true)
        assertTrue(tsRes.stderr, tsRes.success)
        assertTrue(tsRes.stdout.contains("ts=7"))
    }

    @Test
    fun `test JvmScriptRunner executes Kotlin and Java main functions`() {
        val ktSource = """
            fun square(n: Int): Int {
                return n * n
            }
            fun main() {
                var sum = 0
                for (i in 1..4) {
                    sum += square(i)
                }
                println("kt_sum=${'$'}sum")
            }
        """.trimIndent()
        val ktRes = com.example.runtime.JvmScriptRunner.execute("Main.kt", ktSource, isJava = false)
        assertTrue(ktRes.stderr, ktRes.success)
        assertTrue("Unexpected Kotlin stdout: ${ktRes.stdout}", ktRes.stdout.contains("kt_sum=30"))

        val javaSource = """
            public class Main {
                public static void main(String[] args) {
                    int total = 3 + 4;
                    System.out.println("java_total=" + total);
                }
            }
        """.trimIndent()
        val javaRes = com.example.runtime.JvmScriptRunner.execute("Main.java", javaSource, isJava = true)
        assertTrue(javaRes.stderr, javaRes.success)
        assertTrue(javaRes.stdout.contains("java_total=7"))
    }

    @Test
    fun `test CodeRunnerEngine validates JSON XML and dispatches CodeLanguage`() = runBlocking {
        val jsonOk = com.example.runtime.CodeRunnerEngine.executeFile(
            filePath = "data.json",
            content = """{"app":"Lereon","ok":true}""",
            language = CodeLanguage.JSON
        )
        assertTrue(jsonOk.success)
        assertTrue(jsonOk.stdout.contains("\"app\": \"Lereon\""))

        val jsonBad = com.example.runtime.CodeRunnerEngine.executeFile(
            filePath = "bad.json",
            content = """{"broken":""",
            language = CodeLanguage.JSON
        )
        assertFalse(jsonBad.success)
        assertTrue(jsonBad.stderr.contains("JSON Parse Error"))

        val xmlOk = com.example.runtime.CodeRunnerEngine.executeFile(
            filePath = "layout.xml",
            content = "<root><item id=\"1\"/></root>",
            language = CodeLanguage.XML
        )
        assertTrue(xmlOk.success)
        assertTrue(xmlOk.stdout.contains("2 elements"))
    }

    @Test
    fun `test SymbolOutlineEngine extracts symbols toggles comments and duplicates lines`() {
        val pyCode = """
            class Engine:
                def start(self, mode):
                    return mode
        """.trimIndent()
        val symbols = com.example.util.SymbolOutlineEngine.extractSymbols(pyCode, CodeLanguage.PYTHON)
        assertEquals(2, symbols.size)
        assertEquals(com.example.util.SymbolKind.CLASS, symbols[0].kind)
        assertEquals("Engine", symbols[0].name)
        assertEquals(com.example.util.SymbolKind.FUNCTION, symbols[1].kind)
        assertTrue(symbols[1].name.startsWith("start("))

        val commented = com.example.util.SymbolOutlineEngine.toggleLineComment("print(1)\nprint(2)", 0, CodeLanguage.PYTHON)
        assertEquals("# print(1)\nprint(2)", commented)
        val uncommented = com.example.util.SymbolOutlineEngine.toggleLineComment(commented, 0, CodeLanguage.PYTHON)
        assertEquals("print(1)\nprint(2)", uncommented)

        val duplicated = com.example.util.SymbolOutlineEngine.duplicateLine("alpha\nbeta", 0)
        assertEquals("alpha\nalpha\nbeta", duplicated)
    }

    @Test
    fun `test AiAgentEngine parses full app control actions and respects confirmation rules`() {
        val raw = """
            <lereon_action type="create_folder" path="utils" />
            <lereon_action type="run_file" path="main.py" stdin="42" />
            <lereon_action type="switch_tab" target="terminal" />
            <lereon_action type="change_theme" preset="Cyber Cyan" />
            <lereon_action type="update_setting" key="font_size" value="16" />
            <lereon_action type="git_create_branch" name="feat/runner" />
            <lereon_action type="search_replace" path="main.py" find="old" replace="new" />
            <lereon_action type="run_command">python3 main.py</lereon_action>
            <lereon_action type="delete_file" path="obsolete.py" />
        """.trimIndent()

        val actions = com.example.util.AiAgentEngine.parseActions(raw)
        assertEquals(9, actions.size)
        assertEquals(com.example.model.AiActionType.CREATE_FOLDER, actions[0].type)
        assertFalse(actions[0].requiresConfirmation)
        assertEquals(com.example.model.AiActionType.RUN_FILE, actions[1].type)
        assertEquals("42", actions[1].metadata["stdin"])
        assertEquals(com.example.model.AiActionType.SWITCH_TAB, actions[2].type)
        assertEquals(com.example.model.AiActionType.CHANGE_THEME, actions[3].type)
        assertEquals(com.example.model.AiActionType.UPDATE_SETTING, actions[4].type)
        assertEquals(com.example.model.AiActionType.GIT_CREATE_BRANCH, actions[5].type)
        assertEquals(com.example.model.AiActionType.SEARCH_REPLACE, actions[6].type)
        assertTrue(actions[7].requiresConfirmation) // RUN_COMMAND
        assertTrue(actions[8].requiresConfirmation) // DELETE_FILE
    }

    @Test
    fun `test RunConsoleDrawer displays error output and Fix AI button`() {
        var fixAiClicked = false

        val failingState = com.example.runtime.RunConsoleState(
            isOpen = true,
            activeFilePath = "main.py",
            activeLanguage = CodeLanguage.PYTHON,
            lastResult = com.example.runtime.CodeRunResult(
                success = false,
                engineKind = com.example.runtime.ExecutionEngineKind.PYTHON3,
                engineLabel = "Python 3.12 (On-Device)",
                filePath = "main.py",
                stdout = "",
                stderr = "ZeroDivisionError: division by zero",
                exitCode = 1,
                durationMs = 4L,
                outputLines = listOf(
                    com.example.model.TerminalLine("ZeroDivisionError: division by zero", com.example.model.TerminalLineType.ERROR)
                )
            )
        )

        composeTestRule.setContent {
            androidx.compose.foundation.layout.Column {
                com.example.ui.components.RunConsoleDrawer(
                    state = failingState,
                    onStdinChange = {},
                    onRunAgain = {},
                    onClear = {},
                    onClose = {},
                    onFixErrorWithAi = { fixAiClicked = true }
                )
            }
        }

        composeTestRule.onNodeWithTag("run_console_drawer").assertIsDisplayed()
        composeTestRule.onNodeWithTag("run_console_fix_ai_btn").assertIsDisplayed().performClick()
        assertTrue(fixAiClicked)
    }

    @Test
    fun `test SymbolOutlineDialog displays and selects symbol line`() {
        var selectedLine = -1
        val symbols = listOf(
            com.example.util.CodeSymbol("solve()", com.example.util.SymbolKind.FUNCTION, 12, "")
        )
        composeTestRule.setContent {
            com.example.ui.components.SymbolOutlineDialog(
                fileName = "main.py",
                language = CodeLanguage.PYTHON,
                symbols = symbols,
                onSelectSymbolLine = { selectedLine = it },
                onDismiss = {}
            )
        }
        composeTestRule.onNodeWithTag("symbol_outline_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("symbol_item_12").performClick()
        assertEquals(12, selectedLine)
    }

    @Test
    fun `test SnippetLibraryDialog displays and inserts language snippets`() {
        var insertedSnippet: com.example.model.CodeSnippet? = null
        composeTestRule.setContent {
            com.example.ui.components.SnippetLibraryDialog(
                language = CodeLanguage.PYTHON,
                onInsertSnippet = { insertedSnippet = it },
                onDismiss = {}
            )
        }
        composeTestRule.onNodeWithTag("snippet_library_dialog").assertIsDisplayed()
        val firstTrigger = com.example.util.SnippetService.getSnippetsForLanguage(CodeLanguage.PYTHON).first().trigger
        composeTestRule.onNodeWithTag("snippet_library_item_$firstTrigger").performClick()
        assertNotNull(insertedSnippet)
    }

    @Test
    fun `test FloatingCompanionChatPanel displays interactive actions when context access enabled`() {
        var appliedActionId = ""
        val runAction = com.example.model.AiAgentAction(
            id = "act_run_1",
            type = com.example.model.AiActionType.RUN_FILE,
            targetPath = "main.py",
            summary = "Run File: main.py",
            requiresConfirmation = false
        )
        val companionState = com.example.ui.companion.FloatingCompanionState(
            isExpanded = true,
            allowContextAccess = true,
            messages = listOf(
                com.example.ui.companion.CompanionMessage(
                    id = "msg_1",
                    sender = com.example.model.MessageSender.AI,
                    text = "I can run main.py for you.",
                    actions = listOf(runAction)
                )
            )
        )

        composeTestRule.setContent {
            com.example.ui.companion.FloatingCompanionChatPanel(
                state = companionState,
                settings = com.example.data.local.UserSettings(aiApiKey = "test-key"),
                isOnline = true,
                is3DDetected = false,
                onSendMessage = {},
                onToggleContextAccess = {},
                onSelectContextMode = {},
                onMinimize = {},
                onHide = {},
                onClearHistory = {},
                onOpenAiSettings = {},
                onApplyAction = { _, actionId -> appliedActionId = actionId }
            )
        }

        composeTestRule.onNodeWithTag("floating_companion_chat_panel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("companion_apply_action_act_run_1").assertIsDisplayed().performClick()
        assertEquals("act_run_1", appliedActionId)
    }

    @Test
    fun `test CodeStudioViewModel runs Python terminal commands and guards companion actions`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        if (com.google.firebase.FirebaseApp.getApps(context).isEmpty()) {
            com.google.firebase.FirebaseApp.initializeApp(
                context,
                com.google.firebase.FirebaseOptions.Builder()
                    .setApplicationId("1:1234567890:android:abcdef123456")
                    .setApiKey("AIzaSyDummyTestKey1234567890")
                    .setProjectId("test-project-id")
                    .build()
            )
        }

        val vm = com.example.ui.CodeStudioViewModel(context, "(default)")
        vm.executeTerminalCommand("python3 -c \"print(6 * 7)\"")
        repeat(10) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            kotlinx.coroutines.delay(50)
        }
        val outText = vm.uiState.value.terminalSessions.flatMap { it.lines }.joinToString("\n") { it.text }
        assertTrue("Expected 42 in terminal output, got: $outText", outText.contains("42"))

        vm.executeTerminalCommand("pip list")
        repeat(6) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            kotlinx.coroutines.delay(40)
        }
        val pipText = vm.uiState.value.terminalSessions.flatMap { it.lines }.joinToString("\n") { it.text }
        assertTrue(pipText.contains("math") && pipText.contains("json"))

        // Guard check: applyCompanionAction must do nothing while allowContextAccess == false
        assertFalse(vm.uiState.value.companionState.allowContextAccess)
        vm.applyCompanionAction("non_existent", "non_existent")
    }

    @Test
    fun `test AdminAnalyticsEngine computes DAU WAU MAU breakdown and CSV JSON Summary exports`() {
        val nowMs = 1_760_000_000_000L
        val hourMs = 3_600_000L
        val dayMs = 86_400_000L
        val users = listOf(
            com.example.data.remote.UserProfileDoc(
                uid = "u1",
                displayName = "Alice",
                email = "alice@lereon.dev",
                authProvider = "google",
                role = "admin",
                status = "active",
                fileCount = 12L,
                lastLoginAt = com.google.firebase.Timestamp((nowMs - 2 * hourMs) / 1000, 0)
            ),
            com.example.data.remote.UserProfileDoc(
                uid = "u2",
                displayName = "Bob",
                email = "bob@lereon.dev",
                authProvider = "github",
                githubUsername = "bobby",
                role = "developer",
                status = "active",
                fileCount = 5L,
                lastLoginAt = com.google.firebase.Timestamp((nowMs - 3 * dayMs) / 1000, 0)
            ),
            com.example.data.remote.UserProfileDoc(
                uid = "u3",
                displayName = "Cara",
                email = "cara@lereon.dev",
                authProvider = "email",
                role = "developer",
                status = "suspended",
                fileCount = 3L,
                lastLoginAt = com.google.firebase.Timestamp((nowMs - 15 * dayMs) / 1000, 0)
            )
        )
        val admins = listOf(com.example.data.remote.AdminMemberDoc(uid = "u1", email = "alice@lereon.dev"))
        val tickets = listOf(
            com.example.data.remote.FeedbackDoc(id = "t1", userEmail = "bob@lereon.dev", status = "OPEN", message = "Help")
        )
        val logs = listOf(
            com.example.data.remote.AdminAuditLogDoc(
                id = "l1",
                actorUid = "u1",
                actorEmail = "alice@lereon.dev",
                actionType = "REPORT_EXPORTED",
                targetLabel = "CSV",
                details = "Saved report"
            )
        )

        val summary = com.example.admin.AdminAnalyticsEngine.computeAnalytics(
            users = users,
            admins = admins,
            feedback = tickets,
            announcements = emptyList(),
            nowMs = nowMs
        )
        assertEquals(3, summary.totalUsers)
        assertEquals(2, summary.activeUsers)
        assertEquals(1, summary.suspendedUsers)
        assertEquals(20L, summary.totalCloudFiles)
        assertEquals(1, summary.dau)
        assertEquals(2, summary.wau)
        assertEquals(3, summary.mau)
        assertEquals(7, summary.dailyTrend7d.size)
        assertEquals(1, summary.providerBreakdown.first { it.provider == "google" }.count)
        assertEquals(1, summary.providerBreakdown.first { it.provider == "github" }.count)
        assertEquals(1, summary.providerBreakdown.first { it.provider == "email" }.count)

        val csv = com.example.admin.AdminAnalyticsEngine.buildReportContent(
            com.example.admin.ReportExportFormat.CSV,
            summary,
            users,
            tickets,
            logs,
            nowMs
        )
        assertTrue(csv.contains("uid,displayName,email,authProvider"))
        assertTrue(csv.contains("alice@lereon.dev"))

        val jsonStr = com.example.admin.AdminAnalyticsEngine.buildReportContent(
            com.example.admin.ReportExportFormat.JSON,
            summary,
            users,
            tickets,
            logs,
            nowMs
        )
        val parsedJson = org.json.JSONObject(jsonStr)
        assertEquals(1, parsedJson.getJSONObject("metrics").getInt("dau"))
        assertEquals(3, parsedJson.getJSONArray("users").length())
        assertEquals(1, parsedJson.getJSONArray("recentAuditLogs").length())

        val md = com.example.admin.AdminAnalyticsEngine.buildReportContent(
            com.example.admin.ReportExportFormat.SUMMARY_REPORT,
            summary,
            users,
            tickets,
            logs,
            nowMs
        )
        assertTrue(md.contains("# Lereon Studio — Admin Executive Report"))
        assertTrue(md.contains("REPORT_EXPORTED"))
    }

    @Test
    fun `test AdminBackendDialog renders Analytics AuditLogs ExportModal and SuperAdmin gating`() {
        val nowTs = com.google.firebase.Timestamp.now()
        val users = listOf(
            com.example.data.remote.UserProfileDoc(
                uid = "dev_1",
                displayName = "Dev One",
                email = "dev1@lereon.dev",
                authProvider = "google",
                role = "developer",
                status = "active",
                fileCount = 8L,
                lastLoginAt = nowTs
            )
        )
        val logs = listOf(
            com.example.data.remote.AdminAuditLogDoc(
                id = "log_1",
                actorUid = "super_1",
                actorEmail = "lereontechnologies@gmail.com",
                actionType = "ROLE_CHANGE",
                targetLabel = "dev1@lereon.dev",
                details = "Granted admin"
            )
        )
        var exportedFormat: com.example.admin.ReportExportFormat? = null
        var exportedShareFlag = false
        val isSuperAdminFlag = androidx.compose.runtime.mutableStateOf(false)

        composeTestRule.setContent {
            com.example.ui.components.AdminBackendDialog(
                currentUid = "admin_1",
                isSuperAdmin = isSuperAdminFlag.value,
                globalConfig = com.example.data.remote.AdminConfigDoc(),
                users = users,
                admins = emptyList(),
                announcements = emptyList(),
                feedbackTickets = emptyList(),
                auditLogs = logs,
                inspectedUser = null,
                inspectedUserFiles = emptyList(),
                isLoadingUserFiles = false,
                adminStatusMessage = null,
                onDismiss = {},
                onSaveGlobalConfig = { _, _, _, _, _ -> },
                onUpdateUserStatus = { _, _ -> },
                onGrantAdmin = { _, _ -> },
                onRevokeAdmin = {},
                onInspectUserFiles = {},
                onCloseInspectFiles = {},
                onCreateAnnouncement = { _, _, _ -> },
                onToggleAnnouncementActive = {},
                onDeleteAnnouncement = {},
                onUpdateFeedback = { _, _, _ -> },
                onExportReport = { fmt, share ->
                    exportedFormat = fmt
                    exportedShareFlag = share
                }
            )
        }

        // Analytics tab shows DAU/WAU/MAU KPIs
        composeTestRule.onNodeWithTag("admin_tab_analytics").assertIsDisplayed()
        composeTestRule.onNodeWithText("DAU (24h)").assertIsDisplayed()
        composeTestRule.onNodeWithText("WAU (7d)").assertIsDisplayed()
        composeTestRule.onNodeWithText("MAU (30d)").assertIsDisplayed()

        // Users tab checks Super-Admin gating
        composeTestRule.onNodeWithTag("admin_tab_users").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_toggle_role_dev_1").assertDoesNotExist()
        isSuperAdminFlag.value = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_toggle_role_dev_1").performScrollTo().assertIsDisplayed()

        // Audit logs tab displays audit event
        composeTestRule.onNodeWithTag("admin_tab_audit_logs").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_audit_filter_role_change").assertIsDisplayed()
        composeTestRule.onNodeWithText("ROLE_CHANGE").assertIsDisplayed()

        // Export sheet triggers JSON Save to Device
        composeTestRule.onNodeWithTag("admin_export_report_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("export_save_device_json").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(com.example.admin.ReportExportFormat.JSON, exportedFormat)
        assertFalse(exportedShareFlag)
    }

    @Test
    fun `test LereonThemeEngine builds Light Dark AMOLED schemes and persists SettingsDataStore surface mode`() = runBlocking {
        val amoled = com.example.ui.theme.LereonThemeEngine.buildWorkspaceColorScheme(
            primaryColor = 0xFF00D8FF,
            secondaryColor = 0xFF7C4DFF,
            themePreset = "Metallic Cobalt (Logo)",
            surfaceModeRaw = "AMOLED"
        )
        assertEquals(androidx.compose.ui.graphics.Color(0xFF000000), amoled.background)

        val light = com.example.ui.theme.LereonThemeEngine.buildWorkspaceColorScheme(
            primaryColor = 0xFFFFFFFF,
            secondaryColor = 0xFF7C4DFF,
            themePreset = "Custom",
            surfaceModeRaw = "LIGHT"
        )
        assertEquals(androidx.compose.ui.graphics.Color(0xFFF6F8FC), light.background)
        // Very light white accent should clamp/darken for contrast on light surfaces
        assertTrue(light.primary != androidx.compose.ui.graphics.Color(0xFFFFFFFF))
        assertEquals(0xFF10B981L, com.example.ui.theme.LereonThemeEngine.parseHexColorOrNull("#10b981"))
        assertEquals(null, com.example.ui.theme.LereonThemeEngine.parseHexColorOrNull("nothex"))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val ds = com.example.data.local.SettingsDataStore(context)
        ds.updateThemeSettings(
            primary = 0xFF10B981L,
            secondary = 0xFF38BDF8L,
            preset = "Custom Palette",
            surfaceMode = "AMOLED"
        )
        val saved = ds.settingsFlow.first()
        assertEquals("AMOLED", saved.themeSurfaceMode)
        assertEquals(0xFF10B981L, saved.primaryColor)
        assertEquals("Custom Palette", saved.themePreset)
    }

    @Test
    fun `test SettingsDialog Theme Studio updates surface mode custom hex and resets cleanly`() {
        var savedPrimary = 0L
        var savedSecondary = 0L
        var savedPreset = ""
        var savedMode = ""

        composeTestRule.setContent {
            com.example.ui.components.SettingsDialog(
                settings = com.example.data.local.UserSettings(),
                initialSection = com.example.ui.components.SettingsSection.THEME,
                onDismiss = {},
                onUpdateThemeColors = { _, _, _ -> },
                onUpdateThemeSettings = { p, s, preset, mode ->
                    savedPrimary = p
                    savedSecondary = s
                    savedPreset = preset
                    savedMode = mode
                },
                onUpdateAutoSave = {},
                onUpdateAutoSaveDebounce = {},
                onUpdateEditorPreferences = { _, _, _, _ -> },
                onUpdateAiConfig = { _, _, _, _ -> }
            )
        }

        composeTestRule.onNodeWithTag("theme_surface_mode_amoled").assertIsDisplayed().performClick()
        assertEquals("AMOLED", savedMode)

        composeTestRule.onNodeWithTag("custom_primary_hex_input").performScrollTo().performTextReplacement("#FF3366")
        composeTestRule.onNodeWithTag("apply_custom_theme_btn").performScrollTo().performClick()
        assertEquals(0xFFFF3366L, savedPrimary)
        assertEquals("Custom Theme", savedPreset)

        composeTestRule.onNodeWithTag("reset_theme_btn").performScrollTo().performClick()
        assertEquals(0xFF00D8FFL, savedPrimary)
        assertEquals(0xFF7C4DFFL, savedSecondary)
        assertEquals("Metallic Cobalt (Logo)", savedPreset)
        assertEquals("AUTO", savedMode)
    }

    @Test
    fun `test CodeDiffCalculator and CodeDiffDialog compute line diffs and revert to baseline`() {
        val diff = com.example.ui.components.CodeDiffCalculator.computeLineDiff(
            original = "val a = 1\nval b = 2\nval c = 3",
            modified = "val a = 1\nval b = 99\nval c = 3\nval d = 4"
        )
        assertTrue(diff.any { it.kind == com.example.ui.components.DiffLineKind.REMOVED && it.text == "val b = 2" })
        assertTrue(diff.any { it.kind == com.example.ui.components.DiffLineKind.ADDED && it.text == "val b = 99" })
        assertTrue(diff.any { it.kind == com.example.ui.components.DiffLineKind.ADDED && it.text == "val d = 4" })

        var reverted = false
        composeTestRule.setContent {
            com.example.ui.components.CodeDiffDialog(
                filePath = "src/Main.kt",
                baselineText = "val x = 1",
                currentText = "val x = 2",
                onRevertToBaseline = { reverted = true },
                onDismiss = {}
            )
        }
        composeTestRule.onNodeWithText("src/Main.kt • +1 / -1 lines").assertIsDisplayed()
        composeTestRule.onNodeWithTag("diff_revert_btn").assertIsDisplayed().performClick()
        assertTrue(reverted)
    }

    @Test
    fun `test FileExplorerView renders collapsible Open Editors and device folder controls`() {
        val sampleFile = FileEntity(
            name = "main.py",
            path = "src/main.py",
            parentPath = "src",
            content = "print('hi')",
            extension = "py",
            isFolder = false
        )
        var openedFolder = false
        var refreshedFolder = false
        var closedTabName = ""

        composeTestRule.setContent {
            com.example.ui.components.FileExplorerView(
                files = listOf(sampleFile),
                activeFile = sampleFile,
                searchQuery = "",
                dirtyFiles = listOf(sampleFile),
                isCreatingFileDialog = false,
                isCreatingFolder = false,
                newFileInput = "",
                renamingFile = null,
                renameInput = "",
                deletingFile = null,
                onSearchChange = {},
                onSelectFile = {},
                onStartCreateFile = {},
                onCancelCreateFile = {},
                onNewFileInputChange = {},
                onConfirmCreateFile = {},
                onStartRename = {},
                onCancelRename = {},
                onRenameInputChange = {},
                onConfirmRename = {},
                onStartDelete = {},
                onCancelDelete = {},
                onConfirmDelete = {},
                onDuplicateFile = {},
                onToggleStar = {},
                onShareFile = {},
                openTabs = listOf(sampleFile),
                hasLinkedDeviceFolder = true,
                onOpenDeviceFolder = { openedFolder = true },
                onRefreshDeviceFolder = { refreshedFolder = true },
                onCloseTab = { closedTabName = it.name }
            )
        }

        composeTestRule.onNodeWithTag("explorer_open_folder_btn").assertIsDisplayed().performClick()
        assertTrue(openedFolder)
        composeTestRule.onNodeWithTag("explorer_refresh_device_btn").assertIsDisplayed().performClick()
        assertTrue(refreshedFolder)

        composeTestRule.onNodeWithTag("open_editor_item_main.py").assertIsDisplayed()
        composeTestRule.onNodeWithTag("close_open_editor_main.py").performClick()
        assertEquals("main.py", closedTabName)

        // Collapse Open Editors header
        composeTestRule.onNodeWithTag("explorer_open_editors_header").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("open_editor_item_main.py").assertDoesNotExist()
    }

    @Test
    fun `test CommandPaletteDialog supports Quick Open modes and has no theme switcher`() {
        val sampleFile = FileEntity(
            name = "app.py",
            path = "app.py",
            parentPath = "",
            content = "def compute_total():\n    return 42\n",
            extension = "py",
            isFolder = false
        )
        var jumpedLine = -1

        composeTestRule.setContent {
            com.example.ui.components.CommandPaletteDialog(
                files = listOf(sampleFile),
                onDismiss = {},
                onSelectFile = {},
                onFormatActiveFile = {},
                onOpenQualitySuite = {},
                onOpenExtensions = {},
                onOpenProjectMemory = {},
                onOpenFileHistory = {},
                onOpenTrashRecovery = {},
                onOpenDeployment = {},
                onOpenGitHubWorkspace = {},
                onNewTerminalSession = {},
                onOpenProjectSearch = {},
                onOpenSettings = {},
                activeLanguage = CodeLanguage.PYTHON,
                editorText = sampleFile.content,
                onJumpToLine = { jumpedLine = it },
                hasActiveFile = true
            )
        }

        // Theme switchers belong strictly in Settings Appearance tab, not Command Palette
        composeTestRule.onNodeWithText("Switch Theme Preset").assertDoesNotExist()

        composeTestRule.onNodeWithTag("palette_mode_symbols").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("compute_total()").assertIsDisplayed()

        composeTestRule.onNodeWithTag("palette_mode_line").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("command_palette_search").performTextReplacement(":2")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palette_go_to_line_btn").performClick()
        assertEquals(2, jumpedLine)
    }

    @Test
    fun `test EditorView renders Welcome screen Breadcrumbs Diff button and Status bar`() {
        val sampleFile = FileEntity(
            name = "main.py",
            path = "src/main.py",
            parentPath = "src",
            content = "print('hello')\nx = 1",
            extension = "py",
            isFolder = false
        )
        val activeFileState = androidx.compose.runtime.mutableStateOf<FileEntity?>(null)
        var diffClicked = false
        var gitClicked = false

        composeTestRule.setContent {
            com.example.ui.components.EditorView(
                activeFile = activeFileState.value,
                openTabs = if (activeFileState.value != null) listOf(sampleFile) else emptyList(),
                editorText = activeFileState.value?.content ?: "",
                settings = com.example.data.local.UserSettings(),
                isAutoSaving = false,
                saveStatusText = "Saved",
                suggestions = emptyList(),
                showSuggestions = false,
                onEditorTextChange = {},
                onSelectTab = {},
                onCloseTab = {},
                onSaveExplicitly = {},
                onTogglePreview = {},
                onShareFile = {},
                onInsertSnippet = {},
                allWorkspaceFiles = listOf(sampleFile),
                hasUnsavedDiff = true,
                currentBranchName = "feature/vscode",
                onOpenDiff = { diffClicked = true },
                onOpenGitTab = { gitClicked = true }
            )
        }

        composeTestRule.onNodeWithTag("editor_welcome_view").assertIsDisplayed()
        composeTestRule.onNodeWithTag("welcome_open_folder_btn").assertIsDisplayed()

        activeFileState.value = sampleFile
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("editor_breadcrumbs_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("editor_diff_btn").assertIsDisplayed().performClick()
        assertTrue(diffClicked)

        composeTestRule.onNodeWithTag("editor_footer_status_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("status_branch_btn").performClick()
        assertTrue(gitClicked)
        composeTestRule.onNodeWithTag("status_line_col_btn").assertIsDisplayed()
    }

    @Test
    fun `test CodeStudioViewModel gates admin data for non-admins and reverts diff to baseline`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        if (com.google.firebase.FirebaseApp.getApps(context).isEmpty()) {
            com.google.firebase.FirebaseApp.initializeApp(
                context,
                com.google.firebase.FirebaseOptions.Builder()
                    .setApplicationId("1:1234567890:android:abcdef123456")
                    .setApiKey("AIzaSyDummyTestKey1234567890")
                    .setProjectId("test-project-id")
                    .build()
            )
        }
        val vm = com.example.ui.CodeStudioViewModel(context, "(default)")
        assertFalse(vm.uiState.value.isAdmin)
        vm.openAdminBackend()
        assertFalse(vm.uiState.value.isAdminBackendOpen)
        assertTrue(vm.uiState.value.adminUsers.isEmpty())
        assertTrue(vm.uiState.value.adminAuditLogs.isEmpty())

        // Create and edit a file, then verify openDiffDialog + revertActiveFileToBaseline
        vm.startCreateFile(false)
        vm.updateNewFileInput("diff_test.py")
        vm.confirmCreateFile()
        repeat(8) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            kotlinx.coroutines.delay(40)
        }
        val baselineText = vm.uiState.value.currentEditorText
        vm.onEditorTextChange("print('modified')")
        vm.openDiffDialog()
        assertTrue(vm.uiState.value.isDiffDialogOpen)
        vm.revertActiveFileToBaseline()
        assertFalse(vm.uiState.value.isDiffDialogOpen)
        assertEquals(baselineText, vm.uiState.value.currentEditorText)
    }

    private fun onNodeWithTextOrIdleCheck(text: String) {
        composeTestRule.onNodeWithText(text).assertIsDisplayed()
    }
}



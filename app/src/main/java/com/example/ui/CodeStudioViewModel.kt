package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.ai.AgentRole
import com.example.ai.AiConnectionTestResult
import com.example.ai.AiRouterEngine
import com.example.ai.AiTelemetrySnapshot
import com.example.ai.CodebaseIntelligence
import com.example.ai.CopilotBugDiagnostic
import com.example.ai.CopilotCompletionResult
import com.example.ai.CopilotEngine
import com.example.ai.CopilotGenerationResult
import com.example.ai.MultiAiMode
import com.example.ai.MultiAiOrchestrator
import com.example.ai.MultiAiRunState
import com.example.ai.MultiAiSlotSpec
import com.example.ai.ProjectDependencyItem
import com.example.ai.ProjectIntelligenceReport
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.example.data.local.AppDatabase
import com.example.data.local.DeletedProjectEntity
import com.example.data.local.DirectoryEntity
import com.example.data.local.FileEntity
import com.example.data.local.FileHistoryEntity
import com.example.data.local.GitBranchEntity
import com.example.data.local.GitCommitEntity
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectMemoryEntity
import com.example.data.local.SettingsDataStore
import com.example.admin.AdminAnalyticsEngine
import com.example.admin.ReportExportFormat
import com.example.data.local.UserSettings
import com.example.data.remote.AdminAuditLogDoc
import com.example.data.remote.AdminConfigDoc
import com.example.data.remote.AdminMemberDoc
import com.example.data.remote.AnnouncementDoc
import com.example.data.remote.CloudFileDoc
import com.example.data.remote.FeedbackDoc
import com.example.data.remote.UserProfileDoc
import com.example.data.repository.AdminRepository
import com.example.data.repository.CloudSyncRepository
import com.example.data.repository.FileRepository
import com.example.ui.theme.LereonThemeEngine
import com.example.deployment.DeploymentEngine
import com.example.deployment.DeploymentSummary
import com.example.model.AiActionType
import com.example.model.AiAgentAction
import com.example.model.AiProvider
import com.example.model.ChatMessage
import com.example.model.CodeIssue
import com.example.model.CodeLanguage
import com.example.model.CodeSnippet
import com.example.model.MessageSender
import com.example.model.ProjectSearchMatch
import com.example.model.SplitPaneMode
import com.example.model.TerminalLine
import com.example.model.TerminalLineType
import com.example.quality.QualityEngine
import com.example.quality.QualityTestReport
import com.example.runtime.CodeRunResult
import com.example.runtime.CodeRunnerEngine
import com.example.runtime.ExecutionEngineKind
import com.example.runtime.PythonInterpreter
import com.example.runtime.RunConsoleState
import com.example.security.CommandSupportLevel
import com.example.security.SecurityEngine
import com.example.ui.companion.CompanionContextBuilder
import com.example.ui.companion.CompanionContextMode
import com.example.ui.companion.CompanionMessage
import com.example.ui.companion.FloatingCompanionState
import com.example.ui.components.LegalPolicyTab
import com.example.ui.components.SettingsSection
import com.example.util.AiAgentEngine
import com.example.util.CodeFormatter
import com.example.util.DeviceFileBridge
import com.example.util.DeviceWorkspaceManager
import com.example.util.GitHubRepoSummary
import com.example.util.GitHubService
import com.example.util.NotificationHelper
import com.example.util.SnippetService
import com.example.util.SymbolOutlineEngine
import com.example.util.SyncManager
import com.example.util.SyncStatus
import com.example.util.TerminalExecutor
import com.example.util.TerminalSessionState
import com.example.util.ZipExporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

enum class NavigationTab(val label: String) {
    PROJECTS("Projects"),
    EDITOR("Editor"),
    EXPLORER("Files"),
    GIT("Git"),
    AI("AI Assistant"),
    TERMINAL("Terminal")
}

data class AgentStepItem(
    val label: String,
    val done: Boolean = false,
    val inProgress: Boolean = false
)

data class AgentProgressState(
    val active: Boolean = false,
    val roleLabel: String = "",
    val summary: String = "",
    val progressFraction: Float = 0f,
    val steps: List<AgentStepItem> = emptyList()
)

data class CodeStudioUiState(
    val projects: List<ProjectEntity> = emptyList(),
    val activeProject: ProjectEntity? = null,
    val directories: List<DirectoryEntity> = emptyList(),
    val files: List<FileEntity> = emptyList(),
    val allFilesUnfiltered: List<FileEntity> = emptyList(),
    val syncingProjectId: Long? = null,
    val dashboardStatusMessage: String? = null,
    val activeFile: FileEntity? = null,
    val openTabs: List<FileEntity> = emptyList(),
    val currentEditorText: String = "",
    val searchQuery: String = "",
    val dirtyFiles: List<FileEntity> = emptyList(),
    val stagedFiles: List<FileEntity> = emptyList(),
    val unstagedFiles: List<FileEntity> = emptyList(),
    val gitCommits: List<GitCommitEntity> = emptyList(),
    val gitBranches: List<GitBranchEntity> = emptyList(),
    val currentBranchName: String = "main",
    val unpushedCount: Int = 0,
    val isPushingGit: Boolean = false,
    val currentTab: NavigationTab = NavigationTab.PROJECTS,
    val isAutoSaving: Boolean = false,
    val lastSaveStatus: String = "Saved on device",
    val commitMessage: String = "",
    val terminalLines: List<TerminalLine> = listOf(
        TerminalLine("Lereon Studio Shell v2.0 (LEREON Technologies)", TerminalLineType.SYSTEM),
        TerminalLine("Real OS process execution ready. Type 'help' for commands.", TerminalLineType.OUTPUT)
    ),
    val terminalInput: String = "",
    val terminalHistory: List<String> = listOf("ls -la", "git status", "pwd", "help"),
    val terminalHistoryIndex: Int = -1,
    val terminalWorkingDir: String = "~/workspace",
    val isTerminalRunning: Boolean = false,
    val isTerminalOpen: Boolean = false,
    val isPreviewOpen: Boolean = false,
    val isSettingsOpen: Boolean = false,
    val isBranchDialogOpen: Boolean = false,
    val isCreatingFileDialog: Boolean = false,
    val isCreatingFolder: Boolean = false,
    val newFileInput: String = "",
    val renamingFile: FileEntity? = null,
    val renameInput: String = "",
    val deletingFile: FileEntity? = null,
    val settings: UserSettings = UserSettings(),
    val suggestions: List<CodeSnippet> = emptyList(),
    val showSuggestions: Boolean = false,
    val chatMessages: List<ChatMessage> = listOf(
        ChatMessage(
            sender = MessageSender.AI,
            text = "Welcome to Lereon Studio! I am your agentic AI coding assistant by LEREON Technologies. I can inspect your project, find bugs, write new files, apply fixes straight to your device, and run terminal commands. Add your own Google Gemini, Anthropic, OpenAI, Groq, OpenRouter, or Ollama API key in Settings -> AI Models to get started."
        )
    ),
    val isAiLoading: Boolean = false,
    val workspaceIssues: List<CodeIssue> = emptyList(),
    val isProjectSearchOpen: Boolean = false,
    val initialProjectSearchQuery: String = "",
    val targetEditorLine: Int? = null,
    val syncStatus: SyncStatus = SyncStatus(),
    val signedInUid: String = "",
    val signedInEmail: String = "",
    val signedInName: String = "",
    val authProvider: String = "google",
    val isAdmin: Boolean = false,
    val isSuperAdmin: Boolean = false,
    val userProfile: UserProfileDoc? = null,
    val globalConfig: AdminConfigDoc? = null,
    val activeAnnouncements: List<AnnouncementDoc> = emptyList(),
    val dismissedAnnouncementIds: Set<String> = emptySet(),
    val myFeedbackTickets: List<FeedbackDoc> = emptyList(),
    val adminUsers: List<UserProfileDoc> = emptyList(),
    val adminMembers: List<AdminMemberDoc> = emptyList(),
    val adminAllAnnouncements: List<AnnouncementDoc> = emptyList(),
    val adminAllFeedback: List<FeedbackDoc> = emptyList(),
    val inspectedUser: UserProfileDoc? = null,
    val inspectedUserFiles: List<CloudFileDoc> = emptyList(),
    val isLoadingUserFiles: Boolean = false,
    val isSetupGuideOpen: Boolean = false,
    val isAdminBackendOpen: Boolean = false,
    val isSupportDialogOpen: Boolean = false,
    val isSubmittingFeedback: Boolean = false,
    val supportStatusMessage: String? = null,
    val adminStatusMessage: String? = null,
    val initialSettingsSection: SettingsSection = SettingsSection.AI_MODELS,
    val githubRepos: List<GitHubRepoSummary> = emptyList(),
    val isLinkingGitHub: Boolean = false,
    val githubStatusMessage: String? = null,
    // Lereon Studio 2.0 Upgrades
    val selectedAgentRole: AgentRole = AgentRole.GENERAL,
    val aiTelemetry: AiTelemetrySnapshot = AiTelemetrySnapshot(),
    val qualityReport: QualityTestReport? = null,
    val projectMemory: ProjectMemoryEntity? = null,
    val fileHistory: List<FileHistoryEntity> = emptyList(),
    val deletedProjects: List<DeletedProjectEntity> = emptyList(),
    val terminalSessions: List<TerminalSessionState> = listOf(
        TerminalSessionState(id = "session_1", title = "sh #1")
    ),
    val activeTerminalSessionId: String = "session_1",
    val isTerminalExpanded: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isCommandPaletteOpen: Boolean = false,
    val isQualityDialogOpen: Boolean = false,
    val isExtensionsDialogOpen: Boolean = false,
    val isMemoryDialogOpen: Boolean = false,
    val isTrashDialogOpen: Boolean = false,
    val isFileHistoryDialogOpen: Boolean = false,
    val isDeploymentDialogOpen: Boolean = false,
    val isGitHubModalOpen: Boolean = false,
    val isTestingAiConnection: Boolean = false,
    val aiConnectionTestResult: AiConnectionTestResult? = null,
    val deploymentStatusMessage: String? = null,
    val isWebIdePreviewOpen: Boolean = false,
    // AI Code Copilot & Legal Policy Compliance
    val isCopilotDrawerOpen: Boolean = false,
    val copilotPromptInput: String = "",
    val isCopilotBusy: Boolean = false,
    val copilotModeLabel: String = "",
    val copilotError: String? = null,
    val copilotCompletion: CopilotCompletionResult? = null,
    val copilotDiagnostics: List<CopilotBugDiagnostic> = emptyList(),
    val copilotGeneration: CopilotGenerationResult? = null,
    val isLegalDialogOpen: Boolean = false,
    val legalDialogInitialTab: LegalPolicyTab = LegalPolicyTab.PRIVACY,
    // Lereon Studio 2.0 Extended Utilities & Live Agent Pipeline
    val agentProgress: AgentProgressState = AgentProgressState(),
    val isDevToolboxOpen: Boolean = false,
    val isProjectSettingsOpen: Boolean = false,
    val editingProjectTarget: ProjectEntity? = null,
    // Simultaneous Multi-AI & Auth Session Mode
    val isFirebaseBacked: Boolean = true,
    val multiAiMode: MultiAiMode = MultiAiMode.SINGLE,
    val selectedTeamRoles: List<AgentRole> = listOf(AgentRole.PLANNING, AgentRole.CODING, AgentRole.REVIEW),
    val selectedArenaSlots: List<MultiAiSlotSpec> = emptyList(),
    val multiAiRunState: MultiAiRunState = MultiAiRunState(),
    // Floating AI Companion
    val companionState: FloatingCompanionState = FloatingCompanionState(),
    // Cloud & Firestore error surfacing
    val cloudErrorMessage: String? = null,
    // On-device Multi-Language Code Runner & Real IDE Tools
    val runConsoleState: RunConsoleState = RunConsoleState(),
    val isSymbolOutlineOpen: Boolean = false,
    val isSnippetLibraryOpen: Boolean = false,
    // Admin Audit Logs, Working-Tree Diff & Two-Way Device Folder Sync
    val adminAuditLogs: List<AdminAuditLogDoc> = emptyList(),
    val isDiffDialogOpen: Boolean = false,
    val savedBaselineByFileId: Map<Long, String> = emptyMap(),
    val isRefreshingDeviceFolder: Boolean = false,
    // Bottom Problems Drawer & Split-Pane Dual Workspace
    val isProblemsDrawerOpen: Boolean = false,
    val problemsSeverityFilter: String = "ALL",
    val splitPaneMode: SplitPaneMode = SplitPaneMode.NONE,
    val secondaryFile: FileEntity? = null,
    val secondaryEditorText: String = "",
    val splitRatio: Float = 0.5f
)

@OptIn(ExperimentalCoroutinesApi::class)
class CodeStudioViewModel(
    application: Application,
    databaseId: String = application.getString(R.string.firestore_database_id)
) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val workspaceManager = DeviceWorkspaceManager(application)
    private val repository = FileRepository(
        fileDao = database.fileDao(),
        gitCommitDao = database.gitCommitDao(),
        gitBranchDao = database.gitBranchDao(),
        chatMessageDao = database.chatMessageDao(),
        workspaceManager = workspaceManager,
        projectDao = database.projectDao(),
        directoryDao = database.directoryDao(),
        fileHistoryDao = database.fileHistoryDao(),
        projectMemoryDao = database.projectMemoryDao(),
        deletedProjectDao = database.deletedProjectDao()
    )
    private val settingsDataStore = SettingsDataStore(application)
    private val cloudSyncRepository = CloudSyncRepository(application, databaseId)
    private val adminRepository = AdminRepository(application, databaseId)
    val syncManager = SyncManager(application, settingsDataStore, cloudSyncRepository)
    private val terminalExecutor = TerminalExecutor(workspaceManager.workspaceDir)

    private val _uiState = MutableStateFlow(
        CodeStudioUiState(terminalWorkingDir = terminalExecutor.relativeCwdDisplay())
    )
    val uiState: StateFlow<CodeStudioUiState> = _uiState.asStateFlow()

    private var autoSaveJob: Job? = null
    private var secondaryAutoSaveJob: Job? = null
    private var cloudAutoSyncJob: Job? = null
    private var terminalProcessJob: Job? = null
    private var aiRequestJob: Job? = null
    private var companionJob: Job? = null
    private var copilotJob: Job? = null
    private var copilotDiagnosticsJob: Job? = null
    private var fileHistoryJob: Job? = null
    private val userSessionJobs = mutableListOf<Job>()
    private var initialOnboardingChecked = false
    private val undoStacks = mutableMapOf<Long, ArrayDeque<String>>()
    private val redoStacks = mutableMapOf<Long, ArrayDeque<String>>()

    init {
        viewModelScope.launch {
            // Keep fresh workspace strictly user-owned (zero default projects)
            repository.ensureDefaultBranchOnly()
            repository.ensureDiskWorkspaceSynced()
        }

        viewModelScope.launch {
            repository.allProjects.collect { projList ->
                _uiState.value = _uiState.value.copy(projects = projList)
            }
        }

        viewModelScope.launch {
            repository.allFilesUnfiltered.collect { allRaw ->
                _uiState.value = _uiState.value.copy(allFilesUnfiltered = allRaw)
            }
        }

        viewModelScope.launch {
            repository.activeProject.collect { proj ->
                _uiState.value = _uiState.value.copy(activeProject = proj)
            }
        }

        viewModelScope.launch {
            repository.allDirectories.collect { dirs ->
                _uiState.value = _uiState.value.copy(directories = dirs)
            }
        }

        viewModelScope.launch {
            repository.allFiles.collect { fileList ->
                syncManager.updateCacheStats(fileList)
                val enableSecretGuard = _uiState.value.settings.extSecretGuard
                val report = QualityEngine.analyzeAndRunTests(fileList, enableSecretGuard = enableSecretGuard)
                val issues = if (_uiState.value.settings.extAutoLint) report.issues else emptyList()
                _uiState.value = _uiState.value.let { state ->
                    val updatedActive = fileList.find { it.id == state.activeFile?.id }
                        ?: state.activeFile?.let { active -> fileList.find { it.path == active.path && it.projectId == active.projectId } }
                        ?: fileList.firstOrNull { !it.isFolder }

                    val updatedTabs = state.openTabs.mapNotNull { tab ->
                        fileList.find { it.id == tab.id }
                    }.let { tabs ->
                        if (tabs.isEmpty() && updatedActive != null) listOf(updatedActive) else tabs
                    }

                    val switchedActiveFile = updatedActive?.id != state.activeFile?.id
                    if (switchedActiveFile && updatedActive != null) {
                        observeFileHistoryFor(updatedActive.id)
                    }
                    state.copy(
                        files = fileList,
                        activeFile = updatedActive,
                        openTabs = updatedTabs,
                        workspaceIssues = issues,
                        qualityReport = report,
                        canUndo = updatedActive?.let { (undoStacks[it.id]?.isNotEmpty() == true) } ?: false,
                        canRedo = updatedActive?.let { (redoStacks[it.id]?.isNotEmpty() == true) } ?: false,
                        currentEditorText = if (switchedActiveFile || (state.activeFile == null && updatedActive != null)) {
                            updatedActive?.content ?: ""
                        } else {
                            state.currentEditorText
                        }
                    )
                }
            }
        }

        viewModelScope.launch {
            repository.activeProject.flatMapLatest { proj ->
                if (proj != null) repository.observeProjectMemory(proj.id) else flowOf(null)
            }.collect { mem ->
                _uiState.value = _uiState.value.copy(projectMemory = mem)
            }
        }

        viewModelScope.launch {
            repository.observeDeletedProjects().collect { deletedList ->
                _uiState.value = _uiState.value.copy(deletedProjects = deletedList)
            }
        }

        viewModelScope.launch {
            AiRouterEngine.telemetry.collect { snap ->
                _uiState.value = _uiState.value.copy(aiTelemetry = snap)
            }
        }

        viewModelScope.launch {
            syncManager.syncStatus.collect { status ->
                _uiState.value = _uiState.value.copy(syncStatus = status)
            }
        }

        viewModelScope.launch {
            repository.dirtyFiles.collect { dirtyList ->
                _uiState.value = _uiState.value.copy(dirtyFiles = dirtyList)
            }
        }

        viewModelScope.launch {
            repository.stagedFiles.collect { stagedList ->
                _uiState.value = _uiState.value.copy(stagedFiles = stagedList)
            }
        }

        viewModelScope.launch {
            repository.unstagedChanges.collect { unstagedList ->
                _uiState.value = _uiState.value.copy(unstagedFiles = unstagedList)
            }
        }

        viewModelScope.launch {
            repository.gitCommits.collect { commitList ->
                _uiState.value = _uiState.value.copy(gitCommits = commitList)
            }
        }

        viewModelScope.launch {
            repository.allBranches.collect { branchList ->
                val curr = branchList.find { it.isCurrent }?.name ?: "main"
                _uiState.value = _uiState.value.copy(
                    gitBranches = branchList,
                    currentBranchName = curr
                )
            }
        }

        viewModelScope.launch {
            repository.unpushedCount.collect { count ->
                _uiState.value = _uiState.value.copy(unpushedCount = count)
            }
        }

        viewModelScope.launch {
            settingsDataStore.settingsFlow.collect { newSettings ->
                val prevProvider = _uiState.value.settings.aiProvider
                val shouldAutoShowGuide = if (!initialOnboardingChecked) {
                    initialOnboardingChecked = true
                    !newSettings.hasCompletedOnboarding
                } else {
                    false
                }
                _uiState.value = _uiState.value.copy(
                    settings = newSettings,
                    isSetupGuideOpen = if (shouldAutoShowGuide) true else _uiState.value.isSetupGuideOpen
                )
                syncManager.applyPersistedSyncState(
                    timestamp = newSettings.lastSyncTimestamp,
                    statusMessage = newSettings.lastSyncStatusMessage,
                    syncedFilesCount = newSettings.lastSyncedFilesCount,
                    succeeded = newSettings.lastSyncSucceeded
                )
                if (prevProvider != newSettings.aiProvider || _uiState.value.chatMessages.size <= 1) {
                    loadPersistedChat(newSettings.aiProvider)
                }
            }
        }
    }

    fun bindSignedInUser(
        uid: String,
        displayName: String,
        email: String,
        isEmailVerified: Boolean,
        authProvider: String,
        isFirebaseBacked: Boolean = true
    ) {
        if (uid.isBlank() ||
            (_uiState.value.signedInUid == uid && _uiState.value.isFirebaseBacked == isFirebaseBacked)
        ) {
            return
        }
        userSessionJobs.forEach { it.cancel() }
        userSessionJobs.clear()

        _uiState.value = _uiState.value.copy(
            signedInUid = uid,
            signedInName = displayName,
            signedInEmail = email,
            authProvider = authProvider,
            isFirebaseBacked = isFirebaseBacked
        )

        if (authProvider == "github" && _uiState.value.settings.githubAccessToken.isNotBlank()) {
            refreshGitHubRepos()
        }

        if (!isFirebaseBacked) {
            _uiState.value = _uiState.value.copy(
                isAdmin = false,
                isSuperAdmin = false,
                userProfile = null,
                adminUsers = emptyList(),
                adminMembers = emptyList(),
                adminAllAnnouncements = emptyList(),
                adminAllFeedback = emptyList(),
                adminAuditLogs = emptyList()
            )
            return
        }

        userSessionJobs += viewModelScope.launch {
            adminRepository.observeGlobalConfig().collect { res ->
                res.onSuccess { cfg ->
                    _uiState.value = _uiState.value.copy(globalConfig = cfg)
                }
            }
        }

        userSessionJobs += viewModelScope.launch {
            adminRepository.observeActiveAnnouncements().collect { res ->
                res.onSuccess { list ->
                    _uiState.value = _uiState.value.copy(activeAnnouncements = list)
                }
            }
        }

        userSessionJobs += viewModelScope.launch {
            adminRepository.observeMyUserProfile(uid).collect { res ->
                res.onSuccess { prof ->
                    _uiState.value = _uiState.value.copy(
                        userProfile = prof,
                        cloudErrorMessage = null
                    )
                }.onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        cloudErrorMessage = "Firestore profile listener error: ${err.localizedMessage ?: err.javaClass.simpleName}"
                    )
                }
            }
        }

        userSessionJobs += viewModelScope.launch {
            adminRepository.observeMyFeedback(uid).collect { res ->
                res.onSuccess { items ->
                    _uiState.value = _uiState.value.copy(myFeedbackTickets = items)
                }
            }
        }

        userSessionJobs += viewModelScope.launch {
            val adminAllowed = adminRepository.checkIsAdmin(uid, email, isEmailVerified)
            val superAllowed = adminRepository.isSuperAdmin(email, isEmailVerified)
            _uiState.value = _uiState.value.copy(
                isAdmin = adminAllowed,
                isSuperAdmin = superAllowed
            )
            if (adminAllowed) {
                startAdminCollectors()
            }
        }
    }

    private fun startAdminCollectors() {
        userSessionJobs += viewModelScope.launch {
            adminRepository.observeAllUsers().collect { res ->
                res.onSuccess { list ->
                    _uiState.value = _uiState.value.copy(adminUsers = list)
                }
            }
        }
        userSessionJobs += viewModelScope.launch {
            adminRepository.observeAdmins().collect { res ->
                res.onSuccess { list ->
                    _uiState.value = _uiState.value.copy(adminMembers = list)
                }
            }
        }
        userSessionJobs += viewModelScope.launch {
            adminRepository.observeAllAnnouncements().collect { res ->
                res.onSuccess { list ->
                    _uiState.value = _uiState.value.copy(adminAllAnnouncements = list)
                }
            }
        }
        userSessionJobs += viewModelScope.launch {
            adminRepository.observeAllFeedback().collect { res ->
                res.onSuccess { list ->
                    _uiState.value = _uiState.value.copy(adminAllFeedback = list)
                }
            }
        }
        userSessionJobs += viewModelScope.launch {
            adminRepository.observeAuditLogs(limitCount = 100L).collect { res ->
                res.onSuccess { list ->
                    _uiState.value = _uiState.value.copy(adminAuditLogs = list)
                }
            }
        }
    }

    // --- Tab Switching ---
    fun switchTab(tab: NavigationTab) {
        _uiState.value = _uiState.value.copy(currentTab = tab)
    }

    // --- Project Dashboard & Directory Tree Operations ---
    fun createProject(name: String, description: String, template: String) {
        viewModelScope.launch {
            autoSaveJob?.cancel()
            val res = repository.createProject(name, description, template)
            res.onSuccess { created ->
                _uiState.value = _uiState.value.copy(
                    activeFile = null,
                    openTabs = emptyList(),
                    currentEditorText = "",
                    dashboardStatusMessage = "Created project '${created.name}'",
                    currentTab = NavigationTab.EXPLORER
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    dashboardStatusMessage = "Create failed: ${err.message}"
                )
            }
        }
    }

    fun openProject(project: ProjectEntity) {
        viewModelScope.launch {
            autoSaveJob?.cancel()
            val res = repository.openProject(project.id)
            res.onSuccess { opened ->
                _uiState.value = _uiState.value.copy(
                    activeFile = null,
                    openTabs = emptyList(),
                    currentEditorText = "",
                    dashboardStatusMessage = "Opened '${opened.name}'",
                    currentTab = NavigationTab.EDITOR
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    dashboardStatusMessage = "Open failed: ${err.message}"
                )
            }
        }
    }

    fun gitSyncProject(project: ProjectEntity) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                syncingProjectId = project.id,
                dashboardStatusMessage = "Running Git Sync for '${project.name}'..."
            )
            val gitRes = repository.syncProjectGit(project.id, _uiState.value.settings.gitAuthorName)
            gitRes.onSuccess { projectFiles ->
                val cloudRes = syncManager.triggerManualSync(_uiState.value.settings.cloudProvider, projectFiles)
                val summary = if (cloudRes.isSuccess) {
                    "Git & Cloud synced '${project.name}' (${projectFiles.size} files)"
                } else {
                    "Local Git synced '${project.name}' (${projectFiles.size} files)"
                }
                appendTerminalLine(TerminalLine("[project-git-sync] $summary", TerminalLineType.SUCCESS))
                NotificationHelper.showSyncNotification(getApplication(), "Git Sync Complete", summary)
                _uiState.value = _uiState.value.copy(
                    syncingProjectId = null,
                    dashboardStatusMessage = summary
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    syncingProjectId = null,
                    dashboardStatusMessage = "Git Sync failed: ${err.message}"
                )
            }
        }
    }

    fun deleteProject(project: ProjectEntity) {
        viewModelScope.launch {
            autoSaveJob?.cancel()
            val res = repository.deleteProject(project.id)
            res.onSuccess {
                _uiState.value = _uiState.value.copy(
                    activeFile = null,
                    openTabs = emptyList(),
                    currentEditorText = "",
                    dashboardStatusMessage = "Deleted project '${project.name}'"
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    dashboardStatusMessage = "Delete failed: ${err.message}"
                )
            }
        }
    }

    fun toggleDirectoryExpanded(dirPath: String, expanded: Boolean) {
        viewModelScope.launch {
            repository.setDirectoryExpanded(dirPath, expanded)
        }
    }

    // --- Search ---
    fun setSearchQuery(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query)
    }

    private fun observeFileHistoryFor(fileId: Long) {
        fileHistoryJob?.cancel()
        fileHistoryJob = viewModelScope.launch {
            repository.observeFileHistory(fileId).collect { list ->
                _uiState.value = _uiState.value.copy(fileHistory = list)
            }
        }
    }

    // --- File Selection & Tabs ---
    fun selectFile(file: FileEntity) {
        if (file.isFolder) return
        observeFileHistoryFor(file.id)
        val currentTabs = _uiState.value.openTabs.toMutableList()
        if (currentTabs.none { it.id == file.id }) {
            currentTabs.add(file)
        }
        val instantDiagnostics = CopilotEngine.detectLocalBugs(file, file.content)
        val updatedBaselines = _uiState.value.savedBaselineByFileId.toMutableMap().apply {
            putIfAbsent(file.id, file.content)
        }
        _uiState.value = _uiState.value.copy(
            activeFile = file,
            openTabs = currentTabs,
            currentEditorText = file.content,
            savedBaselineByFileId = updatedBaselines,
            showSuggestions = false,
            copilotCompletion = null,
            copilotGeneration = null,
            copilotError = null,
            copilotDiagnostics = instantDiagnostics,
            canUndo = undoStacks[file.id]?.isNotEmpty() == true,
            canRedo = redoStacks[file.id]?.isNotEmpty() == true,
            currentTab = NavigationTab.EDITOR
        )
    }

    fun closeTab(file: FileEntity) {
        val currentTabs = _uiState.value.openTabs.filter { it.id != file.id }
        val newActive = if (_uiState.value.activeFile?.id == file.id) {
            currentTabs.lastOrNull()
        } else {
            _uiState.value.activeFile
        }
        if (newActive != null) {
            observeFileHistoryFor(newActive.id)
        }
        _uiState.value = _uiState.value.copy(
            openTabs = currentTabs,
            activeFile = newActive,
            currentEditorText = newActive?.content ?: "",
            canUndo = newActive?.let { undoStacks[it.id]?.isNotEmpty() == true } ?: false,
            canRedo = newActive?.let { redoStacks[it.id]?.isNotEmpty() == true } ?: false
        )
    }

    // --- Editor Content & Automatic Device + Cloud Save ---
    fun onEditorTextChange(newText: String, recordUndo: Boolean = true) {
        val active = _uiState.value.activeFile ?: return
        val previousText = _uiState.value.currentEditorText
        if (recordUndo && previousText != newText) {
            val stack = undoStacks.getOrPut(active.id) { ArrayDeque() }
            if (stack.lastOrNull() != previousText) {
                stack.addLast(previousText)
                while (stack.size > 40) stack.removeFirst()
            }
            redoStacks[active.id]?.clear()
        }
        _uiState.value = _uiState.value.copy(
            currentEditorText = newText,
            lastSaveStatus = "Saving to device...",
            canUndo = undoStacks[active.id]?.isNotEmpty() == true,
            canRedo = redoStacks[active.id]?.isNotEmpty() == true
        )

        val lastWord = newText.takeLastWhile { it.isLetterOrDigit() || it == '_' }
        if (lastWord.length >= 2) {
            val langSnippets = SnippetService.getSnippetsForLanguage(active.language, lastWord)
            val contextSnippets = CopilotEngine.buildLocalContextSnippets(
                language = active.language,
                currentCode = newText,
                workspaceFiles = _uiState.value.files,
                queryWord = lastWord
            )
            val merged = (contextSnippets + langSnippets)
                .distinctBy { it.label }
                .take(6)
            _uiState.value = _uiState.value.copy(
                suggestions = merged,
                showSuggestions = merged.isNotEmpty()
            )
        } else {
            _uiState.value = _uiState.value.copy(showSuggestions = false)
        }

        // Real-time debounced multi-language bug detection for AI Copilot
        copilotDiagnosticsJob?.cancel()
        copilotDiagnosticsJob = viewModelScope.launch {
            delay(380L)
            val localBugs = CopilotEngine.detectLocalBugs(active, newText)
            _uiState.value = _uiState.value.copy(copilotDiagnostics = localBugs)
        }

        // Always automatically save edits to Room + device disk cleanly with debounce
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isAutoSaving = true)
            val delayMs = if (_uiState.value.settings.autoSaveEnabled) {
                _uiState.value.settings.autoSaveDebounceMs.coerceAtLeast(250L)
            } else {
                1200L
            }
            delay(delayMs)
            repository.updateContent(active.id, newText)
            val savedText = if (active.deviceUri.isNotBlank()) "Saved to device file" else "Saved"
            _uiState.value = _uiState.value.copy(
                isAutoSaving = false,
                lastSaveStatus = savedText
            )
            scheduleBackgroundCloudSync()
        }
    }

    fun undoEditorChange() {
        val active = _uiState.value.activeFile ?: return
        val stack = undoStacks[active.id] ?: return
        if (stack.isEmpty()) return
        val prev = stack.removeLast()
        val redo = redoStacks.getOrPut(active.id) { ArrayDeque() }
        redo.addLast(_uiState.value.currentEditorText)
        onEditorTextChange(prev, recordUndo = false)
    }

    fun redoEditorChange() {
        val active = _uiState.value.activeFile ?: return
        val stack = redoStacks[active.id] ?: return
        if (stack.isEmpty()) return
        val next = stack.removeLast()
        val undo = undoStacks.getOrPut(active.id) { ArrayDeque() }
        undo.addLast(_uiState.value.currentEditorText)
        onEditorTextChange(next, recordUndo = false)
    }

    fun formatActiveFile() {
        val active = _uiState.value.activeFile ?: return
        val formatted = CodeFormatter.formatCode(_uiState.value.currentEditorText, active.language)
        if (formatted != _uiState.value.currentEditorText) {
            onEditorTextChange(formatted, recordUndo = true)
        }
    }

    // --- Real IDE Tools: Code Execution, Symbol Outline, Snippets, Comment & Line Duplication ---
    fun runActiveFile() {
        val state = _uiState.value
        val active = state.activeFile ?: return
        val sourceToRun = state.currentEditorText
        val stdin = state.runConsoleState.stdinInput
        viewModelScope.launch {
            runFileInternal(
                filePath = active.path,
                content = sourceToRun,
                language = active.language,
                stdin = stdin,
                openConsole = true,
                alsoLogToTerminal = false
            )
        }
    }

    fun runFileByPathOrActive(pathOrName: String) {
        viewModelScope.launch {
            val clean = pathOrName.trim()
            val target = if (clean.isBlank()) {
                _uiState.value.activeFile
            } else {
                findWorkspaceFile(clean)
            }
            if (target == null) {
                appendTerminalLine(TerminalLine("File not found: $pathOrName", TerminalLineType.ERROR))
                return@launch
            }
            val code = if (_uiState.value.activeFile?.id == target.id) {
                _uiState.value.currentEditorText
            } else {
                target.content
            }
            runFileInternal(
                filePath = target.path,
                content = code,
                language = target.language,
                stdin = _uiState.value.runConsoleState.stdinInput,
                openConsole = true,
                alsoLogToTerminal = true
            )
        }
    }

    private suspend fun runFileInternal(
        filePath: String,
        content: String,
        language: CodeLanguage,
        stdin: String,
        openConsole: Boolean,
        alsoLogToTerminal: Boolean
    ): CodeRunResult {
        val prevState = _uiState.value.runConsoleState
        _uiState.value = _uiState.value.copy(
            runConsoleState = prevState.copy(
                isOpen = if (openConsole) true else prevState.isOpen,
                isRunning = true,
                activeFilePath = filePath,
                activeLanguage = language
            )
        )
        repository.ensureDiskWorkspaceSynced()
        val workspaceFiles = repository.getAllSourceFilesSnapshot()
        val result = CodeRunnerEngine.executeFile(
            filePath = filePath,
            content = content,
            language = language,
            stdin = stdin,
            workspaceFiles = workspaceFiles,
            terminalExecutor = terminalExecutor,
            useCloudSandbox = _uiState.value.settings.cloudSandboxEnabled,
            cloudSandboxUrl = _uiState.value.settings.cloudSandboxUrl
        )
        val updatedHistory = (_uiState.value.runConsoleState.runHistory + result).takeLast(20)
        _uiState.value = _uiState.value.copy(
            runConsoleState = _uiState.value.runConsoleState.copy(
                isOpen = if (openConsole) true else _uiState.value.runConsoleState.isOpen,
                isRunning = false,
                activeFilePath = filePath,
                activeLanguage = language,
                lastResult = result,
                runHistory = updatedHistory
            )
        )
        if (alsoLogToTerminal) {
            appendTerminalLine(
                TerminalLine("[${result.engineLabel}] ${result.filePath} (${result.durationMs}ms)", TerminalLineType.SYSTEM)
            )
            result.outputLines.forEach { appendTerminalLine(it) }
            if (result.outputLines.isEmpty()) {
                if (result.stdout.isNotBlank()) {
                    result.stdout.lines().forEach { appendTerminalLine(TerminalLine(it, TerminalLineType.OUTPUT)) }
                }
                if (result.stderr.isNotBlank()) {
                    result.stderr.lines().forEach { appendTerminalLine(TerminalLine(it, TerminalLineType.ERROR)) }
                }
            }
            appendTerminalLine(
                TerminalLine(
                    "Process exited with code ${result.exitCode} in ${result.durationMs}ms",
                    if (result.success) TerminalLineType.SUCCESS else TerminalLineType.ERROR
                )
            )
        }
        return result
    }

    fun updateRunStdin(stdin: String) {
        _uiState.value = _uiState.value.copy(
            runConsoleState = _uiState.value.runConsoleState.copy(stdinInput = stdin)
        )
    }

    fun toggleRunConsole() {
        val current = _uiState.value.runConsoleState
        _uiState.value = _uiState.value.copy(
            runConsoleState = current.copy(
                isOpen = !current.isOpen,
                activeFilePath = _uiState.value.activeFile?.path ?: current.activeFilePath,
                activeLanguage = _uiState.value.activeFile?.language ?: current.activeLanguage
            )
        )
    }

    fun closeRunConsole() {
        _uiState.value = _uiState.value.copy(
            runConsoleState = _uiState.value.runConsoleState.copy(isOpen = false)
        )
    }

    fun clearRunConsole() {
        _uiState.value = _uiState.value.copy(
            runConsoleState = _uiState.value.runConsoleState.copy(lastResult = null)
        )
    }

    fun debugLastRunErrorWithAi() {
        val state = _uiState.value
        val active = state.activeFile ?: return
        val lastResult = state.runConsoleState.lastResult ?: return
        val errText = lastResult.stderr.ifBlank { lastResult.combinedOutput }
        val prompt = """
            My file `${active.path}` (${active.language.displayName}) failed during execution on ${lastResult.engineLabel} (exit code ${lastResult.exitCode}):
            ```
            $errText
            ```
            Please diagnose the root cause and fix `${active.path}` using <lereon_action type="write_file" path="${active.path}" ...> with complete working code.
        """.trimIndent()
        selectAgentRole(AgentRole.DEBUGGING)
        sendAiMessage(prompt)
        switchTab(NavigationTab.AI)
    }

    fun openSymbolOutline() {
        _uiState.value = _uiState.value.copy(isSymbolOutlineOpen = true)
    }

    fun closeSymbolOutline() {
        _uiState.value = _uiState.value.copy(isSymbolOutlineOpen = false)
    }

    fun jumpToEditorLine(lineNumber: Int) {
        _uiState.value = _uiState.value.copy(
            targetEditorLine = lineNumber,
            currentTab = NavigationTab.EDITOR,
            isSymbolOutlineOpen = false
        )
    }

    fun openSnippetLibrary() {
        _uiState.value = _uiState.value.copy(isSnippetLibraryOpen = true)
    }

    fun closeSnippetLibrary() {
        _uiState.value = _uiState.value.copy(isSnippetLibraryOpen = false)
    }

    fun toggleActiveFileLineComment(lineIndex: Int) {
        val active = _uiState.value.activeFile ?: return
        val updated = SymbolOutlineEngine.toggleLineComment(
            text = _uiState.value.currentEditorText,
            lineIndex = lineIndex,
            language = active.language
        )
        if (updated != _uiState.value.currentEditorText) {
            onEditorTextChange(updated, recordUndo = true)
        }
    }

    fun duplicateActiveFileLine(lineIndex: Int) {
        val updated = SymbolOutlineEngine.duplicateLine(_uiState.value.currentEditorText, lineIndex)
        if (updated != _uiState.value.currentEditorText) {
            onEditorTextChange(updated, recordUndo = true)
        }
    }

    private fun findWorkspaceFile(pathOrName: String): FileEntity? {
        val clean = pathOrName.trim().trimStart('.', '/')
        val files = _uiState.value.files.filter { !it.isFolder }
        return files.find { it.path.equals(clean, ignoreCase = true) }
            ?: files.find { it.name.equals(clean, ignoreCase = true) }
            ?: files.find { it.path.endsWith("/$clean", ignoreCase = true) }
    }

    fun saveActiveFileExplicitly() {
        val active = _uiState.value.activeFile ?: return
        autoSaveJob?.cancel()
        val textToSave = if (_uiState.value.settings.extFormatOnSave) {
            CodeFormatter.formatCode(_uiState.value.currentEditorText, active.language).also { formatted ->
                if (formatted != _uiState.value.currentEditorText) {
                    _uiState.value = _uiState.value.copy(currentEditorText = formatted)
                }
            }
        } else {
            _uiState.value.currentEditorText
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isAutoSaving = true)
            repository.updateContent(active.id, textToSave, changeSource = "MANUAL_SAVE", summary = "Manual save snapshot")
            val savedText = if (active.deviceUri.isNotBlank()) "Saved to device file" else "Saved"
            _uiState.value = _uiState.value.copy(
                isAutoSaving = false,
                savedBaselineByFileId = _uiState.value.savedBaselineByFileId + (active.id to textToSave),
                lastSaveStatus = savedText
            )
            scheduleBackgroundCloudSync()
        }
    }

    fun openDiffDialog() {
        _uiState.value = _uiState.value.copy(isDiffDialogOpen = true)
    }

    fun closeDiffDialog() {
        _uiState.value = _uiState.value.copy(isDiffDialogOpen = false)
    }

    fun revertActiveFileToBaseline() {
        val active = _uiState.value.activeFile ?: return
        val baseline = _uiState.value.savedBaselineByFileId[active.id] ?: active.content
        onEditorTextChange(baseline, recordUndo = true)
        _uiState.value = _uiState.value.copy(
            isDiffDialogOpen = false,
            lastSaveStatus = "Reverted to baseline"
        )
    }

    private fun scheduleBackgroundCloudSync() {
        val settings = _uiState.value.settings
        if (!settings.cloudAutoSync) return
        if (!_uiState.value.isFirebaseBacked || Firebase.auth.currentUser == null) return
        if (!_uiState.value.syncStatus.isOnline) return
        if (settings.syncOnWifiOnly && !syncManager.isOnWifi()) return

        cloudAutoSyncJob?.cancel()
        cloudAutoSyncJob = viewModelScope.launch {
            delay(2500L)
            val files = repository.getAllSourceFilesSnapshot()
            syncManager.triggerManualSync(settings.cloudProvider, files)
        }
    }

    fun insertSnippet(snippet: CodeSnippet) {
        val currentText = _uiState.value.currentEditorText
        val lastWord = currentText.takeLastWhile { it.isLetterOrDigit() || it == '_' }
        val prefix = if (lastWord.isNotEmpty()) currentText.dropLast(lastWord.length) else currentText
        val newText = prefix + snippet.template
        onEditorTextChange(newText)
        _uiState.value = _uiState.value.copy(showSuggestions = false)
    }

    // --- File CRUD Operations ---
    fun startCreateFile(isFolder: Boolean) {
        _uiState.value = _uiState.value.copy(
            isCreatingFileDialog = true,
            isCreatingFolder = isFolder,
            newFileInput = ""
        )
    }

    fun cancelCreateFile() {
        _uiState.value = _uiState.value.copy(isCreatingFileDialog = false, newFileInput = "")
    }

    fun updateNewFileInput(input: String) {
        _uiState.value = _uiState.value.copy(newFileInput = input)
    }

    fun confirmCreateFile() {
        val name = _uiState.value.newFileInput.trim()
        if (name.isBlank()) return
        val isFolder = _uiState.value.isCreatingFolder
        val parentPath = _uiState.value.activeFile?.let {
            if (it.isFolder) it.path else it.parentPath
        } ?: ""

        val defaultContent = if (isFolder) "" else {
            val ext = name.substringAfterLast('.', "")
            val lang = CodeLanguage.fromExtension(ext)
            lang.defaultTemplate.ifBlank { "// $name\n" }
        }

        viewModelScope.launch {
            val result = repository.createFile(
                name = name,
                parentPath = parentPath,
                isFolder = isFolder,
                initialContent = defaultContent
            )
            result.onSuccess { created ->
                _uiState.value = _uiState.value.copy(
                    isCreatingFileDialog = false,
                    newFileInput = "",
                    lastSaveStatus = "Saved to device"
                )
                if (!created.isFolder) {
                    selectFile(created)
                }
                scheduleBackgroundCloudSync()
            }
        }
    }

    fun duplicateFile(file: FileEntity) {
        viewModelScope.launch {
            val result = repository.duplicateFile(file.id)
            result.onSuccess { created ->
                if (!created.isFolder) {
                    selectFile(created)
                }
                scheduleBackgroundCloudSync()
            }
        }
    }

    fun toggleStar(file: FileEntity) {
        viewModelScope.launch {
            repository.toggleStar(file.id)
        }
    }

    fun startRenameFile(file: FileEntity) {
        _uiState.value = _uiState.value.copy(
            renamingFile = file,
            renameInput = file.name
        )
    }

    fun cancelRenameFile() {
        _uiState.value = _uiState.value.copy(renamingFile = null, renameInput = "")
    }

    fun updateRenameInput(input: String) {
        _uiState.value = _uiState.value.copy(renameInput = input)
    }

    fun confirmRenameFile() {
        val target = _uiState.value.renamingFile ?: return
        val newName = _uiState.value.renameInput.trim()
        if (newName.isBlank()) return

        viewModelScope.launch {
            repository.renameFile(target.id, newName)
            _uiState.value = _uiState.value.copy(renamingFile = null, renameInput = "")
            scheduleBackgroundCloudSync()
        }
    }

    fun startDeleteFile(file: FileEntity) {
        _uiState.value = _uiState.value.copy(deletingFile = file)
    }

    fun cancelDeleteFile() {
        _uiState.value = _uiState.value.copy(deletingFile = null)
    }

    fun confirmDeleteFile() {
        val target = _uiState.value.deletingFile ?: return
        viewModelScope.launch {
            repository.deleteFile(target.id)
            cloudSyncRepository.deleteCloudFile(target.path)
            if (_uiState.value.activeFile?.id == target.id) {
                closeTab(target)
            }
            _uiState.value = _uiState.value.copy(deletingFile = null)
        }
    }

    // --- Git Operations ---
    fun setCommitMessage(msg: String) {
        _uiState.value = _uiState.value.copy(commitMessage = msg)
    }

    fun stageFile(file: FileEntity) {
        viewModelScope.launch { repository.stageFile(file.id) }
    }

    fun unstageFile(file: FileEntity) {
        viewModelScope.launch { repository.unstageFile(file.id) }
    }

    fun stageAll() {
        viewModelScope.launch { repository.stageAll() }
    }

    fun unstageAll() {
        viewModelScope.launch { repository.unstageAll() }
    }

    fun commitGitChanges() {
        val msg = _uiState.value.commitMessage.trim()
        if (msg.isBlank()) return
        viewModelScope.launch {
            repository.commitStaged(msg, _uiState.value.settings.gitAuthorName)
            appendTerminalLine(TerminalLine("[git commit] $msg", TerminalLineType.SUCCESS))
            _uiState.value = _uiState.value.copy(commitMessage = "")
            scheduleBackgroundCloudSync()
        }
    }

    fun pushGitCommits() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isPushingGit = true)
            repository.pushCommits()
            val files = repository.getAllSourceFilesSnapshot()
            val syncRes = syncManager.triggerManualSync(_uiState.value.settings.cloudProvider, files)
            val statusLine = if (syncRes.isSuccess) {
                "[git push & cloud sync] ${syncRes.getOrNull()}"
            } else {
                "[git push] Local commits marked pushed"
            }
            appendTerminalLine(TerminalLine(statusLine, TerminalLineType.SUCCESS))
            NotificationHelper.showSyncNotification(
                getApplication(),
                "Git Push & Cloud Sync",
                syncRes.getOrNull() ?: "Local Git commits pushed cleanly."
            )
            _uiState.value = _uiState.value.copy(isPushingGit = false)
        }
    }

    fun revertFile(file: FileEntity) {
        viewModelScope.launch { repository.revertFile(file.id) }
    }

    // --- Git Branch Operations ---
    fun openBranchDialog() {
        _uiState.value = _uiState.value.copy(isBranchDialogOpen = true)
    }

    fun closeBranchDialog() {
        _uiState.value = _uiState.value.copy(isBranchDialogOpen = false)
    }

    fun createGitBranch(name: String) {
        viewModelScope.launch {
            val result = repository.createBranch(name)
            result.onSuccess { branch ->
                appendTerminalLine(
                    TerminalLine("[git branch] Created and switched to branch '${branch.name}'", TerminalLineType.SUCCESS)
                )
                _uiState.value = _uiState.value.copy(
                    isBranchDialogOpen = false,
                    currentBranchName = branch.name
                )
            }.onFailure { err ->
                appendTerminalLine(TerminalLine("Error creating branch: ${err.message}", TerminalLineType.ERROR))
            }
        }
    }

    fun switchGitBranch(name: String) {
        viewModelScope.launch {
            val result = repository.switchBranch(name)
            result.onSuccess {
                appendTerminalLine(TerminalLine("[git checkout] Switched to branch '$name'", TerminalLineType.SUCCESS))
                _uiState.value = _uiState.value.copy(
                    isBranchDialogOpen = false,
                    currentBranchName = name
                )
            }.onFailure { err ->
                appendTerminalLine(TerminalLine("Error switching branch: ${err.message}", TerminalLineType.ERROR))
            }
        }
    }

    fun deleteGitBranch(name: String) {
        viewModelScope.launch { repository.deleteBranch(name) }
    }

    // --- Agentic AI Assistant with Workspace Execution & Room Persistence ---
    fun loadPersistedChat(provider: String) {
        viewModelScope.launch {
            val messages = repository.getChatMessagesSnapshot(provider)
            if (messages.isNotEmpty()) {
                _uiState.value = _uiState.value.copy(
                    chatMessages = messages.map { entity ->
                        ChatMessage(
                            sender = try { MessageSender.valueOf(entity.sender) } catch (_: Exception) { MessageSender.AI },
                            text = entity.text,
                            timestamp = entity.timestamp
                        )
                    }
                )
            } else {
                val defaultWelcome = when (provider) {
                    AiProvider.GEMINI.name -> "Connected to Google Gemini Developer API. Add or update your Gemini API key (aistudio.google.com/apikey) in Settings -> AI Models to inspect, write, and fix files directly."
                    AiProvider.GROQ.name -> "Connected to Groq Cloud (Llama 3.3, DeepSeek R1). Ask me to inspect, fix, or generate code in your workspace!"
                    AiProvider.OPENROUTER.name -> "Connected to OpenRouter. Free & paid coding models are ready."
                    AiProvider.OLLAMA.name -> "Connected to Ollama local/cloud."
                    else -> "Lereon Studio AI Agent ready!"
                }
                _uiState.value = _uiState.value.copy(
                    chatMessages = listOf(ChatMessage(sender = MessageSender.AI, text = defaultWelcome))
                )
            }
        }
    }

    fun selectAgentRole(role: AgentRole) {
        _uiState.value = _uiState.value.copy(selectedAgentRole = role)
    }

    fun setMultiAiMode(mode: MultiAiMode) {
        val curr = _uiState.value
        val initializedSlots = if (mode == MultiAiMode.ARENA_COMPARE && curr.selectedArenaSlots.isEmpty()) {
            MultiAiOrchestrator.defaultArenaContenders(curr.settings)
        } else {
            curr.selectedArenaSlots
        }
        _uiState.value = curr.copy(
            multiAiMode = mode,
            selectedArenaSlots = initializedSlots,
            multiAiRunState = curr.multiAiRunState.copy(mode = mode)
        )
    }

    fun toggleTeamRole(role: AgentRole) {
        val currList = _uiState.value.selectedTeamRoles
        val updated = if (currList.contains(role)) {
            if (currList.size <= 2) currList else currList - role
        } else {
            if (currList.size >= 4) currList.drop(1) + role else currList + role
        }
        _uiState.value = _uiState.value.copy(selectedTeamRoles = updated)
    }

    fun toggleArenaContender(provider: AiProvider, model: String) {
        val slotId = "${provider.name}:$model"
        val curr = _uiState.value.selectedArenaSlots.ifEmpty {
            MultiAiOrchestrator.defaultArenaContenders(_uiState.value.settings)
        }
        val exists = curr.any { it.id == slotId }
        val updated = if (exists) {
            if (curr.size <= 2) curr else curr.filterNot { it.id == slotId }
        } else {
            val next = MultiAiSlotSpec(id = slotId, provider = provider, model = model)
            if (curr.size >= 4) curr.drop(1) + next else curr + next
        }
        _uiState.value = _uiState.value.copy(selectedArenaSlots = updated)
    }

    fun dispatchPromptByMode(prompt: String) {
        when (_uiState.value.multiAiMode) {
            MultiAiMode.SINGLE -> sendAiMessage(prompt)
            MultiAiMode.TEAM_RUN -> runParallelTeamPrompt(prompt)
            MultiAiMode.ARENA_COMPARE -> runModelArenaPrompt(prompt)
        }
    }

    fun clearMultiAiRun() {
        aiRequestJob?.cancel()
        aiRequestJob = null
        _uiState.value = _uiState.value.copy(
            isAiLoading = false,
            multiAiRunState = MultiAiRunState(mode = _uiState.value.multiAiMode)
        )
    }

    private fun runParallelTeamPrompt(prompt: String) {
        val state = _uiState.value
        val roles = state.selectedTeamRoles.ifEmpty { listOf(AgentRole.PLANNING, AgentRole.CODING, AgentRole.REVIEW) }
        val userMsg = ChatMessage(sender = MessageSender.USER, text = "[Parallel Team: ${roles.joinToString { it.shortLabel }}] $prompt")
        _uiState.value = state.copy(
            chatMessages = state.chatMessages + userMsg,
            isAiLoading = true
        )

        aiRequestJob?.cancel()
        aiRequestJob = viewModelScope.launch {
            try {
                val allFiles = repository.getAllSourceFilesSnapshot()
                val issues = QualityEngine.analyzeAndRunTests(
                    allFiles,
                    enableSecretGuard = _uiState.value.settings.extSecretGuard
                ).issues
                val memorySnap = _uiState.value.activeProject?.let { repository.getProjectMemorySnapshot(it.id) }

                val finalRun = MultiAiOrchestrator.runParallelTeam(
                    prompt = prompt,
                    roles = roles,
                    settings = _uiState.value.settings,
                    files = allFiles,
                    activeFile = _uiState.value.activeFile,
                    issues = issues,
                    project = _uiState.value.activeProject,
                    memory = memorySnap,
                    onStateUpdate = { runState ->
                        _uiState.value = _uiState.value.copy(
                            multiAiRunState = runState,
                            isAiLoading = runState.isRunning
                        )
                    }
                )
                val summaryText = finalRun.branches.joinToString("\n\n") { b ->
                    "### ${b.role.displayName} (${b.model}, ${b.latencyMs}ms)\n" +
                        (b.error?.let { "Error: $it" } ?: b.content.take(400))
                }
                repository.saveChatMessage("MULTI_TEAM", "AI", summaryText, "${roles.size} agents")
                _uiState.value = _uiState.value.copy(isAiLoading = false)
            } catch (ce: CancellationException) {
                _uiState.value = _uiState.value.copy(
                    isAiLoading = false,
                    multiAiRunState = _uiState.value.multiAiRunState.copy(isRunning = false)
                )
                throw ce
            }
        }
    }

    private fun runModelArenaPrompt(prompt: String) {
        val state = _uiState.value
        val slots = state.selectedArenaSlots.ifEmpty {
            MultiAiOrchestrator.defaultArenaContenders(state.settings)
        }
        val userMsg = ChatMessage(sender = MessageSender.USER, text = "[Model Arena: ${slots.joinToString(" vs ") { it.model.substringAfterLast('/') }}] $prompt")
        _uiState.value = state.copy(
            chatMessages = state.chatMessages + userMsg,
            selectedArenaSlots = slots,
            isAiLoading = true
        )

        aiRequestJob?.cancel()
        aiRequestJob = viewModelScope.launch {
            try {
                val allFiles = repository.getAllSourceFilesSnapshot()
                val issues = QualityEngine.analyzeAndRunTests(
                    allFiles,
                    enableSecretGuard = _uiState.value.settings.extSecretGuard
                ).issues
                val memorySnap = _uiState.value.activeProject?.let { repository.getProjectMemorySnapshot(it.id) }

                val finalRun = MultiAiOrchestrator.runModelArena(
                    prompt = prompt,
                    contenders = slots,
                    role = _uiState.value.selectedAgentRole,
                    settings = _uiState.value.settings,
                    files = allFiles,
                    activeFile = _uiState.value.activeFile,
                    issues = issues,
                    project = _uiState.value.activeProject,
                    memory = memorySnap,
                    onStateUpdate = { runState ->
                        _uiState.value = _uiState.value.copy(
                            multiAiRunState = runState,
                            isAiLoading = runState.isRunning
                        )
                    }
                )
                val summaryText = finalRun.branches.joinToString("\n\n") { b ->
                    "### ${b.provider.displayName} (${b.model}, ${b.latencyMs}ms)\n" +
                        (b.error?.let { "Error: $it" } ?: b.content.take(400))
                }
                repository.saveChatMessage("MULTI_ARENA", "AI", summaryText, "${slots.size} models")
                _uiState.value = _uiState.value.copy(isAiLoading = false)
            } catch (ce: CancellationException) {
                _uiState.value = _uiState.value.copy(
                    isAiLoading = false,
                    multiAiRunState = _uiState.value.multiAiRunState.copy(isRunning = false)
                )
                throw ce
            }
        }
    }

    fun applyMultiAiBranchAction(slotId: String, actionId: String) {
        viewModelScope.launch {
            val runState = _uiState.value.multiAiRunState
            val branch = runState.branches.find { it.slotId == slotId } ?: return@launch
            val action = branch.actions.find { it.id == actionId } ?: return@launch
            val ok = performSingleAgentAction(action)
            val updatedBranches = runState.branches.map { b ->
                if (b.slotId == slotId) {
                    b.copy(actions = b.actions.map { a -> if (a.id == actionId) a.copy(applied = ok) else a })
                } else b
            }
            _uiState.value = _uiState.value.copy(
                multiAiRunState = runState.copy(branches = updatedBranches)
            )
        }
    }

    fun cancelAiAgentTask() {
        aiRequestJob?.cancel()
        aiRequestJob = null
        _uiState.value = _uiState.value.copy(
            isAiLoading = false,
            agentProgress = AgentProgressState(),
            multiAiRunState = _uiState.value.multiAiRunState.copy(isRunning = false)
        )
    }

    fun sendAiMessage(prompt: String) {
        val state = _uiState.value
        val provider = state.settings.aiProvider
        val model = state.settings.aiModel
        val role = state.selectedAgentRole
        val userMsg = ChatMessage(sender = MessageSender.USER, text = prompt)
        val streamingId = java.util.UUID.randomUUID().toString()

        _uiState.value = state.copy(
            chatMessages = state.chatMessages + userMsg,
            isAiLoading = true,
            agentProgress = AgentProgressState(
                active = true,
                roleLabel = role.shortLabel,
                summary = "Inspecting workspace context...",
                progressFraction = 0.22f,
                steps = listOf(
                    AgentStepItem("Analyzing project structure", inProgress = true),
                    AgentStepItem("Routing & generating response"),
                    AgentStepItem("Applying file actions"),
                    AgentStepItem("Verifying workspace")
                )
            )
        )

        aiRequestJob?.cancel()
        aiRequestJob = viewModelScope.launch {
            try {
                repository.saveChatMessage(provider, "USER", prompt, model)

                val allFiles = repository.getAllSourceFilesSnapshot()
                val issues = QualityEngine.analyzeAndRunTests(
                    allFiles,
                    enableSecretGuard = _uiState.value.settings.extSecretGuard
                ).issues
                val memorySnap = _uiState.value.activeProject?.let { repository.getProjectMemorySnapshot(it.id) }
                val systemContext = AiAgentEngine.buildWorkspaceSystemContext(
                    files = allFiles,
                    activeFile = _uiState.value.activeFile,
                    issues = issues,
                    role = role,
                    project = _uiState.value.activeProject,
                    memory = memorySnap
                )

                _uiState.value = _uiState.value.copy(
                    agentProgress = AgentProgressState(
                        active = true,
                        roleLabel = role.shortLabel,
                        summary = "Streaming from ${state.settings.aiProviderEnum.displayName}...",
                        progressFraction = 0.50f,
                        steps = listOf(
                            AgentStepItem("Analyzing project structure", done = true),
                            AgentStepItem("Routing & generating response", inProgress = true),
                            AgentStepItem("Applying file actions"),
                            AgentStepItem("Verifying workspace")
                        )
                    )
                )

                val result = AiRouterEngine.dispatchWithTelemetryAndFallback(
                    role = role,
                    settings = _uiState.value.settings,
                    userPrompt = prompt,
                    systemContext = systemContext,
                    onChunk = { partialRaw ->
                        val cleanedPreview = AiAgentEngine.formatResponseForDisplay(partialRaw)
                        val currentList = _uiState.value.chatMessages
                        val existingIdx = currentList.indexOfFirst { it.id == streamingId }
                        val updatedMsg = ChatMessage(
                            id = streamingId,
                            sender = MessageSender.AI,
                            text = cleanedPreview.ifBlank { partialRaw }
                        )
                        _uiState.value = _uiState.value.copy(
                            chatMessages = if (existingIdx >= 0) {
                                currentList.toMutableList().apply { set(existingIdx, updatedMsg) }
                            } else {
                                currentList + updatedMsg
                            },
                            agentProgress = _uiState.value.agentProgress.copy(
                                progressFraction = 0.72f,
                                summary = "Receiving ${role.shortLabel} agent output..."
                            )
                        )
                    }
                )

                result.onSuccess { (rawResponse, routedDecision) ->
                    val parsedActions = AiAgentEngine.parseActions(rawResponse)
                    val formattedText = AiAgentEngine.formatResponseForDisplay(rawResponse)
                        .ifBlank { rawResponse }

                    if (parsedActions.isNotEmpty()) {
                        _uiState.value = _uiState.value.copy(
                            agentProgress = AgentProgressState(
                                active = true,
                                roleLabel = role.shortLabel,
                                summary = "Applying ${parsedActions.size} file/command action(s)...",
                                progressFraction = 0.88f,
                                steps = listOf(
                                    AgentStepItem("Analyzing project structure", done = true),
                                    AgentStepItem("Routing & generating response", done = true),
                                    AgentStepItem("Applying file actions", inProgress = true),
                                    AgentStepItem("Verifying workspace")
                                )
                            )
                        )
                    }

                    val executedActions = if (_uiState.value.settings.aiAutoApplyEnabled && parsedActions.isNotEmpty()) {
                        executeAgentActionsInternal(parsedActions, onlySafeFileAndOpen = true)
                    } else {
                        parsedActions
                    }

                    val finalAiMsg = ChatMessage(
                        id = streamingId,
                        sender = MessageSender.AI,
                        text = formattedText,
                        actions = executedActions
                    )

                    val currentList = _uiState.value.chatMessages
                    val existingIdx = currentList.indexOfFirst { it.id == streamingId }
                    val updatedMessages = if (existingIdx >= 0) {
                        currentList.toMutableList().apply { set(existingIdx, finalAiMsg) }
                    } else {
                        currentList + finalAiMsg
                    }

                    repository.saveChatMessage(routedDecision.provider.name, "AI", formattedText, routedDecision.model)
                    _uiState.value = _uiState.value.copy(
                        chatMessages = updatedMessages,
                        isAiLoading = false,
                        agentProgress = AgentProgressState()
                    )
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    val errorMsg = ChatMessage(
                        sender = MessageSender.SYSTEM,
                        text = "Error: ${err.message ?: "Failed to receive AI response"}"
                    )
                    repository.saveChatMessage(provider, "SYSTEM", errorMsg.text, model)
                    _uiState.value = _uiState.value.copy(
                        chatMessages = _uiState.value.chatMessages.filterNot { it.id == streamingId } + errorMsg,
                        isAiLoading = false,
                        agentProgress = AgentProgressState()
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.value = _uiState.value.copy(
                    isAiLoading = false,
                    agentProgress = AgentProgressState()
                )
                throw ce
            }
        }
    }

    fun scanAndFixWorkspaceIssues() {
        viewModelScope.launch {
            val allFiles = repository.getAllSourceFilesSnapshot()
            val report = QualityEngine.analyzeAndRunTests(allFiles, enableSecretGuard = _uiState.value.settings.extSecretGuard)
            val issues = report.issues
            _uiState.value = _uiState.value.copy(workspaceIssues = issues, qualityReport = report)

            val prompt = if (issues.isEmpty()) {
                "Inspect my active workspace files for any subtle logic bugs, missing error handling, or improvements, and apply fixes directly using <lereon_action>."
            } else {
                val summary = issues.joinToString("\n") {
                    "- [${it.severity}] ${it.filePath}:${it.lineNumber} -> ${it.message}"
                }
                "I scanned the workspace and detected these issues:\n$summary\n\nPlease inspect the affected files and fix every issue directly using <lereon_action type=\"write_file\" ...> with complete corrected code."
            }
            selectAgentRole(AgentRole.DEBUGGING)
            sendAiMessage(prompt)
        }
    }

    private suspend fun executeAgentActionsInternal(
        actions: List<AiAgentAction>,
        onlySafeFileAndOpen: Boolean
    ): List<AiAgentAction> {
        val updated = mutableListOf<AiAgentAction>()
        for (action in actions) {
            if (onlySafeFileAndOpen &&
                (action.requiresConfirmation || action.type !in setOf(
                    AiActionType.WRITE_FILE,
                    AiActionType.CREATE_FILE,
                    AiActionType.CREATE_FOLDER,
                    AiActionType.FORMAT_FILE,
                    AiActionType.OPEN_FILE,
                    AiActionType.RUN_FILE,
                    AiActionType.RUN_TESTS,
                    AiActionType.SWITCH_TAB,
                    AiActionType.CHANGE_THEME,
                    AiActionType.UPDATE_SETTING
                ))
            ) {
                updated.add(action)
                continue
            }
            val succeeded = performSingleAgentAction(action)
            updated.add(action.copy(applied = succeeded))
        }
        return updated
    }

    fun applyAiAction(messageId: String, actionId: String) {
        viewModelScope.launch {
            val msg = _uiState.value.chatMessages.find { it.id == messageId } ?: return@launch
            val targetAction = msg.actions.find { it.id == actionId } ?: return@launch
            val ok = performSingleAgentAction(targetAction)

            val updatedMessages = _uiState.value.chatMessages.map { m ->
                if (m.id == messageId) {
                    m.copy(actions = m.actions.map { a ->
                        if (a.id == actionId) a.copy(applied = ok) else a
                    })
                } else m
            }
            _uiState.value = _uiState.value.copy(chatMessages = updatedMessages)
        }
    }

    private suspend fun performSingleAgentAction(action: AiAgentAction): Boolean {
        return when (action.type) {
            AiActionType.WRITE_FILE, AiActionType.CREATE_FILE -> {
                val path = action.targetPath.ifBlank { _uiState.value.activeFile?.path ?: "NewFile.kt" }
                val res = repository.writeOrCreateFileByPath(path, action.content)
                res.onSuccess { entity ->
                    val currentTabs = _uiState.value.openTabs.toMutableList()
                    if (currentTabs.none { it.path == entity.path }) currentTabs.add(entity)
                    val isCurrentlyActive = _uiState.value.activeFile?.path == entity.path
                    _uiState.value = _uiState.value.copy(
                        activeFile = if (isCurrentlyActive || _uiState.value.activeFile == null) entity else _uiState.value.activeFile,
                        openTabs = currentTabs,
                        currentEditorText = if (isCurrentlyActive || _uiState.value.activeFile == null) entity.content else _uiState.value.currentEditorText,
                        lastSaveStatus = "AI saved '${entity.name}' to device"
                    )
                    appendTerminalLine(TerminalLine("[AI Agent] Wrote '${entity.path}' & saved to device", TerminalLineType.SUCCESS))
                    scheduleBackgroundCloudSync()
                }
                res.isSuccess
            }
            AiActionType.CREATE_FOLDER -> {
                val rawPath = action.targetPath.trim().trim('/')
                if (rawPath.isBlank()) return false
                val parent = rawPath.substringBeforeLast('/', "")
                val folderName = rawPath.substringAfterLast('/')
                val res = repository.createFile(
                    name = folderName,
                    parentPath = parent,
                    isFolder = true,
                    initialContent = ""
                )
                if (res.isSuccess) {
                    appendTerminalLine(TerminalLine("[AI Agent] Created folder '$rawPath'", TerminalLineType.SUCCESS))
                }
                res.isSuccess
            }
            AiActionType.RENAME_FILE -> {
                val existing = findWorkspaceFile(action.targetPath) ?: return false
                val newName = (action.metadata["target"] ?: action.content).trim().substringAfterLast('/')
                if (newName.isBlank()) return false
                val res = repository.renameFile(existing.id, newName)
                if (res.isSuccess) {
                    appendTerminalLine(TerminalLine("[AI Agent] Renamed '${existing.path}' -> '$newName'", TerminalLineType.SUCCESS))
                    scheduleBackgroundCloudSync()
                }
                res.isSuccess
            }
            AiActionType.DELETE_FILE -> {
                val file = findWorkspaceFile(action.targetPath) ?: repository.getFileByPath(action.targetPath) ?: return false
                val res = repository.deleteFile(file.id)
                if (res.isSuccess) {
                    cloudSyncRepository.deleteCloudFile(file.path)
                    if (_uiState.value.activeFile?.id == file.id) closeTab(file)
                    appendTerminalLine(TerminalLine("[AI Agent] Deleted '${file.path}'", TerminalLineType.SYSTEM))
                }
                res.isSuccess
            }
            AiActionType.FORMAT_FILE -> {
                val target = if (action.targetPath.isNotBlank()) findWorkspaceFile(action.targetPath) else _uiState.value.activeFile
                if (target == null) return false
                val raw = if (_uiState.value.activeFile?.id == target.id) _uiState.value.currentEditorText else target.content
                val formatted = CodeFormatter.formatCode(raw, target.language)
                repository.writeOrCreateFileByPath(target.path, formatted)
                if (_uiState.value.activeFile?.id == target.id) {
                    _uiState.value = _uiState.value.copy(currentEditorText = formatted, lastSaveStatus = "AI formatted '${target.name}'")
                }
                appendTerminalLine(TerminalLine("[AI Agent] Formatted '${target.path}'", TerminalLineType.SUCCESS))
                true
            }
            AiActionType.SEARCH_REPLACE -> {
                val findQuery = action.metadata["find"].orEmpty()
                val replaceWith = action.metadata["replace"] ?: action.content
                if (findQuery.isBlank()) return false
                val scopePath = action.targetPath.trim()
                val res = if (scopePath.isBlank() || scopePath.equals("ALL", ignoreCase = true)) {
                    repository.replaceInAllFiles(findQuery, replaceWith, matchCase = true, wholeWord = false, fileFilter = "")
                } else {
                    val file = findWorkspaceFile(scopePath) ?: return false
                    repository.replaceInSingleFile(file.id, findQuery, replaceWith, matchCase = true, wholeWord = false)
                        .map { 1 to it }
                }
                res.onSuccess { (_, totalRepl) ->
                    _uiState.value.activeFile?.let { active ->
                        repository.getFileById(active.id)?.let { refreshed ->
                            _uiState.value = _uiState.value.copy(activeFile = refreshed, currentEditorText = refreshed.content)
                        }
                    }
                    appendTerminalLine(TerminalLine("[AI Agent] Replaced $totalRepl occurrence(s) of '$findQuery'", TerminalLineType.SUCCESS))
                    scheduleBackgroundCloudSync()
                }
                res.isSuccess
            }
            AiActionType.RUN_FILE -> {
                val target = if (action.targetPath.isNotBlank()) findWorkspaceFile(action.targetPath) else _uiState.value.activeFile
                if (target == null) return false
                val source = if (_uiState.value.activeFile?.id == target.id) _uiState.value.currentEditorText else target.content
                val stdin = action.metadata["stdin"] ?: _uiState.value.runConsoleState.stdinInput
                val runRes = runFileInternal(
                    filePath = target.path,
                    content = source,
                    language = target.language,
                    stdin = stdin,
                    openConsole = true,
                    alsoLogToTerminal = true
                )
                if (_uiState.value.activeFile?.id != target.id) {
                    selectFile(target)
                } else {
                    switchTab(NavigationTab.EDITOR)
                }
                runRes.exitCode == 0 || runRes.stdout.isNotBlank() || runRes.stderr.isNotBlank()
            }
            AiActionType.RUN_COMMAND -> {
                val cmd = action.content.ifBlank { action.targetPath }.trim()
                if (cmd.isBlank()) return false
                executeTerminalCommand(cmd)
                switchTab(NavigationTab.TERMINAL)
                true
            }
            AiActionType.RUN_TESTS -> {
                runQualitySuite()
                val report = _uiState.value.qualityReport
                val passedCount = report?.checks?.count { it.passed } ?: 0
                val totalCount = report?.checks?.size ?: 0
                appendTerminalLine(
                    TerminalLine(
                        "[AI Agent Quality] $passedCount/$totalCount passed (${report?.issues?.size ?: 0} issues)",
                        if ((report?.issues?.size ?: 0) == 0) TerminalLineType.SUCCESS else TerminalLineType.SYSTEM
                    )
                )
                true
            }
            AiActionType.OPEN_PREVIEW -> {
                if (action.targetPath.isNotBlank()) {
                    findWorkspaceFile(action.targetPath)?.let { selectFile(it) }
                }
                _uiState.value = _uiState.value.copy(isPreviewOpen = true)
                true
            }
            AiActionType.GIT_STAGE_ALL -> {
                repository.stageAll()
                appendTerminalLine(TerminalLine("[AI Agent Git] Staged all workspace changes", TerminalLineType.SUCCESS))
                true
            }
            AiActionType.GIT_COMMIT -> {
                val commitMsg = action.summary.ifBlank { "AI Agent automated fix" }
                repository.commitStaged(commitMsg, _uiState.value.settings.gitAuthorName)
                appendTerminalLine(TerminalLine("[AI Agent Git Commit] $commitMsg", TerminalLineType.SUCCESS))
                scheduleBackgroundCloudSync()
                true
            }
            AiActionType.GIT_CREATE_BRANCH -> {
                val branchName = (action.metadata["target"] ?: action.content).ifBlank { action.targetPath }.trim()
                if (branchName.isBlank()) return false
                val res = repository.createBranch(branchName)
                res.onSuccess { branch ->
                    _uiState.value = _uiState.value.copy(currentBranchName = branch.name)
                    appendTerminalLine(TerminalLine("[AI Agent Git] Created & switched to branch '${branch.name}'", TerminalLineType.SUCCESS))
                }
                res.isSuccess
            }
            AiActionType.GIT_SWITCH_BRANCH -> {
                val branchName = (action.metadata["target"] ?: action.content).ifBlank { action.targetPath }.trim()
                if (branchName.isBlank()) return false
                val res = repository.switchBranch(branchName)
                res.onSuccess {
                    _uiState.value = _uiState.value.copy(currentBranchName = branchName)
                    appendTerminalLine(TerminalLine("[AI Agent Git] Switched to branch '$branchName'", TerminalLineType.SUCCESS))
                }
                res.isSuccess
            }
            AiActionType.GIT_PUSH -> {
                pushGitCommits()
                true
            }
            AiActionType.OPEN_FILE -> {
                val file = findWorkspaceFile(action.targetPath)
                if (file != null) {
                    selectFile(file)
                    true
                } else {
                    false
                }
            }
            AiActionType.SWITCH_TAB -> {
                val rawTab = (action.metadata["target"] ?: action.content).ifBlank { action.targetPath }.trim().uppercase()
                val targetTab = NavigationTab.entries.find {
                    it.name.equals(rawTab, ignoreCase = true) || it.label.equals(rawTab, ignoreCase = true)
                } ?: return false
                switchTab(targetTab)
                true
            }
            AiActionType.CHANGE_THEME -> {
                val requested = (action.metadata["preset"] ?: action.content).ifBlank { action.targetPath }.trim()
                val matched = LereonThemeEngine.curatedPresets.find {
                    it.name.contains(requested, ignoreCase = true)
                } ?: LereonThemeEngine.curatedPresets.first()
                val customPrimary = action.metadata["primary"]?.let { LereonThemeEngine.parseHexColorOrNull(it) }
                val customSecondary = action.metadata["secondary"]?.let { LereonThemeEngine.parseHexColorOrNull(it) }
                val requestedMode = action.metadata["mode"]?.trim()?.uppercase()
                    ?.takeIf { it in setOf("AUTO", "DARK", "AMOLED", "LIGHT") }
                    ?: matched.defaultSurfaceMode.name
                settingsDataStore.updateThemeSettings(
                    primary = customPrimary ?: matched.primary,
                    secondary = customSecondary ?: matched.secondary,
                    preset = requested.ifBlank { matched.name },
                    surfaceMode = requestedMode
                )
                true
            }
            AiActionType.UPDATE_SETTING -> {
                val key = (action.metadata["key"] ?: action.targetPath).trim().lowercase()
                val rawVal = (action.metadata["value"] ?: action.content).trim()
                val curr = _uiState.value.settings
                when (key) {
                    "font_size", "fontsize" -> {
                        val size = rawVal.toFloatOrNull()?.coerceIn(10f, 26f) ?: return false
                        settingsDataStore.updateEditorPreferences(curr.showLineNumbers, curr.codeFoldingEnabled, curr.wordWrap, size)
                        true
                    }
                    "word_wrap", "wordwrap" -> {
                        val b = rawVal.lowercase() in setOf("true", "1", "on", "yes")
                        settingsDataStore.updateEditorPreferences(curr.showLineNumbers, curr.codeFoldingEnabled, b, curr.fontSizeSp)
                        true
                    }
                    "line_numbers", "linenumbers" -> {
                        val b = rawVal.lowercase() in setOf("true", "1", "on", "yes")
                        settingsDataStore.updateEditorPreferences(b, curr.codeFoldingEnabled, curr.wordWrap, curr.fontSizeSp)
                        true
                    }
                    "code_folding", "codefolding" -> {
                        val b = rawVal.lowercase() in setOf("true", "1", "on", "yes")
                        settingsDataStore.updateEditorPreferences(curr.showLineNumbers, b, curr.wordWrap, curr.fontSizeSp)
                        true
                    }
                    "auto_save", "autosave" -> {
                        val b = rawVal.lowercase() in setOf("true", "1", "on", "yes")
                        settingsDataStore.updateAutoSave(b)
                        true
                    }
                    "auto_apply", "autoapply" -> {
                        val b = rawVal.lowercase() in setOf("true", "1", "on", "yes")
                        settingsDataStore.updateAiAutoApply(b)
                        true
                    }
                    else -> false
                }
            }
            AiActionType.CREATE_PROJECT -> {
                val name = (action.metadata["name"] ?: action.targetPath).ifBlank { "NewLereonProject" }
                val template = action.metadata["template"] ?: "Kotlin Compose"
                val desc = action.metadata["description"] ?: action.summary.ifBlank { "Created by Lereon AI" }
                val res = repository.createProject(name, desc, template)
                res.onSuccess { created ->
                    _uiState.value = _uiState.value.copy(
                        activeFile = null,
                        openTabs = emptyList(),
                        currentEditorText = "",
                        dashboardStatusMessage = "AI created '${created.name}'",
                        currentTab = NavigationTab.EXPLORER
                    )
                }
                res.isSuccess
            }
            AiActionType.SWITCH_PROJECT -> {
                val query = (action.metadata["target"] ?: action.content).ifBlank { action.targetPath }.trim()
                val proj = _uiState.value.projects.find { it.name.contains(query, ignoreCase = true) } ?: return false
                openProject(proj)
                true
            }
            AiActionType.OPEN_DIALOG -> {
                val target = (action.metadata["target"] ?: action.content).ifBlank { action.targetPath }.trim().uppercase()
                when (target) {
                    "RUN_CONSOLE", "CONSOLE", "OUTPUT" -> {
                        _uiState.value = _uiState.value.copy(
                            runConsoleState = _uiState.value.runConsoleState.copy(isOpen = true),
                            currentTab = NavigationTab.EDITOR
                        )
                    }
                    "SETTINGS" -> openSettings(SettingsSection.AI_MODELS)
                    "QUALITY", "TESTS" -> openQualityDialog()
                    "SEARCH" -> toggleProjectSearch()
                    "COMMAND_PALETTE", "PALETTE" -> toggleCommandPalette()
                    "EXTENSIONS" -> openExtensionsDialog()
                    "GITHUB" -> openGitHubModal()
                    "DEPLOY", "DEPLOYMENT" -> openDeploymentDialog()
                    "DEV_TOOLS", "TOOLBOX" -> openDevToolbox()
                    "SYMBOL_OUTLINE", "OUTLINE" -> openSymbolOutline()
                    "SNIPPETS" -> openSnippetLibrary()
                    "MEMORY" -> openProjectMemoryDialog()
                    "TRASH" -> openTrashDialog()
                    else -> return false
                }
                true
            }
        }
    }

    fun clearAiChat() {
        val provider = _uiState.value.settings.aiProvider
        viewModelScope.launch {
            repository.clearChatMessages(provider)
            _uiState.value = _uiState.value.copy(chatMessages = emptyList())
        }
    }

    fun insertAiCode(code: String) {
        val current = _uiState.value.currentEditorText
        onEditorTextChange(current + (if (current.isNotEmpty() && !current.endsWith("\n")) "\n" else "") + code)
        switchTab(NavigationTab.EDITOR)
    }

    fun replaceAiCode(code: String) {
        onEditorTextChange(code)
        switchTab(NavigationTab.EDITOR)
    }

    // --- Multi-Session Real Process Execution Terminal ---
    private fun currentTerminalSession(): TerminalSessionState {
        return _uiState.value.terminalSessions.find { it.id == _uiState.value.activeTerminalSessionId }
            ?: _uiState.value.terminalSessions.first()
    }

    private fun updateActiveTerminalSession(transform: (TerminalSessionState) -> TerminalSessionState) {
        val activeId = _uiState.value.activeTerminalSessionId
        val updatedSessions = _uiState.value.terminalSessions.map { sess ->
            if (sess.id == activeId) transform(sess) else sess
        }
        val active = updatedSessions.find { it.id == activeId } ?: updatedSessions.first()
        _uiState.value = _uiState.value.copy(
            terminalSessions = updatedSessions,
            terminalLines = active.lines,
            terminalWorkingDir = active.workingDirPath,
            isTerminalRunning = active.isRunning
        )
    }

    fun createNewTerminalSession() {
        val nextNum = _uiState.value.terminalSessions.size + 1
        val newSess = TerminalSessionState(
            title = "sh #$nextNum",
            workingDirPath = terminalExecutor.relativeCwdDisplay()
        )
        _uiState.value = _uiState.value.copy(
            terminalSessions = _uiState.value.terminalSessions + newSess,
            activeTerminalSessionId = newSess.id,
            terminalLines = newSess.lines,
            terminalWorkingDir = newSess.workingDirPath,
            isTerminalRunning = false
        )
    }

    fun selectTerminalSession(sessionId: String) {
        val found = _uiState.value.terminalSessions.find { it.id == sessionId } ?: return
        _uiState.value = _uiState.value.copy(
            activeTerminalSessionId = found.id,
            terminalLines = found.lines,
            terminalWorkingDir = found.workingDirPath,
            isTerminalRunning = found.isRunning
        )
    }

    fun closeTerminalSession(sessionId: String) {
        val current = _uiState.value.terminalSessions
        if (current.size <= 1) return
        val remaining = current.filterNot { it.id == sessionId }
        val nextActive = if (_uiState.value.activeTerminalSessionId == sessionId) {
            remaining.last()
        } else {
            remaining.find { it.id == _uiState.value.activeTerminalSessionId } ?: remaining.last()
        }
        _uiState.value = _uiState.value.copy(
            terminalSessions = remaining,
            activeTerminalSessionId = nextActive.id,
            terminalLines = nextActive.lines,
            terminalWorkingDir = nextActive.workingDirPath,
            isTerminalRunning = nextActive.isRunning
        )
    }

    fun toggleTerminalExpanded() {
        _uiState.value = _uiState.value.copy(isTerminalExpanded = !_uiState.value.isTerminalExpanded)
    }

    fun toggleTerminal() {
        _uiState.value = _uiState.value.copy(isTerminalOpen = !_uiState.value.isTerminalOpen)
    }

    fun updateTerminalInput(input: String) {
        _uiState.value = _uiState.value.copy(terminalInput = input)
    }

    private fun appendTerminalLine(line: TerminalLine) {
        updateActiveTerminalSession { sess ->
            val trimmed = if (sess.lines.size > 400) sess.lines.takeLast(350) else sess.lines
            sess.copy(lines = trimmed + line)
        }
    }

    fun stopTerminalProcess() {
        terminalExecutor.cancelRunningProcess()
        terminalProcessJob?.cancel()
        updateActiveTerminalSession { it.copy(isRunning = false) }
        appendTerminalLine(TerminalLine("^C Process terminated by user", TerminalLineType.SYSTEM))
    }

    fun executeTerminalCommand(rawCommand: String) {
        val cmd = rawCommand.trim()
        if (cmd.isBlank()) return

        val updatedHistory = (_uiState.value.terminalHistory + cmd).distinct().takeLast(30)
        val activeSession = currentTerminalSession()
        _uiState.value = _uiState.value.copy(
            terminalInput = "",
            terminalHistory = updatedHistory,
            terminalHistoryIndex = -1
        )
        appendTerminalLine(TerminalLine("${activeSession.workingDirPath} $ $cmd", TerminalLineType.INPUT))

        val parts = cmd.split("\\s+".toRegex())
        val command = parts[0].lowercase()
        val arg = if (parts.size > 1) cmd.substringAfter(parts[0]).trim() else ""

        when {
            command == "clear" -> {
                updateActiveTerminalSession {
                    it.copy(lines = listOf(TerminalLine("Lereon Studio Terminal cleared.", TerminalLineType.SYSTEM)))
                }
            }
            command == "help" -> {
                val helpLines = listOf(
                    TerminalLine("Lereon Studio Shell (25-Language Runtimes + Controlled Android Sandbox):", TerminalLineType.SYSTEM),
                    TerminalLine("  python / python3 <file|-c \"code\"> - Execute Python 3.12 script on-device", TerminalLineType.OUTPUT),
                    TerminalLine("  node / js / ts <file>             - Execute JavaScript / TypeScript code", TerminalLineType.OUTPUT),
                    TerminalLine("  sql / sqlite <file|query>         - Execute SQL against in-memory SQLite 3", TerminalLineType.OUTPUT),
                    TerminalLine("  kotlin / kt / java <file>         - Execute Kotlin or Java script in sandbox", TerminalLineType.OUTPUT),
                    TerminalLine("  gcc/c, g++/cpp, go, rust, ruby, php, lua, dart, r, perl <file>", TerminalLineType.OUTPUT),
                    TerminalLine("  yaml, toml, csv <file>            - Validate & inspect structured data files", TerminalLineType.OUTPUT),
                    TerminalLine("  run [file] / test / format        - Run file, run Quality Suite, or format active file", TerminalLineType.OUTPUT),
                    TerminalLine("  pip list                          - List bundled offline Python 3 stdlib packages", TerminalLineType.OUTPUT),
                    TerminalLine("  <android sh cmd>  - Runs supported /system/bin/sh commands (ls, cat, grep, find, wc, cp, mv, sh)", TerminalLineType.OUTPUT),
                    TerminalLine("  cd <dir>          - Change working directory inside workspace", TerminalLineType.OUTPUT),
                    TerminalLine("  export K=V / env  - Set, unset, or inspect session environment variables", TerminalLineType.OUTPUT),
                    TerminalLine("  open <file>       - Open a workspace file directly in the Code Editor", TerminalLineType.OUTPUT),
                    TerminalLine("  ai <prompt>       - Send an agentic task to Lereon AI Assistant", TerminalLineType.OUTPUT),
                    TerminalLine("  git <cmd>         - IDE Git (status, branch, checkout, add, commit -m \"msg\", push)", TerminalLineType.OUTPUT),
                    TerminalLine("  sync / pull       - Push to or pull files from Firebase Firestore", TerminalLineType.OUTPUT),
                    TerminalLine("  history / clear   - Show command history or clear terminal", TerminalLineType.OUTPUT)
                )
                updateActiveTerminalSession { it.copy(lines = it.lines + helpLines) }
            }
            command in setOf("python", "python3", "py") -> {
                viewModelScope.launch {
                    updateActiveTerminalSession { it.copy(isRunning = true) }
                    try {
                        if (arg == "--version" || arg == "-v") {
                            appendTerminalLine(TerminalLine("Python 3.12 (Lereon On-Device Engine)", TerminalLineType.SUCCESS))
                        } else if (arg.startsWith("-c ")) {
                            val inlineCode = arg.removePrefix("-c").trim().removeSurrounding("\"").removeSurrounding("'")
                            val res = PythonInterpreter.execute(
                                filePath = "<string>",
                                source = inlineCode,
                                stdin = _uiState.value.runConsoleState.stdinInput,
                                workspaceFiles = repository.getAllSourceFilesSnapshot()
                            )
                            res.outputLines.forEach { appendTerminalLine(it) }
                        } else {
                            val targetArg = arg.trim().ifBlank { _uiState.value.activeFile?.path.orEmpty() }
                            if (targetArg.isBlank()) {
                                appendTerminalLine(TerminalLine("Usage: python3 <file.py> or python3 -c \"print(42)\"", TerminalLineType.ERROR))
                            } else {
                                val file = findWorkspaceFile(targetArg)
                                if (file == null) {
                                    appendTerminalLine(TerminalLine("python3: can't open file '$targetArg': No such workspace file", TerminalLineType.ERROR))
                                } else {
                                    val code = if (_uiState.value.activeFile?.id == file.id) _uiState.value.currentEditorText else file.content
                                    runFileInternal(file.path, code, CodeLanguage.PYTHON, _uiState.value.runConsoleState.stdinInput, openConsole = false, alsoLogToTerminal = true)
                                }
                            }
                        }
                    } finally {
                        updateActiveTerminalSession { it.copy(isRunning = false) }
                    }
                }
            }
            command in setOf("node", "js", "ts") -> {
                viewModelScope.launch {
                    updateActiveTerminalSession { it.copy(isRunning = true) }
                    try {
                        val lang = if (command == "ts") CodeLanguage.TYPESCRIPT else CodeLanguage.JAVASCRIPT
                        if (arg.startsWith("-e ")) {
                            val inlineCode = arg.removePrefix("-e").trim().removeSurrounding("\"").removeSurrounding("'")
                            val res = CodeRunnerEngine.executeFile(
                                filePath = "<eval>",
                                content = inlineCode,
                                language = lang,
                                useCloudSandbox = _uiState.value.settings.cloudSandboxEnabled,
                                cloudSandboxUrl = _uiState.value.settings.cloudSandboxUrl
                            )
                            res.outputLines.forEach { appendTerminalLine(it) }
                        } else {
                            val targetArg = arg.trim().ifBlank { _uiState.value.activeFile?.path.orEmpty() }
                            val file = if (targetArg.isNotBlank()) findWorkspaceFile(targetArg) else null
                            if (file == null) {
                                appendTerminalLine(TerminalLine("Usage: $command <script.js|ts> or $command -e \"console.log(1+1)\"", TerminalLineType.ERROR))
                            } else {
                                val code = if (_uiState.value.activeFile?.id == file.id) _uiState.value.currentEditorText else file.content
                                runFileInternal(file.path, code, lang, "", openConsole = false, alsoLogToTerminal = true)
                            }
                        }
                    } finally {
                        updateActiveTerminalSession { it.copy(isRunning = false) }
                    }
                }
            }
            command in setOf("sql", "sqlite") -> {
                viewModelScope.launch {
                    updateActiveTerminalSession { it.copy(isRunning = true) }
                    try {
                        if (arg.isBlank()) {
                            val active = _uiState.value.activeFile
                            if (active != null && active.language == CodeLanguage.SQL) {
                                runFileInternal(active.path, _uiState.value.currentEditorText, CodeLanguage.SQL, "", openConsole = false, alsoLogToTerminal = true)
                            } else {
                                appendTerminalLine(TerminalLine("Usage: sql <file.sql> or sql \"SELECT * FROM files;\"", TerminalLineType.ERROR))
                            }
                        } else {
                            val file = findWorkspaceFile(arg.trim())
                            if (file != null) {
                                val code = if (_uiState.value.activeFile?.id == file.id) _uiState.value.currentEditorText else file.content
                                runFileInternal(file.path, code, CodeLanguage.SQL, "", openConsole = false, alsoLogToTerminal = true)
                            } else {
                                val query = arg.trim().removeSurrounding("\"").removeSurrounding("'")
                                runFileInternal("<query.sql>", query, CodeLanguage.SQL, "", openConsole = false, alsoLogToTerminal = true)
                            }
                        }
                    } finally {
                        updateActiveTerminalSession { it.copy(isRunning = false) }
                    }
                }
            }
            command in setOf("kotlin", "kt", "java") -> {
                viewModelScope.launch {
                    updateActiveTerminalSession { it.copy(isRunning = true) }
                    try {
                        val targetArg = arg.trim().ifBlank { _uiState.value.activeFile?.path.orEmpty() }
                        val file = if (targetArg.isNotBlank()) findWorkspaceFile(targetArg) else null
                        val lang = if (command == "java") CodeLanguage.JAVA else CodeLanguage.KOTLIN
                        if (file == null) {
                            appendTerminalLine(TerminalLine("Usage: $command <Main.kt|Main.java>", TerminalLineType.ERROR))
                        } else {
                            val code = if (_uiState.value.activeFile?.id == file.id) _uiState.value.currentEditorText else file.content
                            runFileInternal(file.path, code, lang, _uiState.value.runConsoleState.stdinInput, openConsole = false, alsoLogToTerminal = true)
                        }
                    } finally {
                        updateActiveTerminalSession { it.copy(isRunning = false) }
                    }
                }
            }
            command in setOf(
                "gcc", "c", "g++", "cpp", "go", "rustc", "rust", "cargo",
                "ruby", "rb", "php", "lua", "dart", "rscript", "r",
                "perl", "pl", "yamllint", "yaml", "toml", "csv"
            ) -> {
                viewModelScope.launch {
                    updateActiveTerminalSession { it.copy(isRunning = true) }
                    try {
                        val targetLang = when (command) {
                            "gcc", "c" -> CodeLanguage.C
                            "g++", "cpp" -> CodeLanguage.CPP
                            "go" -> CodeLanguage.GO
                            "rustc", "rust", "cargo" -> CodeLanguage.RUST
                            "ruby", "rb" -> CodeLanguage.RUBY
                            "php" -> CodeLanguage.PHP
                            "lua" -> CodeLanguage.LUA
                            "dart" -> CodeLanguage.DART
                            "rscript", "r" -> CodeLanguage.R
                            "perl", "pl" -> CodeLanguage.PERL
                            "yamllint", "yaml" -> CodeLanguage.YAML
                            "toml" -> CodeLanguage.TOML
                            else -> CodeLanguage.CSV
                        }
                        val cleanArg = when {
                            command == "go" && arg.startsWith("run ") -> arg.removePrefix("run ").trim()
                            command == "cargo" && arg.startsWith("run") -> arg.removePrefix("run").trim()
                            else -> arg.trim()
                        }
                        val targetArg = cleanArg.ifBlank { _uiState.value.activeFile?.path.orEmpty() }
                        val file = if (targetArg.isNotBlank()) findWorkspaceFile(targetArg) else null
                        if (file == null) {
                            appendTerminalLine(
                                TerminalLine("Usage: $command <file.${targetLang.extension}>", TerminalLineType.ERROR)
                            )
                        } else {
                            val code = if (_uiState.value.activeFile?.id == file.id) _uiState.value.currentEditorText else file.content
                            val execLang = if (file.language != CodeLanguage.TEXT) file.language else targetLang
                            runFileInternal(
                                file.path,
                                code,
                                execLang,
                                _uiState.value.runConsoleState.stdinInput,
                                openConsole = false,
                                alsoLogToTerminal = true
                            )
                        }
                    } finally {
                        updateActiveTerminalSession { it.copy(isRunning = false) }
                    }
                }
            }
            command == "run" -> {
                runFileByPathOrActive(arg)
            }
            command == "test" -> {
                runQualitySuite()
                val report = _uiState.value.qualityReport
                val passedCount = report?.checks?.count { it.passed } ?: 0
                val totalCount = report?.checks?.size ?: 0
                appendTerminalLine(
                    TerminalLine(
                        "[Quality Suite] $passedCount/$totalCount checks passed (${report?.issues?.size ?: 0} issue(s))",
                        if ((report?.issues?.size ?: 0) == 0) TerminalLineType.SUCCESS else TerminalLineType.SYSTEM
                    )
                )
                report?.issues?.take(8)?.forEach { issue ->
                    appendTerminalLine(TerminalLine("  [${issue.severity}] ${issue.filePath}:${issue.lineNumber} - ${issue.message}", TerminalLineType.ERROR))
                }
            }
            command == "format" -> {
                val active = _uiState.value.activeFile
                if (active == null) {
                    appendTerminalLine(TerminalLine("No active file open to format.", TerminalLineType.ERROR))
                } else {
                    formatActiveFile()
                    appendTerminalLine(TerminalLine("Formatted ${active.path}", TerminalLineType.SUCCESS))
                }
            }
            command == "pip" -> {
                if (arg.startsWith("list")) {
                    appendTerminalLine(TerminalLine("Bundled Lereon Python 3.12 Stdlib Modules:", TerminalLineType.SYSTEM))
                    appendTerminalLine(TerminalLine("  math, random, json, re, csv, datetime, time, os, sys", TerminalLineType.OUTPUT))
                    appendTerminalLine(TerminalLine("  collections (Counter, defaultdict), itertools (permutations), functools, statistics, hashlib, base64, string", TerminalLineType.OUTPUT))
                } else {
                    appendTerminalLine(TerminalLine("Offline sandbox: stdlib modules are pre-installed. Run 'pip list' to inspect them.", TerminalLineType.SYSTEM))
                }
            }
            command == "export" -> {
                if (!arg.contains('=')) {
                    appendTerminalLine(TerminalLine("Usage: export KEY=VALUE", TerminalLineType.ERROR))
                } else {
                    val key = arg.substringBefore('=').trim()
                    val value = arg.substringAfter('=').trim().removeSurrounding("\"").removeSurrounding("'")
                    terminalExecutor.setEnvVar(key, value)
                    updateActiveTerminalSession { sess ->
                        sess.copy(envVars = sess.envVars + (key to value))
                    }
                    appendTerminalLine(TerminalLine("Exported $key=$value", TerminalLineType.SUCCESS))
                }
            }
            command == "unset" -> {
                if (arg.isBlank()) {
                    appendTerminalLine(TerminalLine("Usage: unset KEY", TerminalLineType.ERROR))
                } else {
                    val key = arg.trim()
                    terminalExecutor.unsetEnvVar(key)
                    updateActiveTerminalSession { sess ->
                        sess.copy(envVars = sess.envVars - key)
                    }
                    appendTerminalLine(TerminalLine("Unset $key", TerminalLineType.SYSTEM))
                }
            }
            command == "env" -> {
                val mergedEnv = terminalExecutor.envVarsSnapshot() + currentTerminalSession().envVars
                mergedEnv.forEach { (k, v) ->
                    appendTerminalLine(TerminalLine("$k=$v", TerminalLineType.OUTPUT))
                }
            }
            command == "cd" -> {
                val res = terminalExecutor.changeDirectory(arg)
                res.onSuccess {
                    val newDisplay = terminalExecutor.relativeCwdDisplay()
                    updateActiveTerminalSession { it.copy(workingDirPath = newDisplay) }
                }.onFailure { err ->
                    appendTerminalLine(TerminalLine(err.message ?: "cd failed", TerminalLineType.ERROR))
                }
            }
            command == "open" -> {
                val target = _uiState.value.files.find {
                    !it.isFolder && (it.name.equals(arg, true) || it.path.equals(arg, true))
                }
                if (target != null) {
                    selectFile(target)
                    appendTerminalLine(TerminalLine("Opened ${target.path} in Editor", TerminalLineType.SUCCESS))
                } else {
                    appendTerminalLine(TerminalLine("File not found: $arg", TerminalLineType.ERROR))
                }
            }
            command == "ai" -> {
                if (arg.isBlank()) {
                    appendTerminalLine(TerminalLine("Usage: ai <your instruction>", TerminalLineType.ERROR))
                } else {
                    appendTerminalLine(TerminalLine("Sending to AI Agent: $arg", TerminalLineType.SYSTEM))
                    sendAiMessage(arg)
                    switchTab(NavigationTab.AI)
                }
            }
            command == "sync" -> {
                triggerManualSync()
            }
            command == "pull" -> {
                pullFromCloud()
            }
            command == "history" -> {
                _uiState.value.terminalHistory.forEachIndexed { idx, h ->
                    appendTerminalLine(TerminalLine("  ${idx + 1}  $h", TerminalLineType.OUTPUT))
                }
            }
            command == "git" -> {
                handleGitTerminalCommand(arg)
            }
            else -> {
                val classification = SecurityEngine.classifyTerminalCommand(cmd)
                if (classification.level == CommandSupportLevel.UNSUPPORTED_DESKTOP_TOOL) {
                    appendTerminalLine(
                        TerminalLine("Unsupported on Android Sandbox: ${classification.note}", TerminalLineType.ERROR)
                    )
                    return
                }
                terminalProcessJob?.cancel()
                terminalProcessJob = viewModelScope.launch {
                    updateActiveTerminalSession { it.copy(isRunning = true) }
                    try {
                        repository.ensureDiskWorkspaceSynced()
                        val sessEnv = currentTerminalSession().envVars
                        terminalExecutor.executeProcess(cmd, sessionEnvOverrides = sessEnv).collect { line ->
                            appendTerminalLine(line)
                        }
                        val snapshots = workspaceManager.scanDiskFiles()
                        repository.syncFromDiskSnapshots(snapshots)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        appendTerminalLine(TerminalLine("Execution error: ${e.message}", TerminalLineType.ERROR))
                    } finally {
                        updateActiveTerminalSession { it.copy(isRunning = false) }
                    }
                }
            }
        }
    }

    private fun handleGitTerminalCommand(arg: String) {
        when {
            arg.startsWith("branch") -> {
                val branchArg = arg.removePrefix("branch").trim()
                if (branchArg.isEmpty()) {
                    appendTerminalLine(TerminalLine("Branches (* = current):", TerminalLineType.OUTPUT))
                    _uiState.value.gitBranches.forEach { b ->
                        val star = if (b.isCurrent) "* " else "  "
                        appendTerminalLine(TerminalLine("$star${b.name}", if (b.isCurrent) TerminalLineType.SUCCESS else TerminalLineType.OUTPUT))
                    }
                } else {
                    createGitBranch(branchArg)
                }
            }
            arg.startsWith("checkout") -> {
                val branchName = arg.removePrefix("checkout").trim()
                if (branchName.isEmpty()) {
                    appendTerminalLine(TerminalLine("Usage: git checkout <branch_name>", TerminalLineType.ERROR))
                } else {
                    switchGitBranch(branchName)
                }
            }
            arg.startsWith("status") -> {
                val staged = _uiState.value.stagedFiles
                val dirty = _uiState.value.unstagedFiles
                val currBranch = _uiState.value.currentBranchName
                if (dirty.isEmpty() && staged.isEmpty()) {
                    appendTerminalLine(TerminalLine("On branch $currBranch. Working tree clean.", TerminalLineType.SUCCESS))
                } else {
                    appendTerminalLine(TerminalLine("On branch $currBranch:", TerminalLineType.SYSTEM))
                    if (staged.isNotEmpty()) {
                        appendTerminalLine(TerminalLine("Changes to be committed:", TerminalLineType.SUCCESS))
                        staged.forEach { appendTerminalLine(TerminalLine("  (staged) ${it.path}", TerminalLineType.SUCCESS)) }
                    }
                    if (dirty.isNotEmpty()) {
                        appendTerminalLine(TerminalLine("Changes not staged for commit:", TerminalLineType.OUTPUT))
                        dirty.forEach { appendTerminalLine(TerminalLine("  ${it.gitStatusEnum.symbol}  ${it.path}", TerminalLineType.ERROR)) }
                    }
                }
            }
            arg.startsWith("add") -> {
                stageAll()
                appendTerminalLine(TerminalLine("[git add .] All files staged.", TerminalLineType.SUCCESS))
            }
            arg.startsWith("push") -> {
                pushGitCommits()
            }
            arg.startsWith("commit") -> {
                val msg = arg.substringAfter("-m", "").trim().removeSurrounding("\"").removeSurrounding("'")
                if (msg.isBlank()) {
                    appendTerminalLine(TerminalLine("Usage: git commit -m \"message\"", TerminalLineType.ERROR))
                } else {
                    viewModelScope.launch {
                        repository.commitStaged(msg, _uiState.value.settings.gitAuthorName)
                        appendTerminalLine(TerminalLine("[${_uiState.value.currentBranchName}] $msg", TerminalLineType.SUCCESS))
                        scheduleBackgroundCloudSync()
                    }
                }
            }
            else -> {
                appendTerminalLine(
                    TerminalLine("Try 'git status', 'git branch', 'git checkout <branch>', 'git add .', 'git commit -m \"msg\"', or 'git push'", TerminalLineType.ERROR)
                )
            }
        }
    }

    fun historyPrevious() {
        val history = _uiState.value.terminalHistory
        if (history.isEmpty()) return
        val currentIdx = _uiState.value.terminalHistoryIndex
        val nextIdx = if (currentIdx <= 0) history.size - 1 else currentIdx - 1
        _uiState.value = _uiState.value.copy(
            terminalHistoryIndex = nextIdx,
            terminalInput = history[nextIdx]
        )
    }

    fun historyNext() {
        val history = _uiState.value.terminalHistory
        if (history.isEmpty()) return
        val currentIdx = _uiState.value.terminalHistoryIndex
        val nextIdx = if (currentIdx >= history.size - 1) 0 else currentIdx + 1
        _uiState.value = _uiState.value.copy(
            terminalHistoryIndex = nextIdx,
            terminalInput = history[nextIdx]
        )
    }

    fun applyTerminalCompletion(completion: String) {
        _uiState.value = _uiState.value.copy(terminalInput = completion)
    }

    // --- Share & Export ---
    fun shareFile(context: Context, file: FileEntity) {
        val sendIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TITLE, file.name)
            putExtra(Intent.EXTRA_SUBJECT, "Lereon Code: ${file.name}")
            putExtra(Intent.EXTRA_TEXT, file.content)
            type = "text/plain"
        }
        val shareIntent = Intent.createChooser(sendIntent, "Export ${file.name}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(shareIntent)
    }

    fun shareActiveFile(context: Context) {
        val active = _uiState.value.activeFile ?: return
        shareFile(context, active)
    }

    fun exportWorkspaceZip(context: Context) {
        ZipExporter.shareProjectZip(context, _uiState.value.files)
    }

    // --- Dialogs & Toggles ---
    fun togglePreview() {
        _uiState.value = _uiState.value.copy(isPreviewOpen = !_uiState.value.isPreviewOpen)
    }

    fun toggleSettings() {
        _uiState.value = _uiState.value.copy(
            isSettingsOpen = !_uiState.value.isSettingsOpen,
            initialSettingsSection = SettingsSection.AI_MODELS
        )
    }

    fun openSettings(section: SettingsSection = SettingsSection.AI_MODELS) {
        _uiState.value = _uiState.value.copy(
            isSettingsOpen = true,
            initialSettingsSection = section
        )
    }

    fun openSetupGuide() {
        _uiState.value = _uiState.value.copy(isSetupGuideOpen = true)
    }

    fun dismissSetupGuide(markCompleted: Boolean) {
        _uiState.value = _uiState.value.copy(isSetupGuideOpen = false)
        if (markCompleted) {
            viewModelScope.launch { settingsDataStore.setOnboardingCompleted(true) }
        }
    }

    fun openSupportDialog() {
        _uiState.value = _uiState.value.copy(isSupportDialogOpen = true, supportStatusMessage = null)
    }

    fun closeSupportDialog() {
        _uiState.value = _uiState.value.copy(isSupportDialogOpen = false)
    }

    fun submitSupportTicket(category: String, message: String) {
        val state = _uiState.value
        if (state.signedInUid.isBlank()) return
        if (!state.isFirebaseBacked || Firebase.auth.currentUser == null) {
            _uiState.value = _uiState.value.copy(
                supportStatusMessage = "Support tickets require signing in with Google or Email/Password."
            )
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSubmittingFeedback = true, supportStatusMessage = null)
            val res = adminRepository.submitFeedback(
                userId = state.signedInUid,
                userEmail = state.signedInEmail,
                userName = state.signedInName,
                category = category,
                message = message
            )
            _uiState.value = _uiState.value.copy(
                isSubmittingFeedback = false,
                supportStatusMessage = if (res.isSuccess) "Ticket sent to Lereon Admin Team!" else "Error: ${res.exceptionOrNull()?.message}"
            )
        }
    }

    fun dismissAnnouncement(announcementId: String) {
        _uiState.value = _uiState.value.copy(
            dismissedAnnouncementIds = _uiState.value.dismissedAnnouncementIds + announcementId
        )
    }

    // --- GitHub PAT Linking & Repos ---
    fun linkGitHubToken(token: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLinkingGitHub = true, githubStatusMessage = null)
            val profileRes = GitHubService.verifyGitHubToken(token)
            profileRes.onSuccess { profile ->
                settingsDataStore.updateGitHubAccount(
                    token = token.trim(),
                    username = profile.login,
                    avatarUrl = profile.avatarUrl
                )
                val uid = _uiState.value.signedInUid
                if (uid.isNotBlank() && Firebase.auth.currentUser != null) {
                    cloudSyncRepository.updateLinkedGitHubHandle(uid, profile.login)
                }
                val repos = GitHubService.fetchUserRepos(token).getOrDefault(emptyList())
                _uiState.value = _uiState.value.copy(
                    isLinkingGitHub = false,
                    githubRepos = repos,
                    githubStatusMessage = "Linked GitHub @${profile.login} (${repos.size} recent repos loaded)"
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isLinkingGitHub = false,
                    githubStatusMessage = "GitHub verification failed: ${err.message}"
                )
            }
        }
    }

    fun refreshGitHubRepos() {
        val token = _uiState.value.settings.githubAccessToken
        if (token.isBlank()) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLinkingGitHub = true)
            val res = GitHubService.fetchUserRepos(token)
            _uiState.value = _uiState.value.copy(
                isLinkingGitHub = false,
                githubRepos = res.getOrDefault(_uiState.value.githubRepos),
                githubStatusMessage = if (res.isSuccess) "Refreshed repositories" else "Repo fetch failed: ${res.exceptionOrNull()?.message}"
            )
        }
    }

    fun disconnectGitHub() {
        viewModelScope.launch {
            settingsDataStore.clearGitHubAccount()
            val uid = _uiState.value.signedInUid
            if (uid.isNotBlank() && Firebase.auth.currentUser != null) {
                cloudSyncRepository.updateLinkedGitHubHandle(uid, "")
            }
            _uiState.value = _uiState.value.copy(
                githubRepos = emptyList(),
                githubStatusMessage = "Disconnected GitHub account"
            )
        }
    }

    // --- Admin Backend Actions ---
    fun openAdminBackend() {
        if (_uiState.value.isAdmin) {
            _uiState.value = _uiState.value.copy(isAdminBackendOpen = true, adminStatusMessage = null)
        }
    }

    fun closeAdminBackend() {
        _uiState.value = _uiState.value.copy(isAdminBackendOpen = false, inspectedUser = null, inspectedUserFiles = emptyList())
    }

    fun saveAdminGlobalConfig(
        maintenanceMode: Boolean,
        maintenanceMessage: String,
        recommendedGeminiModel: String,
        githubGuideEnabled: Boolean,
        emailGuideEnabled: Boolean
    ) {
        val uid = _uiState.value.signedInUid
        val actorEmail = _uiState.value.signedInEmail
        if (uid.isBlank() || !_uiState.value.isAdmin) return
        viewModelScope.launch {
            val res = adminRepository.updateGlobalConfig(
                maintenanceMode = maintenanceMode,
                maintenanceMessage = maintenanceMessage,
                recommendedGeminiModel = recommendedGeminiModel,
                githubLoginGuideEnabled = githubGuideEnabled,
                emailLoginGuideEnabled = emailGuideEnabled,
                updatedByUid = uid
            )
            if (res.isSuccess) {
                adminRepository.recordAuditLog(
                    actorUid = uid,
                    actorEmail = actorEmail,
                    actionType = "CONFIG_UPDATE",
                    targetLabel = "global",
                    details = "Maintenance=$maintenanceMode • Gemini=$recommendedGeminiModel"
                )
            }
            _uiState.value = _uiState.value.copy(
                adminStatusMessage = if (res.isSuccess) "Global IDE config saved!" else "Config error: ${res.exceptionOrNull()?.message}"
            )
        }
    }

    fun updateUserStatus(targetUid: String, nextStatus: String) {
        val uid = _uiState.value.signedInUid
        val actorEmail = _uiState.value.signedInEmail
        if (!_uiState.value.isAdmin || uid.isBlank()) return
        val targetUser = _uiState.value.adminUsers.find { it.uid == targetUid }
        viewModelScope.launch {
            val res = adminRepository.updateUserStatus(targetUid, nextStatus)
            if (res.isSuccess) {
                adminRepository.recordAuditLog(
                    actorUid = uid,
                    actorEmail = actorEmail,
                    actionType = "STATUS_CHANGE",
                    targetUid = targetUid,
                    targetLabel = targetUser?.email?.ifBlank { targetUid } ?: targetUid,
                    details = "Account status set to $nextStatus"
                )
            }
            _uiState.value = _uiState.value.copy(
                adminStatusMessage = if (res.isSuccess) "Updated user status to $nextStatus" else "Update error: ${res.exceptionOrNull()?.message}"
            )
        }
    }

    fun grantAdminRole(targetUid: String, targetEmail: String) {
        val uid = _uiState.value.signedInUid
        val actorEmail = _uiState.value.signedInEmail
        if (!_uiState.value.isSuperAdmin || uid.isBlank()) return
        viewModelScope.launch {
            val res = adminRepository.grantAdminRole(targetUid, targetEmail, uid)
            if (res.isSuccess) {
                adminRepository.recordAuditLog(
                    actorUid = uid,
                    actorEmail = actorEmail,
                    actionType = "ROLE_CHANGE",
                    targetUid = targetUid,
                    targetLabel = targetEmail.ifBlank { targetUid },
                    details = "Granted admin role"
                )
            }
            _uiState.value = _uiState.value.copy(
                adminStatusMessage = if (res.isSuccess) "Granted admin access to $targetEmail" else "Grant error: ${res.exceptionOrNull()?.message}"
            )
        }
    }

    fun revokeAdminRole(targetUid: String) {
        val uid = _uiState.value.signedInUid
        val actorEmail = _uiState.value.signedInEmail
        if (!_uiState.value.isSuperAdmin || uid.isBlank()) return
        val targetUser = _uiState.value.adminUsers.find { it.uid == targetUid }
        viewModelScope.launch {
            val res = adminRepository.revokeAdminRole(targetUid)
            if (res.isSuccess) {
                adminRepository.recordAuditLog(
                    actorUid = uid,
                    actorEmail = actorEmail,
                    actionType = "ROLE_CHANGE",
                    targetUid = targetUid,
                    targetLabel = targetUser?.email?.ifBlank { targetUid } ?: targetUid,
                    details = "Revoked admin role"
                )
            }
            _uiState.value = _uiState.value.copy(
                adminStatusMessage = if (res.isSuccess) "Revoked admin role" else "Revoke error: ${res.exceptionOrNull()?.message}"
            )
        }
    }

    fun deleteAdminUser(targetUid: String) {
        val uid = _uiState.value.signedInUid
        val actorEmail = _uiState.value.signedInEmail
        if (!_uiState.value.isAdmin || uid.isBlank() || targetUid == uid) return
        val targetUser = _uiState.value.adminUsers.find { it.uid == targetUid }
        viewModelScope.launch {
            val res = adminRepository.deleteUserAccount(targetUid)
            if (res.isSuccess) {
                adminRepository.recordAuditLog(
                    actorUid = uid,
                    actorEmail = actorEmail,
                    actionType = "USER_DELETE",
                    targetUid = targetUid,
                    targetLabel = targetUser?.email?.ifBlank { targetUid } ?: targetUid,
                    details = "Permanently deleted user account & cloud files"
                )
            }
            _uiState.value = _uiState.value.copy(
                adminStatusMessage = if (res.isSuccess) "Deleted user account & cloud files" else "Delete error: ${res.exceptionOrNull()?.message}"
            )
        }
    }

    fun inspectUserCloudFiles(user: UserProfileDoc) {
        if (!_uiState.value.isAdmin) return
        _uiState.value = _uiState.value.copy(
            inspectedUser = user,
            inspectedUserFiles = emptyList(),
            isLoadingUserFiles = true
        )
        viewModelScope.launch {
            val res = adminRepository.fetchUserCloudFiles(user.uid)
            _uiState.value = _uiState.value.copy(
                inspectedUserFiles = res.getOrDefault(emptyList()),
                isLoadingUserFiles = false
            )
        }
    }

    fun closeInspectUserFiles() {
        _uiState.value = _uiState.value.copy(inspectedUser = null, inspectedUserFiles = emptyList(), isLoadingUserFiles = false)
    }

    fun createAdminAnnouncement(title: String, message: String, severity: String) {
        val uid = _uiState.value.signedInUid
        val actorEmail = _uiState.value.signedInEmail
        if (!_uiState.value.isAdmin || uid.isBlank()) return
        viewModelScope.launch {
            val res = adminRepository.createAnnouncement(title, message, severity, uid)
            if (res.isSuccess) {
                adminRepository.recordAuditLog(
                    actorUid = uid,
                    actorEmail = actorEmail,
                    actionType = "ANNOUNCEMENT",
                    targetLabel = title,
                    details = "Published [$severity] announcement"
                )
            }
            _uiState.value = _uiState.value.copy(
                adminStatusMessage = if (res.isSuccess) "Announcement published!" else "Error: ${res.exceptionOrNull()?.message}"
            )
        }
    }

    fun toggleAdminAnnouncement(ann: AnnouncementDoc) {
        val uid = _uiState.value.signedInUid
        val actorEmail = _uiState.value.signedInEmail
        if (!_uiState.value.isAdmin || uid.isBlank()) return
        viewModelScope.launch {
            val res = adminRepository.updateAnnouncement(ann.id, ann.title, ann.message, ann.severity, !ann.active)
            if (res.isSuccess) {
                adminRepository.recordAuditLog(
                    actorUid = uid,
                    actorEmail = actorEmail,
                    actionType = "ANNOUNCEMENT",
                    targetUid = ann.id,
                    targetLabel = ann.title,
                    details = "Toggled active=${!ann.active}"
                )
            }
        }
    }

    fun deleteAdminAnnouncement(announcementId: String) {
        val uid = _uiState.value.signedInUid
        val actorEmail = _uiState.value.signedInEmail
        if (!_uiState.value.isAdmin || uid.isBlank()) return
        val ann = _uiState.value.adminAllAnnouncements.find { it.id == announcementId }
        viewModelScope.launch {
            val res = adminRepository.deleteAnnouncement(announcementId)
            if (res.isSuccess) {
                adminRepository.recordAuditLog(
                    actorUid = uid,
                    actorEmail = actorEmail,
                    actionType = "ANNOUNCEMENT",
                    targetUid = announcementId,
                    targetLabel = ann?.title ?: announcementId,
                    details = "Deleted announcement"
                )
            }
        }
    }

    fun updateFeedbackTicket(feedbackId: String, status: String, reply: String) {
        val uid = _uiState.value.signedInUid
        val actorEmail = _uiState.value.signedInEmail
        if (!_uiState.value.isAdmin || uid.isBlank()) return
        val ticket = _uiState.value.adminAllFeedback.find { it.id == feedbackId }
        viewModelScope.launch {
            val res = adminRepository.updateFeedbackTicket(feedbackId, status, reply)
            if (res.isSuccess) {
                adminRepository.recordAuditLog(
                    actorUid = uid,
                    actorEmail = actorEmail,
                    actionType = "TICKET_UPDATE",
                    targetUid = feedbackId,
                    targetLabel = ticket?.userEmail ?: feedbackId,
                    details = "Updated ticket status to $status"
                )
            }
            _uiState.value = _uiState.value.copy(
                adminStatusMessage = if (res.isSuccess) "Ticket updated to $status" else "Ticket error: ${res.exceptionOrNull()?.message}"
            )
        }
    }

    fun buildAdminReportExport(format: ReportExportFormat): Pair<String, String> {
        val state = _uiState.value
        if (!state.isAdmin) return "" to ""
        val summary = AdminAnalyticsEngine.computeAnalytics(
            users = state.adminUsers,
            admins = state.adminMembers,
            feedback = state.adminAllFeedback,
            announcements = state.adminAllAnnouncements
        )
        val fileName = AdminAnalyticsEngine.suggestedFileName(format)
        val content = AdminAnalyticsEngine.buildReportContent(
            format = format,
            summary = summary,
            users = state.adminUsers,
            feedback = state.adminAllFeedback,
            auditLogs = state.adminAuditLogs
        )
        return fileName to content
    }

    fun recordAdminReportExport(format: ReportExportFormat, deliveryMethod: String) {
        val state = _uiState.value
        if (!state.isAdmin) return
        _uiState.value = state.copy(
            adminStatusMessage = "Exported ${format.label} via $deliveryMethod"
        )
        val uid = state.signedInUid
        if (uid.isBlank() || !state.isFirebaseBacked) return
        viewModelScope.launch {
            adminRepository.recordAuditLog(
                actorUid = uid,
                actorEmail = state.signedInEmail,
                actionType = "REPORT_EXPORT",
                targetLabel = format.name,
                details = "Exported ${format.label} via $deliveryMethod (${state.adminUsers.size} users)"
            )
        }
    }

    // --- Project-Wide Search and Replace ---
    fun openProjectSearch(query: String = "") {
        _uiState.value = _uiState.value.copy(
            isProjectSearchOpen = true,
            initialProjectSearchQuery = query
        )
    }

    fun closeProjectSearch() {
        _uiState.value = _uiState.value.copy(isProjectSearchOpen = false)
    }

    fun toggleProjectSearch() {
        _uiState.value = _uiState.value.copy(isProjectSearchOpen = !_uiState.value.isProjectSearchOpen)
    }

    fun navigateToProjectMatch(match: ProjectSearchMatch) {
        val targetFile = _uiState.value.files.find { it.id == match.fileId }
            ?: _uiState.value.files.find { it.path == match.filePath }

        if (targetFile != null) {
            selectFile(targetFile)
        }

        _uiState.value = _uiState.value.copy(
            isProjectSearchOpen = false,
            targetEditorLine = match.lineNumber,
            currentTab = NavigationTab.EDITOR
        )
        appendTerminalLine(TerminalLine("Navigated to ${match.fileName}:${match.lineNumber}", TerminalLineType.SYSTEM))
    }

    fun clearTargetEditorLine() {
        _uiState.value = _uiState.value.copy(targetEditorLine = null)
    }

    fun replaceInSingleFile(
        fileId: Long,
        searchQuery: String,
        replaceQuery: String,
        matchCase: Boolean,
        wholeWord: Boolean,
        useRegex: Boolean = false
    ) {
        viewModelScope.launch {
            val result = repository.replaceInSingleFile(
                fileId = fileId,
                searchQuery = searchQuery,
                replaceQuery = replaceQuery,
                matchCase = matchCase,
                wholeWord = wholeWord,
                useRegex = useRegex
            )
            result.onSuccess { count ->
                appendTerminalLine(TerminalLine("Replaced $count occurrence(s) in file #$fileId", TerminalLineType.OUTPUT))
                if (_uiState.value.activeFile?.id == fileId) {
                    val updated = repository.getFileById(fileId)
                    if (updated != null) {
                        _uiState.value = _uiState.value.copy(
                            activeFile = updated,
                            currentEditorText = updated.content,
                            lastSaveStatus = "Saved to device"
                        )
                    }
                }
                scheduleBackgroundCloudSync()
            }.onFailure { err ->
                appendTerminalLine(TerminalLine("Error replacing in file: ${err.message}", TerminalLineType.ERROR))
            }
        }
    }

    fun replaceAllInProject(
        searchQuery: String,
        replaceQuery: String,
        matchCase: Boolean,
        wholeWord: Boolean,
        fileFilter: String,
        useRegex: Boolean = false
    ) {
        viewModelScope.launch {
            val result = repository.replaceInAllFiles(
                searchQuery = searchQuery,
                replaceQuery = replaceQuery,
                matchCase = matchCase,
                wholeWord = wholeWord,
                fileFilter = fileFilter,
                useRegex = useRegex
            )
            result.onSuccess { (filesCount, replCount) ->
                appendTerminalLine(
                    TerminalLine("Project Replace All: $replCount replacement(s) across $filesCount file(s)", TerminalLineType.OUTPUT)
                )
                val active = _uiState.value.activeFile
                if (active != null) {
                    val refreshed = repository.getFileById(active.id)
                    if (refreshed != null) {
                        _uiState.value = _uiState.value.copy(
                            activeFile = refreshed,
                            currentEditorText = refreshed.content,
                            lastSaveStatus = "Saved to device"
                        )
                    }
                }
                scheduleBackgroundCloudSync()
            }.onFailure { err ->
                appendTerminalLine(TerminalLine("Error in project replace: ${err.message}", TerminalLineType.ERROR))
            }
        }
    }

    // --- Cloud Sandbox, Bottom Problems Drawer & Split-Pane Dual Workspace ---
    fun updateCloudSandbox(enabled: Boolean, url: String) {
        viewModelScope.launch { settingsDataStore.updateCloudSandbox(enabled, url) }
    }

    fun toggleCloudSandboxQuick() {
        val current = _uiState.value.settings
        viewModelScope.launch {
            settingsDataStore.updateCloudSandbox(!current.cloudSandboxEnabled, current.cloudSandboxUrl)
        }
    }

    fun toggleProblemsDrawer() {
        val nextOpen = !_uiState.value.isProblemsDrawerOpen
        if (nextOpen) runQualitySuite()
        _uiState.value = _uiState.value.copy(isProblemsDrawerOpen = nextOpen)
    }

    fun setProblemsSeverityFilter(filter: String) {
        _uiState.value = _uiState.value.copy(problemsSeverityFilter = filter)
    }

    fun jumpToIssue(issue: CodeIssue) {
        navigateToCodeIssue(issue)
    }

    fun aiFixIssueLine(issue: CodeIssue) {
        _uiState.value = _uiState.value.copy(isProblemsDrawerOpen = false)
        debugIssueWithCopilot(issue)
    }

    fun setSplitPaneMode(mode: SplitPaneMode) {
        val state = _uiState.value
        if (mode == SplitPaneMode.DUAL_FILE) {
            val candidate = state.secondaryFile?.takeIf { it.id != state.activeFile?.id }
                ?: state.openTabs.firstOrNull { !it.isFolder && it.id != state.activeFile?.id }
                ?: state.files.firstOrNull { !it.isFolder && it.id != state.activeFile?.id }
            _uiState.value = state.copy(
                splitPaneMode = mode,
                secondaryFile = candidate,
                secondaryEditorText = candidate?.content ?: state.secondaryEditorText
            )
        } else {
            _uiState.value = state.copy(splitPaneMode = mode)
        }
    }

    fun selectSecondaryFile(file: FileEntity) {
        if (file.isFolder) return
        _uiState.value = _uiState.value.copy(
            secondaryFile = file,
            secondaryEditorText = file.content
        )
    }

    fun onSecondaryEditorTextChange(text: String) {
        val sec = _uiState.value.secondaryFile ?: return
        _uiState.value = _uiState.value.copy(
            secondaryEditorText = text,
            lastSaveStatus = "Saving ${sec.name}..."
        )
        secondaryAutoSaveJob?.cancel()
        secondaryAutoSaveJob = viewModelScope.launch {
            delay(400L)
            repository.updateContent(sec.id, text)
            _uiState.value = _uiState.value.copy(lastSaveStatus = "Saved ${sec.name}")
            scheduleBackgroundCloudSync()
        }
    }

    fun toggleSplitRatio() {
        val nextRatio = if (_uiState.value.splitRatio < 0.58f) 0.65f else 0.5f
        _uiState.value = _uiState.value.copy(splitRatio = nextRatio)
    }

    // --- Settings Updates ---
    fun updateThemeColors(primary: Long, secondary: Long, preset: String) {
        viewModelScope.launch { settingsDataStore.updateThemeColors(primary, secondary, preset) }
    }

    fun updateThemeSettings(primary: Long, secondary: Long, preset: String, surfaceMode: String) {
        viewModelScope.launch { settingsDataStore.updateThemeSettings(primary, secondary, preset, surfaceMode) }
    }

    fun resetThemeToMetallicCobalt() {
        viewModelScope.launch {
            settingsDataStore.updateThemeSettings(
                primary = 0xFF00D8FFL,
                secondary = 0xFF7C4DFFL,
                preset = "Metallic Cobalt (Logo)",
                surfaceMode = "AUTO"
            )
        }
    }

    fun updateAutoSave(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.updateAutoSave(enabled) }
    }

    fun updateAutoSaveDebounce(ms: Long) {
        viewModelScope.launch { settingsDataStore.updateAutoSaveDebounce(ms) }
    }

    fun updateEditorPreferences(showLineNumbers: Boolean, codeFolding: Boolean, wordWrap: Boolean, fontSize: Float) {
        viewModelScope.launch { settingsDataStore.updateEditorPreferences(showLineNumbers, codeFolding, wordWrap, fontSize) }
    }

    fun updateAiConfig(provider: String, apiKey: String, model: String, endpointUrl: String) {
        viewModelScope.launch { settingsDataStore.updateAiConfig(provider, apiKey, model, endpointUrl) }
        val comp = _uiState.value.companionState
        if (comp.isProviderMissing) {
            _uiState.value = _uiState.value.copy(companionState = comp.copy(isProviderMissing = false))
        }
    }

    fun saveProviderCredentialOnly(provider: AiProvider, apiKey: String, model: String, endpointUrl: String) {
        viewModelScope.launch {
            settingsDataStore.saveProviderCredentialOnly(provider, apiKey, model, endpointUrl)
        }
        val comp = _uiState.value.companionState
        if (comp.isProviderMissing) {
            _uiState.value = _uiState.value.copy(companionState = comp.copy(isProviderMissing = false))
        }
    }

    fun updateOtpMailerConfig(
        mailerProvider: String,
        resendApiKey: String,
        fromEmail: String,
        emailJsServiceId: String,
        emailJsTemplateId: String,
        emailJsPublicKey: String,
        githubOAuthClientId: String
    ) {
        viewModelScope.launch {
            settingsDataStore.updateOtpMailerConfig(
                mailerProvider = mailerProvider,
                resendApiKey = resendApiKey,
                fromEmail = fromEmail,
                emailJsServiceId = emailJsServiceId,
                emailJsTemplateId = emailJsTemplateId,
                emailJsPublicKey = emailJsPublicKey,
                githubOAuthClientId = githubOAuthClientId
            )
        }
    }

    fun updateAiAutoApply(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.updateAiAutoApply(enabled) }
    }

    fun updateSyntaxHighlighting(
        theme: String,
        kw: Long,
        str: Long,
        comm: Long,
        num: Long,
        fn: Long
    ) {
        viewModelScope.launch { settingsDataStore.updateSyntaxHighlighting(theme, kw, str, comm, num, fn) }
    }

    fun updateCloudSync(
        autoSync: Boolean,
        provider: String,
        endpoint: String,
        intervalMinutes: Int,
        wifiOnly: Boolean
    ) {
        viewModelScope.launch {
            settingsDataStore.updateCloudSyncPreferences(
                autoSync = autoSync,
                provider = provider,
                endpoint = endpoint,
                intervalMinutes = intervalMinutes,
                wifiOnly = wifiOnly
            )
        }
    }

    fun triggerManualSync() {
        val provider = _uiState.value.settings.cloudProvider
        val files = _uiState.value.files
        viewModelScope.launch {
            val result = syncManager.triggerManualSync(provider, files)
            result.onSuccess {
                _uiState.value = _uiState.value.copy(cloudErrorMessage = null)
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    cloudErrorMessage = "Firestore sync error: ${err.localizedMessage ?: err.javaClass.simpleName}"
                )
            }
            appendTerminalLine(
                TerminalLine(
                    "[cloud-sync] " + (result.getOrNull() ?: result.exceptionOrNull()?.message ?: "Synchronization failed"),
                    if (result.isSuccess) TerminalLineType.SUCCESS else TerminalLineType.ERROR
                )
            )
        }
    }

    fun pullFromCloud() {
        viewModelScope.launch {
            val res = cloudSyncRepository.pullCloudFiles()
            res.onSuccess { docs ->
                val count = repository.mergeCloudFiles(docs)
                _uiState.value = _uiState.value.copy(cloudErrorMessage = null)
                appendTerminalLine(
                    TerminalLine("[cloud-pull] Pulled ${docs.size} cloud file(s), updated $count local file(s)", TerminalLineType.SUCCESS)
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    cloudErrorMessage = "Firestore pull error: ${err.localizedMessage ?: err.javaClass.simpleName}"
                )
                appendTerminalLine(
                    TerminalLine("[cloud-pull] Failed: ${err.message}", TerminalLineType.ERROR)
                )
            }
        }
    }

    fun clearCloudError() {
        _uiState.value = _uiState.value.copy(cloudErrorMessage = null)
    }

    // --- Lereon Studio 2.0 Workbench Modals & Actions ---
    fun toggleCommandPalette() {
        _uiState.value = _uiState.value.copy(isCommandPaletteOpen = !_uiState.value.isCommandPaletteOpen)
    }

    fun openQualityDialog() {
        runQualitySuite()
        _uiState.value = _uiState.value.copy(isQualityDialogOpen = true)
    }

    fun closeQualityDialog() {
        _uiState.value = _uiState.value.copy(isQualityDialogOpen = false)
    }

    fun runQualitySuite() {
        val files = _uiState.value.files
        val report = QualityEngine.analyzeAndRunTests(
            files = files,
            enableSecretGuard = _uiState.value.settings.extSecretGuard
        )
        _uiState.value = _uiState.value.copy(
            qualityReport = report,
            workspaceIssues = report.issues
        )
    }

    fun navigateToCodeIssue(issue: CodeIssue) {
        val target = _uiState.value.files.find { it.id == issue.fileId }
            ?: _uiState.value.files.find { it.path == issue.filePath }
        if (target != null) selectFile(target)
        _uiState.value = _uiState.value.copy(
            targetEditorLine = issue.lineNumber,
            currentTab = NavigationTab.EDITOR
        )
    }

    fun debugIssueWithCopilot(issue: CodeIssue) {
        val target = _uiState.value.files.find { it.id == issue.fileId }
            ?: _uiState.value.files.find { it.path == issue.filePath }
        if (target != null) selectFile(target)
        _uiState.value = _uiState.value.copy(
            targetEditorLine = issue.lineNumber,
            currentTab = NavigationTab.EDITOR,
            isQualityDialogOpen = false,
            isCopilotDrawerOpen = true,
            copilotPromptInput = "Fix line ${issue.lineNumber}: ${issue.message}"
        )
        runCopilotBugScan(deepAiScan = true)
    }

    fun openDevToolbox() {
        _uiState.value = _uiState.value.copy(isDevToolboxOpen = true)
    }

    fun closeDevToolbox() {
        _uiState.value = _uiState.value.copy(isDevToolboxOpen = false)
    }

    fun openProjectSettings(project: ProjectEntity? = null) {
        val target = project ?: _uiState.value.activeProject
        _uiState.value = _uiState.value.copy(
            isProjectSettingsOpen = true,
            editingProjectTarget = target
        )
    }

    fun closeProjectSettings() {
        _uiState.value = _uiState.value.copy(
            isProjectSettingsOpen = false,
            editingProjectTarget = null
        )
    }

    fun saveProjectSettings(projectId: Long, name: String, description: String) {
        viewModelScope.launch {
            val res = repository.updateProjectMetadata(projectId, name, description)
            res.onSuccess { updated ->
                _uiState.value = _uiState.value.copy(
                    dashboardStatusMessage = "Saved settings for '${updated.name}'"
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    dashboardStatusMessage = "Could not save project settings: ${err.message}"
                )
            }
        }
    }

    fun currentProjectDependencies(): List<ProjectDependencyItem> {
        val targetId = _uiState.value.editingProjectTarget?.id ?: _uiState.value.activeProject?.id
        val scopedFiles = if (targetId != null) {
            _uiState.value.allFilesUnfiltered.filter { it.projectId == targetId }.ifEmpty { _uiState.value.files }
        } else {
            _uiState.value.files
        }
        return CodebaseIntelligence.extractDependencies(scopedFiles)
    }

    fun openExtensionsDialog() {
        _uiState.value = _uiState.value.copy(isExtensionsDialogOpen = true)
    }

    fun closeExtensionsDialog() {
        _uiState.value = _uiState.value.copy(isExtensionsDialogOpen = false)
    }

    fun updateExtensionToggles(
        autoLint: Boolean,
        secretGuard: Boolean,
        liveConsole: Boolean,
        formatOnSave: Boolean
    ) {
        viewModelScope.launch {
            settingsDataStore.updateExtensionToggles(autoLint, secretGuard, liveConsole, formatOnSave)
        }
    }

    fun updateAiRoutingPreferences(routeMode: String, fallbackEnabled: Boolean) {
        viewModelScope.launch {
            settingsDataStore.updateAiRoutingPreferences(routeMode, fallbackEnabled)
        }
    }

    fun testAiConnection(provider: AiProvider, apiKey: String, model: String, endpointUrl: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isTestingAiConnection = true, aiConnectionTestResult = null)
            val result = AiRouterEngine.testProviderConnection(provider, apiKey, model, endpointUrl)
            _uiState.value = _uiState.value.copy(
                isTestingAiConnection = false,
                aiConnectionTestResult = result
            )
        }
    }

    fun currentIntelligenceReport(): ProjectIntelligenceReport {
        val state = _uiState.value
        return CodebaseIntelligence.analyzeProject(
            project = state.activeProject,
            files = state.files,
            memory = state.projectMemory,
            issues = state.workspaceIssues
        )
    }

    fun openProjectMemoryDialog() {
        _uiState.value = _uiState.value.copy(isMemoryDialogOpen = true)
    }

    fun closeProjectMemoryDialog() {
        _uiState.value = _uiState.value.copy(isMemoryDialogOpen = false)
    }

    fun saveProjectMemory(
        techStack: String,
        architectureNotes: String,
        conventions: String,
        pinnedFacts: String
    ) {
        val projId = _uiState.value.activeProject?.id ?: return
        viewModelScope.launch {
            repository.saveProjectMemory(projId, techStack, architectureNotes, conventions, pinnedFacts)
        }
    }

    fun openFileHistoryDialog() {
        _uiState.value.activeFile?.let { observeFileHistoryFor(it.id) }
        _uiState.value = _uiState.value.copy(isFileHistoryDialogOpen = true)
    }

    fun closeFileHistoryDialog() {
        _uiState.value = _uiState.value.copy(isFileHistoryDialogOpen = false)
    }

    fun restoreFileHistoryVersion(historyId: Long) {
        viewModelScope.launch {
            repository.restoreFileVersion(historyId).onSuccess { updated ->
                _uiState.value = _uiState.value.copy(
                    activeFile = updated,
                    currentEditorText = updated.content,
                    savedBaselineByFileId = _uiState.value.savedBaselineByFileId + (updated.id to updated.content),
                    lastSaveStatus = "Restored snapshot & saved"
                )
            }
        }
    }

    fun openTrashDialog() {
        _uiState.value = _uiState.value.copy(isTrashDialogOpen = true)
    }

    fun closeTrashDialog() {
        _uiState.value = _uiState.value.copy(isTrashDialogOpen = false)
    }

    fun restoreTrashProject(deletedId: Long) {
        viewModelScope.launch {
            val res = repository.restoreDeletedProject(deletedId)
            res.onSuccess { restored ->
                _uiState.value = _uiState.value.copy(
                    isTrashDialogOpen = false,
                    dashboardStatusMessage = "Restored project '${restored.name}'",
                    currentTab = NavigationTab.EXPLORER
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    dashboardStatusMessage = "Restore failed: ${err.message}"
                )
            }
        }
    }

    fun purgeTrashProject(deletedId: Long) {
        viewModelScope.launch { repository.permanentlyDeleteTrashItem(deletedId) }
    }

    fun openDeploymentDialog() {
        _uiState.value = _uiState.value.copy(isDeploymentDialogOpen = true, deploymentStatusMessage = null)
    }

    fun closeDeploymentDialog() {
        _uiState.value = _uiState.value.copy(isDeploymentDialogOpen = false)
    }

    fun currentDeploymentSummary(): DeploymentSummary {
        val state = _uiState.value
        return DeploymentEngine.inspectDeploymentReadiness(
            projectName = state.activeProject?.name ?: "Lereon Workspace",
            files = state.files
        )
    }

    fun shareWebDist(context: Context) {
        val projectName = _uiState.value.activeProject?.name ?: "LereonWeb"
        val res = DeploymentEngine.shareWebDistZip(context, _uiState.value.files, projectName)
        _uiState.value = _uiState.value.copy(
            deploymentStatusMessage = res.getOrElse { "Web deploy failed: ${it.message}" }
        )
    }

    fun shareWebIdeForPc(context: Context) {
        val projectName = _uiState.value.activeProject?.name ?: "LereonWeb"
        val res = DeploymentEngine.shareWebIdeBundleZip(context, _uiState.value.files, projectName)
        _uiState.value = _uiState.value.copy(
            deploymentStatusMessage = res.getOrElse { "Web IDE export failed: ${it.message}" }
        )
    }

    fun openWebIdePreview() {
        _uiState.value = _uiState.value.copy(isWebIdePreviewOpen = true)
    }

    fun closeWebIdePreview() {
        _uiState.value = _uiState.value.copy(isWebIdePreviewOpen = false)
    }

    fun shareInstalledApk(context: Context) {
        val res = DeploymentEngine.exportBaseApkAndShare(context)
        _uiState.value = _uiState.value.copy(
            deploymentStatusMessage = res.getOrElse { "APK share failed: ${it.message}" }
        )
    }

    fun importDeviceFilesFromUris(context: Context, uris: List<android.net.Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val imported = uris.mapNotNull { uri ->
                DeviceFileBridge.readSingleDocument(context, uri).getOrNull()
            }
            if (imported.isEmpty()) {
                _uiState.value = _uiState.value.copy(
                    dashboardStatusMessage = "Could not read editable text/code from selected file(s)."
                )
                return@launch
            }
            val res = repository.importDeviceFilesToActiveProject(imported)
            res.onSuccess { savedList ->
                savedList.firstOrNull()?.let { first -> selectFile(first) }
                _uiState.value = _uiState.value.copy(
                    dashboardStatusMessage = "Imported ${savedList.size} device file(s) with live auto-save",
                    lastSaveStatus = "Device-linked"
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    dashboardStatusMessage = "Device import failed: ${err.message}"
                )
            }
        }
    }

    fun importDeviceFolderFromTreeUri(context: Context, treeUri: android.net.Uri) {
        viewModelScope.launch {
            val treeRes = DeviceFileBridge.readDocumentTreeWithFolders(context, treeUri)
            treeRes.onSuccess { snapshot ->
                val res = repository.importDeviceTreeToNewProject(
                    folderName = snapshot.folderTitle,
                    importedFiles = snapshot.files,
                    treeUriString = treeUri.toString(),
                    emptyOrExtraFolderPaths = snapshot.folderPaths
                )
                res.onSuccess { created ->
                    _uiState.value = _uiState.value.copy(
                        dashboardStatusMessage = "Opened folder '${created.name}' (${snapshot.files.size} device-synced files)",
                        currentTab = NavigationTab.EXPLORER
                    )
                }.onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        dashboardStatusMessage = "Folder import failed: ${err.message}"
                    )
                }
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    dashboardStatusMessage = "Could not open folder: ${err.message}"
                )
            }
        }
    }

    fun refreshActiveProjectFromDeviceFolder(context: Context) {
        val project = _uiState.value.activeProject ?: return
        val treeUriStr = project.deviceTreeUri
        if (treeUriStr.isBlank()) {
            _uiState.value = _uiState.value.copy(
                dashboardStatusMessage = "This workspace is not linked to a device folder yet."
            )
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRefreshingDeviceFolder = true)
            val treeUri = android.net.Uri.parse(treeUriStr)
            val treeRes = DeviceFileBridge.readDocumentTreeWithFolders(context, treeUri)
            treeRes.onSuccess { snapshot ->
                val res = repository.refreshProjectFromDeviceFiles(
                    projectId = project.id,
                    importedFiles = snapshot.files,
                    folderPaths = snapshot.folderPaths
                )
                res.onSuccess { updatedCount ->
                    val currentActive = _uiState.value.activeFile
                    val refreshedActive = currentActive?.let { repository.getFileById(it.id) }
                    _uiState.value = _uiState.value.copy(
                        isRefreshingDeviceFolder = false,
                        activeFile = refreshedActive ?: currentActive,
                        currentEditorText = refreshedActive?.content ?: _uiState.value.currentEditorText,
                        savedBaselineByFileId = if (refreshedActive != null) {
                            _uiState.value.savedBaselineByFileId + (refreshedActive.id to refreshedActive.content)
                        } else {
                            _uiState.value.savedBaselineByFileId
                        },
                        dashboardStatusMessage = "Synced from device folder ($updatedCount file(s) updated)",
                        lastSaveStatus = "Synced from device"
                    )
                }.onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isRefreshingDeviceFolder = false,
                        dashboardStatusMessage = "Device refresh failed: ${err.message}"
                    )
                }
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isRefreshingDeviceFolder = false,
                    dashboardStatusMessage = "Device permission lost or unavailable: ${err.message}"
                )
            }
        }
    }

    fun linkActiveFileToDeviceUri(context: Context, uri: android.net.Uri) {
        val active = _uiState.value.activeFile ?: return
        val content = _uiState.value.currentEditorText
        viewModelScope.launch {
            DeviceFileBridge.takePersistableReadWrite(context, uri)
            val wrote = DeviceFileBridge.writeTextToUri(context, uri.toString(), content)
            if (wrote) {
                repository.linkFileToDeviceUri(active.id, uri.toString())
                _uiState.value = _uiState.value.copy(
                    activeFile = active.copy(deviceUri = uri.toString()),
                    lastSaveStatus = "Linked & saved to device file"
                )
            }
        }
    }

    fun importProjectZipFromUri(context: Context, uri: android.net.Uri) {
        viewModelScope.launch {
            val parsed = ZipExporter.importZipFromUri(context, uri)
            parsed.onSuccess { (name, entries) ->
                val res = repository.importFilesToNewProject(
                    projectName = name,
                    description = "Imported from ZIP archive",
                    entries = entries
                )
                res.onSuccess { created ->
                    _uiState.value = _uiState.value.copy(
                        dashboardStatusMessage = "Imported ZIP '${created.name}' (${entries.size} files)",
                        deploymentStatusMessage = "Imported '${created.name}' cleanly!",
                        isDeploymentDialogOpen = false,
                        currentTab = NavigationTab.EXPLORER
                    )
                }.onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        dashboardStatusMessage = "Import failed: ${err.message}"
                    )
                }
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    dashboardStatusMessage = "ZIP error: ${err.message}"
                )
            }
        }
    }

    fun openGitHubModal() {
        _uiState.value = _uiState.value.copy(isGitHubModalOpen = true, githubStatusMessage = null)
    }

    fun closeGitHubModal() {
        _uiState.value = _uiState.value.copy(isGitHubModalOpen = false)
    }

    fun cloneGitHubRepo(fullName: String, branch: String) {
        val token = _uiState.value.settings.githubAccessToken
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLinkingGitHub = true, githubStatusMessage = "Cloning $fullName@$branch...")
            val cloneRes = GitHubService.cloneRepositoryFiles(token, fullName, branch)
            cloneRes.onSuccess { entries ->
                val repoName = fullName.substringAfterLast('/').ifBlank { "GitHubRepo" }
                val projRes = repository.importFilesToNewProject(
                    projectName = repoName,
                    description = "Cloned from GitHub $fullName ($branch)",
                    entries = entries
                )
                projRes.onSuccess { created ->
                    _uiState.value = _uiState.value.copy(
                        isLinkingGitHub = false,
                        isGitHubModalOpen = false,
                        githubStatusMessage = "Cloned $fullName (${entries.size} files)",
                        dashboardStatusMessage = "Cloned '${created.name}' from GitHub",
                        currentTab = NavigationTab.EXPLORER
                    )
                }.onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLinkingGitHub = false,
                        githubStatusMessage = "Clone import error: ${err.message}"
                    )
                }
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isLinkingGitHub = false,
                    githubStatusMessage = "GitHub clone failed: ${err.message}"
                )
            }
        }
    }

    fun createGitHubRepo(name: String, description: String, privateRepo: Boolean) {
        val token = _uiState.value.settings.githubAccessToken
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLinkingGitHub = true)
            val res = GitHubService.createRepository(token, name, description, privateRepo)
            res.onSuccess { created ->
                _uiState.value = _uiState.value.copy(
                    isLinkingGitHub = false,
                    githubRepos = listOf(created) + _uiState.value.githubRepos,
                    githubStatusMessage = "Created repo ${created.fullName}"
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isLinkingGitHub = false,
                    githubStatusMessage = "Create failed: ${err.message}"
                )
            }
        }
    }

    fun pushFileToGitHub(file: FileEntity, fullName: String) {
        val token = _uiState.value.settings.githubAccessToken
        val branch = _uiState.value.currentBranchName.ifBlank { "main" }
        viewModelScope.launch {
            val res = GitHubService.pushFileToRepo(
                token = token,
                fullName = fullName,
                branch = branch,
                path = file.path,
                content = file.content,
                commitMessage = "Update ${file.path} from Lereon Studio"
            )
            appendTerminalLine(
                TerminalLine(
                    res.getOrElse { "GitHub push failed: ${it.message}" },
                    if (res.isSuccess) TerminalLineType.SUCCESS else TerminalLineType.ERROR
                )
            )
        }
    }

    fun generateReadmeFile() {
        val projName = _uiState.value.activeProject?.name ?: "Lereon Project"
        val readme = GitHubService.generateReadmeContent(projName, _uiState.value.files)
        viewModelScope.launch {
            repository.writeOrCreateFileByPath("README.md", readme).onSuccess { entity ->
                selectFile(entity)
                appendTerminalLine(TerminalLine("Generated README.md for '$projName'", TerminalLineType.SUCCESS))
            }
        }
    }

    // --- Legal Policy Dialog ---
    fun openLegalDialog(tab: LegalPolicyTab = LegalPolicyTab.PRIVACY) {
        _uiState.value = _uiState.value.copy(
            isLegalDialogOpen = true,
            legalDialogInitialTab = tab
        )
    }

    fun closeLegalDialog() {
        _uiState.value = _uiState.value.copy(isLegalDialogOpen = false)
    }

    // --- Advanced AI Code Copilot (Completion, Bug Audit & Fix, Natural Language Generation) ---
    fun toggleCopilotDrawer(forceOpen: Boolean? = null) {
        val targetOpen = forceOpen ?: !_uiState.value.isCopilotDrawerOpen
        val active = _uiState.value.activeFile
        val diagnostics = if (targetOpen && active != null) {
            CopilotEngine.detectLocalBugs(active, _uiState.value.currentEditorText)
        } else {
            _uiState.value.copilotDiagnostics
        }
        _uiState.value = _uiState.value.copy(
            isCopilotDrawerOpen = targetOpen,
            copilotError = null,
            copilotDiagnostics = diagnostics
        )
    }

    fun updateCopilotPrompt(input: String) {
        _uiState.value = _uiState.value.copy(copilotPromptInput = input)
    }

    fun requestCopilotCompletion() {
        val state = _uiState.value
        val active = state.activeFile ?: return
        copilotJob?.cancel()
        copilotJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isCopilotBusy = true,
                copilotModeLabel = "Completing ${active.language.displayName}...",
                copilotError = null
            )
            val res = CopilotEngine.requestSmartCompletion(
                activeFile = active,
                currentCode = state.currentEditorText,
                workspaceFiles = state.files,
                settings = state.settings,
                memory = state.projectMemory
            )
            res.onSuccess { completion ->
                _uiState.value = _uiState.value.copy(
                    isCopilotBusy = false,
                    copilotModeLabel = "",
                    copilotCompletion = completion
                )
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.value = _uiState.value.copy(
                    isCopilotBusy = false,
                    copilotModeLabel = "",
                    copilotError = err.message ?: "Copilot completion failed."
                )
            }
        }
    }

    fun acceptCopilotCompletion() {
        val comp = _uiState.value.copilotCompletion ?: return
        val current = _uiState.value.currentEditorText
        val separator = if (current.isNotEmpty() && !current.endsWith("\n")) "\n" else ""
        onEditorTextChange(current + separator + comp.completionText, recordUndo = true)
        _uiState.value = _uiState.value.copy(copilotCompletion = null)
    }

    fun dismissCopilotCompletion() {
        _uiState.value = _uiState.value.copy(copilotCompletion = null)
    }

    fun runCopilotBugScan(deepAiScan: Boolean = true) {
        val state = _uiState.value
        val active = state.activeFile ?: return
        val local = CopilotEngine.detectLocalBugs(active, state.currentEditorText)
        _uiState.value = _uiState.value.copy(copilotDiagnostics = local, copilotError = null)
        if (!deepAiScan) return

        copilotJob?.cancel()
        copilotJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isCopilotBusy = true,
                copilotModeLabel = "Auditing ${active.name} for bugs...",
                copilotError = null
            )
            val res = CopilotEngine.requestAiBugAuditAndFixes(
                activeFile = active,
                currentCode = _uiState.value.currentEditorText,
                workspaceFiles = state.files,
                settings = state.settings,
                memory = state.projectMemory
            )
            res.onSuccess { aiBugs ->
                val merged = (aiBugs + local).distinctBy { "${it.lineNumber}:${it.title}" }
                _uiState.value = _uiState.value.copy(
                    isCopilotBusy = false,
                    copilotModeLabel = "",
                    copilotDiagnostics = merged
                )
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.value = _uiState.value.copy(
                    isCopilotBusy = false,
                    copilotModeLabel = "",
                    copilotError = err.message ?: "AI bug scan failed."
                )
            }
        }
    }

    fun applyCopilotBugFix(diagnostic: CopilotBugDiagnostic) {
        val active = _uiState.value.activeFile ?: return
        if (diagnostic.fixedCode.isNotBlank()) {
            onEditorTextChange(diagnostic.fixedCode, recordUndo = true)
            _uiState.value = _uiState.value.copy(
                copilotDiagnostics = _uiState.value.copilotDiagnostics.filterNot { it.id == diagnostic.id },
                targetEditorLine = diagnostic.lineNumber,
                lastSaveStatus = "Copilot fix applied & saved"
            )
            return
        }

        copilotJob?.cancel()
        copilotJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isCopilotBusy = true,
                copilotModeLabel = "Fixing L${diagnostic.lineNumber}...",
                copilotError = null
            )
            val res = CopilotEngine.requestTargetedBugFix(
                activeFile = active,
                currentCode = _uiState.value.currentEditorText,
                diagnostic = diagnostic,
                settings = _uiState.value.settings
            )
            res.onSuccess { updatedCode ->
                onEditorTextChange(updatedCode, recordUndo = true)
                _uiState.value = _uiState.value.copy(
                    isCopilotBusy = false,
                    copilotModeLabel = "",
                    copilotDiagnostics = _uiState.value.copilotDiagnostics.filterNot { it.id == diagnostic.id },
                    targetEditorLine = diagnostic.lineNumber,
                    lastSaveStatus = "Copilot fixed & auto-saved"
                )
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.value = _uiState.value.copy(
                    isCopilotBusy = false,
                    copilotModeLabel = "",
                    copilotError = err.message ?: "Could not apply Copilot fix."
                )
            }
        }
    }

    fun runCopilotGenerate(customPrompt: String? = null) {
        val state = _uiState.value
        val active = state.activeFile ?: return
        val prompt = (customPrompt ?: state.copilotPromptInput).trim()
        if (prompt.isBlank()) return

        copilotJob?.cancel()
        copilotJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isCopilotBusy = true,
                copilotModeLabel = "Generating ${active.language.displayName}...",
                copilotError = null,
                copilotGeneration = null
            )
            val res = CopilotEngine.generateFromNaturalPrompt(
                userRequest = prompt,
                activeFile = active,
                currentCode = state.currentEditorText,
                workspaceFiles = state.files,
                settings = state.settings,
                memory = state.projectMemory
            )
            res.onSuccess { gen ->
                _uiState.value = _uiState.value.copy(
                    isCopilotBusy = false,
                    copilotModeLabel = "",
                    copilotGeneration = gen
                )
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.value = _uiState.value.copy(
                    isCopilotBusy = false,
                    copilotModeLabel = "",
                    copilotError = err.message ?: "Code generation failed."
                )
            }
        }
    }

    fun applyCopilotGeneration(replaceWholeFile: Boolean) {
        val gen = _uiState.value.copilotGeneration ?: return
        val updated = if (replaceWholeFile) {
            gen.code
        } else {
            val current = _uiState.value.currentEditorText
            val sep = if (current.isNotEmpty() && !current.endsWith("\n")) "\n\n" else ""
            current + sep + gen.code
        }
        onEditorTextChange(updated, recordUndo = true)
        _uiState.value = _uiState.value.copy(
            copilotGeneration = null,
            copilotPromptInput = "",
            lastSaveStatus = "Copilot code saved to device"
        )
    }

    fun dismissCopilotGeneration() {
        _uiState.value = _uiState.value.copy(copilotGeneration = null)
    }

    // -------------------------------------------------------------------------
    // Floating AI Companion Actions
    // -------------------------------------------------------------------------

    fun toggleCompanionExpanded() {
        val curr = _uiState.value
        val comp = curr.companionState
        val nextExpanded = if (comp.isHidden) true else !comp.isExpanded
        _uiState.value = curr.copy(
            companionState = comp.copy(
                isHidden = false,
                isExpanded = nextExpanded,
                errorMessage = null
            )
        )
    }

    fun minimizeCompanion() {
        val curr = _uiState.value
        _uiState.value = curr.copy(
            companionState = curr.companionState.copy(isExpanded = false)
        )
    }

    fun hideCompanion() {
        val curr = _uiState.value
        _uiState.value = curr.copy(
            companionState = curr.companionState.copy(
                isHidden = true,
                isExpanded = false
            )
        )
    }

    fun restoreCompanion() {
        val curr = _uiState.value
        _uiState.value = curr.copy(
            companionState = curr.companionState.copy(
                isHidden = false,
                reactionPulseId = curr.companionState.reactionPulseId + 1L
            )
        )
    }

    fun updateCompanionPosition(xFraction: Float, yFraction: Float) {
        val (clampedX, clampedY) = CompanionContextBuilder.clampFractionPosition(xFraction, yFraction)
        val curr = _uiState.value
        _uiState.value = curr.copy(
            companionState = curr.companionState.copy(
                offsetXFraction = clampedX,
                offsetYFraction = clampedY
            )
        )
    }

    fun toggleCompanionContextAccess(enabled: Boolean) {
        val curr = _uiState.value
        _uiState.value = curr.copy(
            companionState = curr.companionState.copy(allowContextAccess = enabled)
        )
    }

    fun setCompanionContextMode(mode: CompanionContextMode) {
        val curr = _uiState.value
        _uiState.value = curr.copy(
            companionState = curr.companionState.copy(contextMode = mode)
        )
    }

    fun clearCompanionChat() {
        companionJob?.cancel()
        companionJob = null
        val curr = _uiState.value
        _uiState.value = curr.copy(
            companionState = curr.companionState.copy(
                isResponding = false,
                errorMessage = null,
                messages = listOf(
                    CompanionMessage(
                        id = "companion_welcome",
                        sender = MessageSender.AI,
                        text = "Ready to assist across coding and 3D scene creation. Turn on Share Context above whenever you want me to inspect your active file or diagnostics."
                    )
                )
            )
        )
    }

    fun sendCompanionMessage(prompt: String) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank()) return

        val state = _uiState.value
        val comp = state.companionState

        if (!CompanionContextBuilder.hasAnyConfiguredProvider(state.settings)) {
            val userMsg = CompanionMessage(sender = MessageSender.USER, text = cleanPrompt)
            val setupReply = CompanionMessage(
                sender = MessageSender.AI,
                text = "No AI provider is configured yet. Tap Setup above to add your Gemini, Anthropic, OpenAI, Groq, OpenRouter, or Ollama key in Settings -> AI Models.",
                isError = true
            )
            _uiState.value = state.copy(
                companionState = comp.copy(
                    isProviderMissing = true,
                    isResponding = false,
                    messages = comp.messages + userMsg + setupReply,
                    errorMessage = "AI provider setup required",
                    reactionPulseId = comp.reactionPulseId + 1L
                )
            )
            return
        }

        val isLocalOllama = state.settings.aiProviderEnum == AiProvider.OLLAMA
        if (!state.syncStatus.isOnline && !isLocalOllama) {
            val userMsg = CompanionMessage(sender = MessageSender.USER, text = cleanPrompt)
            val offlineReply = CompanionMessage(
                sender = MessageSender.AI,
                text = "You appear to be offline. Reconnect to the internet or switch to a local Ollama endpoint in Settings to chat.",
                isError = true
            )
            _uiState.value = state.copy(
                companionState = comp.copy(
                    isResponding = false,
                    messages = comp.messages + userMsg + offlineReply,
                    errorMessage = "Device offline",
                    reactionPulseId = comp.reactionPulseId + 1L
                )
            )
            return
        }

        val userMsg = CompanionMessage(sender = MessageSender.USER, text = cleanPrompt)
        val streamingId = java.util.UUID.randomUUID().toString()
        _uiState.value = state.copy(
            companionState = comp.copy(
                isProviderMissing = false,
                isResponding = true,
                errorMessage = null,
                messages = comp.messages + userMsg,
                reactionPulseId = comp.reactionPulseId + 1L
            )
        )

        companionJob?.cancel()
        companionJob = viewModelScope.launch {
            try {
                val snap = _uiState.value
                val allowCtx = snap.companionState.allowContextAccess
                val contextFiles = if (allowCtx) repository.getAllSourceFilesSnapshot() else emptyList()
                val contextActiveFile = if (allowCtx) snap.activeFile else null
                val contextIssues = if (allowCtx) snap.workspaceIssues else emptyList()
                val contextProject = if (allowCtx) snap.activeProject else null

                val systemPrompt = CompanionContextBuilder.buildCompanionSystemPrompt(
                    allowContextAccess = allowCtx,
                    contextMode = snap.companionState.contextMode,
                    currentTab = snap.currentTab,
                    activeFile = contextActiveFile,
                    files = contextFiles,
                    issues = contextIssues,
                    project = contextProject
                )

                val result = AiRouterEngine.dispatchWithTelemetryAndFallback(
                    role = snap.selectedAgentRole,
                    settings = snap.settings,
                    userPrompt = cleanPrompt,
                    systemContext = systemPrompt,
                    onChunk = { partialRaw ->
                        val preview = AiAgentEngine.formatResponseForDisplay(partialRaw).ifBlank { partialRaw }
                        val latestState = _uiState.value
                        val latestComp = latestState.companionState
                        val list = latestComp.messages
                        val idx = list.indexOfFirst { it.id == streamingId }
                        val streamingMsg = CompanionMessage(
                            id = streamingId,
                            sender = MessageSender.AI,
                            text = preview
                        )
                        val updatedList = if (idx >= 0) {
                            list.toMutableList().apply { set(idx, streamingMsg) }
                        } else {
                            list + streamingMsg
                        }
                        _uiState.value = latestState.copy(
                            companionState = latestComp.copy(messages = updatedList)
                        )
                    }
                )

                result.onSuccess { (rawText, _) ->
                    val allowCtx = _uiState.value.companionState.allowContextAccess
                    val parsedActions = if (allowCtx) AiAgentEngine.parseActions(rawText) else emptyList()
                    val executedActions = if (allowCtx && _uiState.value.settings.aiAutoApplyEnabled && parsedActions.isNotEmpty()) {
                        executeAgentActionsInternal(parsedActions, onlySafeFileAndOpen = true)
                    } else {
                        parsedActions
                    }
                    val formatted = AiAgentEngine.formatResponseForDisplay(rawText).ifBlank { rawText }
                    val latestState = _uiState.value
                    val latestComp = latestState.companionState
                    val list = latestComp.messages
                    val idx = list.indexOfFirst { it.id == streamingId }
                    val finalMsg = CompanionMessage(
                        id = streamingId,
                        sender = MessageSender.AI,
                        text = formatted,
                        actions = executedActions
                    )
                    val updatedList = if (idx >= 0) {
                        list.toMutableList().apply { set(idx, finalMsg) }
                    } else {
                        list + finalMsg
                    }
                    _uiState.value = latestState.copy(
                        companionState = latestComp.copy(
                            isResponding = false,
                            errorMessage = null,
                            messages = updatedList,
                            reactionPulseId = latestComp.reactionPulseId + 1L
                        )
                    )
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    val safeError = SecurityEngine.redactSecrets(err.message ?: "Failed to reach AI provider")
                    val latestState = _uiState.value
                    val latestComp = latestState.companionState
                    val filtered = latestComp.messages.filterNot { it.id == streamingId }
                    val errorMsg = CompanionMessage(
                        sender = MessageSender.AI,
                        text = "Unable to respond: $safeError",
                        isError = true
                    )
                    _uiState.value = latestState.copy(
                        companionState = latestComp.copy(
                            isResponding = false,
                            errorMessage = safeError,
                            messages = filtered + errorMsg,
                            reactionPulseId = latestComp.reactionPulseId + 1L
                        )
                    )
                }
            } catch (ce: CancellationException) {
                val latestState = _uiState.value
                _uiState.value = latestState.copy(
                    companionState = latestState.companionState.copy(isResponding = false)
                )
                throw ce
            }
        }
    }

    fun applyCompanionAction(messageId: String, actionId: String) {
        viewModelScope.launch {
            val comp = _uiState.value.companionState
            if (!comp.allowContextAccess) return@launch
            val msg = comp.messages.find { it.id == messageId } ?: return@launch
            val targetAction = msg.actions.find { it.id == actionId } ?: return@launch
            val ok = performSingleAgentAction(targetAction)
            val latestComp = _uiState.value.companionState
            val updatedMessages = latestComp.messages.map { m ->
                if (m.id == messageId) {
                    m.copy(actions = m.actions.map { a ->
                        if (a.id == actionId) a.copy(applied = ok) else a
                    })
                } else m
            }
            _uiState.value = _uiState.value.copy(
                companionState = latestComp.copy(
                    messages = updatedMessages,
                    reactionPulseId = latestComp.reactionPulseId + 1L
                )
            )
        }
    }

    class Factory(
        private val application: Application,
        private val databaseId: String
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CodeStudioViewModel(application, databaseId) as T
        }
    }
}

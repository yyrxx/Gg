package com.example.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.config.AppStrings
import com.example.config.DevOpsStrings
import com.example.data.ArtifactManager
import com.example.data.CorruptArtifactException
import com.example.data.GitHubDevOpsRepository
import com.example.data.GitHubErrorMapper
import com.example.data.GitHubRepository
import com.example.data.InsufficientStorageException
import com.example.model.ArtifactDownloadState
import com.example.model.ArtifactInfo
import com.example.model.DevOpsTab
import com.example.model.GitHubBranch
import com.example.model.GitHubPagesInfo
import com.example.model.GitHubRepo
import com.example.model.RepoSecretItem
import com.example.model.RepoVariableItem
import com.example.model.WorkflowJobInfo
import com.example.model.WorkflowRunInfo
import com.example.model.WorkflowValidationReport
import com.example.utils.BuildNotificationHelper
import com.example.utils.DomainDnsHelper
import com.example.utils.WorkflowInspector
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class PendingCnameOverwrite(
    val newDomain: String,
    val existingValue: String?,
    val existingSha: String?
)

data class PagesUiState(
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isRepoEmpty: Boolean = false,
    val branches: List<GitHubBranch> = emptyList(),
    val info: GitHubPagesInfo? = null,
    val pendingCnameOverwrite: PendingCnameOverwrite? = null,
    val errorMessage: String? = null,
    val statusMessage: String? = null
)

data class ActionsUiState(
    val isLoading: Boolean = false,
    val isDispatching: Boolean = false,
    val isPolling: Boolean = false,
    val isMovingWorkflow: Boolean = false,
    val validationReport: WorkflowValidationReport? = null,
    val runs: List<WorkflowRunInfo> = emptyList(),
    val selectedRun: WorkflowRunInfo? = null,
    val selectedRunJobs: List<WorkflowJobInfo> = emptyList(),
    val selectedRunArtifacts: List<ArtifactInfo> = emptyList(),
    val downloadState: ArtifactDownloadState = ArtifactDownloadState.Idle,
    val infoNotice: String? = null,
    val errorMessage: String? = null,
    val statusMessage: String? = null
)

data class SecretsUiState(
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val secrets: List<RepoSecretItem> = emptyList(),
    val variables: List<RepoVariableItem> = emptyList(),
    val errorMessage: String? = null,
    val statusMessage: String? = null
)

class RepoDevOpsViewModel(
    private val coreRepo: GitHubRepository,
    private val devOpsRepo: GitHubDevOpsRepository,
    private val artifactManager: ArtifactManager,
    private val appContext: Context
) : ViewModel() {

    private val _repo = MutableStateFlow<GitHubRepo?>(null)
    val repo: StateFlow<GitHubRepo?> = _repo.asStateFlow()

    private val _activeTab = MutableStateFlow(DevOpsTab.PAGES)
    val activeTab: StateFlow<DevOpsTab> = _activeTab.asStateFlow()

    private val _pagesState = MutableStateFlow(PagesUiState())
    val pagesState: StateFlow<PagesUiState> = _pagesState.asStateFlow()

    private val _actionsState = MutableStateFlow(ActionsUiState())
    val actionsState: StateFlow<ActionsUiState> = _actionsState.asStateFlow()

    private val _secretsState = MutableStateFlow(SecretsUiState())
    val secretsState: StateFlow<SecretsUiState> = _secretsState.asStateFlow()

    private var pollingJob: Job? = null
    private var selectedWorkflowPath: String? = null
    private val notifiedTerminalRuns = mutableSetOf<Long>()

    fun updateRepo(updated: GitHubRepo) {
        if (_repo.value?.id == updated.id) {
            _repo.value = updated
        }
    }

    fun openRepo(
        targetRepo: GitHubRepo,
        initialTab: DevOpsTab,
        appStrings: AppStrings,
        devOpsStrings: DevOpsStrings,
        isArabic: Boolean,
        focusRunId: Long? = null
    ) {
        val repoChanged = _repo.value?.fullName != targetRepo.fullName
        _repo.value = targetRepo
        _activeTab.value = initialTab

        if (repoChanged) {
            stopPolling()
            selectedWorkflowPath = null
            _pagesState.value = PagesUiState()
            _actionsState.value = ActionsUiState()
            _secretsState.value = SecretsUiState()
        }

        artifactManager.cleanupOldArtifacts()
        when (initialTab) {
            DevOpsTab.PAGES -> loadPages(appStrings)
            DevOpsTab.ACTIONS -> loadActionsOverview(appStrings, devOpsStrings, isArabic, focusRunId)
            DevOpsTab.SECRETS -> loadSecretsAndVariables(appStrings)
        }
    }

    fun selectTab(
        tab: DevOpsTab,
        appStrings: AppStrings,
        devOpsStrings: DevOpsStrings,
        isArabic: Boolean
    ) {
        _activeTab.value = tab
        when (tab) {
            DevOpsTab.PAGES -> if (_pagesState.value.info == null && !_pagesState.value.isLoading) {
                loadPages(appStrings)
            }
            DevOpsTab.ACTIONS -> if (_actionsState.value.validationReport == null && !_actionsState.value.isLoading) {
                loadActionsOverview(appStrings, devOpsStrings, isArabic)
            }
            DevOpsTab.SECRETS -> if (_secretsState.value.secrets.isEmpty() && _secretsState.value.variables.isEmpty() && !_secretsState.value.isLoading) {
                loadSecretsAndVariables(appStrings)
            }
        }
    }

    fun clearMessages() {
        _pagesState.update { it.copy(errorMessage = null, statusMessage = null) }
        _actionsState.update { it.copy(errorMessage = null, statusMessage = null, infoNotice = null) }
        _secretsState.update { it.copy(errorMessage = null, statusMessage = null) }
    }

    // ───────── GitHub Pages ─────────

    fun loadPages(appStrings: AppStrings) {
        val currentRepo = _repo.value ?: return
        viewModelScope.launch {
            _pagesState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val branches = coreRepo.fetchBranches(currentRepo.ownerLogin, currentRepo.name)
                val branchName = branches.firstOrNull { it.name == currentRepo.defaultBranch }?.name
                    ?: branches.firstOrNull()?.name
                    ?: currentRepo.defaultBranch
                val tree = coreRepo.fetchFullTree(currentRepo.ownerLogin, currentRepo.name, branchName)
                val info = devOpsRepo.fetchPagesInfo(currentRepo.ownerLogin, currentRepo.name, branchName)
                _pagesState.update {
                    it.copy(
                        isLoading = false,
                        isRepoEmpty = tree.isEmpty(),
                        branches = branches,
                        info = info
                    )
                }
            } catch (e: Exception) {
                _pagesState.update {
                    it.copy(isLoading = false, errorMessage = GitHubErrorMapper.map(e, appStrings))
                }
            }
        }
    }

    fun enableOrUpdatePages(
        buildType: String,
        branch: String,
        path: String,
        appStrings: AppStrings,
        devOpsStrings: DevOpsStrings
    ) {
        val currentRepo = _repo.value ?: return
        val currentlyEnabled = _pagesState.value.info?.isEnabled == true
        viewModelScope.launch {
            _pagesState.update { it.copy(isSaving = true, errorMessage = null, statusMessage = null) }
            try {
                if (currentlyEnabled) {
                    devOpsRepo.updatePagesSource(currentRepo.ownerLogin, currentRepo.name, buildType, branch, path)
                } else {
                    devOpsRepo.enablePages(currentRepo.ownerLogin, currentRepo.name, buildType, branch, path)
                }
                val updated = devOpsRepo.fetchPagesInfo(currentRepo.ownerLogin, currentRepo.name, branch)
                _pagesState.update {
                    it.copy(
                        isSaving = false,
                        info = updated,
                        statusMessage = if (currentlyEnabled) devOpsStrings.pagesUpdatedToast else devOpsStrings.pagesEnabledToast
                    )
                }
            } catch (e: Exception) {
                _pagesState.update {
                    it.copy(isSaving = false, errorMessage = GitHubErrorMapper.map(e, appStrings))
                }
            }
        }
    }

    fun disablePages(appStrings: AppStrings, devOpsStrings: DevOpsStrings) {
        val currentRepo = _repo.value ?: return
        viewModelScope.launch {
            _pagesState.update { it.copy(isSaving = true, errorMessage = null, statusMessage = null) }
            try {
                devOpsRepo.disablePages(currentRepo.ownerLogin, currentRepo.name)
                val updated = devOpsRepo.fetchPagesInfo(currentRepo.ownerLogin, currentRepo.name, currentRepo.defaultBranch)
                _pagesState.update {
                    it.copy(
                        isSaving = false,
                        info = updated,
                        statusMessage = devOpsStrings.pagesDisabledToast
                    )
                }
            } catch (e: Exception) {
                _pagesState.update {
                    it.copy(isSaving = false, errorMessage = GitHubErrorMapper.map(e, appStrings))
                }
            }
        }
    }

    fun addNoJekyll(appStrings: AppStrings, devOpsStrings: DevOpsStrings) {
        val currentRepo = _repo.value ?: return
        val branch = _pagesState.value.info?.source?.branch ?: currentRepo.defaultBranch
        viewModelScope.launch {
            _pagesState.update { it.copy(isSaving = true, errorMessage = null, statusMessage = null) }
            try {
                devOpsRepo.addNoJekyllFile(currentRepo.ownerLogin, currentRepo.name, branch)
                val updated = devOpsRepo.fetchPagesInfo(currentRepo.ownerLogin, currentRepo.name, branch)
                _pagesState.update {
                    it.copy(
                        isSaving = false,
                        info = updated,
                        statusMessage = devOpsStrings.pagesNoJekyllAdded
                    )
                }
            } catch (e: Exception) {
                _pagesState.update {
                    it.copy(isSaving = false, errorMessage = GitHubErrorMapper.map(e, appStrings))
                }
            }
        }
    }

    /**
     * Requests binding a custom domain. Never overwrites an existing CNAME file silently:
     * if a CNAME already exists with a different value, emits [PendingCnameOverwrite] for confirmation.
     */
    fun requestCustomDomainUpdate(
        rawDomain: String,
        appStrings: AppStrings,
        devOpsStrings: DevOpsStrings
    ) {
        val currentRepo = _repo.value ?: return
        val normalized = DomainDnsHelper.normalizeDomain(rawDomain)
        if (normalized.isNotBlank() && !DomainDnsHelper.isValidDomain(normalized)) {
            _pagesState.update { it.copy(errorMessage = devOpsStrings.pagesCustomDomainInvalid) }
            return
        }
        val branch = _pagesState.value.info?.source?.branch ?: currentRepo.defaultBranch
        viewModelScope.launch {
            _pagesState.update { it.copy(isSaving = true, errorMessage = null, statusMessage = null) }
            try {
                if (normalized.isNotBlank()) {
                    val cnameCheck = devOpsRepo.checkCnameFile(currentRepo.ownerLogin, currentRepo.name, branch)
                    if (cnameCheck.exists && cnameCheck.existingValue != normalized) {
                        _pagesState.update {
                            it.copy(
                                isSaving = false,
                                pendingCnameOverwrite = PendingCnameOverwrite(
                                    newDomain = normalized,
                                    existingValue = cnameCheck.existingValue,
                                    existingSha = cnameCheck.sha
                                )
                            )
                        }
                        return@launch
                    }
                    devOpsRepo.writeCnameFile(currentRepo.ownerLogin, currentRepo.name, branch, normalized, cnameCheck.sha)
                    devOpsRepo.updatePagesCustomDomain(currentRepo.ownerLogin, currentRepo.name, normalized)
                } else {
                    devOpsRepo.deleteCnameFile(currentRepo.ownerLogin, currentRepo.name, branch)
                    devOpsRepo.updatePagesCustomDomain(currentRepo.ownerLogin, currentRepo.name, null)
                }
                val updated = devOpsRepo.fetchPagesInfo(currentRepo.ownerLogin, currentRepo.name, branch)
                _pagesState.update {
                    it.copy(isSaving = false, info = updated, statusMessage = devOpsStrings.pagesCustomDomainUpdated)
                }
            } catch (e: Exception) {
                _pagesState.update {
                    it.copy(isSaving = false, errorMessage = GitHubErrorMapper.map(e, appStrings))
                }
            }
        }
    }

    fun confirmCnameOverwrite(appStrings: AppStrings, devOpsStrings: DevOpsStrings) {
        val currentRepo = _repo.value ?: return
        val pending = _pagesState.value.pendingCnameOverwrite ?: return
        val branch = _pagesState.value.info?.source?.branch ?: currentRepo.defaultBranch
        viewModelScope.launch {
            _pagesState.update { it.copy(isSaving = true, pendingCnameOverwrite = null, errorMessage = null) }
            try {
                devOpsRepo.writeCnameFile(
                    currentRepo.ownerLogin,
                    currentRepo.name,
                    branch,
                    pending.newDomain,
                    pending.existingSha
                )
                devOpsRepo.updatePagesCustomDomain(currentRepo.ownerLogin, currentRepo.name, pending.newDomain)
                val updated = devOpsRepo.fetchPagesInfo(currentRepo.ownerLogin, currentRepo.name, branch)
                _pagesState.update {
                    it.copy(isSaving = false, info = updated, statusMessage = devOpsStrings.pagesCustomDomainUpdated)
                }
            } catch (e: Exception) {
                _pagesState.update {
                    it.copy(isSaving = false, errorMessage = GitHubErrorMapper.map(e, appStrings))
                }
            }
        }
    }

    fun dismissCnameOverwrite() {
        _pagesState.update { it.copy(pendingCnameOverwrite = null) }
    }

    fun toggleHttpsEnforced(enforced: Boolean, appStrings: AppStrings) {
        val currentRepo = _repo.value ?: return
        val branch = _pagesState.value.info?.source?.branch ?: currentRepo.defaultBranch
        viewModelScope.launch {
            _pagesState.update { it.copy(isSaving = true, errorMessage = null) }
            try {
                devOpsRepo.setHttpsEnforced(currentRepo.ownerLogin, currentRepo.name, enforced)
                val updated = devOpsRepo.fetchPagesInfo(currentRepo.ownerLogin, currentRepo.name, branch)
                _pagesState.update { it.copy(isSaving = false, info = updated) }
            } catch (e: Exception) {
                _pagesState.update {
                    it.copy(isSaving = false, errorMessage = GitHubErrorMapper.map(e, appStrings))
                }
            }
        }
    }

    // ───────── GitHub Actions & APK Builds ─────────

    fun selectWorkflowFile(
        path: String,
        appStrings: AppStrings,
        devOpsStrings: DevOpsStrings,
        isArabic: Boolean
    ) {
        if (selectedWorkflowPath.equals(path, ignoreCase = true)) return
        selectedWorkflowPath = path
        loadActionsOverview(appStrings, devOpsStrings, isArabic)
    }

    fun loadActionsOverview(
        appStrings: AppStrings,
        devOpsStrings: DevOpsStrings,
        isArabic: Boolean,
        focusRunId: Long? = null
    ) {
        val currentRepo = _repo.value ?: return
        viewModelScope.launch {
            _actionsState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val tree = coreRepo.fetchFullTree(currentRepo.ownerLogin, currentRepo.name, currentRepo.defaultBranch)
                val availableWorkflows = WorkflowInspector.findWorkflowPaths(tree)
                val chosenWorkflowPath = when {
                    selectedWorkflowPath != null && availableWorkflows.any { it.equals(selectedWorkflowPath, ignoreCase = true) } ->
                        availableWorkflows.first { it.equals(selectedWorkflowPath, ignoreCase = true) }
                    availableWorkflows.isNotEmpty() -> availableWorkflows.first()
                    else -> null
                }
                selectedWorkflowPath = chosenWorkflowPath
                var wfContent: String? = null
                var wfSha: String? = null
                if (chosenWorkflowPath != null) {
                    runCatching {
                        val (content, dto) = coreRepo.fetchTextFile(
                            currentRepo.ownerLogin,
                            currentRepo.name,
                            currentRepo.defaultBranch,
                            chosenWorkflowPath
                        )
                        wfContent = content
                        wfSha = dto.sha
                    }
                }
                val report = WorkflowInspector.inspect(
                    treeItems = tree,
                    workflowContent = wfContent,
                    workflowSha = wfSha,
                    isArabic = isArabic,
                    selectedWorkflowPath = chosenWorkflowPath
                )
                val runs = runCatching {
                    devOpsRepo.fetchWorkflowRuns(currentRepo.ownerLogin, currentRepo.name, perPage = 20)
                }.getOrDefault(emptyList())

                val chosenRun = when {
                    focusRunId != null -> runs.firstOrNull { it.id == focusRunId } ?: runs.firstOrNull()
                    _actionsState.value.selectedRun != null -> runs.firstOrNull { it.id == _actionsState.value.selectedRun?.id } ?: runs.firstOrNull()
                    else -> runs.firstOrNull()
                }

                _actionsState.update {
                    it.copy(
                        isLoading = false,
                        validationReport = report,
                        runs = runs,
                        selectedRun = chosenRun
                    )
                }

                if (chosenRun != null) {
                    loadRunDetails(chosenRun.id, appStrings)
                    if (chosenRun.isActive) {
                        startPollingRun(currentRepo, chosenRun.id, appStrings, devOpsStrings)
                    }
                }
            } catch (e: Exception) {
                _actionsState.update {
                    it.copy(isLoading = false, errorMessage = GitHubErrorMapper.map(e, appStrings))
                }
            }
        }
    }

    fun moveMisplacedWorkflow(
        sourcePath: String,
        appStrings: AppStrings,
        devOpsStrings: DevOpsStrings,
        isArabic: Boolean
    ) {
        val currentRepo = _repo.value ?: return
        val targetPath = WorkflowInspector.targetPathForMisplaced(sourcePath)
        viewModelScope.launch {
            _actionsState.update { it.copy(isMovingWorkflow = true, errorMessage = null) }
            try {
                val tree = coreRepo.fetchFullTree(currentRepo.ownerLogin, currentRepo.name, currentRepo.defaultBranch)
                val item = tree.firstOrNull { it.path == sourcePath }
                    ?: throw IllegalStateException("File not found: $sourcePath")
                coreRepo.renameFile(
                    owner = currentRepo.ownerLogin,
                    repo = currentRepo.name,
                    branch = currentRepo.defaultBranch,
                    oldPath = sourcePath,
                    newPath = targetPath,
                    fileSha = item.sha,
                    commitMessage = "Move workflow to $targetPath"
                )
                selectedWorkflowPath = targetPath
                _actionsState.update {
                    it.copy(isMovingWorkflow = false, statusMessage = devOpsStrings.workflowMovedSuccess)
                }
                loadActionsOverview(appStrings, devOpsStrings, isArabic)
            } catch (e: Exception) {
                _actionsState.update {
                    it.copy(isMovingWorkflow = false, errorMessage = GitHubErrorMapper.map(e, appStrings))
                }
            }
        }
    }

    fun dispatchApkBuild(appStrings: AppStrings, devOpsStrings: DevOpsStrings) {
        val currentRepo = _repo.value ?: return
        val report = _actionsState.value.validationReport ?: return
        val fileName = report.workflowPath.takeIf { it.isNotBlank() }?.substringAfterLast('/') ?: return
        val previousLatestId = _actionsState.value.runs.firstOrNull()?.id

        viewModelScope.launch {
            _actionsState.update {
                it.copy(
                    isDispatching = true,
                    errorMessage = null,
                    statusMessage = null,
                    infoNotice = null
                )
            }
            try {
                devOpsRepo.dispatchWorkflow(
                    owner = currentRepo.ownerLogin,
                    repo = currentRepo.name,
                    workflowFileName = fileName,
                    ref = currentRepo.defaultBranch
                )
                _actionsState.update {
                    it.copy(
                        isDispatching = false,
                        statusMessage = devOpsStrings.workflowDispatchSuccess
                    )
                }
                BuildNotificationHelper.notifyBuildEvent(
                    context = appContext,
                    strings = devOpsStrings,
                    owner = currentRepo.ownerLogin,
                    repoName = currentRepo.name,
                    runId = previousLatestId ?: 0L,
                    title = devOpsStrings.notifBuildStartedTitle,
                    body = "${currentRepo.fullName} — ${devOpsStrings.notifBuildBody}"
                )
                waitForDispatchedRunAndPoll(currentRepo, previousLatestId, appStrings, devOpsStrings)
            } catch (e: Exception) {
                _actionsState.update {
                    it.copy(isDispatching = false, errorMessage = GitHubErrorMapper.map(e, appStrings))
                }
            }
        }
    }

    private fun waitForDispatchedRunAndPoll(
        targetRepo: GitHubRepo,
        previousLatestId: Long?,
        appStrings: AppStrings,
        devOpsStrings: DevOpsStrings
    ) {
        stopPolling()
        pollingJob = viewModelScope.launch {
            _actionsState.update { it.copy(isPolling = true) }
            val delaysMs = listOf(2500L, 3000L, 3500L, 4000L, 4500L, 5000L, 5000L, 5000L)
            var foundRun: WorkflowRunInfo? = null
            for (waitMs in delaysMs) {
                delay(waitMs)
                val runs = runCatching {
                    devOpsRepo.fetchWorkflowRuns(targetRepo.ownerLogin, targetRepo.name, perPage = 10)
                }.getOrNull() ?: continue
                _actionsState.update { it.copy(runs = runs) }
                val candidate = runs.firstOrNull { it.id != previousLatestId && (it.isActive || it.event == "workflow_dispatch") }
                if (candidate != null) {
                    foundRun = candidate
                    _actionsState.update { it.copy(selectedRun = candidate) }
                    break
                }
            }
            if (foundRun == null) {
                // Delayed run appearance is normal on GitHub — never report as build failure
                _actionsState.update {
                    it.copy(isPolling = false, infoNotice = devOpsStrings.workflowDispatchDelayed)
                }
                return@launch
            }
            pollRunLoop(targetRepo, foundRun.id, appStrings, devOpsStrings)
        }
    }

    private fun startPollingRun(
        targetRepo: GitHubRepo,
        runId: Long,
        appStrings: AppStrings,
        devOpsStrings: DevOpsStrings
    ) {
        stopPolling()
        pollingJob = viewModelScope.launch {
            pollRunLoop(targetRepo, runId, appStrings, devOpsStrings)
        }
    }

    private suspend fun pollRunLoop(
        targetRepo: GitHubRepo,
        runId: Long,
        appStrings: AppStrings,
        devOpsStrings: DevOpsStrings
    ) {
        _actionsState.update { it.copy(isPolling = true) }
        val maxDurationMs = 12L * 60L * 1000L
        val startedAt = System.currentTimeMillis()
        var attempt = 0

        while (System.currentTimeMillis() - startedAt < maxDurationMs) {
            val run = runCatching {
                devOpsRepo.fetchWorkflowRun(targetRepo.ownerLogin, targetRepo.name, runId)
            }.getOrNull()
            if (run != null) {
                _actionsState.update { state ->
                    val updatedList = state.runs.map { if (it.id == run.id) run else it }
                    state.copy(
                        selectedRun = if (state.selectedRun?.id == run.id) run else state.selectedRun,
                        runs = if (updatedList.any { it.id == run.id }) updatedList else listOf(run) + updatedList
                    )
                }
                loadRunDetails(run.id, appStrings)

                if (!run.isActive) {
                    _actionsState.update { it.copy(isPolling = false) }
                    handleRunFinishedNotification(targetRepo, run, devOpsStrings)
                    return
                }
            }
            val nextDelay = when {
                attempt < 3 -> 3000L
                attempt < 8 -> 4000L
                else -> 5000L
            }
            attempt++
            delay(nextDelay)
        }

        _actionsState.update {
            it.copy(isPolling = false, infoNotice = devOpsStrings.workflowPollTimeout)
        }
    }

    private suspend fun handleRunFinishedNotification(
        targetRepo: GitHubRepo,
        run: WorkflowRunInfo,
        devOpsStrings: DevOpsStrings
    ) {
        if (!notifiedTerminalRuns.add(run.id)) return
        val label = "${targetRepo.name} #${run.runNumber}"
        when {
            run.isSuccess -> {
                BuildNotificationHelper.notifyBuildEvent(
                    context = appContext,
                    strings = devOpsStrings,
                    owner = targetRepo.ownerLogin,
                    repoName = targetRepo.name,
                    runId = run.id,
                    title = devOpsStrings.notifBuildSuccessTitle,
                    body = "$label — ${devOpsStrings.notifBuildBody}"
                )
                val artifacts = runCatching {
                    devOpsRepo.fetchRunArtifacts(targetRepo.ownerLogin, targetRepo.name, run.id)
                }.getOrDefault(emptyList())
                if (artifacts.any { !it.expired }) {
                    BuildNotificationHelper.notifyBuildEvent(
                        context = appContext,
                        strings = devOpsStrings,
                        owner = targetRepo.ownerLogin,
                        repoName = targetRepo.name,
                        runId = run.id + 1_000_000L,
                        title = devOpsStrings.notifArtifactReadyTitle,
                        body = "$label — ${devOpsStrings.notifArtifactBody}"
                    )
                }
            }
            run.isFailure -> {
                BuildNotificationHelper.notifyBuildEvent(
                    context = appContext,
                    strings = devOpsStrings,
                    owner = targetRepo.ownerLogin,
                    repoName = targetRepo.name,
                    runId = run.id,
                    title = devOpsStrings.notifBuildFailureTitle,
                    body = "$label — ${devOpsStrings.notifBuildBody}"
                )
            }
        }
    }

    fun selectRun(run: WorkflowRunInfo, appStrings: AppStrings, devOpsStrings: DevOpsStrings) {
        val currentRepo = _repo.value ?: return
        _actionsState.update {
            it.copy(
                selectedRun = run,
                selectedRunJobs = emptyList(),
                selectedRunArtifacts = emptyList(),
                downloadState = ArtifactDownloadState.Idle
            )
        }
        loadRunDetails(run.id, appStrings)
        if (run.isActive) {
            startPollingRun(currentRepo, run.id, appStrings, devOpsStrings)
        }
    }

    private fun loadRunDetails(runId: Long, appStrings: AppStrings) {
        val currentRepo = _repo.value ?: return
        viewModelScope.launch {
            val jobs = runCatching {
                devOpsRepo.fetchRunJobs(currentRepo.ownerLogin, currentRepo.name, runId)
            }.getOrDefault(emptyList())
            val artifacts = runCatching {
                devOpsRepo.fetchRunArtifacts(currentRepo.ownerLogin, currentRepo.name, runId)
            }.getOrDefault(emptyList())
            _actionsState.update { state ->
                if (state.selectedRun?.id == runId) {
                    state.copy(selectedRunJobs = jobs, selectedRunArtifacts = artifacts)
                } else {
                    state
                }
            }
        }
    }

    fun cancelRun(runId: Long, appStrings: AppStrings) {
        val currentRepo = _repo.value ?: return
        viewModelScope.launch {
            try {
                devOpsRepo.cancelWorkflowRun(currentRepo.ownerLogin, currentRepo.name, runId)
                delay(1500L)
                val updated = devOpsRepo.fetchWorkflowRun(currentRepo.ownerLogin, currentRepo.name, runId)
                _actionsState.update { state ->
                    state.copy(
                        selectedRun = if (state.selectedRun?.id == runId) updated else state.selectedRun,
                        runs = state.runs.map { if (it.id == runId) updated else it }
                    )
                }
            } catch (e: Exception) {
                _actionsState.update { it.copy(errorMessage = GitHubErrorMapper.map(e, appStrings)) }
            }
        }
    }

    fun downloadAndExtractArtifact(
        artifact: ArtifactInfo,
        appStrings: AppStrings,
        devOpsStrings: DevOpsStrings
    ) {
        val currentRepo = _repo.value ?: return
        if (!artifactManager.hasSufficientSpace(artifact.sizeInBytes)) {
            _actionsState.update {
                it.copy(downloadState = ArtifactDownloadState.Error(artifact.id, devOpsStrings.workflowLowSpace))
            }
            return
        }
        viewModelScope.launch {
            _actionsState.update {
                it.copy(downloadState = ArtifactDownloadState.Downloading(artifact.id, 0L, artifact.sizeInBytes))
            }
            try {
                val targetZip = artifactManager.getTargetZipFile(artifact.id, artifact.name)
                devOpsRepo.downloadArtifactZip(
                    owner = currentRepo.ownerLogin,
                    repo = currentRepo.name,
                    artifactId = artifact.id,
                    targetFile = targetZip,
                    expectedBytes = artifact.sizeInBytes,
                    onProgress = { read, total ->
                        _actionsState.update {
                            it.copy(downloadState = ArtifactDownloadState.Downloading(artifact.id, read, total))
                        }
                    }
                )
                _actionsState.update {
                    it.copy(downloadState = ArtifactDownloadState.Extracting(artifact.id))
                }
                val apks = artifactManager.extractApks(artifact.id, targetZip)
                _actionsState.update {
                    it.copy(
                        downloadState = ArtifactDownloadState.Ready(
                            artifactId = artifact.id,
                            artifactName = artifact.name,
                            zipPath = targetZip.absolutePath,
                            apkFiles = apks,
                            errorNote = if (apks.isEmpty()) devOpsStrings.workflowNoApkInZip else null
                        )
                    )
                }
            } catch (_: CorruptArtifactException) {
                _actionsState.update {
                    it.copy(downloadState = ArtifactDownloadState.Error(artifact.id, devOpsStrings.workflowCorruptZip))
                }
            } catch (_: InsufficientStorageException) {
                _actionsState.update {
                    it.copy(downloadState = ArtifactDownloadState.Error(artifact.id, devOpsStrings.workflowLowSpace))
                }
            } catch (e: Exception) {
                _actionsState.update {
                    it.copy(downloadState = ArtifactDownloadState.Error(artifact.id, GitHubErrorMapper.map(e, appStrings)))
                }
            }
        }
    }

    fun saveFileToDownloads(filePath: String, displayName: String, mimeType: String, devOpsStrings: DevOpsStrings) {
        viewModelScope.launch {
            try {
                val uri = artifactManager.saveToDownloadsMediaStore(File(filePath), displayName, mimeType)
                _actionsState.update {
                    it.copy(
                        statusMessage = if (uri != null) devOpsStrings.workflowSavedToDownloads else devOpsStrings.workflowSaveFailed
                    )
                }
            } catch (_: Exception) {
                _actionsState.update { it.copy(errorMessage = devOpsStrings.workflowSaveFailed) }
            }
        }
    }

    fun copyFileToSafUri(filePath: String, uri: Uri, devOpsStrings: DevOpsStrings) {
        viewModelScope.launch {
            try {
                artifactManager.copyFileToUri(File(filePath), uri)
                _actionsState.update { it.copy(statusMessage = devOpsStrings.workflowSavedToDownloads) }
            } catch (_: Exception) {
                _actionsState.update { it.copy(errorMessage = devOpsStrings.workflowSaveFailed) }
            }
        }
    }

    // ───────── Secrets & Variables ─────────

    fun loadSecretsAndVariables(appStrings: AppStrings) {
        val currentRepo = _repo.value ?: return
        viewModelScope.launch {
            _secretsState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val secrets = devOpsRepo.listSecrets(currentRepo.ownerLogin, currentRepo.name)
                val vars = runCatching {
                    devOpsRepo.listVariables(currentRepo.ownerLogin, currentRepo.name)
                }.getOrDefault(emptyList())
                _secretsState.update {
                    it.copy(isLoading = false, secrets = secrets, variables = vars)
                }
            } catch (e: Exception) {
                _secretsState.update {
                    it.copy(isLoading = false, errorMessage = GitHubErrorMapper.map(e, appStrings))
                }
            }
        }
    }

    fun saveSecret(
        name: String,
        plaintextValue: String,
        appStrings: AppStrings,
        devOpsStrings: DevOpsStrings,
        onSuccess: () -> Unit
    ) {
        val currentRepo = _repo.value ?: return
        val cleanName = name.trim().uppercase()
        if (!DomainDnsHelper.isValidActionsName(cleanName)) {
            _secretsState.update { it.copy(errorMessage = devOpsStrings.secretsNameInvalid) }
            return
        }
        if (plaintextValue.isEmpty()) {
            _secretsState.update { it.copy(errorMessage = devOpsStrings.secretsValueEmpty) }
            return
        }
        viewModelScope.launch {
            _secretsState.update { it.copy(isSaving = true, errorMessage = null, statusMessage = null) }
            try {
                devOpsRepo.upsertSecret(currentRepo.ownerLogin, currentRepo.name, cleanName, plaintextValue)
                val secrets = devOpsRepo.listSecrets(currentRepo.ownerLogin, currentRepo.name)
                _secretsState.update {
                    it.copy(isSaving = false, secrets = secrets, statusMessage = devOpsStrings.secretsSaved)
                }
                onSuccess()
            } catch (e: Exception) {
                _secretsState.update {
                    it.copy(isSaving = false, errorMessage = GitHubErrorMapper.map(e, appStrings))
                }
            }
        }
    }

    fun deleteSecret(name: String, appStrings: AppStrings, devOpsStrings: DevOpsStrings) {
        val currentRepo = _repo.value ?: return
        viewModelScope.launch {
            _secretsState.update { it.copy(isSaving = true, errorMessage = null, statusMessage = null) }
            try {
                devOpsRepo.deleteSecret(currentRepo.ownerLogin, currentRepo.name, name)
                val secrets = devOpsRepo.listSecrets(currentRepo.ownerLogin, currentRepo.name)
                _secretsState.update {
                    it.copy(isSaving = false, secrets = secrets, statusMessage = devOpsStrings.secretsDeleted)
                }
            } catch (e: Exception) {
                _secretsState.update {
                    it.copy(isSaving = false, errorMessage = GitHubErrorMapper.map(e, appStrings))
                }
            }
        }
    }

    fun saveVariable(
        name: String,
        value: String,
        isUpdate: Boolean,
        appStrings: AppStrings,
        devOpsStrings: DevOpsStrings,
        onSuccess: () -> Unit
    ) {
        val currentRepo = _repo.value ?: return
        val cleanName = name.trim().uppercase()
        if (!DomainDnsHelper.isValidActionsName(cleanName)) {
            _secretsState.update { it.copy(errorMessage = devOpsStrings.secretsNameInvalid) }
            return
        }
        viewModelScope.launch {
            _secretsState.update { it.copy(isSaving = true, errorMessage = null, statusMessage = null) }
            try {
                if (isUpdate) {
                    devOpsRepo.updateVariable(currentRepo.ownerLogin, currentRepo.name, cleanName, value)
                } else {
                    devOpsRepo.createVariable(currentRepo.ownerLogin, currentRepo.name, cleanName, value)
                }
                val vars = devOpsRepo.listVariables(currentRepo.ownerLogin, currentRepo.name)
                _secretsState.update {
                    it.copy(isSaving = false, variables = vars, statusMessage = devOpsStrings.variablesSaved)
                }
                onSuccess()
            } catch (e: Exception) {
                _secretsState.update {
                    it.copy(isSaving = false, errorMessage = GitHubErrorMapper.map(e, appStrings))
                }
            }
        }
    }

    fun deleteVariable(name: String, appStrings: AppStrings, devOpsStrings: DevOpsStrings) {
        val currentRepo = _repo.value ?: return
        viewModelScope.launch {
            _secretsState.update { it.copy(isSaving = true, errorMessage = null, statusMessage = null) }
            try {
                devOpsRepo.deleteVariable(currentRepo.ownerLogin, currentRepo.name, name)
                val vars = devOpsRepo.listVariables(currentRepo.ownerLogin, currentRepo.name)
                _secretsState.update {
                    it.copy(isSaving = false, variables = vars, statusMessage = devOpsStrings.variablesDeleted)
                }
            } catch (e: Exception) {
                _secretsState.update {
                    it.copy(isSaving = false, errorMessage = GitHubErrorMapper.map(e, appStrings))
                }
            }
        }
    }

    fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
        _actionsState.update { it.copy(isPolling = false) }
    }

    override fun onCleared() {
        super.onCleared()
        stopPolling()
    }
}

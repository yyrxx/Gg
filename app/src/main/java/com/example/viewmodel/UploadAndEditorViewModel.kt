package com.example.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.config.AppConfig
import com.example.config.AppStrings
import com.example.data.GitDataBatchUploader
import com.example.data.GitHubErrorMapper
import com.example.data.GitHubRepository
import com.example.data.SafeZipAndFileProcessor
import com.example.model.EditorDocument
import com.example.model.GitHubRepo
import com.example.model.PreparedUploadPlan
import com.example.model.UploadProgressState
import com.example.model.UploadStage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UploadUiState(
    val repo: GitHubRepo? = null,
    val branch: String = "main",
    val targetPrefix: String = "",
    val commitMessage: String = "Upload project files via Giti App",
    val isPreparing: Boolean = false,
    val preparedPlan: PreparedUploadPlan? = null,
    val prepareError: String? = null,
    val progress: UploadProgressState = UploadProgressState()
)

data class EditorUiState(
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val document: EditorDocument? = null,
    val errorMessage: String? = null
)

class UploadAndEditorViewModel(
    private val repository: GitHubRepository,
    private val fileProcessor: SafeZipAndFileProcessor
) : ViewModel() {

    private val uploader = GitDataBatchUploader(repository, fileProcessor)

    private val _uploadState = MutableStateFlow(UploadUiState())
    val uploadState: StateFlow<UploadUiState> = _uploadState.asStateFlow()

    private val _editorState = MutableStateFlow(EditorUiState())
    val editorState: StateFlow<EditorUiState> = _editorState.asStateFlow()

    private var cachedBlobShas: Map<String, String> = emptyMap()
    private var cachedSeededFile: String? = null

    fun initUploadTarget(repo: GitHubRepo, branch: String, currentFolder: String, defaultCommitMsg: String) {
        if (_uploadState.value.progress.isLocked) return
        clearPreparedPlan()
        _uploadState.value = UploadUiState(
            repo = repo,
            branch = branch.ifBlank { repo.defaultBranch },
            targetPrefix = currentFolder.trim('/'),
            commitMessage = defaultCommitMsg
        )
    }

    fun updateCommitMessage(msg: String) {
        if (_uploadState.value.progress.isLocked) return
        _uploadState.update { it.copy(commitMessage = msg) }
    }

    fun prepareZip(zipUri: Uri, strings: AppStrings) {
        if (_uploadState.value.progress.isLocked) return
        clearPreparedPlan()
        viewModelScope.launch {
            _uploadState.update {
                it.copy(
                    isPreparing = true,
                    prepareError = null,
                    progress = UploadProgressState(
                        stage = UploadStage.VALIDATING_ZIP,
                        isLocked = true,
                        progressFraction = 0.05f
                    )
                )
            }
            try {
                val plan = fileProcessor.prepareZipArchive(zipUri, _uploadState.value.targetPrefix)
                _uploadState.update {
                    it.copy(
                        isPreparing = false,
                        preparedPlan = plan,
                        prepareError = null,
                        progress = UploadProgressState(
                            stage = UploadStage.IDLE,
                            isLocked = false,
                            ignoredCount = plan.ignoredCount,
                            strippedRootFolder = plan.strippedRootFolder
                        )
                    )
                }
            } catch (e: Exception) {
                _uploadState.update {
                    it.copy(
                        isPreparing = false,
                        preparedPlan = null,
                        prepareError = GitHubErrorMapper.map(e, strings),
                        progress = UploadProgressState(stage = UploadStage.IDLE, isLocked = false)
                    )
                }
            }
        }
    }

    fun prepareFolder(treeUri: Uri, strings: AppStrings) {
        if (_uploadState.value.progress.isLocked) return
        clearPreparedPlan()
        viewModelScope.launch {
            _uploadState.update {
                it.copy(
                    isPreparing = true,
                    prepareError = null,
                    progress = UploadProgressState(
                        stage = UploadStage.NORMALIZING,
                        isLocked = true,
                        progressFraction = 0.05f
                    )
                )
            }
            try {
                val plan = fileProcessor.prepareDocumentTree(treeUri, _uploadState.value.targetPrefix)
                _uploadState.update {
                    it.copy(
                        isPreparing = false,
                        preparedPlan = plan,
                        prepareError = null,
                        progress = UploadProgressState(
                            stage = UploadStage.IDLE,
                            isLocked = false,
                            ignoredCount = plan.ignoredCount
                        )
                    )
                }
            } catch (e: Exception) {
                _uploadState.update {
                    it.copy(
                        isPreparing = false,
                        preparedPlan = null,
                        prepareError = GitHubErrorMapper.map(e, strings),
                        progress = UploadProgressState(stage = UploadStage.IDLE, isLocked = false)
                    )
                }
            }
        }
    }

    fun prepareFiles(uris: List<Uri>, strings: AppStrings) {
        if (_uploadState.value.progress.isLocked || uris.isEmpty()) return
        clearPreparedPlan()
        val prefix = _uploadState.value.targetPrefix
        viewModelScope.launch {
            _uploadState.update {
                it.copy(
                    isPreparing = true,
                    prepareError = null,
                    progress = UploadProgressState(
                        stage = UploadStage.NORMALIZING,
                        isLocked = true,
                        progressFraction = 0.05f
                    )
                )
            }
            try {
                val plan = fileProcessor.prepareIndividualFiles(uris, prefix)
                _uploadState.update {
                    it.copy(
                        isPreparing = false,
                        preparedPlan = plan,
                        prepareError = null,
                        progress = UploadProgressState(
                            stage = UploadStage.IDLE,
                            isLocked = false,
                            ignoredCount = plan.ignoredCount
                        )
                    )
                }
            } catch (e: Exception) {
                _uploadState.update {
                    it.copy(
                        isPreparing = false,
                        preparedPlan = null,
                        prepareError = GitHubErrorMapper.map(e, strings),
                        progress = UploadProgressState(stage = UploadStage.IDLE, isLocked = false)
                    )
                }
            }
        }
    }

    fun startLockedUpload(strings: AppStrings, onCompleted: () -> Unit) {
        cachedBlobShas = emptyMap()
        cachedSeededFile = null
        executeUpload(strings = strings, isRetry = false, onCompleted = onCompleted)
    }

    fun retryFailedUploads(strings: AppStrings, onCompleted: () -> Unit) {
        if (!_uploadState.value.progress.canRetryFailed) return
        executeUpload(strings = strings, isRetry = true, onCompleted = onCompleted)
    }

    private fun executeUpload(strings: AppStrings, isRetry: Boolean, onCompleted: () -> Unit) {
        val state = _uploadState.value
        val repo = state.repo ?: return
        val plan = state.preparedPlan ?: return
        if (state.progress.isLocked) return

        viewModelScope.launch {
            val prevCompleted = if (isRetry) cachedBlobShas.size + (if (cachedSeededFile != null) 1 else 0) else 0
            _uploadState.update {
                it.copy(
                    progress = UploadProgressState(
                        stage = UploadStage.PREPARING_BRANCH,
                        isLocked = true,
                        uploadedFiles = prevCompleted,
                        totalFiles = plan.files.size,
                        completedCount = prevCompleted,
                        remainingCount = (plan.files.size - prevCompleted).coerceAtLeast(0),
                        progressFraction = if (isRetry) (prevCompleted.toFloat() / plan.files.size.coerceAtLeast(1)).coerceIn(0.05f, 0.8f) else 0.02f,
                        ignoredCount = plan.ignoredCount,
                        strippedRootFolder = plan.strippedRootFolder
                    )
                )
            }
            try {
                val result = uploader.uploadPlan(
                    owner = repo.ownerLogin,
                    repo = repo.name,
                    branch = state.branch,
                    commitMessage = state.commitMessage,
                    plan = plan,
                    previouslyUploadedBlobs = if (isRetry) cachedBlobShas else emptyMap(),
                    previouslySeededFile = if (isRetry) cachedSeededFile else null,
                    errorMapper = { err -> GitHubErrorMapper.map(err, strings) },
                    onProgress = { progressState ->
                        _uploadState.update { it.copy(progress = progressState) }
                    }
                )
                cachedBlobShas = result.uploadedBlobShas
                cachedSeededFile = result.seededFilePath
                if (result.isFullSuccess) {
                    cachedBlobShas = emptyMap()
                    cachedSeededFile = null
                    onCompleted()
                }
            } catch (e: Exception) {
                val hasCached = cachedBlobShas.isNotEmpty() || cachedSeededFile != null
                if (!hasCached) {
                    fileProcessor.cleanupTempDir(plan.tempDirToClean)
                }
                _uploadState.update {
                    it.copy(
                        progress = it.progress.copy(
                            stage = UploadStage.ERROR,
                            isLocked = false,
                            canRetryFailed = hasCached,
                            errorMessage = GitHubErrorMapper.map(e, strings)
                        )
                    )
                }
            }
        }
    }

    fun resetUploadAfterCompletion() {
        if (_uploadState.value.progress.isLocked) return
        clearPreparedPlan()
        _uploadState.update {
            it.copy(
                preparedPlan = null,
                prepareError = null,
                progress = UploadProgressState()
            )
        }
    }

    private fun clearPreparedPlan() {
        cachedBlobShas = emptyMap()
        cachedSeededFile = null
        _uploadState.value.preparedPlan?.tempDirToClean?.let {
            fileProcessor.cleanupTempDir(it)
        }
    }

    // ───────── المحرر المدمج (حتى 1 ميجابايت) ─────────

    fun openExistingFile(
        repo: GitHubRepo,
        branch: String,
        path: String,
        strings: AppStrings
    ) {
        viewModelScope.launch {
            _editorState.value = EditorUiState(isLoading = true)
            try {
                val (content, dto) = repository.fetchTextFile(repo.ownerLogin, repo.name, branch, path)
                _editorState.value = EditorUiState(
                    isLoading = false,
                    document = EditorDocument(
                        repoOwner = repo.ownerLogin,
                        repoName = repo.name,
                        branch = branch,
                        path = path,
                        fileName = path.substringAfterLast('/'),
                        originalContent = content,
                        currentContent = content,
                        sha = dto.sha,
                        isNewFile = false,
                        sizeBytes = content.toByteArray(Charsets.UTF_8).size.toLong()
                    )
                )
            } catch (e: Exception) {
                _editorState.value = EditorUiState(
                    isLoading = false,
                    errorMessage = GitHubErrorMapper.map(e, strings)
                )
            }
        }
    }

    fun openNewFile(
        repo: GitHubRepo,
        branch: String,
        path: String,
        initialContent: String = ""
    ) {
        val cleanPath = path.trim().trimStart('/')
        _editorState.value = EditorUiState(
            isLoading = false,
            document = EditorDocument(
                repoOwner = repo.ownerLogin,
                repoName = repo.name,
                branch = branch,
                path = cleanPath,
                fileName = cleanPath.substringAfterLast('/'),
                originalContent = "",
                currentContent = initialContent,
                sha = null,
                isNewFile = true,
                sizeBytes = initialContent.toByteArray(Charsets.UTF_8).size.toLong()
            )
        )
    }

    fun updateEditorContent(newContent: String) {
        val byteLen = newContent.toByteArray(Charsets.UTF_8).size.toLong()
        if (byteLen > AppConfig.MAX_EDITOR_FILE_BYTES) return
        _editorState.update { state ->
            val doc = state.document ?: return@update state
            state.copy(
                document = doc.copy(
                    currentContent = newContent,
                    sizeBytes = byteLen
                )
            )
        }
    }

    fun saveEditorDocument(
        commitMessage: String,
        strings: AppStrings,
        onSaved: (String, Boolean) -> Unit
    ) {
        val doc = _editorState.value.document ?: return
        viewModelScope.launch {
            _editorState.update { it.copy(isSaving = true, errorMessage = null) }
            try {
                repository.saveTextFile(
                    owner = doc.repoOwner,
                    repo = doc.repoName,
                    branch = doc.branch,
                    path = doc.path,
                    content = doc.currentContent,
                    commitMessage = commitMessage,
                    existingSha = doc.sha
                )
                _editorState.update {
                    it.copy(
                        isSaving = false,
                        document = doc.copy(
                            originalContent = doc.currentContent,
                            isNewFile = false
                        )
                    )
                }
                onSaved(strings.editorSavedSuccess, false)
            } catch (e: Exception) {
                val msg = GitHubErrorMapper.map(e, strings)
                _editorState.update { it.copy(isSaving = false, errorMessage = msg) }
                onSaved(msg, true)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        clearPreparedPlan()
    }
}

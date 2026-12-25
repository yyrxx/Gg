package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.config.AppStrings
import com.example.data.GitHubErrorMapper
import com.example.data.GitHubRepository
import com.example.model.GitHubBranch
import com.example.model.GitHubRepo
import com.example.model.RepoItemType
import com.example.model.RepoTreeItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RepoBrowserUiState(
    val repo: GitHubRepo? = null,
    val activeBranch: String = "main",
    val branches: List<GitHubBranch> = emptyList(),
    val currentPath: String = "",
    val searchQuery: String = "",
    val fullTree: List<RepoTreeItem> = emptyList(),
    val isLoading: Boolean = false,
    val isMutating: Boolean = false,
    val errorMessage: String? = null
) {
    val visibleItems: List<RepoTreeItem>
        get() {
            val q = searchQuery.trim().lowercase()
            if (q.isNotEmpty()) {
                return fullTree
                    .filter { it.path.lowercase().contains(q) || it.name.lowercase().contains(q) }
                    .sortedWith(compareBy({ it.type != RepoItemType.DIR }, { it.path.lowercase() }))
            }
            val prefix = if (currentPath.isEmpty()) "" else "$currentPath/"
            return fullTree
                .filter { item ->
                    if (prefix.isEmpty()) {
                        !item.path.contains('/')
                    } else {
                        item.path.startsWith(prefix) &&
                            !item.path.removePrefix(prefix).contains('/')
                    }
                }
                .sortedWith(compareBy({ it.type != RepoItemType.DIR }, { it.name.lowercase() }))
        }

    fun countFilesInsideFolder(folderPath: String): Int {
        val prefix = folderPath.trimEnd('/') + "/"
        return fullTree.count { it.type == RepoItemType.FILE && it.path.startsWith(prefix) }
    }
}

class RepoBrowserViewModel(
    private val repository: GitHubRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(RepoBrowserUiState())
    val uiState: StateFlow<RepoBrowserUiState> = _uiState.asStateFlow()

    fun openRepository(repo: GitHubRepo, strings: AppStrings) {
        val branch = repo.defaultBranch.ifBlank { "main" }
        _uiState.value = RepoBrowserUiState(
            repo = repo,
            activeBranch = branch,
            currentPath = "",
            searchQuery = "",
            isLoading = true
        )
        loadTreeAndBranches(repo.ownerLogin, repo.name, branch, strings)
    }

    fun refresh(strings: AppStrings) {
        val repo = _uiState.value.repo ?: return
        loadTreeAndBranches(repo.ownerLogin, repo.name, _uiState.value.activeBranch, strings)
    }

    private fun loadTreeAndBranches(
        owner: String,
        repoName: String,
        branch: String,
        strings: AppStrings
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val branches = repository.fetchBranches(owner, repoName)
                val targetBranch = if (branches.isNotEmpty() && branches.none { it.name == branch }) {
                    branches.first().name
                } else {
                    branch
                }
                val tree = repository.fetchFullTree(owner, repoName, targetBranch)
                _uiState.update {
                    it.copy(
                        activeBranch = targetBranch,
                        branches = branches,
                        fullTree = tree,
                        isLoading = false,
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = GitHubErrorMapper.map(e, strings)
                    )
                }
            }
        }
    }

    fun selectBranch(branchName: String, strings: AppStrings) {
        val repo = _uiState.value.repo ?: return
        _uiState.update { it.copy(activeBranch = branchName, currentPath = "", searchQuery = "") }
        loadTreeAndBranches(repo.ownerLogin, repo.name, branchName, strings)
    }

    fun navigateIntoFolder(folderPath: String) {
        _uiState.update { it.copy(currentPath = folderPath.trim('/'), searchQuery = "") }
    }

    fun navigateToBreadcrumb(path: String) {
        _uiState.update { it.copy(currentPath = path.trim('/')) }
    }

    fun navigateUpFolder(): Boolean {
        val current = _uiState.value.currentPath
        if (current.isEmpty()) return false
        val parent = current.substringBeforeLast('/', "")
        _uiState.update { it.copy(currentPath = parent) }
        return true
    }

    fun updateSearch(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun deleteFile(
        item: RepoTreeItem,
        strings: AppStrings,
        onResult: (String, Boolean) -> Unit
    ) {
        val state = _uiState.value
        val repo = state.repo ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isMutating = true) }
            try {
                repository.deleteFile(
                    owner = repo.ownerLogin,
                    repo = repo.name,
                    branch = state.activeBranch,
                    path = item.path,
                    sha = item.sha,
                    commitMessage = "Delete ${item.path} via Giti App"
                )
                _uiState.update { it.copy(isMutating = false) }
                onResult(strings.deleteSuccess, false)
                refresh(strings)
            } catch (e: Exception) {
                _uiState.update { it.copy(isMutating = false) }
                onResult(GitHubErrorMapper.map(e, strings), true)
            }
        }
    }

    fun deleteFolderRecursively(
        folder: RepoTreeItem,
        strings: AppStrings,
        onResult: (String, Boolean) -> Unit
    ) {
        val state = _uiState.value
        val repo = state.repo ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isMutating = true) }
            try {
                repository.deleteFolderRecursively(
                    owner = repo.ownerLogin,
                    repo = repo.name,
                    branch = state.activeBranch,
                    folderPath = folder.path,
                    allTreeItems = state.fullTree,
                    commitMessage = "Delete folder ${folder.path} via Giti App"
                )
                _uiState.update { it.copy(isMutating = false) }
                onResult(strings.deleteSuccess, false)
                refresh(strings)
            } catch (e: Exception) {
                _uiState.update { it.copy(isMutating = false) }
                onResult(GitHubErrorMapper.map(e, strings), true)
            }
        }
    }

    fun updateCurrentRepo(updatedRepo: GitHubRepo) {
        _uiState.update { state ->
            if (state.repo?.id == updatedRepo.id) state.copy(repo = updatedRepo) else state
        }
    }

    fun onDefaultBranchRenamed(
        updatedRepo: GitHubRepo,
        oldBranch: String,
        newBranch: String,
        strings: AppStrings
    ) {
        _uiState.update { state ->
            if (state.repo?.id != updatedRepo.id) return@update state
            val nextActive = if (state.activeBranch == oldBranch) newBranch else state.activeBranch
            val nextBranches = state.branches.map {
                if (it.name == oldBranch) it.copy(name = newBranch) else it
            }
            state.copy(
                repo = updatedRepo,
                activeBranch = nextActive,
                branches = nextBranches
            )
        }
        refresh(strings)
    }

    fun renameFile(
        item: RepoTreeItem,
        newPath: String,
        allowOverwrite: Boolean = false,
        strings: AppStrings,
        onResult: (String, Boolean) -> Unit
    ) {
        val state = _uiState.value
        val repo = state.repo ?: return
        val validation = com.example.utils.RepoPathUtils.validateFilePath(newPath, currentPath = item.path)
        if (validation is com.example.utils.PathValidationResult.Invalid) {
            val errMsg = when (validation.error) {
                com.example.utils.PathError.EMPTY -> strings.newFileEmptyPathError
                com.example.utils.PathError.SAME_AS_SOURCE -> strings.moveSameLocationError
                else -> strings.invalidPathError
            }
            onResult(errMsg, true)
            return
        }
        val cleaned = (validation as com.example.utils.PathValidationResult.Valid).normalizedPath
        val conflicts = com.example.utils.RepoPathUtils.detectConflicts(
            targetPaths = listOf(cleaned),
            movingOldPaths = setOf(item.path),
            allItems = state.fullTree
        )
        if (conflicts.isNotEmpty() && !allowOverwrite) {
            onResult(strings.pathConflictError, true)
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isMutating = true) }
            try {
                repository.renameFile(
                    owner = repo.ownerLogin,
                    repo = repo.name,
                    branch = state.activeBranch,
                    oldPath = item.path,
                    newPath = cleaned,
                    fileSha = item.sha,
                    commitMessage = "Rename ${item.path} to $cleaned via Giti App"
                )
                _uiState.update { it.copy(isMutating = false) }
                onResult(strings.renameSuccess, false)
                refresh(strings)
            } catch (e: Exception) {
                _uiState.update { it.copy(isMutating = false) }
                onResult(GitHubErrorMapper.map(e, strings), true)
            }
        }
    }

    fun moveFile(
        item: RepoTreeItem,
        destinationFolder: String,
        allowOverwrite: Boolean = false,
        strings: AppStrings,
        onResult: (String, Boolean) -> Unit
    ) {
        val state = _uiState.value
        val repo = state.repo ?: return
        val validation = com.example.utils.RepoPathUtils.computeFileMovePath(item.path, destinationFolder)
        if (validation is com.example.utils.PathValidationResult.Invalid) {
            val errMsg = when (validation.error) {
                com.example.utils.PathError.SAME_AS_SOURCE -> strings.moveSameLocationError
                else -> strings.invalidPathError
            }
            onResult(errMsg, true)
            return
        }
        val targetPath = (validation as com.example.utils.PathValidationResult.Valid).normalizedPath
        val conflicts = com.example.utils.RepoPathUtils.detectConflicts(
            targetPaths = listOf(targetPath),
            movingOldPaths = setOf(item.path),
            allItems = state.fullTree
        )
        if (conflicts.isNotEmpty() && !allowOverwrite) {
            onResult(strings.pathConflictError, true)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isMutating = true) }
            try {
                repository.renameFile(
                    owner = repo.ownerLogin,
                    repo = repo.name,
                    branch = state.activeBranch,
                    oldPath = item.path,
                    newPath = targetPath,
                    fileSha = item.sha,
                    commitMessage = "Move ${item.path} to $targetPath via Giti App"
                )
                _uiState.update { it.copy(isMutating = false) }
                onResult(strings.moveSuccess, false)
                refresh(strings)
            } catch (e: Exception) {
                _uiState.update { it.copy(isMutating = false) }
                onResult(GitHubErrorMapper.map(e, strings), true)
            }
        }
    }

    fun moveFolder(
        folder: RepoTreeItem,
        destinationFolder: String,
        allowOverwrite: Boolean = false,
        strings: AppStrings,
        onResult: (String, Boolean) -> Unit
    ) {
        val state = _uiState.value
        val repo = state.repo ?: return
        val validation = com.example.utils.RepoPathUtils.validateFolderDestination(folder.path, destinationFolder)
        if (validation is com.example.utils.FolderMoveValidationResult.Invalid) {
            val errMsg = when (validation.error) {
                com.example.utils.FolderMoveError.INTO_SELF_OR_DESCENDANT -> strings.moveFolderIntoSelfError
                com.example.utils.FolderMoveError.SAME_AS_SOURCE -> strings.moveSameLocationError
                com.example.utils.FolderMoveError.EMPTY_SOURCE_FOLDER -> strings.invalidPathError
                com.example.utils.FolderMoveError.INVALID_PATH -> strings.invalidPathError
            }
            onResult(errMsg, true)
            return
        }
        val valid = validation as com.example.utils.FolderMoveValidationResult.Valid
        val mapping = com.example.utils.RepoPathUtils.computeFolderMoveMapping(
            sourceFolder = valid.sourceFolder,
            newFolderPath = valid.newFolderPath,
            allItems = state.fullTree
        )
        if (mapping.isEmpty()) {
            onResult(strings.moveEmptyFolderError, true)
            return
        }
        val oldPaths = mapping.map { it.first.path }.toSet()
        val newPaths = mapping.map { it.second }
        val conflicts = com.example.utils.RepoPathUtils.detectConflicts(
            targetPaths = newPaths,
            movingOldPaths = oldPaths,
            allItems = state.fullTree
        )
        if (conflicts.isNotEmpty() && !allowOverwrite) {
            onResult(strings.pathConflictError, true)
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isMutating = true) }
            try {
                repository.moveFolder(
                    owner = repo.ownerLogin,
                    repo = repo.name,
                    branch = state.activeBranch,
                    moveMapping = mapping,
                    conflictingFilePathsToClear = if (allowOverwrite) conflicts else emptyList(),
                    commitMessage = "Move folder ${valid.sourceFolder} to ${valid.newFolderPath} via Giti App"
                )
                _uiState.update {
                    it.copy(
                        isMutating = false,
                        currentPath = if (it.currentPath == valid.sourceFolder) valid.newFolderPath
                        else if (it.currentPath.startsWith("${valid.sourceFolder}/")) {
                            valid.newFolderPath + it.currentPath.removePrefix(valid.sourceFolder)
                        } else it.currentPath
                    )
                }
                onResult(strings.moveSuccess, false)
                refresh(strings)
            } catch (e: Exception) {
                _uiState.update { it.copy(isMutating = false) }
                onResult(GitHubErrorMapper.map(e, strings), true)
            }
        }
    }
}

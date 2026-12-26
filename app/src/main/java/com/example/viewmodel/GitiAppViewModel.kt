package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.config.AppConfig
import com.example.config.stringsFor
import com.example.data.GitHubErrorMapper
import com.example.data.GitHubRepository
import com.example.data.SecureTokenStore
import com.example.data.SettingsStore
import com.example.model.AppLanguage
import com.example.model.AppSettings
import com.example.model.GitHubRepo
import com.example.model.GitHubUser
import com.example.model.RepoFilter
import com.example.model.RepoSort
import com.example.model.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MainUiState(
    val isInitializing: Boolean = true,
    val restoreError: String? = null,
    val settings: AppSettings = AppSettings(),
    val user: GitHubUser? = null,
    val isAuthBusy: Boolean = false,
    val authMessage: String? = null,
    val authIsError: Boolean = false,
    val repos: List<GitHubRepo> = emptyList(),
    val isReposLoading: Boolean = false,
    val repoSearchQuery: String = "",
    val repoFilter: RepoFilter = RepoFilter.ALL,
    val repoSort: RepoSort = RepoSort.UPDATED,
    val isRepoActionBusy: Boolean = false,
    val snackbarMessage: String? = null,
    val snackbarIsError: Boolean = false
) {
    val isAuthenticated: Boolean get() = user != null

    val filteredRepos: List<GitHubRepo>
        get() {
            val q = repoSearchQuery.trim().lowercase()
            val matched = repos.filter { repo ->
                val matchesFilter = when (repoFilter) {
                    RepoFilter.ALL -> true
                    RepoFilter.PUBLIC -> !repo.isPrivate
                    RepoFilter.PRIVATE -> repo.isPrivate
                }
                val matchesQuery = q.isEmpty() ||
                    repo.name.lowercase().contains(q) ||
                    (repo.description?.lowercase()?.contains(q) == true) ||
                    (repo.language?.lowercase()?.contains(q) == true)
                matchesFilter && matchesQuery
            }
            return when (repoSort) {
                RepoSort.UPDATED -> matched.sortedByDescending { it.updatedAt.orEmpty() }
                RepoSort.NAME -> matched.sortedBy { it.name.lowercase() }
                RepoSort.STARS -> matched.sortedByDescending { it.stargazersCount }
                RepoSort.SIZE -> matched.sortedByDescending { it.sizeKb }
            }
        }
}

class GitiAppViewModel(application: Application) : AndroidViewModel(application) {

    val tokenStore = SecureTokenStore(application.applicationContext)
    val settingsStore = SettingsStore(application.applicationContext)
    val gitHubRepository = GitHubRepository(tokenStore)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            settingsStore.settingsFlow.collect { loadedSettings ->
                _uiState.update { it.copy(settings = loadedSettings) }
            }
        }
        restoreSession()
    }

    private fun strings() = stringsFor(_uiState.value.settings.language)

    fun retryRestoreSession() {
        _uiState.update { it.copy(isInitializing = true, restoreError = null) }
        restoreSession()
    }

    private fun restoreSession() {
        viewModelScope.launch {
            if (!gitHubRepository.hasSavedSession()) {
                _uiState.update { it.copy(isInitializing = false, restoreError = null, user = null) }
                return@launch
            }
            val proxyUrl = _uiState.value.settings.oauthProxyUrl.ifBlank { AppConfig.DEFAULT_OAUTH_PROXY_URL }
            try {
                if (tokenStore.isTokenExpiringSoon() && tokenStore.getRefreshToken() != null) {
                    gitHubRepository.refreshOAuthSessionIfPossible(proxyUrl)
                }
                val user = gitHubRepository.fetchCurrentUser()
                _uiState.update { it.copy(isInitializing = false, restoreError = null, user = user) }
                loadRepositories()
            } catch (e: retrofit2.HttpException) {
                if (e.code() == 401) {
                    val refreshResult = gitHubRepository.refreshOAuthSessionIfPossible(proxyUrl)
                    when (refreshResult) {
                        is GitHubRepository.OAuthRefreshResult.Refreshed -> {
                            try {
                                val user = gitHubRepository.fetchCurrentUser()
                                _uiState.update { it.copy(isInitializing = false, restoreError = null, user = user) }
                                loadRepositories()
                            } catch (retryErr: Exception) {
                                _uiState.update {
                                    it.copy(
                                        isInitializing = false,
                                        restoreError = GitHubErrorMapper.map(retryErr, strings())
                                    )
                                }
                            }
                        }
                        is GitHubRepository.OAuthRefreshResult.TransientError -> {
                            _uiState.update {
                                it.copy(
                                    isInitializing = false,
                                    restoreError = GitHubErrorMapper.map(refreshResult.cause, strings())
                                )
                            }
                        }
                        is GitHubRepository.OAuthRefreshResult.NoRefreshToken,
                        is GitHubRepository.OAuthRefreshResult.Rejected -> {
                            val msg = GitHubErrorMapper.map(e, strings())
                            gitHubRepository.signOut()
                            _uiState.update {
                                it.copy(
                                    isInitializing = false,
                                    restoreError = null,
                                    user = null,
                                    authMessage = msg,
                                    authIsError = true
                                )
                            }
                        }
                    }
                } else {
                    val msg = GitHubErrorMapper.map(e, strings())
                    _uiState.update {
                        it.copy(
                            isInitializing = false,
                            restoreError = msg
                        )
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = GitHubErrorMapper.map(e, strings())
                _uiState.update {
                    it.copy(
                        isInitializing = false,
                        restoreError = msg
                    )
                }
            }
        }
    }

    fun startOAuthWebFlow(onLaunchBrowser: (Uri) -> Boolean) {
        viewModelScope.launch {
            val authorizeUri = gitHubRepository.generateOAuthAuthorizeUri()
            val launched = onLaunchBrowser(authorizeUri)
            _uiState.update {
                it.copy(
                    authMessage = if (launched) strings().oauthStartedInfo else strings().errNoBrowser,
                    authIsError = !launched
                )
            }
        }
    }

    fun handleIncomingOAuthIntent(intent: Intent?): Boolean {
        val uri = intent?.data ?: return false
        val isCustomAuthCallback = uri.scheme == AppConfig.OAUTH_SCHEME &&
            uri.host == AppConfig.OAUTH_HOST &&
            (uri.path.isNullOrBlank() || uri.path?.startsWith(AppConfig.OAUTH_PATH) == true)
        val isCustomShortCallback = uri.scheme == AppConfig.OAUTH_SCHEME &&
            uri.host == "callback"
        val isHttpsCallback = uri.scheme == AppConfig.OAUTH_HTTPS_SCHEME &&
            uri.host == AppConfig.OAUTH_HTTPS_HOST &&
            uri.path?.startsWith(AppConfig.OAUTH_HTTPS_PATH) == true
        if (!isCustomAuthCallback && !isCustomShortCallback && !isHttpsCallback) return false

        val errorParam = uri.getQueryParameter("error_description") ?: uri.getQueryParameter("error")
        if (!errorParam.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    isAuthBusy = false,
                    authMessage = "${strings().errGeneric} $errorParam",
                    authIsError = true
                )
            }
            return true
        }

        val state = uri.getQueryParameter("state")
        if (!gitHubRepository.verifyAndConsumeOAuthState(state)) {
            _uiState.update {
                it.copy(
                    isAuthBusy = false,
                    authMessage = strings().oauthStateMismatch,
                    authIsError = true
                )
            }
            return true
        }

        val code = uri.getQueryParameter("code")
        if (code.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    isAuthBusy = false,
                    authMessage = strings().oauthMissingCode,
                    authIsError = true
                )
            }
            return true
        }

        val proxyUrl = _uiState.value.settings.oauthProxyUrl.ifBlank { AppConfig.DEFAULT_OAUTH_PROXY_URL }
        if (!gitHubRepository.isValidHttpsUrl(proxyUrl)) {
            _uiState.update {
                it.copy(
                    isAuthBusy = false,
                    authMessage = strings().oauthProxyNotConfigured,
                    authIsError = true
                )
            }
            return true
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isAuthBusy = true, authMessage = null, authIsError = false) }
            try {
                val bundle = gitHubRepository.exchangeOAuthCodeViaProxyBundle(proxyUrl, code)
                val user = gitHubRepository.verifyAndSaveOAuthTokenBundle(bundle)
                _uiState.update {
                    it.copy(
                        isAuthBusy = false,
                        user = user,
                        authMessage = null,
                        authIsError = false
                    )
                }
                loadRepositories()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isAuthBusy = false,
                        authMessage = GitHubErrorMapper.map(e, strings()),
                        authIsError = true
                    )
                }
            }
        }
        return true
    }

    fun signInWithPat(token: String, fromSettings: Boolean = false) {
        val clean = token.trim()
        if (clean.isEmpty()) {
            val msg = strings().patEmptyError
            _uiState.update {
                if (fromSettings) it.copy(snackbarMessage = msg, snackbarIsError = true)
                else it.copy(authMessage = msg, authIsError = true)
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthBusy = true, authMessage = null, authIsError = false) }
            try {
                val user = gitHubRepository.verifyAndSavePat(clean)
                _uiState.update {
                    it.copy(
                        isAuthBusy = false,
                        user = user,
                        authMessage = null,
                        snackbarMessage = if (fromSettings) strings().settingsPatUpdated else null,
                        snackbarIsError = false
                    )
                }
                loadRepositories()
            } catch (e: Exception) {
                val msg = GitHubErrorMapper.map(e, strings())
                _uiState.update {
                    if (fromSettings) {
                        it.copy(isAuthBusy = false, snackbarMessage = msg, snackbarIsError = true)
                    } else {
                        it.copy(isAuthBusy = false, authMessage = msg, authIsError = true)
                    }
                }
            }
        }
    }

    fun loadRepositories() {
        viewModelScope.launch {
            _uiState.update { it.copy(isReposLoading = true) }
            try {
                val repos = gitHubRepository.fetchRepositories()
                _uiState.update { it.copy(isReposLoading = false, repos = repos) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isReposLoading = false,
                        snackbarMessage = GitHubErrorMapper.map(e, strings()),
                        snackbarIsError = true
                    )
                }
            }
        }
    }

    fun updateRepoSearch(query: String) {
        _uiState.update { it.copy(repoSearchQuery = query) }
    }

    fun updateRepoFilter(filter: RepoFilter) {
        _uiState.update { it.copy(repoFilter = filter) }
    }

    fun updateRepoSort(sort: RepoSort) {
        _uiState.update { it.copy(repoSort = sort) }
    }

    fun createRepository(
        name: String,
        description: String,
        isPrivate: Boolean,
        autoInit: Boolean,
        onCreated: (GitHubRepo) -> Unit
    ) {
        val validRegex = Regex("^[A-Za-z0-9._-]{1,100}$")
        if (!validRegex.matches(name.trim())) {
            _uiState.update {
                it.copy(snackbarMessage = strings().createRepoNameError, snackbarIsError = true)
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isRepoActionBusy = true) }
            try {
                val created = gitHubRepository.createRepository(name, description, isPrivate, autoInit)
                _uiState.update { state ->
                    state.copy(
                        isRepoActionBusy = false,
                        repos = listOf(created) + state.repos,
                        snackbarMessage = strings().createRepoSuccess,
                        snackbarIsError = false
                    )
                }
                onCreated(created)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isRepoActionBusy = false,
                        snackbarMessage = GitHubErrorMapper.map(e, strings()),
                        snackbarIsError = true
                    )
                }
            }
        }
    }

    fun renameRepository(
        repo: GitHubRepo,
        newName: String,
        onRenamed: (GitHubRepo) -> Unit = {}
    ) {
        when (val validation = com.example.utils.RepoPathUtils.validateRepoName(newName, repo.name)) {
            is com.example.utils.RepoNameValidationResult.Invalid -> {
                val msg = when (validation.error) {
                    com.example.utils.RepoNameError.UNCHANGED -> strings().renameRepoUnchangedError
                    else -> strings().createRepoNameError
                }
                _uiState.update { it.copy(snackbarMessage = msg, snackbarIsError = true) }
                return
            }
            is com.example.utils.RepoNameValidationResult.Valid -> {
                viewModelScope.launch {
                    _uiState.update { it.copy(isRepoActionBusy = true) }
                    try {
                        val updated = gitHubRepository.renameRepository(
                            owner = repo.ownerLogin,
                            repo = repo.name,
                            newName = validation.name
                        )
                        _uiState.update { state ->
                            state.copy(
                                isRepoActionBusy = false,
                                repos = state.repos.map { if (it.id == repo.id) updated else it },
                                snackbarMessage = strings().renameRepoSuccess,
                                snackbarIsError = false
                            )
                        }
                        onRenamed(updated)
                    } catch (e: Exception) {
                        _uiState.update {
                            it.copy(
                                isRepoActionBusy = false,
                                snackbarMessage = GitHubErrorMapper.map(
                                    e,
                                    strings(),
                                    isRenameRepoContext = true
                                ),
                                snackbarIsError = true
                            )
                        }
                    }
                }
            }
        }
    }

    fun updateRepositoryVisibility(
        repo: GitHubRepo,
        makePrivate: Boolean,
        onUpdated: (GitHubRepo) -> Unit = {}
    ) {
        if (repo.isPrivate == makePrivate) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRepoActionBusy = true) }
            try {
                val updated = gitHubRepository.updateRepositoryVisibility(
                    owner = repo.ownerLogin,
                    repo = repo.name,
                    isPrivate = makePrivate
                )
                val successMsg = if (updated.isPrivate) {
                    strings().repoVisibilityNowPrivate
                } else {
                    strings().repoVisibilityNowPublic
                }
                _uiState.update { state ->
                    state.copy(
                        isRepoActionBusy = false,
                        repos = state.repos.map { if (it.id == repo.id) updated else it },
                        snackbarMessage = successMsg,
                        snackbarIsError = false
                    )
                }
                onUpdated(updated)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isRepoActionBusy = false,
                        snackbarMessage = GitHubErrorMapper.map(
                            e,
                            strings(),
                            isRenameRepoContext = true
                        ),
                        snackbarIsError = true
                    )
                }
            }
        }
    }

    fun renameDefaultBranch(
        repo: GitHubRepo,
        newBranchName: String,
        onRenamed: (updatedRepo: GitHubRepo, oldBranch: String, newBranch: String) -> Unit = { _, _, _ -> }
    ) {
        val oldBranch = repo.defaultBranch.ifBlank { "main" }
        when (val validation = com.example.utils.RepoPathUtils.validateBranchName(newBranchName, oldBranch)) {
            is com.example.utils.BranchNameValidationResult.Invalid -> {
                val msg = when (validation.error) {
                    com.example.utils.BranchNameError.UNCHANGED -> strings().renameBranchUnchangedError
                    else -> strings().renameBranchInvalidError
                }
                _uiState.update { it.copy(snackbarMessage = msg, snackbarIsError = true) }
                return
            }
            is com.example.utils.BranchNameValidationResult.Valid -> {
                viewModelScope.launch {
                    _uiState.update { it.copy(isRepoActionBusy = true) }
                    try {
                        val updated = gitHubRepository.renameDefaultBranch(repo, validation.name)
                        _uiState.update { state ->
                            state.copy(
                                isRepoActionBusy = false,
                                repos = state.repos.map { if (it.id == repo.id) updated else it },
                                snackbarMessage = strings().renameBranchSuccess,
                                snackbarIsError = false
                            )
                        }
                        onRenamed(updated, oldBranch, updated.defaultBranch)
                    } catch (e: Exception) {
                        _uiState.update {
                            it.copy(
                                isRepoActionBusy = false,
                                snackbarMessage = GitHubErrorMapper.map(e, strings()),
                                snackbarIsError = true
                            )
                        }
                    }
                }
            }
        }
    }

    fun deleteRepository(repo: GitHubRepo, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRepoActionBusy = true) }
            try {
                gitHubRepository.deleteRepository(repo.ownerLogin, repo.name)
                _uiState.update { state ->
                    state.copy(
                        isRepoActionBusy = false,
                        repos = state.repos.filterNot { it.id == repo.id },
                        snackbarMessage = strings().deleteRepoSuccess,
                        snackbarIsError = false
                    )
                }
                onDeleted()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isRepoActionBusy = false,
                        snackbarMessage = GitHubErrorMapper.map(
                            e,
                            strings(),
                            isDeleteRepoContext = true
                        ),
                        snackbarIsError = true
                    )
                }
            }
        }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { settingsStore.setLanguage(language) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsStore.setThemeMode(mode) }
    }

    fun saveOAuthProxyUrl(url: String) {
        val trimmed = url.trim()
        if (trimmed.isNotEmpty() && !gitHubRepository.isValidHttpsUrl(trimmed)) {
            _uiState.update {
                it.copy(snackbarMessage = strings().oauthProxyInvalid, snackbarIsError = true)
            }
            return
        }
        viewModelScope.launch {
            settingsStore.setOAuthProxyUrl(trimmed)
            _uiState.update {
                it.copy(snackbarMessage = strings().settingsProxySaved, snackbarIsError = false)
            }
        }
    }

    fun signOut() {
        gitHubRepository.signOut()
        _uiState.update {
            MainUiState(
                isInitializing = false,
                settings = it.settings,
                user = null
            )
        }
    }

    fun clearAuthMessage() {
        _uiState.update { it.copy(authMessage = null, authIsError = false) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null, snackbarIsError = false) }
    }

    fun showMessage(message: String, isError: Boolean = false) {
        _uiState.update { it.copy(snackbarMessage = message, snackbarIsError = isError) }
    }
}

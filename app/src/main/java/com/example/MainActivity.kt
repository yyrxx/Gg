package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.config.LocalAiStrings
import com.example.config.LocalAppStrings
import com.example.config.LocalDevOpsStrings
import com.example.config.stringsFor
import com.example.data.ArtifactManager
import com.example.data.GitHubDevOpsRepository
import com.example.data.SafeZipAndFileProcessor
import com.example.firebase.configureAppCheck
import com.example.model.AppLanguage
import com.example.model.DevOpsTab
import com.example.ui.components.GitiAtmosphereBackground
import com.example.ui.components.GlassCard
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.RepoBrowserScreen
import com.example.ui.screens.RepoDevOpsScreen
import com.example.ui.screens.RepositoriesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.UploadScreen
import com.example.ui.theme.GitiAppTheme
import com.example.ui.theme.LocalSemanticColors
import com.example.utils.BuildNotificationHelper
import com.example.utils.FormatUtils
import com.example.viewmodel.AiAssistantViewModel
import com.example.viewmodel.AiChatContext
import com.example.viewmodel.GitiAppViewModel
import com.example.viewmodel.RepoBrowserViewModel
import com.example.viewmodel.RepoDevOpsViewModel
import com.example.viewmodel.UploadAndEditorViewModel

private data class PendingNotificationTarget(
    val owner: String,
    val repoName: String,
    val runId: Long?
)

private enum class AppScreen {
    Home,
    Repositories,
    Settings,
    RepoBrowser,
    RepoDevOps,
    Upload,
    Editor,
    About,
    AiAssistant
}

private data class NavTabItem(
    val screen: AppScreen,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private inline fun <reified VM : ViewModel> simpleFactory(
    crossinline creator: () -> VM
): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return creator() as T
    }
}

class MainActivity : ComponentActivity() {

    private val mainViewModel: GitiAppViewModel by viewModels()
    private val aiViewModel: AiAssistantViewModel by viewModels()
    private val artifactManager by lazy { ArtifactManager(applicationContext) }
    private val browserViewModel: RepoBrowserViewModel by viewModels {
        simpleFactory { RepoBrowserViewModel(mainViewModel.gitHubRepository) }
    }
    private val uploadEditorViewModel: UploadAndEditorViewModel by viewModels {
        simpleFactory {
            UploadAndEditorViewModel(
                repository = mainViewModel.gitHubRepository,
                fileProcessor = SafeZipAndFileProcessor(applicationContext)
            )
        }
    }
    private val devOpsViewModel: RepoDevOpsViewModel by viewModels {
        simpleFactory {
            RepoDevOpsViewModel(
                coreRepo = mainViewModel.gitHubRepository,
                devOpsRepo = GitHubDevOpsRepository(mainViewModel.gitHubRepository),
                artifactManager = artifactManager,
                appContext = applicationContext
            )
        }
    }
    private val pendingNotificationTarget = mutableStateOf<PendingNotificationTarget?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure Firebase App Check with launch intent before any UI, ViewModels, or Firebase calls.
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        if (mainViewModel.handleIncomingOAuthIntent(intent)) {
            intent?.data = null
        }
        parseNotificationIntent(intent)

        setContent {
            val mainState by mainViewModel.uiState.collectAsStateWithLifecycle()
            val notifTarget by pendingNotificationTarget

            GitiAppTheme(
                themeMode = mainState.settings.themeMode,
                language = mainState.settings.language
            ) {
                GitiAppRoot(
                    mainViewModel = mainViewModel,
                    browserViewModel = browserViewModel,
                    uploadEditorViewModel = uploadEditorViewModel,
                    devOpsViewModel = devOpsViewModel,
                    aiViewModel = aiViewModel,
                    artifactManager = artifactManager,
                    pendingNotificationTarget = notifTarget,
                    onConsumeNotificationTarget = { pendingNotificationTarget.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (mainViewModel.handleIncomingOAuthIntent(intent)) {
            intent.data = null
        }
        parseNotificationIntent(intent)
    }

    private fun parseNotificationIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(BuildNotificationHelper.EXTRA_OPEN_ACTIONS_TAB, false) == true) {
            val owner = intent.getStringExtra(BuildNotificationHelper.EXTRA_REPO_OWNER)
            val repoName = intent.getStringExtra(BuildNotificationHelper.EXTRA_REPO_NAME)
            val runId = intent.getLongExtra(BuildNotificationHelper.EXTRA_RUN_ID, -1L).takeIf { it > 0 }
            if (!owner.isNullOrBlank() && !repoName.isNullOrBlank()) {
                pendingNotificationTarget.value = PendingNotificationTarget(owner, repoName, runId)
            }
            intent.removeExtra(BuildNotificationHelper.EXTRA_OPEN_ACTIONS_TAB)
        }
    }
}

@Composable
private fun GitiAppRoot(
    mainViewModel: GitiAppViewModel,
    browserViewModel: RepoBrowserViewModel,
    uploadEditorViewModel: UploadAndEditorViewModel,
    devOpsViewModel: RepoDevOpsViewModel,
    aiViewModel: AiAssistantViewModel,
    artifactManager: ArtifactManager,
    pendingNotificationTarget: PendingNotificationTarget?,
    onConsumeNotificationTarget: () -> Unit
) {
    val mainState by mainViewModel.uiState.collectAsStateWithLifecycle()
    val browserState by browserViewModel.uiState.collectAsStateWithLifecycle()
    val uploadState by uploadEditorViewModel.uploadState.collectAsStateWithLifecycle()
    val editorState by uploadEditorViewModel.editorState.collectAsStateWithLifecycle()
    val aiState by aiViewModel.uiState.collectAsStateWithLifecycle()
    val strings = LocalAppStrings.current
    val devOpsStrings = LocalDevOpsStrings.current
    val aiStrings = LocalAiStrings.current
    val isArabic = mainState.settings.language == AppLanguage.AR
    val semantic = LocalSemanticColors.current
    val context = LocalContext.current

    var currentScreen by rememberSaveable { mutableStateOf(AppScreen.Home) }
    var lastTopLevelTab by rememberSaveable { mutableStateOf(AppScreen.Home) }
    var previousBeforeOverlay by rememberSaveable { mutableStateOf(AppScreen.Home) }
    val snackbarHostState = remember { SnackbarHostState() }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        devOpsViewModel.dispatchApkBuild(strings, devOpsStrings)
    }

    LaunchedEffect(mainState.snackbarMessage) {
        val msg = mainState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        mainViewModel.clearSnackbar()
    }

    LaunchedEffect(mainState.isAuthenticated) {
        if (!mainState.isAuthenticated) {
            currentScreen = AppScreen.Home
            lastTopLevelTab = AppScreen.Home
            devOpsViewModel.stopPolling()
        }
    }

    LaunchedEffect(pendingNotificationTarget, mainState.isAuthenticated, mainState.repos) {
        val target = pendingNotificationTarget ?: return@LaunchedEffect
        if (!mainState.isAuthenticated || mainState.repos.isEmpty()) return@LaunchedEffect
        val matchedRepo = mainState.repos.firstOrNull {
            it.ownerLogin.equals(target.owner, ignoreCase = true) &&
                it.name.equals(target.repoName, ignoreCase = true)
        }
        if (matchedRepo != null) {
            browserViewModel.openRepository(matchedRepo, strings)
            devOpsViewModel.openRepo(
                targetRepo = matchedRepo,
                initialTab = DevOpsTab.ACTIONS,
                appStrings = strings,
                devOpsStrings = devOpsStrings,
                isArabic = isArabic,
                focusRunId = target.runId
            )
            currentScreen = AppScreen.RepoDevOps
        }
        onConsumeNotificationTarget()
    }

    val isTopLevelScreen = currentScreen == AppScreen.Home ||
        currentScreen == AppScreen.Repositories ||
        currentScreen == AppScreen.Settings

    val navTabs = listOf(
        NavTabItem(
            screen = AppScreen.Home,
            label = strings.navHome,
            selectedIcon = Icons.Rounded.Home,
            unselectedIcon = Icons.Outlined.Home,
            testTag = "nav_home_tab"
        ),
        NavTabItem(
            screen = AppScreen.Repositories,
            label = strings.navRepos,
            selectedIcon = Icons.Rounded.FolderCopy,
            unselectedIcon = Icons.Outlined.FolderCopy,
            testTag = "nav_repos_tab"
        ),
        NavTabItem(
            screen = AppScreen.Settings,
            label = strings.navSettings,
            selectedIcon = Icons.Rounded.Settings,
            unselectedIcon = Icons.Outlined.Settings,
            testTag = "nav_settings_tab"
        )
    )

    fun navigateToTab(tab: AppScreen) {
        lastTopLevelTab = tab
        currentScreen = tab
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = RoundedCornerShape(16.dp),
                    containerColor = if (mainState.snackbarIsError) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    contentColor = if (mainState.snackbarIsError) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
            }
        }
    ) { _ ->
        when {
            mainState.isInitializing -> {
                GitiAtmosphereBackground {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }

            mainState.restoreError != null && !mainState.isAuthenticated -> {
                GitiAtmosphereBackground {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 420.dp),
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    modifier = Modifier.size(60.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.CloudOff,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.size(30.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = mainState.restoreError.orEmpty(),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Button(
                                    onClick = { mainViewModel.retryRestoreSession() },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("restore_retry_button"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text(strings.retry)
                                }
                                OutlinedButton(
                                    onClick = { mainViewModel.signOut() },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("restore_sign_out_button"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text(strings.drawerSignOut)
                                }
                            }
                        }
                    }
                }
            }

            !mainState.isAuthenticated -> {
                LoginScreen(
                    isBusy = mainState.isAuthBusy,
                    authMessage = mainState.authMessage,
                    authIsError = mainState.authIsError,
                    onToggleLanguage = {
                        val next = if (mainState.settings.language == AppLanguage.AR) AppLanguage.EN else AppLanguage.AR
                        mainViewModel.setLanguage(next)
                    },
                    onStartOAuth = {
                        mainViewModel.startOAuthWebFlow { uri ->
                            FormatUtils.openExternalUrl(context, uri.toString())
                        }
                    },
                    onSignInWithPat = { token -> mainViewModel.signInWithPat(token) },
                    onClearMessage = { mainViewModel.clearAuthMessage() }
                )
            }

            isTopLevelScreen && mainState.user != null -> {
                val user = mainState.user ?: return@Scaffold
                GitiAtmosphereBackground {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val useRail = maxWidth >= 600.dp

                        if (useRail) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .statusBarsPadding()
                            ) {
                                Surface(
                                    color = semantic.glassFill,
                                    border = BorderStroke(0.5.dp, semantic.glassBorder),
                                    modifier = Modifier.fillMaxHeight()
                                ) {
                                    NavigationRail(
                                        containerColor = Color.Transparent,
                                        windowInsets = WindowInsets.navigationBars
                                    ) {
                                        navTabs.forEach { tab ->
                                            val selected = currentScreen == tab.screen
                                            NavigationRailItem(
                                                selected = selected,
                                                onClick = { navigateToTab(tab.screen) },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                        contentDescription = tab.label
                                                    )
                                                },
                                                label = {
                                                    Text(
                                                        text = tab.label,
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                    )
                                                },
                                                colors = NavigationRailItemDefaults.colors(
                                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                ),
                                                modifier = Modifier.testTag(tab.testTag)
                                            )
                                        }
                                    }
                                }

                                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    TopLevelContent(
                                        currentScreen = currentScreen,
                                        mainState = mainState,
                                        user = user,
                                        mainViewModel = mainViewModel,
                                        browserViewModel = browserViewModel,
                                        uploadEditorViewModel = uploadEditorViewModel,
                                        aiViewModel = aiViewModel,
                                        onNavigateTab = ::navigateToTab,
                                        onOpenScreen = { next, prev ->
                                            if (prev != null) previousBeforeOverlay = prev
                                            currentScreen = next
                                        }
                                    )
                                }
                            }
                        } else {
                            Scaffold(
                                containerColor = Color.Transparent,
                                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                                bottomBar = {
                                    Surface(
                                        color = semantic.glassFill,
                                        border = BorderStroke(0.5.dp, semantic.glassBorder)
                                    ) {
                                        NavigationBar(
                                            containerColor = Color.Transparent,
                                            tonalElevation = 0.dp,
                                            windowInsets = WindowInsets.navigationBars
                                        ) {
                                            navTabs.forEach { tab ->
                                                val selected = currentScreen == tab.screen
                                                NavigationBarItem(
                                                    selected = selected,
                                                    onClick = { navigateToTab(tab.screen) },
                                                    icon = {
                                                        Icon(
                                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                            contentDescription = tab.label
                                                        )
                                                    },
                                                    label = {
                                                        Text(
                                                            text = tab.label,
                                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                            maxLines = 1
                                                        )
                                                    },
                                                    colors = NavigationBarItemDefaults.colors(
                                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                    ),
                                                    modifier = Modifier.testTag(tab.testTag)
                                                )
                                            }
                                        }
                                    }
                                }
                            ) { innerPadding ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .statusBarsPadding()
                                        .padding(bottom = innerPadding.calculateBottomPadding())
                                ) {
                                    TopLevelContent(
                                        currentScreen = currentScreen,
                                        mainState = mainState,
                                        user = user,
                                        mainViewModel = mainViewModel,
                                        browserViewModel = browserViewModel,
                                        uploadEditorViewModel = uploadEditorViewModel,
                                        aiViewModel = aiViewModel,
                                        onNavigateTab = ::navigateToTab,
                                        onOpenScreen = { next, prev ->
                                            if (prev != null) previousBeforeOverlay = prev
                                            currentScreen = next
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                AnimatedContent(
                    targetState = currentScreen,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                    label = "secondary_screen_transition"
                ) { screen ->
                    when (screen) {
                        AppScreen.RepoBrowser -> {
                            RepoBrowserScreen(
                                state = browserState,
                                onBackToRepos = { currentScreen = lastTopLevelTab },
                                onNavigateUpFolder = { browserViewModel.navigateUpFolder() },
                                onOpenFolder = { path -> browserViewModel.navigateIntoFolder(path) },
                                onBreadcrumbClick = { path -> browserViewModel.navigateToBreadcrumb(path) },
                                onSelectBranch = { branch -> browserViewModel.selectBranch(branch, strings) },
                                onSearchChange = { browserViewModel.updateSearch(it) },
                                onRefresh = { browserViewModel.refresh(strings) },
                                onOpenUpload = { repo, branch, folder ->
                                    previousBeforeOverlay = AppScreen.RepoBrowser
                                    uploadEditorViewModel.initUploadTarget(
                                        repo = repo,
                                        branch = branch,
                                        currentFolder = folder,
                                        defaultCommitMsg = strings.uploadDefaultCommitMessage
                                    )
                                    currentScreen = AppScreen.Upload
                                },
                                onOpenNewFileEditor = { repo, branch, path ->
                                    uploadEditorViewModel.openNewFile(repo, branch, path)
                                    currentScreen = AppScreen.Editor
                                },
                                onEditFile = { item ->
                                    val repo = browserState.repo ?: return@RepoBrowserScreen
                                    uploadEditorViewModel.openExistingFile(
                                        repo = repo,
                                        branch = browserState.activeBranch,
                                        path = item.path,
                                        strings = strings
                                    )
                                    currentScreen = AppScreen.Editor
                                },
                                onRenameFile = { item, newPath, allowOverwrite ->
                                    browserViewModel.renameFile(item, newPath, allowOverwrite, strings) { msg, err ->
                                        mainViewModel.showMessage(msg, err)
                                    }
                                },
                                onMoveFile = { item, destinationFolder, allowOverwrite ->
                                    browserViewModel.moveFile(item, destinationFolder, allowOverwrite, strings) { msg, err ->
                                        mainViewModel.showMessage(msg, err)
                                    }
                                },
                                onMoveFolder = { folder, destinationFolder, allowOverwrite ->
                                    browserViewModel.moveFolder(folder, destinationFolder, allowOverwrite, strings) { msg, err ->
                                        mainViewModel.showMessage(msg, err)
                                    }
                                },
                                onDeleteFile = { item ->
                                    browserViewModel.deleteFile(item, strings) { msg, err ->
                                        mainViewModel.showMessage(msg, err)
                                    }
                                },
                                onDeleteFolder = { folder ->
                                    browserViewModel.deleteFolderRecursively(folder, strings) { msg, err ->
                                        mainViewModel.showMessage(msg, err)
                                    }
                                },
                                onRenameRepo = { repo, newName ->
                                    mainViewModel.renameRepository(repo, newName) { updated ->
                                        browserViewModel.updateCurrentRepo(updated)
                                        devOpsViewModel.updateRepo(updated)
                                    }
                                },
                                onRenameDefaultBranch = { repo, newBranchName ->
                                    mainViewModel.renameDefaultBranch(repo, newBranchName) { updated, oldBranch, newBranch ->
                                        browserViewModel.onDefaultBranchRenamed(updated, oldBranch, newBranch, strings)
                                        devOpsViewModel.updateRepo(updated)
                                    }
                                },
                                onToggleRepoVisibility = { repo, makePrivate ->
                                    mainViewModel.updateRepositoryVisibility(repo, makePrivate) { updated ->
                                        browserViewModel.updateCurrentRepo(updated)
                                        devOpsViewModel.updateRepo(updated)
                                    }
                                },
                                onDeleteRepo = { repo ->
                                    mainViewModel.deleteRepository(repo) {
                                        currentScreen = lastTopLevelTab
                                    }
                                },
                                onOpenDevOps = { repo ->
                                    devOpsViewModel.openRepo(
                                        targetRepo = repo,
                                        initialTab = DevOpsTab.PAGES,
                                        appStrings = strings,
                                        devOpsStrings = devOpsStrings,
                                        isArabic = isArabic
                                    )
                                    currentScreen = AppScreen.RepoDevOps
                                },
                                onOpenAiAssistant = { repo, branch ->
                                    aiViewModel.setContext(
                                        AiChatContext(
                                            repoFullName = repo.fullName,
                                            branch = branch
                                        )
                                    )
                                    previousBeforeOverlay = AppScreen.RepoBrowser
                                    currentScreen = AppScreen.AiAssistant
                                }
                            )
                        }

                        AppScreen.RepoDevOps -> {
                            RepoDevOpsScreen(
                                viewModel = devOpsViewModel,
                                artifactManager = artifactManager,
                                onBack = {
                                    browserViewModel.refresh(strings)
                                    currentScreen = AppScreen.RepoBrowser
                                },
                                onRequestNotificationPermissionAndRun = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        !BuildNotificationHelper.hasNotificationPermission(context)
                                    ) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        devOpsViewModel.dispatchApkBuild(strings, devOpsStrings)
                                    }
                                },
                                onToast = { msg, err -> mainViewModel.showMessage(msg, err) }
                            )
                        }

                        AppScreen.Upload -> {
                            UploadScreen(
                                state = uploadState,
                                onPickZip = { uri -> uploadEditorViewModel.prepareZip(uri, strings) },
                                onPickFolder = { uri -> uploadEditorViewModel.prepareFolder(uri, strings) },
                                onPickFiles = { uris -> uploadEditorViewModel.prepareFiles(uris, strings) },
                                onCommitMessageChange = { uploadEditorViewModel.updateCommitMessage(it) },
                                onStartUpload = {
                                    uploadEditorViewModel.startLockedUpload(strings) {
                                        if (uploadState.repo != null) {
                                            browserViewModel.refresh(strings)
                                        }
                                        mainViewModel.loadRepositories()
                                    }
                                },
                                onRetryFailed = {
                                    uploadEditorViewModel.retryFailedUploads(strings) {
                                        if (uploadState.repo != null) {
                                            browserViewModel.refresh(strings)
                                        }
                                        mainViewModel.loadRepositories()
                                    }
                                },
                                onResetUpload = { uploadEditorViewModel.resetUploadAfterCompletion() },
                                onExitToRepo = {
                                    val repo = uploadState.repo
                                    uploadEditorViewModel.resetUploadAfterCompletion()
                                    if (previousBeforeOverlay == AppScreen.RepoBrowser && repo != null) {
                                        browserViewModel.refresh(strings)
                                        currentScreen = AppScreen.RepoBrowser
                                    } else {
                                        currentScreen = lastTopLevelTab
                                    }
                                },
                                onBlockedBackToast = {
                                    mainViewModel.showMessage(strings.uploadLockExitBlocked, true)
                                }
                            )
                        }

                        AppScreen.Editor -> {
                            EditorScreen(
                                state = editorState,
                                isGeneratingCommitMsg = aiState.isGeneratingCommitMsg,
                                onContentChange = { uploadEditorViewModel.updateEditorContent(it) },
                                onSaveCommit = { msg ->
                                    uploadEditorViewModel.saveEditorDocument(msg, strings) { resultMsg, isErr ->
                                        mainViewModel.showMessage(resultMsg, isErr)
                                        if (!isErr) browserViewModel.refresh(strings)
                                    }
                                },
                                onSuggestCommitMessage = { filePath, original, updated, isNew, onGenerated ->
                                    aiViewModel.suggestCommitMessage(
                                        filePath = filePath,
                                        originalContent = original,
                                        updatedContent = updated,
                                        isNewFile = isNew,
                                        language = mainState.settings.language,
                                        aiStrings = aiStrings,
                                        onSuccess = onGenerated,
                                        onError = { err -> mainViewModel.showMessage(err, true) }
                                    )
                                },
                                onAskAiAboutFile = { repoFullName, branch, filePath, content, initialPrompt ->
                                    aiViewModel.setContext(
                                        AiChatContext(
                                            repoFullName = repoFullName,
                                            branch = branch,
                                            filePath = filePath,
                                            fileContent = content
                                        )
                                    )
                                    previousBeforeOverlay = AppScreen.Editor
                                    currentScreen = AppScreen.AiAssistant
                                    if (!initialPrompt.isNullOrBlank()) {
                                        aiViewModel.sendMessage(initialPrompt, aiStrings)
                                    }
                                },
                                onBack = { currentScreen = AppScreen.RepoBrowser }
                            )
                        }

                        AppScreen.AiAssistant -> {
                            AiAssistantScreen(
                                state = aiState,
                                onSendMessage = { prompt -> aiViewModel.sendMessage(prompt, aiStrings) },
                                onRetry = { aiViewModel.retryLastFailed(aiStrings) },
                                onClearChat = { aiViewModel.clearConversation() },
                                onClearContext = { aiViewModel.clearContext() },
                                onBack = {
                                    currentScreen = when (previousBeforeOverlay) {
                                        AppScreen.Editor, AppScreen.RepoBrowser -> previousBeforeOverlay
                                        else -> lastTopLevelTab
                                    }
                                },
                                onShowMessage = { msg, err -> mainViewModel.showMessage(msg, err) }
                            )
                        }

                        AppScreen.About -> {
                            AboutScreen(
                                onBack = { currentScreen = lastTopLevelTab },
                                onShowMessage = { msg, err -> mainViewModel.showMessage(msg, err) }
                            )
                        }

                        else -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun TopLevelContent(
    currentScreen: AppScreen,
    mainState: com.example.viewmodel.MainUiState,
    user: com.example.model.GitHubUser,
    mainViewModel: GitiAppViewModel,
    browserViewModel: RepoBrowserViewModel,
    uploadEditorViewModel: UploadAndEditorViewModel,
    aiViewModel: AiAssistantViewModel,
    onNavigateTab: (AppScreen) -> Unit,
    onOpenScreen: (next: AppScreen, previous: AppScreen?) -> Unit
) {
    val strings = LocalAppStrings.current

    BackHandler(enabled = currentScreen != AppScreen.Home) {
        onNavigateTab(AppScreen.Home)
    }

    AnimatedContent(
        targetState = currentScreen,
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
        label = "tab_screen_transition"
    ) { screen ->
        when (screen) {
            AppScreen.Home -> {
                HomeScreen(
                    user = user,
                    allRepos = mainState.repos,
                    isLoading = mainState.isReposLoading,
                    isActionBusy = mainState.isRepoActionBusy,
                    searchQuery = mainState.repoSearchQuery,
                    onSearchChange = { mainViewModel.updateRepoSearch(it) },
                    onRefresh = { mainViewModel.loadRepositories() },
                    onOpenRepo = { repo ->
                        browserViewModel.openRepository(repo, strings)
                        onOpenScreen(AppScreen.RepoBrowser, AppScreen.Home)
                    },
                    onQuickUpload = { repo ->
                        uploadEditorViewModel.initUploadTarget(
                            repo = repo,
                            branch = repo.defaultBranch,
                            currentFolder = "",
                            defaultCommitMsg = strings.uploadDefaultCommitMessage
                        )
                        onOpenScreen(AppScreen.Upload, AppScreen.Home)
                    },
                    onCreateRepo = { name, desc, isPrivate, autoInit ->
                        mainViewModel.createRepository(name, desc, isPrivate, autoInit) { created ->
                            browserViewModel.openRepository(created, stringsFor(mainState.settings.language))
                            onOpenScreen(AppScreen.RepoBrowser, AppScreen.Home)
                        }
                    },
                    onRenameRepo = { repo, newName ->
                        mainViewModel.renameRepository(repo, newName) { updated ->
                            browserViewModel.updateCurrentRepo(updated)
                        }
                    },
                    onToggleRepoVisibility = { repo, makePrivate ->
                        mainViewModel.updateRepositoryVisibility(repo, makePrivate) { updated ->
                            browserViewModel.updateCurrentRepo(updated)
                        }
                    },
                    onDeleteRepo = { repo -> mainViewModel.deleteRepository(repo) },
                    onViewAllRepos = { onNavigateTab(AppScreen.Repositories) },
                    onOpenAiAssistant = {
                        aiViewModel.clearContext()
                        onOpenScreen(AppScreen.AiAssistant, AppScreen.Home)
                    },
                    onShowMessage = { msg, err -> mainViewModel.showMessage(msg, err) }
                )
            }

            AppScreen.Repositories -> {
                RepositoriesScreen(
                    repos = mainState.filteredRepos,
                    totalRepoCount = mainState.repos.size,
                    isLoading = mainState.isReposLoading,
                    isActionBusy = mainState.isRepoActionBusy,
                    searchQuery = mainState.repoSearchQuery,
                    activeFilter = mainState.repoFilter,
                    activeSort = mainState.repoSort,
                    onSearchChange = { mainViewModel.updateRepoSearch(it) },
                    onFilterChange = { mainViewModel.updateRepoFilter(it) },
                    onSortChange = { mainViewModel.updateRepoSort(it) },
                    onRefresh = { mainViewModel.loadRepositories() },
                    onOpenRepo = { repo ->
                        browserViewModel.openRepository(repo, strings)
                        onOpenScreen(AppScreen.RepoBrowser, AppScreen.Repositories)
                    },
                    onQuickUpload = { repo ->
                        uploadEditorViewModel.initUploadTarget(
                            repo = repo,
                            branch = repo.defaultBranch,
                            currentFolder = "",
                            defaultCommitMsg = strings.uploadDefaultCommitMessage
                        )
                        onOpenScreen(AppScreen.Upload, AppScreen.Repositories)
                    },
                    onCreateRepo = { name, desc, isPrivate, autoInit ->
                        mainViewModel.createRepository(name, desc, isPrivate, autoInit) { created ->
                            browserViewModel.openRepository(created, stringsFor(mainState.settings.language))
                            onOpenScreen(AppScreen.RepoBrowser, AppScreen.Repositories)
                        }
                    },
                    onRenameRepo = { repo, newName ->
                        mainViewModel.renameRepository(repo, newName) { updated ->
                            browserViewModel.updateCurrentRepo(updated)
                        }
                    },
                    onToggleRepoVisibility = { repo, makePrivate ->
                        mainViewModel.updateRepositoryVisibility(repo, makePrivate) { updated ->
                            browserViewModel.updateCurrentRepo(updated)
                        }
                    },
                    onDeleteRepo = { repo -> mainViewModel.deleteRepository(repo) },
                    onShowMessage = { msg, err -> mainViewModel.showMessage(msg, err) }
                )
            }

            AppScreen.Settings -> {
                SettingsScreen(
                    settings = mainState.settings,
                    user = mainState.user,
                    showBackButton = false,
                    onBack = { onNavigateTab(AppScreen.Home) },
                    onOpenAbout = { onOpenScreen(AppScreen.About, AppScreen.Settings) },
                    onSelectTheme = { mainViewModel.setThemeMode(it) },
                    onSelectLanguage = { mainViewModel.setLanguage(it) },
                    onSignOut = { mainViewModel.signOut() },
                    onShowMessage = { msg, err -> mainViewModel.showMessage(msg, err) }
                )
            }

            else -> Unit
        }
    }
}

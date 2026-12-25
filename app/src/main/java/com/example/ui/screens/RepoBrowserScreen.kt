package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderDelete
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.config.LocalAiStrings
import com.example.config.LocalAppStrings
import com.example.config.LocalDevOpsStrings
import com.example.model.GitHubRepo
import com.example.model.RepoItemType
import com.example.model.RepoTreeItem
import com.example.ui.components.ChangeRepoVisibilityDialog
import com.example.ui.components.ConfirmDeleteRepoDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.GitiAtmosphereBackground
import com.example.ui.components.GlassCard
import com.example.ui.components.LtrText
import com.example.ui.components.RenameDefaultBranchDialog
import com.example.ui.components.RenameRepoDialog
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSemanticColors
import com.example.utils.FolderMoveError
import com.example.utils.FolderMoveValidationResult
import com.example.utils.FormatUtils
import com.example.utils.PathError
import com.example.utils.PathValidationResult
import com.example.utils.RepoPathUtils
import com.example.viewmodel.RepoBrowserUiState

private data class PendingOverwriteAction(
    val conflicts: List<String>,
    val onConfirmOverwrite: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepoBrowserScreen(
    state: RepoBrowserUiState,
    onBackToRepos: () -> Unit,
    onNavigateUpFolder: () -> Boolean,
    onOpenFolder: (String) -> Unit,
    onBreadcrumbClick: (String) -> Unit,
    onSelectBranch: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenUpload: (GitHubRepo, branch: String, currentFolder: String) -> Unit,
    onOpenNewFileEditor: (GitHubRepo, branch: String, path: String) -> Unit,
    onEditFile: (RepoTreeItem) -> Unit,
    onRenameFile: (RepoTreeItem, String, allowOverwrite: Boolean) -> Unit,
    onMoveFile: (RepoTreeItem, String, allowOverwrite: Boolean) -> Unit,
    onMoveFolder: (RepoTreeItem, String, allowOverwrite: Boolean) -> Unit,
    onDeleteFile: (RepoTreeItem) -> Unit,
    onDeleteFolder: (RepoTreeItem) -> Unit,
    onRenameRepo: (GitHubRepo, String) -> Unit,
    onRenameDefaultBranch: (GitHubRepo, String) -> Unit,
    onToggleRepoVisibility: (GitHubRepo, Boolean) -> Unit,
    onDeleteRepo: (GitHubRepo) -> Unit,
    onOpenDevOps: (GitHubRepo) -> Unit,
    onOpenAiAssistant: (GitHubRepo, branch: String) -> Unit
) {
    val strings = LocalAppStrings.current
    val devOpsStrings = LocalDevOpsStrings.current
    val aiStrings = LocalAiStrings.current
    val semantic = LocalSemanticColors.current
    val repo = state.repo ?: return

    var showBranchDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showRepoRenameDialog by remember { mutableStateOf(false) }
    var showBranchRenameDialog by remember { mutableStateOf(false) }
    var showRepoVisibilityDialog by remember { mutableStateOf(false) }
    var showRepoDeleteDialog by remember { mutableStateOf(false) }
    var repoMenuExpanded by remember { mutableStateOf(false) }
    var fileToRename by remember { mutableStateOf<RepoTreeItem?>(null) }
    var itemToMove by remember { mutableStateOf<RepoTreeItem?>(null) }
    var fileToDelete by remember { mutableStateOf<RepoTreeItem?>(null) }
    var folderToDelete by remember { mutableStateOf<RepoTreeItem?>(null) }
    var pendingOverwrite by remember { mutableStateOf<PendingOverwriteAction?>(null) }

    val dirCount = remember(state.visibleItems) { state.visibleItems.count { it.type == RepoItemType.DIR } }
    val fileCount = remember(state.visibleItems) { state.visibleItems.count { it.type == RepoItemType.FILE } }

    BackHandler {
        if (!onNavigateUpFolder()) {
            onBackToRepos()
        }
    }

    GitiAtmosphereBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (!onNavigateUpFolder()) onBackToRepos()
                            },
                            modifier = Modifier.testTag("browser_back_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = strings.back,
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    },
                    title = {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                LtrText(
                                    text = repo.name,
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Icon(
                                    imageVector = if (repo.isPrivate) Icons.Rounded.Lock else Icons.Rounded.Public,
                                    contentDescription = if (repo.isPrivate) strings.privateBadge else strings.publicBadge,
                                    tint = if (repo.isPrivate) semantic.warning else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            LtrText(
                                text = repo.ownerLogin,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { onOpenAiAssistant(repo, state.activeBranch) },
                            enabled = !state.isMutating,
                            modifier = Modifier.testTag("browser_ai_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = aiStrings.openAiTooltip,
                                tint = MaterialTheme.colorScheme.tertiary
                            )
                        }
                        IconButton(
                            onClick = { onOpenDevOps(repo) },
                            enabled = !state.isMutating,
                            modifier = Modifier.testTag("browser_devops_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RocketLaunch,
                                contentDescription = devOpsStrings.openDevOpsTooltip,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = { showNewFileDialog = true },
                            enabled = !state.isMutating,
                            modifier = Modifier.testTag("browser_new_file_button")
                        ) {
                            Icon(
                                Icons.Rounded.NoteAdd,
                                contentDescription = strings.newFileTitle,
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { repoMenuExpanded = true },
                                enabled = !state.isMutating,
                                modifier = Modifier.testTag("browser_repo_menu_button")
                            ) {
                                Icon(
                                    Icons.Rounded.MoreVert,
                                    contentDescription = strings.repoActionsTitle,
                                    tint = MaterialTheme.colorScheme.onBackground
                                )
                            }
                            DropdownMenu(
                                expanded = repoMenuExpanded,
                                onDismissRequest = { repoMenuExpanded = false },
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                DropdownMenuItem(
                                    text = { Text(strings.uploadToRepo, color = MaterialTheme.colorScheme.onSurface) },
                                    leadingIcon = { Icon(Icons.Rounded.CloudUpload, contentDescription = null) },
                                    onClick = {
                                        repoMenuExpanded = false
                                        onOpenUpload(repo, state.activeBranch, state.currentPath)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(strings.newFileTitle, color = MaterialTheme.colorScheme.onSurface) },
                                    leadingIcon = { Icon(Icons.Rounded.NoteAdd, contentDescription = null) },
                                    onClick = {
                                        repoMenuExpanded = false
                                        showNewFileDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(devOpsStrings.devOpsTitle, color = MaterialTheme.colorScheme.onSurface) },
                                    leadingIcon = { Icon(Icons.Rounded.RocketLaunch, contentDescription = null) },
                                    onClick = {
                                        repoMenuExpanded = false
                                        onOpenDevOps(repo)
                                    },
                                    modifier = Modifier.testTag("browser_menu_devops_item")
                                )
                                if (repo.canAdmin) {
                                    DropdownMenuItem(
                                        text = { Text(strings.renameRepo, color = MaterialTheme.colorScheme.onSurface) },
                                        leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                                        onClick = {
                                            repoMenuExpanded = false
                                            showRepoRenameDialog = true
                                        },
                                        modifier = Modifier.testTag("browser_rename_repo_button")
                                    )
                                    DropdownMenuItem(
                                        text = { Text(strings.renameBranch, color = MaterialTheme.colorScheme.onSurface) },
                                        leadingIcon = { Icon(Icons.Rounded.AccountTree, contentDescription = null) },
                                        onClick = {
                                            repoMenuExpanded = false
                                            showBranchRenameDialog = true
                                        },
                                        modifier = Modifier.testTag("browser_rename_branch_button")
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (repo.isPrivate) strings.repoVisibilityMakePublic else strings.repoVisibilityMakePrivate,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (repo.isPrivate) Icons.Rounded.Public else Icons.Rounded.Lock,
                                                contentDescription = null,
                                                tint = if (repo.isPrivate) MaterialTheme.colorScheme.primary else semantic.warning
                                            )
                                        },
                                        onClick = {
                                            repoMenuExpanded = false
                                            showRepoVisibilityDialog = true
                                        },
                                        modifier = Modifier.testTag("browser_visibility_repo_button")
                                    )
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                DropdownMenuItem(
                                    text = { Text(strings.deleteRepo, color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.DeleteForever,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = {
                                        repoMenuExpanded = false
                                        showRepoDeleteDialog = true
                                    },
                                    modifier = Modifier.testTag("browser_delete_repo_button")
                                )
                            }
                        }
                    }
                )
            },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { onOpenUpload(repo, state.activeBranch, state.currentPath) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.testTag("browser_upload_fab")
                ) {
                    Icon(Icons.Rounded.CloudUpload, contentDescription = strings.uploadToRepo)
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp)
                        .padding(horizontal = 16.dp)
                ) {
                    // شريط معلومات المستودع: الفرع + عداد المجلدات والملفات
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = { if (state.branches.size > 1) showBranchDialog = true },
                            enabled = state.branches.size > 1,
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier.testTag("browser_branch_chip")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AccountTree,
                                    contentDescription = strings.branchLabel,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(15.dp)
                                )
                                LtrText(
                                    text = state.activeBranch,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1
                                )
                            }
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        if (!state.isLoading && state.errorMessage == null && state.visibleItems.isNotEmpty()) {
                            if (dirCount > 0) {
                                StatusPill(
                                    text = "$dirCount ${strings.browserFoldersLabel}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            }
                            StatusPill(
                                text = "$fileCount ${strings.browserFilesLabel}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = { Text(strings.browserSearchHint) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = strings.close)
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = semantic.glassFill,
                            unfocusedContainerColor = semantic.glassFill,
                            focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            unfocusedBorderColor = semantic.glassBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("browser_search_input")
                    )

                    // مسار المجلدات (Breadcrumbs — دائماً LTR)
                    Spacer(modifier = Modifier.height(8.dp))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Surface(
                                onClick = { onBreadcrumbClick("") },
                                shape = RoundedCornerShape(10.dp),
                                color = if (state.currentPath.isEmpty()) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                modifier = Modifier.testTag("breadcrumb_root")
                            ) {
                                Text(
                                    text = strings.rootFolderLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (state.currentPath.isEmpty()) FontWeight.Bold else FontWeight.Medium,
                                    color = if (state.currentPath.isEmpty()) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }

                            val segments = state.currentPath.split('/').filter { it.isNotEmpty() }
                            var runningPath = ""
                            segments.forEachIndexed { index, seg ->
                                runningPath = if (runningPath.isEmpty()) seg else "$runningPath/$seg"
                                val target = runningPath
                                val isLast = index == segments.lastIndex
                                Text(
                                    text = "/",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Surface(
                                    onClick = { onBreadcrumbClick(target) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isLast) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    }
                                ) {
                                    Text(
                                        text = seg,
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                        fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isLast) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    PullToRefreshBox(
                        isRefreshing = state.isLoading,
                        onRefresh = onRefresh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("browser_pull_to_refresh")
                    ) {
                        when {
                            state.isLoading && state.fullTree.isEmpty() || state.isMutating -> {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator()
                                }
                            }

                            state.errorMessage != null -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState()),
                                    contentAlignment = Alignment.Center
                                ) {
                                    EmptyStateView(
                                        icon = Icons.Rounded.Warning,
                                        title = state.errorMessage,
                                        subtitle = repo.fullName,
                                        actionLabel = strings.retry,
                                        onAction = onRefresh
                                    )
                                }
                            }

                            state.visibleItems.isEmpty() && state.searchQuery.isNotBlank() -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState()),
                                    contentAlignment = Alignment.Center
                                ) {
                                    EmptyStateView(
                                        icon = Icons.Rounded.Search,
                                        title = strings.browserFilterEmptyTitle,
                                        subtitle = strings.browserFilterEmptySubtitle
                                    )
                                }
                            }

                            state.visibleItems.isEmpty() -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState()),
                                    contentAlignment = Alignment.Center
                                ) {
                                    EmptyStateView(
                                        icon = Icons.Rounded.Folder,
                                        title = strings.browserEmptyTitle,
                                        subtitle = strings.browserEmptySubtitle,
                                        actionLabel = strings.uploadToRepo,
                                        onAction = { onOpenUpload(repo, state.activeBranch, state.currentPath) }
                                    )
                                }
                            }

                            else -> {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(bottom = 96.dp, top = 2.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(state.visibleItems, key = { "${it.type}_${it.path}" }) { item ->
                                        RepoTreeRow(
                                            item = item,
                                            showFullPath = state.searchQuery.isNotBlank(),
                                            onClick = {
                                                if (item.type == RepoItemType.DIR) {
                                                    onOpenFolder(item.path)
                                                } else {
                                                    onEditFile(item)
                                                }
                                            },
                                            onEdit = { onEditFile(item) },
                                            onRename = { fileToRename = item },
                                            onMove = { itemToMove = item },
                                            onDeleteFile = { fileToDelete = item },
                                            onDeleteFolder = { folderToDelete = item }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBranchDialog) {
        AlertDialog(
            onDismissRequest = { showBranchDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(24.dp),
            title = { Text(strings.switchBranchTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.branches.forEach { branch ->
                        val isSelected = branch.name == state.activeBranch
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showBranchDialog = false
                                    onSelectBranch(branch.name)
                                },
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                else Color.Transparent
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                LtrText(
                                    text = branch.name,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                )
                                if (isSelected) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                OutlinedButton(
                    onClick = { showBranchDialog = false },
                    shape = RoundedCornerShape(12.dp)
                ) { Text(strings.close) }
            }
        )
    }

    if (showNewFileDialog) {
        var newPath by remember {
            mutableStateOf(if (state.currentPath.isEmpty()) "" else "${state.currentPath}/")
        }
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(24.dp),
            title = { Text(strings.newFileTitle, fontWeight = FontWeight.Bold) },
            text = {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = newPath,
                        onValueChange = { newPath = it },
                        label = { Text(strings.newFilePathLabel) },
                        placeholder = { Text(strings.newFilePathHint) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("new_file_path_input")
                    )
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showNewFileDialog = false },
                    shape = RoundedCornerShape(12.dp)
                ) { Text(strings.cancel) }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showNewFileDialog = false
                        onOpenNewFileEditor(repo, state.activeBranch, newPath)
                    },
                    enabled = newPath.trim().trim('/').isNotEmpty(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("new_file_confirm_button")
                ) { Text(strings.create) }
            }
        )
    }

    // نافذة إعادة تسمية الملف المطوّرة (مع التحقق من المسار وكشف التعارضات)
    fileToRename?.let { item ->
        var newPath by remember(item.path) { mutableStateOf(item.path) }
        val validation = remember(newPath, item.path) {
            RepoPathUtils.validateFilePath(newPath, currentPath = item.path)
        }
        val errorText = when (validation) {
            is PathValidationResult.Invalid -> when (validation.error) {
                PathError.EMPTY, PathError.SAME_AS_SOURCE -> null
                PathError.TRAILING_SLASH, PathError.INVALID_SEGMENT -> strings.invalidPathError
            }
            is PathValidationResult.Valid -> null
        }
        val canSubmit = validation is PathValidationResult.Valid

        AlertDialog(
            onDismissRequest = { fileToRename = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(24.dp),
            icon = {
                Icon(
                    Icons.Rounded.DriveFileRenameOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text(strings.renameTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = strings.renameCurrentPathLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LtrText(
                                text = item.path,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = newPath,
                            onValueChange = { newPath = it },
                            label = { Text(strings.renameNewPathLabel) },
                            singleLine = true,
                            isError = errorText != null,
                            supportingText = errorText?.let { { Text(it) } },
                            shape = RoundedCornerShape(14.dp),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("rename_file_input")
                        )
                    }

                    Text(
                        text = strings.renameFolderMoveHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { fileToRename = null },
                    shape = RoundedCornerShape(12.dp)
                ) { Text(strings.cancel) }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val validPath = (validation as? PathValidationResult.Valid)?.normalizedPath ?: return@Button
                        val conflicts = RepoPathUtils.detectConflicts(
                            targetPaths = listOf(validPath),
                            movingOldPaths = setOf(item.path),
                            allItems = state.fullTree
                        )
                        fileToRename = null
                        if (conflicts.isNotEmpty()) {
                            pendingOverwrite = PendingOverwriteAction(
                                conflicts = conflicts,
                                onConfirmOverwrite = { onRenameFile(item, validPath, true) }
                            )
                        } else {
                            onRenameFile(item, validPath, false)
                        }
                    },
                    enabled = canSubmit,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("rename_file_confirm_button")
                ) { Text(strings.rename) }
            }
        )
    }

    // نافذة نقل الملف أو المجلد
    itemToMove?.let { item ->
        MoveItemDialog(
            item = item,
            allItems = state.fullTree,
            onDismiss = { itemToMove = null },
            onConfirmMove = { destinationFolder ->
                itemToMove = null
                if (item.type == RepoItemType.FILE) {
                    val moveValidation = RepoPathUtils.computeFileMovePath(item.path, destinationFolder)
                    if (moveValidation is PathValidationResult.Valid) {
                        val conflicts = RepoPathUtils.detectConflicts(
                            targetPaths = listOf(moveValidation.normalizedPath),
                            movingOldPaths = setOf(item.path),
                            allItems = state.fullTree
                        )
                        if (conflicts.isNotEmpty()) {
                            pendingOverwrite = PendingOverwriteAction(
                                conflicts = conflicts,
                                onConfirmOverwrite = { onMoveFile(item, destinationFolder, true) }
                            )
                        } else {
                            onMoveFile(item, destinationFolder, false)
                        }
                    } else {
                        onMoveFile(item, destinationFolder, false)
                    }
                } else {
                    val folderValidation = RepoPathUtils.validateFolderDestination(item.path, destinationFolder)
                    if (folderValidation is FolderMoveValidationResult.Valid) {
                        val mapping = RepoPathUtils.computeFolderMoveMapping(
                            sourceFolder = folderValidation.sourceFolder,
                            newFolderPath = folderValidation.newFolderPath,
                            allItems = state.fullTree
                        )
                        val conflicts = RepoPathUtils.detectConflicts(
                            targetPaths = mapping.map { it.second },
                            movingOldPaths = mapping.map { it.first.path }.toSet(),
                            allItems = state.fullTree
                        )
                        if (conflicts.isNotEmpty()) {
                            pendingOverwrite = PendingOverwriteAction(
                                conflicts = conflicts,
                                onConfirmOverwrite = { onMoveFolder(item, destinationFolder, true) }
                            )
                        } else {
                            onMoveFolder(item, destinationFolder, false)
                        }
                    } else {
                        onMoveFolder(item, destinationFolder, false)
                    }
                }
            }
        )
    }

    // تأكيد الاستبدال عند تعارض المسارات
    pendingOverwrite?.let { pending ->
        AlertDialog(
            onDismissRequest = { pendingOverwrite = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(24.dp),
            icon = {
                Icon(Icons.Rounded.Warning, contentDescription = null, tint = semantic.warning)
            },
            title = { Text(strings.moveOverwriteTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(strings.moveOverwriteWarning, style = MaterialTheme.typography.bodyMedium)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = semantic.warningContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            pending.conflicts.take(5).forEach { conflictPath ->
                                LtrText(
                                    text = conflictPath,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = semantic.onWarningContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (pending.conflicts.size > 5) {
                                Text(
                                    text = "+${pending.conflicts.size - 5}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.onWarningContainer
                                )
                            }
                        }
                    }
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { pendingOverwrite = null },
                    shape = RoundedCornerShape(12.dp)
                ) { Text(strings.cancel) }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val action = pending.onConfirmOverwrite
                        pendingOverwrite = null
                        action()
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_overwrite_move_button")
                ) { Text(strings.moveOverwriteConfirm) }
            }
        )
    }

    fileToDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { fileToDelete = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(24.dp),
            icon = {
                Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            },
            title = { Text(strings.deleteFileTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(strings.deleteFileWarning)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        LtrText(
                            text = item.path,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { fileToDelete = null },
                    shape = RoundedCornerShape(12.dp)
                ) { Text(strings.cancel) }
            },
            confirmButton = {
                Button(
                    onClick = {
                        fileToDelete = null
                        onDeleteFile(item)
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_file_button")
                ) { Text(strings.delete) }
            }
        )
    }

    folderToDelete?.let { folder ->
        val count = state.countFilesInsideFolder(folder.path)
        AlertDialog(
            onDismissRequest = { folderToDelete = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(24.dp),
            icon = {
                Icon(Icons.Rounded.FolderDelete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            },
            title = {
                Text(
                    strings.deleteFolderTitle,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(strings.deleteFolderWarningPrefix)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            LtrText(
                                text = folder.path,
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = "${strings.deleteFolderCountLabel} $count",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { folderToDelete = null },
                    shape = RoundedCornerShape(12.dp)
                ) { Text(strings.cancel) }
            },
            confirmButton = {
                Button(
                    onClick = {
                        folderToDelete = null
                        onDeleteFolder(folder)
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_folder_button")
                ) { Text(strings.delete) }
            }
        )
    }

    if (showRepoRenameDialog) {
        RenameRepoDialog(
            repo = repo,
            onDismiss = { showRepoRenameDialog = false },
            onConfirm = { newName ->
                showRepoRenameDialog = false
                onRenameRepo(repo, newName)
            }
        )
    }

    if (showBranchRenameDialog) {
        RenameDefaultBranchDialog(
            repo = repo,
            onDismiss = { showBranchRenameDialog = false },
            onConfirm = { newBranchName ->
                showBranchRenameDialog = false
                onRenameDefaultBranch(repo, newBranchName)
            }
        )
    }

    if (showRepoVisibilityDialog) {
        ChangeRepoVisibilityDialog(
            repo = repo,
            onDismiss = { showRepoVisibilityDialog = false },
            onConfirm = { makePrivate ->
                showRepoVisibilityDialog = false
                onToggleRepoVisibility(repo, makePrivate)
            }
        )
    }

    if (showRepoDeleteDialog) {
        ConfirmDeleteRepoDialog(
            repo = repo,
            onDismiss = { showRepoDeleteDialog = false },
            onConfirmDelete = {
                showRepoDeleteDialog = false
                onDeleteRepo(repo)
            }
        )
    }
}

@Composable
private fun MoveItemDialog(
    item: RepoTreeItem,
    allItems: List<RepoTreeItem>,
    onDismiss: () -> Unit,
    onConfirmMove: (destinationFolder: String) -> Unit
) {
    val strings = LocalAppStrings.current
    val currentParent = remember(item.path) { item.path.substringBeforeLast('/', "") }
    var destination by remember(item.path) { mutableStateOf(currentParent) }
    val availableFolders = remember(allItems, item.path, item.type) {
        RepoPathUtils.availableDestinationFolders(
            allItems = allItems,
            excludedPrefix = if (item.type == RepoItemType.DIR) item.path else null
        )
    }

    val validationError = remember(destination, item.path, item.type) {
        if (item.type == RepoItemType.FILE) {
            when (val res = RepoPathUtils.computeFileMovePath(item.path, destination)) {
                is PathValidationResult.Valid -> null
                is PathValidationResult.Invalid -> when (res.error) {
                    PathError.SAME_AS_SOURCE -> null
                    else -> strings.invalidPathError
                }
            }
        } else {
            when (val res = RepoPathUtils.validateFolderDestination(item.path, destination)) {
                is FolderMoveValidationResult.Valid -> null
                is FolderMoveValidationResult.Invalid -> when (res.error) {
                    FolderMoveError.INTO_SELF_OR_DESCENDANT -> strings.moveFolderIntoSelfError
                    FolderMoveError.SAME_AS_SOURCE -> null
                    else -> strings.invalidPathError
                }
            }
        }
    }

    val canSubmit = remember(destination, item.path, item.type) {
        if (item.type == RepoItemType.FILE) {
            RepoPathUtils.computeFileMovePath(item.path, destination) is PathValidationResult.Valid
        } else {
            RepoPathUtils.validateFolderDestination(item.path, destination) is FolderMoveValidationResult.Valid
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(24.dp),
        icon = {
            Icon(
                Icons.AutoMirrored.Rounded.DriveFileMove,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = if (item.type == RepoItemType.DIR) strings.moveFolderTitle else strings.moveFileTitle,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = strings.moveCurrentPathLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LtrText(
                            text = item.path,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = destination,
                        onValueChange = { destination = it },
                        label = { Text(strings.moveDestinationLabel) },
                        placeholder = { Text(strings.moveDestinationHint) },
                        singleLine = true,
                        isError = validationError != null,
                        supportingText = validationError?.let { { Text(it) } },
                        shape = RoundedCornerShape(14.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("move_destination_input")
                    )
                }

                Text(
                    text = strings.moveQuickPickFolders,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val rootSelected = RepoPathUtils.normalizeDestinationFolder(destination).isEmpty()
                        FilterChip(
                            selected = rootSelected,
                            onClick = { destination = "" },
                            label = {
                                Text(
                                    "/ (${strings.rootFolderLabel})",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                        availableFolders.take(25).forEach { folderPath ->
                            val selected = RepoPathUtils.normalizeDestinationFolder(destination) == folderPath
                            FilterChip(
                                selected = selected,
                                onClick = { destination = folderPath },
                                label = {
                                    Text(
                                        folderPath,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        maxLines = 1
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp)
            ) { Text(strings.cancel) }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmMove(destination) },
                enabled = canSubmit,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("move_item_confirm_button")
            ) { Text(strings.actionMove) }
        }
    )
}

@Composable
private fun RepoTreeRow(
    item: RepoTreeItem,
    showFullPath: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDeleteFile: () -> Unit,
    onDeleteFolder: () -> Unit
) {
    val strings = LocalAppStrings.current
    var menuExpanded by remember { mutableStateOf(false) }

    val (icon: ImageVector, accent: Color) = when {
        item.type == RepoItemType.DIR -> Icons.Rounded.Folder to MaterialTheme.colorScheme.primary
        item.name.substringAfterLast('.', "").lowercase() in setOf(
            "png", "jpg", "jpeg", "gif", "webp", "svg", "ico"
        ) -> Icons.Rounded.Image to MaterialTheme.colorScheme.tertiary
        item.name.substringAfterLast('.', "").lowercase() in setOf(
            "kt", "java", "py", "js", "ts", "tsx", "jsx", "swift", "dart", "go", "rs",
            "cpp", "c", "h", "cs", "html", "css", "xml", "json", "gradle", "kts", "yml", "yaml", "sh"
        ) -> Icons.Rounded.Code to MaterialTheme.colorScheme.secondary
        else -> Icons.Rounded.Description to MaterialTheme.colorScheme.onSurfaceVariant
    }

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("tree_item_${item.name}"),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                LtrText(
                    text = if (showFullPath) item.path else item.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    fontWeight = if (item.type == RepoItemType.DIR) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (item.type == RepoItemType.FILE) {
                    Text(
                        text = FormatUtils.formatBytes(item.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag("tree_menu_${item.name}")
                ) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = strings.openMenu,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    if (item.type == RepoItemType.FILE) {
                        DropdownMenuItem(
                            text = { Text(strings.fileActionEdit, color = MaterialTheme.colorScheme.onSurface) },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(strings.fileActionRename, color = MaterialTheme.colorScheme.onSurface) },
                            leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(strings.actionMove, color = MaterialTheme.colorScheme.onSurface) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onMove()
                            },
                            modifier = Modifier.testTag("tree_move_file_${item.name}")
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        DropdownMenuItem(
                            text = { Text(strings.fileActionDelete, color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.DeleteForever,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDeleteFile()
                            }
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text(strings.actionMove, color = MaterialTheme.colorScheme.onSurface) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onMove()
                            },
                            modifier = Modifier.testTag("tree_move_folder_${item.name}")
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        DropdownMenuItem(
                            text = { Text(strings.folderActionDelete, color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.FolderDelete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDeleteFolder()
                            }
                        )
                    }
                }
            }
        }
    }
}

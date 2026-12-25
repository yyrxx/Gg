package com.example.ui.screens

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.config.LocalAppStrings
import com.example.model.GitHubRepo
import com.example.model.RepoFilter
import com.example.model.RepoSort
import com.example.ui.components.ChangeRepoVisibilityDialog
import com.example.ui.components.ConfirmDeleteRepoDialog
import com.example.ui.components.CreateRepoDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.RenameRepoDialog
import com.example.ui.components.RepositoryCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalSemanticColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepositoriesScreen(
    repos: List<GitHubRepo>,
    totalRepoCount: Int,
    isLoading: Boolean,
    isActionBusy: Boolean,
    searchQuery: String,
    activeFilter: RepoFilter,
    activeSort: RepoSort,
    onSearchChange: (String) -> Unit,
    onFilterChange: (RepoFilter) -> Unit,
    onSortChange: (RepoSort) -> Unit,
    onRefresh: () -> Unit,
    onOpenRepo: (GitHubRepo) -> Unit,
    onQuickUpload: (GitHubRepo) -> Unit,
    onCreateRepo: (name: String, desc: String, isPrivate: Boolean, autoInit: Boolean) -> Unit,
    onRenameRepo: (GitHubRepo, String) -> Unit,
    onToggleRepoVisibility: (GitHubRepo, Boolean) -> Unit,
    onDeleteRepo: (GitHubRepo) -> Unit,
    onShowMessage: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val semantic = LocalSemanticColors.current

    var showCreateDialog by remember { mutableStateOf(false) }
    var repoToRename by remember { mutableStateOf<GitHubRepo?>(null) }
    var repoToToggleVisibility by remember { mutableStateOf<GitHubRepo?>(null) }
    var repoToDelete by remember { mutableStateOf<GitHubRepo?>(null) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val sortLabel = when (activeSort) {
        RepoSort.UPDATED -> strings.sortUpdated
        RepoSort.NAME -> strings.sortName
        RepoSort.STARS -> strings.sortStars
        RepoSort.SIZE -> strings.sortSize
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(10.dp))

            // شريط العنوان
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = strings.reposTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    StatusPill(
                        text = if (repos.size == totalRepoCount) "${repos.size}" else "${repos.size}/$totalRepoCount",
                        color = MaterialTheme.colorScheme.primary,
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // حقل البحث
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text(strings.reposSearchHint) },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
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
                    .testTag("repo_search_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            // صف التصفية + الفرز
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = activeFilter == RepoFilter.ALL,
                    onClick = { onFilterChange(RepoFilter.ALL) },
                    label = { Text(strings.filterAll) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier.testTag("filter_all_chip")
                )

                FilterChip(
                    selected = activeFilter == RepoFilter.PUBLIC,
                    onClick = { onFilterChange(RepoFilter.PUBLIC) },
                    label = { Text(strings.filterPublic) },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.Public,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier.testTag("filter_public_chip")
                )

                FilterChip(
                    selected = activeFilter == RepoFilter.PRIVATE,
                    onClick = { onFilterChange(RepoFilter.PRIVATE) },
                    label = { Text(strings.filterPrivate) },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = semantic.warningContainer,
                        selectedLabelColor = semantic.onWarningContainer,
                        selectedLeadingIconColor = semantic.onWarningContainer
                    ),
                    modifier = Modifier.testTag("filter_private_chip")
                )

                Box {
                    AssistChip(
                        onClick = { sortMenuExpanded = true },
                        label = { Text(sortLabel) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = strings.sortTitle,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("repo_sort_chip")
                    )
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        listOf(
                            RepoSort.UPDATED to strings.sortUpdated,
                            RepoSort.NAME to strings.sortName,
                            RepoSort.STARS to strings.sortStars,
                            RepoSort.SIZE to strings.sortSize
                        ).forEach { (sort, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                trailingIcon = if (activeSort == sort) {
                                    {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else null,
                                onClick = {
                                    sortMenuExpanded = false
                                    onSortChange(sort)
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            PullToRefreshBox(
                isRefreshing = isLoading,
                onRefresh = onRefresh,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("repos_pull_to_refresh")
            ) {
                when {
                    isLoading && repos.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }

                    repos.isEmpty() && searchQuery.isNotBlank() -> {
                        EmptyStateView(
                            icon = Icons.Rounded.Search,
                            title = strings.noSearchResults,
                            subtitle = strings.reposSearchHint
                        )
                    }

                    repos.isEmpty() -> {
                        EmptyStateView(
                            icon = Icons.Rounded.FolderCopy,
                            title = strings.noReposTitle,
                            subtitle = strings.noReposSubtitle,
                            actionLabel = strings.createRepoTitle,
                            onAction = { showCreateDialog = true }
                        )
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 2.dp, bottom = 92.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(repos, key = { it.id }) { repo ->
                                RepositoryCard(
                                    repo = repo,
                                    enabled = !isActionBusy,
                                    onOpen = { onOpenRepo(repo) },
                                    onQuickUpload = { onQuickUpload(repo) },
                                    onRename = { repoToRename = it },
                                    onToggleVisibility = { repoToToggleVisibility = it },
                                    onDelete = { repoToDelete = repo },
                                    onCopiedMessage = { msg -> onShowMessage(msg, false) }
                                )
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showCreateDialog = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .testTag("create_repo_fab")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = strings.createRepoTitle)
        }
    }

    if (showCreateDialog) {
        CreateRepoDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { name, desc, isPrivate, autoInit ->
                showCreateDialog = false
                onCreateRepo(name, desc, isPrivate, autoInit)
            }
        )
    }

    repoToRename?.let { repo ->
        RenameRepoDialog(
            repo = repo,
            onDismiss = { repoToRename = null },
            onConfirm = { newName ->
                repoToRename = null
                onRenameRepo(repo, newName)
            }
        )
    }

    repoToToggleVisibility?.let { repo ->
        ChangeRepoVisibilityDialog(
            repo = repo,
            onDismiss = { repoToToggleVisibility = null },
            onConfirm = { makePrivate ->
                repoToToggleVisibility = null
                onToggleRepoVisibility(repo, makePrivate)
            }
        )
    }

    repoToDelete?.let { repo ->
        ConfirmDeleteRepoDialog(
            repo = repo,
            onDismiss = { repoToDelete = null },
            onConfirmDelete = {
                repoToDelete = null
                onDeleteRepo(repo)
            }
        )
    }
}

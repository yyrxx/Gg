package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.config.LocalAiStrings
import com.example.config.LocalAppStrings
import com.example.model.AuthMethod
import com.example.model.GitHubRepo
import com.example.model.GitHubUser
import com.example.ui.components.ChangeRepoVisibilityDialog
import com.example.ui.components.ConfirmDeleteRepoDialog
import com.example.ui.components.CreateRepoDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.GlassCard
import com.example.ui.components.LtrText
import com.example.ui.components.RenameRepoDialog
import com.example.ui.components.RepositoryCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.UserAvatar
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSemanticColors
import com.example.utils.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    user: GitHubUser,
    allRepos: List<GitHubRepo>,
    isLoading: Boolean,
    isActionBusy: Boolean,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenRepo: (GitHubRepo) -> Unit,
    onQuickUpload: (GitHubRepo) -> Unit,
    onCreateRepo: (name: String, desc: String, isPrivate: Boolean, autoInit: Boolean) -> Unit,
    onRenameRepo: (GitHubRepo, String) -> Unit,
    onToggleRepoVisibility: (GitHubRepo, Boolean) -> Unit,
    onDeleteRepo: (GitHubRepo) -> Unit,
    onViewAllRepos: () -> Unit,
    onOpenAiAssistant: () -> Unit,
    onShowMessage: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val aiStrings = LocalAiStrings.current
    val semantic = LocalSemanticColors.current

    var showCreateDialog by remember { mutableStateOf(false) }
    var repoToRename by remember { mutableStateOf<GitHubRepo?>(null) }
    var repoToToggleVisibility by remember { mutableStateOf<GitHubRepo?>(null) }
    var repoToDelete by remember { mutableStateOf<GitHubRepo?>(null) }

    val publicCount = if (allRepos.isNotEmpty()) allRepos.count { !it.isPrivate } else user.publicRepos
    val privateCount = if (allRepos.isNotEmpty()) allRepos.count { it.isPrivate } else (user.totalPrivateRepos ?: 0)
    val totalCount = if (allRepos.isNotEmpty()) allRepos.size else (publicCount + privateCount)
    val totalStars = remember(allRepos) { allRepos.sumOf { it.stargazersCount } }

    val displayedRepos = remember(allRepos, searchQuery) {
        val sorted = allRepos.sortedByDescending { it.updatedAt.orEmpty() }
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            sorted.take(5)
        } else {
            sorted.filter { repo ->
                repo.name.lowercase().contains(q) ||
                    (repo.description?.lowercase()?.contains(q) == true) ||
                    (repo.language?.lowercase()?.contains(q) == true)
            }.take(10)
        }
    }

    PullToRefreshBox(
        isRefreshing = isLoading,
        onRefresh = onRefresh,
        modifier = modifier
            .fillMaxSize()
            .testTag("home_pull_to_refresh"),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. بطاقة الملف الشخصي والترحيب
            item(key = "home_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    UserAvatar(
                        avatarUrl = user.avatarUrl,
                        fallbackText = user.login,
                        size = 52.dp,
                        showRing = true
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.homeGreeting,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = user.name?.takeIf { it.isNotBlank() } ?: user.login,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LtrText(
                                text = "@${user.login}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.primary
                            )
                            StatusPill(
                                text = if (user.authMethod == AuthMethod.OAUTH) "OAuth" else "PAT",
                                color = semantic.onSuccessContainer,
                                containerColor = semantic.successContainer
                            )
                        }
                    }
                }
            }

            // 2. البحث السريع
            item(key = "home_search") {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text(strings.homeQuickSearchHint) },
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
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = semantic.glassFill,
                        unfocusedContainerColor = semantic.glassFill,
                        focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                        unfocusedBorderColor = semantic.glassBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_quick_search_input")
                )
            }

            // 3. بطاقة الإحصائيات (بيانات حقيقية فقط)
            item(key = "home_stats") {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = strings.homeStatsTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = strings.appName,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatTile(
                                icon = Icons.Rounded.FolderCopy,
                                label = strings.statTotalRepos,
                                value = FormatUtils.formatCompactCount(totalCount),
                                accent = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            StatTile(
                                icon = Icons.Rounded.Public,
                                label = strings.statPublicRepos,
                                value = FormatUtils.formatCompactCount(publicCount),
                                accent = semantic.success,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatTile(
                                icon = Icons.Rounded.Lock,
                                label = strings.statPrivateRepos,
                                value = FormatUtils.formatCompactCount(privateCount),
                                accent = semantic.warning,
                                modifier = Modifier.weight(1f)
                            )
                            StatTile(
                                icon = Icons.Rounded.Star,
                                label = strings.statTotalStars,
                                value = FormatUtils.formatCompactCount(totalStars),
                                accent = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // 4. إجراءات سريعة (إنشاء مستودع + عرض الكل)
            item(key = "home_quick_actions") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(title = strings.homeQuickActions)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuickActionCard(
                            icon = Icons.Rounded.Add,
                            title = strings.createRepoTitle,
                            subtitle = strings.homeNewRepoSubtitle,
                            accent = MaterialTheme.colorScheme.primary,
                            isPrimary = true,
                            testTag = "home_create_repo_card",
                            onClick = { showCreateDialog = true },
                            modifier = Modifier.weight(1f)
                        )
                        QuickActionCard(
                            icon = Icons.Rounded.FolderCopy,
                            title = strings.navRepos,
                            subtitle = strings.homeBrowseAllSubtitle,
                            accent = MaterialTheme.colorScheme.secondary,
                            isPrimary = false,
                            testTag = "home_browse_repos_card",
                            onClick = onViewAllRepos,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    QuickActionCard(
                        icon = Icons.Rounded.AutoAwesome,
                        title = aiStrings.homeCardTitle,
                        subtitle = aiStrings.homeCardSubtitle,
                        accent = MaterialTheme.colorScheme.tertiary,
                        isPrimary = false,
                        testTag = "home_ai_assistant_card",
                        onClick = onOpenAiAssistant,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // 5. عنوان أحدث المستودعات
            item(key = "home_recent_header") {
                SectionHeader(
                    title = if (searchQuery.isBlank()) strings.homeRecentRepos else strings.navRepos,
                    actionLabel = strings.homeViewAll,
                    onAction = onViewAllRepos
                )
            }

            // 6. قائمة أحدث المستودعات
            when {
                isLoading && allRepos.isEmpty() -> {
                    item(key = "home_loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }

                displayedRepos.isEmpty() && searchQuery.isNotBlank() -> {
                    item(key = "home_empty_search") {
                        EmptyStateView(
                            icon = Icons.Rounded.Search,
                            title = strings.noSearchResults,
                            subtitle = strings.reposSearchHint
                        )
                    }
                }

                displayedRepos.isEmpty() -> {
                    item(key = "home_empty") {
                        EmptyStateView(
                            icon = Icons.Rounded.FolderCopy,
                            title = strings.noReposTitle,
                            subtitle = strings.noReposSubtitle,
                            actionLabel = strings.createRepoTitle,
                            onAction = { showCreateDialog = true }
                        )
                    }
                }

                else -> {
                    items(displayedRepos, key = { it.id }) { repo ->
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

@Composable
private fun StatTile(
    icon: ImageVector,
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun QuickActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    isPrimary: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalSemanticColors.current
    val container = if (isPrimary) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        semantic.glassFill
    }
    val border = if (isPrimary) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
    } else {
        semantic.glassBorder
    }

    GlassCard(
        modifier = modifier
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(20.dp),
        containerColor = container,
        borderColor = border
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

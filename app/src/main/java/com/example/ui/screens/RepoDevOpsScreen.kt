package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.config.LocalAppStrings
import com.example.config.LocalDevOpsStrings
import com.example.data.ArtifactManager
import com.example.model.AppLanguage
import com.example.model.DevOpsTab
import com.example.ui.components.GitiAtmosphereBackground
import com.example.ui.components.LtrText
import com.example.ui.screens.devops.ActionsBuildTab
import com.example.ui.screens.devops.PagesTab
import com.example.ui.screens.devops.SecretsAndVarsTab
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.viewmodel.RepoDevOpsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepoDevOpsScreen(
    viewModel: RepoDevOpsViewModel,
    artifactManager: ArtifactManager,
    onBack: () -> Unit,
    onRequestNotificationPermissionAndRun: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val appStrings = LocalAppStrings.current
    val ds = LocalDevOpsStrings.current
    val isArabic = appStrings.language == AppLanguage.AR

    val repo by viewModel.repo.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val pagesState by viewModel.pagesState.collectAsStateWithLifecycle()
    val actionsState by viewModel.actionsState.collectAsStateWithLifecycle()
    val secretsState by viewModel.secretsState.collectAsStateWithLifecycle()

    BackHandler(onBack = onBack)

    val currentRepo = repo ?: return

    val tabs = listOf(
        DevOpsTab.PAGES to ds.tabPages,
        DevOpsTab.ACTIONS to ds.tabActions,
        DevOpsTab.SECRETS to ds.tabSecrets
    )

    GitiAtmosphereBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("devops_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = appStrings.back,
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = ds.devOpsTitle,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1
                            )
                            LtrText(
                                text = currentRepo.fullName,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                )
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
                        .widthIn(max = 780.dp)
                ) {
                    PrimaryTabRow(
                        selectedTabIndex = tabs.indexOfFirst { it.first == activeTab }.coerceAtLeast(0),
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.primary,
                        divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        tabs.forEach { (tab, label) ->
                            val isSelected = activeTab == tab
                            Tab(
                                selected = isSelected,
                                onClick = {
                                    viewModel.selectTab(tab, appStrings, ds, isArabic)
                                },
                                selectedContentColor = MaterialTheme.colorScheme.primary,
                                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                text = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                modifier = Modifier.testTag("devops_tab_${tab.name.lowercase()}")
                            )
                        }
                    }

                    when (activeTab) {
                        DevOpsTab.PAGES -> {
                            PagesTab(
                                repo = currentRepo,
                                state = pagesState,
                                onRefresh = { viewModel.loadPages(appStrings) },
                                onEnableOrUpdate = { buildType, branch, path ->
                                    viewModel.enableOrUpdatePages(buildType, branch, path, appStrings, ds)
                                },
                                onDisable = { viewModel.disablePages(appStrings, ds) },
                                onAddNoJekyll = { viewModel.addNoJekyll(appStrings, ds) },
                                onSaveCustomDomain = { domain ->
                                    viewModel.requestCustomDomainUpdate(domain, appStrings, ds)
                                },
                                onConfirmCnameOverwrite = { viewModel.confirmCnameOverwrite(appStrings, ds) },
                                onDismissCnameOverwrite = { viewModel.dismissCnameOverwrite() },
                                onToggleHttps = { enforced -> viewModel.toggleHttpsEnforced(enforced, appStrings) },
                                onToast = { msg, err ->
                                    onToast(msg, err)
                                    viewModel.clearMessages()
                                }
                            )
                        }

                        DevOpsTab.ACTIONS -> {
                            ActionsBuildTab(
                                state = actionsState,
                                isArabic = isArabic,
                                artifactManager = artifactManager,
                                onRefresh = { viewModel.loadActionsOverview(appStrings, ds, isArabic) },
                                onSelectWorkflow = { path -> viewModel.selectWorkflowFile(path, appStrings, ds, isArabic) },
                                onMoveWorkflow = { src -> viewModel.moveMisplacedWorkflow(src, appStrings, ds, isArabic) },
                                onRequestRunBuild = onRequestNotificationPermissionAndRun,
                                onSelectRun = { run -> viewModel.selectRun(run, appStrings, ds) },
                                onCancelRun = { runId -> viewModel.cancelRun(runId, appStrings) },
                                onDownloadArtifact = { artifact ->
                                    viewModel.downloadAndExtractArtifact(artifact, appStrings, ds)
                                },
                                onSaveToDownloads = { path, name, mime ->
                                    viewModel.saveFileToDownloads(path, name, mime, ds)
                                },
                                onCopyToSafUri = { path, uri ->
                                    viewModel.copyFileToSafUri(path, uri, ds)
                                },
                                onToast = { msg, err ->
                                    onToast(msg, err)
                                    viewModel.clearMessages()
                                }
                            )
                        }

                        DevOpsTab.SECRETS -> {
                            SecretsAndVarsTab(
                                state = secretsState,
                                isArabic = isArabic,
                                onRefresh = { viewModel.loadSecretsAndVariables(appStrings) },
                                onSaveSecret = { name, value, onSuccess ->
                                    viewModel.saveSecret(name, value, appStrings, ds, onSuccess)
                                },
                                onDeleteSecret = { name -> viewModel.deleteSecret(name, appStrings, ds) },
                                onSaveVariable = { name, value, isUpdate, onSuccess ->
                                    viewModel.saveVariable(name, value, isUpdate, appStrings, ds, onSuccess)
                                },
                                onDeleteVariable = { name -> viewModel.deleteVariable(name, appStrings, ds) },
                                onToast = { msg, err ->
                                    onToast(msg, err)
                                    viewModel.clearMessages()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

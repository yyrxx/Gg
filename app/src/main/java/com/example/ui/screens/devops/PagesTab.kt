package com.example.ui.screens.devops

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.config.LocalDevOpsStrings
import com.example.model.DomainKind
import com.example.model.GitHubRepo
import com.example.ui.components.GlassCard
import com.example.ui.components.LtrText
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSemanticColors
import com.example.utils.DomainDnsHelper
import com.example.utils.FormatUtils
import com.example.viewmodel.PagesUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PagesTab(
    repo: GitHubRepo,
    state: PagesUiState,
    onRefresh: () -> Unit,
    onEnableOrUpdate: (buildType: String, branch: String, path: String) -> Unit,
    onDisable: () -> Unit,
    onAddNoJekyll: () -> Unit,
    onSaveCustomDomain: (String) -> Unit,
    onConfirmCnameOverwrite: () -> Unit,
    onDismissCnameOverwrite: () -> Unit,
    onToggleHttps: (Boolean) -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val ds = LocalDevOpsStrings.current
    val semantic = LocalSemanticColors.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    val info = state.info
    var buildType by remember(info?.buildType) { mutableStateOf(info?.buildType ?: "legacy") }
    var selectedBranch by remember(info?.source?.branch, repo.defaultBranch) {
        mutableStateOf(info?.source?.branch ?: repo.defaultBranch)
    }
    var selectedPath by remember(info?.source?.path) {
        mutableStateOf(info?.source?.path ?: "/")
    }
    var branchMenuExpanded by remember { mutableStateOf(false) }
    var domainInput by remember(info?.cname) { mutableStateOf(info?.cname.orEmpty()) }
    var showDisableConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { onToast(it, false) }
    }
    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let { onToast(it, true) }
    }

    if (state.isLoading && info == null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(48.dp),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
        return
    }

    PullToRefreshBox(
        isRefreshing = state.isLoading,
        onRefresh = onRefresh,
        modifier = Modifier
            .fillMaxSize()
            .testTag("pages_pull_to_refresh")
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Pre-enable warnings
        if (repo.isPrivate) {
            NoticeBanner(
                text = ds.pagesPrivateWarning,
                accent = semantic.warning,
                containerColor = semantic.warningContainer,
                contentColor = semantic.onWarningContainer
            )
        }
        if (state.isRepoEmpty) {
            NoticeBanner(
                text = ds.pagesEmptyRepoWarning,
                accent = MaterialTheme.colorScheme.error,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            )
        }

        // Status & live URL card
        GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Language,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = ds.pagesTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = ds.pagesSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    StatusPill(
                        text = if (info?.isEnabled == true) ds.pagesEnabled else ds.pagesNotEnabled,
                        color = if (info?.isEnabled == true) semantic.onSuccessContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        containerColor = if (info?.isEnabled == true) {
                            semantic.successContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        }
                    )
                }

                if (info?.isEnabled == true && !info.htmlUrl.isNullOrBlank()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = ds.pagesLiveUrlLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            LtrText(
                                text = info.htmlUrl,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { FormatUtils.openExternalUrl(context, info.htmlUrl) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("pages_open_url_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(ds.openInBrowser, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(info.htmlUrl))
                                        onToast(ds.copied, false)
                                    },
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("pages_copy_url_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(ds.copy, maxLines = 1)
                                }
                            }
                        }
                    }

                    val buildStatus = info.latestBuild?.status ?: info.status
                    if (!buildStatus.isNullOrBlank()) {
                        val (label, contentColor, containerColor) = when (buildStatus.lowercase()) {
                            "built" -> Triple(ds.pagesBuildStatusBuilt, semantic.onSuccessContainer, semantic.successContainer)
                            "building", "queued" -> Triple(ds.pagesBuildStatusBuilding, semantic.onWarningContainer, semantic.warningContainer)
                            "errored" -> Triple(ds.pagesBuildStatusErrored, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer)
                            else -> Triple(buildStatus, MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceContainerHighest)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = ds.pagesStatusLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            StatusPill(
                                text = label,
                                color = contentColor,
                                containerColor = containerColor
                            )
                        }
                        val buildError = info.latestBuild?.errorMessage
                        if (!buildError.isNullOrBlank()) {
                            NoticeBanner(
                                text = buildError,
                                accent = MaterialTheme.colorScheme.error,
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                // .nojekyll one-click card
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ds.pagesNoJekyllTitle,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (info?.hasNoJekyll == true) ds.pagesNoJekyllPresent else ds.pagesNoJekyllMissing,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (info?.hasNoJekyll == true) semantic.success else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        if (info?.hasNoJekyll == true) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = ds.pagesNoJekyllPresent,
                                tint = semantic.success
                            )
                        } else {
                            OutlinedButton(
                                onClick = onAddNoJekyll,
                                enabled = !state.isSaving && !state.isRepoEmpty,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("pages_add_nojekyll_button")
                            ) {
                                Icon(Icons.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(ds.pagesAddNoJekyll, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // Publishing source configuration
        GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = ds.pagesSourceTypeLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SelectChip(
                        label = ds.pagesSourceBranch,
                        selected = buildType != "workflow",
                        onClick = { buildType = "legacy" },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pages_source_branch_chip")
                    )
                    SelectChip(
                        label = ds.pagesSourceActions,
                        selected = buildType == "workflow",
                        onClick = { buildType = "workflow" },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pages_source_actions_chip")
                    )
                }

                if (buildType != "workflow") {
                    // Branch picker
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .clickable { branchMenuExpanded = true }
                                .testTag("pages_branch_picker"),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    ds.pagesBranchLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                LtrText(
                                    text = selectedBranch,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = branchMenuExpanded,
                            onDismissRequest = { branchMenuExpanded = false },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            val branches = state.branches.map { it.name }.ifEmpty { listOf(repo.defaultBranch) }
                            branches.forEach { branchName ->
                                DropdownMenuItem(
                                    text = {
                                        LtrText(
                                            branchName,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    onClick = {
                                        selectedBranch = branchName
                                        branchMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Text(
                        text = ds.pagesFolderLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        SelectChip(
                            label = "/",
                            selected = selectedPath == "/",
                            onClick = { selectedPath = "/" },
                            isMono = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pages_path_root_chip")
                        )
                        SelectChip(
                            label = "/docs",
                            selected = selectedPath == "/docs",
                            onClick = { selectedPath = "/docs" },
                            isMono = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pages_path_docs_chip")
                        )
                    }
                }

                Button(
                    onClick = { onEnableOrUpdate(buildType, selectedBranch, selectedPath) },
                    enabled = !state.isSaving && !state.isRepoEmpty,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("pages_apply_source_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (state.isSaving) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Text(if (info?.isEnabled == true) ds.pagesUpdateAction else ds.pagesEnableAction, fontWeight = FontWeight.Bold)
                    }
                }

                if (info?.isEnabled == true) {
                    OutlinedButton(
                        onClick = { showDisableConfirm = true },
                        enabled = !state.isSaving,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("pages_disable_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(ds.pagesDisableAction)
                    }
                }
            }
        }

        // Custom Domain card
        if (info?.isEnabled == true) {
            val isDomainInvalid = domainInput.isNotBlank() && !DomainDnsHelper.isValidDomain(domainInput)
            GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = ds.pagesCustomDomainTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedTextField(
                        value = domainInput,
                        onValueChange = { domainInput = it },
                        placeholder = {
                            LtrText(
                                ds.pagesCustomDomainHint,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        supportingText = {
                            Text(
                                text = if (isDomainInvalid) ds.pagesCustomDomainInvalid else ds.pagesCustomDomainHelper,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isDomainInvalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            textDirection = androidx.compose.ui.text.style.TextDirection.Ltr
                        ),
                        isError = isDomainInvalid,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pages_custom_domain_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { onSaveCustomDomain(domainInput) },
                            enabled = !state.isSaving && domainInput.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("pages_save_domain_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(ds.pagesCustomDomainApply, maxLines = 1)
                        }
                        if (!info.cname.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = { onSaveCustomDomain("") },
                                enabled = !state.isSaving,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("pages_remove_domain_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(ds.pagesCustomDomainRemove, maxLines = 1)
                            }
                        }
                    }
                }
            }

            // DNS & HTTPS Inspector Card (distinguishing Apex vs Subdomain strictly)
            val inspectedDomain = info.cname?.takeIf { it.isNotBlank() }
                ?: domainInput.takeIf { DomainDnsHelper.isValidDomain(it) }
            if (inspectedDomain != null) {
                val domainKind = DomainDnsHelper.classifyDomain(inspectedDomain)
                val records = DomainDnsHelper.requiredDnsRecords(inspectedDomain, repo.ownerLogin)
                GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.Dns, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = ds.pagesDnsTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (domainKind != DomainKind.INVALID) {
                                StatusPill(
                                    text = if (domainKind == DomainKind.APEX) ds.pagesDnsApexBadge else ds.pagesDnsSubdomainBadge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer
                                )
                            }
                        }

                        // DNS verification & HTTPS status rows
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(ds.pagesDnsVerificationLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val verified = info.pendingDomainUnverifiedAt == null && info.protectedDomainState != "pending"
                            StatusPill(
                                text = if (verified) ds.pagesDnsVerified else ds.pagesDnsPending,
                                color = if (verified) semantic.onSuccessContainer else semantic.onWarningContainer,
                                containerColor = if (verified) semantic.successContainer else semantic.warningContainer
                            )
                        }

                        val hasSavedDomain = !info.cname.isNullOrBlank()
                        val certStateLower = info.httpsCertificateState?.lowercase()
                        val isCertReady = certStateLower == null || certStateLower == "approved"
                        val canToggleHttps = !state.isSaving && (info.httpsEnforced || (hasSavedDomain && isCertReady))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(
                                    Icons.Rounded.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = if (info.httpsEnforced) semantic.success else semantic.warning
                                )
                                Text(
                                    ds.pagesHttpsToggleLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Switch(
                                checked = info.httpsEnforced,
                                onCheckedChange = { onToggleHttps(it) },
                                enabled = canToggleHttps,
                                modifier = Modifier.testTag("pages_https_switch")
                            )
                        }

                        if (!info.httpsEnforced && !hasSavedDomain) {
                            Text(
                                text = ds.pagesHttpsSaveDomainFirst,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (!info.httpsEnforced && !isCertReady) {
                            Text(
                                text = ds.pagesHttpsCertWaitNotice,
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.warning
                            )
                        }

                        if (!info.httpsCertificateState.isNullOrBlank()) {
                            val certStateRaw = info.httpsCertificateState.lowercase()
                            val (certLabel, certContent, certContainer) = when {
                                certStateRaw == "approved" -> Triple(ds.pagesHttpsCertApproved, semantic.onSuccessContainer, semantic.successContainer)
                                certStateRaw.contains("error") || certStateRaw.contains("fail") -> Triple(ds.pagesHttpsCertError, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer)
                                certStateRaw == "new" || certStateRaw.contains("pending") || certStateRaw.contains("authorization") || certStateRaw.contains("dns_changed") -> Triple(ds.pagesHttpsCertPending, semantic.onWarningContainer, semantic.warningContainer)
                                else -> Triple(info.httpsCertificateState, MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceContainerHighest)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(ds.pagesHttpsCertLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                StatusPill(
                                    text = certLabel,
                                    color = certContent,
                                    containerColor = certContainer
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        records.forEach { record ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    StatusPill(
                                        text = record.type,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "${ds.pagesDnsHostLabel}:",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            LtrText(
                                                text = record.host,
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        LtrText(
                                            text = record.value,
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(record.value))
                                            onToast(ds.copied, false)
                                        },
                                        modifier = Modifier.testTag("copy_dns_${record.type}_${record.host}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = ds.pagesDnsCopyRecord,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        NoticeBanner(
                            text = ds.pagesDnsPropagationNotice,
                            accent = semantic.info,
                            containerColor = semantic.infoContainer,
                            contentColor = semantic.onInfoContainer
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
    }

    // Confirm overwrite existing CNAME file
    state.pendingCnameOverwrite?.let { pending ->
        AlertDialog(
            onDismissRequest = onDismissCnameOverwrite,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = RoundedCornerShape(24.dp),
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = semantic.warning) },
            title = { Text(ds.pagesCnameConflictTitle, style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(ds.pagesCnameConflictBody, style = MaterialTheme.typography.bodyMedium)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val existingText = pending.existingValue ?: ds.pagesUnknownValue
                            if (pending.existingValue != null) {
                                LtrText(
                                    text = existingText,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = semantic.warning
                                )
                            } else {
                                Text(
                                    text = existingText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.warning
                                )
                            }
                            Text(
                                "↓",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LtrText(
                                text = pending.newDomain,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            },
            dismissButton = {
                OutlinedButton(onClick = onDismissCnameOverwrite, shape = RoundedCornerShape(12.dp)) {
                    Text(ds.cancel)
                }
            },
            confirmButton = {
                Button(
                    onClick = onConfirmCnameOverwrite,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("confirm_cname_overwrite_button")
                ) {
                    Text(ds.pagesCnameOverwriteConfirm)
                }
            }
        )
    }

    if (showDisableConfirm) {
        AlertDialog(
            onDismissRequest = { showDisableConfirm = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = RoundedCornerShape(24.dp),
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(ds.pagesDisableConfirmTitle, style = MaterialTheme.typography.titleLarge) },
            text = { Text(ds.pagesDisableConfirmBody, style = MaterialTheme.typography.bodyMedium) },
            dismissButton = {
                OutlinedButton(onClick = { showDisableConfirm = false }, shape = RoundedCornerShape(12.dp)) {
                    Text(ds.cancel)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisableConfirm = false
                        onDisable()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("confirm_disable_pages_button")
                ) {
                    Text(ds.pagesDisableAction)
                }
            }
        )
    }
}

@Composable
internal fun SelectChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isMono: Boolean = false
) {
    val containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.surfaceContainerHigh
    val contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
    else MaterialTheme.colorScheme.onSurfaceVariant
    val borderColor = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
    else MaterialTheme.colorScheme.outlineVariant

    Surface(
        modifier = modifier
            .height(48.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
            if (isMono) {
                LtrText(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun NoticeBanner(
    text: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    containerColor: androidx.compose.ui.graphics.Color = accent.copy(alpha = 0.14f),
    contentColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor
            )
        }
    }
}

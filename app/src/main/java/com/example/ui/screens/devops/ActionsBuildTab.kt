package com.example.ui.screens.devops

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.config.LocalDevOpsStrings
import com.example.data.ArtifactManager
import com.example.model.ArtifactDownloadState
import com.example.model.ArtifactInfo
import com.example.model.IssueSeverity
import com.example.model.WorkflowRunInfo
import com.example.ui.components.GlassCard
import com.example.ui.components.LtrText
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSemanticColors
import com.example.utils.FormatUtils
import com.example.utils.WorkflowInspector
import com.example.viewmodel.ActionsUiState
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionsBuildTab(
    state: ActionsUiState,
    isArabic: Boolean,
    artifactManager: ArtifactManager,
    onRefresh: () -> Unit,
    onSelectWorkflow: (String) -> Unit,
    onMoveWorkflow: (String) -> Unit,
    onRequestRunBuild: () -> Unit,
    onSelectRun: (WorkflowRunInfo) -> Unit,
    onCancelRun: (Long) -> Unit,
    onDownloadArtifact: (ArtifactInfo) -> Unit,
    onSaveToDownloads: (filePath: String, displayName: String, mimeType: String) -> Unit,
    onCopyToSafUri: (filePath: String, android.net.Uri) -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val ds = LocalDevOpsStrings.current
    val semantic = LocalSemanticColors.current
    val context = LocalContext.current

    var pendingMovePath by remember { mutableStateOf<String?>(null) }
    var showUnknownSourcesDialog by remember { mutableStateOf(false) }
    var pendingSafSource by remember { mutableStateOf<Triple<String, String, String>?>(null) }

    val safCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val src = pendingSafSource
        pendingSafSource = null
        if (uri != null && src != null) {
            onCopyToSafUri(src.first, uri)
        }
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { onToast(it, false) }
    }
    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let { onToast(it, true) }
    }

    fun saveFileSmart(filePath: String, displayName: String, mimeType: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            onSaveToDownloads(filePath, displayName, mimeType)
        } else {
            pendingSafSource = Triple(filePath, displayName, mimeType)
            safCreateLauncher.launch(displayName)
        }
    }

    if (state.isLoading && state.validationReport == null) {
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

    val report = state.validationReport

    PullToRefreshBox(
        isRefreshing = state.isLoading,
        onRefresh = onRefresh,
        modifier = Modifier
            .fillMaxSize()
            .testTag("actions_pull_to_refresh")
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Workflow validation card
        GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Android, contentDescription = null, tint = semantic.success)
                    Text(
                        ds.workflowCheckTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (report != null) {
                    val displayedWorkflowLabel = report.workflowPath.ifBlank { "${WorkflowInspector.WORKFLOWS_DIR}*.yml" }
                    CheckRow(label = displayedWorkflowLabel, ok = report.existsInCorrectLocation, isMono = true)

                    if (report.availableWorkflowPaths.size > 1) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = ds.workflowFileLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                report.availableWorkflowPaths.forEach { wfPath ->
                                    val fileName = wfPath.substringAfterLast('/')
                                    SelectChip(
                                        label = fileName,
                                        selected = wfPath.equals(report.workflowPath, ignoreCase = true),
                                        onClick = { onSelectWorkflow(wfPath) },
                                        isMono = true,
                                        modifier = Modifier.testTag("workflow_select_$fileName")
                                    )
                                }
                            }
                        }
                    }

                    CheckRow(label = ds.workflowGradleWrapper, ok = report.hasGradleWrapper)
                    CheckRow(label = ds.workflowGradleFiles, ok = report.hasGradleBuildFiles)
                    CheckRow(label = ds.workflowTriggerDispatch, ok = report.hasWorkflowDispatch)
                    CheckRow(label = ds.workflowTriggerPush, ok = report.hasPushTrigger)
                    CheckRow(label = ds.workflowUploadArtifact, ok = report.hasUploadArtifactStep)

                    if (!report.existsInCorrectLocation && report.misplacedWorkflowPaths.isNotEmpty()) {
                        val misplaced = report.misplacedWorkflowPaths.first()
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = semantic.warningContainer,
                            border = BorderStroke(1.dp, semantic.warning.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    ds.workflowMisplacedTitle,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = semantic.onWarningContainer
                                )
                                LtrText(
                                    misplaced,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = semantic.onWarningContainer
                                )
                                Text(
                                    ds.workflowMisplacedBody,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.onWarningContainer
                                )
                                Button(
                                    onClick = { pendingMovePath = misplaced },
                                    enabled = !state.isMovingWorkflow,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("move_workflow_button")
                                ) {
                                    Icon(Icons.Rounded.DriveFileMove, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(ds.workflowMoveAction)
                                }
                            }
                        }
                    }

                    report.issues.forEach { issue ->
                        val (accent, container, content) = when (issue.severity) {
                            IssueSeverity.ERROR -> Triple(
                                MaterialTheme.colorScheme.error,
                                MaterialTheme.colorScheme.errorContainer,
                                MaterialTheme.colorScheme.onErrorContainer
                            )
                            IssueSeverity.WARNING -> Triple(
                                semantic.warning,
                                semantic.warningContainer,
                                semantic.onWarningContainer
                            )
                            IssueSeverity.INFO -> Triple(
                                semantic.info,
                                semantic.infoContainer,
                                semantic.onInfoContainer
                            )
                        }
                        NoticeBanner(
                            text = if (issue.suggestion.isNullOrBlank()) issue.message else "${issue.message}\n${issue.suggestion}",
                            accent = accent,
                            containerColor = container,
                            contentColor = content
                        )
                    }
                }

                Button(
                    onClick = onRequestRunBuild,
                    enabled = report?.canDispatch == true && !state.isDispatching && !state.isPolling,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("dispatch_apk_build_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (state.isDispatching || state.isPolling) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(ds.workflowRunning, fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(ds.workflowRunBuild, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (!state.infoNotice.isNullOrBlank()) {
            NoticeBanner(
                text = state.infoNotice,
                accent = semantic.info,
                containerColor = semantic.infoContainer,
                contentColor = semantic.onInfoContainer
            )
        }

        // Selected run status & jobs
        state.selectedRun?.let { run ->
            val (statusLabel, statusContent, statusContainer) = runStatusMeta(
                run,
                ds,
                semantic,
                MaterialTheme.colorScheme.errorContainer,
                MaterialTheme.colorScheme.onErrorContainer
            )
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                borderColor = statusContent.copy(alpha = 0.35f)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                LtrText(
                                    text = run.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Text(
                                    text = "(${ds.workflowRunNumberPrefix}${run.runNumber})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            val durationText = computeDurationText(
                                run.runStartedAt ?: run.createdAt,
                                run.updatedAt,
                                run.isActive,
                                ds.workflowDurationMinSuffix,
                                ds.workflowDurationSecSuffix
                            )
                            Text(
                                text = "${ds.workflowStartedLabel}: ${FormatUtils.formatRelativeDate(run.runStartedAt ?: run.createdAt, isArabic)} • ${ds.workflowDurationLabel}: $durationText",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        StatusPill(
                            text = statusLabel,
                            color = statusContent,
                            containerColor = statusContainer
                        )
                    }

                    // Show failed steps clearly if any
                    val failedSteps = state.selectedRunJobs.flatMap { job ->
                        job.steps.filter { it.conclusion == "failure" || it.conclusion == "timed_out" }
                            .map { "${job.name} → ${it.name}" }
                    }
                    if (failedSteps.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    ds.workflowFailedStepTitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                failedSteps.forEach { step ->
                                    LtrText(
                                        step,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (!run.htmlUrl.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = { FormatUtils.openExternalUrl(context, run.htmlUrl) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("open_run_logs_button")
                            ) {
                                Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(ds.workflowOpenLogs, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (run.isActive) {
                            OutlinedButton(
                                onClick = { onCancelRun(run.id) },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("cancel_run_button")
                            ) {
                                Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(ds.workflowCancelRun)
                            }
                        }
                    }

                    // Artifacts for this run
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        ds.workflowArtifactsTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (state.selectedRunArtifacts.isEmpty()) {
                        Text(
                            text = ds.workflowNoArtifacts,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        state.selectedRunArtifacts.forEach { artifact ->
                            ArtifactCard(
                                artifact = artifact,
                                downloadState = state.downloadState,
                                onDownloadAndExtract = { onDownloadArtifact(artifact) },
                                onInstallApk = { apkPath ->
                                    if (artifactManager.canInstallUnknownApps()) {
                                        runCatching {
                                            context.startActivity(artifactManager.createInstallApkIntent(File(apkPath)))
                                        }.onFailure {
                                            onToast(it.message ?: ds.workflowInstallerError, true)
                                        }
                                    } else {
                                        showUnknownSourcesDialog = true
                                    }
                                },
                                onSaveFile = ::saveFileSmart,
                                onShareFile = { path, mime ->
                                    runCatching {
                                        context.startActivity(
                                            artifactManager.createShareFileIntent(File(path), mime, ds.share)
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        // Recent runs list
        GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    ds.workflowRunsTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (state.runs.isEmpty()) {
                    Text(ds.workflowNoRuns, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    state.runs.take(10).forEach { run ->
                        val (label, contentColor, containerColor) = runStatusMeta(
                            run,
                            ds,
                            semantic,
                            MaterialTheme.colorScheme.errorContainer,
                            MaterialTheme.colorScheme.onErrorContainer
                        )
                        val isSelected = state.selectedRun?.id == run.id
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectRun(run) }
                                .testTag("workflow_run_item_${run.id}"),
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    LtrText(
                                        text = "#${run.runNumber} • ${run.name}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = FormatUtils.formatRelativeDate(run.createdAt, isArabic),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                StatusPill(text = label, color = contentColor, containerColor = containerColor)
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
    }

    pendingMovePath?.let { path ->
        AlertDialog(
            onDismissRequest = { pendingMovePath = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = RoundedCornerShape(24.dp),
            title = { Text(ds.workflowMoveConfirmTitle, style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(ds.workflowMoveConfirmBody, style = MaterialTheme.typography.bodyMedium)
                    LtrText(
                        text = "$path → ${WorkflowInspector.targetPathForMisplaced(path)}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingMovePath = null }, shape = RoundedCornerShape(12.dp)) { Text(ds.cancel) }
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingMovePath = null
                        onMoveWorkflow(path)
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("confirm_move_workflow_button")
                ) { Text(ds.confirm) }
            }
        )
    }

    if (showUnknownSourcesDialog) {
        AlertDialog(
            onDismissRequest = { showUnknownSourcesDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = RoundedCornerShape(24.dp),
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = semantic.warning) },
            title = { Text(ds.workflowUnknownSourcesTitle, style = MaterialTheme.typography.titleLarge) },
            text = { Text(ds.workflowUnknownSourcesBody, style = MaterialTheme.typography.bodyMedium) },
            dismissButton = {
                OutlinedButton(onClick = { showUnknownSourcesDialog = false }, shape = RoundedCornerShape(12.dp)) { Text(ds.cancel) }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showUnknownSourcesDialog = false
                        runCatching { context.startActivity(artifactManager.createUnknownSourcesSettingsIntent()) }
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text(ds.workflowOpenSettings) }
            }
        )
    }
}

@Composable
private fun ArtifactCard(
    artifact: ArtifactInfo,
    downloadState: ArtifactDownloadState,
    onDownloadAndExtract: () -> Unit,
    onInstallApk: (String) -> Unit,
    onSaveFile: (path: String, name: String, mime: String) -> Unit,
    onShareFile: (path: String, mime: String) -> Unit
) {
    val ds = LocalDevOpsStrings.current
    val semantic = LocalSemanticColors.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    LtrText(
                        text = artifact.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${ds.workflowArtifactSize}: ${FormatUtils.formatBytes(artifact.sizeInBytes)} • ${ds.workflowArtifactExpires}: ${FormatUtils.formatShortDate(artifact.expiresAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (artifact.expired) {
                    StatusPill(
                        text = ds.workflowArtifactExpired,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                }
            }

            when {
                downloadState is ArtifactDownloadState.Downloading && downloadState.artifactId == artifact.id -> {
                    val progress = if (downloadState.totalBytes > 0) {
                        (downloadState.bytesRead.toFloat() / downloadState.totalBytes).coerceIn(0f, 1f)
                    } else 0f
                    Text(
                        text = "${ds.workflowDownloading} ${FormatUtils.formatBytes(downloadState.bytesRead)} / ${FormatUtils.formatBytes(downloadState.totalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )
                }

                downloadState is ArtifactDownloadState.Extracting && downloadState.artifactId == artifact.id -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(
                            ds.workflowExtracting,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                downloadState is ArtifactDownloadState.Ready && downloadState.artifactId == artifact.id -> {
                    if (!downloadState.errorNote.isNullOrBlank()) {
                        NoticeBanner(
                            text = downloadState.errorNote,
                            accent = semantic.warning,
                            containerColor = semantic.warningContainer,
                            contentColor = semantic.onWarningContainer
                        )
                    }
                    downloadState.apkFiles.forEach { apk ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = semantic.successContainer,
                            border = BorderStroke(0.5.dp, semantic.success.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                LtrText(
                                    text = "${apk.fileName} (${FormatUtils.formatBytes(apk.sizeBytes)})",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    fontWeight = FontWeight.Bold,
                                    color = semantic.onSuccessContainer
                                )
                                Button(
                                    onClick = { onInstallApk(apk.absolutePath) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("install_apk_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Rounded.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(ds.workflowInstallApk, fontWeight = FontWeight.Bold)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = {
                                            onSaveFile(apk.absolutePath, apk.fileName, "application/vnd.android.package-archive")
                                        },
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = semantic.onSuccessContainer),
                                        border = BorderStroke(1.dp, semantic.onSuccessContainer.copy(alpha = 0.45f)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("save_apk_downloads_button"),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(ds.workflowSaveToDownloads, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            onShareFile(apk.absolutePath, "application/vnd.android.package-archive")
                                        },
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = semantic.onSuccessContainer),
                                        border = BorderStroke(1.dp, semantic.onSuccessContainer.copy(alpha = 0.45f)),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("share_apk_button"),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Rounded.Share, contentDescription = ds.share, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            onSaveFile(downloadState.zipPath, "${downloadState.artifactName}.zip", "application/zip")
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_zip_downloads_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(ds.workflowSaveZipToDownloads)
                    }
                }

                else -> {
                    if (downloadState is ArtifactDownloadState.Error && downloadState.artifactId == artifact.id) {
                        NoticeBanner(
                            text = downloadState.message,
                            accent = MaterialTheme.colorScheme.error,
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    Button(
                        onClick = onDownloadAndExtract,
                        enabled = !artifact.expired,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("download_artifact_button_${artifact.id}"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(ds.workflowDownloadAndExtract, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckRow(label: String, ok: Boolean, isMono: Boolean = false) {
    val semantic = LocalSemanticColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = if (ok) semantic.success else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp)
        )
        if (isMono) {
            LtrText(
                text = label,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = if (ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = if (ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun runStatusMeta(
    run: WorkflowRunInfo,
    ds: com.example.config.DevOpsStrings,
    semantic: com.example.ui.theme.GitiSemanticColors,
    errorContainer: androidx.compose.ui.graphics.Color,
    onErrorContainer: androidx.compose.ui.graphics.Color
): Triple<String, androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> = when {
    run.status == "queued" || run.status == "waiting" -> Triple(ds.workflowStatusQueued, semantic.onWarningContainer, semantic.warningContainer)
    run.isActive -> Triple(ds.workflowStatusInProgress, semantic.onInfoContainer, semantic.infoContainer)
    run.isSuccess -> Triple(ds.workflowStatusSuccess, semantic.onSuccessContainer, semantic.successContainer)
    run.isCancelled -> Triple(ds.workflowStatusCancelled, semantic.onWarningContainer, semantic.warningContainer)
    else -> Triple(ds.workflowStatusFailure, onErrorContainer, errorContainer)
}

private fun computeDurationText(
    startIso: String?,
    endIso: String?,
    isActive: Boolean,
    minSuffix: String,
    secSuffix: String
): String {
    if (startIso.isNullOrBlank()) return "-"
    return runCatching {
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val startMs = parser.parse(startIso)?.time ?: return "-"
        val endMs = if (isActive || endIso.isNullOrBlank()) {
            System.currentTimeMillis()
        } else {
            parser.parse(endIso)?.time ?: System.currentTimeMillis()
        }
        val sec = ((endMs - startMs) / 1000L).coerceAtLeast(0L)
        val min = sec / 60L
        val remSec = sec % 60L
        if (min > 0) "$min$minSuffix $remSec$secSuffix" else "$remSec$secSuffix"
    }.getOrDefault("-")
}

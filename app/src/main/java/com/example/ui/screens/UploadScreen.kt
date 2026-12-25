package com.example.ui.screens

import android.app.Activity
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.config.LocalAppStrings
import com.example.config.LocalDevOpsStrings
import com.example.model.UploadStage
import com.example.ui.components.GitiAtmosphereBackground
import com.example.ui.components.GlassCard
import com.example.ui.components.LtrText
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSemanticColors
import com.example.utils.FormatUtils
import com.example.viewmodel.UploadUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UploadScreen(
    state: UploadUiState,
    onPickZip: (Uri) -> Unit,
    onPickFolder: (Uri) -> Unit,
    onPickFiles: (List<Uri>) -> Unit,
    onCommitMessageChange: (String) -> Unit,
    onStartUpload: () -> Unit,
    onRetryFailed: () -> Unit,
    onResetUpload: () -> Unit,
    onExitToRepo: () -> Unit,
    onBlockedBackToast: () -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalSemanticColors.current
    val context = LocalContext.current
    val isLocked = state.progress.isLocked
    val stage = state.progress.stage

    val isUploadingState = isLocked || stage == UploadStage.PREPARING_BRANCH ||
        stage == UploadStage.UPLOADING_BLOBS || stage == UploadStage.CREATING_TREE ||
        stage == UploadStage.CREATING_COMMIT || stage == UploadStage.UPDATING_REF ||
        stage == UploadStage.CLEANING_UP

    val activeStep = when {
        isUploadingState || stage == UploadStage.SUCCESS || stage == UploadStage.ERROR -> 3
        state.preparedPlan != null -> 2
        else -> 1
    }

    // قفل صارم لزر الرجوع أثناء تجهيز الأرشيف أو أثناء الرفع
    BackHandler(enabled = true) {
        if (isLocked) onBlockedBackToast() else onExitToRepo()
    }

    // إبقاء الشاشة مضاءة أثناء الرفع المقفول
    DisposableEffect(isLocked) {
        val window = (context as? Activity)?.window
        if (isLocked) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val zipPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onPickZip(uri) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) onPickFolder(uri) }

    val filesPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> if (uris.isNotEmpty()) onPickFiles(uris) }

    GitiAtmosphereBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    navigationIcon = {
                        if (!isLocked) {
                            IconButton(
                                onClick = onExitToRepo,
                                modifier = Modifier.testTag("upload_back_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.back)
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("upload_lock_icon"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = semantic.warning,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = strings.uploadTitle,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1
                            )
                            LtrText(
                                text = "${state.repo?.name.orEmpty()} (${state.branch})",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.primary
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
                        .widthIn(max = 680.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // شريط المراحل الثلاثي
                    UploadStepIndicator(activeStep = activeStep)

                    when {
                        isUploadingState -> {
                            UploadLockedProgressCard(state = state)
                        }

                        stage == UploadStage.SUCCESS -> {
                            UploadResultCard(
                                isSuccess = true,
                                state = state,
                                onPrimary = onExitToRepo,
                                onSecondary = onResetUpload
                            )
                        }

                        stage == UploadStage.ERROR -> {
                            UploadResultCard(
                                isSuccess = false,
                                state = state,
                                onPrimary = if (state.progress.canRetryFailed) onRetryFailed else onResetUpload,
                                onSecondary = onExitToRepo
                            )
                        }

                        else -> {
                            Text(
                                text = strings.uploadSubtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = strings.uploadAutoRootInfo,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }

                            UploadSourceOptionCard(
                                icon = Icons.Rounded.FolderZip,
                                title = strings.uploadModeZip,
                                subtitle = strings.uploadModeZipDesc,
                                accent = MaterialTheme.colorScheme.primary,
                                testTag = "pick_zip_button",
                                onClick = {
                                    zipPicker.launch(
                                        arrayOf(
                                            "application/zip",
                                            "application/x-zip-compressed",
                                            "application/octet-stream"
                                        )
                                    )
                                }
                            )

                            UploadSourceOptionCard(
                                icon = Icons.Rounded.FolderOpen,
                                title = strings.uploadModeFolder,
                                subtitle = strings.uploadModeFolderDesc,
                                accent = MaterialTheme.colorScheme.secondary,
                                testTag = "pick_folder_button",
                                onClick = { folderPicker.launch(null) }
                            )

                            UploadSourceOptionCard(
                                icon = Icons.Rounded.UploadFile,
                                title = strings.uploadModeFiles,
                                subtitle = strings.uploadModeFilesDesc,
                                accent = MaterialTheme.colorScheme.tertiary,
                                testTag = "pick_files_button",
                                onClick = { filesPicker.launch(arrayOf("*/*")) }
                            )

                            if (!state.prepareError.isNullOrBlank()) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ErrorOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                        Text(
                                            text = state.prepareError,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                            }

                            val plan = state.preparedPlan
                            if (plan != null) {
                                GlassCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(22.dp),
                                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Text(
                                            text = "${strings.uploadPreviewTitle}: ${plan.sourceLabel}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            UploadMetricBox(
                                                label = strings.uploadFilesCountLabel,
                                                value = plan.files.size.toString(),
                                                accent = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            UploadMetricBox(
                                                label = strings.uploadTotalSizeLabel,
                                                value = FormatUtils.formatBytes(plan.totalBytes),
                                                accent = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (plan.ignoredCount > 0) {
                                                UploadMetricBox(
                                                    label = strings.uploadIgnoredCountLabel,
                                                    value = plan.ignoredCount.toString(),
                                                    accent = semantic.warning,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }

                                        if (!plan.strippedRootFolder.isNullOrBlank()) {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = semantic.success.copy(alpha = 0.14f)
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Info,
                                                        contentDescription = null,
                                                        tint = semantic.success,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Text(
                                                        text = "${strings.uploadRootStrippedNote} ${plan.strippedRootFolder}/",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = semantic.success,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                            }
                                        }

                                        OutlinedTextField(
                                            value = state.commitMessage,
                                            onValueChange = onCommitMessageChange,
                                            label = { Text(strings.uploadCommitMessageLabel) },
                                            singleLine = true,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("upload_commit_message_input")
                                        )

                                        Button(
                                            onClick = onStartUpload,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(54.dp)
                                                .testTag("start_fast_upload_button"),
                                            shape = RoundedCornerShape(16.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.CloudUpload,
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(strings.uploadStartButton, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = strings.uploadSelectFirst,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun UploadStepIndicator(activeStep: Int) {
    val strings = LocalAppStrings.current
    val steps = listOf(
        1 to strings.uploadStepSelect,
        2 to strings.uploadStepPrepare,
        3 to strings.uploadStepCommit
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        steps.forEach { (step, label) ->
            val isCurrent = step == activeStep
            val isDone = step < activeStep
            val accent = when {
                isDone -> LocalSemanticColors.current.success
                isCurrent -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
            }
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                color = if (isCurrent || isDone) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                border = BorderStroke(
                    1.dp,
                    if (isCurrent || isDone) accent.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isCurrent || isDone) FontWeight.Bold else FontWeight.Medium,
                    color = accent,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 9.dp)
                )
            }
        }
    }
}

@Composable
private fun UploadMetricBox(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2
            )
        }
    }
}

@Composable
private fun UploadSourceOptionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(20.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(25.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun UploadLockedProgressCard(state: UploadUiState) {
    val strings = LocalAppStrings.current
    val semantic = LocalSemanticColors.current
    val progress = state.progress
    val percent = (progress.progressFraction * 100f).toInt().coerceIn(0, 100)

    val stageLabel = when (progress.stage) {
        UploadStage.VALIDATING_ZIP -> strings.uploadStageValidatingZip
        UploadStage.NORMALIZING -> strings.uploadStageNormalizing
        UploadStage.PREPARING_BRANCH -> strings.uploadStagePreparingBranch
        UploadStage.UPLOADING_BLOBS -> strings.uploadStageUploadingBlobs
        UploadStage.CREATING_TREE -> strings.uploadStageCreatingTree
        UploadStage.CREATING_COMMIT -> strings.uploadStageCreatingCommit
        UploadStage.UPDATING_REF -> strings.uploadStageUpdatingRef
        UploadStage.CLEANING_UP -> strings.uploadStageCleaningUp
        else -> strings.loading
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("upload_locked_banner"),
        shape = RoundedCornerShape(16.dp),
        color = semantic.warning.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, semantic.warning.copy(alpha = 0.42f))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(imageVector = Icons.Rounded.Lock, contentDescription = null, tint = semantic.warning)
            Text(
                text = strings.uploadLockBanner,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    modifier = Modifier.size(92.dp),
                    strokeWidth = 5.dp,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Text(
                    text = "$percent%",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = stageLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            LinearProgressIndicator(
                progress = { progress.progressFraction.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
            if (progress.totalFiles > 0) {
                val ds = LocalDevOpsStrings.current
                Text(
                    text = "${strings.uploadProgressCountLabel}: ${progress.uploadedFiles} / ${progress.totalFiles}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    UploadMetricBox(
                        label = ds.uploadCompletedCount,
                        value = progress.completedCount.toString(),
                        accent = semantic.success,
                        modifier = Modifier.weight(1f)
                    )
                    UploadMetricBox(
                        label = ds.uploadRemainingCount,
                        value = progress.remainingCount.toString(),
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    UploadMetricBox(
                        label = ds.uploadFailedCount,
                        value = progress.failedCount.toString(),
                        accent = if (progress.failedCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (progress.currentFileName.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    LtrText(
                        text = progress.currentFileName,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun UploadResultCard(
    isSuccess: Boolean,
    state: UploadUiState,
    onPrimary: () -> Unit,
    onSecondary: () -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalSemanticColors.current
    val accent = if (isSuccess) semantic.success else MaterialTheme.colorScheme.error
    val progress = state.progress

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(if (isSuccess) "upload_success_card" else "upload_error_card"),
        shape = RoundedCornerShape(24.dp),
        borderColor = accent.copy(alpha = 0.48f)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isSuccess) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(40.dp)
                )
            }
            Text(
                text = if (isSuccess) strings.uploadStageSuccess else strings.uploadStageError,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = accent,
                textAlign = TextAlign.Center
            )
            Text(
                text = if (isSuccess) strings.uploadSuccessSummary else progress.errorMessage.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (isSuccess) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${strings.uploadFilesCountLabel}: ${progress.totalFiles}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (progress.ignoredCount > 0) {
                            Text(
                                text = "${strings.uploadIgnoredCountLabel}: ${progress.ignoredCount}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (!progress.strippedRootFolder.isNullOrBlank()) {
                            Text(
                                text = "${strings.uploadRootStrippedNote} ${progress.strippedRootFolder}/",
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.success
                            )
                        }
                        if (!progress.commitSha.isNullOrBlank()) {
                            LtrText(
                                text = "${strings.uploadCommitShaLabel} ${progress.commitSha.take(10)}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
            if (!isSuccess && progress.failedFiles.isNotEmpty()) {
                val ds = LocalDevOpsStrings.current
                Text(
                    text = ds.uploadPartialFailureNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.warning,
                    textAlign = TextAlign.Center
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${ds.uploadFailedFilesTitle} (${progress.failedFiles.size})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                        progress.failedFiles.take(15).forEach { failed ->
                            Column {
                                LtrText(
                                    text = failed.path,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = failed.errorMessage,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = onPrimary,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("upload_result_primary_button"),
                shape = RoundedCornerShape(16.dp)
            ) {
                val ds = LocalDevOpsStrings.current
                Text(
                    text = when {
                        isSuccess -> strings.uploadReturnToRepo
                        progress.canRetryFailed -> ds.uploadRetryFailedOnly
                        else -> strings.retry
                    },
                    fontWeight = FontWeight.Bold
                )
            }
            OutlinedButton(
                onClick = onSecondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("upload_result_secondary_button"),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(if (isSuccess) strings.uploadAnother else strings.uploadReturnToRepo)
            }
        }
    }
}

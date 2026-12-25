package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.config.AppConfig
import com.example.config.LocalAiStrings
import com.example.config.LocalAppStrings
import com.example.ui.components.EmptyStateView
import com.example.ui.components.GitiAtmosphereBackground
import com.example.ui.components.LtrText
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSemanticColors
import com.example.utils.FormatUtils
import com.example.viewmodel.EditorUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    state: EditorUiState,
    isGeneratingCommitMsg: Boolean = false,
    onContentChange: (String) -> Unit,
    onSaveCommit: (commitMessage: String) -> Unit,
    onSuggestCommitMessage: (filePath: String, original: String, updated: String, isNew: Boolean, onGenerated: (String) -> Unit) -> Unit = { _, _, _, _, _ -> },
    onAskAiAboutFile: (repoFullName: String, branch: String, filePath: String, content: String, initialPrompt: String?) -> Unit = { _, _, _, _, _ -> },
    onBack: () -> Unit
) {
    val strings = LocalAppStrings.current
    val aiStrings = LocalAiStrings.current
    val semantic = LocalSemanticColors.current
    val doc = state.document

    var showCommitDialog by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var showAiMenu by remember { mutableStateOf(false) }
    var commitMessage by remember(doc?.path) {
        mutableStateOf(
            if (doc?.isNewFile == true) "Create ${doc.path} via Giti App"
            else "Update ${doc?.path ?: "file"} via Giti App"
        )
    }

    fun requestExit() {
        if (doc?.isDirty == true) showDiscardDialog = true else onBack()
    }

    BackHandler { requestExit() }

    GitiAtmosphereBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    navigationIcon = {
                        IconButton(
                            onClick = { requestExit() },
                            modifier = Modifier.testTag("editor_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.back)
                        }
                    },
                    title = {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LtrText(
                                    text = doc?.fileName ?: strings.editorTitleEdit,
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (doc?.isDirty == true) {
                                    StatusPill(
                                        text = strings.editorDirtyBadge,
                                        color = semantic.warning,
                                        containerColor = semantic.warning.copy(alpha = 0.14f)
                                    )
                                }
                            }
                            if (doc != null) {
                                LtrText(
                                    text = doc.path,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    actions = {
                        if (doc != null && !state.isLoading) {
                            Box {
                                IconButton(
                                    onClick = { showAiMenu = true },
                                    modifier = Modifier.testTag("editor_ai_menu_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = aiStrings.openAiTooltip,
                                        tint = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                                DropdownMenu(
                                    expanded = showAiMenu,
                                    onDismissRequest = { showAiMenu = false },
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(aiStrings.editorMenuExplain, color = MaterialTheme.colorScheme.onSurface) },
                                        leadingIcon = { Icon(Icons.Rounded.MenuBook, contentDescription = null) },
                                        onClick = {
                                            showAiMenu = false
                                            onAskAiAboutFile(
                                                "${doc.repoOwner}/${doc.repoName}",
                                                doc.branch,
                                                doc.path,
                                                doc.currentContent,
                                                aiStrings.explainFilePromptPrefix
                                            )
                                        },
                                        modifier = Modifier.testTag("editor_ai_explain_item")
                                    )
                                    DropdownMenuItem(
                                        text = { Text(aiStrings.editorMenuReview, color = MaterialTheme.colorScheme.onSurface) },
                                        leadingIcon = { Icon(Icons.Rounded.BugReport, contentDescription = null) },
                                        onClick = {
                                            showAiMenu = false
                                            onAskAiAboutFile(
                                                "${doc.repoOwner}/${doc.repoName}",
                                                doc.branch,
                                                doc.path,
                                                doc.currentContent,
                                                aiStrings.reviewFilePromptPrefix
                                            )
                                        },
                                        modifier = Modifier.testTag("editor_ai_review_item")
                                    )
                                    DropdownMenuItem(
                                        text = { Text(aiStrings.editorMenuAsk, color = MaterialTheme.colorScheme.onSurface) },
                                        leadingIcon = { Icon(Icons.Rounded.Forum, contentDescription = null) },
                                        onClick = {
                                            showAiMenu = false
                                            onAskAiAboutFile(
                                                "${doc.repoOwner}/${doc.repoName}",
                                                doc.branch,
                                                doc.path,
                                                doc.currentContent,
                                                null
                                            )
                                        },
                                        modifier = Modifier.testTag("editor_ai_ask_item")
                                    )
                                }
                            }
                        }
                        val canSave = doc != null && !state.isLoading && !state.isSaving && (doc.isDirty || doc.isNewFile)
                        IconButton(
                            onClick = { showCommitDialog = true },
                            enabled = canSave,
                            modifier = Modifier.testTag("editor_save_button")
                        ) {
                            if (state.isSaving) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    Icons.Rounded.Save,
                                    contentDescription = strings.save,
                                    tint = if (canSave) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when {
                    state.isLoading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }

                    state.errorMessage != null && doc == null -> {
                        EmptyStateView(
                            icon = Icons.Rounded.Warning,
                            title = state.errorMessage,
                            subtitle = strings.binaryOrLargeNotice,
                            actionLabel = strings.back,
                            onAction = onBack
                        )
                    }

                    doc != null -> {
                        val lineCount = doc.currentContent.count { it == '\n' } + 1
                        val usageFraction = (doc.sizeBytes.toFloat() / AppConfig.MAX_EDITOR_FILE_BYTES.toFloat()).coerceIn(0f, 1f)
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = semantic.glassFill,
                            border = BorderStroke(1.dp, semantic.glassBorder)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "$lineCount ${strings.editorLinesLabel}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    LtrText(
                                        text = doc.branch,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    LtrText(
                                        text = "${FormatUtils.formatBytes(doc.sizeBytes)} / 1 MB",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { usageFraction },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(999.dp)),
                                    color = if (usageFraction > 0.85f) semantic.warning else MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            }
                        }

                        // الكود يُعرض دائماً باتجاه LTR بخط أحادي العرض
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            OutlinedTextField(
                                value = doc.currentContent,
                                onValueChange = onContentChange,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .testTag("editor_content_input"),
                                textStyle = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 13.5.sp,
                                    lineHeight = 21.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                shape = RoundedCornerShape(18.dp),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                    focusedIndicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                    unfocusedIndicatorColor = semantic.glassBorder
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCommitDialog && doc != null) {
        AlertDialog(
            onDismissRequest = { showCommitDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            title = { Text(strings.editorCommitPromptTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = commitMessage,
                        onValueChange = { commitMessage = it },
                        label = { Text(strings.editorCommitMessageLabel) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("editor_commit_message_input")
                    )
                    OutlinedButton(
                        onClick = {
                            onSuggestCommitMessage(
                                doc.path,
                                doc.originalContent,
                                doc.currentContent,
                                doc.isNewFile
                            ) { suggested ->
                                commitMessage = suggested
                            }
                        },
                        enabled = !isGeneratingCommitMsg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("editor_ai_commit_button")
                    ) {
                        if (isGeneratingCommitMsg) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(aiStrings.editorGeneratingCommitMsg)
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.tertiary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(aiStrings.editorGenerateCommitMsg)
                        }
                    }
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showCommitDialog = false },
                    shape = RoundedCornerShape(12.dp)
                ) { Text(strings.cancel) }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCommitDialog = false
                        onSaveCommit(commitMessage)
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("editor_commit_confirm_button")
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.save)
                }
            }
        )
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            title = { Text(strings.editorUnsavedTitle, fontWeight = FontWeight.Bold) },
            text = { Text(strings.editorUnsavedBody) },
            dismissButton = {
                OutlinedButton(
                    onClick = { showDiscardDialog = false },
                    shape = RoundedCornerShape(12.dp)
                ) { Text(strings.cancel) }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardDialog = false
                        onBack()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("editor_discard_confirm_button")
                ) { Text(strings.editorDiscard) }
            }
        )
    }
}

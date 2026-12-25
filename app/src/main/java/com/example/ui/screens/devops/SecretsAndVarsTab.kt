package com.example.ui.screens.devops

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.config.LocalDevOpsStrings
import com.example.model.RepoVariableItem
import com.example.ui.components.GlassCard
import com.example.ui.components.LtrText
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSemanticColors
import com.example.utils.DomainDnsHelper
import com.example.utils.FormatUtils
import com.example.viewmodel.SecretsUiState

private val SIGNING_PRESETS = listOf(
    "KEYSTORE_BASE64",
    "KEYSTORE_PASSWORD",
    "KEY_ALIAS",
    "KEY_PASSWORD"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecretsAndVarsTab(
    state: SecretsUiState,
    isArabic: Boolean,
    onRefresh: () -> Unit,
    onSaveSecret: (name: String, value: String, onSuccess: () -> Unit) -> Unit,
    onDeleteSecret: (name: String) -> Unit,
    onSaveVariable: (name: String, value: String, isUpdate: Boolean, onSuccess: () -> Unit) -> Unit,
    onDeleteVariable: (name: String) -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val ds = LocalDevOpsStrings.current
    val semantic = LocalSemanticColors.current

    var showVariables by remember { mutableStateOf(false) }
    var secretDialogInitialName by remember { mutableStateOf<String?>(null) }
    var showSecretDialog by remember { mutableStateOf(false) }
    var secretToDelete by remember { mutableStateOf<String?>(null) }

    var editingVariable by remember { mutableStateOf<RepoVariableItem?>(null) }
    var showVariableDialog by remember { mutableStateOf(false) }
    var variableToDelete by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { onToast(it, false) }
    }
    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let { onToast(it, true) }
    }

    if (state.isLoading && state.secrets.isEmpty() && state.variables.isEmpty()) {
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
            .testTag("secrets_pull_to_refresh")
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Sub-tab switch: Secrets / Variables
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SelectChip(
                label = "${ds.secretsSubTab} (${state.secrets.size})",
                selected = !showVariables,
                onClick = { showVariables = false },
                modifier = Modifier
                    .weight(1f)
                    .testTag("subtab_secrets_chip")
            )
            SelectChip(
                label = "${ds.variablesSubTab} (${state.variables.size})",
                selected = showVariables,
                onClick = { showVariables = true },
                modifier = Modifier
                    .weight(1f)
                    .testTag("subtab_variables_chip")
            )
        }

        if (!showVariables) {
            // Security note banner
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = semantic.successContainer,
                border = BorderStroke(1.dp, semantic.success.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = semantic.onSuccessContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        ds.secretsSecurityNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.onSuccessContainer
                    )
                }
            }

            // Release signing preset helpers (names only — never values)
            GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        ds.secretsPresetsTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        ds.secretsPresetHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SIGNING_PRESETS.forEach { preset ->
                            AssistChip(
                                onClick = {
                                    secretDialogInitialName = preset
                                    showSecretDialog = true
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    labelColor = MaterialTheme.colorScheme.onSurface
                                ),
                                label = {
                                    LtrText(
                                        preset,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily)
                                    )
                                },
                                modifier = Modifier.testTag("preset_chip_$preset")
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    secretDialogInitialName = ""
                    showSecretDialog = true
                },
                enabled = !state.isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("add_secret_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(ds.secretsAddAction, fontWeight = FontWeight.Bold)
            }

            if (state.secrets.isEmpty()) {
                Text(
                    text = ds.secretsEmpty,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            } else {
                state.secrets.forEach { secret ->
                    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                LtrText(
                                    text = secret.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = FormatUtils.formatRelativeDate(secret.updatedAt, isArabic),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    secretDialogInitialName = secret.name
                                    showSecretDialog = true
                                },
                                modifier = Modifier.testTag("edit_secret_${secret.name}")
                            ) {
                                Icon(
                                    Icons.Rounded.Edit,
                                    contentDescription = ds.edit,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { secretToDelete = secret.name },
                                modifier = Modifier.testTag("delete_secret_${secret.name}")
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteForever,
                                    contentDescription = ds.delete,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Button(
                onClick = {
                    editingVariable = null
                    showVariableDialog = true
                },
                enabled = !state.isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("add_variable_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(ds.variablesAddAction, fontWeight = FontWeight.Bold)
            }

            if (state.variables.isEmpty()) {
                Text(
                    text = ds.variablesEmpty,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            } else {
                state.variables.forEach { variable ->
                    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                LtrText(
                                    text = variable.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                LtrText(
                                    text = variable.value,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = {
                                    editingVariable = variable
                                    showVariableDialog = true
                                },
                                modifier = Modifier.testTag("edit_var_${variable.name}")
                            ) {
                                Icon(
                                    Icons.Rounded.Edit,
                                    contentDescription = ds.edit,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { variableToDelete = variable.name },
                                modifier = Modifier.testTag("delete_var_${variable.name}")
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteForever,
                                    contentDescription = ds.delete,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
    }

    // Secret Add/Update dialog — value is never persisted and cleared immediately upon save/dismiss
    if (showSecretDialog) {
        val isEditingExisting = !secretDialogInitialName.isNullOrBlank() && state.secrets.any { it.name == secretDialogInitialName }
        var name by remember(secretDialogInitialName) { mutableStateOf(secretDialogInitialName.orEmpty()) }
        var secretValue by remember { mutableStateOf("") }
        val isNameValid = name.isBlank() || DomainDnsHelper.isValidActionsName(name.uppercase())

        AlertDialog(
            onDismissRequest = {
                secretValue = ""
                showSecretDialog = false
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    if (isEditingExisting) ds.secretsUpdateTitle else ds.secretsAddTitle,
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.uppercase() },
                        label = { Text(ds.secretsNameLabel) },
                        supportingText = if (!isNameValid) {
                            { Text(ds.secretsNameInvalid, color = MaterialTheme.colorScheme.error) }
                        } else null,
                        singleLine = true,
                        isError = !isNameValid,
                        shape = RoundedCornerShape(14.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            textDirection = TextDirection.Ltr
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("secret_name_input")
                    )
                    OutlinedTextField(
                        value = secretValue,
                        onValueChange = { secretValue = it },
                        label = { Text(ds.secretsValueLabel) },
                        visualTransformation = PasswordVisualTransformation(),
                        maxLines = 4,
                        shape = RoundedCornerShape(14.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            textDirection = TextDirection.Ltr
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("secret_value_input")
                    )
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        secretValue = ""
                        showSecretDialog = false
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text(ds.cancel) }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val toSend = secretValue
                        secretValue = ""
                        onSaveSecret(name, toSend) { showSecretDialog = false }
                    },
                    enabled = name.isNotBlank() && isNameValid && secretValue.isNotEmpty() && !state.isSaving,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("save_secret_confirm_button")
                ) { Text(ds.save) }
            }
        )
    }

    if (showVariableDialog) {
        val editing = editingVariable
        var name by remember(editing) { mutableStateOf(editing?.name.orEmpty()) }
        var value by remember(editing) { mutableStateOf(editing?.value.orEmpty()) }
        val isNameValid = name.isBlank() || DomainDnsHelper.isValidActionsName(name.uppercase())

        AlertDialog(
            onDismissRequest = { showVariableDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    if (editing != null) ds.variablesUpdateTitle else ds.variablesAddTitle,
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.uppercase() },
                        label = { Text(ds.variablesNameLabel) },
                        supportingText = if (!isNameValid) {
                            { Text(ds.variablesNameInvalid, color = MaterialTheme.colorScheme.error) }
                        } else null,
                        enabled = editing == null,
                        singleLine = true,
                        isError = !isNameValid,
                        shape = RoundedCornerShape(14.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            textDirection = TextDirection.Ltr
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("variable_name_input")
                    )
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it },
                        label = { Text(ds.variablesValueLabel) },
                        maxLines = 4,
                        shape = RoundedCornerShape(14.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            textDirection = TextDirection.Ltr
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("variable_value_input")
                    )
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showVariableDialog = false }, shape = RoundedCornerShape(12.dp)) { Text(ds.cancel) }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveVariable(name, value, editing != null) { showVariableDialog = false }
                    },
                    enabled = name.isNotBlank() && isNameValid && !state.isSaving,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("save_variable_confirm_button")
                ) { Text(ds.save) }
            }
        )
    }

    secretToDelete?.let { name ->
        AlertDialog(
            onDismissRequest = { secretToDelete = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = RoundedCornerShape(24.dp),
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(ds.secretsDeleteConfirmTitle, style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(ds.secretsDeleteConfirmBody, style = MaterialTheme.typography.bodyMedium)
                    LtrText(name, style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { secretToDelete = null }, shape = RoundedCornerShape(12.dp)) { Text(ds.cancel) }
            },
            confirmButton = {
                Button(
                    onClick = {
                        secretToDelete = null
                        onDeleteSecret(name)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("confirm_delete_secret_button")
                ) { Text(ds.delete) }
            }
        )
    }

    variableToDelete?.let { name ->
        AlertDialog(
            onDismissRequest = { variableToDelete = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = RoundedCornerShape(24.dp),
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(ds.variablesDeleteConfirmTitle, style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(ds.variablesDeleteConfirmBody, style = MaterialTheme.typography.bodyMedium)
                    LtrText(name, style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { variableToDelete = null }, shape = RoundedCornerShape(12.dp)) { Text(ds.cancel) }
            },
            confirmButton = {
                Button(
                    onClick = {
                        variableToDelete = null
                        onDeleteVariable(name)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("confirm_delete_variable_button")
                ) { Text(ds.delete) }
            }
        )
    }
}

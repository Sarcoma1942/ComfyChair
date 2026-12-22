@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package sh.hnet.comfychair.ui.screens.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import sh.hnet.comfychair.R
import sh.hnet.comfychair.storage.PromptPresetStorage
import sh.hnet.comfychair.ui.components.LogViewerDialog
import sh.hnet.comfychair.ui.components.settings.ConfirmDestructiveDialog
import sh.hnet.comfychair.ui.components.settings.SettingsActionButton
import sh.hnet.comfychair.ui.components.settings.SettingsActionRow
import sh.hnet.comfychair.ui.components.settings.SettingsDescription
import sh.hnet.comfychair.ui.components.settings.SettingsGroup
import sh.hnet.comfychair.ui.components.settings.SettingsPage
import sh.hnet.comfychair.ui.components.settings.SettingsSwitchRow
import sh.hnet.comfychair.util.AppErrors
import sh.hnet.comfychair.util.DebugLogger
import sh.hnet.comfychair.viewmodel.SettingsViewModel

private fun timestamp(): String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

/** Backup and restore: export the configuration to a file, or restore it from one (confirmed after picking it). */
@Composable
fun BackupSettingsPage(viewModel: SettingsViewModel, onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let { viewModel.createBackup(context, it) }
    }
    // A small backup: pictures and clips stay on the server
    val saveSmallLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let { viewModel.createBackup(context, it, small = true) }
    }
    // The restore is confirmed by the settings event host once the file is checked
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { viewModel.startRestore(it) }
    }
    // The prompt library alone, as its own file
    val exportPromptsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val ok = runCatching {
            context.contentResolver.openOutputStream(uri)?.use {
                it.write(PromptPresetStorage(context).exportJson().toByteArray(Charsets.UTF_8))
            } != null
        }.getOrDefault(false)
        Toast.makeText(context, if (ok) R.string.msg_prompt_library_exported else R.string.error_prompt_library_file, Toast.LENGTH_SHORT).show()
    }
    val importPromptsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull()
        val count = text?.let { PromptPresetStorage(context).importJson(it) } ?: -1
        val message = if (count < 0) context.getString(R.string.error_prompt_library_file)
            else context.getString(R.string.msg_prompt_library_imported, count)
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    SettingsPage(stringResource(R.string.title_backup_restore), onNavigateBack) {
        SettingsDescription(stringResource(R.string.desc_backup_restore))
        SettingsDescription(stringResource(R.string.desc_backup_mod_data))
        SettingsGroup {
            row { shapes ->
                SettingsActionRow(
                    shapes = shapes,
                    icon = ImageVector.vectorResource(R.drawable.ic_save_alt),
                    title = stringResource(R.string.button_backup_create_small),
                    supporting = stringResource(R.string.desc_backup_create_small),
                    onClick = { saveSmallLauncher.launch("comfychair_backup_small_${timestamp()}.zip") }
                )
            }
            row { shapes ->
                SettingsActionRow(
                    shapes = shapes,
                    icon = ImageVector.vectorResource(R.drawable.ic_save_alt),
                    title = stringResource(R.string.button_backup_create_full),
                    supporting = stringResource(R.string.desc_backup_create_full),
                    onClick = { saveLauncher.launch("comfychair_backup_${timestamp()}.zip") }
                )
            }
            row { shapes ->
                SettingsActionRow(
                    shapes = shapes,
                    icon = ImageVector.vectorResource(R.drawable.ic_settings_backup_restore),
                    title = stringResource(R.string.button_backup_restore),
                    onClick = { restoreLauncher.launch("*/*") }
                )
            }
        }
        SettingsGroup(stringResource(R.string.title_prompt_library_file)) {
            row { shapes ->
                SettingsActionRow(
                    shapes = shapes,
                    icon = Icons.Rounded.FileUpload,
                    title = stringResource(R.string.button_prompt_library_export),
                    onClick = { exportPromptsLauncher.launch("comfychair_prompts_${timestamp()}.json") }
                )
            }
            row { shapes ->
                SettingsActionRow(
                    shapes = shapes,
                    icon = Icons.Rounded.FileDownload,
                    title = stringResource(R.string.button_prompt_library_import),
                    onClick = { importPromptsLauncher.launch("application/json") }
                )
            }
        }
    }
}

/** Cache: what clearing it deletes, and the action, confirmed. */
@Composable
fun CacheSettingsPage(viewModel: SettingsViewModel, onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    var confirm by remember { mutableStateOf(false) }

    SettingsPage(stringResource(R.string.title_settings_cache_page), onNavigateBack) {
        SettingsDescription(stringResource(R.string.desc_settings_cache_page))
        SettingsActionButton(
            icon = ImageVector.vectorResource(R.drawable.ic_delete_sweep),
            title = stringResource(R.string.button_clear_cache),
            destructive = true,
            onClick = { confirm = true }
        )
    }

    if (confirm) {
        ConfirmDestructiveDialog(
            title = stringResource(R.string.title_confirm_clear_cache),
            text = stringResource(R.string.msg_confirm_clear_cache),
            confirmLabel = stringResource(R.string.button_clear),
            icon = ImageVector.vectorResource(R.drawable.ic_delete_sweep),
            onConfirm = { viewModel.clearCache(context) },
            onDismiss = { confirm = false }
        )
    }
}

/** Debug log: capturing it, and viewing or saving what was captured. */
@Composable
fun DebugLogSettingsPage(viewModel: SettingsViewModel, onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val enabled by viewModel.isDebugLoggingEnabled.collectAsState()
    var showViewer by remember { mutableStateOf(false) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        try {
            context.contentResolver.openOutputStream(uri)?.use { it.write(DebugLogger.exportToString().toByteArray(Charsets.UTF_8)) }
            Toast.makeText(context, R.string.msg_debug_log_saved, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            AppErrors.report(context, R.string.error_debug_log_save)
        }
    }

    SettingsPage(stringResource(R.string.title_settings_debug_log), onNavigateBack) {
        SettingsDescription(stringResource(R.string.desc_debug_logging))
        SettingsGroup {
            row { shapes ->
                SettingsSwitchRow(
                    shapes = shapes,
                    title = stringResource(R.string.label_debug_logging_enable),
                    supporting = stringResource(R.string.desc_debug_logging_enable),
                    checked = enabled,
                    onCheckedChange = { viewModel.setDebugLoggingEnabled(context, it) }
                )
            }
            // Only while logging: before, there is nothing to view
            if (enabled) {
                row { shapes ->
                    SettingsActionRow(
                        shapes = shapes,
                        icon = ImageVector.vectorResource(R.drawable.ic_bug_report),
                        title = stringResource(R.string.button_debug_logging_view),
                        onClick = { showViewer = true }
                    )
                }
            }
        }
    }

    if (showViewer) {
        LogViewerDialog(
            onDismiss = { showViewer = false },
            onSave = { saveLauncher.launch("comfychair_log_${timestamp()}.txt") }
        )
    }
}

/** Reset: prompts and library, or all saved defaults; each confirmed with what returns to its default. */
@Composable
fun ResetSettingsPage(viewModel: SettingsViewModel, onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    var confirmPrompts by remember { mutableStateOf(false) }
    var confirmDefaults by remember { mutableStateOf(false) }

    SettingsPage(stringResource(R.string.title_settings_reset), onNavigateBack) {
        SettingsDescription(stringResource(R.string.desc_settings_reset))
        SettingsGroup {
            row { shapes ->
                SettingsActionRow(
                    shapes = shapes,
                    icon = ImageVector.vectorResource(R.drawable.ic_restart_alt),
                    title = stringResource(R.string.button_reset_prompts_and_library),
                    destructive = true,
                    onClick = { confirmPrompts = true }
                )
            }
            row { shapes ->
                SettingsActionRow(
                    shapes = shapes,
                    icon = ImageVector.vectorResource(R.drawable.ic_restore),
                    title = stringResource(R.string.button_restore_defaults),
                    destructive = true,
                    onClick = { confirmDefaults = true }
                )
            }
        }
    }

    if (confirmPrompts) {
        ConfirmDestructiveDialog(
            title = stringResource(R.string.title_confirm_reset_prompts),
            text = stringResource(R.string.msg_confirm_reset_prompts),
            confirmLabel = stringResource(R.string.button_reset),
            icon = ImageVector.vectorResource(R.drawable.ic_restart_alt),
            onConfirm = { viewModel.resetPromptsAndLibrary(context) },
            onDismiss = { confirmPrompts = false }
        )
    }
    if (confirmDefaults) {
        ConfirmDestructiveDialog(
            title = stringResource(R.string.title_confirm_restore_defaults),
            text = stringResource(R.string.msg_confirm_restore_defaults),
            confirmLabel = stringResource(R.string.button_restore),
            icon = ImageVector.vectorResource(R.drawable.ic_restore),
            onConfirm = { viewModel.restoreDefaults(context) },
            onDismiss = { confirmDefaults = false }
        )
    }
}

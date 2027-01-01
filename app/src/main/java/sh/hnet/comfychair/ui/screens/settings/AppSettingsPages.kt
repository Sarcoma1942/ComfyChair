@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package sh.hnet.comfychair.ui.screens.settings

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import sh.hnet.comfychair.R
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.ClipRest
import sh.hnet.comfychair.storage.AppSettings
import sh.hnet.comfychair.storage.MediaStorageMode
import sh.hnet.comfychair.ui.components.LookAmount
import sh.hnet.comfychair.ui.components.settings.SettingsGroupScope
import sh.hnet.comfychair.ui.components.settings.ConfirmDestructiveDialog
import sh.hnet.comfychair.ui.components.settings.SettingsDescription
import sh.hnet.comfychair.ui.components.settings.SettingsGroup
import sh.hnet.comfychair.ui.components.settings.SettingsInfoRow
import sh.hnet.comfychair.ui.components.settings.SettingsPage
import sh.hnet.comfychair.ui.components.settings.SettingsRadioRow
import sh.hnet.comfychair.ui.theme.AppLook
import sh.hnet.comfychair.ui.theme.Brightness
import sh.hnet.comfychair.ui.components.settings.SettingsSwitchRow
import sh.hnet.comfychair.util.RestBetweenClips
import sh.hnet.comfychair.util.SharpLook
import sh.hnet.comfychair.util.SharpVideo
import sh.hnet.comfychair.viewmodel.SettingsViewModel

/** Connection: auto-connect, and offline mode (only with media stored on the device, where its cache lives). */
@Composable
fun ConnectionSettingsPage(viewModel: SettingsViewModel, onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val autoConnect by viewModel.isAutoConnectEnabled.collectAsState()
    val offlineMode by viewModel.isOfflineMode.collectAsState()
    val mediaStorageMode by viewModel.mediaStorageMode.collectAsState()
    val offlineAvailable = mediaStorageMode == MediaStorageMode.DEVICE

    SettingsPage(stringResource(R.string.title_settings_connection), onNavigateBack) {
        SettingsGroup {
            row { shapes ->
                SettingsSwitchRow(
                    shapes = shapes,
                    title = stringResource(R.string.label_auto_connect),
                    supporting = stringResource(R.string.desc_auto_connect),
                    checked = autoConnect,
                    onCheckedChange = { viewModel.setAutoConnectEnabled(context, it) }
                )
            }
            row { shapes ->
                SettingsSwitchRow(
                    shapes = shapes,
                    title = stringResource(R.string.label_offline_mode),
                    supporting = stringResource(
                        if (offlineAvailable) R.string.desc_offline_mode else R.string.msg_offline_mode_requires_disk_cache
                    ),
                    checked = offlineMode,
                    enabled = offlineAvailable,
                    onCheckedChange = { viewModel.setOfflineMode(context, it) }
                )
            }
        }
    }
}

/** Generation: live preview, prompt spell check, and how the finished videos are sharpened while they play. */
@Composable
fun GenerationSettingsPage(viewModel: SettingsViewModel, onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val livePreview by viewModel.isLivePreviewEnabled.collectAsState()
    val spellCheck by viewModel.isPromptSpellCheckEnabled.collectAsState()
    // The same switch as in Upscale / smooth
    var smooth by remember { mutableStateOf(AppSettings.isSmoothEveryClip(context)) }
    var rest by remember { mutableStateOf(AppSettings.getClipRest(context)) }
    // Whether the server can't do it; only said when it answers
    val noRest by produceState(false) {
        value = ConnectionManager.clientOrNull?.let { RestBetweenClips.look(it) }?.let { it.answered && it.waiter == null } ?: false
    }

    SettingsPage(stringResource(R.string.title_settings_generation), onNavigateBack) {
        SettingsGroup {
            row { shapes ->
                SettingsSwitchRow(
                    shapes = shapes,
                    title = stringResource(R.string.label_smooth_every_clip),
                    supporting = stringResource(R.string.desc_smooth_every_clip),
                    checked = smooth,
                    onCheckedChange = {
                        AppSettings.setSmoothEveryClip(context, it)
                        smooth = it
                    }
                )
            }
            row { shapes ->
                val title = stringResource(R.string.label_clip_rest)
                val at = ClipRest.CHOICES.indexOfLast { it <= rest }.coerceAtLeast(0)
                SettingsInfoRow(
                    shapes = shapes,
                    title = title,
                    value = stringResource(if (noRest) R.string.msg_clip_rest_missing else R.string.desc_clip_rest),
                    trailing = {
                        LookAmount(
                            title, at, ClipRest.CHOICES.indices,
                            onChange = {
                                rest = ClipRest.CHOICES[it]
                                AppSettings.setClipRest(context, rest)
                            },
                            buttonSize = 48.dp,
                            shown = if (rest == 0) stringResource(R.string.clip_rest_off) else stringResource(R.string.clip_rest_seconds, rest)
                        )
                    }
                )
            }
            row { shapes ->
                SettingsSwitchRow(
                    shapes = shapes,
                    title = stringResource(R.string.label_live_preview),
                    supporting = stringResource(R.string.desc_live_preview),
                    checked = livePreview,
                    onCheckedChange = { viewModel.setLivePreviewEnabled(context, it) }
                )
            }
            row { shapes ->
                SettingsSwitchRow(
                    shapes = shapes,
                    title = stringResource(R.string.label_prompt_spell_check),
                    supporting = stringResource(R.string.desc_prompt_spell_check),
                    checked = spellCheck,
                    onCheckedChange = { viewModel.setPromptSpellCheckEnabled(context, it) }
                )
            }
        }
        // The player's own buttons, which set the same
        var sharpen by remember { mutableStateOf(AppSettings.isViewerSharpen(context)) }
        var look by remember { mutableStateOf(AppSettings.getViewerLook(context)) }
        fun change(to: SharpLook) {
            AppSettings.setViewerLook(context, to)
            look = to
        }
        SettingsGroup {
            row { shapes ->
                SettingsSwitchRow(
                    shapes = shapes,
                    title = stringResource(R.string.label_sharpen_videos),
                    supporting = stringResource(R.string.desc_sharpen_videos),
                    checked = sharpen,
                    onCheckedChange = {
                        AppSettings.setViewerSharpen(context, it)
                        sharpen = it
                    }
                )
            }
            amountRow(R.string.label_sharpen_amount, R.string.desc_sharpen_amount, look.amount, SharpVideo.AMOUNTS, sharpen) { change(look.copy(amount = it)) }
            row { shapes ->
                SettingsSwitchRow(
                    shapes = shapes,
                    title = stringResource(R.string.label_clean_up),
                    supporting = stringResource(R.string.desc_clean_up),
                    checked = look.cleanUp,
                    onCheckedChange = { change(look.copy(cleanUp = it)) }
                )
            }
            amountRow(R.string.label_colour_pop, R.string.desc_colour_pop, look.colour, SharpVideo.EXTRAS, sharpen) { change(look.copy(colour = it)) }
            amountRow(R.string.label_film_grain, R.string.desc_film_grain, look.grain, SharpVideo.EXTRAS, sharpen) { change(look.copy(grain = it)) }
        }
    }
}

private fun SettingsGroupScope.amountRow(title: Int, description: Int, amount: Int, range: IntRange, enabled: Boolean, onChange: (Int) -> Unit) {
    row { shapes ->
        SettingsInfoRow(
            shapes = shapes,
            title = stringResource(title),
            value = stringResource(description),
            trailing = { LookAmount(stringResource(title), amount, range, onChange, enabled = enabled, buttonSize = 48.dp) }
        )
    }
}

/**
 * Media and privacy: where generated media are kept, each option with its consequences. Switching to memory only
 * deletes the media stored on the device, so it's confirmed when there are any.
 */
@Composable
fun MediaPrivacySettingsPage(viewModel: SettingsViewModel, onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val mode by viewModel.mediaStorageMode.collectAsState()
    var confirmMemoryOnly by remember { mutableStateOf(false) }

    SettingsPage(stringResource(R.string.title_settings_media_privacy), onNavigateBack) {
        SettingsDescription(stringResource(R.string.desc_settings_cache))
        SettingsGroup {
            row { shapes ->
                SettingsRadioRow(
                    shapes = shapes,
                    title = stringResource(R.string.label_media_storage_memory_only),
                    supporting = stringResource(R.string.desc_media_storage_memory_only),
                    selected = mode == MediaStorageMode.MEMORY_ONLY,
                    onSelect = {
                        if (mode == MediaStorageMode.MEMORY_ONLY) return@SettingsRadioRow
                        if (viewModel.hasStoredMedia(context)) confirmMemoryOnly = true
                        else viewModel.setMediaStorageMode(context, MediaStorageMode.MEMORY_ONLY)
                    }
                )
            }
            row { shapes ->
                SettingsRadioRow(
                    shapes = shapes,
                    title = stringResource(R.string.label_media_storage_memory_persisted),
                    supporting = stringResource(R.string.desc_media_storage_memory_persisted),
                    selected = mode == MediaStorageMode.MEMORY_PERSISTED,
                    onSelect = { viewModel.setMediaStorageMode(context, MediaStorageMode.MEMORY_PERSISTED) }
                )
            }
            row { shapes ->
                SettingsRadioRow(
                    shapes = shapes,
                    title = stringResource(R.string.label_media_storage_device),
                    supporting = stringResource(R.string.desc_media_storage_device),
                    selected = mode == MediaStorageMode.DEVICE,
                    onSelect = { viewModel.setMediaStorageMode(context, MediaStorageMode.DEVICE) }
                )
            }
        }
    }

    if (confirmMemoryOnly) {
        ConfirmDestructiveDialog(
            title = stringResource(R.string.title_media_storage_memory_only_confirm),
            text = stringResource(R.string.msg_media_storage_memory_only_confirm),
            confirmLabel = stringResource(R.string.button_delete),
            icon = ImageVector.vectorResource(R.drawable.ic_memory),
            onConfirm = { viewModel.setMediaStorageMode(context, MediaStorageMode.MEMORY_ONLY) },
            onDismiss = { confirmMemoryOnly = false }
        )
    }
}

/** A language the app is translated to, by its own name; an empty tag follows the system. */
class LanguageOption(val localeTag: String, @StringRes val nameRes: Int)

/** System default first, then by native name. */
val appLanguages = listOf(
    LanguageOption("", R.string.language_system_default),
    LanguageOption("de", R.string.language_name_de),
    LanguageOption("en", R.string.language_name_en),
    LanguageOption("es", R.string.language_name_es),
    LanguageOption("fr", R.string.language_name_fr),
    LanguageOption("pl", R.string.language_name_pl),
    LanguageOption("zh", R.string.language_name_zh)
)

/** The app's language tag; empty when it follows the system. */
fun currentLanguageTag(context: Context): String {
    val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
    return if (locales.isEmpty) "" else locales.get(0)?.language ?: ""
}

/** Language: one choice among the translations; the system recreates the activity in the new language. */
@Composable
fun LanguageSettingsPage(onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val current = remember { currentLanguageTag(context) }

    SettingsPage(stringResource(R.string.title_settings_language_page), onNavigateBack) {
        SettingsGroup {
            appLanguages.forEach { language ->
                row { shapes ->
                    SettingsRadioRow(
                        shapes = shapes,
                        title = stringResource(language.nameRes),
                        selected = language.localeTag == current,
                        onSelect = {
                            if (language.localeTag == current) return@SettingsRadioRow
                            context.getSystemService(LocaleManager::class.java).applicationLocales =
                                if (language.localeTag.isEmpty()) LocaleList.getEmptyLocaleList()
                                else LocaleList.forLanguageTags(language.localeTag)
                        }
                    )
                }
            }
        }
    }
}

/** Look: light or dark, whose colours, and where the tabs are. */
@Composable
fun LookSettingsPage(onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    SettingsPage(stringResource(R.string.title_settings_look), onNavigateBack) {
        SettingsGroup {
            listOf(Brightness.PHONE to R.string.look_phone, Brightness.LIGHT to R.string.look_light, Brightness.DARK to R.string.look_dark).forEach { (brightness, label) ->
                row { shapes ->
                    SettingsRadioRow(shapes = shapes, title = stringResource(label), selected = AppLook.brightness == brightness, onSelect = { AppLook.setBrightness(context, brightness) })
                }
            }
        }
        SettingsGroup {
            row { shapes ->
                SettingsSwitchRow(
                    shapes = shapes, title = stringResource(R.string.look_wallpaper), supporting = stringResource(R.string.look_wallpaper_about),
                    checked = AppLook.wallpaper, onCheckedChange = { AppLook.setWallpaper(context, it) }
                )
            }
            row { shapes ->
                SettingsSwitchRow(
                    shapes = shapes, title = stringResource(R.string.look_tabs_top), supporting = stringResource(R.string.look_tabs_top_about),
                    checked = AppLook.tabsOnTop, onCheckedChange = { AppLook.setTabsOnTop(context, it) }
                )
            }
        }
    }
}

/** Edge routers of the workflow editor, with their names. */
val edgeRouters = listOf("hermite" to R.string.option_edge_router_hermite, "bezier" to R.string.option_edge_router_bezier)

/** Workflow editor: how connections are drawn. */
@Composable
fun WorkflowEditorSettingsPage(viewModel: SettingsViewModel, onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val routerId by viewModel.edgeRouterId.collectAsState()

    SettingsPage(stringResource(R.string.title_settings_workflow_editor), onNavigateBack) {
        // How connections are drawn: one choice
        SettingsGroup(stringResource(R.string.label_edge_style)) {
            edgeRouters.forEach { (id, label) ->
                row { shapes ->
                    SettingsRadioRow(
                        shapes = shapes,
                        title = stringResource(label),
                        selected = id == routerId,
                        onSelect = { viewModel.setEdgeRouterId(context, id) }
                    )
                }
            }
        }
    }
}

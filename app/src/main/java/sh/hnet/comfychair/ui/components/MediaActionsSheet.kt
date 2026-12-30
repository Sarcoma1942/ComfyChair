package sh.hnet.comfychair.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.HeartBroken
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import sh.hnet.comfychair.R

/** Something that can be done with a picture or clip. */
class MediaAction(@param:StringRes val label: Int, val icon: ImageVector, val danger: Boolean = false, val onClick: () -> Unit)

/** What belongs together, under its heading. */
class MediaActionGroup(@param:StringRes val title: Int, val actions: List<MediaAction>)

/**
 * What can be done with a picture or clip, sorted: what to do next with it, keeping it, about it, and the other models.
 *
 * @param use Sends it on; with true, a clip's frame on screen rather than the whole of it
 * @param frames A clip is stopped on a frame that can be used
 * @param onKeep Puts a picture of a wall in the Gallery, or takes it out when it's [kept]
 * @param onReference Adds a picture to those being edited together, where there's room
 */
@Composable
fun mediaActionGroups(
    isVideo: Boolean,
    use: (target: SourceTarget, currentFrame: Boolean) -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onKeep: (() -> Unit)? = null,
    kept: Boolean = false,
    frames: Boolean = false,
    onSaveFrame: (() -> Unit)? = null,
    onReference: (() -> Unit)? = null,
    onInfo: (() -> Unit)? = null,
    onFileStats: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
): List<MediaActionGroup> {
    val upscale = ImageVector.vectorResource(R.drawable.ic_auto_fix_high)
    val animate = ImageVector.vectorResource(R.drawable.ic_animation)
    val edit = ImageVector.vectorResource(R.drawable.ic_edit)
    val add = ImageVector.vectorResource(R.drawable.ic_add_photo_alternate)
    val film = ImageVector.vectorResource(R.drawable.ic_movie)
    fun send(label: Int, icon: ImageVector, target: SourceTarget, currentFrame: Boolean = false) =
        MediaAction(label, icon) { use(target, currentFrame) }
    return listOf(
        MediaActionGroup(
            R.string.actions_next,
            if (isVideo) listOfNotNull(
                send(R.string.button_process, upscale, SourceTarget.PROCESS),
                if (frames) send(R.string.button_carry_on_this_frame, animate, SourceTarget.CARRY_ON, currentFrame = true) else null,
                send(R.string.action_animate_end, animate, SourceTarget.CARRY_ON),
                send(R.string.action_edit, edit, SourceTarget.H3_EDIT_VIDEO),
                send(R.string.button_add_to_film, film, SourceTarget.FILM),
                send(R.string.action_to_cards, Icons.Rounded.Style, SourceTarget.WATCH)
            ) else listOfNotNull(
                send(R.string.action_upscale, upscale, SourceTarget.PROCESS),
                send(R.string.button_animate_it, animate, SourceTarget.CARRY_ON),
                send(R.string.action_edit, edit, SourceTarget.H3_EDIT_IMAGE),
                send(R.string.action_in_picture, add, SourceTarget.H3_STILL),
                send(R.string.action_in_video, add, SourceTarget.REFERENCE_TO_VIDEO),
                onReference?.let { MediaAction(R.string.button_use_as_reference, add, onClick = it) }
            )
        ),
        MediaActionGroup(
            R.string.actions_keep,
            listOfNotNull(
                onKeep?.let { MediaAction(if (kept) R.string.wall_unkeep else R.string.wall_keep, if (kept) Icons.Rounded.HeartBroken else Icons.Rounded.Favorite, onClick = it) },
                MediaAction(R.string.media_viewer_save, ImageVector.vectorResource(R.drawable.ic_download), onClick = onSave),
                onSaveFrame?.let { MediaAction(R.string.media_viewer_save_frame, ImageVector.vectorResource(R.drawable.ic_photo_camera), onClick = it) },
                MediaAction(R.string.media_viewer_share, ImageVector.vectorResource(R.drawable.ic_share), onClick = onShare)
            )
        ),
        MediaActionGroup(
            R.string.actions_about,
            listOfNotNull(
                onInfo?.let { MediaAction(R.string.button_show_metadata, ImageVector.vectorResource(R.drawable.ic_info), onClick = it) },
                onFileStats?.let { MediaAction(R.string.button_file_stats, Icons.Rounded.AspectRatio, onClick = it) },
                onDelete?.let { MediaAction(R.string.media_viewer_delete, ImageVector.vectorResource(R.drawable.ic_delete), danger = true, onClick = it) }
            )
        ),
        MediaActionGroup(
            R.string.actions_others,
            if (isVideo) listOfNotNull(
                if (frames) send(R.string.button_edit_this_frame, edit, SourceTarget.IMAGE_TO_IMAGE, currentFrame = true) else null,
                send(R.string.button_edit_this_video, ImageVector.vectorResource(R.drawable.ic_movie_filter), SourceTarget.VIDEO_TO_VIDEO)
            ) else listOf(
                send(R.string.button_edit_this_image, edit, SourceTarget.IMAGE_TO_IMAGE),
                send(R.string.button_animate_it, animate, SourceTarget.IMAGE_TO_VIDEO)
            )
        )
    )
}

/**
 * Everything that can be done with a picture or clip, in one place and named: the same wherever it's shown, large in the
 * viewer or as a result where it was made.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaActionsSheet(groups: List<MediaActionGroup>, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 20.dp)
        ) {
            Text(stringResource(R.string.actions_title), style = MaterialTheme.typography.titleLarge)
            groups.filter { it.actions.isNotEmpty() }.forEach { group ->
                Text(
                    stringResource(group.title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
                group.actions.chunked(PER_ROW).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                        row.forEach { action ->
                            ActionTile(action, Modifier.weight(1f).fillMaxHeight()) {
                                onDismiss()
                                action.onClick()
                            }
                        }
                        repeat(PER_ROW - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionTile(action: MediaAction, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = if (action.danger) scheme.errorContainer else scheme.surfaceContainerHighest,
        contentColor = if (action.danger) scheme.onErrorContainer else scheme.onSurface,
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            modifier = Modifier.heightIn(min = 76.dp).padding(horizontal = 6.dp, vertical = 10.dp)
        ) {
            Icon(action.icon, contentDescription = null, tint = if (action.danger) scheme.onErrorContainer else scheme.primary, modifier = Modifier.size(26.dp))
            Text(stringResource(action.label), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

private const val PER_ROW = 3

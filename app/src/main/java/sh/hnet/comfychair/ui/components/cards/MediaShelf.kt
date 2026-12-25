package sh.hnet.comfychair.ui.components.cards

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.io.File
import sh.hnet.comfychair.R
import sh.hnet.comfychair.WorkflowManager.ReferenceKind
import sh.hnet.comfychair.model.Card
import sh.hnet.comfychair.model.PictureRole
import sh.hnet.comfychair.ui.components.generation.rememberPhoto
import sh.hnet.comfychair.viewmodel.ReferenceItem
import sh.hnet.comfychair.viewmodel.ReferenceToVideoViewModel

private fun roleLabel(role: PictureRole): Int = when (role) {
    PictureRole.PLACE -> R.string.picture_place
    PictureRole.STYLE -> R.string.picture_style
    PictureRole.THING -> R.string.picture_thing
    PictureRole.START -> R.string.picture_start
}

/** What can be done with a picture, clip or sound of the shelf. */
class MediaActions(
    val onAdd: (ReferenceKind) -> Unit,
    val onOpen: (ReferenceItem) -> Unit,
    val onCrop: (ReferenceItem) -> Unit,
    val onSwap: (ReferenceItem) -> Unit,
    val onSound: (ReferenceItem, Boolean) -> Unit,
    val onRole: (ReferenceItem, PictureRole) -> Unit,
    val onRemove: (ReferenceItem) -> Unit
)

/**
 * Create's pictures, clips and sounds, each kind in its own place with how many of H3's places are taken. The photos of
 * the people on the board take places among the pictures, so they're shown there too.
 */
@Composable
fun MediaShelf(
    still: Boolean,
    references: List<ReferenceItem>,
    peoplePhotos: List<Pair<Card, File>>,
    roleOf: (ReferenceItem) -> PictureRole,
    drag: BoardDrag,
    actions: MediaActions,
    onDrop: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = modifier.fillMaxWidth()) {
        @Composable
        fun place(kind: ReferenceKind, label: Int, icon: ImageVector, max: Int) {
            val items = references.filter { it.kind == kind }
            val faces = if (kind == ReferenceKind.IMAGE) peoplePhotos else emptyList()
            // What holds more gets more of the row
            val weight = 1f + 0.33f * (items.size + faces.size).coerceAtMost(3)
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .weight(weight)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 4.dp, vertical = 6.dp)
            ) {
                Text(
                    stringResource(label, items.size + faces.size, max),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    if (items.size < max) {
                        Box(
                            Modifier
                                .size(TileSize)
                                .clip(TileShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .clickable { actions.onAdd(kind) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.media_add, stringResource(label, items.size + faces.size, max)),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                    items.forEach { item ->
                        key(item.id) { MediaTile(item, icon, roleOf(item), drag, actions, onDrop) }
                    }
                    faces.forEach { (person, file) ->
                        val photo = rememberPhoto(file, 128)
                        Box(
                            Modifier
                                .size(TileSize)
                                .clip(TileShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .border(2.dp, PersonColors.of(person.sex).symbol, TileShape)
                        ) {
                            if (photo != null) Image(photo, contentDescription = person.name, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
        place(ReferenceKind.IMAGE, R.string.media_images, Icons.Rounded.Image, ReferenceToVideoViewModel.MAX_IMAGES)
        if (!still) {
            place(ReferenceKind.VIDEO, R.string.media_videos, Icons.Rounded.Movie, ReferenceToVideoViewModel.MAX_VIDEOS)
            place(ReferenceKind.AUDIO, R.string.media_sounds, Icons.Rounded.MusicNote, ReferenceToVideoViewModel.MAX_AUDIOS)
        }
    }
}

private val TileSize = 40.dp
private val TileShape = RoundedCornerShape(8.dp)

/** A picture, clip or sound: tapped, what it's for and what can be done with it; held, it can be thrown away. */
@Composable
private fun MediaTile(
    item: ReferenceItem,
    icon: ImageVector,
    role: PictureRole,
    drag: BoardDrag,
    actions: MediaActions,
    onDrop: () -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        ReferenceThumb(
            item, icon,
            Modifier
                .size(TileSize)
                .alpha(if (drag.held?.id == item.id) 0.3f else 1f)
                .clip(TileShape)
                .clickable { open = true }
                .dragSource(drag, Held(reference = item, added = true), onHold = { open = true }, onDrop = onDrop)
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            @Composable
            fun choice(label: Int, checked: Boolean = false, onClick: () -> Unit) = DropdownMenuItem(
                text = { Text(stringResource(label)) },
                onClick = {
                    open = false
                    onClick()
                },
                trailingIcon = if (checked) ({ Icon(Icons.Rounded.Check, contentDescription = null) }) else null
            )
            if (item.kind == ReferenceKind.IMAGE) {
                PictureRole.entries.forEach { choice(roleLabel(it), it == role) { actions.onRole(item, it) } }
                HorizontalDivider()
            }
            choice(if (item.kind == ReferenceKind.IMAGE) R.string.media_look else R.string.media_play) { actions.onOpen(item) }
            if (item.kind == ReferenceKind.IMAGE) choice(R.string.h3_edit_crop_erase) { actions.onCrop(item) }
            if (item.kind == ReferenceKind.VIDEO && item.hasSound) {
                choice(R.string.media_use_sound, item.withSound) { actions.onSound(item, !item.withSound) }
            }
            choice(R.string.media_swap) { actions.onSwap(item) }
            choice(R.string.card_remove) { actions.onRemove(item) }
        }
    }
}

/** A small picture of a reference: itself, a clip's first frame, or a note for a sound. */
@Composable
fun ReferenceThumb(item: ReferenceItem, icon: ImageVector, modifier: Modifier = Modifier) {
    val thumbnail = remember(item.thumbnail) { item.thumbnail?.asImageBitmap() }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        if (thumbnail != null) {
            Image(thumbnail, contentDescription = item.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(icon, contentDescription = item.name, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

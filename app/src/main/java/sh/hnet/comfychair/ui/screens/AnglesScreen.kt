package sh.hnet.comfychair.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwitchVideo
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.R
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.Angle
import sh.hnet.comfychair.model.AngleChoice
import sh.hnet.comfychair.model.AngleGroup
import sh.hnet.comfychair.model.AnglePicture
import sh.hnet.comfychair.model.AngleSet
import sh.hnet.comfychair.model.ClipLength
import sh.hnet.comfychair.repository.GalleryRepository
import sh.hnet.comfychair.ui.components.DockTool
import sh.hnet.comfychair.ui.components.DockToolsOf
import sh.hnet.comfychair.ui.components.LocalMediaViewer
import sh.hnet.comfychair.ui.components.cards.CardSheetFrame
import sh.hnet.comfychair.ui.components.cards.ClipSource
import sh.hnet.comfychair.ui.components.cards.timeLeft
import sh.hnet.comfychair.ui.components.dialogs.ConfirmDialog
import sh.hnet.comfychair.ui.components.generation.ShowMessages
import sh.hnet.comfychair.ui.components.mediaOrigin
import sh.hnet.comfychair.ui.components.mediaOriginKey
import sh.hnet.comfychair.util.AngleMaker
import sh.hnet.comfychair.util.AppErrors
import sh.hnet.comfychair.util.PromptHelper
import sh.hnet.comfychair.util.WallMaker
import sh.hnet.comfychair.viewmodel.MediaViewerItem
import sh.hnet.comfychair.viewmodel.ReferenceToVideoViewModel

/** What the user calls [angle]. */
internal fun angleName(angle: Angle): Int = when (angle) {
    Angle.WIDE -> R.string.angle_wide
    Angle.CLOSE -> R.string.angle_close
    Angle.SIDE -> R.string.angle_side
    Angle.LOW -> R.string.angle_low
    Angle.BEHIND -> R.string.angle_behind
    Angle.HIGH -> R.string.angle_high
    Angle.CORNER -> R.string.angle_corner
    Angle.FAR -> R.string.angle_far
    Angle.OVERHEAD -> R.string.angle_overhead
    Angle.DETAIL -> R.string.angle_detail
    Angle.HALF -> R.string.angle_half
    Angle.SHOULDER -> R.string.angle_shoulder
    Angle.TILT -> R.string.angle_tilt
    Angle.THROUGH -> R.string.angle_through
    Angle.DRONE -> R.string.angle_drone
    Angle.FACE -> R.string.angle_face
    Angle.OTHER_SIDE -> R.string.angle_other_side
    Angle.BACK_CORNER -> R.string.angle_back_corner
    Angle.GROUND -> R.string.angle_ground
    Angle.HIP -> R.string.angle_hip
    Angle.FEET -> R.string.angle_feet
    Angle.EYES -> R.string.angle_eyes
    Angle.REFLECTION -> R.string.angle_reflection
    Angle.FISHEYE -> R.string.angle_fisheye
    Angle.LONG_LENS -> R.string.angle_long_lens
}

private fun groupName(group: AngleGroup): Int = when (group) {
    AngleGroup.DISTANCE -> R.string.angles_group_distance
    AngleGroup.AROUND -> R.string.angles_group_around
    AngleGroup.HEIGHT -> R.string.angles_group_height
    AngleGroup.SPECIAL -> R.string.angles_group_special
}

/**
 * One scene from many angles: H3 makes a clip that cuts from one to the next, and a picture is taken of each. As they're
 * all of one clip, the people and the place are the same.
 *
 * @param viewModel Has the cards on Create, which a clip is made of when it isn't of an idea typed here
 * @param onCards To those cards
 */
@Composable
fun AnglesScreen(viewModel: ReferenceToVideoViewModel, onCards: () -> Unit) {
    val context = LocalContext.current
    remember { AngleMaker.ensureLoaded(context) }
    // Its messages, and its cards should the app have come back right here
    LaunchedEffect(Unit) {
        ConnectionManager.clientOrNull?.let { viewModel.initialize(context, it) }
        viewModel.restoreSaved(context)
    }
    ShowMessages(viewModel)
    val sets by AngleMaker.sets.collectAsState()
    val openId by AngleMaker.openId.collectAsState()
    val across by AngleMaker.across.collectAsState()
    val viewer = LocalMediaViewer.current
    val set = sets.firstOrNull { it.id == openId } ?: sets.firstOrNull()
    var starting by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }

    if (starting) AngleSheet(viewModel, onDismiss = { starting = false }, onCards = {
        starting = false
        onCards()
    })
    if (set == null) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.Bottom),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().padding(24.dp)
        ) {
            Icon(Icons.Rounded.SwitchVideo, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
            Text(stringResource(R.string.angles_title), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Text(stringResource(R.string.angles_intro), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = { starting = true }, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text(stringResource(R.string.angles_begin)) }
            PreviewPages(WallMaker.Page.ANGLES)
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        AnglePictures(set, across, Modifier.weight(1f))
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PreviewPages(WallMaker.Page.ANGLES)
                if (set.error != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(set.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    FilledTonalButton(onClick = { AngleMaker.again(set.id) }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(stringResource(R.string.button_retry), modifier = Modifier.padding(start = 6.dp))
                    }
                } else if (set.busy) {
                    AngleClock(set)
                } else Text(
                    if (set.found < set.choice.angles.size) stringResource(R.string.angles_missing, set.found, set.choice.angles.size) else stringResource(R.string.wall_hint),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (sets.size > 1) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(sets, key = { it.id }) { one ->
                        // Takes of the same scene are told apart by their number, the oldest being the first
                        val take = sets.drop(sets.indexOf(one)).count { it.title == one.title }
                        val name = one.title.take(28) + if (take > 1) " · $take" else ""
                        FilterChip(selected = one.id == set.id, onClick = { AngleMaker.show(one.id) }, label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (set.clip) FilledTonalButton(onClick = { viewer.openVideo(Uri.fromFile(AngleMaker.clip(set))) }, contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(stringResource(R.string.angles_watch), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp))
                    }
                    Button(onClick = { AngleMaker.another(set.id) }, enabled = !set.busy, contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(stringResource(R.string.angles_another), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
    }

    DockToolsOf {
        // Looked up here: the dock doesn't draw these again for a set that was only handed in
        val now = sets.firstOrNull { it.id == openId } ?: sets.firstOrNull()
        DockTool(Icons.Rounded.AutoAwesome, stringResource(R.string.preview_new)) { starting = true }
        DockTool(Icons.Rounded.GridView, stringResource(R.string.wall_across, across)) { AngleMaker.setAcross(WallMaker.ACROSS[(WallMaker.ACROSS.indexOf(across) + 1) % WallMaker.ACROSS.size]) }
        DockTool(Icons.Rounded.Favorite, stringResource(R.string.angles_keep_all), enabled = now?.pictures?.any { it.ready && !it.kept } == true) {
            now?.let { AngleMaker.keepAll(it.id) }
            AppErrors.notify(context, R.string.angles_kept_all)
        }
        DockTool(Icons.Rounded.Delete, stringResource(R.string.media_viewer_delete)) { removing = true }
    }
    if (removing) ConfirmDialog(
        title = stringResource(R.string.angles_remove),
        text = stringResource(R.string.angles_remove_text),
        confirmLabel = stringResource(R.string.button_delete),
        onConfirm = {
            removing = false
            AngleMaker.remove(set.id)
        },
        onDismiss = { removing = false },
        destructive = true
    )
}

/** What's being done for [set], how much of it is done and how long the rest takes. */
@Composable
private fun AngleClock(set: AngleSet) {
    val reading by produceState<AngleMaker.Reading?>(null, set) {
        while (true) {
            value = AngleMaker.read(set)
            delay(1000)
        }
    }
    val now = reading
    if (now?.waiting == true) return Text(stringResource(R.string.clock_waiting), style = MaterialTheme.typography.bodySmall)
    val done = now?.done ?: 0f
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(if (!set.clip) R.string.angles_filming else if (!set.looked) R.string.angles_looking else R.string.angles_saving), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Text(stringResource(R.string.clock_percent, (done * 100).toInt()), style = MaterialTheme.typography.labelLarge)
    }
    LinearProgressIndicator(progress = { done }, modifier = Modifier.fillMaxWidth())
    Text(timeLeft(now?.left) ?: stringResource(if (set.clip) R.string.clock_nearly else R.string.clock_soon), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** What's to be seen from which angles, before the clip is made. */
@Composable
private fun AngleSheet(viewModel: ReferenceToVideoViewModel, onDismiss: () -> Unit, onCards: () -> Unit) {
    val context = LocalContext.current
    remember { PromptHelper.ensureLoaded(context) }
    val create by viewModel.uiState.collectAsState()
    val idea by PromptHelper.idea.collectAsState()
    val choice by AngleMaker.choice.collectAsState()
    val written = if (create.boardMode) create.createBoard.cards.isNotEmpty() || create.createBoard.own?.on == true else create.positivePrompt.isNotBlank()
    val able = if (idea.on) idea.text.isNotBlank() && !remember(idea, create) { viewModel.ideaIsOld(create) } else create.references.isNotEmpty() || written
    val cards = if (create.boardMode) create.createBoard.cards.map { it.name }.filter { it.isNotBlank() }.joinToString(", ") else ""
    val count = choice.angles.size
    CardSheetFrame(stringResource(R.string.angles_title), onDismiss, footer = {
        if (!able && !idea.on) Button(onClick = onCards, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.preview_cards_first)) }
        else Button(onClick = {
            viewModel.makeAngles(choice, idea.on)
            onDismiss()
        }, enabled = able && count > 0, modifier = Modifier.fillMaxWidth()) { Text(pluralStringResource(R.plurals.angles_make, count, count)) }
    }) {
        Text(stringResource(R.string.angles_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ClipSource(create, viewModel, cards)
        PickAngles(choice)
    }
}

@Composable
private fun ColumnScope.PickAngles(choice: AngleChoice) {
    val count = choice.angles.size
    Row(
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(choice.sound, role = Role.Switch) { AngleMaker.choose(choice.copy(sound = it)) }
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.angles_sound), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.angles_sound_about), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = choice.sound, onCheckedChange = null)
    }
    Text(stringResource(R.string.angles_count), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AngleChoice.COUNTS.forEach { n -> FilterChip(selected = count == n, onClick = { AngleMaker.choose(choice.copy(angles = Angle.entries.take(n))) }, label = { Text("$n") }) }
    }
    Text(stringResource(R.string.angles_which), style = MaterialTheme.typography.titleSmall)
    Text(stringResource(R.string.angles_most, AngleChoice.MOST), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    AngleGroup.entries.forEach { group ->
        Text(stringResource(groupName(group)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Angle.entries.filter { it.group == group }.forEach { angle ->
                val on = angle in choice.angles
                FilterChip(selected = on, enabled = on || !choice.full, onClick = { AngleMaker.choose(choice.toggled(angle)) }, label = { Text(stringResource(angleName(angle))) })
            }
        }
    }
    Text(stringResource(R.string.angles_each), style = MaterialTheme.typography.titleSmall)
    Text(stringResource(R.string.angles_each_about), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AngleChoice.SECONDS.forEach { s ->
            FilterChip(
                selected = choice.each == s, enabled = AngleChoice.fits(s, count), onClick = { AngleMaker.choose(choice.copy(seconds = s)) },
                label = { Text(stringResource(R.string.angles_seconds, BigDecimal(s).stripTrailingZeros().toPlainString())) }
            )
        }
    }
    if (count > 0) Text(stringResource(R.string.angles_length, (choice.frames / ClipLength.H3_FPS.toDouble()).roundToInt()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The pictures of [set], or the angles there'll be one of each of. */
@Composable
private fun AnglePictures(set: AngleSet, across: Int, modifier: Modifier) {
    val context = LocalContext.current
    val viewer = LocalMediaViewer.current
    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()
    val swiped = remember { booleanArrayOf(false) }
    // All of a clip have the same shape
    var shape by remember(set.id) { mutableFloatStateOf(1f) }
    val gap = if (across > 2) 4.dp else 6.dp

    fun open(picture: AnglePicture) {
        val ready = (AngleMaker.sets.value.firstOrNull { it.id == set.id } ?: set).pictures.filter { it.ready }
        viewer.openGallery(
            ready.map { MediaViewerItem(it.id, it.file.orEmpty(), it.folder, it.type, isVideo = false) },
            ready.indexOfFirst { it.id == picture.id }.coerceAtLeast(0),
            // The Undo of the last deletion would be offered in the Gallery, which isn't what's under the viewer
            onClosed = { GalleryRepository.getInstance().commitPendingDeletion() },
            onPage = { item ->
                val at = set.pictures.indexOfFirst { it.id == item.promptId }
                if (at >= 0 && grid.layoutInfo.visibleItemsInfo.none { it.index == at }) scope.launch { grid.scrollToItem(at) }
            }
        )
    }

    // The first few are at the bottom, by the thumb
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(across),
            state = grid,
            contentPadding = PaddingValues(gap),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier.fillMaxWidth().noteSwipes(swiped)
        ) {
            if (!set.looked) items(set.choice.angles, key = { it.name }) { angle -> AngleTile(angle, null, shape, busy = set.error == null, small = across > 2, onShape = {}, onTap = {}, onHold = {}) }
            else items(set.pictures, key = { it.id }) { picture ->
                AngleTile(picture.angle, picture, shape, busy = !picture.ready && set.error == null, small = across > 2, onShape = { shape = it }, onTap = { if (!swiped[0] && picture.ready) open(picture) }, onHold = {
                    if (picture.ready) AppErrors.notify(context, if (AngleMaker.keep(picture.id)) R.string.wall_kept else R.string.wall_unkept)
                })
            }
        }
    }
}

/** One angle; its [picture] is shown as it is in the clip, which is all this size needs. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AngleTile(angle: Angle, picture: AnglePicture?, shape: Float, busy: Boolean, small: Boolean, onShape: (Float) -> Unit, onTap: () -> Unit, onHold: () -> Unit) {
    val image by produceState<ImageBitmap?>(null, picture?.id) {
        if (picture != null) value = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(AngleMaker.shown(picture).path) }.getOrNull() }?.asImageBitmap()
    }
    val own = image?.let { it.width.toFloat() / it.height }
    LaunchedEffect(own) { own?.let(onShape) }
    val name = stringResource(angleName(angle))
    val says = name + ", " + stringResource(if (picture?.ready != true) R.string.wall_coming else if (picture.kept) R.string.wall_one_kept else R.string.wall_one)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio((own ?: shape).coerceIn(0.4f, 2.5f))
            .mediaOrigin(if (picture?.ready == true) mediaOriginKey(picture.id, picture.file.orEmpty()) else null, corner = 12.dp, still = image?.asAndroidBitmap())
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .semantics { contentDescription = says }
            .then(if (picture == null) Modifier else Modifier.combinedClickable(onClick = onTap, onLongClick = onHold))
    ) {
        image?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        if (busy) CircularProgressIndicator(
            color = if (image != null) Color.White else MaterialTheme.colorScheme.primary, strokeWidth = 2.dp,
            modifier = if (image == null) Modifier.size(20.dp)
            else Modifier.align(Alignment.TopEnd).padding(6.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(5.dp).size(16.dp)
        )
        if (picture?.kept == true) Icon(
            Icons.Rounded.Favorite, contentDescription = null, tint = Color.White,
            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(5.dp).size(16.dp)
        )
        Text(
            name, style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

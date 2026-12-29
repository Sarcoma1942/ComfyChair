package sh.hnet.comfychair.ui.components.cards

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Scene
import sh.hnet.comfychair.model.Storyboard
import sh.hnet.comfychair.ui.components.generation.rememberClipFrame
import sh.hnet.comfychair.util.FilmClock
import sh.hnet.comfychair.util.FilmMaker

private val TileWidth = 92.dp
private val LinkWidth = 26.dp
private val TileHeight = 64.dp

/** What can be done with the scenes of a storyboard. */
class SceneActions(
    val onOpen: (Scene) -> Unit,
    val onPlay: (Scene) -> Unit,
    val onAdd: () -> Unit,
    val onMove: (Scene, Int) -> Unit,
    val onTakes: (Scene) -> Unit,
    val onRemove: (Scene) -> Unit
)

/**
 * The scenes in their order, as tiles: tapped to open, held and slid to move, held and let go for a menu. Between two of
 * them a sign tells whether the second carries on from the first or is a new shot.
 *
 * @param before For the next scenes of a film: the clip they follow, played when it's tapped
 * @param numbered How many clips there are before the first scene here
 * @param flagged The takes that seem to have gone wrong
 */
@Composable
fun SceneStrip(board: Storyboard, openId: String?, actions: SceneActions, modifier: Modifier = Modifier, before: File? = null, numbered: Int = 0, flagged: Set<String> = emptySet()) {
    val scroll = rememberScrollState()
    // A scene added at the end comes into view
    LaunchedEffect(board.id, board.scenes.size) { scroll.animateScrollTo(if (openId == board.scenes.last().id) scroll.maxValue else scroll.value) }
    val stale = remember(board) { board.toMake().toSet() }
    val clock = rememberFilmClock(listOf(board))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 16.dp)
    ) {
        board.scenes.forEachIndexed { i, scene ->
            key(scene.id) {
                if (i > 0) {
                    val carriesOn = board.carriesOn(i)
                    Box(Modifier.width(LinkWidth), contentAlignment = Alignment.Center) {
                        Icon(
                            if (carriesOn) Icons.Rounded.Link else Icons.Rounded.ContentCut,
                            contentDescription = stringResource(if (carriesOn) R.string.story_carries_on else R.string.story_new_shot, i + numbered),
                            tint = if (carriesOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (i < board.firstNew) FilmClipTile(before, i + numbered + 1) { actions.onPlay(scene) }
                else SceneTile(i, i + numbered + 1, board.firstNew, scene, board.scenes.size, open = scene.id == openId, fresh = i !in stale, actions, inFilm = board.film != null, flagged = scene.take?.id in flagged, clock = clock)
            }
        }
        val label = stringResource(R.string.story_add_scene)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .padding(start = 10.dp)
                .height(TileHeight)
                .widthIn(min = 56.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .clickable(role = Role.Button, onClick = actions.onAdd)
                .padding(horizontal = 14.dp)
        ) {
            Icon(Icons.Rounded.Add, contentDescription = label, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            // Said in words until there are a few
            if (board.scenes.size < 3) Text(
                label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
}

/** The clip of a film that its next scene follows: there to watch, not to change. */
@Composable
private fun FilmClipTile(clip: File?, number: Int, onPlay: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val frame = rememberClipFrame(clip)
    val title = stringResource(R.string.films_play_clip, number)
    Box(
        Modifier.size(TileWidth, TileHeight).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .semantics { contentDescription = title }
            .clickable(enabled = clip != null, onClick = onPlay)
    ) {
        if (frame != null) Image(frame, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Icon(
            Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White,
            modifier = Modifier.align(Alignment.Center).size(28.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
        )
        TileNumber(number)
    }
}

@Composable
private fun TileNumber(number: Int) = Text(
    "$number",
    style = MaterialTheme.typography.labelMedium,
    color = MaterialTheme.colorScheme.onPrimaryContainer,
    modifier = Modifier.padding(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 7.dp, vertical = 1.dp)
)

@Composable
private fun SceneTile(index: Int, number: Int, first: Int, scene: Scene, count: Int, open: Boolean, fresh: Boolean, actions: SceneActions, inFilm: Boolean, flagged: Boolean, clock: FilmClock.Reading?) {
    val haptics = LocalHapticFeedback.current
    val step = with(LocalDensity.current) { (TileWidth + LinkWidth).toPx() }
    var slid by remember { mutableFloatStateOf(0f) }
    var held by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val place by rememberUpdatedState(index)
    val move by rememberUpdatedState<(Int) -> Unit> { actions.onMove(scene, it) }
    val shape = RoundedCornerShape(14.dp)
    val take = scene.take
    val frame = rememberClipFrame(take?.let(FilmMaker::clip))
    val title = stringResource(R.string.story_scene, number)
    Box(
        Modifier
            .zIndex(if (held) 1f else 0f)
            .offset { IntOffset(slid.roundToInt(), 0) }
            .size(TileWidth, TileHeight)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .border(if (open || held) 3.dp else 1.dp, if (open || held) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape)
            .semantics { contentDescription = title }
            .clickable { if (open && take != null) actions.onPlay(scene) else actions.onOpen(scene) }
            .pointerInput(scene.id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        held = true
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        slid += amount.x
                    },
                    onDragEnd = {
                        val by = (slid / step).roundToInt()
                        if (abs(slid) < viewConfiguration.touchSlop) menu = true else if (by != 0) move(place + by)
                        slid = 0f
                        held = false
                    },
                    onDragCancel = {
                        slid = 0f
                        held = false
                    }
                )
            }
    ) {
        if (frame != null) {
            // Out of date once its cards have changed
            Image(frame, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().alpha(if (fresh) 1f else 0.35f))
            if (open) Icon(
                Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.films_play_clip, number), tint = Color.White,
                modifier = Modifier.align(Alignment.Center).size(28.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
            )
        } else {
            // What happens in it
            val action = scene.board.cards.firstOrNull { it.section == "Actions" }?.name
            Text(
                action ?: stringResource(if (scene.isEmpty) R.string.story_empty else R.string.story_no_action),
                style = MaterialTheme.typography.labelSmall,
                color = if (action != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }
        TileNumber(number)
        if (scene.making != null || scene.tries.isNotEmpty()) ClipRing(
            now = clock?.clip != null && (scene.making?.id == clock.clip || scene.tries.any { it.take.id == clock.clip }), done = clock?.done,
            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
        ) else Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(18.dp)) {
            when {
                scene.error != null -> Icon(Icons.Rounded.ErrorOutline, contentDescription = stringResource(R.string.story_failed), tint = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxSize())
                flagged && fresh -> Icon(
                    Icons.Rounded.WarningAmber, contentDescription = stringResource(R.string.check_look), tint = Color.Black,
                    modifier = Modifier.fillMaxSize().clip(CircleShape).background(CheckAmber).padding(2.dp)
                )
                take != null && fresh -> Icon(
                    Icons.Rounded.Check, contentDescription = stringResource(R.string.story_made), tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.fillMaxSize().clip(CircleShape).background(MaterialTheme.colorScheme.primary).padding(2.dp)
                )
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            @Composable
            fun choice(label: Int, onClick: () -> Unit) = DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = {
                menu = false
                onClick()
            })
            if (take != null) choice(R.string.story_play) { actions.onPlay(scene) }
            // A film gets each clip as it's made: another is made from the film
            if (!scene.isEmpty && !inFilm) choice(R.string.story_takes) { actions.onTakes(scene) }
            if (index > first) choice(R.string.films_move_up) { actions.onMove(scene, index - 1) }
            if (index < count - 1) choice(R.string.films_move_down) { actions.onMove(scene, index + 1) }
            choice(R.string.story_remove_scene) { actions.onRemove(scene) }
        }
    }
}

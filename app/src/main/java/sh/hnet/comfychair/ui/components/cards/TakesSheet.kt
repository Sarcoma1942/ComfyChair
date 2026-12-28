package sh.hnet.comfychair.ui.components.cards

import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import java.io.File
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Storyboard
import sh.hnet.comfychair.ui.components.generation.rememberClipFrame
import sh.hnet.comfychair.util.FilmMaker

/**
 * The takes of a scene side by side, all playing: one is chosen for the film, and more can be made.
 *
 * @param onMake Makes so many more takes
 */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TakesSheet(board: Storyboard, sceneId: String, enabled: Boolean, onMake: (Int) -> Unit, onDismiss: () -> Unit) {
    val index = board.scenes.indexOfFirst { it.id == sceneId }
    val scene = board.scenes[index]
    val takes = remember(board, index) { board.choices(index) }
    // One at a time can be heard
    var heard by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.story_takes_title, index + 1), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(if (takes.size + scene.tries.size > 1) R.string.story_takes_hint else R.string.story_takes_intro),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (takes.isNotEmpty() || scene.tries.isNotEmpty()) LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
            ) {
                items(takes, key = { it.id }) { take ->
                    TakeTile(
                        number = takes.indexOf(take) + 1,
                        clip = FilmMaker.clip(take),
                        chosen = take.id == scene.take?.id,
                        heard = take.id == heard,
                        onHear = { heard = if (heard == take.id) null else take.id },
                        onChoose = { FilmMaker.changeBoard(board.id) { it.choose(sceneId, take.id) } }
                    )
                }
                items(scene.tries, key = { it.take.id }) { more ->
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(TileShape).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (more.running) CircularProgressIndicator() else CircularProgressIndicator(progress = { 0.25f })
                            Text(
                                stringResource(if (more.running) R.string.story_take_making else R.string.story_take_waiting),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            scene.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 3) }
            if (takes.size > 1 && index < board.scenes.lastIndex && board.carriesOn(index + 1) && board.scenes[index + 1].take != null) Text(
                stringResource(R.string.story_takes_next, index + 2), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            when {
                scene.making != null -> Text(stringResource(R.string.story_takes_wait), style = MaterialTheme.typography.bodyMedium)
                !board.canTry(index) -> Text(stringResource(R.string.story_takes_first), style = MaterialTheme.typography.bodyMedium)
                else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.story_takes_more), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    listOf(1, 2, 4).forEach { count -> FilledTonalButton(onClick = { onMake(count) }, enabled = enabled) { Text("+$count") } }
                }
            }
        }
    }
}

private val TileShape = RoundedCornerShape(16.dp)

@Composable
private fun TakeTile(number: Int, clip: File, chosen: Boolean, heard: Boolean, onHear: () -> Unit, onChoose: () -> Unit) {
    val frame = rememberClipFrame(clip)
    val title = stringResource(R.string.story_take, number)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp)
                .aspectRatio(frame?.let { it.width / it.height.toFloat() } ?: 1f)
                .clip(TileShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .then(if (chosen) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, TileShape) else Modifier)
                .semantics { contentDescription = title }
                .clickable(onClick = onHear)
        ) {
            if (frame != null) Image(frame, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            LoopingClip(clip, sound = heard, modifier = Modifier.fillMaxSize())
            Icon(
                if (heard) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                contentDescription = null, tint = Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(28.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)).padding(5.dp)
            )
        }
        if (chosen) Row(
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.story_take_chosen), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 6.dp))
        } else FilledTonalButton(onClick = onChoose, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.story_take_use)) }
    }
}

/**
 * [clip] playing over and over, with a player of its own as several play at once. Nothing is drawn until it plays, nor
 * when the phone can't play yet another: what's behind it shows.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun LoopingClip(clip: File, sound: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var failed by remember(clip) { mutableStateOf(false) }
    val player = remember(clip) {
        ExoPlayer.Builder(context.applicationContext).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 0f
            setMediaItem(MediaItem.fromUri(Uri.fromFile(clip)))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                failed = true
            }
        }
        player.addListener(listener)
        onDispose { player.release() }
    }
    LaunchedEffect(player, sound) { player.volume = if (sound) 1f else 0f }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { player.play() }
    if (!failed) PlayerSurface(player = player, surfaceType = SURFACE_TYPE_TEXTURE_VIEW, modifier = modifier)
}

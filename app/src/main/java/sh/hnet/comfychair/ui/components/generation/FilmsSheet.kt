package sh.hnet.comfychair.ui.components.generation

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MovieFilter
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.R
import sh.hnet.comfychair.storage.FilmStorage
import sh.hnet.comfychair.storage.FinishStorage
import sh.hnet.comfychair.ui.components.cards.CheckAmber
import sh.hnet.comfychair.ui.components.cards.CheckedClip
import sh.hnet.comfychair.ui.components.cards.FilmCheckSheet
import sh.hnet.comfychair.ui.components.cards.checkLine
import sh.hnet.comfychair.util.ClipAdder
import sh.hnet.comfychair.util.ClipChecker
import sh.hnet.comfychair.util.FilmJoiner
import sh.hnet.comfychair.util.FilmMaker
import sh.hnet.comfychair.util.AdventureMaker
import sh.hnet.comfychair.util.StoryMaker
import sh.hnet.comfychair.util.VideoFrames

/**
 * The Films sheet: film projects, each an ordered list of generated clips, saved in the app so they can be reopened
 * and added to later, and joined into one video saved to the gallery.
 *
 * @param onScenes Shows the storyboard, where a film's next scene is ready to be put together
 * @param onStory Shows the Story tab, where a story of the list is open; null leaves the stories out
 * @param filmId The film shown first; null: the list of them
 * @param pendingEndMs Only what [pendingClip] has before this is added, and the sheet closes once it is
 * @param pendingClip A video to add: tapping a film (or making a new one) adds it at the end
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilmsSheet(onDismiss: () -> Unit, onScenes: () -> Unit, onStory: (() -> Unit)? = null, filmId: String? = null, pendingClip: ByteArray? = null, pendingEndMs: Long? = null) {
    val context = LocalContext.current
    val storage = remember { FilmStorage(context) }
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var version by remember { mutableIntStateOf(0) }
    var openId by remember { mutableStateOf(filmId) }
    var naming by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf(false) }
    // Added once: after that the sheet is an ordinary Films sheet
    var clipToAdd by remember { mutableStateOf(pendingClip) }

    // Read again as each clip chosen inside a film arrives
    val waiting by ClipAdder.waiting.collectAsState()
    val done by ClipAdder.done.collectAsState()
    val changes by FilmStorage.changes.collectAsState()
    val films by produceState(emptyList<FilmStorage.Film>(), version, waiting, done, changes) {
        value = withContext(Dispatchers.IO) { storage.films() }
    }

    // What was made of stories is watched here too, and changed where it was made
    remember { if (onStory != null) { StoryMaker.ensureLoaded(context); AdventureMaker.ensureLoaded(context) } }
    val stories by StoryMaker.stories.collectAsState()
    val boards by FilmMaker.boards.collectAsState()
    val joining by FilmJoiner.current.collectAsState()
    val told by produceState(emptyList<StoryMaker.Made>(), stories, boards, joining) {
        if (onStory != null) value = withContext(Dispatchers.IO) { AdventureMaker.made() + StoryMaker.made() }
    }

    fun addPendingTo(id: String) {
        val bytes = clipToAdd ?: return
        clipToAdd = null
        scope.launch {
            val ok = withContext(Dispatchers.IO) { if (pendingEndMs != null) storage.addStart(id, bytes, pendingEndMs) else storage.addClip(id, bytes) }
            val said = if (!ok) R.string.films_clip_failed else if (pendingEndMs != null) R.string.films_start_added else R.string.films_clip_added
            Toast.makeText(context, said, if (pendingEndMs != null) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
            version++
            if (pendingEndMs != null) onDismiss()
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        val open = openId?.let { id -> films.firstOrNull { it.id == id } }
        if (open != null) {
            FilmEditor(
                film = open,
                storage = storage,
                waiting = waiting[open.id] ?: 0,
                onScene = { after, again ->
                    if (!opening) {
                        opening = true
                        scope.launch {
                            FilmMaker.openFilm(open.id, after, again)
                            onDismiss()
                            onScenes()
                        }
                    }
                },
                onChanged = { version++ },
                onBack = { openId = null },
                onDeleted = {
                    openId = null
                    version++
                }
            )
        } else {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(if (clipToAdd == null) R.string.films_title else if (pendingEndMs != null) R.string.films_add_start_title else R.string.films_add_to_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(onClick = { naming = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.films_new), modifier = Modifier.padding(start = 6.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (films.isEmpty() && told.isEmpty()) {
                    Text(
                        stringResource(R.string.films_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 480.dp)) {
                        if (told.isNotEmpty()) {
                            item(key = "stories") { ListHeading(stringResource(R.string.films_from_stories)) }
                            items(told, key = { "story_" + it.story.id }) { made ->
                                StoryRow(made, onWatch = { playFile(context, it) }, onOpen = {
                                    if (!AdventureMaker.show(made.story.id)) {
                                        AdventureMaker.show("")
                                        StoryMaker.show(made.story.id)
                                    }
                                    onDismiss()
                                    onStory?.invoke()
                                })
                            }
                            if (films.isNotEmpty()) item(key = "films") { ListHeading(stringResource(R.string.films_yours)) }
                        }
                        items(films, key = { it.id }) { film ->
                            FilmRow(film, storage) {
                                addPendingTo(film.id)
                                if (pendingEndMs == null) openId = film.id
                            }
                        }
                    }
                }
            }
        }
    }

    if (naming) {
        TextDialog(
            title = stringResource(R.string.films_name_title),
            initial = "",
            onDismiss = { naming = false },
            onConfirm = { name ->
                naming = false
                scope.launch {
                    val film = withContext(Dispatchers.IO) { storage.create(name) }
                    version++
                    addPendingTo(film.id)
                    if (pendingEndMs == null) openId = film.id
                }
            }
        )
    }
}

@Composable
private fun ListHeading(text: String) =
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp))

/** The film of a story: a tap plays it, or shows the story while it isn't finished; the pencil always shows the story. */
@Composable
private fun StoryRow(made: StoryMaker.Made, onWatch: (File) -> Unit, onOpen: () -> Unit) {
    val cover = rememberClipFrame(made.cover)
    val film = made.film
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { if (film != null) onWatch(film) else onOpen() }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            ClipThumb(cover)
            if (film != null) Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.films_watch), modifier = Modifier.align(Alignment.Center))
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(made.story.title.ifBlank { stringResource(R.string.tale_untitled) }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (film != null) pluralStringResource(R.plurals.films_clip_count, made.of, made.of)
                else if (made.clips == made.of) stringResource(R.string.films_story_to_join)
                else stringResource(R.string.films_story_so_far, made.clips, made.of),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (film != null) IconButton(onClick = onOpen) { Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.films_open_story)) }
    }
}

@Composable
private fun FilmRow(film: FilmStorage.Film, storage: FilmStorage, onClick: () -> Unit) {
    val cover = rememberClipFrame(film.clips.firstOrNull()?.let { storage.clipFile(film, it) })
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ClipThumb(cover)
        Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(film.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                pluralStringResource(R.plurals.films_clip_count, film.clips.size, film.clips.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FilmEditor(
    film: FilmStorage.Film,
    storage: FilmStorage,
    // Clips chosen for it that are still being fetched
    waiting: Int,
    // The scene after a clip (null: after the last) is to be made, or that clip once more
    onScene: (after: String?, again: String?) -> Unit,
    onChanged: () -> Unit,
    onBack: () -> Unit,
    onDeleted: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var joined by remember { mutableStateOf<File?>(null) }
    var picking by remember { mutableStateOf(false) }
    var finishing by remember { mutableStateOf(false) }
    val phonePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        ClipAdder.addFromPhone(context, film.id, uris)
    }
    if (picking) ClipPickerSheet(
        onDismiss = { picking = false },
        onPhone = { phonePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
        onAdd = { ClipAdder.addFromGallery(context, film.id, it) }
    )

    remember { ClipChecker.ensureLoaded(context) }
    val checks by ClipChecker.checks.collectAsState()
    var checking by remember { mutableStateOf(false) }
    if (checking) FilmCheckSheet(
        film.clips.mapIndexed { i, clip ->
            val file = storage.clipFile(film, clip)
            CheckedClip(ClipChecker.Clip(clip.substringBeforeLast('.'), file) { ClipChecker.boardOf(film, clip, file) }, stringResource(R.string.films_clip_label, i + 1), again = clip in film.scenes)
        },
        onDismiss = { checking = false },
        onOne = { key ->
            checking = false
            film.clips.firstOrNull { it.substringBeforeLast('.') == key }?.let { onScene(null, it) }
        }
    )

    fun change(block: () -> Unit) {
        scope.launch {
            withContext(Dispatchers.IO) { block() }
            onChanged()
        }
    }

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.people_back))
            }
            Text(
                film.name,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { renaming = true }) {
                Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.people_rename))
            }
            IconButton(onClick = { confirmDelete = true }) {
                Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.people_delete))
            }
        }
        Text(
            stringResource(R.string.films_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp)
        )
        // Gives way when the screen is short, so the buttons stay in sight
        LazyColumn(modifier = Modifier.weight(1f, fill = false).heightIn(max = 380.dp)) {
            itemsIndexed(film.clips, key = { _, clip -> clip }) { index, clip ->
                val file = storage.clipFile(film, clip)
                val frame = rememberClipFrame(file)
                val end = film.ends[clip]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        // A tap plays it, holding it carries on from its end in a new clip
                        .combinedClickable(
                            onLongClickLabel = stringResource(R.string.films_carry_on),
                            onLongClick = { onScene(clip, null) },
                            onClick = {
                                if (end == null) playFile(context, file)
                                else scope.launch {
                                    // A cut clip is watched as it is in the film
                                    val cut = File(File(context.cacheDir, "films_export").apply { mkdirs() }, "clip.mp4")
                                    playFile(context, if (FilmJoiner.cut(context, file, end, cut)) cut else file)
                                }
                            }
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        ClipThumb(frame)
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(R.string.films_play_clip, index + 1),
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(stringResource(R.string.films_clip_label, index + 1), style = MaterialTheme.typography.bodyLarge)
                        if (checks[clip.substringBeforeLast('.')]?.flagged == true) Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { checking = true }.padding(vertical = 6.dp)
                        ) {
                            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = CheckAmber, modifier = Modifier.size(16.dp))
                            Text(stringResource(R.string.check_look), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 4.dp))
                        }
                        if (end != null) {
                            // Its file is still whole
                            Text(
                                stringResource(R.string.films_cut_undo, end / 1000f),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { change { storage.uncut(film.id, clip) } }
                                    .padding(vertical = 6.dp)
                            )
                        }
                        if (clip in film.scenes) Text(
                            stringResource(R.string.films_make_again),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onScene(null, clip) }.padding(vertical = 6.dp)
                        )
                    }
                    IconButton(onClick = { change { storage.moveClip(film.id, clip, -1) } }, enabled = index > 0) {
                        Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = stringResource(R.string.films_move_up))
                    }
                    IconButton(onClick = { change { storage.moveClip(film.id, clip, 1) } }, enabled = index < film.clips.lastIndex) {
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = stringResource(R.string.films_move_down))
                    }
                    IconButton(onClick = { change { storage.removeClip(film.id, clip) } }) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.films_remove_clip))
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        val boards by FilmMaker.boards.collectAsState()
        if (boards.any { it.film?.id == film.id && it.making }) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(
                stringResource(R.string.films_scene_making),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }
        Button(onClick = { onScene(null, null) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                stringResource(if (film.clips.isEmpty()) R.string.films_first_scene else R.string.story_add_scene),
                modifier = Modifier.padding(start = 6.dp)
            )
        }
        FilledTonalButton(onClick = { picking = true }, enabled = waiting == 0, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                stringResource(if (waiting > 0) R.string.films_adding else R.string.films_add_clips),
                modifier = Modifier.padding(start = 6.dp)
            )
        }
        if (film.clips.isNotEmpty()) FilledTonalButton(onClick = { checking = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                checkLine(film.clips.mapNotNull { checks[it.substringBeforeLast('.')] }) ?: stringResource(R.string.check_title),
                modifier = Modifier.padding(start = 6.dp)
            )
        }
        val job by FilmJoiner.current.collectAsState()
        val joining = job != null
        val thisFilm = job?.filmId == film.id
        FilledTonalButton(onClick = { finishing = true }, enabled = film.clips.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.MovieFilter, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.finish_title), modifier = Modifier.padding(start = 6.dp))
        }
        FilledTonalButton(
            onClick = {
                val output = File(File(context.cacheDir, "films_export").apply { mkdirs() }, "film.mp4")
                joined = null
                scope.launch { FilmMaker.joinFilm(film, output) { ok -> if (ok) joined = output } }
            },
            enabled = !joining && waiting == 0 && film.clips.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                when {
                    thisFilm && (job?.progress ?: -1f) >= 0f ->
                        stringResource(R.string.films_joining_percent, ((job?.progress ?: 0f) * 100).toInt())
                    joining -> stringResource(R.string.films_joining)
                    else -> stringResource(R.string.films_join)
                },
                modifier = Modifier.padding(start = 6.dp)
            )
        }
        if (thisFilm) {
            val progress = job?.progress ?: -1f
            if (progress >= 0f) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
            Text(
                stringResource(R.string.films_join_background),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        joined?.let { file ->
            TextButton(onClick = { playFile(context, file) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.films_watch), modifier = Modifier.padding(start = 6.dp))
            }
        }
    }

    if (finishing) FinishSheet(
        id = film.id, name = film.name, cast = { FilmMaker.castOf(film) }, stories = { listOf("" to FilmMaker.narrated(film)) },
        onSave = {
            FinishStorage(context).save(film.id, it)
            // It has to be joined again
            joined = null
        },
        onDismiss = { finishing = false }
    )
    if (renaming) {
        TextDialog(
            title = stringResource(R.string.films_name_title),
            initial = film.name,
            onDismiss = { renaming = false },
            onConfirm = { name ->
                renaming = false
                change { storage.rename(film.id, name) }
            }
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.people_delete_title, film.name)) },
            text = { Text(stringResource(R.string.films_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            storage.delete(film.id)
                            FilmMaker.forgetFilm(film.id)
                        }
                        onDeleted()
                    }
                }) { Text(stringResource(R.string.people_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(android.R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun ClipThumb(frame: ImageBitmap?) {
    Box(
        modifier = Modifier
            .size(width = 80.dp, height = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        if (frame != null) {
            Image(frame, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Rounded.Movie, contentDescription = null)
        }
    }
}

@Composable
internal fun TextDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } }
    )
}

/** A clip's first frame, small, off the main thread. */
@Composable
internal fun rememberClipFrame(file: File?): ImageBitmap? {
    val context = LocalContext.current
    val frame by produceState<ImageBitmap?>(null, file) {
        value = if (file == null) null else withContext(Dispatchers.IO) {
            runCatching { VideoFrames.firstFrame(context, Uri.fromFile(file), 240)?.asImageBitmap() }.getOrNull()
        }
    }
    return frame
}

/** Open a video file of the app in the device's video player. */
private fun playFile(context: Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Exception) {
        Toast.makeText(context, R.string.films_no_player, Toast.LENGTH_SHORT).show()
    }
}

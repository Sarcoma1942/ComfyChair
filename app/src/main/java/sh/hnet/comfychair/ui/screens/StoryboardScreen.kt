package sh.hnet.comfychair.ui.screens

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Scene
import sh.hnet.comfychair.model.SceneLink
import sh.hnet.comfychair.model.Storyboard
import sh.hnet.comfychair.navigation.MainRoute
import sh.hnet.comfychair.ui.components.LocalMediaViewer
import sh.hnet.comfychair.ui.components.cards.BoardPanel
import sh.hnet.comfychair.ui.components.cards.SceneActions
import sh.hnet.comfychair.ui.components.cards.SceneStrip
import sh.hnet.comfychair.ui.components.cards.StorySheet
import sh.hnet.comfychair.ui.components.cards.TakesSheet
import sh.hnet.comfychair.ui.components.cards.rememberMediaActions
import sh.hnet.comfychair.ui.components.cards.typingOwnPrompt
import sh.hnet.comfychair.ui.components.config.toBottomSheetConfig
import sh.hnet.comfychair.ui.components.dialogs.ConfirmDialog
import sh.hnet.comfychair.ui.components.generation.GenerationOptionsSheet
import sh.hnet.comfychair.ui.components.generation.GenerationPreviewArea
import sh.hnet.comfychair.ui.components.generation.GenerationTopBar
import sh.hnet.comfychair.ui.components.generation.ShowMessages
import sh.hnet.comfychair.ui.components.generation.TextDialog
import sh.hnet.comfychair.util.FilmJoiner
import sh.hnet.comfychair.util.FilmMaker
import sh.hnet.comfychair.util.TextWriter
import sh.hnet.comfychair.util.WritingJob
import sh.hnet.comfychair.viewmodel.GenerationViewModel
import sh.hnet.comfychair.viewmodel.StoryboardViewModel

/**
 * The storyboard: scenes in a row, each with its own cards, made into one film. A scene carries on from the last moment
 * of the one before it, unless it's a new shot.
 */
@Composable
fun StoryboardScreen(generationViewModel: GenerationViewModel, viewModel: StoryboardViewModel) {
    val context = LocalContext.current
    remember { FilmMaker.ensureLoaded(context) }
    LaunchedEffect(Unit) {
        viewModel.restoreSaved(context)
        generationViewModel.getClient()?.let { viewModel.initialize(context, it) }
        viewModel.refreshSettings()
    }
    ShowMessages(viewModel)

    val state by viewModel.uiState.collectAsState()
    val boards by FilmMaker.boards.collectAsState()
    val openId by FilmMaker.openId.collectAsState()
    val board = boards.firstOrNull { it.id == openId } ?: boards.first()
    val index = board.scenes.indexOfFirst { it.id == state.sceneId }
    val scene = board.scenes.getOrNull(index)
    val mediaViewer = LocalMediaViewer.current
    val media = rememberMediaActions(viewModel)
    var optionsOpen by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Scene?>(null) }
    var takesOf by remember { mutableStateOf<String?>(null) }
    var telling by remember { mutableStateOf(false) }
    val writing by TextWriter.jobs.collectAsState()
    val story = writing.firstOrNull { it.key == StoryboardViewModel.STORY_KEY }
    LaunchedEffect(story) { if (story?.answer != null) viewModel.useStory() }

    val actions = remember(viewModel) {
        SceneActions(
            onOpen = { viewModel.openScene(it.id) },
            onPlay = { played -> played.take?.let { mediaViewer.openVideo(Uri.fromFile(FilmMaker.clip(it))) } },
            onAdd = viewModel::addScene,
            onMove = { moved, to -> FilmMaker.changeBoard(FilmMaker.open().id) { it.move(moved.id, to) } },
            onTakes = { takesOf = it.id },
            onRemove = { removing = it }
        )
    }

    // While a scene's prompt is typed over the keyboard, it gets the room
    val typing = typingOwnPrompt(state)
    Column(Modifier.fillMaxSize()) {
        GenerationTopBar(
            screen = MainRoute.Storyboard,
            ownerId = StoryboardViewModel.OWNER_ID,
            generationViewModel = generationViewModel,
            title = { StoryboardMenu(board, boards, viewModel, onStory = { telling = true }) }
        )
        if (!typing) {
            SceneStrip(board, state.sceneId, actions)
            if (scene != null) SceneRow(board, index, scene, onTakes = { takesOf = scene.id }, onStory = { telling = true }.takeIf { story?.running != true })
            if (story != null) StoryRow(story)
        }
        GenerationPreviewArea {
            Box(Modifier.fillMaxSize().heightIn(min = 150.dp).background(MaterialTheme.colorScheme.surfaceContainer)) {
                if (scene != null) BoardPanel(state = state, viewModel = viewModel, still = false, media = media, edit = null, onSets = null)
            }
        }
        if (!typing) FilmRow(board, enabled = state.modelsLoaded, viewModel, onOptions = { optionsOpen = true })
    }

    GenerationOptionsSheet(
        visible = optionsOpen,
        onDismiss = { optionsOpen = false },
        viewModel = viewModel,
        state = state
    ) { callbacks ->
        // Each scene has a length of its own
        state.toBottomSheetConfig(callbacks).let { it.copy(parameters = it.parameters.copy(length = null)) }
    }
    takesOf?.let { id ->
        if (board.scenes.none { it.id == id }) takesOf = null
        else TakesSheet(board, id, enabled = state.modelsLoaded, onMake = { viewModel.makeTakes(id, it) }, onDismiss = { takesOf = null })
    }
    if (telling) StorySheet(
        initial = viewModel.story,
        people = state.people.map { it.name }.filter { it.isNotBlank() },
        onTell = { text, scenes ->
            telling = false
            viewModel.tellStory(text, scenes)
        },
        onDismiss = { text ->
            telling = false
            viewModel.story = text
        }
    )
    removing?.let { gone ->
        ConfirmDialog(
            title = stringResource(R.string.story_remove_scene),
            text = stringResource(R.string.story_remove_scene_text),
            confirmLabel = stringResource(R.string.people_delete),
            onConfirm = {
                removing = null
                viewModel.removeScene(gone.id)
            },
            onDismiss = { removing = null },
            destructive = true
        )
    }
}

/** The storyboard's name, with the others and what can be done with this one behind it. */
@Composable
private fun StoryboardMenu(board: Storyboard, boards: List<Storyboard>, viewModel: StoryboardViewModel, onStory: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { open = true }.padding(vertical = 8.dp, horizontal = 4.dp)
        ) {
            Text(board.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = stringResource(R.string.story_boards))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            fun then(action: () -> Unit): () -> Unit = {
                open = false
                action()
            }
            boards.filter { it.id != board.id }.forEach { other ->
                DropdownMenuItem(text = { Text(other.name) }, leadingIcon = { Icon(Icons.Rounded.Movie, contentDescription = null) }, onClick = then { viewModel.openStoryboard(other.id) })
            }
            DropdownMenuItem(text = { Text(stringResource(R.string.story_new)) }, leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) }, onClick = then(viewModel::newStoryboard))
            DropdownMenuItem(text = { Text(stringResource(R.string.story_tell)) }, leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) }, onClick = then(onStory))
            HorizontalDivider()
            DropdownMenuItem(text = { Text(stringResource(R.string.people_rename)) }, onClick = then { renaming = true })
            if (!board.making && !board.trying && board.takes.isNotEmpty()) {
                DropdownMenuItem(text = { Text(stringResource(R.string.story_all_again)) }, onClick = then { viewModel.makeAgain(board.scenes.map { it.id }) })
            }
            DropdownMenuItem(text = { Text(stringResource(R.string.story_delete)) }, onClick = then { removing = true })
        }
    }
    if (renaming) TextDialog(stringResource(R.string.story_boards), board.name, onDismiss = { renaming = false }) { name ->
        renaming = false
        FilmMaker.changeBoard(board.id) { it.copy(name = name.trim()) }
    }
    if (removing) ConfirmDialog(
        title = stringResource(R.string.people_delete_title, board.name),
        text = stringResource(R.string.story_delete_text),
        confirmLabel = stringResource(R.string.people_delete),
        onConfirm = {
            removing = false
            viewModel.removeStoryboard()
        },
        onDismiss = { removing = false },
        destructive = true
    )
}

/** How long the open scene is, how it follows the one before, and why it couldn't be made. */
@Composable
private fun SceneRow(board: Storyboard, index: Int, scene: Scene, onTakes: () -> Unit, onStory: (() -> Unit)?) {
    var choosing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)
        ) {
            Box {
                AssistChip(
                    onClick = { choosing = true },
                    label = { Text(stringResource(R.string.story_seconds, scene.seconds)) },
                    leadingIcon = { Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
                DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                    Scene.SECONDS.forEach { seconds ->
                        DropdownMenuItem(text = { Text(stringResource(R.string.story_seconds, seconds)) }, onClick = {
                            choosing = false
                            FilmMaker.changeScene(scene.id) { it.copy(seconds = seconds) }
                        })
                    }
                }
            }
            if (!scene.isEmpty && (scene.take != null || board.scenes.size > 1 || scene.tries.isNotEmpty())) {
                val count = board.choices(index).size
                AssistChip(
                    onClick = onTakes,
                    label = { Text(if (count > 1) pluralStringResource(R.plurals.story_takes_count, count, count) else stringResource(R.string.story_takes)) },
                    leadingIcon = { Icon(Icons.Rounded.VideoLibrary, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
            }
            if (index > 0) {
                val carriesOn = board.carriesOn(index)
                AssistChip(
                    onClick = { FilmMaker.changeScene(scene.id) { it.copy(link = if (carriesOn) SceneLink.NEW_SHOT else SceneLink.CARRY_ON) } },
                    label = { Text(stringResource(if (carriesOn) R.string.story_carries_on else R.string.story_new_shot, index), maxLines = 1) },
                    leadingIcon = { Icon(if (carriesOn) Icons.Rounded.Link else Icons.Rounded.ContentCut, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
            } else if (board.scenes.size == 1 && scene.isEmpty) {
                if (onStory != null) AssistChip(
                    onClick = onStory,
                    label = { Text(stringResource(R.string.story_tell)) },
                    leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
            } else if (board.scenes.size == 1) {
                Text(stringResource(R.string.story_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        scene.error?.let {
            Text(
                it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp)
            )
        }
    }
}

/** A story being laid out as scenes, or why it couldn't be. */
@Composable
private fun StoryRow(job: WritingJob) {
    if (job.answer != null) return
    Row(
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
    ) {
        if (job.running) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(if (job.running) R.string.story_tell_writing else R.string.story_tell_failed), style = MaterialTheme.typography.labelLarge,
                color = if (job.running) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
            )
            job.error?.takeIf { it != stringResource(R.string.details_error) }?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        IconButton(onClick = { TextWriter.cancel(job.id) }) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.story_stop)) }
    }
}

/** The film: to be made, on its way, or there to watch. */
@Composable
private fun FilmRow(board: Storyboard, enabled: Boolean, viewModel: StoryboardViewModel, onOptions: () -> Unit) {
    val mediaViewer = LocalMediaViewer.current
    val joining by FilmJoiner.current.collectAsState()
    val left = remember(board) { board.toMake().size }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 16.dp)
    ) {
        val wide = Modifier.weight(1f).heightIn(min = 56.dp)
        when {
            board.making || board.trying -> {
                val at = board.scenes.indexOfFirst { it.making != null && it.running }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        when {
                            !board.making -> {
                                val scene = board.scenes.indexOfFirst { it.tries.isNotEmpty() }
                                stringResource(R.string.story_status_takes, scene + 1, board.scenes.sumOf { it.tries.size })
                            }
                            at >= 0 -> stringResource(R.string.story_status_making, at + 1, board.scenes.size)
                            board.scenes.any { it.promptId != null } -> stringResource(R.string.story_status_queued)
                            else -> stringResource(R.string.story_status_sending)
                        },
                        style = MaterialTheme.typography.titleSmall
                    )
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(stringResource(R.string.story_leave), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = { FilmMaker.stop(board.id) }) { Text(stringResource(R.string.story_stop)) }
                return@Row
            }
            joining?.filmId == board.id -> {
                val progress = joining?.progress ?: -1f
                Column(wide, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
                    Text(stringResource(R.string.story_status_joining), style = MaterialTheme.typography.titleSmall)
                    if (progress >= 0f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            left > 0 -> Button(onClick = viewModel::makeFilm, enabled = enabled, modifier = wide) {
                Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(
                    if (left == board.scenes.size) stringResource(R.string.story_make) else pluralStringResource(R.plurals.story_make_rest, left, left),
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
            board.joined != board.takes -> Button(onClick = viewModel::makeFilm, enabled = joining == null, modifier = wide) {
                Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.story_join), modifier = Modifier.padding(start = 8.dp))
            }
            else -> Button(onClick = { mediaViewer.openVideo(Uri.fromFile(FilmMaker.film(board))) }, modifier = wide) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.films_watch), modifier = Modifier.padding(start = 8.dp))
            }
        }
        FilledTonalIconButton(onClick = onOptions, shape = RoundedCornerShape(16.dp), modifier = Modifier.size(56.dp)) {
            Icon(ImageVector.vectorResource(R.drawable.ic_tune), contentDescription = stringResource(R.string.button_all_options))
        }
    }
}

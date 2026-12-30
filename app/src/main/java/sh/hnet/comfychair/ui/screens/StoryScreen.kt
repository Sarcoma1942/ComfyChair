package sh.hnet.comfychair.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Theaters
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.ui.components.cards.LoraButton
import sh.hnet.comfychair.model.LoraFor
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Adventure
import sh.hnet.comfychair.model.Card
import sh.hnet.comfychair.model.Chapter
import sh.hnet.comfychair.model.Character
import sh.hnet.comfychair.model.FilmLength
import sh.hnet.comfychair.model.Night
import sh.hnet.comfychair.model.Periods
import sh.hnet.comfychair.model.Finish
import sh.hnet.comfychair.model.Scene
import sh.hnet.comfychair.model.SceneRewrite
import sh.hnet.comfychair.model.SceneTime
import sh.hnet.comfychair.model.Sex
import sh.hnet.comfychair.model.Story
import sh.hnet.comfychair.model.StoryText
import sh.hnet.comfychair.model.StoryWriter
import sh.hnet.comfychair.model.Storyboard
import sh.hnet.comfychair.model.canCut
import sh.hnet.comfychair.model.canJoin
import sh.hnet.comfychair.model.cut
import sh.hnet.comfychair.model.joinNext
import sh.hnet.comfychair.navigation.MainRoute
import sh.hnet.comfychair.storage.CardLibrary
import sh.hnet.comfychair.storage.PeopleStorage
import sh.hnet.comfychair.ui.components.cards.ClipRing
import sh.hnet.comfychair.ui.components.cards.rememberFilmClock
import sh.hnet.comfychair.ui.components.cards.timeLeft
import sh.hnet.comfychair.ui.components.cards.writingFirst
import sh.hnet.comfychair.ui.components.cards.BoardDrag
import sh.hnet.comfychair.ui.components.cards.CardChip
import sh.hnet.comfychair.ui.components.cards.CardSheet
import sh.hnet.comfychair.ui.components.cards.CardSheetFrame
import sh.hnet.comfychair.ui.components.cards.Face
import sh.hnet.comfychair.ui.components.cards.Held
import sh.hnet.comfychair.ui.components.cards.OwnLook
import sh.hnet.comfychair.ui.components.cards.PersonColors
import sh.hnet.comfychair.ui.components.cards.SexSymbol
import sh.hnet.comfychair.ui.components.cards.card
import sh.hnet.comfychair.ui.components.cards.dragSource
import sh.hnet.comfychair.ui.components.cards.dropTarget
import sh.hnet.comfychair.ui.components.cards.forBoard
import sh.hnet.comfychair.ui.components.cards.newCard
import sh.hnet.comfychair.ui.components.dialogs.ConfirmDialog
import sh.hnet.comfychair.ui.components.generation.FinishSheet
import sh.hnet.comfychair.ui.components.generation.PersonSheet
import sh.hnet.comfychair.ui.components.generation.SexChoice
import sh.hnet.comfychair.ui.components.generation.ShowMessages
import sh.hnet.comfychair.ui.components.generation.TextDialog
import sh.hnet.comfychair.ui.components.generation.TonightSheet
import sh.hnet.comfychair.ui.components.generation.timeOf
import sh.hnet.comfychair.ui.components.LocalMediaViewer
import sh.hnet.comfychair.ui.navigation.LocalScreenNavigator
import sh.hnet.comfychair.util.AdventureMaker
import sh.hnet.comfychair.util.AppErrors
import sh.hnet.comfychair.util.FilmJoiner
import sh.hnet.comfychair.util.FilmClock
import sh.hnet.comfychair.util.FilmMaker
import sh.hnet.comfychair.util.StoryMaker
import sh.hnet.comfychair.util.SceneWriter
import sh.hnet.comfychair.util.TextWriter
import sh.hnet.comfychair.util.Tonight
import sh.hnet.comfychair.viewmodel.GenerationViewModel
import sh.hnet.comfychair.viewmodel.StoryboardViewModel
import sh.hnet.comfychair.ui.components.cards.LoraHints
import sh.hnet.comfychair.model.Loras

/** A text longer than this is shown to read, not to type in: a text field gets slow with it */
private const val MOST_TYPED = 8000
private const val MOST_BYTES = 8 * 1024 * 1024
/** A scene's length, for the guess before there are any */
private const val SECONDS_A_SCENE = 6.5f
private const val SAVE_MS = 600L
/** The lengths of a film to tap, in minutes */
private val MINUTES = listOf(1, 2, 3, 5, 10, 15, 20, 30)

private enum class Step(val label: Int) { TEXT(R.string.tale_step_text), PEOPLE(R.string.tale_step_people), SCENES(R.string.tale_step_scenes) }

/** How the questions about a part of the story are getting on. */
private class Asked(val running: Boolean, val error: String?)

/**
 * A story acted out: pasted or opened from a file, read by the server's language model to find who's in it, played by
 * people of the library, and laid out as scenes, a storyboard for each chapter, to look over and film.
 */
@Composable
fun StoryScreen(generationViewModel: GenerationViewModel, storyboards: StoryboardViewModel) {
    val context = LocalContext.current
    remember { StoryMaker.ensureLoaded(context) }
    remember { AdventureMaker.ensureLoaded(context) }
    LaunchedEffect(Unit) {
        // The films are made as the storyboard makes them; what it shows is changed from here
        storyboards.restoreSaved(context)
        generationViewModel.getClient()?.let { storyboards.initialize(context, it) }
        storyboards.refreshSettings()
        storyboards.leaveScene()
    }
    ShowMessages(storyboards)

    val stories by StoryMaker.stories.collectAsState()
    val openId by StoryMaker.openId.collectAsState()
    val story = stories.firstOrNull { it.id == openId } ?: stories.first()
    val jobs by TextWriter.jobs.collectAsState()
    val asking by StoryMaker.asking.collectAsState()
    val version by PeopleStorage.changes.collectAsState()
    val people by produceState(emptyList<PeopleStorage.Person>(), version) {
        value = withContext(Dispatchers.IO) { PeopleStorage(context).people() }
    }
    // An adventure takes the place of the stories while it's open
    val adventures by AdventureMaker.adventures.collectAsState()
    val adventureId by AdventureMaker.openId.collectAsState()
    var beginning by remember { mutableStateOf(StoryDoor.adventure) }
    LaunchedEffect(Unit) { StoryDoor.adventure = false }
    if (beginning) AdventureSheet(people, storyboards, onDismiss = { beginning = false })
    adventures.firstOrNull { it.id == adventureId }?.let { return AdventureScreen(it, adventures, storyboards, onNew = { beginning = true }) }

    fun asked(chapterId: String?): Asked = jobs.filter { it.key.startsWith(StoryMaker.key(story.id, chapterId)) }
        .let { mine -> Asked((story.id in asking && chapterId != StoryMaker.WRITE) || mine.any { it.running }, mine.firstNotNullOfOrNull { it.error }) }

    val laidOut = story.chapters.any { it.begun || it.boardId != null }
    val furthest = if (laidOut) Step.SCENES else if (story.isRead) Step.PEOPLE else Step.TEXT
    var chosen by rememberSaveable(story.id) { mutableStateOf(furthest.name) }
    // On to the people once they've been found
    var wasRead by remember(story.id) { mutableStateOf(story.isRead) }
    LaunchedEffect(story.id, story.isRead) {
        if (story.isRead && !wasRead) chosen = Step.PEOPLE.name
        wasRead = story.isRead
    }
    val step = Step.valueOf(chosen).let { if (it.ordinal > furthest.ordinal) furthest else it }

    Column(Modifier.fillMaxSize()) {
        StoryMenu(story, stories, adventures, onAdventure = { beginning = true })
        PrimaryTabRow(selectedTabIndex = step.ordinal) {
            Step.entries.forEach { s ->
                Tab(selected = s == step, onClick = { chosen = s.name }, enabled = s.ordinal <= furthest.ordinal, text = {
                    Text(stringResource(s.label), maxLines = 1, modifier = Modifier.alpha(if (s.ordinal <= furthest.ordinal) 1f else 0.4f))
                })
            }
        }
        key(story.id) {
            when (step) {
                Step.TEXT -> TextStep(story, people, asked("read"), asked(StoryMaker.WRITE), onAdventure = { beginning = true })
                Step.PEOPLE -> PeopleStep(story, people, onScenes = { chosen = Step.SCENES.name })
                Step.SCENES -> ScenesStep(story, people, storyboards, ::asked)
            }
        }
    }
}

/** The story's name, with the others and what can be done with this one behind it. */
@Composable
private fun StoryMenu(story: Story, stories: List<Story>, adventures: List<Adventure>, onAdventure: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var tonight by remember { mutableStateOf(false) }
    @Composable
    fun name(of: Story) = of.title.ifBlank { of.text.trim().lineSequence().first().take(40).ifBlank { stringResource(R.string.tale_untitled) } }
    Box(Modifier.padding(horizontal = 12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { open = true }.padding(vertical = 10.dp, horizontal = 4.dp)
        ) {
            Text(name(story), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = stringResource(R.string.tale_stories))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            fun then(action: () -> Unit): () -> Unit = {
                open = false
                action()
            }
            stories.filter { it.id != story.id }.forEach { other ->
                DropdownMenuItem(text = { Text(name(other), maxLines = 1, overflow = TextOverflow.Ellipsis) }, leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null) }, onClick = then { StoryMaker.show(other.id) })
            }
            DropdownMenuItem(text = { Text(stringResource(R.string.tale_new)) }, leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) }, onClick = then(StoryMaker::add))
            DropdownMenuItem(text = { Text(stringResource(R.string.night_title)) }, leadingIcon = { Icon(Icons.Rounded.Bedtime, contentDescription = null) }, onClick = then { tonight = true })
            HorizontalDivider()
            adventures.forEach { AdventureItem(it, then { AdventureMaker.show(it.id) }) }
            DropdownMenuItem(text = { Text(stringResource(R.string.quest_new)) }, leadingIcon = { Icon(Icons.Rounded.Explore, contentDescription = null) }, onClick = then(onAdventure))
            if (story.text.isNotBlank()) {
                HorizontalDivider()
                DropdownMenuItem(text = { Text(stringResource(R.string.people_rename)) }, onClick = then { renaming = true })
                DropdownMenuItem(text = { Text(stringResource(R.string.tale_delete)) }, onClick = then { removing = true })
            }
        }
    }
    if (tonight) TonightSheet { tonight = false }
    if (renaming) TextDialog(stringResource(R.string.people_rename), story.title, onDismiss = { renaming = false }) { title ->
        renaming = false
        StoryMaker.change(story.id) { it.copy(title = title.trim()) }
    }
    if (removing) ConfirmDialog(
        title = stringResource(R.string.tale_delete),
        text = stringResource(R.string.tale_delete_text),
        confirmLabel = stringResource(R.string.people_delete),
        onConfirm = {
            removing = false
            StoryMaker.remove(story.id)
        },
        onDismiss = { removing = false },
        destructive = true
    )
}

/** What a part is waiting for: how far it is, or what's still to be asked again. */
@Composable
private fun Progress(text: String, done: Int, count: Int, asked: Asked, more: Float = 0f, left: String? = null, onStop: () -> Unit, onGoOn: () -> Unit, modifier: Modifier = Modifier, leave: Int = R.string.story_leave) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (asked.running) {
                Text(text, style = MaterialTheme.typography.titleSmall)
                left?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                if (done + more > 0) LinearProgressIndicator(progress = { (done + more) / count }, modifier = Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(leave), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(stringResource(R.string.tale_stopped, done, count), style = MaterialTheme.typography.titleSmall)
                asked.error?.takeIf { it != stringResource(R.string.details_error) }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 3, overflow = TextOverflow.Ellipsis) }
            }
        }
        if (asked.running) OutlinedButton(onClick = onStop) { Text(stringResource(R.string.story_stop)) }
        else Button(onClick = onGoOn) { Text(stringResource(R.string.tale_go_on)) }
    }
}

// The story itself

/** The story, pasted, typed, opened from a file or written by the language model. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TextStep(story: Story, people: List<PeopleStorage.Person>, asked: Asked, written: Asked, onAdventure: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(story.text) }
    // What the story was last given from here: anything else in it came from elsewhere, tidied up to be read
    var given by remember { mutableStateOf(story.text) }
    var again by remember { mutableStateOf(false) }
    LaunchedEffect(story.text) {
        if (story.text != given) {
            given = story.text
            text = story.text
        }
    }
    fun keep() {
        given = text
        StoryMaker.write(story.id, text)
    }
    LaunchedEffect(text) {
        delay(SAVE_MS)
        if (text != given) keep()
    }
    val leave by rememberUpdatedState { if (text != given) keep() }
    DisposableEffect(Unit) { onDispose { leave() } }

    val opener = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val read = withContext(Dispatchers.IO) { readText(context, uri) }
            if (read == null) AppErrors.report(context, R.string.tale_not_text) else {
                text = StoryText.clean(read)
                keep()
            }
        }
    }
    var composing by remember { mutableStateOf(false) }
    var visiting by remember { mutableStateOf(false) }
    var comparing by remember { mutableStateOf(false) }
    // Shown by itself once it has been changed
    var known by remember { mutableStateOf(story.before) }
    LaunchedEffect(story.before) {
        if (story.before != known && story.before.isNotBlank()) comparing = true
        known = story.before
    }
    val waiting = story.reading.isNotEmpty() && !story.isRead
    val writing = written.running
    fun read() {
        keep()
        StoryMaker.read(story.id)
    }

    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (text.isNotBlank() && remember(text) { StoryText.words(text) } <= StoryWriter.MOST_CHANGED) FilledTonalButton(onClick = {
                keep()
                composing = true
            }, enabled = !writing && !waiting) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.tale_change_text), modifier = Modifier.padding(start = 8.dp))
            }
            FilledTonalButton(enabled = !writing, onClick = {
                val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
                val pasted = (0 until (clip?.itemCount ?: 0)).joinToString("\n") { clip!!.getItemAt(it).coerceToText(context) }.trim()
                if (pasted.isEmpty()) AppErrors.report(context, R.string.tale_nothing_copied) else {
                    // After what's there already, so a story can be pasted in pieces
                    text = if (text.isBlank()) pasted else text.trimEnd() + "\n\n" + pasted
                    keep()
                }
            }) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.tale_paste), modifier = Modifier.padding(start = 8.dp))
            }
            FilledTonalButton(enabled = !writing, onClick = { opener.launch("text/*") }) {
                Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.tale_open), modifier = Modifier.padding(start = 8.dp))
            }
            FilledTonalButton(enabled = !writing, onClick = {
                keep()
                visiting = true
            }) {
                Icon(Icons.Rounded.Forum, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.tavern_button), modifier = Modifier.padding(start = 8.dp))
            }
            if (story.before.isNotBlank() && !writing) TextButton(onClick = {
                keep()
                known = story.text
                StoryMaker.putBack(story.id)
            }) { Text(stringResource(R.string.tale_put_back)) }
            if (story.before.isNotBlank() && !writing) TextButton(onClick = {
                keep()
                comparing = true
            }) { Text(stringResource(R.string.tale_see_changes)) }
            if (text.isNotEmpty()) TextButton(enabled = !writing, onClick = {
                text = ""
                keep()
            }) { Text(stringResource(R.string.tale_clear)) }
        }
        if (text.length <= MOST_TYPED) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                readOnly = writing,
                placeholder = { Text(stringResource(R.string.tale_hint)) },
                modifier = Modifier.fillMaxWidth().weight(1f)
            )
        } else {
            val lines = remember(text) { StoryText.paragraphs(text) }
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(14.dp),
                modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            ) { itemsIndexed(lines) { _, line -> Text(line, style = MaterialTheme.typography.bodyMedium) } }
        }
        LoraHints(text, story.loras, LoraFor.H3) { StoryMaker.setLoras(story.id, Loras.put(story.loras, it)) }
        val size by produceState<Pair<Int, Int>?>(null, text) {
            value = withContext(Dispatchers.Default) { StoryText.words(text) to StoryText.chapters(StoryText.clean(text)).size }
        }
        size?.takeIf { it.first > 0 }?.let { (words, chapters) ->
            Text(
                listOfNotNull(
                    pluralStringResource(R.plurals.tale_words, words, words),
                    if (chapters > 1) pluralStringResource(R.plurals.tale_chapters, chapters, chapters) else null
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        written.error?.let { Text(if (it == stringResource(R.string.details_error)) stringResource(if (story.text.isBlank()) R.string.tale_write_failed else R.string.tale_change_failed) else it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 3, overflow = TextOverflow.Ellipsis) }
        if (writing) {
            Progress(stringResource(if (story.text.isBlank()) R.string.tale_writing else R.string.tale_changing), 0, 1, written, onStop = { StoryMaker.stop(story.id, StoryMaker.WRITE) }, onGoOn = {})
        } else if (waiting) {
            val done = story.reading.count { it.answer != null }
            Progress(
                if (story.reading.size == 1) stringResource(R.string.tale_reading) else stringResource(R.string.tale_reading_part, (done + 1).coerceAtMost(story.reading.size), story.reading.size),
                done, story.reading.size, asked, onStop = { StoryMaker.stop(story.id) }, onGoOn = { StoryMaker.goOn(story.id) }
            )
        } else if (text.isBlank()) {
            WideButton(Icons.Rounded.AutoAwesome, R.string.tale_write) {
                keep()
                composing = true
            }
            FilledTonalButton(onClick = onAdventure, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Icon(Icons.Rounded.Explore, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.quest_name), modifier = Modifier.padding(start = 8.dp))
            }
        } else Button(
            onClick = { if (story.chapters.any { it.begun || it.boardId != null }) again = true else read() },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
        ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(stringResource(if (story.isRead) R.string.tale_read_again else R.string.tale_read), modifier = Modifier.padding(start = 8.dp))
        }
    }
    if (comparing) ChangesSheet(story, onDismiss = { comparing = false })
    if (visiting) TavernSheet(onPick = { title, told ->
        visiting = false
        StoryMaker.bring(story.id, title, told)
    }, onDismiss = { visiting = false })
    if (composing) WriteSheet(story, people, onDismiss = { composing = false })
    if (again) ConfirmDialog(
        title = stringResource(R.string.tale_read_again),
        text = stringResource(R.string.tale_read_again_text),
        confirmLabel = stringResource(R.string.tale_read_again),
        onConfirm = {
            again = false
            read()
        },
        onDismiss = { again = false }
    )
}

/** What the story was where it has been changed, and what it is now. */
@Composable
private fun ChangesSheet(story: Story, onDismiss: () -> Unit) {
    val changes by produceState<List<Pair<String, String>>?>(null, story.before, story.text) {
        value = withContext(Dispatchers.Default) { StoryWriter.differences(story.before, story.text) }
    }
    CardSheetFrame(stringResource(R.string.tale_see_changes), onDismiss = onDismiss) {
        val all = changes ?: return@CardSheetFrame
        if (all.isEmpty()) Text(stringResource(R.string.tale_no_changes), style = MaterialTheme.typography.bodyMedium)
        all.forEach { (old, new) ->
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp)
            ) {
                if (old.isNotEmpty()) Text(old, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textDecoration = TextDecoration.LineThrough)
                if (new.isNotEmpty()) Text(new, style = MaterialTheme.typography.bodyMedium)
            }
        }
        WideButton(Icons.Rounded.Check, R.string.tale_changes_done, onClick = onDismiss)
    }
}

/** The idea for a new story, who's in it and how long, or what's to change in the one there is. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WriteSheet(story: Story, people: List<PeopleStorage.Person>, onDismiss: () -> Unit) {
    val changing = story.text.isNotBlank()
    var idea by rememberSaveable { mutableStateOf(if (changing) "" else story.idea) }
    var minutes by rememberSaveable { mutableStateOf(StoryWriter.MINUTES.firstOrNull { it * 60 == story.seconds } ?: StoryWriter.MINUTES[1]) }
    var chosen by rememberSaveable { mutableStateOf(emptyList<String>()) }
    // As it sounds, until one is picked
    var spot by rememberSaveable { mutableStateOf<StoryWriter.Spot?>(null) }
    CardSheetFrame(stringResource(if (changing) R.string.tale_change_text else R.string.tale_write), onDismiss = onDismiss) {
        OutlinedTextField(
            idea, { idea = it }, minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(if (changing) R.string.tale_wish else R.string.tale_idea)) },
            placeholder = { Text(stringResource(if (changing) R.string.tale_wish_hint else R.string.tale_idea_hint)) }
        )
        if (changing) {
            Text(stringResource(R.string.tale_spot), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val now = spot ?: StoryWriter.spot(idea)
                StoryWriter.Spot.entries.forEach { one ->
                    FilterChip(selected = one == now, onClick = { spot = one }, label = {
                        Text(
                            stringResource(
                                when (one) {
                                    StoryWriter.Spot.START -> R.string.tale_spot_start
                                    StoryWriter.Spot.PART -> R.string.tale_spot_part
                                    StoryWriter.Spot.ENDING -> R.string.tale_spot_ending
                                    StoryWriter.Spot.ALL -> R.string.tale_spot_all
                                }
                            )
                        )
                    })
                }
            }
        } else {
            if (people.isNotEmpty()) {
                Text(stringResource(R.string.tale_starring), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    people.filter { it.name.isNotBlank() }.forEach { person ->
                        val on = person.id in chosen
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.width(76.dp).clip(RoundedCornerShape(12.dp))
                                .background(if (on) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow)
                                .selectable(selected = on) { chosen = if (on) chosen - person.id else chosen + person.id }.padding(6.dp)
                        ) {
                            Face(person.id, person.sex, people, 52.dp)
                            Text(person.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Text(stringResource(R.string.tale_length), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StoryWriter.MINUTES.forEach { m -> FilterChip(selected = m == minutes, onClick = { minutes = m }, label = { Text(DateUtils.formatElapsedTime(m * 60L)) }) }
            }
        }
        WideButton(Icons.Rounded.AutoAwesome, if (changing) R.string.tale_change_go else R.string.tale_write_go, idea.isNotBlank()) {
            if (changing) StoryMaker.rewrite(story.id, idea, spot ?: StoryWriter.spot(idea))
            else StoryMaker.compose(story.id, idea, people.filter { it.id in chosen }.map { StoryWriter.Player(it.name, it.sex) }, minutes)
            onDismiss()
        }
    }
}

private fun readText(context: Context, uri: Uri): String? = try {
    context.contentResolver.openInputStream(uri)?.use { input ->
        val bytes = input.readNBytesUpTo(MOST_BYTES)
        StoryText.decode(bytes)
    }
} catch (_: Exception) {
    null
}

private fun java.io.InputStream.readNBytesUpTo(most: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (out.size() < most) {
        val n = read(buffer, 0, minOf(buffer.size, most - out.size()))
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}

// Who's in it

/** The characters found, for people of the library to be dropped on, and where it plays. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeopleStep(story: Story, people: List<PeopleStorage.Person>, onScenes: () -> Unit) {
    val drag = remember { BoardDrag() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var opened by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var measuring by remember { mutableStateOf(false) }
    var place by remember { mutableStateOf<Card?>(null) }
    var choosingTime by remember { mutableStateOf(false) }
    val laidOut = story.chapters.any { it.begun || it.boardId != null }
    fun play(id: String, personId: String) {
        picked = null
        StoryMaker.cast(story.id) { it.play(id, personId) }
    }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }) {
        Column(Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(16.dp),
                modifier = Modifier.fillMaxWidth().weight(1f).onGloballyPositioned { drag.board = it.boundsInWindow() }
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        stringResource(if (story.cast.isEmpty()) R.string.tale_nobody_found else if (picked != null) R.string.tale_now_tap else R.string.tale_people_hint),
                        style = MaterialTheme.typography.bodyMedium, color = if (picked != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(story.cast, key = { it.id }) { character ->
                    CharacterTile(
                        character, people, over = drag.over == character.id,
                        modifier = Modifier.dropTarget(drag, character.id),
                        onClick = { picked?.let { play(character.id, it) } ?: run { opened = character.id } }
                    )
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        if (story.places.isNotEmpty()) Text(stringResource(R.string.tale_places), style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            story.places.forEach { CardChip(it, people, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { place = it }) }
                        }
                        story.style?.let { style ->
                            Text(stringResource(R.string.tale_look), style = MaterialTheme.typography.titleSmall)
                            CardChip(style, people, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { place = style })
                        }
                        Text(stringResource(R.string.tale_period), style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            story.period?.let { period ->
                                CardChip(
                                    period, people, onRemove = { StoryMaker.setPeriod(story.id, null) },
                                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { place = period }
                                )
                            }
                            OutlinedButton(onClick = { choosingTime = true }) { Text(stringResource(if (story.period == null) R.string.period_choose else R.string.period_other)) }
                        }
                        if (story.period != null) {
                            Text(stringResource(R.string.period_clothes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(stringResource(R.string.lora_title), style = MaterialTheme.typography.titleSmall)
                        LoraHints(story.text, story.loras, LoraFor.H3) { StoryMaker.setLoras(story.id, Loras.put(story.loras, it)) }
                        LoraButton(story.loras, LoraFor.H3) { StoryMaker.setLoras(story.id, it) }
                    }
                }
            }
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)
                    ) {
                        people.forEach { person ->
                            key(person.id) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(68.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (picked == person.id) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                                        .clickable { picked = if (picked == person.id) null else person.id }
                                        .dragSource(drag, Held(person.card(person.id)), upwards = true) { drag.over?.let { play(it, person.id) } }
                                        .alpha(if (story.cast.any { it.personId == person.id }) 0.5f else 1f)
                                        .padding(4.dp)
                                ) {
                                    Face(person.id, person.sex, people, 52.dp)
                                    Text(person.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        OutlinedButton(onClick = { creating = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(stringResource(R.string.people_new), modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                    Button(
                        onClick = { if (laidOut) onScenes() else measuring = true },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 56.dp)
                    ) {
                        Icon(Icons.Rounded.Theaters, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(stringResource(if (laidOut) R.string.tale_to_scenes else R.string.tale_to_length), modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
        // Who's held, a little above the finger
        drag.held?.card?.let { held ->
            val lift = with(LocalDensity.current) { 40.dp.toPx() }
            Box(Modifier.offset { (drag.position - origin).let { IntOffset((it.x - lift).roundToInt(), (it.y - lift).roundToInt()) } }) { Face(held.personId, held.sex, people, 64.dp) }
        }
    }
    story.character(opened.orEmpty())?.let { CharacterSheet(story, it, people, onDismiss = { opened = null }) }
    if (creating) PersonSheet(null, onDismiss = { creating = false })
    if (measuring) LengthSheet(story, onDismiss = { measuring = false }) {
        measuring = false
        onScenes()
    }
    place?.let { card ->
        val title = when (card.section) {
            "Style" -> R.string.tale_look
            Periods.SECTION -> R.string.tale_period
            else -> R.string.tale_places
        }
        CardSheet(card, title = stringResource(title), onDismiss = { place = null }, onSave = { edited ->
            place = null
            val new = edited.copy(section = card.section)
            if (card.section == Periods.SECTION) StoryMaker.setPeriod(story.id, new)
            else StoryMaker.change(story.id) { s -> if (new.section == "Style") s.copy(style = new) else s.copy(places = s.places.map { if (it.id == new.id) new else it }) }
        })
    }
    if (choosingTime) PeriodSheet(people, onDismiss = { choosingTime = false }) { period ->
        choosingTime = false
        StoryMaker.setPeriod(story.id, period)
    }
}

/** The library's times to choose from, or a new one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeriodSheet(people: List<PeopleStorage.Person>, onDismiss: () -> Unit, onChoose: (Card) -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { CardLibrary.ensureLoaded(context) }
    val library by CardLibrary.cards.collectAsState()
    var new by remember { mutableStateOf<Card?>(null) }
    val card = new
    if (card != null) {
        CardSheet(card, title = stringResource(OwnLook.PERIOD.new), onDismiss = onDismiss, onSave = { made ->
            val period = made.copy(section = Periods.SECTION)
            CardLibrary.save(period)
            onChoose(period.forBoard())
        })
        return
    }
    CardSheetFrame(stringResource(R.string.tale_period), onDismiss) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            library.filter { it.section == Periods.SECTION }.forEach { period ->
                CardChip(period, people, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { onChoose(period.forBoard()) })
            }
        }
        OutlinedButton(onClick = { new = newCard(OwnLook.PERIOD) }) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(OwnLook.PERIOD.new), modifier = Modifier.padding(start = 4.dp))
        }
    }
}

/** Somebody of the story: a face to be dropped on, their name, and who plays them or what they look like. */
@Composable
private fun CharacterTile(character: Character, people: List<PeopleStorage.Person>, over: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val actor = people.firstOrNull { it.id == character.personId }
    val sex = actor?.sex ?: character.sex
    val shape = RoundedCornerShape(18.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .clip(shape)
            .background(if (over) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(if (over) 3.dp else 1.dp, if (over) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(onClick = onClick)
            .padding(10.dp)
            .alpha(if (character.out) 0.4f else 1f)
    ) {
        Box {
            Face(actor?.id, sex, people, 72.dp)
            SexSymbol(sex, Modifier.align(Alignment.BottomEnd).size(22.dp).clip(CircleShape).background(PersonColors.of(sex).tone).padding(2.dp))
        }
        Text(character.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            when {
                character.out -> stringResource(R.string.tale_left_out)
                actor != null -> stringResource(R.string.tale_played_by, actor.name)
                else -> character.look.ifBlank { stringResource(R.string.tale_drop_here) }
            },
            style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
            color = if (actor != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Somebody of the story to change: who plays them, what they're like, or that they're somebody else in it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CharacterSheet(story: Story, character: Character, people: List<PeopleStorage.Person>, onDismiss: () -> Unit) {
    var name by remember(character.id) { mutableStateOf(character.name) }
    var sex by remember(character.id) { mutableStateOf(character.sex) }
    var look by remember(character.id) { mutableStateOf(character.look) }
    var clothes by remember(character.id) { mutableStateOf(character.clothes) }
    fun save() = StoryMaker.cast(story.id) { s ->
        s.with(character.id) { c ->
            val new = name.trim().ifEmpty { c.name }
            // The scenes laid out may have the old name in their words
            c.copy(name = new, aliases = if (new == c.name) c.aliases else (c.names - new), sex = sex, look = look.trim(), clothes = clothes.trim())
        }
    }
    fun done() {
        save()
        onDismiss()
    }
    CardSheetFrame(character.name, onDismiss = ::done) {
        Text(stringResource(R.string.tale_who_plays), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            @Composable
            fun choice(id: String?, sexOf: Sex, label: String) {
                val chosen = character.personId == id
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(76.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (chosen) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow)
                        .clickable { StoryMaker.cast(story.id) { it.play(character.id, id) } }.padding(6.dp)
                ) {
                    Face(id, sexOf, people, 52.dp)
                    Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            choice(null, Sex.UNSET, stringResource(R.string.tale_nobody))
            people.forEach { choice(it.id, it.sex, it.name) }
        }
        OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.tale_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        SexChoice(sex, { sex = it })
        if (character.personId == null) OutlinedTextField(look, { look = it }, label = { Text(stringResource(R.string.tale_looks)) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(clothes, { clothes = it }, label = { Text(stringResource(R.string.tale_clothes)) }, modifier = Modifier.fillMaxWidth())
        // Until there are scenes of them both
        val others = story.cast.filter { it.id != character.id }
        if (others.isNotEmpty() && story.chapters.none { it.begun || it.boardId != null }) {
            Text(stringResource(R.string.tale_same), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                others.forEach { other ->
                    FilterChip(selected = false, onClick = {
                        onDismiss()
                        StoryMaker.cast(story.id) { it.same(character.id, other.id) }
                    }, label = { Text(other.name) })
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.tale_leave_out), modifier = Modifier.weight(1f))
            Switch(checked = character.out, onCheckedChange = { out -> StoryMaker.cast(story.id) { s -> s.with(character.id) { it.copy(out = out) } } })
        }
        Button(onClick = ::done, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.tale_done)) }
    }
}

// How long it is

/**
 * How long the film is to be, and how many clips that makes, before its scenes are laid out ([onPlanned]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LengthSheet(story: Story, onDismiss: () -> Unit, onPlanned: () -> Unit) {
    val laidOut = story.chapters.any { it.begun || it.boardId != null }
    var free by remember { mutableStateOf(laidOut && story.seconds == 0) }
    var highlights by remember { mutableStateOf(story.highlights) }
    val measured by produceState<Measured?>(null, story.text) {
        value = withContext(Dispatchers.Default) {
            val chapters = StoryText.chapters(story.text).map { it.second }
            val words = chapters.sumOf(StoryText::words)
            Measured(FilmLength.range(words), FilmLength.suits(words), chapters.size, chapters.sumOf { StoryText.scenes(it, false) }, chapters.sumOf { StoryText.scenes(it, true) })
        }
    }
    var asked by remember { mutableStateOf(story.seconds.takeIf { it > 0 }) }
    CardSheetFrame(stringResource(R.string.tale_length), onDismiss = onDismiss) {
        val size = measured ?: return@CardSheetFrame LinearProgressIndicator(Modifier.fillMaxWidth())
        val seconds = (asked ?: minOf(FilmLength.USUAL, size.suits)).coerceIn(size.range)
        fun time(length: Int) = DateUtils.formatElapsedTime(length.toLong())
        val every = time((size.moments * SECONDS_A_SCENE).toInt())
        if (laidOut) Text(stringResource(R.string.tale_length_again), style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            Choice(!free, R.string.tale_length_pick) { free = false }
            Choice(free, R.string.tale_length_free) { free = true }
        }
        if (free) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Choice(!highlights, R.string.tale_moments) { highlights = false }
                Choice(highlights, R.string.tale_highlights) { highlights = true }
            }
            val scenes = if (highlights) size.highlights else size.moments
            Text(stringResource(R.string.tale_guess, scenes, time((scenes * SECONDS_A_SCENE).toInt())), style = MaterialTheme.typography.titleMedium)
        } else {
            val clips = FilmLength.clips(seconds)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                FilledTonalIconButton(onClick = { asked = FilmLength.shorter(seconds) }, enabled = seconds > size.range.first, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.tale_shorter))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(time(FilmLength.total(seconds)), style = MaterialTheme.typography.displaySmall)
                    Text(pluralStringResource(R.plurals.tale_clips, clips, clips), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                }
                FilledTonalIconButton(onClick = { asked = FilmLength.longer(seconds) }, enabled = seconds < size.range.last, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.tale_longer))
                }
            }
            val lengths = MINUTES.map { it * 60 }.filter { it in size.range }
            if (lengths.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                lengths.forEach { length -> FilterChip(selected = seconds == length, onClick = { asked = length }, label = { Text(time(length)) }) }
            }
            if (seconds > size.suits) Text(stringResource(R.string.tale_length_thin), style = MaterialTheme.typography.bodyMedium)
            else Text(stringResource(R.string.tale_length_every, every), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val open = story.cast.filter { !it.out && it.personId == null }
        if (open.isNotEmpty()) Text(stringResource(R.string.tale_open_roles, open.joinToString(", ") { it.name }), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        fun plan(firstOnly: Boolean) {
            StoryMaker.plan(story.id, if (free) 0 else seconds, highlights, firstOnly)
            onPlanned()
        }
        if (free && size.chapters > 1) OutlinedButton(onClick = { plan(true) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.tale_first_only)) }
        WideButton(Icons.Rounded.Theaters, R.string.tale_lay_out) { plan(false) }
    }
}

/** What there is to choose a length by: those it can be told in, the longest there's enough in it for, its chapters, and the scenes when every moment or only its highlights are filmed */
private class Measured(val range: IntRange, val suits: Int, val chapters: Int, val moments: Int, val highlights: Int)

@Composable
private fun Choice(selected: Boolean, label: Int, onClick: () -> Unit) = FilterChip(
    selected = selected, onClick = onClick, label = { Text(stringResource(label)) },
    leadingIcon = if (selected) ({ Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }) else null
)

// Its scenes

private fun length(boards: List<Storyboard>): String = DateUtils.formatElapsedTime(boards.sumOf { b -> b.scenes.sumOf { it.seconds } }.toLong())

/** The scenes of each chapter, to look over and film. */
@Composable
private fun ScenesStep(story: Story, people: List<PeopleStorage.Person>, storyboards: StoryboardViewModel, asked: (String?) -> Asked) {
    val state by storyboards.uiState.collectAsState()
    val all by FilmMaker.boards.collectAsState()
    val joining by FilmJoiner.current.collectAsState()
    val mediaViewer = LocalMediaViewer.current
    val navigate = LocalScreenNavigator.current
    val boards = story.chapters.mapNotNull { c -> all.firstOrNull { it.id == c.boardId } }
    val clock = rememberFilmClock(boards)
    val repeats = remember(boards) { boards.associate { it.id to SceneRewrite.repeats(it) } }
    val writingScene = rememberWritingScene(story.id)
    var closed by rememberSaveable(story.id) { mutableStateOf(emptyList<String>()) }
    var anew by remember { mutableStateOf<Chapter?>(null) }
    var measuring by remember { mutableStateOf(false) }
    var finishing by remember { mutableStateOf(false) }
    fun open(board: Storyboard, scene: Scene?) {
        storyboards.openStoryboard(board.id, scene?.id)
        navigate(MainRoute.Storyboard)
    }

    // The film's length stays in sight when it turns up above the chapters
    val list = rememberLazyListState()
    LaunchedEffect(boards.isNotEmpty()) { if (list.firstVisibleItemIndex <= 1) list.scrollToItem(0) }

    fun watch(board: Storyboard) = mediaViewer.openVideo(Uri.fromFile(FilmMaker.film(board)))

    Column(Modifier.fillMaxSize()) {
        LazyColumn(state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (boards.isNotEmpty()) item(key = "film") {
                val scenes = boards.sumOf { it.scenes.size }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                    val long = boards.sumOf { b -> b.scenes.sumOf { it.seconds } }
                    Text(pluralStringResource(if (story.seconds > 0) R.plurals.tale_film_clips else R.plurals.tale_film_length, scenes, scenes, length(boards)), style = MaterialTheme.typography.titleMedium)
                    val wanted = FilmLength.total(story.seconds)
                    if (story.seconds > 0 && kotlin.math.abs(long - wanted) >= FilmLength.LONG) Text(stringResource(R.string.tale_length_asked, DateUtils.formatElapsedTime(wanted.toLong())), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.tale_scenes_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (boards.none { it.making || it.trying }) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { measuring = true }) { Text(stringResource(R.string.tale_change_length)) }
                        OutlinedButton(onClick = { finishing = true }) { Text(stringResource(R.string.finish_title)) }
                        val again = boards.filter { repeats[it.id].orEmpty().keys.any { i -> it.scenes[i].take == null } }
                        val count = again.sumOf { b -> repeats[b.id].orEmpty().keys.count { b.scenes[it].take == null } }
                        if (count > 1 && !writingScene) OutlinedButton(onClick = { again.forEach { StoryMaker.renew(story.id, it.id) } }) { Text(stringResource(R.string.tale_scenes_renew, count)) }
                    }
                }
            }
            story.chapters.forEachIndexed { number, chapter ->
                val board = boards.firstOrNull { it.id == chapter.boardId }
                val open = chapter.id !in closed
                item(key = chapter.id) {
                    ChapterHeader(story, chapter, number, board, open, state.modelsLoaded, asked(chapter.id), joining?.filmId == board?.id && board != null, onToggle = {
                        closed = if (open) closed + chapter.id else closed - chapter.id
                    }, onFilm = { board?.let { storyboards.makeFilms(listOf(it.id)) } }, onWatch = { board?.let(::watch) },
                        onOpen = { board?.let { open(it, null) } }, onAnew = { if (board == null) StoryMaker.layOut(story.id, listOf(chapter.id)) else anew = chapter })
                }
                if (board != null && open) itemsIndexed(board.scenes, key = { _, scene -> scene.id }) { i, scene ->
                    SceneItem(story, board, i, scene, repeats[board.id]?.get(i), people, clock, onOpen = { open(board, scene) }, onPlay = { scene.take?.let { mediaViewer.openVideo(Uri.fromFile(FilmMaker.clip(it))) } })
                }
            }
        }
        // What to do with all of them, down where a thumb reaches
        val making = boards.filter { it.making }
        val left = boards.filter { !it.complete }
        val single = boards.singleOrNull()?.takeIf { story.chapters.size == 1 }
        val film = StoryMaker.film(story)
        val newest = boards.flatMap { it.takes }.maxOfOrNull { FilmMaker.clipTime(it) } ?: 0L
        if (boards.isNotEmpty() && (single != null || making.isNotEmpty() || left.isNotEmpty() || boards.size == story.chapters.size)) Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)) {
                when {
                    making.isNotEmpty() -> {
                        val scenes = boards.sumOf { it.scenes.size }
                        val done = boards.sumOf { b -> b.scenes.size - b.toMake().size }
                        // Every scene is written out before the first is made
                        val works = SceneWriter.works.collectAsState().value
                        val writing = making.mapNotNull { works[it.id] }.takeIf { it.isNotEmpty() }?.let { SceneWriter.Work(it.sumOf(SceneWriter.Work::done), it.sumOf(SceneWriter.Work::all)) }
                        if (writing != null) Progress(writingFirst(writing), writing.done, writing.all, Asked(true, null), onStop = { making.forEach { FilmMaker.stop(it.id) } }, onGoOn = {}, leave = R.string.full_leave)
                        else Progress(stringResource(R.string.tale_filming, done, scenes), done, scenes, Asked(true, null), more = clock?.done ?: 0f, left = timeLeft(clock) ?: stringResource(R.string.clock_soon), onStop = { making.forEach { FilmMaker.stop(it.id) } }, onGoOn = {})
                    }
                    joining != null && joining?.filmId == (single?.id ?: story.id) -> {
                        Text(stringResource(R.string.story_status_joining), style = MaterialTheme.typography.titleSmall)
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    }
                    left.isNotEmpty() -> {
                        // How many it's going to make, before it does
                        val clips = left.sumOf { it.toMake().size }
                        WideButton(Icons.Rounded.Movie, pluralStringResource(R.plurals.tale_make_clips, clips, clips), state.modelsLoaded) { storyboards.makeFilms(left.map { it.id }) }
                    }
                    single != null && single.joined == single.takes -> WideButton(Icons.Rounded.PlayArrow, R.string.films_watch) { watch(single) }
                    single != null -> WideButton(Icons.Rounded.Movie, R.string.story_join, state.modelsLoaded) { storyboards.makeFilms(listOf(single.id)) }
                    // The film of all chapters, once every one of them is there
                    film.exists() && film.lastModified() >= newest -> WideButton(Icons.Rounded.PlayArrow, R.string.tale_watch_all) { mediaViewer.openVideo(Uri.fromFile(film)) }
                    else -> WideButton(Icons.Rounded.Movie, R.string.tale_join_all, joining == null) { StoryMaker.join(story) }
                }
                TonightButton(story, offered = making.isEmpty() && left.isNotEmpty())
            }
        }
    }
    if (measuring) LengthSheet(story, onDismiss = { measuring = false }) { measuring = false }
    if (finishing && boards.isNotEmpty()) {
        val single = boards.singleOrNull()?.takeIf { story.chapters.size == 1 }
        FinishSheet(
            id = single?.id ?: story.id, name = story.title, cast = { Finish.cast(boards.flatMap { b -> b.scenes.map { it.board } }) }, stories = { StoryMaker.narrated(boards) },
            onSave = { if (single != null) FilmMaker.finish(single.id, it) else StoryMaker.finish(story.id, it) }, onDismiss = { finishing = false }
        )
    }
    anew?.let { chapter ->
        ConfirmDialog(
            title = stringResource(R.string.tale_again),
            text = stringResource(R.string.tale_again_text),
            confirmLabel = stringResource(R.string.tale_again),
            onConfirm = {
                anew = null
                StoryMaker.layOut(story.id, listOf(chapter.id))
            },
            onDismiss = { anew = null },
            destructive = true
        )
    }
}

/** Leads to the films made at night: with this [story] among them if it's [offered], and there's nothing on its way yet. */
@Composable
private fun TonightButton(story: Story, offered: Boolean) {
    val context = LocalContext.current
    val night by Tonight.night.collectAsState()
    var open by remember { mutableStateOf(false) }
    val adds = offered && !night.going && story.id !in night.stories && Tonight.canMake(story)
    if (adds || night.phase != Night.Phase.PLANNED || story.id in night.stories) TextButton(onClick = {
        if (adds) Tonight.add(story.id)
        open = true
    }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Rounded.Bedtime, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(
            when {
                adds -> stringResource(R.string.night_make)
                night.going -> stringResource(R.string.night_going)
                night.phase == Night.Phase.SET -> stringResource(R.string.night_chip, timeOf(context, night))
                else -> stringResource(R.string.night_title)
            }, modifier = Modifier.padding(start = 8.dp)
        )
    }
    if (open) TonightSheet { open = false }
}

/** The one big button at the bottom. */
@Composable
private fun WideButton(icon: ImageVector, label: Int, enabled: Boolean = true, onClick: () -> Unit) = WideButton(icon, stringResource(label), enabled, onClick)

@Composable
private fun WideButton(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) = Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
    Text(label, modifier = Modifier.padding(start = 8.dp))
}

@Composable
private fun ChapterHeader(
    story: Story, chapter: Chapter, number: Int, board: Storyboard?, open: Boolean, ready: Boolean, asked: Asked, joining: Boolean,
    onToggle: () -> Unit, onFilm: () -> Unit, onWatch: () -> Unit, onOpen: () -> Unit, onAnew: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(enabled = board != null, onClick = onToggle)) {
                    Text(
                        chapter.title.ifEmpty { if (story.chapters.size == 1) stringResource(R.string.tale_step_scenes) else stringResource(R.string.tale_chapter, number + 1) },
                        style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    if (board != null) Text(pluralStringResource(if (story.seconds > 0) R.plurals.tale_film_clips else R.plurals.tale_film_length, board.scenes.size, board.scenes.size, length(listOf(board))), style = MaterialTheme.typography.bodySmall)
                }
                if (board != null) {
                    IconButton(onClick = onToggle) { Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = stringResource(if (open) R.string.tale_close else R.string.tale_expand)) }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.tale_more)) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.tale_in_storyboard)) }, onClick = {
                                menu = false
                                onOpen()
                            })
                            if (!board.making && !board.trying) DropdownMenuItem(text = { Text(stringResource(R.string.tale_again)) }, onClick = {
                                menu = false
                                onAnew()
                            })
                        }
                    }
                }
            }
            val end = Modifier.padding(end = 10.dp, top = 4.dp)
            when {
                board == null && chapter.begun -> {
                    val done = chapter.parts.count { it.answer != null }
                    Progress(
                        if (chapter.parts.size == 1) stringResource(R.string.tale_laying_out) else stringResource(R.string.tale_laying_out_part, (done + 1).coerceAtMost(chapter.parts.size), chapter.parts.size),
                        done, chapter.parts.size, asked, onStop = { StoryMaker.stop(story.id, chapter.id) }, onGoOn = { StoryMaker.goOn(story.id) }, modifier = end
                    )
                }
                board == null -> FilledTonalButton(onClick = onAnew, modifier = end) { Text(stringResource(R.string.tale_lay_out)) }
                board.making -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = end) {
                    val at = board.scenes.indexOfFirst { it.making != null && it.running }
                    val clock = rememberFilmClock(listOf(board))
                    if (at >= 0) ClipRing(now = true, done = clock?.done) else CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        if (at >= 0) stringResource(R.string.story_status_making, at + 1, board.scenes.size) else stringResource(R.string.story_status_queued),
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { FilmMaker.stop(board.id) }) { Text(stringResource(R.string.story_stop)) }
                }
                // The big button at the bottom does it
                story.chapters.size == 1 -> {}
                joining -> Text(stringResource(R.string.story_status_joining), style = MaterialTheme.typography.bodyMedium, modifier = end)
                board.complete && board.joined == board.takes -> FilledTonalButton(onClick = onWatch, modifier = end) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.films_watch), modifier = Modifier.padding(start = 6.dp))
                }
                else -> Button(onClick = onFilm, enabled = ready, modifier = end) {
                    Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(if (board.complete) R.string.story_join else R.string.tale_film_chapter), modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

/** Whether a scene of the story [id] is being written again. */
@Composable
private fun rememberWritingScene(id: String): Boolean {
    val jobs by TextWriter.jobs.collectAsState()
    return jobs.any { it.running && it.key.startsWith("${StoryMaker.SCENE}$id/") }
}

/** A scene in the list: what happens and what's said in it, how long it is, and what can be done with it. */
@Composable
private fun SceneItem(story: Story, board: Storyboard, index: Int, scene: Scene, repeat: SceneRewrite.Repeat?, people: List<PeopleStorage.Person>, clock: FilmClock.Reading?, onOpen: () -> Unit, onPlay: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var rewriting by remember { mutableStateOf(false) }
    val jobs by TextWriter.jobs.collectAsState()
    val older by StoryMaker.older.collectAsState()
    val writing = jobs.lastOrNull { it.key == StoryMaker.sceneKey(story.id, scene.id) }
    // Words of one's own aren't made from the cards
    val own = scene.board.own?.on == true
    val busy = scene.making != null || scene.tries.isNotEmpty()
    fun name(card: Card) = card.roles.firstOrNull() ?: card.name
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onOpen).padding(start = 12.dp, top = 10.dp, bottom = 10.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.width(34.dp)) {
            Text("${index + 1}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            when {
                busy -> ClipRing(now = clock?.clip != null && (scene.making?.id == clock.clip || scene.tries.any { it.take.id == clock.clip }), done = clock?.done)
                scene.take?.let { board.fits(index, it) } == true -> Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.story_made), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (scene.title.isNotEmpty()) Text(scene.title, style = MaterialTheme.typography.titleSmall)
            SceneTime.beats(scene.board.cards).forEach { beat ->
                val who = scene.board.doersOf(beat).joinToString(", ", transform = ::name)
                Text(
                    if (beat.isSpeech) listOf(who, "“${beat.text}”").filter { it.isNotEmpty() }.joinToString(": ") else (if (Card.SUBJECT in beat.text) "$who " else "") + beat.plainText,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            val place = scene.board.cards.firstOrNull { it.section == "Scene" }?.name
            Text(
                listOfNotNull(stringResource(R.string.story_seconds, scene.seconds), place, if (board.carriesOn(index)) stringResource(R.string.story_carries_on, index) else null).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (scene.board.people.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { scene.board.people.forEach { Face(it.personId, it.sex, people, 28.dp) } }
            scene.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 3, overflow = TextOverflow.Ellipsis) }
            when {
                writing?.running == true -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.tale_scene_writing), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                writing?.error != null -> Text(stringResource(R.string.tale_scene_failed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (repeat != null && !busy && writing?.running != true) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.tale_scene_repeats, repeat.before + 1), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.weight(1f))
                TextButton(onClick = { StoryMaker.rewriteScene(story.id, scene.id, "") }) { Text(stringResource(R.string.tale_scene_renew)) }
            }
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.tale_scene_more, index + 1)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                @Composable
                fun choice(label: Int, icon: ImageVector? = null, onClick: () -> Unit) = DropdownMenuItem(
                    text = { Text(stringResource(label)) }, leadingIcon = icon?.let { { Icon(it, contentDescription = null) } }, onClick = {
                        menu = false
                        onClick()
                    }
                )
                if (scene.take != null) choice(R.string.story_play, onClick = onPlay)
                if (!busy && !own && writing?.running != true) choice(R.string.tale_scene_rewrite, Icons.Rounded.AutoAwesome) { rewriting = true }
                if (!busy && scene.id in older) choice(R.string.tale_scene_back) { StoryMaker.putSceneBack(scene.id) }
                choice(R.string.tale_change, onClick = onOpen)
                if (board.canJoin(index)) choice(R.string.tale_join_next) { FilmMaker.changeBoard(board.id) { it.joinNext(it.scenes.indexOfFirst { s -> s.id == scene.id }) } }
                if (board.canCut(index)) choice(R.string.tale_cut) {
                    val own = FilmMaker.withOwnFiles(scene).references
                    FilmMaker.changeBoard(board.id) { b -> b.cut(b.scenes.indexOfFirst { it.id == scene.id }, own, FilmMaker::newId) }
                }
                if (!busy && board.scenes.size > 1) choice(R.string.story_remove_scene, Icons.Rounded.Delete) { removing = true }
            }
        }
    }
    if (rewriting) {
        var wish by rememberSaveable { mutableStateOf("") }
        CardSheetFrame(stringResource(R.string.tale_scene_rewrite), onDismiss = { rewriting = false }) {
            OutlinedTextField(
                wish, { wish = it }, minLines = 2, maxLines = 6, modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.tale_scene_wish)) }, placeholder = { Text(stringResource(R.string.tale_scene_wish_hint)) }
            )
            Text(stringResource(R.string.tale_scene_wish_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            WideButton(Icons.Rounded.AutoAwesome, R.string.tale_scene_renew) {
                StoryMaker.rewriteScene(story.id, scene.id, wish)
                rewriting = false
            }
        }
    }
    if (removing) ConfirmDialog(
        title = stringResource(R.string.story_remove_scene),
        text = stringResource(R.string.story_remove_scene_text),
        confirmLabel = stringResource(R.string.people_delete),
        onConfirm = {
            removing = false
            FilmMaker.changeBoard(board.id) { b -> b.copy(scenes = b.scenes.filterNot { it.id == scene.id }) }
        },
        onDismiss = { removing = false },
        destructive = true
    )
}

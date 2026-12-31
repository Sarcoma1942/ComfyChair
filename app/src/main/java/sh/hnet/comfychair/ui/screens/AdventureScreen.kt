package sh.hnet.comfychair.ui.screens

import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import java.io.File
import sh.hnet.comfychair.ui.components.cards.LoraButton
import sh.hnet.comfychair.model.LoraFor
import sh.hnet.comfychair.model.LoraSelection
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Adventure
import sh.hnet.comfychair.model.Choice
import sh.hnet.comfychair.model.Ending
import sh.hnet.comfychair.model.FilmLength
import sh.hnet.comfychair.model.Page
import sh.hnet.comfychair.model.PageRewrite
import sh.hnet.comfychair.navigation.MainRoute
import sh.hnet.comfychair.storage.PeopleStorage
import sh.hnet.comfychair.ui.components.LocalCoveredByMediaViewer
import sh.hnet.comfychair.ui.components.LocalMediaViewer
import sh.hnet.comfychair.ui.components.cards.CardSheetFrame
import sh.hnet.comfychair.ui.components.cards.Face
import sh.hnet.comfychair.ui.components.cards.rememberFilmClock
import sh.hnet.comfychair.ui.components.cards.timeLeft
import sh.hnet.comfychair.ui.components.cards.writingFirst
import sh.hnet.comfychair.ui.components.dialogs.ConfirmDialog
import sh.hnet.comfychair.ui.components.generation.TextDialog
import sh.hnet.comfychair.ui.navigation.LocalScreenNavigator
import sh.hnet.comfychair.util.AdventureMaker
import sh.hnet.comfychair.util.FilmJoiner
import sh.hnet.comfychair.util.FilmMaker
import sh.hnet.comfychair.util.SceneWriter
import sh.hnet.comfychair.viewmodel.StoryboardViewModel
import sh.hnet.comfychair.ui.components.cards.LoraHints
import sh.hnet.comfychair.model.Loras

/**
 * An adventure: a page's film plays up to where something has to be decided, and what's chosen is written and filmed
 * next. Pages seen before are there at once, so other ways can be tried.
 */
@Composable
fun AdventureScreen(adventure: Adventure, adventures: List<Adventure>, storyboards: StoryboardViewModel, onNew: () -> Unit) {
    val page = adventure.open ?: return
    val steps by AdventureMaker.steps.collectAsState()
    val errors by AdventureMaker.errors.collectAsState()
    val boards by FilmMaker.boards.collectAsState()
    val works by SceneWriter.works.collectAsState()
    val state by storyboards.uiState.collectAsState()
    val board = boards.firstOrNull { it.id == page.boardId }
    val step = steps[page.id]
    val film: (String) -> Unit = { storyboards.makeFilms(listOf(it)) }
    var reading by rememberSaveable(page.id) { mutableStateOf(false) }
    var full by remember(page.id) { mutableStateOf(false) }

    // Asked for before the app was closed: the answer may be there by now
    LaunchedEffect(page.id) { if (page.boardId == null && AdventureMaker.isAsked(page.id)) AdventureMaker.goOn(adventure.id, page.id, film) }

    val clips = if (board?.complete == true) board.takes.map(FilmMaker::clip) else emptyList()
    val player = if (clips.isEmpty()) null else rememberPagePlayer(page.id, clips) { AdventureMaker.seen(adventure.id, page.id) }
    // Still to be read, and changed where that's wanted, before it's filmed
    val checking = page.held && (step == null || step == AdventureMaker.Step.REWRITING)
    val choosing = page.written && !page.held && (page.seen || reading)

    Column(Modifier.fillMaxSize()) {
        AdventureMenu(adventure, page, adventures, storyboards, film, onNew)
        Way(adventure, page)
        Box(Modifier.weight(1f).fillMaxWidth().background(if (player != null) Color.Black else MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
            if (player != null) {
                if (!full) PageFilm(player, Modifier.fillMaxSize())
                FilledTonalIconButton(onClick = { full = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp).size(48.dp)) {
                    Icon(Icons.Rounded.Fullscreen, contentDescription = stringResource(R.string.quest_full))
                }
            } else Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp, if (reading) Alignment.Top else Alignment.CenterVertically)) {
                adventure.chosen(page)?.let { Text(stringResource(R.string.quest_chose, it.text), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
                val making = board?.making == true
                if (checking) Check(adventure, page, Modifier.weight(1f))
                else if (step != null || making) {
                    val clock = rememberFilmClock(listOfNotNull(board))
                    val work = board?.let { works[it.id] }
                    Text(
                        when {
                            step == AdventureMaker.Step.WRITING -> stringResource(R.string.quest_writing)
                            step == AdventureMaker.Step.CHOICES -> stringResource(R.string.quest_choices)
                            step == AdventureMaker.Step.CASTING -> stringResource(R.string.quest_casting)
                            step == AdventureMaker.Step.SCENES -> stringResource(R.string.quest_scenes)
                            work != null -> writingFirst(work)
                            else -> stringResource(R.string.quest_filming)
                        },
                        style = MaterialTheme.typography.titleSmall
                    )
                    val done = board?.let { b -> b.scenes.size - b.toMake().size + (clock?.done ?: 0f) } ?: 0f
                    if (work == null && making && done > 0) LinearProgressIndicator(progress = { done / board.scenes.size }, modifier = Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            if (step == null && work == null) timeLeft(clock) ?: stringResource(R.string.clock_soon) else stringResource(R.string.full_leave),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = {
                            AdventureMaker.stop(page.id)
                            board?.let { FilmMaker.stop(it.id) }
                        }) { Text(stringResource(R.string.story_stop)) }
                    }
                } else {
                    (errors[page.id] ?: board?.scenes?.firstNotNullOfOrNull { it.error })?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, maxLines = 5, overflow = TextOverflow.Ellipsis)
                    }
                    if (board == null) WideButton(Icons.Rounded.AutoAwesome, R.string.tale_go_on, state.modelsLoaded) { AdventureMaker.goOn(adventure.id, page.id, film) }
                    else WideButton(Icons.Rounded.Movie, R.string.quest_film_page, state.modelsLoaded) { film(board.id) }
                }
                if (reading && !page.held) Words(page, null, Modifier.weight(1f))
            }
        }
        if (player != null && reading) Words(page, adventure.chosen(page), Modifier.heightIn(max = 180.dp).padding(horizontal = 16.dp, vertical = 10.dp))
        if (checking) Approve(adventure, page, state.modelsLoaded, step != null, film)
        else if (page.written) Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { reading = !reading }) {
                        Text(stringResource(if (reading) R.string.quest_hide else if (player == null) R.string.quest_read else R.string.quest_read_short))
                    }
                    // The film may not be waited for to its end
                    if (!choosing && player != null) TextButton(onClick = { AdventureMaker.seen(adventure.id, page.id) }) { Text(stringResource(R.string.quest_skip)) }
                }
                if (choosing) Decide(adventure, page, film)
            }
        }
    }
    if (full && player != null) Dialog(onDismissRequest = { full = false }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            PageFilm(player, Modifier.fillMaxSize())
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)))).navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalIconButton(onClick = { full = false }, modifier = Modifier.align(Alignment.End).size(48.dp)) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.quest_full_close)) }
                if (choosing) Decide(adventure, page, film, onFilm = true)
            }
        }
    }
}

/** What's told on [page], under what was [chosen] to get there. */
@Composable
private fun Words(page: Page, chosen: Choice?, modifier: Modifier) = Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    chosen?.let { Text(stringResource(R.string.quest_chose, it.text), style = MaterialTheme.typography.titleSmall) }
    Text(page.text, style = MaterialTheme.typography.bodyLarge)
}

/** What was written of [page], to be read and changed before it's filmed. What's changed is kept at once. */
@Composable
private fun Check(adventure: Adventure, page: Page, modifier: Modifier) {
    val rewrites by AdventureMaker.rewrites.collectAsState()
    var text by rememberSaveable(page.id, page.text, rewrites[page.id]?.before?.size ?: 0) { mutableStateOf(page.draft ?: page.text) }
    Text(stringResource(R.string.quest_check), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(
        text, {
            text = it
            AdventureMaker.draft(adventure.id, page.id, it)
        }, label = { Text(stringResource(R.string.quest_happens)) }, textStyle = MaterialTheme.typography.bodyLarge, modifier = modifier.fillMaxWidth()
    )
    LoraHints(text, adventure.story.loras, LoraFor.H3) { AdventureMaker.setLoras(adventure.id, Loras.put(adventure.story.loras, it)) }
}

/** Has [page] filmed as it is now, or written again: from another idea where it was the reader's own. */
@Composable
private fun Approve(adventure: Adventure, page: Page, ready: Boolean, busy: Boolean, film: (String) -> Unit) {
    var typing by remember(page.id) { mutableStateOf(false) }
    var rewriting by rememberSaveable(page.id) { mutableStateOf(false) }
    var ends by rememberSaveable(page.id, page.ending) { mutableStateOf(page.ending != null) }
    val own = adventure.chosen(page)?.takeIf { it.own }
    val text = page.draft ?: page.text
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            FilledTonalButton(onClick = { rewriting = true }, enabled = ready && text.isNotBlank(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.quest_part), modifier = Modifier.padding(start = 8.dp))
            }
            OutlinedButton(enabled = !busy, onClick = { if (own != null) typing = true else AdventureMaker.writeAgain(adventure.id, page.id, film) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(if (own != null) Icons.Rounded.Edit else Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(if (own != null) R.string.quest_rethink else R.string.quest_write_again), modifier = Modifier.padding(start = 8.dp))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(ends, role = Role.Switch) { ends = it }.padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Text(stringResource(R.string.quest_ends), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = ends, onCheckedChange = null)
            }
            WideButton(Icons.Rounded.Movie, R.string.quest_film_page, ready && !busy && text.isNotBlank()) { AdventureMaker.approve(adventure.id, page.id, text, ends, film) }
        }
    }
    if (rewriting) RewriteSheet(adventure, page, text, busy) { rewriting = false }
    if (typing && own != null) OwnChoice(own.text, onDismiss = { typing = false }) { idea ->
        typing = false
        AdventureMaker.rethink(adventure.id, page.id, idea, film)
    }
}

/** What can be done at the end of [page], down where a thumb reaches; [onFilm] when it's written over the film. */
@Composable
private fun ColumnScope.Decide(adventure: Adventure, page: Page, film: (String) -> Unit, onFilm: Boolean = false) {
    val color = if (onFilm) Color.White else MaterialTheme.colorScheme.onSurface
    var typing by remember(page.id) { mutableStateOf(false) }
    if (page.ending != null) {
        Text(stringResource(if (page.ending == Ending.GOOD) R.string.quest_end else R.string.quest_dead), style = MaterialTheme.typography.titleLarge, color = color, modifier = Modifier.align(Alignment.CenterHorizontally))
        page.parent?.let { before ->
            val again: @Composable () -> Unit = {
                Icon(Icons.Rounded.Undo, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.quest_back), modifier = Modifier.padding(start = 8.dp))
            }
            val wide = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            if (page.ending == Ending.BAD) Button(onClick = { AdventureMaker.turnTo(adventure.id, before) }, modifier = wide) { again() }
            else FilledTonalButton(onClick = { AdventureMaker.turnTo(adventure.id, before) }, modifier = wide) { again() }
            FilledTonalButton(onClick = { AdventureMaker.turnTo(adventure.id, adventure.pages.first().id) }, modifier = wide) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.quest_restart), modifier = Modifier.padding(start = 8.dp))
            }
        }
        WholeFilm(adventure, page)
        return
    }
    Text(stringResource(R.string.quest_what), style = MaterialTheme.typography.titleMedium, color = color)
    page.choices.forEach { choice ->
        val tried = adventure.page(choice.pageId) != null
        FilledTonalButton(onClick = { AdventureMaker.choose(adventure.id, page.id, choice.text, film) }, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
            Text(choice.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            if (tried) Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.quest_tried), modifier = Modifier.padding(start = 8.dp).size(20.dp))
        }
    }
    OutlinedButton(onClick = { typing = true }, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Icon(Icons.Rounded.Edit, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.quest_else), color = color, modifier = Modifier.weight(1f).padding(start = 8.dp))
    }
    if (typing) OwnChoice("", onDismiss = { typing = false }) { text ->
        typing = false
        AdventureMaker.choose(adventure.id, page.id, text, film)
    }
}

/** The sentences of [page], to pick some of and say what's to become of them; none picked is all of them. */
@Composable
private fun RewriteSheet(adventure: Adventure, page: Page, text: String, busy: Boolean, onDismiss: () -> Unit) {
    val rewrites by AdventureMaker.rewrites.collectAsState()
    val errors by AdventureMaker.errors.collectAsState()
    val done = rewrites[page.id]
    val sentences = remember(text) { PageRewrite.sentences(text) }
    // What's new stays picked, to be gone on with
    var picked by remember(text) {
        mutableStateOf(done?.part?.takeUnless { it.first == 0 && it.last >= text.length - 1 }?.let { new ->
            sentences.indices.filter { sentences[it].first <= new.last && sentences[it].last >= new.first }.takeIf { it.isNotEmpty() }?.let { it.first()..it.last() }
        })
    }
    var wish by rememberSaveable { mutableStateOf("") }
    CardSheetFrame(stringResource(R.string.quest_part), onDismiss = onDismiss, footer = {
        // The sheet's own, which isn't the screen's
        val focus = LocalFocusManager.current
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            else errors[page.id]?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
            OutlinedTextField(
                wish, { wish = it }, label = { Text(stringResource(R.string.tale_wish)) }, placeholder = { Text(stringResource(R.string.quest_part_hint)) },
                maxLines = 3, modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (busy) OutlinedButton(onClick = { AdventureMaker.stop(page.id) }, modifier = Modifier.heightIn(min = 54.dp)) { Text(stringResource(R.string.story_stop)) }
                else if (done != null && done.before.isNotEmpty()) OutlinedButton(onClick = { AdventureMaker.undoRewrite(adventure.id, page.id) }, modifier = Modifier.heightIn(min = 54.dp)) {
                    Icon(Icons.Rounded.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.board_undo), modifier = Modifier.padding(start = 8.dp))
                }
                Button(enabled = !busy && wish.isNotBlank() && sentences.isNotEmpty(), modifier = Modifier.weight(1f).heightIn(min = 54.dp), onClick = {
                    focus.clearFocus()
                    val part = picked?.let { sentences[it.first].first..sentences[it.last].last } ?: text.indices
                    AdventureMaker.rewrite(adventure.id, page.id, part, wish)
                }) { Text(stringResource(if (picked == null) R.string.quest_part_all else R.string.quest_part_go)) }
            }
        }
    }) {
        Text(stringResource(R.string.quest_part_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        sentences.forEachIndexed { i, sentence ->
            val on = picked?.contains(i) == true
            Text(
                text.substring(sentence), style = MaterialTheme.typography.bodyLarge, color = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest)
                    .selectable(selected = on, enabled = !busy) { picked = PageRewrite.pick(picked, i) }.padding(horizontal = 12.dp, vertical = 10.dp)
            )
        }
    }
}

/** Something to do that isn't among the choices. */
@Composable
private fun OwnChoice(idea: String, onDismiss: () -> Unit, onChoose: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(idea) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.quest_what)) },
        text = { OutlinedTextField(text, { text = it }, minLines = 2, maxLines = 5, placeholder = { Text(stringResource(R.string.quest_else_hint)) }, supportingText = { Text(stringResource(R.string.quest_else_then)) }, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { onChoose(text.trim()) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.quest_else_go)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } }
    )
}

/** The pages up to here made one film, or that film to watch. */
@Composable
private fun WholeFilm(adventure: Adventure, page: Page) {
    val joining by FilmJoiner.current.collectAsState()
    val boards by FilmMaker.boards.collectAsState()
    val viewer = LocalMediaViewer.current
    val path = adventure.path(page.id)
    val ready = path.all { p -> boards.any { it.id == p.boardId && it.complete } }
    when {
        joining?.filmId == adventure.id -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
        ready && AdventureMaker.isJoined(adventure, page.id) -> WideButton(Icons.Rounded.PlayArrow, R.string.films_watch) { viewer.openVideo(Uri.fromFile(AdventureMaker.film(adventure.id, page.id))) }
        else -> WideButton(Icons.Rounded.Movie, R.string.quest_film, ready && joining == null) {
            AdventureMaker.join(adventure, page.id) { ok -> if (ok) viewer.openVideo(Uri.fromFile(AdventureMaker.film(adventure.id, page.id))) }
        }
    }
}

@Composable
private fun WideButton(icon: ImageVector, label: Int, enabled: Boolean = true, onClick: () -> Unit) = Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
    Text(stringResource(label), modifier = Modifier.padding(start = 8.dp))
}

/** The pages of the way that was taken, to turn to: also those after the one shown. */
@Composable
private fun Way(adventure: Adventure, page: Page) {
    val path = adventure.way
    val scroll = rememberScrollState()
    val at = path.indexOfFirst { it.id == page.id }
    LaunchedEffect(at, path.size, scroll.maxValue) { if (scroll.maxValue != Int.MAX_VALUE && path.size > 1) scroll.scrollTo(scroll.maxValue * at / (path.size - 1)) }
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        path.forEachIndexed { i, p ->
            FilterChip(selected = p.id == page.id, onClick = { AdventureMaker.turnTo(adventure.id, p.id) }, label = { Text(stringResource(R.string.quest_page, i + 1)) })
        }
    }
}

/** The adventure's name, with the others, the stories, and what can be done with this one behind it. */
@Composable
private fun AdventureMenu(adventure: Adventure, page: Page, adventures: List<Adventure>, storyboards: StoryboardViewModel, film: (String) -> Unit, onNew: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var again by remember { mutableStateOf(false) }
    val navigate = LocalScreenNavigator.current
    val board = AdventureMaker.board(page)
    val busy = board?.making == true || board?.trying == true
    Box(Modifier.padding(horizontal = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { open = true }.padding(vertical = 10.dp, horizontal = 4.dp)) {
            Text(nameOf(adventure), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = stringResource(R.string.quest_all))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            fun then(action: () -> Unit): () -> Unit = {
                open = false
                action()
            }
            DropdownMenuItem(text = { Text(stringResource(R.string.tale_stories)) }, leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null) }, onClick = then { AdventureMaker.show("") })
            adventures.filter { it.id != adventure.id }.forEach { AdventureItem(it, then { AdventureMaker.show(it.id) }) }
            DropdownMenuItem(text = { Text(stringResource(R.string.quest_new)) }, leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) }, onClick = then(onNew))
            HorizontalDivider()
            if (board != null && !busy) {
                DropdownMenuItem(text = { Text(stringResource(R.string.quest_film_again)) }, onClick = then { storyboards.makeAnew(board.id) })
                DropdownMenuItem(text = { Text(stringResource(R.string.tale_in_storyboard)) }, onClick = then {
                    storyboards.openStoryboard(board.id)
                    navigate(MainRoute.Storyboard)
                })
            }
            if (page.written && !busy) DropdownMenuItem(text = { Text(stringResource(R.string.quest_write_again)) }, onClick = then { again = true })
            DropdownMenuItem(
                text = { Text(stringResource(R.string.quest_read_first)) }, onClick = then { AdventureMaker.readFirst(adventure.id, !adventure.readFirst) },
                trailingIcon = if (adventure.readFirst) ({ Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.quest_on)) }) else null
            )
            DropdownMenuItem(text = { Text(stringResource(R.string.people_rename)) }, onClick = then { renaming = true })
            DropdownMenuItem(text = { Text(stringResource(R.string.quest_delete)) }, onClick = then { removing = true })
        }
    }
    if (renaming) TextDialog(stringResource(R.string.people_rename), adventure.title, onDismiss = { renaming = false }) { title ->
        renaming = false
        AdventureMaker.rename(adventure.id, title)
    }
    if (again) ConfirmDialog(
        title = stringResource(R.string.quest_write_again), text = stringResource(R.string.quest_write_again_text), confirmLabel = stringResource(R.string.quest_write_again),
        onConfirm = {
            again = false
            AdventureMaker.writeAgain(adventure.id, page.id, film)
        },
        onDismiss = { again = false }, destructive = true
    )
    if (removing) ConfirmDialog(
        title = stringResource(R.string.quest_delete), text = stringResource(R.string.quest_delete_text), confirmLabel = stringResource(R.string.people_delete),
        onConfirm = {
            removing = false
            AdventureMaker.remove(adventure.id)
        },
        onDismiss = { removing = false }, destructive = true
    )
}

@Composable
private fun nameOf(adventure: Adventure): String = adventure.title.ifBlank { adventure.idea.take(40).ifBlank { stringResource(R.string.quest_new) } }

/** An adventure in a menu. */
@Composable
fun AdventureItem(adventure: Adventure, onClick: () -> Unit) = DropdownMenuItem(
    text = { Text(nameOf(adventure), maxLines = 1, overflow = TextOverflow.Ellipsis) }, leadingIcon = { Icon(Icons.Rounded.Explore, contentDescription = null) }, onClick = onClick
)

/** What a new adventure is about, who's in it and how long it is. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdventureSheet(people: List<PeopleStorage.Person>, storyboards: StoryboardViewModel, onDismiss: () -> Unit) {
    var idea by rememberSaveable { mutableStateOf("") }
    // The hero is the first of them
    var chosen by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var length by rememberSaveable { mutableStateOf(Adventure.LENGTHS[1]) }
    var clips by rememberSaveable { mutableStateOf(2) }
    var readFirst by rememberSaveable { mutableStateOf(true) }
    var loras by remember { mutableStateOf(emptyList<LoraSelection>()) }
    CardSheetFrame(stringResource(R.string.quest_name), onDismiss = onDismiss) {
        OutlinedTextField(
            idea, { idea = it }, minLines = 2, maxLines = 6, modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.tale_idea)) }, placeholder = { Text(stringResource(R.string.quest_idea_hint)) }
        )
        LoraHints(idea, loras, LoraFor.H3) { loras = Loras.put(loras, it) }
        val named = people.filter { it.name.isNotBlank() }
        if (named.isNotEmpty()) {
            Text(stringResource(R.string.quest_starring), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                named.forEach { person ->
                    val on = person.id in chosen
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(76.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (on) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow)
                            .selectable(selected = on) { chosen = if (on) chosen - person.id else chosen + person.id }.padding(6.dp)
                    ) {
                        Face(person.id, person.sex, people, 52.dp)
                        Text(person.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (chosen.firstOrNull() == person.id) stringResource(R.string.quest_hero) else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                    }
                }
            }
        }
        Text(stringResource(R.string.quest_length), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Adventure.LENGTHS.forEach { n -> FilterChip(selected = n == length, onClick = { length = n }, label = { Text("$n") }) }
        }
        Text(stringResource(R.string.quest_clips), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Adventure.CLIPS.forEach { n -> FilterChip(selected = n == clips, onClick = { clips = n }, label = { Text("$n · ${DateUtils.formatElapsedTime((n * (FilmLength.SHORT + FilmLength.LONG) / 2).toLong())}") }) }
        }
        Text(stringResource(R.string.lora_title), style = MaterialTheme.typography.titleSmall)
        LoraButton(loras, LoraFor.H3) { loras = it }
        Row(
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(readFirst, role = Role.Switch) { readFirst = it }.padding(vertical = 4.dp)
        ) {
            Text(stringResource(R.string.quest_read_first), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(checked = readFirst, onCheckedChange = null)
        }
        Text(stringResource(R.string.quest_deadly), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        WideButton(Icons.Rounded.Explore, R.string.quest_begin) {
            onDismiss()
            AdventureMaker.begin(idea, chosen.mapNotNull { id -> named.firstOrNull { it.id == id } }.map { it.name to it.sex }, length, clips, loras, readFirst) { storyboards.makeFilms(listOf(it)) }
        }
    }
}

// The film of a page

/** Plays a page's clips one after another, and stops on the last picture. */
private class PagePlayer(val player: ExoPlayer) {
    var playing by mutableStateOf(false)
    var ended by mutableStateOf(false)
    var shape by mutableStateOf(9f / 16f)
    var failed by mutableStateOf(false)

    fun toggle() {
        if (ended) player.seekTo(0, 0)
        if (playing) player.pause() else player.play()
    }

    /** What's played to the end isn't drawn anew where it's shown next (full screen and back), so its last picture is asked for. */
    fun showLast() {
        if (!ended || player.duration == C.TIME_UNSET) return
        player.pause()
        player.seekTo((player.duration - 60).coerceAtLeast(0))
    }
}

@Composable
private fun rememberPagePlayer(pageId: String, clips: List<File>, onEnded: () -> Unit): PagePlayer {
    val context = LocalContext.current
    val ended by rememberUpdatedState(onEnded)
    val covered = LocalCoveredByMediaViewer.current
    val page = remember(pageId, clips) {
        PagePlayer(ExoPlayer.Builder(context.applicationContext).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            setMediaItems(clips.map { MediaItem.fromUri(Uri.fromFile(it)) })
        })
    }
    DisposableEffect(page) {
        page.player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                page.playing = isPlaying
                if (isPlaying) page.ended = false
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state != Player.STATE_ENDED) return
                page.ended = true
                ended()
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) page.shape = size.width * size.pixelWidthHeightRatio / size.height
            }

            override fun onPlayerError(error: PlaybackException) {
                // Not a reason to be stuck: it can still be read
                page.failed = true
                ended()
            }
        })
        page.player.prepare()
        page.player.playWhenReady = true
        onDispose { page.player.release() }
    }
    LaunchedEffect(covered) { if (covered) page.player.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { page.player.pause() }
    return page
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun PageFilm(page: PagePlayer, modifier: Modifier) {
    val view = LocalView.current
    DisposableEffect(page.playing) {
        view.keepScreenOn = page.playing
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(page) { page.showLast() }
    Box(modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = page::toggle), contentAlignment = Alignment.Center) {
        if (!page.failed) PlayerSurface(player = page.player, surfaceType = SURFACE_TYPE_TEXTURE_VIEW, modifier = Modifier.aspectRatio(page.shape))
        if (!page.playing && !page.failed) Icon(
            if (page.ended) Icons.Rounded.Replay else Icons.Rounded.PlayArrow,
            contentDescription = stringResource(if (page.ended) R.string.quest_replay else R.string.story_play), tint = Color.White,
            modifier = Modifier.size(64.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.4f)).padding(12.dp)
        )
    }
}

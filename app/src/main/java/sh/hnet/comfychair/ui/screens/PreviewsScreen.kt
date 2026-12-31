package sh.hnet.comfychair.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.R
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.LoraSelection
import sh.hnet.comfychair.model.Loras
import sh.hnet.comfychair.model.Preview
import sh.hnet.comfychair.model.PreviewSet
import sh.hnet.comfychair.ui.components.DockTool
import sh.hnet.comfychair.ui.components.DockToolsOf
import sh.hnet.comfychair.ui.components.LocalCoveredByMediaViewer
import sh.hnet.comfychair.ui.components.LocalMediaViewer
import sh.hnet.comfychair.ui.components.cards.CardSheetFrame
import sh.hnet.comfychair.ui.components.cards.ClipSource
import sh.hnet.comfychair.ui.components.cards.ClipTestSheet
import sh.hnet.comfychair.ui.components.cards.LoopingClip
import sh.hnet.comfychair.ui.components.cards.PreviewOptions
import sh.hnet.comfychair.ui.components.cards.PreviewStartSheet
import sh.hnet.comfychair.ui.components.cards.WritingFirst
import sh.hnet.comfychair.ui.components.cards.strengthText
import sh.hnet.comfychair.ui.components.dialogs.ConfirmDialog
import sh.hnet.comfychair.ui.components.generation.ShowMessages
import sh.hnet.comfychair.util.PictureTester
import sh.hnet.comfychair.util.PreviewMaker
import sh.hnet.comfychair.util.PromptHelper
import sh.hnet.comfychair.util.SceneWriter
import sh.hnet.comfychair.util.VideoFrames
import sh.hnet.comfychair.util.WallMaker
import sh.hnet.comfychair.viewmodel.ReferenceToVideoViewModel

/**
 * The tiny previews, playing without sound in a page to scroll through; more are made at its end. A tap has the whole
 * clip made of one, and plays that once it's there. What's used often is at the bottom, within the thumb's reach.
 *
 * The tests have a page like it: previews that differ in one thing, a LoRA or its strength.
 *
 * @param viewModel Has the cards on Create, for new ones
 * @param testing The tests are shown, not the others
 * @param onCards To those cards
 */
@Composable
fun PreviewsScreen(viewModel: ReferenceToVideoViewModel, testing: Boolean = false, onCards: () -> Unit) {
    val context = LocalContext.current
    remember { PreviewMaker.ensureLoaded(context) }
    // Its messages, and its cards should the app have come back right here
    LaunchedEffect(Unit) {
        ConnectionManager.clientOrNull?.let { viewModel.initialize(context, it) }
        viewModel.restoreSaved(context)
    }
    ShowMessages(viewModel)
    val create by viewModel.uiState.collectAsState()
    val writing = SceneWriter.works.collectAsState().value[viewModel.writesFor]
    var starting by remember { mutableStateOf(false) }
    val asked by PreviewMaker.testAsked.collectAsState()
    LaunchedEffect(asked) {
        if (testing && asked) {
            starting = true
            PreviewMaker.askTest(false)
        }
    }
    val every by PreviewMaker.sets.collectAsState()
    val sets = remember(every, testing) { every.filter { it.compared == testing } }
    val openId by (if (testing) PreviewMaker.openTest else PreviewMaker.openId).collectAsState()
    val choice by PreviewMaker.choice.collectAsState()
    val progress by PreviewMaker.progress.collectAsState()
    val viewer = LocalMediaViewer.current
    val set = sets.firstOrNull { it.id == openId } ?: sets.firstOrNull()
    var held by remember { mutableStateOf<String?>(null) }
    var options by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    val frames = remember { mutableStateMapOf<String, ImageBitmap>() }

    fun watch(preview: Preview) = preview.full?.let { viewer.openVideo(Uri.fromFile(PreviewMaker.clip(it))) }
    fun full(preview: Preview) {
        PreviewMaker.makeFull(preview.id)
        Toast.makeText(context, R.string.preview_full_started, Toast.LENGTH_SHORT).show()
    }
    fun tap(preview: Preview) {
        when {
            preview.error != null -> PreviewMaker.again(preview.id)
            !preview.ready -> Unit
            preview.full?.ready == true -> watch(preview)
            preview.full?.making == true -> held = preview.id
            else -> full(preview)
        }
    }

    val written = if (create.boardMode) create.createBoard.cards.isNotEmpty() || create.createBoard.own?.on == true else create.positivePrompt.isNotBlank()
    val ready = create.references.isNotEmpty() || written
    val cards = if (create.boardMode) create.createBoard.cards.map { it.name }.filter { it.isNotBlank() }.joinToString(", ") else ""
    remember { PromptHelper.ensureLoaded(context) }
    val idea by PromptHelper.idea.collectAsState()
    val fromIdea = idea.on
    val able = if (fromIdea) idea.text.isNotBlank() && !remember(idea, create) { viewModel.ideaIsOld(create) } else ready
    fun toCards() {
        starting = false
        onCards()
    }
    fun make(tried: List<LoraSelection>) {
        starting = false
        Toast.makeText(context, R.string.preview_starting, Toast.LENGTH_SHORT).show()
        val board = if (fromIdea) viewModel.ideaBoard() else create.createBoard
        viewModel.makePreviews(if (tried.isEmpty()) null else Loras.compare(board, tried, context.getString(R.string.lora_without), ::strengthText), tried.isNotEmpty(), idea = fromIdea) {}
    }
    // LoRAs are put on the cards, so a test needs those
    if (starting && testing) ClipTestSheet(
        able && (fromIdea || create.boardMode), source = { ClipSource(create, viewModel, cards) }, onDismiss = { starting = false }, onCards = if (fromIdea) null else ::toCards, onMake = ::make
    )
    else if (starting) PreviewStartSheet(able, onDismiss = { starting = false }, onMake = { make(emptyList()) }, onCards = if (fromIdea) null else ::toCards) { ClipSource(create, viewModel, cards) }
    if (set == null) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.Bottom),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().padding(24.dp)
        ) {
            Icon(if (testing) Icons.Rounded.Science else Icons.Rounded.GridView, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
            Text(stringResource(if (testing) R.string.test_title else R.string.preview_title), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(if (testing) R.string.test_none else R.string.preview_none), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (writing != null) WritingFirst(viewModel.writesFor, writing)
            else Button(onClick = { starting = true }, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text(stringResource(if (testing) R.string.test_new else R.string.preview_begin)) }
            if (testing) PreviewKinds(pictures = false, onChange = PictureTester::showPictures) else PreviewPages(WallMaker.Page.CLIPS)
        }
        return
    }
    val grid = remember(set.id) { LazyStaggeredGridState() }
    val shown by rememberUpdatedState(set)
    val goOn by rememberUpdatedState(choice.goOn)
    fun atEnd() {
        if (goOn && !shown.busy) PreviewMaker.more(shown.id)
    }
    // Reached by scrolling there, or by pulling on where there's nothing left to scroll: a short page has its end in sight all along
    LaunchedEffect(grid) {
        snapshotFlow { grid.isScrollInProgress && !grid.canScrollForward && grid.canScrollBackward }.distinctUntilChanged().collect { if (it) atEnd() }
    }
    val enough = with(LocalDensity.current) { 48.dp.toPx() }
    val pull = remember(grid) {
        object : NestedScrollConnection {
            private var pulled = 0f

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                pulled = if (available.y < 0 && consumed.y == 0f) pulled - available.y else 0f
                if (pulled > enough) {
                    pulled = 0f
                    atEnd()
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                pulled = 0f
                return Velocity.Zero
            }
        }
    }
    // All of a set have the same shape: those still to come take that of one that's there
    val shape = set.previews.firstNotNullOfOrNull { frames[it.id] }?.let { it.width.toFloat() / it.height } ?: 1f
    // A quick swipe can reach a busy phone as a press and a release far apart, which a tile takes for a tap
    val swiped = remember { booleanArrayOf(false) }
    val gap = if (choice.across > 2) 4.dp else 6.dp
    // Several LoRAs at several strengths are shown LoRA by LoRA
    val heads = remember(set) { if (set.compared) Loras.headings(set.names, set.loras, set.previews.map { it.source }) else emptyList() }
    // A phone can only play so many at once: those nearest the middle of the page, the others stand still
    val playing by remember(grid) {
        derivedStateOf {
            val info = grid.layoutInfo
            val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.filterNot { it.key.toString().startsWith(HEAD) }.sortedBy { abs(it.offset.y + it.size.height / 2 - middle) }.take(MAX_PLAYING).map { it.key }.toSet()
        }
    }
    Column(Modifier.fillMaxSize()) {
        // The first few are at the bottom, by the thumb; pulling in the room above them counts too
        Box(
            Modifier.weight(1f).fillMaxWidth().noteSwipes(swiped).nestedScroll(pull).scrollable(rememberScrollableState { 0f }, Orientation.Vertical),
            contentAlignment = Alignment.BottomCenter
        ) {
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(choice.across),
                state = grid,
                contentPadding = PaddingValues(gap),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalItemSpacing = gap,
                modifier = Modifier.fillMaxWidth()
            ) {
                set.previews.forEachIndexed { i, preview ->
                    heads.getOrNull(i)?.let { item(key = "$HEAD${preview.id}", span = StaggeredGridItemSpan.FullLine, contentType = HEAD) { TestHeading(it) } }
                    val name = set.names.getOrNull(preview.source).orEmpty().let { if (heads.isEmpty()) it else Loras.underHeading(it, set.loras.getOrNull(preview.source)) }
                    item(key = preview.id) { Tile(set, preview, name, frames, shape, progress, play = preview.id in playing, small = choice.across > 2, onTap = { if (!swiped[0]) tap(preview) }, onHold = { held = preview.id }) }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                if (testing) PreviewKinds(pictures = false, onChange = PictureTester::showPictures) else PreviewPages(WallMaker.Page.CLIPS)
                if (writing != null) WritingFirst(viewModel.writesFor, writing)
                else Text(stringResource(R.string.preview_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (sets.size > 1) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(sets, key = { it.id }) { one ->
                        FilterChip(selected = one.id == set.id, onClick = { PreviewMaker.show(one.id) }, label = { Text(one.title.take(28), maxLines = 1, overflow = TextOverflow.Ellipsis) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(onClick = { PreviewMaker.more(set.id) }, contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(stringResource(R.string.preview_more, set.round(choice.count)), modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }

    // Its own buttons, in the dock
    DockToolsOf {
        DockTool(Icons.Rounded.AutoAwesome, stringResource(if (testing) R.string.test_new else R.string.preview_new)) { if (writing == null) starting = true }
        DockTool(Icons.Rounded.Tune, stringResource(R.string.label_options)) { options = true }
        DockTool(Icons.Rounded.Delete, stringResource(R.string.media_viewer_delete)) { removing = true }
    }

    held?.let { id ->
        val preview = set.previews.firstOrNull { it.id == id }
        if (preview == null) LaunchedEffect(id) { held = null }
        else PreviewSheet(set, preview, frames[id], onDismiss = { held = null }, onWatch = {
            held = null
            watch(preview)
        }, onFull = {
            held = null
            full(preview)
        }, onUse = { lora: LoraSelection ->
            held = null
            if (viewModel.useLora(lora)) Toast.makeText(context, context.getString(R.string.lora_used, Loras.label(lora.name), strengthText(lora.strength)), Toast.LENGTH_SHORT).show()
            else Toast.makeText(context, context.getString(R.string.lora_full, LoraSelection.MAX_CHAIN_LENGTH), Toast.LENGTH_LONG).show()
        }.takeIf { create.boardMode })
    }
    if (options) CardSheetFrame(stringResource(R.string.preview_options), onDismiss = { options = false }) { PreviewOptions(page = true, testing = testing) }
    if (removing) ConfirmDialog(
        title = stringResource(R.string.preview_remove_all),
        text = stringResource(R.string.preview_remove_text),
        confirmLabel = stringResource(R.string.button_delete),
        onConfirm = {
            removing = false
            PreviewMaker.removeSet(set.id)
        },
        onDismiss = { removing = false },
        destructive = true
    )
}

/** Notes in [swiped] whether the last touch moved: a quick swipe can reach a busy phone as a tap. */
internal fun Modifier.noteSwipes(swiped: BooleanArray): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val start = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position
        swiped[0] = false
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.any { (it.position - start).getDistance() > viewConfiguration.touchSlop * 2 }) swiped[0] = true
        } while (event.changes.any { it.pressed })
    }
}

/** Turns a page of clips into its pictures and back. */
@Composable
internal fun PreviewKinds(pictures: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) = SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
    listOf(false to R.string.wall_clips, true to R.string.wall_pictures).forEachIndexed { i, (which, label) ->
        SegmentedButton(selected = pictures == which, onClick = { onChange(which) }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(stringResource(label)) }
    }
}

/** Turns the Previews tab from tiny clips to walls of pictures, or to one scene from many angles. */
@Composable
internal fun PreviewPages(page: WallMaker.Page, modifier: Modifier = Modifier) = SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
    val pages = listOf(WallMaker.Page.CLIPS to R.string.wall_clips, WallMaker.Page.PICTURES to R.string.wall_pictures, WallMaker.Page.ANGLES to R.string.angles_tab)
    pages.forEachIndexed { i, (which, label) ->
        // No tick: beside the wall's buttons there's only room for the names
        SegmentedButton(selected = page == which, onClick = { WallMaker.open(which) }, shape = SegmentedButtonDefaults.itemShape(i, pages.size), icon = {}, contentPadding = PaddingValues(horizontal = 4.dp)) {
            Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Tile(set: PreviewSet, preview: Preview, name: String, frames: MutableMap<String, ImageBitmap>, shape: Float, progress: Pair<String, Float>?, play: Boolean, small: Boolean, onTap: () -> Unit, onHold: () -> Unit) {
    val context = LocalContext.current
    val file = PreviewMaker.clip(preview)
    LaunchedEffect(preview.id, preview.ready) {
        if (preview.ready && preview.id !in frames) {
            withContext(Dispatchers.IO) { runCatching { VideoFrames.firstFrame(context, Uri.fromFile(file), FRAME_PX) }.getOrNull() }?.let { frames[preview.id] = it.asImageBitmap() }
        }
    }
    val frame = frames[preview.id]
    val full = preview.full
    val state = stringResource(
        when {
            preview.error != null -> R.string.preview_failed
            !preview.ready -> R.string.preview_coming
            full?.ready == true -> R.string.preview_full_ready
            full?.making == true -> R.string.preview_full_making
            full?.error != null -> R.string.preview_full_failed
            else -> R.string.preview_one
        }
    )
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio((frame?.let { it.width.toFloat() / it.height } ?: shape).coerceIn(0.4f, 2.5f))
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .semantics { contentDescription = state }
            .combinedClickable(onClick = onTap, onLongClick = onHold)
    ) {
        if (frame != null) Image(frame, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        // The viewer's own player needs the phone's decoders
        if (play && preview.ready && !LocalCoveredByMediaViewer.current) LoopingClip(file, sound = false, modifier = Modifier.fillMaxSize())
        when {
            preview.error != null -> Column(Modifier.align(Alignment.Center).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.Refresh, contentDescription = null)
                Text(preview.error, style = MaterialTheme.typography.labelSmall, maxLines = if (small) 1 else 4, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
            !preview.ready -> Ring(progress?.takeIf { it.first == preview.promptId }?.second, Modifier.align(Alignment.Center))
            full?.making == true -> Label(Modifier.align(Alignment.TopEnd)) {
                Ring(progress?.takeIf { it.first == full.promptId }?.second)
                if (!small) Text(stringResource(R.string.preview_full_making), style = MaterialTheme.typography.labelSmall, color = Color.White)
            }
            full?.ready == true -> Label(Modifier.align(Alignment.TopEnd)) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                if (!small) Text(stringResource(R.string.preview_full_ready), style = MaterialTheme.typography.labelSmall, color = Color.White)
            }
            full?.error != null -> Label(Modifier.align(Alignment.TopEnd)) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                if (!small) Text(stringResource(R.string.preview_full_failed), style = MaterialTheme.typography.labelSmall, color = Color.White)
            }
        }
        if (set.names.size > 1) Text(
            name, style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = if (small) 1 else 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private const val FRAME_PX = 360
private const val MAX_PLAYING = 12

@Composable
private fun Label(modifier: Modifier, content: @Composable () -> Unit) = Row(
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    modifier = modifier.padding(6.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 8.dp, vertical = 4.dp)
) { content() }

/** How far it is; turning while that isn't known. */
@Composable
private fun Ring(done: Float?, modifier: Modifier = Modifier) {
    if (done == null) CircularProgressIndicator(modifier.size(20.dp), strokeWidth = 2.dp)
    else CircularProgressIndicator(progress = { done }, modifier = modifier.size(20.dp), strokeWidth = 2.dp)
}

/** One preview larger, with its sound, and what can be done with it. */
@Composable
private fun PreviewSheet(set: PreviewSet, preview: Preview, frame: ImageBitmap?, onDismiss: () -> Unit, onWatch: () -> Unit, onFull: () -> Unit, onUse: ((LoraSelection) -> Unit)?) {
    val lora = set.loras.getOrNull(preview.source)
    CardSheetFrame(lora?.let { "${Loras.label(it.name)} ${strengthText(it.strength)}" } ?: set.names.getOrNull(preview.source)?.ifBlank { null } ?: set.title, onDismiss) {
        val shape = frame?.let { it.width.toFloat() / it.height }
        if (preview.ready && frame != null && shape != null) Box(Modifier.fillMaxWidth(if (shape < 1f) 0.6f else 1f).align(Alignment.CenterHorizontally).aspectRatio(shape).clip(RoundedCornerShape(12.dp))) {
            Image(frame, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            LoopingClip(PreviewMaker.clip(preview), sound = true, modifier = Modifier.fillMaxSize())
        }
        val full = preview.full
        (full?.error ?: preview.error)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        when {
            preview.error != null -> Wide(Icons.Rounded.Refresh, R.string.button_retry) {
                PreviewMaker.again(preview.id)
                onDismiss()
            }
            !preview.ready -> Unit
            full?.making == true -> Wide(Icons.Rounded.Stop, R.string.preview_full_stop) { PreviewMaker.stopFull(preview.id) }
            full?.ready == true -> {
                Button(onClick = onWatch, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.preview_full_watch)) }
                Wide(Icons.Rounded.Refresh, R.string.preview_full_again, onFull)
            }
            else -> Button(onClick = onFull, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.preview_full_make)) }
        }
        if (lora != null && onUse != null) FilledTonalButton(onClick = { onUse(lora) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.lora_use_at, strengthText(lora.strength)))
        }
        Wide(Icons.Rounded.Add, R.string.preview_more_like) {
            PreviewMaker.moreLike(preview.id)
            onDismiss()
        }
        OutlinedButton(onClick = {
            onDismiss()
            PreviewMaker.remove(preview.id)
        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.button_delete)) }
    }
}

@Composable
private fun Wide(icon: ImageVector, label: Int, onClick: () -> Unit) = FilledTonalButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
    Text(stringResource(label), modifier = Modifier.padding(start = 8.dp))
}

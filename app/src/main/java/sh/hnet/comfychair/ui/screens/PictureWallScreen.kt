package sh.hnet.comfychair.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import sh.hnet.comfychair.R
import sh.hnet.comfychair.cache.GalleryThumbnails
import sh.hnet.comfychair.cache.MediaCache
import sh.hnet.comfychair.cache.MediaCacheKey
import sh.hnet.comfychair.cache.Thumb
import sh.hnet.comfychair.model.LoraFor
import sh.hnet.comfychair.model.Loras
import sh.hnet.comfychair.model.PictureWall
import sh.hnet.comfychair.model.ScreenType
import sh.hnet.comfychair.model.WallPicture
import sh.hnet.comfychair.model.WallPart
import sh.hnet.comfychair.model.WallRow
import sh.hnet.comfychair.repository.GalleryRepository
import sh.hnet.comfychair.storage.PromptHistoryStorage
import sh.hnet.comfychair.ui.components.LocalMediaViewer
import sh.hnet.comfychair.ui.components.cards.LoraButton
import sh.hnet.comfychair.ui.components.cards.PictureHelp
import sh.hnet.comfychair.ui.components.config.singleWorkflowGroup
import sh.hnet.comfychair.ui.components.config.toBottomSheetConfig
import sh.hnet.comfychair.ui.components.dialogs.ConfirmDialog
import sh.hnet.comfychair.ui.components.generation.GenerationOptionsSheet
import sh.hnet.comfychair.ui.components.generation.GenerationScreenEffects
import sh.hnet.comfychair.ui.components.generation.PromptDock
import sh.hnet.comfychair.ui.components.generation.PromptPresetDialogs
import sh.hnet.comfychair.ui.components.generation.RecipeChips
import sh.hnet.comfychair.ui.components.generation.WorkflowIcons
import sh.hnet.comfychair.ui.components.generation.rememberPromptInputState
import sh.hnet.comfychair.ui.components.mediaOrigin
import sh.hnet.comfychair.ui.components.mediaOriginKey
import sh.hnet.comfychair.util.AppErrors
import sh.hnet.comfychair.util.WallMaker
import sh.hnet.comfychair.viewmodel.GenerationViewModel
import sh.hnet.comfychair.viewmodel.MediaViewerItem
import sh.hnet.comfychair.viewmodel.PromptPresetViewModel
import sh.hnet.comfychair.viewmodel.TextToImageViewModel

/** How long a picture is looked at in the viewer before it's made in full */
private const val REST_MS = 600L

/** The wall is to be scrolled to the pictures of [part], just asked for; [fresh] when its prompt has only begun. */
private class Jump(val part: String, val fresh: Boolean)

/**
 * A wall of pictures that goes on for as long as one scrolls: each is made in full, with the workflow, the size and the
 * prompt of the image screen in Create. The prompt stays under it: changed and sent again, the wall goes on with the new
 * one below a line that says so. A tap opens a picture, holding one keeps it in the Gallery.
 */
@Composable
fun PictureWallScreen(generationViewModel: GenerationViewModel, viewModel: TextToImageViewModel, presetViewModel: PromptPresetViewModel = viewModel()) {
    val context = LocalContext.current
    remember { WallMaker.ensureLoaded(context) }
    val walls by WallMaker.walls.collectAsState()
    val openId by WallMaker.openId.collectAsState()
    val across by WallMaker.across.collectAsState()
    val going by WallMaker.going.collectAsState()
    val problem by WallMaker.problem.collectAsState()
    // A new wall is being described
    var writing by rememberSaveable { mutableStateOf(false) }
    val open = walls.firstOrNull { it.id == openId } ?: walls.firstOrNull()
    val wall = open.takeIf { !writing }
    var removing by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }
    var jump by remember { mutableStateOf<Jump?>(null) }
    val size by WallMaker.size.collectAsState()
    val rows = remember(open) { open?.rows().orEmpty() }
    // Opens where the last prompt begins, and stays where it was left
    val grid = rememberSaveable(open?.id, saver = LazyStaggeredGridState.Saver) { LazyStaggeredGridState(rows.indexOfLast { it is WallRow.Head }.coerceAtLeast(0)) }

    val state by viewModel.uiState.collectAsState()
    val presets by presetViewModel.uiState.collectAsState()
    GenerationScreenEffects(viewModel, generationViewModel, presetViewModel, ScreenType.TEXT_TO_IMAGE, TextToImageViewModel.OWNER_ID)
    val promptInput = rememberPromptInputState()

    // Only while it's looked at
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                WallMaker.watch(true)
                awaitCancellation()
            } finally {
                WallMaker.watch(false)
            }
        }
    }
    BackHandler(enabled = writing && open != null) { writing = false }

    fun make() {
        val prompt = if (state.capabilities.hasPositivePrompt) state.positivePrompt else state.selectedWorkflow
        val workflow = viewModel.prepareWall() ?: return AppErrors.report(context, R.string.error_failed_load_workflow)
        val last = wall?.parts?.last()?.id
        val part = WallMaker.make(prompt, if (state.capabilities.hasNegativePrompt) state.negativePrompt.trim() else "", workflow, fresh = wall == null) ?: return AppErrors.report(context, R.string.wall_no_seed)
        if (wall != null) jump = Jump(part.id, fresh = part.id != last)
        writing = false
        if (state.capabilities.hasPositivePrompt) PromptHistoryStorage(context).record(prompt, TextToImageViewModel.OWNER_ID)
    }

    Column(Modifier.fillMaxSize()) {
        if (wall != null) Wall(
            rows, grid, across, jump, onJumped = { if (jump === it) jump = null },
            inBar = { !state.capabilities.hasPositivePrompt || it.prompt == state.positivePrompt && (!state.capabilities.hasNegativePrompt || it.negative == state.negativePrompt.trim()) },
            onUse = {
                viewModel.onPositivePromptChange(it.prompt)
                if (state.capabilities.hasNegativePrompt) viewModel.onNegativePromptChange(it.negative)
                presetViewModel.clearActivePreset()
            },
            Modifier.weight(1f)
        ) else Column(
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp)
        ) {
            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
            Text(stringResource(R.string.wall_title), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(if (size > 0) R.string.wall_intro_small else R.string.wall_intro), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.wall_hint), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                val trouble = problem
                if (wall != null && trouble != null) Row(
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        trouble, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(onClick = { WallMaker.setGoing(true) }, contentPadding = PaddingValues(horizontal = 14.dp)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(stringResource(R.string.button_retry), modifier = Modifier.padding(start = 6.dp))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    PreviewPages(WallMaker.Page.PICTURES, Modifier.weight(1f))
                    if (wall != null) {
                        IconButton(onClick = { WallMaker.setGoing(!going) }) {
                            Icon(if (going) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = stringResource(if (going) R.string.wall_pause else R.string.wall_go_on))
                        }
                        IconButton(onClick = { WallMaker.setAcross(WallMaker.ACROSS[(WallMaker.ACROSS.indexOf(across) + 1) % WallMaker.ACROSS.size]) }) {
                            Icon(Icons.Rounded.GridView, contentDescription = stringResource(R.string.wall_across, across))
                        }
                    }
                    WallMenu(
                        walls, wall?.id, size,
                        onNew = { writing = true },
                        onOpen = {
                            writing = false
                            WallMaker.show(it)
                        },
                        onRemove = { removing = true }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        PromptDock(
                            state = state,
                            onPositiveChange = viewModel::onPositivePromptChange,
                            onNegativeChange = viewModel::onNegativePromptChange,
                            preview = null,
                            presetViewModel = presetViewModel,
                            presetUiState = presets,
                            spellCheckEnabled = promptInput.spellCheckEnabled,
                            generateEnabled = viewModel.hasValidConfiguration(),
                            onGenerate = ::make,
                            onLoras = viewModel::onLorasChange
                        )
                    }
                    if (wall != null) FilledIconButton(onClick = ::make, enabled = viewModel.hasValidConfiguration(), modifier = Modifier.padding(end = 12.dp).size(52.dp)) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = stringResource(R.string.wall_send))
                    }
                }
                PictureHelp(state, viewModel, Modifier.padding(horizontal = 12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(end = 8.dp)) {
                    Box(Modifier.weight(1f)) {
                        RecipeChips(state, viewModel, WorkflowIcons.default, singleWorkflowGroup(state.availableWorkflows, viewModel::onWorkflowChange))
                    }
                    if (state.capabilities.hasLora) LoraButton(
                        state.loraChain, Loras.guess(state.selectedWorkflow + " " + state.selectedCheckpoint + " " + state.selectedUnet).takeIf { it != LoraFor.UNCLEAR } ?: LoraFor.PICTURES,
                        Modifier.padding(start = 4.dp).widthIn(max = 128.dp), viewModel::onLorasChange
                    )
                    IconButton(onClick = { options = true }) { Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.label_options)) }
                }
                if (wall == null) Button(
                    onClick = ::make, enabled = viewModel.hasValidConfiguration(),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).height(52.dp)
                ) { Text(stringResource(R.string.wall_make)) }
            }
        }
    }

    GenerationOptionsSheet(visible = options, onDismiss = { options = false }, viewModel = viewModel, state = state) { callbacks -> state.toBottomSheetConfig(callbacks) }
    PromptPresetDialogs(presetViewModel, presets, state.positivePrompt)
    if (removing && wall != null) ConfirmDialog(
        title = stringResource(R.string.wall_remove),
        text = stringResource(R.string.wall_remove_text),
        confirmLabel = stringResource(R.string.button_delete),
        onConfirm = {
            removing = false
            WallMaker.remove(wall.id)
        },
        onDismiss = { removing = false },
        destructive = true
    )
}

/** How large the pictures are at first ([size]), and another wall: a new one, or one of those there are ([openId] is on screen). */
@Composable
private fun WallMenu(walls: List<PictureWall>, openId: String?, size: Double, onNew: () -> Unit, onOpen: (String) -> Unit, onRemove: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    fun close(then: () -> Unit) {
        open = false
        then()
    }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.button_more_options)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.widthIn(max = 300.dp)) {
            WallMaker.SIZES.zip(listOf(R.string.wall_small, R.string.wall_tiny, R.string.wall_large)).forEach { (one, label) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    leadingIcon = { RadioButton(selected = one == size, onClick = null) },
                    onClick = { close { WallMaker.setSize(one) } }
                )
            }
            if (openId != null || walls.isNotEmpty()) HorizontalDivider()
            // Alone and on screen, it needn't be chosen
            if (walls.any { it.id != openId }) {
                walls.forEach { wall ->
                    DropdownMenuItem(
                        text = { Text(wall.prompt, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(if (wall.id == openId) Icons.Rounded.Check else Icons.Rounded.PhotoLibrary, contentDescription = null) },
                        onClick = { close { onOpen(wall.id) } }
                    )
                }
                if (openId != null) HorizontalDivider()
            }
            if (openId != null) {
                DropdownMenuItem(text = { Text(stringResource(R.string.wall_new)) }, leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) }, onClick = { close(onNew) })
                DropdownMenuItem(text = { Text(stringResource(R.string.wall_remove)) }, leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) }, onClick = { close(onRemove) })
            }
        }
    }
}

/**
 * The pictures of a wall under the prompts they're of ([rows]), and more of them as its end comes near.
 *
 * @param inBar Whether that's what is written now
 * @param onUse Writes a prompt of the wall there again
 */
@Composable
private fun Wall(
    rows: List<WallRow>, grid: LazyStaggeredGridState, across: Int, jump: Jump?, onJumped: (Jump) -> Unit,
    inBar: (WallPart) -> Boolean, onUse: (WallPart) -> Unit, modifier: Modifier
) {
    val context = LocalContext.current
    val viewer = LocalMediaViewer.current
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(rows)
    val swiped = remember { booleanArrayOf(false) }
    // All of a prompt have the same shape: those to come take that of the last one seen
    val shapes = remember(grid) { mutableStateMapOf<String, Float>() }
    var shape by remember(grid) { mutableFloatStateOf(1f) }
    val gap = if (across > 2) 4.dp else 6.dp

    // Looked at in the viewer: made in full, if it isn't
    var resting by remember { mutableStateOf<Job?>(null) }
    fun open(picture: WallPicture) {
        WallMaker.grow(picture.id)
        val ready = latest.mapNotNull { (it as? WallRow.One)?.picture }.filter { !it.making }
        viewer.openGallery(
            ready.map { MediaViewerItem(it.promptId.orEmpty(), it.file.orEmpty(), it.folder, it.type, isVideo = false) },
            ready.indexOfFirst { it.id == picture.id }.coerceAtLeast(0),
            // The Undo of the last deletion would be offered in the Gallery, which isn't what's under the viewer
            onClosed = {
                resting?.cancel()
                GalleryRepository.getInstance().commitPendingDeletion()
            },
            onPage = { item ->
                val now = WallMaker.ofJob(item.promptId)?.id
                resting?.cancel()
                // Not each one that's swiped past
                resting = scope.launch {
                    delay(REST_MS)
                    now?.let(WallMaker::grow)
                }
                val at = latest.indexOfFirst { it is WallRow.One && it.picture.id == now }
                if (at >= 0 && grid.layoutInfo.visibleItemsInfo.none { it.index == at }) scope.launch { grid.scrollToItem(at) }
            }
        )
    }

    LaunchedEffect(jump) {
        if (jump == null) return@LaunchedEffect
        val follow = launch {
            val head = snapshotFlow { latest.indexOfFirst { it is WallRow.Head && it.part.id == jump.part } }.first { it >= 0 }
            if (!jump.fresh) return@launch grid.scrollToItem(latest.lastIndex)
            // The new prompt goes up as its pictures come in under it, until it's at the top
            snapshotFlow { grid.layoutInfo.totalItemsCount }
                .takeWhile { it <= head || grid.firstVisibleItemIndex < head }
                .collect { if (it > head) grid.scrollToItem(head) }
        }
        // Not against the finger
        val drag = launch {
            grid.interactionSource.interactions.first { it is DragInteraction.Start }
            follow.cancel()
        }
        follow.join()
        drag.cancel()
        onJumped(jump)
    }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val px = with(LocalDensity.current) { (maxWidth / across).roundToPx() }
        LaunchedEffect(grid, across) {
            snapshotFlow { grid.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: -1 }.collect { last ->
                WallMaker.want(latest.take(last + 1).count { it is WallRow.One } + WallMaker.AHEAD)
            }
        }
        // The next ones are fetched before they're scrolled to
        LaunchedEffect(grid, px) {
            snapshotFlow {
                val last = grid.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: -1
                latest.drop(last + 1).take(WallMaker.AHEAD).mapNotNull { (it as? WallRow.One)?.picture }.filter { !it.making }
            }.conflate().collect { next -> next.forEach { GalleryThumbnails.load(it.source(), px) } }
        }
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Fixed(across),
            state = grid,
            contentPadding = PaddingValues(gap),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalItemSpacing = gap,
            modifier = Modifier.fillMaxSize().noteSwipes(swiped)
        ) {
            items(
                rows, key = { it.id }, contentType = { it is WallRow.Head },
                span = { if (it is WallRow.Head) StaggeredGridItemSpan.FullLine else StaggeredGridItemSpan.SingleLane }
            ) { row ->
                when (row) {
                    is WallRow.Head -> PartHead(row.part, if (inBar(row.part)) null else ({ onUse(row.part) }))
                    is WallRow.One -> {
                        val picture = row.picture
                        WallTile(picture, px, shapes[picture.part] ?: shape, onShape = {
                            shapes[picture.part] = it
                            shape = it
                        }, onTap = { if (!swiped[0]) open(picture) }, onHold = {
                            picture.promptId?.let { AppErrors.notify(context, if (WallMaker.keep(it)) R.string.wall_kept else R.string.wall_unkept) }
                        })
                    }
                }
            }
        }
    }
}

/** Where a prompt begins: written out between two lines. A tap shows all of a long one, [onUse] writes it in the bar again. */
@Composable
private fun PartHead(part: WallPart, onUse: (() -> Unit)?) {
    var whole by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.primary)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { whole = !whole }) {
            Column(Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 8.dp)) {
                Text(part.prompt, style = MaterialTheme.typography.bodyMedium, maxLines = if (whole) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis)
                if (part.negative.isNotEmpty()) Text(
                    stringResource(R.string.prompt_negative_line, part.negative), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (whole) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis
                )
            }
            if (onUse != null) IconButton(onClick = onUse) { Icon(Icons.Rounded.EditNote, contentDescription = stringResource(R.string.wall_use), tint = MaterialTheme.colorScheme.primary) }
        }
        HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.primary)
    }
}

private fun WallPicture.source() = GalleryThumbnails.Source(MediaCacheKey(promptId.orEmpty(), file.orEmpty()), false, folder, type)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WallTile(picture: WallPicture, px: Int, shape: Float, onShape: (Float) -> Unit, onTap: () -> Unit, onHold: () -> Unit) {
    val source = picture.source()
    var retry by remember(picture.id) { mutableIntStateOf(0) }
    val thumb by produceState(if (picture.making) null else GalleryThumbnails.peekAny(source.key), picture.file, px, MediaCache.generation, MediaCache.reconnections, retry) {
        if (!picture.making) value = GalleryThumbnails.load(source, px)
    }
    val bitmap = (thumb as? Thumb.Image)?.bitmap
    val own = bitmap?.let { it.width.toFloat() / it.height }
    LaunchedEffect(own) { own?.let(onShape) }
    val lost = !picture.making && thumb != null && bitmap == null
    val says = stringResource(if (picture.making) R.string.wall_coming else if (lost) R.string.wall_lost else if (picture.growing) R.string.wall_growing else if (picture.kept) R.string.wall_one_kept else R.string.wall_one)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio((own ?: shape).coerceIn(0.4f, 2.5f))
            .mediaOrigin(if (picture.making) null else mediaOriginKey(source.key.promptId, source.key.filename), corner = 12.dp, still = bitmap)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .semantics { contentDescription = says }
            .then(
                if (picture.making) Modifier
                else if (lost) Modifier.clickable { retry++ }
                else Modifier.combinedClickable(onClick = onTap, onLongClick = onHold)
            )
    ) {
        if (bitmap != null) Image(remember(bitmap) { bitmap.asImageBitmap() }, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else if (lost) Icon(Icons.Rounded.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        else CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        if (picture.growing) CircularProgressIndicator(
            color = Color.White, strokeWidth = 2.dp,
            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(5.dp).size(16.dp)
        )
        if (picture.kept) Icon(
            Icons.Rounded.Favorite, contentDescription = null, tint = Color.White,
            modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(5.dp).size(16.dp)
        )
    }
}

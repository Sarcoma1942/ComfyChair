package sh.hnet.comfychair.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import sh.hnet.comfychair.ui.components.cards.LoraButton
import sh.hnet.comfychair.model.Loras
import sh.hnet.comfychair.model.LoraFor
import sh.hnet.comfychair.R
import sh.hnet.comfychair.cache.GalleryThumbnails
import sh.hnet.comfychair.cache.MediaCache
import sh.hnet.comfychair.cache.MediaCacheKey
import sh.hnet.comfychair.cache.Thumb
import sh.hnet.comfychair.model.ScreenType
import sh.hnet.comfychair.model.WallPicture
import sh.hnet.comfychair.repository.GalleryRepository
import sh.hnet.comfychair.storage.PromptHistoryStorage
import sh.hnet.comfychair.ui.components.DockTool
import sh.hnet.comfychair.ui.components.DockToolsOf
import sh.hnet.comfychair.ui.components.LocalMediaViewer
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

/** How many pictures are made ahead of the last one in sight, so scrolling on finds them there */
private const val AHEAD = 12

/**
 * A wall of pictures that goes on for as long as one scrolls: each is made in full, with the workflow, the size and the
 * prompt of the image screen in Create. A tap opens a picture, holding one keeps it in the Gallery.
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
    val wall = walls.firstOrNull { it.id == openId } ?: walls.firstOrNull()
    var writing by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }
    val composing = writing || wall == null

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
    BackHandler(enabled = writing && wall != null) { writing = false }

    fun start() {
        val prompt = if (state.capabilities.hasPositivePrompt) state.positivePrompt else state.selectedWorkflow
        val workflow = viewModel.prepareWall()
        when {
            workflow == null -> AppErrors.report(context, R.string.error_failed_load_workflow)
            !WallMaker.start(prompt, workflow) -> AppErrors.report(context, R.string.wall_no_seed)
            else -> {
                writing = false
                if (state.capabilities.hasPositivePrompt) PromptHistoryStorage(context).record(prompt, TextToImageViewModel.OWNER_ID)
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (wall != null) Wall(wall.id, wall.pictures, across, Modifier.weight(1f))
        else Column(
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp)
        ) {
            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
            Text(stringResource(R.string.wall_title), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.wall_intro), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                PreviewKinds(pictures = true, Modifier.padding(horizontal = 12.dp))
                if (composing) {
                    PromptDock(
                        state = state,
                        onPositiveChange = viewModel::onPositivePromptChange,
                        onNegativeChange = viewModel::onNegativePromptChange,
                        preview = null,
                        presetViewModel = presetViewModel,
                        presetUiState = presets,
                        spellCheckEnabled = promptInput.spellCheckEnabled,
                        generateEnabled = viewModel.hasValidConfiguration(),
                        onGenerate = ::start
                    )
                    RecipeChips(state, viewModel, WorkflowIcons.default, singleWorkflowGroup(state.availableWorkflows, viewModel::onWorkflowChange))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        Button(onClick = ::start, enabled = viewModel.hasValidConfiguration(), modifier = Modifier.weight(1f).height(52.dp)) { Text(stringResource(R.string.wall_make)) }
                        if (state.capabilities.hasLora) LoraButton(
                            state.loraChain, Loras.guess(state.selectedWorkflow + " " + state.selectedCheckpoint + " " + state.selectedUnet).takeIf { it != LoraFor.UNCLEAR } ?: LoraFor.PICTURES,
                            Modifier.weight(1f).height(52.dp), viewModel::onLorasChange
                        )
                        FilledTonalButton(onClick = { options = true }, contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.height(52.dp)) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(20.dp))
                            Text(stringResource(R.string.label_options), modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                } else if (wall != null) {
                    if (walls.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(walls, key = { it.id }) { one ->
                            FilterChip(selected = one.id == wall.id, onClick = { WallMaker.show(one.id) }, label = { Text(one.prompt.take(24), maxLines = 1, overflow = TextOverflow.Ellipsis) })
                        }
                    }
                    val trouble = problem
                    Row(
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(wall.prompt, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                trouble ?: stringResource(R.string.wall_hint), style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis,
                                color = if (trouble != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val runs = going && trouble == null
                        FilledTonalButton(onClick = { WallMaker.setGoing(!runs) }, contentPadding = PaddingValues(horizontal = 14.dp)) {
                            Icon(if (trouble != null) Icons.Rounded.Refresh else if (runs) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Text(stringResource(if (trouble != null) R.string.button_retry else if (runs) R.string.wall_pause else R.string.wall_go_on), modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }
            }
        }
    }

    // Only once there's a wall: buttons put there empty wouldn't fill up later
    if (wall != null) DockToolsOf {
        DockTool(Icons.Rounded.AutoAwesome, stringResource(R.string.preview_new), active = writing) { writing = !writing }
        DockTool(Icons.Rounded.GridView, stringResource(R.string.wall_across, across)) {
            WallMaker.setAcross(WallMaker.ACROSS[(WallMaker.ACROSS.indexOf(across) + 1) % WallMaker.ACROSS.size])
        }
        DockTool(Icons.Rounded.Delete, stringResource(R.string.media_viewer_delete)) { removing = true }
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

/** The pictures of the wall [id], and more of them as its end comes near. */
@Composable
private fun Wall(id: String, pictures: List<WallPicture>, across: Int, modifier: Modifier) {
    val context = LocalContext.current
    val viewer = LocalMediaViewer.current
    val scope = rememberCoroutineScope()
    val grid = remember(id) { LazyStaggeredGridState() }
    val latest by rememberUpdatedState(pictures)
    val swiped = remember { booleanArrayOf(false) }
    // All of a wall have the same shape: those to come take that of the last one seen
    var shape by remember(id) { mutableFloatStateOf(1f) }
    val gap = if (across > 2) 4.dp else 6.dp

    fun open(picture: WallPicture) {
        val ready = latest.filter { !it.making }
        viewer.openGallery(
            ready.map { MediaViewerItem(it.promptId.orEmpty(), it.file.orEmpty(), it.folder, it.type, isVideo = false) },
            ready.indexOfFirst { it.id == picture.id }.coerceAtLeast(0),
            // The Undo of the last deletion would be offered in the Gallery, which isn't what's under the viewer
            onClosed = { GalleryRepository.getInstance().commitPendingDeletion() },
            onPage = { item ->
                val at = latest.indexOfFirst { it.promptId == item.promptId }
                if (at >= 0 && grid.layoutInfo.visibleItemsInfo.none { it.index == at }) scope.launch { grid.scrollToItem(at) }
            }
        )
    }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val px = with(LocalDensity.current) { (maxWidth / across).roundToPx() }
        LaunchedEffect(grid, across) {
            snapshotFlow { grid.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: -1 }.collect { WallMaker.want(it + 1 + AHEAD) }
        }
        // The next ones are fetched before they're scrolled to
        LaunchedEffect(grid, px) {
            snapshotFlow {
                val last = grid.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: -1
                latest.drop(last + 1).take(AHEAD).filter { !it.making }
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
            items(pictures, key = { it.id }) { picture ->
                WallTile(picture, px, shape, onShape = { shape = it }, onTap = { if (!swiped[0]) open(picture) }, onHold = {
                    picture.promptId?.let { AppErrors.notify(context, if (WallMaker.keep(it)) R.string.wall_kept else R.string.wall_unkept) }
                })
            }
        }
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
    val says = stringResource(if (picture.making) R.string.wall_coming else if (lost) R.string.wall_lost else if (picture.kept) R.string.wall_one_kept else R.string.wall_one)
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
        if (picture.kept) Icon(
            Icons.Rounded.Favorite, contentDescription = null, tint = Color.White,
            modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(5.dp).size(16.dp)
        )
    }
}

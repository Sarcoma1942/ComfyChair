package sh.hnet.comfychair.ui.screens

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import sh.hnet.comfychair.R
import sh.hnet.comfychair.cache.GalleryThumbnails
import sh.hnet.comfychair.cache.MediaCache
import sh.hnet.comfychair.cache.MediaCacheKey
import sh.hnet.comfychair.cache.Thumb
import sh.hnet.comfychair.model.LoraFor
import sh.hnet.comfychair.model.LoraSelection
import sh.hnet.comfychair.model.Loras
import sh.hnet.comfychair.model.PictureTest
import sh.hnet.comfychair.model.ScreenType
import sh.hnet.comfychair.model.TestPicture
import sh.hnet.comfychair.repository.GalleryRepository
import sh.hnet.comfychair.storage.PromptHistoryStorage
import sh.hnet.comfychair.ui.components.DockTool
import sh.hnet.comfychair.ui.components.DockToolsOf
import sh.hnet.comfychair.ui.components.LocalMediaViewer
import sh.hnet.comfychair.ui.components.cards.CardSheetFrame
import sh.hnet.comfychair.ui.components.cards.LoraChip
import sh.hnet.comfychair.ui.components.cards.LoraFiles
import sh.hnet.comfychair.ui.components.cards.LoraSheet
import sh.hnet.comfychair.ui.components.cards.LoraShelf
import sh.hnet.comfychair.ui.components.cards.PictureHelp
import sh.hnet.comfychair.ui.components.cards.TestStartSheet
import sh.hnet.comfychair.ui.components.cards.WordCount
import sh.hnet.comfychair.ui.components.cards.promptKindOf
import sh.hnet.comfychair.ui.components.cards.loraToUse
import sh.hnet.comfychair.ui.components.cards.rememberLoras
import sh.hnet.comfychair.ui.components.cards.strengthText
import sh.hnet.comfychair.ui.components.config.singleWorkflowGroup
import sh.hnet.comfychair.ui.components.config.toBottomSheetConfig
import sh.hnet.comfychair.ui.components.dialogs.ConfirmDialog
import sh.hnet.comfychair.ui.components.generation.GenerationOptionsSheet
import sh.hnet.comfychair.ui.components.generation.GenerationScreenEffects
import sh.hnet.comfychair.ui.components.generation.RecipeChips
import sh.hnet.comfychair.ui.components.generation.WorkflowIcons
import sh.hnet.comfychair.ui.components.mediaOrigin
import sh.hnet.comfychair.ui.components.mediaOriginKey
import sh.hnet.comfychair.util.AppErrors
import sh.hnet.comfychair.util.FilmMaker
import sh.hnet.comfychair.util.PictureTester
import sh.hnet.comfychair.util.PreviewMaker
import sh.hnet.comfychair.util.WallMaker
import sh.hnet.comfychair.viewmodel.GenerationViewModel
import sh.hnet.comfychair.viewmodel.MediaViewerItem
import sh.hnet.comfychair.viewmodel.PromptPresetViewModel
import sh.hnet.comfychair.viewmodel.ReferenceToVideoViewModel
import sh.hnet.comfychair.viewmodel.TextToImageUiState
import sh.hnet.comfychair.viewmodel.TextToImageViewModel
import sh.hnet.comfychair.ui.components.cards.LoraHints

/** Where LoRAs are tried out: on tiny clips of the cards, or on pictures. */
@Composable
fun TestScreen(generationViewModel: GenerationViewModel, clips: ReferenceToVideoViewModel, images: TextToImageViewModel, onCards: () -> Unit) {
    val context = LocalContext.current
    remember { PictureTester.ensureLoaded(context) }
    val pictures by PictureTester.pictures.collectAsState()
    val asked by PreviewMaker.testAsked.collectAsState()
    // Asked for from the cards
    LaunchedEffect(asked) { if (asked) PictureTester.showPictures(false) }
    if (pictures && !asked) PictureTestScreen(generationViewModel, images)
    else PreviewsScreen(clips, testing = true, onCards = onCards)
}

/**
 * The same picture with one LoRA and with another, or with one at several strengths: made in full, with the prompt, the
 * workflow and the size of the image screen in Create, whose own LoRAs stay on. A tap opens a picture, holding one says
 * what can be done with it.
 */
@Composable
private fun PictureTestScreen(generationViewModel: GenerationViewModel, viewModel: TextToImageViewModel, presetViewModel: PromptPresetViewModel = viewModel()) {
    val context = LocalContext.current
    val tests by PictureTester.tests.collectAsState()
    val openId by PictureTester.openId.collectAsState()
    val across by PictureTester.across.collectAsState()
    val test = tests.firstOrNull { it.id == openId } ?: tests.firstOrNull()
    var starting by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf<String?>(null) }
    GenerationScreenEffects(viewModel, generationViewModel, presetViewModel, ScreenType.TEXT_TO_IMAGE, TextToImageViewModel.OWNER_ID)

    if (starting) PictureTestSheet(viewModel, onDismiss = { starting = false })
    if (test == null) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.Bottom),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().padding(24.dp)
        ) {
            Icon(Icons.Rounded.Science, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
            Text(stringResource(R.string.test_title), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.test_none_pictures), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = { starting = true }, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text(stringResource(R.string.test_new)) }
            PreviewKinds(pictures = true, onChange = PictureTester::showPictures)
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        TestPictures(test, across, onHold = { held = it }, Modifier.weight(1f))
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                PreviewKinds(pictures = true, onChange = PictureTester::showPictures)
                Text(test.prompt, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (test.always.isNotEmpty()) Always(test.always)
                Text(stringResource(R.string.test_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (tests.size > 1) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(tests, key = { it.id }) { one ->
                        FilterChip(selected = one.id == test.id, onClick = { PictureTester.show(one.id) }, label = { Text(one.title.take(28), maxLines = 1, overflow = TextOverflow.Ellipsis) })
                    }
                }
                Button(onClick = { PictureTester.more(test.id) }, contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.preview_more, test.names.size), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
    DockToolsOf {
        DockTool(Icons.Rounded.AutoAwesome, stringResource(R.string.test_new)) { starting = true }
        DockTool(Icons.Rounded.GridView, stringResource(R.string.wall_across, across)) {
            PictureTester.setAcross(WallMaker.ACROSS[(WallMaker.ACROSS.indexOf(across) + 1) % WallMaker.ACROSS.size])
        }
        DockTool(Icons.Rounded.Delete, stringResource(R.string.media_viewer_delete)) { removing = true }
    }
    held?.let { id ->
        val picture = test.pictures.firstOrNull { it.id == id }
        if (picture == null) LaunchedEffect(id) { held = null }
        else TestPictureSheet(test, picture, onDismiss = { held = null }, onUse = { lora ->
            held = null
            Toast.makeText(
                context, if (viewModel.useLora(lora)) context.getString(R.string.test_used, Loras.label(lora.name), strengthText(lora.strength))
                else context.getString(R.string.lora_full, LoraSelection.MAX_CHAIN_LENGTH), Toast.LENGTH_LONG
            ).show()
        })
    }
    if (removing) ConfirmDialog(
        title = stringResource(R.string.test_remove),
        text = stringResource(R.string.test_remove_text),
        confirmLabel = stringResource(R.string.button_delete),
        onConfirm = {
            removing = false
            PictureTester.remove(test.id)
        },
        onDismiss = { removing = false },
        destructive = true
    )
}

/** Says that [loras] are in every picture. */
@Composable
private fun Always(loras: List<LoraSelection>) = Text(
    stringResource(R.string.test_always, loras.joinToString(", ") { "${Loras.label(it.name)} ${strengthText(it.strength)}" }),
    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 2, overflow = TextOverflow.Ellipsis
)

/** What's to be tested, and on which picture. */
@Composable
private fun PictureTestSheet(viewModel: TextToImageViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()
    val without = stringResource(R.string.lora_without)
    val takes = state.capabilities.hasLora

    fun make(tried: List<LoraSelection>) {
        val tries = Loras.tries(state.loraChain, tried, without, ::strengthText)
        val workflows = tries.mapNotNull { viewModel.prepareWall(it.chain) }
        if (workflows.size < tries.size) return AppErrors.report(context, R.string.error_failed_load_workflow)
        val prompt = if (state.capabilities.hasPositivePrompt) state.positivePrompt else state.selectedWorkflow
        val test = PictureTest(
            FilmMaker.newId(), tried.map { Loras.label(it.name) }.distinct().joinToString(", "), prompt,
            tries.map { it.name }, tries.map { it.lora }, Loras.always(state.loraChain, tried)
        )
        if (!PictureTester.start(test, workflows)) return AppErrors.report(context, R.string.wall_no_seed)
        if (state.capabilities.hasPositivePrompt) PromptHistoryStorage(context).record(prompt, TextToImageViewModel.OWNER_ID)
        onDismiss()
    }

    val wanted = Loras.guess(state.selectedWorkflow + " " + state.selectedCheckpoint + " " + state.selectedUnet).takeIf { it != LoraFor.UNCLEAR } ?: LoraFor.PICTURES
    val shelf = rememberLoras(wanted)
    var options by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf<String?>(null) }
    TestStartSheet(wanted, pictures = true, onDismiss, footer = { tried ->
        Button(onClick = { make(tried) }, enabled = tried.isNotEmpty() && takes && viewModel.hasValidConfiguration(), modifier = Modifier.fillMaxWidth()) {
            Text(if (tried.isEmpty()) stringResource(R.string.test_title) else pluralStringResource(R.plurals.test_make_pictures, tried.size + 1, tried.size + 1))
        }
    }, below = { tried ->
        // Its own pictures only have it as it's tested
        state.loraChain.filter { Loras.has(tried, it.name) }.ifEmpty { null }?.let { both ->
            Text(stringResource(R.string.test_always_tested, both.joinToString(", ") { Loras.label(it.name) }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
    }) {
        val kind = promptKindOf(state)
        if (state.capabilities.hasPositivePrompt) OutlinedTextField(
            state.positivePrompt, viewModel::onPositivePromptChange, label = { Text(stringResource(R.string.hint_prompt)) }, supportingText = { WordCount(state.positivePrompt, kind) },
            minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth()
        )
        PictureHelp(state, viewModel)
        if (state.capabilities.hasNegativePrompt) OutlinedTextField(
            state.negativePrompt, viewModel::onNegativePromptChange, label = { Text(stringResource(R.string.hint_negative_prompt)) }, supportingText = { WordCount(state.negativePrompt, null) },
            maxLines = 3, modifier = Modifier.fillMaxWidth()
        )
        if (takes && state.capabilities.hasPositivePrompt) LoraHints(state.positivePrompt, state.loraChain, wanted) { viewModel.onLorasChange(Loras.put(state.loraChain, it)) }
        RecipeChips(state, viewModel, WorkflowIcons.default, singleWorkflowGroup(state.availableWorkflows, viewModel::onWorkflowChange))
        FilledTonalButton(onClick = { options = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                (listOf(stringResource(R.string.label_options)) + settings(state)).joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
        if (!takes) Text(stringResource(R.string.test_no_loras), color = MaterialTheme.colorScheme.error)
        else AlwaysOn(state.loraChain, shelf, onAdd = { adding = true }, onOpen = { opened = it }, onRemove = { viewModel.onLorasChange(Loras.remove(state.loraChain, it)) })
    }
    if (adding) LoraFiles(shelf, wanted, state.loraChain.map { it.name }, one = false, onDismiss = { adding = false }) { names ->
        adding = false
        if (names.size > LoraSelection.MAX_CHAIN_LENGTH) Toast.makeText(context, context.getString(R.string.lora_full, LoraSelection.MAX_CHAIN_LENGTH), Toast.LENGTH_LONG).show()
        viewModel.onLorasChange(names.take(LoraSelection.MAX_CHAIN_LENGTH).map { name -> state.loraChain.firstOrNull { it.name == name } ?: loraToUse(name) })
    }
    opened?.let { name ->
        val lora = state.loraChain.firstOrNull { it.name == name }
        if (lora == null) LaunchedEffect(name) { opened = null }
        else LoraSheet(
            name, onDismiss = { opened = null }, strength = lora.strength, missing = shelf.lacks(name),
            onStrength = { viewModel.onLorasChange(Loras.put(state.loraChain, lora.copy(strength = it))) },
            onRemove = { viewModel.onLorasChange(Loras.remove(state.loraChain, name)) }
        )
    }
    GenerationOptionsSheet(visible = options, onDismiss = { options = false }, viewModel = viewModel, state = state) { callbacks -> state.toBottomSheetConfig(callbacks) }
}

/** What the options are set to, of those that are easily looked for. */
private fun settings(state: TextToImageUiState): List<String> = listOfNotNull(
    state.sampler.takeIf { state.capabilities.hasSamplerName }, state.scheduler.takeIf { state.capabilities.hasScheduler }, "CFG ${state.cfg}".takeIf { state.capabilities.hasCfg }
).filter { it.isNotBlank() }

/** The LoRAs every picture of the test has, to add to them, change how strong they are or take them off. */
@Composable
private fun AlwaysOn(loras: List<LoraSelection>, shelf: LoraShelf, onAdd: () -> Unit, onOpen: (String) -> Unit, onRemove: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.test_always_title), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.test_always_about), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            loras.forEach { lora ->
                key(lora.name) {
                    LoraChip(lora.name, Modifier.clip(RoundedCornerShape(12.dp)).clickable { onOpen(lora.name) }, lora.strength, missing = shelf.lacks(lora.name), onRemove = { onRemove(lora.name) })
                }
            }
            if (loras.size < LoraSelection.MAX_CHAIN_LENGTH) OutlinedButton(onClick = onAdd, contentPadding = PaddingValues(horizontal = 14.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.test_always_add), modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

/** What the key of a heading in a test starts with */
internal const val HEAD = "head/"

/** Says which LoRA the ones below are of. */
@Composable
internal fun TestHeading(name: String) = Text(
    name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp)
)

private fun TestPicture.source() = GalleryThumbnails.Source(MediaCacheKey(promptId.orEmpty(), file.orEmpty()), false, folder, type)

@Composable
private fun TestPictures(test: PictureTest, across: Int, onHold: (String) -> Unit, modifier: Modifier) {
    val viewer = LocalMediaViewer.current
    val scope = rememberCoroutineScope()
    val grid = remember(test.id) { LazyGridState() }
    val swiped = remember { booleanArrayOf(false) }
    // All of a test have the same shape: those to come take that of the last one seen
    var shape by remember(test.id) { mutableFloatStateOf(1f) }
    val gap = if (across > 2) 4.dp else 6.dp

    // Several LoRAs at several strengths are shown LoRA by LoRA
    val heads = remember(test) { Loras.headings(test.names, test.loras, test.pictures.map { it.source }) }

    fun tap(picture: TestPicture) {
        if (picture.error != null) return PictureTester.again(picture.id)
        if (!picture.ready) return
        val ready = test.pictures.filter { it.ready }
        viewer.openGallery(
            ready.map { MediaViewerItem(it.promptId.orEmpty(), it.file.orEmpty(), it.folder, it.type, isVideo = false) },
            ready.indexOfFirst { it.id == picture.id }.coerceAtLeast(0),
            // The Undo of the last deletion would be offered in the Gallery, which isn't what's under the viewer
            onClosed = { GalleryRepository.getInstance().commitPendingDeletion() },
            onPage = { item ->
                val which = test.pictures.indexOfFirst { it.promptId == item.promptId }
                val at = which + heads.take(which + 1).count { it != null }
                if (which >= 0 && grid.layoutInfo.visibleItemsInfo.none { it.index == at }) scope.launch { grid.scrollToItem(at) }
            }
        )
    }

    // The first few are at the bottom, by the thumb
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        val px = with(LocalDensity.current) { (maxWidth / across).roundToPx() }
        // In rows, so that the strengths stay in their order
        LazyVerticalGrid(
            columns = GridCells.Fixed(across),
            state = grid,
            contentPadding = PaddingValues(gap),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier.fillMaxWidth().noteSwipes(swiped)
        ) {
            test.pictures.forEachIndexed { i, picture ->
                heads.getOrNull(i)?.let { item(key = "$HEAD${picture.id}", span = { GridItemSpan(maxLineSpan) }, contentType = HEAD) { TestHeading(it) } }
                val name = test.nameOf(picture).let { if (heads.isEmpty()) it else Loras.underHeading(it, test.loras.getOrNull(picture.source)) }
                item(key = picture.id) { TestTile(picture, name, px, shape, small = across > 2, onShape = { shape = it }, onTap = { if (!swiped[0]) tap(picture) }, onHold = { onHold(picture.id) }) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TestTile(picture: TestPicture, name: String, px: Int, shape: Float, small: Boolean, onShape: (Float) -> Unit, onTap: () -> Unit, onHold: () -> Unit) {
    val source = picture.source()
    var retry by remember(picture.id) { mutableIntStateOf(0) }
    val thumb by produceState(if (picture.ready) GalleryThumbnails.peekAny(source.key) else null, picture.file, px, MediaCache.generation, MediaCache.reconnections, retry) {
        if (picture.ready) value = GalleryThumbnails.load(source, px)
    }
    val bitmap = (thumb as? Thumb.Image)?.bitmap
    val own = bitmap?.let { it.width.toFloat() / it.height }
    LaunchedEffect(own) { own?.let(onShape) }
    val lost = picture.ready && thumb != null && bitmap == null
    val says = stringResource(if (picture.error != null) R.string.preview_failed else if (picture.making) R.string.wall_coming else if (lost) R.string.wall_lost else if (picture.kept) R.string.wall_one_kept else R.string.wall_one)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio((own ?: shape).coerceIn(0.4f, 2.5f))
            .mediaOrigin(if (picture.ready) mediaOriginKey(source.key.promptId, source.key.filename) else null, corner = 12.dp, still = bitmap)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .semantics { contentDescription = says }
            .combinedClickable(onClick = { if (lost) retry++ else onTap() }, onLongClick = onHold)
    ) {
        when {
            bitmap != null -> Image(remember(bitmap) { bitmap.asImageBitmap() }, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            picture.error != null -> Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.Refresh, contentDescription = null)
                Text(picture.error, style = MaterialTheme.typography.labelSmall, maxLines = if (small) 2 else 4, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
            lost -> Icon(Icons.Rounded.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
        if (picture.kept) Icon(
            Icons.Rounded.Favorite, contentDescription = null, tint = Color.White,
            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(5.dp).size(16.dp)
        )
        Text(
            name, style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = if (small) 1 else 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

/** What can be done with one picture of a test. */
@Composable
private fun TestPictureSheet(test: PictureTest, picture: TestPicture, onDismiss: () -> Unit, onUse: (LoraSelection) -> Unit) {
    val context = LocalContext.current
    val lora = test.loras.getOrNull(picture.source)
    CardSheetFrame(lora?.let { "${Loras.label(it.name)} ${strengthText(it.strength)}" } ?: test.nameOf(picture), onDismiss) {
        picture.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        if (test.always.isNotEmpty()) Always(test.always)
        if (picture.error != null) FilledTonalButton(onClick = {
            PictureTester.again(picture.id)
            onDismiss()
        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.button_retry)) }
        if (lora != null) Button(onClick = { onUse(lora) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.test_use_at, strengthText(lora.strength))) }
        if (picture.ready) FilledTonalButton(onClick = {
            picture.promptId?.let { AppErrors.notify(context, if (PictureTester.keep(it)) R.string.wall_kept else R.string.wall_unkept) }
            onDismiss()
        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(if (picture.kept) R.string.wall_unkeep else R.string.wall_keep)) }
        OutlinedButton(onClick = {
            onDismiss()
            PictureTester.removePicture(picture.id)
        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.button_delete)) }
    }
}

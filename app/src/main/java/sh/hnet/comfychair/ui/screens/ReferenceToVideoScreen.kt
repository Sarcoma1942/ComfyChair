package sh.hnet.comfychair.ui.screens

import androidx.compose.material.icons.rounded.AspectRatio
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Groups
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import android.widget.Toast
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.VideoCall
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import sh.hnet.comfychair.R
import sh.hnet.comfychair.WorkflowManager.ReferenceKind
import sh.hnet.comfychair.model.ScreenType
import sh.hnet.comfychair.navigation.MainRoute
import sh.hnet.comfychair.queue.JobDescription
import sh.hnet.comfychair.queue.JobRegistry
import sh.hnet.comfychair.ui.components.LocalMediaViewer
import sh.hnet.comfychair.ui.components.ResultHeroImage
import sh.hnet.comfychair.ui.components.ResultHeroVideo
import sh.hnet.comfychair.ui.components.ResultsPreview
import sh.hnet.comfychair.ui.components.UseAsSource
import sh.hnet.comfychair.ui.components.VideoPlayer
import sh.hnet.comfychair.ui.components.cards.BoardPanel
import sh.hnet.comfychair.ui.components.cards.EditActions
import sh.hnet.comfychair.ui.components.cards.MediaActions
import sh.hnet.comfychair.ui.components.cards.typingOwnPrompt
import sh.hnet.comfychair.ui.components.config.singleWorkflowGroup
import sh.hnet.comfychair.ui.components.config.toBottomSheetConfig
import sh.hnet.comfychair.ui.components.generation.EmptyResultState
import sh.hnet.comfychair.ui.components.generation.GenerationControls
import sh.hnet.comfychair.ui.components.generation.GenerationOptionsSheet
import sh.hnet.comfychair.ui.components.generation.GenerationPreviewArea
import sh.hnet.comfychair.ui.components.generation.GenerationScreenEffects
import sh.hnet.comfychair.ui.components.generation.GenerationTopBar
import sh.hnet.comfychair.ui.components.generation.PromptDock
import sh.hnet.comfychair.ui.components.generation.PromptPresetDialogs
import sh.hnet.comfychair.ui.components.generation.RecipeChips
import sh.hnet.comfychair.ui.components.generation.ResultActionsMenu
import sh.hnet.comfychair.ui.components.generation.ResultMedia
import sh.hnet.comfychair.ui.components.generation.ScreenJobStatus
import sh.hnet.comfychair.ui.components.generation.SourceResultPill
import sh.hnet.comfychair.ui.components.generation.SourceResultSwitcher
import sh.hnet.comfychair.ui.components.generation.SourceSheet
import sh.hnet.comfychair.ui.components.generation.PeopleSheet
import sh.hnet.comfychair.ui.components.generation.FilmsSheet
import sh.hnet.comfychair.ui.components.generation.ImageEditDialog
import sh.hnet.comfychair.ui.components.generation.WorkflowIcons
import sh.hnet.comfychair.ui.components.generation.rememberJobSubmitter
import sh.hnet.comfychair.ui.components.generation.rememberOutputThumbnail
import sh.hnet.comfychair.ui.components.generation.rememberPromptInputState
import sh.hnet.comfychair.ui.components.generation.rememberSourcePickerState
import sh.hnet.comfychair.ui.components.generation.rememberVideoFrame
import sh.hnet.comfychair.ui.components.generation.resultSendActions
import sh.hnet.comfychair.ui.components.generation.videoSendActions
import sh.hnet.comfychair.ui.components.loadResultBitmap
import sh.hnet.comfychair.ui.components.readShownVideo
import sh.hnet.comfychair.ui.components.rememberResultsViewer
import sh.hnet.comfychair.util.VideoUtils
import sh.hnet.comfychair.viewmodel.ContentType
import sh.hnet.comfychair.viewmodel.GenerationViewModel
import sh.hnet.comfychair.viewmodel.PromptPresetViewModel
import sh.hnet.comfychair.viewmodel.ReferenceItem
import sh.hnet.comfychair.viewmodel.ReferenceToVideoViewMode
import sh.hnet.comfychair.viewmodel.ReferenceToVideoViewModel
import sh.hnet.comfychair.viewmodel.tags

/**
 * Reference to Video (MiniMax H3 ref2va): images, videos and audio clips as references, each with the tag that names
 * it in the prompt. The workflow's MiniMaxH3ReferenceToVideo node gets them when generating.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReferenceToVideoScreen(
    generationViewModel: GenerationViewModel,
    referenceToVideoViewModel: ReferenceToVideoViewModel,
    onUseAsSource: UseAsSource,
    presetViewModel: PromptPresetViewModel = viewModel(),
    /** The H3 tab's Still screen: reference images and People only, every job a still */
    still: Boolean = false,
    ownerId: String = ReferenceToVideoViewModel.OWNER_ID
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val uiState by referenceToVideoViewModel.uiState.collectAsState()
    val presetUiState by presetViewModel.uiState.collectAsState()
    val queueState by JobRegistry.queueState.collectAsState()

    LaunchedEffect(Unit) { referenceToVideoViewModel.restoreSaved(context) }
    GenerationScreenEffects(
        referenceToVideoViewModel, generationViewModel, presetViewModel, ScreenType.REFERENCE_TO_VIDEO, ownerId,
        onJobStarted = { referenceToVideoViewModel.onViewModeChange(ReferenceToVideoViewMode.PREVIEW) }
    )
    val promptInput = rememberPromptInputState()
    var showOptionsSheet by remember { mutableStateOf(false) }

    val isThisScreenExecuting = queueState.executingOwnerId == ownerId
    val showResults = !isThisScreenExecuting && uiState.generationOutputs.size > 1
    val isThisScreenQueued = !isThisScreenExecuting && queueState.hasWaitingJob(ownerId)
    val videoUri = uiState.currentVideoUri
    val previewBitmap = uiState.previewBitmap
    val references = uiState.references
    val hasVisualReference = references.any { it.kind != ReferenceKind.AUDIO }

    // Video plays only while the screen is resumed, so it doesn't render over navigation transitions
    var isScreenVisible by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isScreenVisible = event.targetState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Images and videos: the source sheet (from the device or the server's input folder), as on Image to Video
    val imagePicker = rememberSourcePickerState()
    SourceSheet(
        state = imagePicker,
        video = false,
        current = null,
        onDevice = { uri -> referenceToVideoViewModel.addReference(context, uri, ReferenceKind.IMAGE) },
        onServer = { name -> referenceToVideoViewModel.addServerReference(context, name, ReferenceKind.IMAGE) }
    )
    val videoPicker = rememberSourcePickerState()
    SourceSheet(
        state = videoPicker,
        video = true,
        current = null,
        allowGif = true,
        onDevice = { uri -> referenceToVideoViewModel.addReference(context, uri, ReferenceKind.VIDEO) },
        onServer = { name -> referenceToVideoViewModel.addServerReference(context, name, ReferenceKind.VIDEO) }
    )
    // Edit: the image (Still) or video (Video) to change
    val editPicker = rememberSourcePickerState()
    SourceSheet(
        state = editPicker,
        video = !still,
        current = uiState.editItem?.serverName,
        allowGif = true,
        onDevice = { uri -> referenceToVideoViewModel.setEditFromDevice(context, uri) },
        onServer = { name -> referenceToVideoViewModel.setEditFromServer(context, name) }
    )
    // Swap: a reference changed for another file in the same place, so its tag stays the same
    var swapping by remember { mutableStateOf<ReferenceItem?>(null) }
    val swapPicker = rememberSourcePickerState()
    SourceSheet(
        state = swapPicker,
        video = swapping?.kind == ReferenceKind.VIDEO,
        current = null,
        allowGif = true,
        onDevice = { uri -> swapping?.let { referenceToVideoViewModel.swapReferenceFromDevice(context, it.id, uri) } },
        onServer = { name -> swapping?.let { referenceToVideoViewModel.swapReferenceFromServer(context, it.id, name) } }
    )
    val swapAudio = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val item = swapping
        if (uri != null && item != null) referenceToVideoViewModel.swapReferenceFromDevice(context, item.id, uri)
    }
    // Saved sets: the references and the prompt, saved and loaded by name
    var showSets by remember { mutableStateOf(false) }
    if (showSets) {
        ReferenceSetsSheet(
            viewModel = referenceToVideoViewModel,
            hasContent = references.isNotEmpty() || if (uiState.boardMode) uiState.createBoard.cards.isNotEmpty() || uiState.createBoard.own?.on == true else uiState.positivePrompt.isNotBlank(),
            onDismiss = { showSets = false }
        )
    }
    // The People library: saved people whose photos go in as references in one tap
    var showPeople by remember { mutableStateOf(false) }
    var showFilms by remember { mutableStateOf(false) }
    // A reference image being cropped or erased: its id and the full-size image
    var editing by remember { mutableStateOf<Pair<String, android.graphics.Bitmap>?>(null) }
    val scope = rememberCoroutineScope()
    editing?.let { (id, bitmap) ->
        ImageEditDialog(
            image = bitmap,
            onDismiss = { editing = null },
            onDone = { edited ->
                editing = null
                if (id == EDIT_ITEM_ID) {
                    referenceToVideoViewModel.setEditBitmap(context, edited)
                } else {
                    referenceToVideoViewModel.replaceReferenceImage(context, id, edited)
                }
            }
        )
    }
    if (showFilms) {
        FilmsSheet(onDismiss = { showFilms = false })
    }
    if (showPeople) {
        PeopleSheet(
            freeImageSlots = ReferenceToVideoViewModel.MAX_IMAGES - references.count { it.kind == ReferenceKind.IMAGE },
            onDismiss = { showPeople = false },
            onUse = { personId, photos -> referenceToVideoViewModel.addPerson(context, personId, photos) }
        )
    }
    // Audio: from the device only
    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) referenceToVideoViewModel.addReference(context, uri, ReferenceKind.AUDIO)
    }

    val mediaViewer = LocalMediaViewer.current

    // The cards' tools for a picture, clip or sound
    var boardPreview by remember { mutableStateOf<ReferenceItem?>(null) }
    val swap: (ReferenceItem) -> Unit = { item ->
        swapping = item
        if (item.kind == ReferenceKind.AUDIO) swapAudio.launch("audio/*") else swapPicker.open()
    }
    fun cropErase(item: ReferenceItem, id: String) {
        scope.launch {
            val bitmap = referenceToVideoViewModel.loadForEditing(item)
            if (bitmap == null) {
                Toast.makeText(context, R.string.error_reference_unreadable, Toast.LENGTH_SHORT).show()
            } else {
                editing = id to bitmap
            }
        }
    }
    boardPreview?.let { item ->
        ReferencePreviewDialog(item = item, tags = "", onInsertTag = null, onDismiss = { boardPreview = null })
    }

    val submitJob = rememberJobSubmitter(
        generationViewModel = generationViewModel,
        ownerId = ownerId,
        describeJob = {
            JobDescription(if (uiState.boardMode) referenceToVideoViewModel.boardJob().prompt else uiState.positivePrompt, uiState.selectedWorkflow)
        },
        prepareWorkflow = { referenceToVideoViewModel.prepareWorkflow() },
        contentType = ContentType.VIDEO
    )

    Column(modifier = Modifier.fillMaxSize()) {
        // The switcher's Source thumbnail: the item being edited in Edit, else the first reference
        val firstThumbnail = if (uiState.editMode) uiState.editItem?.thumbnail else references.firstNotNullOfOrNull { it.thumbnail }
        val sourceThumb = remember(firstThumbnail) { firstThumbnail?.asImageBitmap() }
        val liveThumb = remember(previewBitmap) { previewBitmap?.asImageBitmap() }
        val outputThumb = rememberOutputThumbnail(uiState.generationOutputs.getOrNull(uiState.currentResultIndex).takeIf { showResults })
        val videoFrame = rememberVideoFrame(videoUri.takeIf { !showResults }, sizeDp = 180.dp)
        val resultThumb = liveThumb ?: (if (showResults) outputThumb else videoFrame)

        val resultPending = isThisScreenExecuting || isThisScreenQueued
        val showSource = uiState.viewMode == ReferenceToVideoViewMode.SOURCE
        val onShowSourceChange = { source: Boolean ->
            referenceToVideoViewModel.onViewModeChange(if (source) ReferenceToVideoViewMode.SOURCE else ReferenceToVideoViewMode.PREVIEW)
        }
        GenerationTopBar(
            screen = if (still) MainRoute.H3Still else MainRoute.ReferenceToVideo,
            ownerId = ownerId,
            generationViewModel = generationViewModel,
            editing = uiState.editMode,
            leading = {
                SourceResultPill(
                    showSource, onShowSourceChange, resultThumb, resultPending,
                    backLabel = stringResource(if (uiState.boardMode && uiState.board.own?.on != true) R.string.label_back_cards else R.string.label_back_prompt),
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
        )

        // While the prompt is typed over the keyboard, it gets the room
        val typing = typingOwnPrompt(uiState)
        GenerationPreviewArea {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .heightIn(min = 150.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable(
                        enabled = uiState.viewMode == ReferenceToVideoViewMode.PREVIEW && videoUri != null && !showResults,
                        onClick = { videoUri?.let { uri -> mediaViewer.openVideo(uri, originKey = VIDEO_ORIGIN) } }
                    ),
                contentAlignment = Alignment.Center
            ) {
                SourceResultSwitcher(
                    showSource = showSource,
                    onShowSourceChange = onShowSourceChange,
                    sourceThumb = sourceThumb,
                    resultThumb = resultThumb,
                    // The way between the two is in the bar above: the cards need the whole area
                    floatingThumb = false,
                    source = { _ ->
                        if (uiState.boardMode) {
                            BoardPanel(
                                state = uiState,
                                viewModel = referenceToVideoViewModel,
                                still = still,
                                media = MediaActions(
                                    onAdd = { kind ->
                                        when (kind) {
                                            ReferenceKind.IMAGE -> imagePicker.open()
                                            ReferenceKind.VIDEO -> videoPicker.open()
                                            ReferenceKind.AUDIO -> pickAudio.launch("audio/*")
                                        }
                                    },
                                    onOpen = { boardPreview = it },
                                    onCrop = { cropErase(it, it.id) },
                                    onSwap = swap,
                                    onSound = { item, on -> referenceToVideoViewModel.onReferenceSoundChange(item.id, on) },
                                    onRole = { item, role -> referenceToVideoViewModel.changeBoard { it.copy(pictureRoles = it.pictureRoles + (item.id to role)) } },
                                    onRemove = { referenceToVideoViewModel.removeReference(it.id) }
                                ),
                                edit = EditActions(
                                    onChoose = { editPicker.open() },
                                    onOpen = { boardPreview = it },
                                    onCrop = { cropErase(it, EDIT_ITEM_ID) },
                                    onFilms = { showFilms = true }
                                ),
                                onSets = { showSets = true }
                            )
                        } else Column(Modifier.fillMaxSize()) {
                            // Back to the cards
                            FilledTonalButton(
                                onClick = { referenceToVideoViewModel.onBoardModeChange(true) },
                                modifier = Modifier.align(Alignment.End).padding(end = 12.dp, top = 12.dp)
                            ) { Text(stringResource(R.string.board_use_cards)) }
                            Box(Modifier.weight(1f)) {
                                if (uiState.editMode) {
                                    EditPanel(
                                        still = still,
                                        item = uiState.editItem,
                                        onChoose = { editPicker.open() },
                                        onCropErase = { item ->
                                            scope.launch {
                                                val bitmap = referenceToVideoViewModel.loadForEditing(item)
                                                if (bitmap == null) {
                                                    Toast.makeText(context, R.string.error_reference_unreadable, Toast.LENGTH_SHORT).show()
                                                } else {
                                                    editing = EDIT_ITEM_ID to bitmap
                                                }
                                            }
                                        },
                                        onContinue = { item ->
                                            scope.launch {
                                                val frame = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                    runCatching { sh.hnet.comfychair.util.VideoFrames.lastFrame(item.file.readBytes()) }.getOrNull()
                                                }
                                                if (frame == null) {
                                                    Toast.makeText(context, R.string.error_last_frame_unreadable, Toast.LENGTH_SHORT).show()
                                                } else {
                                                    referenceToVideoViewModel.addBitmapReference(context, frame)
                                                    referenceToVideoViewModel.onEditModeChange(false)
                                                }
                                            }
                                        },
                                        onFilms = { showFilms = true },
                                        onInsertTag = referenceToVideoViewModel::insertEditTag,
                                        onRemove = referenceToVideoViewModel::clearEditItem
                                    )
                                } else {
                                ReferencePanel(
                                    references = references,
                                    onAddImage = { imagePicker.open() },
                                    onAddVideo = { videoPicker.open() },
                                    onAddAudio = { pickAudio.launch("audio/*") },
                                    onPeople = { showPeople = true },
                                    onSets = { showSets = true },
                                    onClearAll = referenceToVideoViewModel::clearAll,
                                    onSwap = { item ->
                                        swapping = item
                                        if (item.kind == ReferenceKind.AUDIO) swapAudio.launch("audio/*") else swapPicker.open()
                                    },
                                    still = still,
                                    stillMode = uiState.stillMode,
                                    onStillModeChange = referenceToVideoViewModel::onStillModeChange,
                                    onInsertTag = referenceToVideoViewModel::insertTag,
                                    onRemove = referenceToVideoViewModel::removeReference,
                                    onEdit = { item ->
                                        scope.launch {
                                            val bitmap = referenceToVideoViewModel.loadForEditing(item)
                                            if (bitmap == null) {
                                                Toast.makeText(context, R.string.error_reference_unreadable, Toast.LENGTH_SHORT).show()
                                            } else {
                                                editing = item.id to bitmap
                                            }
                                        }
                                    },
                                    onSoundChange = referenceToVideoViewModel::onReferenceSoundChange
                                )
                                }
                            }
                        }
                    },
                    result = { inTransition ->
                        when {
                            showResults -> {
                                val results = uiState.generationOutputs
                                val openViewer = rememberResultsViewer(results, referenceToVideoViewModel::onCurrentResultChange)
                                val firstVideo = results.firstOrNull { it.isVideo }
                                ResultsPreview(
                                    results = results,
                                    currentIndex = uiState.currentResultIndex,
                                    onCurrentIndexChange = referenceToVideoViewModel::onCurrentResultChange,
                                    onOpenViewer = openViewer,
                                    stripEnabled = !isThisScreenQueued,
                                    heroOverlay = { current ->
                                        key(current.id) {
                                            ResultActionsMenu(
                                                media = ResultMedia.output(current, VideoUtils.GalleryPrefix.REFERENCE_TO_VIDEO),
                                                sendActions = resultSendActions(onUseAsSource, current) { loadResultBitmap(current) },
                                                resultNumber = results.indexOf(current) + 1
                                            )
                                        }
                                    }
                                ) { output, isCurrent ->
                                    if (output.isVideo) {
                                        ResultHeroVideo(
                                            output = output,
                                            isCurrent = isCurrent,
                                            isActive = isScreenVisible && !inTransition,
                                            preloadedUri = videoUri.takeIf { output == firstVideo }
                                        )
                                    } else {
                                        ResultHeroImage(output)
                                    }
                                }
                            }
                            previewBitmap != null -> {
                                Image(
                                    bitmap = previewBitmap.asImageBitmap(),
                                    contentDescription = stringResource(R.string.content_description_preview),
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                            videoUri != null -> {
                                VideoPlayer(
                                    videoUri = videoUri,
                                    modifier = Modifier.fillMaxSize(),
                                    isActive = isScreenVisible && !inTransition,
                                    showPlaybackStatus = true,
                                    placeholder = videoFrame?.asAndroidBitmap(),
                                    originKey = VIDEO_ORIGIN,
                                    originCorner = 28.dp
                                )
                                ResultActionsMenu(
                                    media = ResultMedia.video(videoUri, VideoUtils.GalleryPrefix.REFERENCE_TO_VIDEO),
                                    sendActions = videoSendActions(onUseAsSource) { readShownVideo(context, videoUri) }
                                )
                            }
                            else -> {
                                EmptyResultState()
                            }
                        }
                        ScreenJobStatus(ownerId, generationViewModel)
                    }
                )
            }
        }

        // With cards there's nothing to type
        if (!uiState.boardMode) PromptDock(
            state = uiState,
            onPositiveChange = referenceToVideoViewModel::onPositivePromptChange,
            onNegativeChange = referenceToVideoViewModel::onNegativePromptChange,
            preview = uiState.previewBitmap ?: firstThumbnail,
            presetViewModel = presetViewModel,
            presetUiState = presetUiState,
            spellCheckEnabled = promptInput.spellCheckEnabled,
            generateEnabled = referenceToVideoViewModel.hasValidConfiguration(),
            onGenerate = { submitJob(false) }
        )

        if (!typing) RecipeChips(
            state = uiState,
            viewModel = referenceToVideoViewModel,
            icon = WorkflowIcons.default,
            groups = singleWorkflowGroup(uiState.availableWorkflows, referenceToVideoViewModel::onWorkflowChange)
        )

        if (!typing) GenerationControls(
            missingSource = when {
                uiState.editMode -> uiState.editItem == null
                still || uiState.boardMode -> false
                else -> !hasVisualReference
            },
            isEnabled = referenceToVideoViewModel.hasValidConfiguration(),
            generationViewModel = generationViewModel,
            ownerId = ownerId,
            hasPositivePrompt = uiState.capabilities.hasPositivePrompt,
            isFetching = uiState.isFetching,
            optionsOpen = showOptionsSheet,
            onOpenOptions = { showOptionsSheet = true },
            isUploading = uiState.isUploading,
            submit = submitJob
        )
    }

    GenerationOptionsSheet(
        visible = showOptionsSheet,
        onDismiss = { showOptionsSheet = false },
        viewModel = referenceToVideoViewModel,
        state = uiState
    ) { callbacks -> uiState.toBottomSheetConfig(callbacks) }

    PromptPresetDialogs(presetViewModel, presetUiState, uiState.positivePrompt)
}

/** The references with their tags, and a button per kind to add one. */
@Composable
private fun ReferencePanel(
    references: List<ReferenceItem>,
    onAddImage: () -> Unit,
    onAddVideo: () -> Unit,
    onAddAudio: () -> Unit,
    onPeople: () -> Unit,
    onSets: () -> Unit,
    onClearAll: () -> Unit,
    onSwap: (ReferenceItem) -> Unit,
    still: Boolean,
    stillMode: Boolean,
    onStillModeChange: (Boolean) -> Unit,
    onInsertTag: (ReferenceItem) -> Unit,
    onRemove: (String) -> Unit,
    onEdit: (ReferenceItem) -> Unit,
    onSoundChange: (String, Boolean) -> Unit
) {
    // A reference opened full size; its tag goes in the prompt from there (or by a long press on the card)
    var previewing by remember { mutableStateOf<ReferenceItem?>(null) }
    previewing?.let { item ->
        ReferencePreviewDialog(
            item = item,
            tags = references.tags()[item.id].orEmpty().joinToString(" "),
            onInsertTag = {
                previewing = null
                onInsertTag(item)
            },
            onSwap = {
                previewing = null
                onSwap(item)
            },
            onDismiss = { previewing = null }
        )
    }
    val tags = remember(references) { references.tags() }
    // Clear all: confirmed, as the references' files go with it
    var confirmClear by remember { mutableStateOf(false) }
    if (confirmClear) {
        sh.hnet.comfychair.ui.components.dialogs.ConfirmDialog(
            title = stringResource(R.string.title_h3_clear_all),
            text = stringResource(R.string.msg_h3_clear_all),
            confirmLabel = stringResource(R.string.button_h3_clear_all),
            onConfirm = {
                confirmClear = false
                onClearAll()
            },
            onDismiss = { confirmClear = false },
            destructive = true
        )
    }
    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        if (still) {
            // Still: what the picture is made from, images and People
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AddButton(Icons.Rounded.AddPhotoAlternate, R.string.button_add_image_reference, onAddImage, Modifier.weight(1f))
                AddButton(Icons.Rounded.Groups, R.string.button_people, onPeople, Modifier.weight(1f))
                AddButton(Icons.Rounded.Bookmarks, R.string.button_sets, onSets, Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SlotCount(R.string.label_slots_images, references.count { it.kind == ReferenceKind.IMAGE }, ReferenceToVideoViewModel.MAX_IMAGES, Modifier.weight(1f))
                Spacer(Modifier.weight(2f))
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AddButton(Icons.Rounded.AddPhotoAlternate, R.string.button_add_image_reference, onAddImage, Modifier.weight(1f))
                AddButton(Icons.Rounded.VideoCall, R.string.button_add_video_reference, onAddVideo, Modifier.weight(1f))
                AddButton(Icons.Rounded.MusicNote, R.string.button_add_audio_reference, onAddAudio, Modifier.weight(1f))
            }
            // How many of each kind are in use, under its button: "Images 1/9"
            Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SlotCount(R.string.label_slots_images, references.count { it.kind == ReferenceKind.IMAGE }, ReferenceToVideoViewModel.MAX_IMAGES, Modifier.weight(1f))
                SlotCount(R.string.label_slots_videos, references.count { it.kind == ReferenceKind.VIDEO }, ReferenceToVideoViewModel.MAX_VIDEOS, Modifier.weight(1f))
                SlotCount(R.string.label_slots_audio, references.count { it.kind == ReferenceKind.AUDIO }, ReferenceToVideoViewModel.MAX_AUDIOS, Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AddButton(Icons.Rounded.Groups, R.string.button_people, onPeople, Modifier.weight(1f))
                AddButton(Icons.Rounded.Bookmarks, R.string.button_sets, onSets, Modifier.weight(1f))
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            androidx.compose.material3.TextButton(onClick = { confirmClear = true }) {
                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.button_h3_clear_all), modifier = Modifier.padding(start = 4.dp))
            }
        }
        if (references.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(if (still) R.string.label_h3_still_hint else R.string.label_r2v_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 96.dp),
                modifier = Modifier.fillMaxSize().padding(top = 8.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(references, key = { it.id }) { item ->
                    ReferenceCard(
                        onLongClick = { onInsertTag(item) },
                        item = item,
                        tags = tags[item.id].orEmpty().joinToString(" "),
                        onClick = { previewing = item },
                        onRemove = { onRemove(item.id) },
                        onEdit = { onEdit(item) },
                        onSoundChange = { onSoundChange(item.id, it) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SlotCount(labelRes: Int, used: Int, max: Int, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(labelRes, used, max),
        style = MaterialTheme.typography.labelMedium,
        color = if (used >= max) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = modifier
    )
}

@Composable
private fun AddButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    labelRes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FilledTonalButton(onClick = onClick, modifier = modifier, contentPadding = PaddingValues(horizontal = 8.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(
            text = stringResource(labelRes),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp)
        )
    }
}

/** A reference: its picture (or a note for audio), its tag; tapping it opens it full size, a long press puts the tag in the prompt. */
@Composable
private fun ReferenceCard(
    item: ReferenceItem,
    tags: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRemove: () -> Unit,
    onEdit: () -> Unit,
    onSoundChange: (Boolean) -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    val thumbnail = remember(item.thumbnail) { item.thumbnail?.asImageBitmap() }
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        if (thumbnail != null) {
            Image(
                bitmap = thumbnail,
                contentDescription = item.name,
                modifier = Modifier.fillMaxSize(),
                // The whole picture (a crop's result as it is), not a square cut from its middle
                contentScale = ContentScale.Fit
            )
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(8.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(28.dp))
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
        // The tag, as the prompt names the reference
        Surface(
            modifier = Modifier.align(Alignment.BottomStart).padding(4.dp),
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.9f)
        ) {
            Text(
                text = tags,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        IconButton(onClick = onRemove, modifier = Modifier.align(Alignment.TopEnd).size(32.dp)) {
            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.content_description_remove_reference),
                    modifier = Modifier.padding(4.dp).size(16.dp)
                )
            }
        }
        if (item.kind == ReferenceKind.IMAGE) {
            IconButton(onClick = onEdit, modifier = Modifier.align(Alignment.TopStart).size(32.dp)) {
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)) {
                    Icon(
                        Icons.Rounded.Crop,
                        contentDescription = stringResource(R.string.edit_image_title),
                        modifier = Modifier.padding(4.dp).size(16.dp)
                    )
                }
            }
        }
        if (item.kind == ReferenceKind.VIDEO && item.hasSound) {
            IconButton(onClick = { onSoundChange(!item.withSound) }, modifier = Modifier.align(Alignment.TopStart).size(32.dp)) {
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)) {
                    Icon(
                        if (item.withSound) Icons.Rounded.MusicNote else Icons.Rounded.MusicOff,
                        contentDescription = stringResource(R.string.label_reference_video_sound),
                        modifier = Modifier.padding(4.dp).size(16.dp)
                    )
                }
            }
        }
    }
}

private const val VIDEO_ORIGIN = "r2v_video"

/** The id the crop/erase dialog is opened with for the Edit section's image */
private const val EDIT_ITEM_ID = "edit"


/**
 * A reference full size: an image (a server image fetched at full size, the card holding only its thumbnail), or a video
 * or audio clip played with the system's controls. Its tag can go in the prompt from here.
 */
@Composable
private fun ReferencePreviewDialog(
    item: ReferenceItem,
    tags: String,
    /** Null with cards, which name the references themselves */
    onInsertTag: (() -> Unit)?,
    onDismiss: () -> Unit,
    onSwap: (() -> Unit)? = null
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    // An image at full size: a server image fetched, a device or edited one read from its file
    val full by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(null, item.id) {
        if (item.kind != ReferenceKind.IMAGE) return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                item.serverName?.let { sh.hnet.comfychair.viewmodel.SourceUploads.serverImage(it) }
                    ?: android.graphics.BitmapFactory.decodeFile(item.file.absolutePath)
            } catch (_: Exception) {
                null
            }
        }
    }
    var choosingPerson by remember { mutableStateOf(false) }
    // File info: the reference's own file (resolution, size; a clip's length, frames and sound)
    var showStats by remember { mutableStateOf(false) }
    if (showStats) {
        // Read: the stats (null when the file couldn't be read)
        val read by androidx.compose.runtime.produceState<Pair<Boolean, sh.hnet.comfychair.util.FileStats?>>(false to null, item.id) {
            value = true to sh.hnet.comfychair.util.FileStats.ofFile(context, item.file, item.kind != ReferenceKind.IMAGE, item.serverName ?: item.name)
        }
        sh.hnet.comfychair.ui.components.FileStatsSheet(read.second, read.first && read.second == null, onDismiss = { showStats = false })
    }
    fun toast(text: String) = android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
    if (choosingPerson) {
        val storage = remember { sh.hnet.comfychair.storage.PeopleStorage(context) }
        val people = remember { storage.people() }
        var naming by remember { mutableStateOf(false) }
        fun addTo(personId: String, name: String) {
            choosingPerson = false
            val bitmap = full ?: return
            scope.launch {
                val added = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { storage.addPhoto(personId, bitmap) }
                toast(if (added) context.getString(R.string.msg_added_to_person, name) else context.getString(R.string.error_reference_unreadable))
            }
        }
        if (naming) {
            var name by remember { mutableStateOf("") }
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { naming = false },
                title = { Text(stringResource(R.string.people_new)) },
                text = {
                    androidx.compose.material3.OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.people_name_label)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(
                        onClick = { storage.create(name).let { addTo(it.id, it.name) } },
                        enabled = name.isNotBlank()
                    ) { Text(stringResource(android.R.string.ok)) }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { naming = false }) { Text(stringResource(android.R.string.cancel)) }
                }
            )
        } else {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { choosingPerson = false },
                title = { Text(stringResource(R.string.button_add_to_person)) },
                text = {
                    Column {
                        people.forEach { person ->
                            Text(
                                person.name,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { addTo(person.id, person.name) }
                                    .padding(vertical = 12.dp, horizontal = 4.dp)
                            )
                        }
                        Text(
                            stringResource(R.string.people_new),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { naming = true }
                                .padding(vertical = 12.dp, horizontal = 4.dp)
                        )
                    }
                },
                confirmButton = {},
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { choosingPerson = false }) { Text(stringResource(android.R.string.cancel)) }
                }
            )
        }
    }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(color = androidx.compose.ui.graphics.Color.Black, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(android.R.string.cancel), tint = androidx.compose.ui.graphics.Color.White)
                    }
                    Text(
                        item.name,
                        color = androidx.compose.ui.graphics.Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { showStats = true }) {
                        Icon(
                            androidx.compose.material.icons.Icons.Rounded.AspectRatio,
                            contentDescription = stringResource(R.string.button_file_stats),
                            tint = androidx.compose.ui.graphics.Color.White
                        )
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    when (item.kind) {
                        ReferenceKind.IMAGE -> {
                            val shown = remember(full, item.thumbnail) { (full ?: item.thumbnail)?.asImageBitmap() }
                            if (shown != null) {
                                Image(
                                    bitmap = shown,
                                    contentDescription = item.name,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        ReferenceKind.VIDEO, ReferenceKind.AUDIO -> {
                            if (item.kind == ReferenceKind.AUDIO) {
                                Icon(
                                    Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = androidx.compose.ui.graphics.Color.White,
                                    modifier = Modifier.size(96.dp)
                                )
                            }
                            // The system's player: play, pause and seek controls, which stay up for audio
                            androidx.compose.ui.viewinterop.AndroidView(
                                factory = { context ->
                                    android.widget.VideoView(context).apply {
                                        val controller = android.widget.MediaController(context)
                                        controller.setAnchorView(this)
                                        setMediaController(controller)
                                        setVideoURI(android.net.Uri.fromFile(item.file))
                                        setOnPreparedListener { player ->
                                            player.isLooping = true
                                            start()
                                            controller.show(0)
                                        }
                                    }
                                },
                                onRelease = { it.stopPlayback() },
                                modifier = if (item.kind == ReferenceKind.AUDIO) {
                                    Modifier.fillMaxWidth().height(1.dp).align(Alignment.BottomCenter)
                                } else {
                                    Modifier.fillMaxWidth()
                                }
                            )
                        }
                    }
                }
                if (item.kind == ReferenceKind.IMAGE) {
                    // The image as it is now (cropped or erased too): to the gallery, or into a person's photos
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                val bitmap = full ?: return@FilledTonalButton
                                scope.launch {
                                    val saved = sh.hnet.comfychair.util.MediaExport.saveImage(context, bitmap, "ComfyChair-ref")
                                    toast(context.getString(if (saved) R.string.msg_reference_saved else R.string.error_frame_not_saved))
                                }
                            },
                            enabled = full != null,
                            modifier = Modifier.weight(1f)
                        ) { Text(stringResource(R.string.button_save_to_gallery)) }
                        FilledTonalButton(
                            onClick = { choosingPerson = true },
                            enabled = full != null,
                            modifier = Modifier.weight(1f)
                        ) { Text(stringResource(R.string.button_add_to_person)) }
                    }
                }
                onSwap?.let { swap ->
                    // Another file in this one's place: same position, same tag, prompt untouched
                    FilledTonalButton(
                        onClick = swap,
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp)
                    ) { Text(stringResource(R.string.button_swap_reference, tags)) }
                }
                if (onInsertTag != null) Button(
                    onClick = onInsertTag,
                    modifier = Modifier.fillMaxWidth().padding(16.dp)
                ) {
                    Text(stringResource(R.string.button_reference_insert_tag, tags))
                }
            }
        }
    }
}


/**
 * Edit: the one image (Still) or video (Video) to change, big, with its tools. The change itself is described in the
 * prompt and made with Generate; tapping the picture opens it full size (save it, add it to a person, play it).
 */
@Composable
private fun EditPanel(
    still: Boolean,
    item: ReferenceItem?,
    onChoose: () -> Unit,
    onCropErase: (ReferenceItem) -> Unit,
    onContinue: (ReferenceItem) -> Unit,
    onFilms: () -> Unit,
    onInsertTag: () -> Unit,
    onRemove: () -> Unit
) {
    var previewing by remember { mutableStateOf(false) }
    if (previewing && item != null) {
        ReferencePreviewDialog(
            item = item,
            tags = if (still) "<Picture 1>" else "<Video 1>",
            onInsertTag = {
                previewing = false
                onInsertTag()
            },
            onDismiss = { previewing = false }
        )
    }
    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val thumbnail = remember(item?.thumbnail) { item?.thumbnail?.asImageBitmap() }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .clickable { if (item == null) onChoose() else previewing = true },
            contentAlignment = Alignment.Center
        ) {
            if (thumbnail != null) {
                Image(thumbnail, contentDescription = item?.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                IconButton(onClick = onRemove, modifier = Modifier.align(Alignment.TopEnd)) {
                    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.content_description_remove_reference), modifier = Modifier.padding(4.dp).size(16.dp))
                    }
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    Icon(
                        if (still) Icons.Rounded.AddPhotoAlternate else Icons.Rounded.VideoCall,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        stringResource(if (still) R.string.h3_edit_choose_image else R.string.h3_edit_choose_video),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
        Text(
            stringResource(if (still) R.string.h3_edit_hint_image else R.string.h3_edit_hint_video),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AddButton(
                if (still) Icons.Rounded.AddPhotoAlternate else Icons.Rounded.VideoCall,
                if (item == null) R.string.h3_edit_choose else R.string.h3_edit_change,
                onChoose,
                Modifier.weight(1f)
            )
            if (still) {
                AddButton(Icons.Rounded.Crop, R.string.h3_edit_crop_erase, { item?.let(onCropErase) }, Modifier.weight(1f))
            } else {
                AddButton(Icons.Rounded.Movie, R.string.button_films, onFilms, Modifier.weight(1f))
            }
        }
        if (!still && item != null) {
            AddButton(Icons.Rounded.AddPhotoAlternate, R.string.h3_edit_continue, { onContinue(item) }, Modifier.fillMaxWidth())
        }
    }
}


/**
 * Saved sets: the current references and prompt saved under a name, and the saved ones to load (which replaces the
 * references and the prompt) or delete.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ReferenceSetsSheet(viewModel: ReferenceToVideoViewModel, hasContent: Boolean, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableStateOf(0) }
    val sets by androidx.compose.runtime.produceState<List<sh.hnet.comfychair.viewmodel.ReferenceSet>?>(null, refresh) {
        value = viewModel.listSets(context)
    }
    var naming by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf<sh.hnet.comfychair.viewmodel.ReferenceSet?>(null) }
    var deleting by remember { mutableStateOf<sh.hnet.comfychair.viewmodel.ReferenceSet?>(null) }

    if (naming) {
        var name by remember { mutableStateOf("") }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text(stringResource(R.string.sets_save_title)) },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.sets_name)) },
                    singleLine = true
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        naming = false
                        val chosen = name.trim()
                        scope.launch {
                            viewModel.saveSet(context, chosen)
                            refresh++
                        }
                    },
                    enabled = name.isNotBlank()
                ) { Text(stringResource(R.string.sets_save)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { naming = false }) { Text(stringResource(android.R.string.cancel)) }
            }
        )
    }
    loading?.let { set ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { loading = null },
            title = { Text(stringResource(R.string.sets_load_title, set.name)) },
            text = { Text(stringResource(R.string.sets_load_message)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    loading = null
                    viewModel.loadSet(context, set.id)
                    onDismiss()
                }) { Text(stringResource(R.string.sets_load)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { loading = null }) { Text(stringResource(android.R.string.cancel)) }
            }
        )
    }
    deleting?.let { set ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.sets_delete_title, set.name)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    deleting = null
                    scope.launch {
                        viewModel.deleteSet(context, set.id)
                        refresh++
                    }
                }) { Text(stringResource(R.string.sets_delete)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { deleting = null }) { Text(stringResource(android.R.string.cancel)) }
            }
        )
    }

    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text(stringResource(R.string.sets_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.sets_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
            Button(
                onClick = { naming = true },
                enabled = hasContent,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
            ) { Text(stringResource(R.string.sets_save_current)) }
            val list = sets
            when {
                list == null -> Unit
                list.isEmpty() -> Text(
                    stringResource(R.string.sets_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(24.dp)
                )
                else -> androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier.heightIn(max = 480.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(list.size) { index ->
                        val set = list[index]
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable { if (hasContent) loading = set else { viewModel.loadSet(context, set.id); onDismiss() } }
                                .padding(8.dp)
                        ) {
                            val thumb = remember(set.thumbnail) { set.thumbnail?.asImageBitmap() }
                            Box(
                                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                contentAlignment = Alignment.Center
                            ) {
                                if (thumb != null) {
                                    Image(thumb, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                                } else {
                                    Icon(Icons.Rounded.Bookmarks, contentDescription = null)
                                }
                            }
                            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(set.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    androidx.compose.ui.res.pluralStringResource(R.plurals.sets_count, set.count, set.count) +
                                        if (set.prompt.isNotBlank()) " · " + set.prompt else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { deleting = set }) {
                                Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.sets_delete))
                            }
                        }
                    }
                }
            }
        }
    }
}

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package sh.hnet.comfychair.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import sh.hnet.comfychair.ui.components.MediaActionsSheet
import sh.hnet.comfychair.ui.components.StackButton
import sh.hnet.comfychair.ui.components.mediaActionGroups
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import sh.hnet.comfychair.viewmodel.MediaViewerItem
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import sh.hnet.comfychair.R
import sh.hnet.comfychair.cache.MediaCache
import sh.hnet.comfychair.cache.MediaCacheKey
import sh.hnet.comfychair.ui.components.ErrorSnackbars
import sh.hnet.comfychair.ui.components.ImageViewer
import sh.hnet.comfychair.ui.components.LocalPagerHandoff
import sh.hnet.comfychair.ui.components.MetadataBottomSheet
import sh.hnet.comfychair.ui.components.PagerHandoff
import sh.hnet.comfychair.ui.components.SharedVideoPlayer
import sh.hnet.comfychair.ui.components.SourceMedia
import sh.hnet.comfychair.ui.components.SourceTarget
import sh.hnet.comfychair.ui.components.VideoPlayer
import sh.hnet.comfychair.ui.components.VideoScaleMode
import sh.hnet.comfychair.ui.components.ViewerCloseFrom
import sh.hnet.comfychair.ui.components.ViewerPlaybackCard
import sh.hnet.comfychair.ui.components.dialogs.ConfirmDialog
import sh.hnet.comfychair.ui.components.keepFromDismiss
import sh.hnet.comfychair.ui.components.pagerHandoff
import sh.hnet.comfychair.ui.components.rememberLazyBitmap
import sh.hnet.comfychair.ui.components.rememberViewerDismissState
import sh.hnet.comfychair.ui.components.shared.CircleArrowButton
import sh.hnet.comfychair.ui.components.viewerSwipeToDismiss
import sh.hnet.comfychair.util.AppErrors
import sh.hnet.comfychair.util.MediaExport
import sh.hnet.comfychair.util.AngleMaker
import sh.hnet.comfychair.util.PictureTester
import sh.hnet.comfychair.util.WallMaker
import sh.hnet.comfychair.viewmodel.MediaViewerEvent
import sh.hnet.comfychair.viewmodel.MediaViewerViewModel
import sh.hnet.comfychair.viewmodel.ViewerMode

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MediaViewerScreen(
    viewModel: MediaViewerViewModel,
    onClose: () -> Unit,
    onUseAsSource: (SourceTarget, SourceMedia) -> Unit,
    onRequestClose: (ViewerCloseFrom) -> Boolean = { false },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()

    val currentMetadata by viewModel.currentMetadata.collectAsState()
    val isLoadingMetadata by viewModel.isLoadingMetadata.collectAsState()
    val scope = rememberCoroutineScope()

    // Layout constants - 8dp because navigationBarsPadding() adds ~24dp, totaling ~32dp like Workflow Editor
    val toolbarBottomPadding = 8.dp

    // Swipe down (and predictive back) to close: the media shrinks, rounds and the backdrop fades
    val dismiss = rememberViewerDismissState()
    val overlaysShown = uiState.isUiVisible && !dismiss.active
    val currentIsVideo = uiState.currentItem?.isVideo == true || uiState.currentVideoUri != null
    val density = LocalDensity.current
    // A zoomed medium's drag past its edge moves the pages; released, they settle by how far and how fast (as the
    // family's Gallery)
    val handoff = remember { PagerHandoff() }
    val flingPx = with(density) { 400.dp.toPx() }
    // Back into the origin when the host can fly it there, else a fade
    fun animateClose() {
        if (dismiss.closing) return
        if (onRequestClose(dismiss.closeFrom(with(density) { 28.dp.toPx() }))) {
            dismiss.markClosing()
        } else {
            scope.launch {
                dismiss.fadeOut()
                onClose()
            }
        }
    }

    // Metadata bottom sheet state
    var showMetadataSheet by remember { mutableStateOf(false) }
    // File info: the shown file's resolution, size and (a clip) length, frames and sound
    var showFileStats by remember { mutableStateOf(false) }
    var fileStats by remember { mutableStateOf<sh.hnet.comfychair.util.FileStats?>(null) }
    var fileStatsFailed by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    // The app's errors while the viewer is open (the main screens' snackbars are under it)
    ErrorSnackbars(snackbarHostState)
    // Each opening of the viewer starts with the sound on
    LaunchedEffect(Unit) { SharedVideoPlayer.startViewerSession() }
    // Results of the job about to be deleted, while asking (only when there's more than the one shown)
    var confirmJobDeletion by remember { mutableStateOf<Int?>(null) }
    // Playback card: uses of its controls (restart the auto-hide), the slider being held
    var playbackInteractions by remember { mutableIntStateOf(0) }
    var seeking by remember { mutableStateOf(false) }
    // Everything that can be done with it: More, or held
    var videoActions by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.currentIndex) { videoActions = false }
    val haptics = LocalHapticFeedback.current
    fun tapped() = viewModel.toggleUiVisibility()
    fun openActions() {
        // A video stops on the frame shown, which Animate from here takes
        if (currentIsVideo) SharedVideoPlayer.pause()
        viewModel.setUiVisible(true)
        videoActions = true
    }
    fun held() {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        openActions()
    }
    var bottomControlsHeight by remember { mutableIntStateOf(0) }
    val resources = LocalResources.current

    // Load metadata when sheet is shown
    LaunchedEffect(showMetadataSheet) {
        if (showMetadataSheet) {
            viewModel.loadMetadata()
        }
    }

    // System back: the same shrink as the swipe, driven by the back progress; cancelling brings the media back
    PredictiveBackHandler(enabled = !dismiss.closing) { progress ->
        val wasPlaying = pauseVideo(context, currentIsVideo)
        try {
            dismiss.start()
            progress.collect { dismiss.backProgress(it.progress) }
            animateClose()
        } catch (e: CancellationException) {
            scope.launch {
                dismiss.settle()
                if (wasPlaying) resumeVideo(context)
            }
            throw e
        }
    }

    // Handle events
    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is MediaViewerEvent.ShowToast -> {
                    AppErrors.notify(context, event.messageResId)
                }
                is MediaViewerEvent.ItemDeleted -> {
                    // Items list changed, pager will recompose with new key
                }
                is MediaViewerEvent.DeletionPending -> {
                    // A new deletion replaces the previous Undo (already sent to the server)
                    snackbarHostState.currentSnackbarData?.dismiss()
                    scope.launch {
                        val result = snackbarHostState.showSnackbar(
                            message = resources.getQuantityString(R.plurals.msg_deleted_from_history, event.count, event.count),
                            actionLabel = resources.getString(R.string.button_undo),
                            duration = SnackbarDuration.Short
                        )
                        if (result == SnackbarResult.ActionPerformed) viewModel.undoDeletion(event.id)
                        else viewModel.commitDeletion(event.id)
                    }
                }
                is MediaViewerEvent.Close -> {
                    animateClose()
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            // Fades out while swiping down, revealing the screen underneath (the window is translucent)
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = dismiss.backdropAlpha))
            .onSizeChanged { dismiss.containerHeight = it.height }
            .viewerSwipeToDismiss(
                state = dismiss,
                onStart = { pauseVideo(context, currentIsVideo) },
                onClose = { animateClose() },
                onSettle = { wasPlaying -> if (wasPlaying) resumeVideo(context) }
            )
    ) {
        // Media content, moved, scaled and rounded by the swipe (the gesture above reads untransformed positions)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = dismiss.offset
                    val scale = 1f - 0.15f * dismiss.progress
                    scaleX = scale
                    scaleY = scale
                    alpha = dismiss.contentAlpha
                    shape = RoundedCornerShape(28.dp * dismiss.progress)
                    clip = dismiss.progress > 0f
                }
        ) {
        when (uiState.mode) {
            ViewerMode.GALLERY -> {
                if (uiState.items.isNotEmpty()) {
                    // Key the pager by items list identity to force recreation on deletion
                    val itemsKey = uiState.items.map { "${it.promptId}_${it.filename}" }.joinToString(",")

                    key(itemsKey) {
                        val pagerState = rememberPagerState(
                            initialPage = uiState.currentIndex.coerceIn(0, uiState.items.size - 1),
                            pageCount = { uiState.items.size }
                        )

                        // Cancelled with this pager when the list changes; the handoff then ends with it
                        val pagerScope = rememberCoroutineScope()
                        DisposableEffect(Unit) { onDispose { handoff.active = false } }
                        // Right to left, the pages run the other way than the finger's screen movement
                        val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
                        fun settlePages(screenVx: Float) {
                            val vx = screenVx * direction
                            pagerScope.launch {
                                val position = pagerState.currentPage + pagerState.currentPageOffsetFraction
                                val target = when {
                                    vx < -flingPx -> floor(position).toInt() + 1
                                    vx > flingPx -> ceil(position).toInt() - 1
                                    else -> position.roundToInt()
                                }.coerceIn(0, (pagerState.pageCount - 1).coerceAtLeast(0))
                                try {
                                    pagerState.animateScrollToPage(target)
                                } finally {
                                    // Only now is a page settled: the medium left behind goes back to fitted once off screen
                                    handoff.active = false
                                }
                            }
                        }

                        // Sync pager state with ViewModel (user swipes). While the viewer itself moves the pages (a zoomed
                        // medium's drag past its edge, and its settling) the page in the middle of the move isn't the
                        // current one: the medium left behind would change (a video to its still) half-way
                        LaunchedEffect(pagerState) {
                            snapshotFlow { if (handoff.active) null else pagerState.currentPage }
                                .filterNotNull()
                                .collect { page ->
                                    if (page != uiState.currentIndex) {
                                        viewModel.setCurrentIndex(page)

                                        // Update cache priorities based on new position
                                        val allKeys = uiState.items.map {
                                            MediaCacheKey(it.promptId, it.filename)
                                        }
                                        MediaCache.updateNavigationPriorities(page, allKeys)
                                    }
                                }
                        }

                        HorizontalPager(
                            state = pagerState,
                            // Around the pages, so it doesn't move with the pages it moves
                            modifier = Modifier
                                .fillMaxSize()
                                .pagerHandoff(handoff, onDrag = { dx -> pagerState.dispatchRawDelta(-dx * direction) }, onRelease = ::settlePages),
                            key = { index -> "${uiState.items[index].promptId}_${uiState.items[index].filename}" }
                        ) { page ->
                            val item = uiState.items[page]
                            // The ViewModel's item (its video, its loading), which stays put while a handoff moves the pages
                            val isCurrentPage = page == uiState.currentIndex
                            val cacheKey = MediaCacheKey(item.promptId, item.filename)

                            // Lazy load bitmap from cache
                            val (bitmap, isBitmapLoading) = rememberLazyBitmap(
                                cacheKey = cacheKey,
                                isVideo = item.isVideo,
                                subfolder = item.subfolder,
                                type = item.type
                            )

                            // Video URI only needed for current page (VideoPlayer)
                            val videoUri = if (isCurrentPage && item.isVideo) uiState.currentVideoUri else null

                            // Show loading if content not available yet
                            val showLoading = if (isCurrentPage) {
                                uiState.isLoading && (if (item.isVideo) videoUri == null else bitmap == null)
                            } else {
                                isBitmapLoading
                            }

                            // Use clipToBounds to ensure content doesn't bleed during transitions
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clipToBounds()
                            ) {
                                // A zoomed medium hands the rest of a drag past its edge to the pages
                                CompositionLocalProvider(LocalPagerHandoff provides handoff) {
                                    MediaContent(
                                        isVideo = item.isVideo,
                                        bitmap = bitmap,
                                        videoUri = videoUri,
                                        isLoading = showLoading,
                                        onSingleTap = ::tapped,
                                        onHold = ::held,
                                        cacheKey = cacheKey
                                    )
                                }
                            }
                        }

                        // Navigation arrows need pagerState, so move them inside
                        // Left navigation arrow
                        if (uiState.totalCount > 1) {
                            AnimatedVisibility(
                                visible = overlaysShown && uiState.currentIndex > 0,
                                enter = fadeIn(animationSpec = tween(250)),
                                exit = fadeOut(animationSpec = tween(250)),
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(start = 16.dp)
                            ) {
                                CircleArrowButton(
                                    forward = false,
                                    onClick = {
                                        scope.launch {
                                            pagerState.animateScrollToPage(pagerState.currentPage - 1)
                                        }
                                    },
                                    contentDescription = stringResource(R.string.media_viewer_previous),
                                    size = 48.dp,
                                    iconSize = 32.dp
                                )
                            }

                            // Right navigation arrow
                            AnimatedVisibility(
                                visible = overlaysShown && uiState.currentIndex < uiState.totalCount - 1,
                                enter = fadeIn(animationSpec = tween(250)),
                                exit = fadeOut(animationSpec = tween(250)),
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = 16.dp)
                            ) {
                                CircleArrowButton(
                                    forward = true,
                                    onClick = {
                                        scope.launch {
                                            pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                        }
                                    },
                                    contentDescription = stringResource(R.string.media_viewer_next),
                                    size = 48.dp,
                                    iconSize = 32.dp
                                )
                            }
                        }
                    }
                }
            }
            ViewerMode.SINGLE -> {
                val item = uiState.currentItem
                MediaContent(
                    isVideo = item?.isVideo ?: false,
                    bitmap = uiState.currentBitmap,
                    videoUri = uiState.currentVideoUri,
                    isLoading = uiState.isLoading,
                    onSingleTap = ::tapped,
                    onHold = ::held
                )
            }
        }
        }

        // Counter chip (gallery mode only, when multiple items)
        if (uiState.mode == ViewerMode.GALLERY && uiState.totalCount > 1) {
            AnimatedVisibility(
                visible = overlaysShown,
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    Text(
                        text = "${uiState.currentIndex + 1} / ${uiState.totalCount}",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        // Back at the top start, centered with the counter chip
        AnimatedVisibility(
            visible = overlaysShown,
            enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(top = 10.dp, start = 16.dp)
        ) {
            FilledTonalIconButton(
                onClick = { animateClose() },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier.size(48.dp)
            ) {
                Icon(ImageVector.vectorResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.content_description_back))
            }
        }

        // Playback of a video page: the overlays hide after a few seconds of playback without interaction (as the
        // system's "time to take action" says), never while paused, ended, seeking, with a menu open or with TalkBack
        val playback by SharedVideoPlayer.state.collectAsState()
        val accessibility = remember { context.getSystemService(AccessibilityManager::class.java) }
        LaunchedEffect(
            currentIsVideo, playback.isPlaying, uiState.isUiVisible, playbackInteractions, seeking, videoActions,
            showMetadataSheet, confirmJobDeletion
        ) {
            if (!currentIsVideo || !playback.isPlaying || !uiState.isUiVisible || seeking || videoActions ||
                showMetadataSheet || confirmJobDeletion != null || accessibility?.isTouchExplorationEnabled == true
            ) return@LaunchedEffect
            val timeout = accessibility?.getRecommendedTimeoutMillis(
                AUTO_HIDE_MS, AccessibilityManager.FLAG_CONTENT_CONTROLS
            ) ?: AUTO_HIDE_MS
            delay(timeout.toLong())
            viewModel.setUiVisible(false)
        }
        // A video that ended (looping off) brings the overlays back
        LaunchedEffect(playback.ended) {
            if (playback.ended && currentIsVideo) viewModel.setUiVisible(true)
        }

        // What can be done with the item
        fun use(target: SourceTarget, currentFrame: Boolean) {
            scope.launch {
                // Read before closing: the viewer's state is cleared on close
                val media = if (currentFrame && target == SourceTarget.CARRY_ON) {
                    viewModel.stoppedVideo(SharedVideoPlayer.positionMs(), SharedVideoPlayer.state.value.frameRate)
                } else if (currentFrame) {
                    // The frame on screen (playback paused when the menu opened)
                    viewModel.currentFrame(SharedVideoPlayer.positionMs(), SharedVideoPlayer.state.value.frameRate)
                        ?.let { SourceMedia.Image(it) }
                        ?: run {
                            AppErrors.report(context, R.string.error_frame_unreadable)
                            return@launch
                        }
                } else {
                    viewModel.currentSourceMedia()
                }
                if (media != null) {
                    onUseAsSource(target, media)
                    onClose()
                } else {
                    val messageRes = if (uiState.currentItem?.isVideo == true) {
                        R.string.error_source_video_unreadable
                    } else {
                        R.string.error_failed_load_image
                    }
                    AppErrors.report(context, messageRes)
                }
            }
        }
        val delete: (() -> Unit)? = if (uiState.mode == ViewerMode.GALLERY) {
            {
                // The server deletes whole jobs: with more results than this one, ask first
                val job = uiState.currentItem?.promptId
                val count = uiState.items.count { it.promptId == job }
                if (count > 1) confirmJobDeletion = count else viewModel.deleteCurrentItem()
            }
        } else null
        val saveFrame: () -> Unit = {
            SharedVideoPlayer.pause()
            scope.launch {
                val frame = viewModel.currentFrame(SharedVideoPlayer.positionMs(), SharedVideoPlayer.state.value.frameRate)
                if (frame == null) {
                    AppErrors.report(context, R.string.error_frame_unreadable)
                } else {
                    val saved = MediaExport.saveImage(context, frame, "ComfyChair-frame")
                    AppErrors.notify(context, if (saved) R.string.msg_frame_saved else R.string.error_frame_not_saved)
                }
            }
        }
        val walls by WallMaker.walls.collectAsState()
        val ofWall = remember(walls, uiState.currentItem) { uiState.currentItem?.promptId?.let(WallMaker::ofJob) }
        LaunchedEffect(viewModel) {
            WallMaker.replaced.collect { (job, full) -> viewModel.replace(job, MediaViewerItem(full.promptId.orEmpty(), full.file.orEmpty(), full.folder, full.type, isVideo = false)) }
        }
        val ofTest = uiState.currentItem?.promptId?.let(PictureTester::ofJob)
        val ofAngles = uiState.currentItem?.promptId?.let(AngleMaker::ofJob)
        val keep = ofAngles?.let { one -> { AngleMaker.keep(one.id) } } ?: ofWall?.promptId?.let { job -> { WallMaker.keep(job) } } ?: ofTest?.promptId?.let { job -> { PictureTester.keep(job) } }
        if (videoActions) MediaActionsSheet(
            mediaActionGroups(
                isVideo = currentIsVideo,
                use = ::use,
                frames = currentIsVideo,
                onSave = { viewModel.saveCurrentItem() },
                onSaveFrame = if (currentIsVideo) saveFrame else null,
                onShare = { viewModel.shareCurrentItem() },
                onKeep = keep?.let { { AppErrors.notify(context, if (it()) R.string.wall_kept else R.string.wall_unkept) } },
                kept = ofWall?.kept == true || ofTest?.kept == true || ofAngles?.kept == true,
                onInfo = { showMetadataSheet = true },
                onFileStats = { showFileStats = true },
                onDelete = delete
            ),
            onDismiss = { videoActions = false }
        )

        // At the bottom: for a video its playback card, in the corner where the thumb is; under it what's done most often
        // with the item, by name, and More for the rest
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = toolbarBottomPadding)
                .onSizeChanged { bottomControlsHeight = it.height }
        ) {
            // Which of a test or which angle this is, as one swipes from one to the next
            (ofAngles?.let { stringResource(angleName(it.angle)) } ?: uiState.currentItem?.promptId?.let(PictureTester::nameOf))?.let { name ->
                Text(
                    name, style = MaterialTheme.typography.labelLarge, color = Color.White,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
            if (ofWall?.growing == true) Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.6f), contentColor = Color.White) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                    Text(stringResource(R.string.wall_growing), style = MaterialTheme.typography.labelLarge)
                }
            }
            AnimatedVisibility(
                visible = overlaysShown && currentIsVideo,
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
                modifier = Modifier.padding(horizontal = 8.dp)
            ) {
                ViewerPlaybackCard(
                    onInteraction = { playbackInteractions++ },
                    onDraggingChange = { seeking = it },
                    // The next clip starts from the frame it's stopped on; what comes after that frame is left out
                    onAnimate = {
                        SharedVideoPlayer.pause()
                        scope.launch {
                            val stopped = viewModel.stoppedVideo(SharedVideoPlayer.positionMs(), SharedVideoPlayer.state.value.frameRate)
                            if (stopped == null) {
                                AppErrors.report(context, R.string.error_frame_unreadable)
                            } else {
                                onUseAsSource(SourceTarget.CARRY_ON, stopped)
                                onClose()
                            }
                        }
                    },
                    onCopy = { share ->
                        SharedVideoPlayer.pause()
                        viewModel.sharpCopy(SharedVideoPlayer.state.value.look, share)
                    },
                    modifier = Modifier.keepFromDismiss(dismiss)
                )
            }
            AnimatedVisibility(
                visible = overlaysShown,
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
                modifier = Modifier.padding(horizontal = 8.dp)
            ) {
                ViewerActionBar(
                    isVideo = currentIsVideo,
                    onSave = { viewModel.saveCurrentItem() },
                    onUpscale = { use(SourceTarget.PROCESS, false) },
                    onEdit = { use(if (currentIsVideo) SourceTarget.H3_EDIT_VIDEO else SourceTarget.H3_EDIT_IMAGE, false) },
                    onAnimate = { use(SourceTarget.CARRY_ON, false) },
                    onFilm = { use(SourceTarget.FILM, false) },
                    onMore = ::openActions,
                    modifier = Modifier.keepFromDismiss(dismiss)
                )
            }
        }

        // Undo of a deletion, above the toolbar
        SnackbarHost(
            snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = toolbarBottomPadding + with(density) { bottomControlsHeight.toDp() } + 8.dp)
        ) { data ->
            Snackbar(data, shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.padding(horizontal = 12.dp))
        }

        if (showFileStats) {
            val statsItem = uiState.currentItem
            val statsBitmap = uiState.currentBitmap
            val statsVideo = uiState.currentVideoUri
            LaunchedEffect(statsItem, statsBitmap, statsVideo) {
                fileStats = null
                fileStatsFailed = false
                val stats = if (currentIsVideo) sh.hnet.comfychair.util.FileStats.ofVideo(context, statsItem, statsVideo)
                    else sh.hnet.comfychair.util.FileStats.ofImage(statsItem, statsBitmap)
                fileStats = stats
                fileStatsFailed = stats == null
            }
            sh.hnet.comfychair.ui.components.FileStatsSheet(fileStats, fileStatsFailed, onDismiss = { showFileStats = false })
        }

        // Metadata bottom sheet
        if (showMetadataSheet) {
            MetadataBottomSheet(
                metadata = currentMetadata,
                isLoading = isLoadingMetadata,
                onDismiss = { showMetadataSheet = false }
            )
        }
    }
    confirmJobDeletion?.let { count ->
        ConfirmDialog(
            title = pluralStringResource(R.plurals.title_delete_job_results, count, count),
            text = stringResource(R.string.msg_delete_job_results),
            confirmLabel = stringResource(R.string.button_delete),
            icon = ImageVector.vectorResource(R.drawable.ic_delete),
            destructive = true,
            onConfirm = {
                confirmJobDeletion = null
                viewModel.deleteCurrentItem()
            },
            onDismiss = { confirmJobDeletion = null }
        )
    }
}

/** What's done most often with a picture or clip, each by its name, and everything else behind More. */
@Composable
private fun ViewerActionBar(
    isVideo: Boolean,
    onSave: () -> Unit,
    onUpscale: () -> Unit,
    onEdit: () -> Unit,
    onAnimate: () -> Unit,
    onFilm: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = modifier.widthIn(max = 420.dp).fillMaxWidth()
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            @Composable
            fun action(icon: Int, label: Int, onClick: () -> Unit) = StackButton(
                ImageVector.vectorResource(icon), stringResource(label), onClick, Modifier.weight(1f).heightIn(min = 52.dp), tint = MaterialTheme.colorScheme.onSurface, iconSize = 24.dp
            )
            action(R.drawable.ic_download, R.string.media_viewer_save, onSave)
            action(R.drawable.ic_auto_fix_high, R.string.action_upscale, onUpscale)
            action(R.drawable.ic_edit, R.string.h3_edit, onEdit)
            if (isVideo) action(R.drawable.ic_movie, R.string.action_to_film, onFilm)
            else action(R.drawable.ic_animation, R.string.action_animate, onAnimate)
            action(R.drawable.ic_more_horiz, R.string.action_more, onMore)
        }
    }
}

@Composable
private fun MediaContent(
    isVideo: Boolean,
    bitmap: Bitmap?,
    videoUri: Uri?,
    isLoading: Boolean,
    onSingleTap: () -> Unit,
    onHold: () -> Unit,
    cacheKey: MediaCacheKey? = null
) {
    // Transparent: the viewer's backdrop is behind, and fades while swiping down
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        when {
            isVideo && videoUri != null -> {
                // Current video page: show VideoPlayer
                VideoPlayer(
                    videoUri = videoUri,
                    modifier = Modifier.fillMaxSize(),
                    // The viewer's sound (on when it opens) and its loop setting
                    surface = SharedVideoPlayer.Surface.VIEWER,
                    scaleMode = VideoScaleMode.FIT,
                    enableZoom = true,
                    onSingleTap = onSingleTap,
                    onHold = onHold,
                    cacheKey = cacheKey
                )
            }
            bitmap != null -> {
                // Image OR video thumbnail (for non-current video pages)
                ImageViewer(
                    bitmap = bitmap,
                    modifier = Modifier.fillMaxSize(),
                    onSingleTap = onSingleTap,
                    onHold = onHold
                )
            }
            isVideo || isLoading -> {
                // Video pages without content always show spinner (never black)
                // This handles the case where thumbnail is not yet in cache
                // Contained: stays visible on any media behind it
                ContainedLoadingIndicator()
            }
            // Fallback: only images without bitmap and not loading show black
        }
    }
}

/**
 * Pause the shared player while the media is dragged (a video only).
 *
 * @return Whether it was playing, to resume if the media settles back
 */
private fun pauseVideo(context: Context, isVideo: Boolean): Boolean {
    if (!isVideo) return false
    val player = SharedVideoPlayer.getPlayer(context)
    val playing = player.isPlaying
    if (playing) player.pause()
    return playing
}

private fun resumeVideo(context: Context) {
    SharedVideoPlayer.getPlayer(context).play()
}

// Overlays hide after this long of playback without interaction (adjusted by the system's accessibility timeout)
private const val AUTO_HIDE_MS = 3000

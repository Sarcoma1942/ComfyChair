package sh.hnet.comfychair.ui.navigation

import android.annotation.SuppressLint
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.R
import sh.hnet.comfychair.navigation.MainRoute
import sh.hnet.comfychair.navigation.SettingsRoute
import sh.hnet.comfychair.queue.JobRegistry
import sh.hnet.comfychair.queue.JobStatus
import sh.hnet.comfychair.ui.components.ErrorSnackbars
import sh.hnet.comfychair.ui.components.LocalAppSnackbarHostState
import sh.hnet.comfychair.ui.components.LocalAppSnackbarScope
import sh.hnet.comfychair.ui.components.LocalCoveredByMediaViewer
import sh.hnet.comfychair.ui.components.LocalMediaOrigins
import sh.hnet.comfychair.ui.components.LocalMediaViewer
import sh.hnet.comfychair.ui.components.MainTab
import sh.hnet.comfychair.ui.components.MediaOrigins
import sh.hnet.comfychair.ui.components.MediaViewerOpener
import sh.hnet.comfychair.ui.components.MediaViewerOverlay
import sh.hnet.comfychair.ui.components.SourceMedia
import sh.hnet.comfychair.ui.components.SourceTarget
import sh.hnet.comfychair.ui.components.UseAsSource
import sh.hnet.comfychair.ui.components.WhatsNew
import sh.hnet.comfychair.ui.components.generation.LocalSourceSwitchAnchors
import sh.hnet.comfychair.ui.components.generation.SourceSwitchAnchors
import sh.hnet.comfychair.ui.components.generation.SourceSwitchOverlay
import sh.hnet.comfychair.ui.components.shared.FORM_PAGE_SNACKBAR_LIFT
import sh.hnet.comfychair.ui.components.shared.LocalSnackbarLift
import sh.hnet.comfychair.ui.screens.AboutSettingsScreen
import sh.hnet.comfychair.ui.screens.GalleryScreen
import sh.hnet.comfychair.ui.screens.ImageToImageScreen
import sh.hnet.comfychair.ui.screens.ImageToVideoScreen
import sh.hnet.comfychair.ui.screens.LibraryScreen
import sh.hnet.comfychair.ui.screens.LicenseSettingsScreen
import sh.hnet.comfychair.ui.screens.LicensesSettingsScreen
import sh.hnet.comfychair.ui.screens.ServerImportScreen
import sh.hnet.comfychair.ui.screens.ServerSettingsScreen
import sh.hnet.comfychair.ui.screens.SettingsRootScreen
import sh.hnet.comfychair.ui.screens.TextToImageScreen
import sh.hnet.comfychair.ui.screens.TextToVideoScreen
import sh.hnet.comfychair.ui.screens.VideoToVideoScreen
import sh.hnet.comfychair.ui.screens.ReferenceToVideoScreen
import sh.hnet.comfychair.ui.components.generation.FilmsSheet
import sh.hnet.comfychair.update.UpdatePrompt
import sh.hnet.comfychair.util.MediaExport
import sh.hnet.comfychair.ui.components.SharedVideoPlayer
import sh.hnet.comfychair.ui.components.DockSection
import sh.hnet.comfychair.ui.components.DockTools
import sh.hnet.comfychair.ui.components.LocalDockTools
import sh.hnet.comfychair.ui.components.MainDock
import sh.hnet.comfychair.ui.components.generation.DockQueue
import sh.hnet.comfychair.ui.components.generation.QueueSheetHost
import sh.hnet.comfychair.ui.screens.FilmsScreen
import sh.hnet.comfychair.ui.screens.StoryScreen
import sh.hnet.comfychair.ui.screens.settings.LookSettingsPage
import sh.hnet.comfychair.ui.theme.AppLook
import sh.hnet.comfychair.ui.screens.StoryboardScreen
import sh.hnet.comfychair.ui.screens.WatchScreen
import sh.hnet.comfychair.ui.screens.WhatsNewSettingsScreen
import sh.hnet.comfychair.ui.screens.WorkflowDetailPage
import sh.hnet.comfychair.ui.screens.WorkflowsSettingsScreen
import sh.hnet.comfychair.ui.screens.settings.BackupSettingsPage
import sh.hnet.comfychair.ui.screens.settings.CacheSettingsPage
import sh.hnet.comfychair.ui.screens.settings.ConnectionSettingsPage
import sh.hnet.comfychair.ui.screens.settings.DebugLogSettingsPage
import sh.hnet.comfychair.ui.screens.settings.GenerationSettingsPage
import sh.hnet.comfychair.ui.screens.settings.LanguageSettingsPage
import sh.hnet.comfychair.ui.screens.settings.MediaPrivacySettingsPage
import sh.hnet.comfychair.ui.screens.settings.ResetSettingsPage
import sh.hnet.comfychair.ui.screens.settings.SettingsEventsHost
import sh.hnet.comfychair.ui.screens.settings.WorkflowEditorSettingsPage
import sh.hnet.comfychair.util.AppErrors
import sh.hnet.comfychair.util.FilmMaker
import sh.hnet.comfychair.util.VideoFrames
import sh.hnet.comfychair.viewmodel.GalleryViewModel
import sh.hnet.comfychair.viewmodel.GenerationViewModel
import sh.hnet.comfychair.viewmodel.ImageToImageViewModel
import sh.hnet.comfychair.viewmodel.ImageToVideoViewModel
import sh.hnet.comfychair.viewmodel.MediaViewerViewModel
import sh.hnet.comfychair.viewmodel.SettingsViewModel
import sh.hnet.comfychair.viewmodel.TextToImageViewModel
import sh.hnet.comfychair.viewmodel.TextToVideoViewModel
import sh.hnet.comfychair.viewmodel.VideoToVideoViewModel
import sh.hnet.comfychair.viewmodel.ReferenceToVideoViewModel
import sh.hnet.comfychair.viewmodel.WorkflowManagementViewModel

/**
 * Main navigation host, over the tabs at the bottom ([MainDock]): Create (H3's video, picture and edit, or the other
 * image and video workflows' screens), Previews, Films (all of them, Story and Storyboard), Gallery and Library (the
 * cards, and videos watched for more), and Settings with its pages.
 *
 * @param onLeftSettings Called with the route shown when the user leaves the Settings tab (a change made there may
 *   need the generation screens reloaded)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainNavHost(
    generationViewModel: GenerationViewModel,
    textToImageViewModel: TextToImageViewModel,
    imageToImageViewModel: ImageToImageViewModel,
    textToVideoViewModel: TextToVideoViewModel,
    imageToVideoViewModel: ImageToVideoViewModel,
    videoToVideoViewModel: VideoToVideoViewModel,
    referenceToVideoViewModel: ReferenceToVideoViewModel,
    stillImageViewModel: sh.hnet.comfychair.viewmodel.StillImageViewModel,
    storyboardViewModel: sh.hnet.comfychair.viewmodel.StoryboardViewModel,
    galleryViewModel: GalleryViewModel,
    mediaViewerViewModel: MediaViewerViewModel,
    settingsViewModel: SettingsViewModel,
    workflowManagementViewModel: WorkflowManagementViewModel,
    onLogout: () -> Unit,
    onLeftSettings: (route: String) -> Unit,
    startDestination: String = MainRoute.ReferenceToVideo.route,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController()
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    // A video being added to a film project: the Films sheet is open while it's set
    // A newer modded build on GitHub, offered once per start
    UpdatePrompt()

    var pendingFilmClip by remember { mutableStateOf<ByteArray?>(null) }
    // Set with it: only what's before this (ms) goes into the film, as the next clip is made from there
    var pendingFilmEnd by remember { mutableStateOf<Long?>(null) }
    // A processed clip asked to go on to a film: the film picker once it's done
    LaunchedEffect(Unit) {
        sh.hnet.comfychair.util.MediaProcessor.readyForFilm.collect {
            pendingFilmEnd = null
            pendingFilmClip = it
        }
    }
    // Upscale / smooth: what to do with the picture or clip sent here
    var pendingProcess by remember { mutableStateOf<SourceMedia?>(null) }
    pendingProcess?.let { media ->
        sh.hnet.comfychair.ui.components.generation.ProcessDialog(
            isVideo = media is SourceMedia.Video,
            onDismiss = { pendingProcess = null },
            onConfirm = { op, toFilm ->
                pendingProcess = null
                scope.launch {
                    val ok = sh.hnet.comfychair.util.MediaProcessor.submit(
                        context, generationViewModel,
                        image = (media as? SourceMedia.Image)?.bitmap,
                        video = (media as? SourceMedia.Video)?.bytes,
                        op = op, toFilm = toFilm, made = media.made
                    )
                    AppErrors.notify(context, if (ok) R.string.msg_process_queued else R.string.error_process_failed)
                }
            }
        )
    }

    // Sends a generated medium to a screen as its source and switches to that screen the way the navigation bar
    // does. The image screens take an image or a video's last frame, Video to Video a video (at most 100 MB).
    // Launched on the composition's (main) scope; the loaders move their reading to IO themselves, which lint's thread
    // inference (ThreadConstraint, AGP 9.5) takes for the launched block running on a worker thread
    @SuppressLint("ThreadConstraint")
    val useAsSource: UseAsSource = { target, load ->
        scope.launch {
            val media = load()
            if (media == null) {
                AppErrors.report(context, if (target == SourceTarget.VIDEO_TO_VIDEO) R.string.error_source_video_unreadable else R.string.error_failed_load_image)
                return@launch
            }
            if (media is SourceMedia.TooLargeVideo ||
                (target == SourceTarget.VIDEO_TO_VIDEO && media is SourceMedia.Video &&
                    media.bytes.size > VideoToVideoViewModel.MAX_SOURCE_BYTES)) {
                AppErrors.report(context, R.string.error_source_video_too_large)
                return@launch
            }
            if (target == SourceTarget.SAVE_FRAME) {
                val video = media as? SourceMedia.Video ?: return@launch
                // The shared player is the preview's: its position is the frame on screen
                SharedVideoPlayer.pause()
                val positionMs = SharedVideoPlayer.positionMs()
                val frame = withContext(Dispatchers.IO) { VideoFrames.frameAtTime(video.bytes, positionMs) }
                val saved = frame != null && MediaExport.saveImage(context, frame, "ComfyChair-frame")
                AppErrors.notify(context, if (saved) R.string.msg_frame_saved else R.string.error_frame_not_saved)
                return@launch
            }
            if (target == SourceTarget.FILM) {
                val video = media as? SourceMedia.Video ?: return@launch
                pendingFilmEnd = null
                pendingFilmClip = video.bytes
                return@launch
            }
            if (target == SourceTarget.WATCH) {
                val video = media as? SourceMedia.Video ?: return@launch
                sh.hnet.comfychair.util.VideoWatcher.ensureLoaded(context)
                sh.hnet.comfychair.util.VideoWatcher.addClip(context.getString(R.string.watch_clip_name), video.bytes)
                navController.navigateToScreen(MainRoute.Watch)
                return@launch
            }
            if (target == SourceTarget.PROCESS) {
                pendingProcess = media
                return@launch
            }
            val route = when (target) {
                SourceTarget.FILM, SourceTarget.SAVE_FRAME, SourceTarget.PROCESS, SourceTarget.WATCH -> return@launch
                SourceTarget.H3_EDIT_VIDEO -> {
                    val video = media as? SourceMedia.Video ?: return@launch
                    referenceToVideoViewModel.setEditVideoBytes(context, video.bytes)
                    MainRoute.ReferenceToVideo
                }
                SourceTarget.VIDEO_TO_VIDEO -> {
                    val video = media as? SourceMedia.Video ?: return@launch
                    if (!videoToVideoViewModel.useAsSource(context, video.bytes)) {
                        AppErrors.report(context, R.string.error_source_video_unreadable)
                        return@launch
                    }
                    MainRoute.VideoToVideo
                }
                SourceTarget.IMAGE_TO_IMAGE, SourceTarget.IMAGE_TO_VIDEO, SourceTarget.REFERENCE_TO_VIDEO,
                SourceTarget.CARRY_ON, SourceTarget.H3_STILL, SourceTarget.H3_EDIT_IMAGE -> {
                    val bitmap = when (media) {
                        is SourceMedia.Image -> media.bitmap
                        is SourceMedia.Video -> withContext(Dispatchers.IO) { VideoFrames.lastFrame(media.bytes) }
                        is SourceMedia.Stopped -> media.frame
                        SourceMedia.TooLargeVideo -> null
                    }
                    if (bitmap == null) {
                        AppErrors.report(context, R.string.error_last_frame_unreadable)
                        return@launch
                    }
                    if (target == SourceTarget.REFERENCE_TO_VIDEO || target == SourceTarget.CARRY_ON) {
                        referenceToVideoViewModel.onEditModeChange(false)
                        referenceToVideoViewModel.addBitmapReference(context, bitmap, start = target == SourceTarget.CARRY_ON)
                        MainRoute.ReferenceToVideo
                    } else if (target == SourceTarget.H3_STILL) {
                        stillImageViewModel.onEditModeChange(false)
                        stillImageViewModel.addBitmapReference(context, bitmap)
                        MainRoute.H3Still
                    } else if (target == SourceTarget.H3_EDIT_IMAGE) {
                        stillImageViewModel.setEditBitmap(context, bitmap)
                        MainRoute.H3Still
                    } else if (target == SourceTarget.IMAGE_TO_IMAGE) {
                        imageToImageViewModel.useAsSource(context, bitmap)
                        MainRoute.ImageToImage
                    } else {
                        imageToVideoViewModel.useAsSource(context, bitmap)
                        MainRoute.ImageToVideo
                    }
                }
            }
            navController.navigateToScreen(route)
            // Animate from here: what the clip has up to there, for a film to go on with the new one
            if (media is SourceMedia.Stopped && media.endMs > 0) {
                pendingFilmEnd = media.endMs
                pendingFilmClip = media.video
            }
        }
    }

    pendingFilmClip?.let { clip ->
        FilmsSheet(onDismiss = { pendingFilmClip = null }, onScenes = { navController.navigateToScreen(MainRoute.Storyboard) }, pendingClip = clip, pendingEndMs = pendingFilmEnd)
    }

    // Reuse on an output's details: its recipe goes back to the H3 section that made it
    LaunchedEffect(Unit) {
        sh.hnet.comfychair.util.RecipeReuse.requests.collect { metadata ->
            mediaViewerViewModel.close()
            if (metadata.h3Kind == "still") {
                stillImageViewModel.applyRecipe(context, metadata)
                navController.navigateToScreen(MainRoute.H3Still)
            } else {
                referenceToVideoViewModel.applyRecipe(context, metadata)
                navController.navigateToScreen(MainRoute.ReferenceToVideo)
            }
        }
    }

    // The media viewer, over everything below (navigation bar included)
    val viewerOpen by mediaViewerViewModel.isOpen.collectAsState()
    val mediaViewer = remember(mediaViewerViewModel) { MediaViewerOpener(context, mediaViewerViewModel) }
    val mediaOrigins = remember { MediaOrigins() }

    val resources = LocalResources.current
    val currentEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentEntry?.destination?.route
    val currentScreen = mainRouteOf(currentRoute)
    val currentTab = currentScreen?.outputTab
    val sourceSwitchAnchors = remember { SourceSwitchAnchors() }

    // A change in Settings may need the generation screens reloaded: tell the activity when the user leaves the tab
    var wasInSettings by remember { mutableStateOf(false) }
    LaunchedEffect(currentRoute) {
        val inSettings = isSettingsRoute(currentRoute)
        if (wasInSettings && !inSettings && currentRoute != null) onLeftSettings(currentRoute)
        wasInSettings = inSettings
    }

    // The screen used last of each maker, and in Create, so they open where the user left them
    var lastOtherRoute by rememberSaveable { mutableStateOf(MainRoute.TextToImage.route) }
    var lastImageRoute by rememberSaveable { mutableStateOf(MainRoute.TextToImage.route) }
    var lastVideoRoute by rememberSaveable { mutableStateOf(MainRoute.TextToVideo.route) }
    var lastH3Route by rememberSaveable { mutableStateOf(MainRoute.ReferenceToVideo.route) }
    var lastCreateRoute by rememberSaveable { mutableStateOf(MainRoute.ReferenceToVideo.route) }
    var lastFilmsRoute by rememberSaveable { mutableStateOf(MainRoute.Films.route) }
    var lastLibraryRoute by rememberSaveable { mutableStateOf(MainRoute.Library.route) }
    val h3StillState by stillImageViewModel.uiState.collectAsState()
    val h3VideoState by referenceToVideoViewModel.uiState.collectAsState()
    // Edit is H3's two screens turned to editing
    val editing = (currentScreen == MainRoute.H3Still && h3StillState.editMode) || (currentScreen == MainRoute.ReferenceToVideo && h3VideoState.editMode)
    val currentMainTab = when {
        currentScreen == MainRoute.Films || currentScreen == MainRoute.Story || currentTab == OutputTab.STORY -> MainTab.FILMS
        currentScreen == MainRoute.Watch || currentScreen == MainRoute.Library -> MainTab.LIBRARY
        currentScreen == MainRoute.Gallery -> MainTab.GALLERY
        currentScreen == MainRoute.Previews -> MainTab.PREVIEWS
        currentScreen == MainRoute.Test -> MainTab.TEST
        currentTab == null -> null
        else -> MainTab.CREATE
    }
    LaunchedEffect(currentScreen) {
        when (currentMainTab) {
            MainTab.CREATE -> currentScreen?.let { lastCreateRoute = it.route }
            MainTab.FILMS -> currentScreen?.let { lastFilmsRoute = it.route }
            MainTab.LIBRARY -> currentScreen?.let { lastLibraryRoute = it.route }
            else -> Unit
        }
    }
    fun setEditing(on: Boolean) {
        stillImageViewModel.onEditModeChange(on)
        referenceToVideoViewModel.onEditModeChange(on)
    }
    LaunchedEffect(currentScreen) {
        when (currentScreen?.outputTab) {
            OutputTab.IMAGE -> {
                lastImageRoute = currentScreen.route
                lastOtherRoute = currentScreen.route
            }
            OutputTab.VIDEO -> {
                lastVideoRoute = currentScreen.route
                lastOtherRoute = currentScreen.route
            }
            OutputTab.H3 -> lastH3Route = currentScreen.route
            OutputTab.STORY -> Unit
            null -> Unit
        }
    }

    // Results of your jobs that finished on a screen not shown: a dot on its tab until visited, and a notice
    val queueState by JobRegistry.queueState.collectAsState()
    val unseenResults = remember { mutableStateListOf<OutputTab>() }
    LaunchedEffect(currentTab) { currentTab?.let { unseenResults.remove(it) } }
    val ownJobsPerTab = OutputTab.entries.associateWith { tab ->
        queueState.ownJobs.values.count {
            (it.status == JobStatus.PENDING || it.status == JobStatus.EXECUTING) && routeForOwner(it.ownerId)?.outputTab == tab
        }
    }
    LaunchedEffect(Unit) { sh.hnet.comfychair.util.VideoWatcher.ensureLoaded(context) }
    // A storyboard's film comes in and is put together whichever screen is shown
    remember { FilmMaker.ensureLoaded(context) }
    remember { sh.hnet.comfychair.util.ClipChecker.ensureLoaded(context) }
    remember { sh.hnet.comfychair.util.PreviewMaker.ensureLoaded(context) }
    remember { sh.hnet.comfychair.util.WallMaker.ensureLoaded(context) }
    remember { sh.hnet.comfychair.util.PictureTester.ensureLoaded(context) }
    remember { sh.hnet.comfychair.util.AngleMaker.ensureLoaded(context) }
    val angleSets by sh.hnet.comfychair.util.AngleMaker.sets.collectAsState()
    val pictureTests by sh.hnet.comfychair.util.PictureTester.tests.collectAsState()
    val previewSets by sh.hnet.comfychair.util.PreviewMaker.sets.collectAsState()
    // So do the answers about a story
    remember { sh.hnet.comfychair.util.SceneWriter.ensureLoaded(context) }
    remember { sh.hnet.comfychair.util.StoryMaker.ensureLoaded(context) }
    remember { sh.hnet.comfychair.util.AdventureMaker.ensureLoaded(context) }
    remember { sh.hnet.comfychair.util.Narrator.ensureLoaded(context) }
    remember { sh.hnet.comfychair.util.Tonight.ensureLoaded(context) }
    val writingJobs by sh.hnet.comfychair.util.TextWriter.jobs.collectAsState()
    val storyboards by FilmMaker.boards.collectAsState()
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                if (FilmMaker.hasJobs()) FilmMaker.refresh()
                if (sh.hnet.comfychair.util.PreviewMaker.hasJobs()) sh.hnet.comfychair.util.PreviewMaker.refresh()
                if (sh.hnet.comfychair.util.WallMaker.hasJobs()) sh.hnet.comfychair.util.WallMaker.refresh()
                if (sh.hnet.comfychair.util.PictureTester.hasJobs()) sh.hnet.comfychair.util.PictureTester.refresh()
                if (sh.hnet.comfychair.util.AngleMaker.hasJobs()) sh.hnet.comfychair.util.AngleMaker.refresh()
                FilmMaker.watchUnseen()
                sh.hnet.comfychair.util.Tonight.nudge()
                if (sh.hnet.comfychair.util.ClipChecker.hasJobs()) sh.hnet.comfychair.util.ClipChecker.refresh()
                if (sh.hnet.comfychair.util.TextWriter.hasJobs()) sh.hnet.comfychair.util.TextWriter.refresh()
                delay(FILM_REFRESH_MS)
            }
        }
    }
    val watched by sh.hnet.comfychair.util.VideoWatcher.items.collectAsState()
    val transitions = rememberScreenTransitions()
    val tabReselects = remember { MutableSharedFlow<MainRoute>(extraBufferCapacity = 1) }
    // A screen shown anew has started its transition by the time its entry is current
    LaunchedEffect(currentEntry?.id) { transitions.reopening = false }
    val snackbarHostState = remember { SnackbarHostState() }
    // A showing snackbar's height, which a page's floating button rises by (LocalSnackbarLift): the Scaffold moves only
    // its own FAB slot, and the pages draw theirs themselves
    val density = LocalDensity.current
    var snackbarHeight by remember { mutableStateOf(0.dp) }
    val snackbarLift = if (snackbarHostState.currentSnackbarData != null) snackbarHeight else 0.dp
    val onGenerationScreen = currentTab != null
    val generationLift by animateDpAsState(if (onGenerationScreen) FORM_PAGE_SNACKBAR_LIFT else 0.dp, MaterialTheme.motionScheme.defaultSpatialSpec())
    // Read when a result arrives, not when the collector started
    val shownScreen by rememberUpdatedState(currentScreen)
    LaunchedEffect(Unit) {
        JobRegistry.readyOwners.collect { ownerId ->
            val route = routeForOwner(ownerId) ?: return@collect
            val tab = route.outputTab ?: return@collect
            if (route == shownScreen) return@collect
            if (tab != shownScreen?.outputTab && tab !in unseenResults) unseenResults.add(tab)
            launch {
                val message = resources.getString(if (tab == OutputTab.VIDEO) R.string.msg_video_ready else R.string.msg_image_ready)
                val result = snackbarHostState.showSnackbar(
                    message = message,
                    actionLabel = resources.getString(R.string.button_view),
                    duration = SnackbarDuration.Short
                )
                if (result == SnackbarResult.ActionPerformed) navController.navigateToScreen(route)
            }
        }
    }

    // After an update, once: the new version, with What's new (Settings › About › What's new, Back retraces them)
    LaunchedEffect(Unit) {
        val version = WhatsNew.takeUpdateNotice(context) ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = resources.getString(R.string.whats_new_updated_snackbar, version),
            actionLabel = resources.getString(R.string.whats_new_title),
            duration = SnackbarDuration.Long
        )
        if (result == SnackbarResult.ActionPerformed) {
            navController.navigateToScreen(MainRoute.Settings)
            navController.navigate(SettingsRoute.About.route)
            navController.navigate(SettingsRoute.WhatsNew.route)
        }
    }

    // The app's errors, here unless the media viewer covers this screen (it shows them itself)
    ErrorSnackbars(snackbarHostState, active = !viewerOpen)

    val dockTools = remember { DockTools() }
    fun show(route: MainRoute) {
        if (currentRoute == route.route) {
            // On the screen itself: it scrolls back to its top
            tabReselects.tryEmit(route)
        } else {
            navController.navigateToScreen(route)
        }
    }
    // The parts of the tab shown
    val sections = when (currentMainTab) {
        MainTab.CREATE -> listOf(
            DockSection(R.string.label_source_video, selected = currentScreen == MainRoute.ReferenceToVideo && !editing) {
                setEditing(false)
                show(MainRoute.ReferenceToVideo)
            },
            DockSection(R.string.section_picture, selected = currentScreen == MainRoute.H3Still && !editing) {
                setEditing(false)
                show(MainRoute.H3Still)
            },
            DockSection(R.string.h3_edit, selected = editing) {
                setEditing(true)
                show(mainRouteOf(lastH3Route) ?: MainRoute.ReferenceToVideo)
            },
            DockSection(R.string.section_others, selected = currentTab == OutputTab.IMAGE || currentTab == OutputTab.VIDEO) {
                setEditing(false)
                show(mainRouteOf(lastOtherRoute) ?: MainRoute.TextToImage)
            }
        )
        MainTab.FILMS -> listOf(
            DockSection(R.string.section_all_films, selected = currentScreen == MainRoute.Films) { show(MainRoute.Films) },
            DockSection(R.string.tab_story, selected = currentScreen == MainRoute.Story, busy = writingJobs.any { it.running && it.key.startsWith(sh.hnet.comfychair.util.StoryMaker.KEY) }) { show(MainRoute.Story) },
            DockSection(R.string.nav_storyboard, selected = currentScreen == MainRoute.Storyboard) { show(MainRoute.Storyboard) }
        )
        MainTab.LIBRARY -> listOf(
            DockSection(R.string.section_cards, selected = currentScreen == MainRoute.Library) { show(MainRoute.Library) },
            DockSection(R.string.section_watch, selected = currentScreen == MainRoute.Watch, busy = watched.any { it.promptId != null }) { show(MainRoute.Watch) }
        )
        else -> emptyList()
    }
    val dock: @Composable () -> Unit = {
        MainDock(
            current = currentMainTab,
            sections = sections,
            tools = dockTools,
            inSettings = isSettingsRoute(currentRoute),
            jobs = mapOf(
                MainTab.CREATE to ownJobsPerTab.filterKeys { it != OutputTab.STORY }.values.sum(),
                MainTab.PREVIEWS to sh.hnet.comfychair.util.PreviewMaker.jobs(previewSets.filterNot { it.compared }).size + sh.hnet.comfychair.util.AngleMaker.jobs(angleSets).size,
                MainTab.TEST to sh.hnet.comfychair.util.PreviewMaker.jobs(previewSets.filter { it.compared }).size + sh.hnet.comfychair.util.PictureTester.jobs(pictureTests).size,
                MainTab.FILMS to (ownJobsPerTab[OutputTab.STORY] ?: 0) + storyboards.sumOf { board -> board.scenes.flatMap { scene -> scene.tries.map { it.promptId } + scene.promptId }.filterNotNull().distinct().size },
                MainTab.LIBRARY to watched.count { it.promptId != null }
            ),
            unseen = buildSet {
                if (unseenResults.any { it != OutputTab.STORY }) add(MainTab.CREATE)
                if (OutputTab.STORY in unseenResults) add(MainTab.FILMS)
            },
            onSelect = { tab ->
                // The one shown, tapped again: to where it begins
                val again = tab == currentMainTab
                when (tab) {
                    MainTab.CREATE -> if (!again) show(mainRouteOf(lastCreateRoute) ?: MainRoute.ReferenceToVideo) else {
                        setEditing(false)
                        show(MainRoute.ReferenceToVideo)
                    }
                    MainTab.PREVIEWS -> show(MainRoute.Previews)
                    MainTab.TEST -> show(MainRoute.Test)
                    MainTab.FILMS -> show(if (again) MainRoute.Films else mainRouteOf(lastFilmsRoute) ?: MainRoute.Films)
                    MainTab.GALLERY -> show(MainRoute.Gallery)
                    MainTab.LIBRARY -> show(if (again) MainRoute.Library else mainRouteOf(lastLibraryRoute) ?: MainRoute.Library)
                }
            },
            onSettings = {
                if (!isSettingsRoute(currentRoute)) {
                    navController.navigateToScreen(MainRoute.Settings)
                } else if (currentRoute == MainRoute.Settings.route) {
                    tabReselects.tryEmit(MainRoute.Settings)
                } else {
                    transitions.reopening = true
                    navController.reopenScreen(MainRoute.Settings)
                }
            },
            onTop = AppLook.tabsOnTop,
            queue = { DockQueue() }
        )
    }

    CompositionLocalProvider(
        LocalMediaViewer provides mediaViewer,
        LocalMediaOrigins provides mediaOrigins,
        LocalAppSnackbarHostState provides snackbarHostState,
        LocalAppSnackbarScope provides scope
    ) {
        Box(Modifier.fillMaxSize()) {
            // Video players under the viewer step aside while it's open (the player is shared)
            CompositionLocalProvider(LocalCoveredByMediaViewer provides viewerOpen) {
                Scaffold(
                    topBar = { if (AppLook.tabsOnTop) dock() },
                    // Typing gets the room over the keyboard
                    bottomBar = { if (!AppLook.tabsOnTop && !WindowInsets.isImeVisible) dock() },
                    snackbarHost = {
                        // Above the generation screens' Generate row (16 dp under it, its 56 dp, 16 dp above), as over a form
                        // page's button (the family's decision of 28 Nov 2026): the Scaffold puts it on the navigation bar,
                        // where it covered Generate. An offset, not padding: the spatial spring overshoots below zero
                        SnackbarHost(snackbarHostState, Modifier.offset { IntOffset(0, -generationLift.coerceAtLeast(0.dp).roundToPx()) }) { data ->
                            // Rounded and inset like the preview; standard snackbar colors
                            Snackbar(
                                data,
                                shape = MaterialTheme.shapes.extraLarge,
                                modifier = Modifier
                                    .padding(horizontal = 12.dp)
                                    .onSizeChanged { snackbarHeight = with(density) { it.height.toDp() } }
                            )
                        }
                    },
                    modifier = modifier.imePadding()
                ) { paddingValues ->
                    // The source switch shows the other screens of its tab
                    CompositionLocalProvider(
                        LocalDockTools provides dockTools,
                        LocalSnackbarLift provides snackbarLift,
                        LocalTabReselects provides tabReselects,
                        LocalScreenNavigator provides { route: MainRoute ->
                            // Between Still and Video, Edit stays Edit
                            if (route.outputTab == OutputTab.H3 && currentScreen?.outputTab == OutputTab.H3) setEditing(editing)
                            navController.navigateToScreen(route)
                        },
                        LocalOutputTabNavigator provides { tab: OutputTab ->
                            navController.navigateToScreen(
                                when (tab) {
                                    OutputTab.H3 -> mainRouteOf(lastH3Route) ?: MainRoute.ReferenceToVideo
                                    OutputTab.STORY -> MainRoute.Storyboard
                                    OutputTab.IMAGE -> mainRouteOf(lastImageRoute) ?: MainRoute.TextToImage
                                    OutputTab.VIDEO -> mainRouteOf(lastVideoRoute) ?: MainRoute.TextToVideo
                                }
                            )
                        },
                        LocalSourceSwitchAnchors provides sourceSwitchAnchors
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            NavHost(
                                navController = navController,
                                startDestination = startDestination,
                                modifier = Modifier.padding(paddingValues),
                                enterTransition = { transitions.enter(initialState.destination.route, targetState.destination.route, back = false) },
                                exitTransition = { transitions.exit(initialState.destination.route, targetState.destination.route, back = false) },
                                popEnterTransition = { transitions.enter(initialState.destination.route, targetState.destination.route, back = true) },
                                popExitTransition = { transitions.exit(initialState.destination.route, targetState.destination.route, back = true) },
                                // The back gesture runs the same transitions (Navigation 2.10 otherwise fades and shrinks)
                                predictivePopEnterTransition = { transitions.enter(initialState.destination.route, targetState.destination.route, back = true) },
                                predictivePopExitTransition = { transitions.exit(initialState.destination.route, targetState.destination.route, back = true) }
                            ) {
                                composable(MainRoute.TextToImage.route) {
                                    TextToImageScreen(
                                        generationViewModel = generationViewModel,
                                        textToImageViewModel = textToImageViewModel,
                                        onUseAsSource = useAsSource
                                    )
                                }

                                composable(MainRoute.ImageToImage.route) {
                                    ImageToImageScreen(
                                        generationViewModel = generationViewModel,
                                        imageToImageViewModel = imageToImageViewModel,
                                        onUseAsSource = useAsSource
                                    )
                                }

                                composable(MainRoute.TextToVideo.route) {
                                    TextToVideoScreen(
                                        generationViewModel = generationViewModel,
                                        textToVideoViewModel = textToVideoViewModel,
                                        onUseAsSource = useAsSource
                                    )
                                }

                                composable(MainRoute.Watch.route) {
                                    WatchScreen(onUse = { item, cards, edit, style ->
                                        referenceToVideoViewModel.useWatched(context, sh.hnet.comfychair.util.VideoWatcher.file(item), item.name, cards, edit, style)
                                        setEditing(edit)
                                        navController.navigateToScreen(MainRoute.ReferenceToVideo)
                                    })
                                }
                                composable(MainRoute.Previews.route) {
                                    val page by sh.hnet.comfychair.util.WallMaker.page.collectAsState()
                                    val toCards = {
                                        setEditing(false)
                                        navController.navigateToScreen(MainRoute.ReferenceToVideo)
                                    }
                                    when (page) {
                                        sh.hnet.comfychair.util.WallMaker.Page.PICTURES -> sh.hnet.comfychair.ui.screens.PictureWallScreen(generationViewModel, textToImageViewModel)
                                        sh.hnet.comfychair.util.WallMaker.Page.ANGLES -> sh.hnet.comfychair.ui.screens.AnglesScreen(referenceToVideoViewModel, onCards = toCards)
                                        sh.hnet.comfychair.util.WallMaker.Page.CLIPS -> sh.hnet.comfychair.ui.screens.PreviewsScreen(referenceToVideoViewModel, onCards = toCards)
                                    }
                                }
                                composable(MainRoute.Test.route) {
                                    sh.hnet.comfychair.ui.screens.TestScreen(generationViewModel, referenceToVideoViewModel, textToImageViewModel, onCards = {
                                        setEditing(false)
                                        navController.navigateToScreen(MainRoute.ReferenceToVideo)
                                    })
                                }
                                composable(MainRoute.Library.route) { LibraryScreen() }

                                // Server history; the same GenerationViewModel as the generation screens
                                composable(MainRoute.Gallery.route) {
                                    GalleryScreen(
                                        generationViewModel = generationViewModel,
                                        galleryViewModel = galleryViewModel
                                    )
                                }

                                // Settings tab: the list, and the pages it opens (Back returns to the list)
                                composable(MainRoute.Settings.route) {
                                    SettingsRootScreen(settingsViewModel, onNavigateBack = { navController.popBackStack() }, onOpenPage = { page -> navController.navigate(page.route) })
                                }
                                composable(SettingsRoute.Server.route) {
                                    ServerSettingsScreen(
                                        viewModel = settingsViewModel,
                                        onNavigateBack = { navController.popBackStack() },
                                        onLogout = onLogout
                                    )
                                }
                                composable(SettingsRoute.Workflows.route) {
                                    WorkflowsSettingsScreen(
                                        viewModel = workflowManagementViewModel,
                                        onNavigateBack = { navController.popBackStack() },
                                        onOpenDetails = { id -> navController.navigate(SettingsRoute.WorkflowDetail.of(id)) },
                                        onImportFromServer = { navController.navigate(SettingsRoute.ServerImport.route) }
                                    )
                                }
                                composable(SettingsRoute.ServerImport.route) {
                                    ServerImportScreen(
                                        viewModel = workflowManagementViewModel,
                                        onNavigateBack = { navController.popBackStack() },
                                        // Over this page: Back returns here to import the next one
                                        onOpenDetails = { id -> navController.navigate(SettingsRoute.WorkflowDetail.of(id)) }
                                    )
                                }
                                composable(
                                    SettingsRoute.WorkflowDetail.route,
                                    arguments = listOf(navArgument(SettingsRoute.WorkflowDetail.ARG) { type = NavType.StringType })
                                ) { entry ->
                                    WorkflowDetailPage(
                                        viewModel = workflowManagementViewModel,
                                        workflowId = entry.arguments?.getString(SettingsRoute.WorkflowDetail.ARG).orEmpty(),
                                        onNavigateBack = { navController.popBackStack() },
                                        // A copy replaces this page, so Back returns to the list
                                        onOpenDetails = { id ->
                                            navController.navigate(SettingsRoute.WorkflowDetail.of(id)) {
                                                popUpTo(SettingsRoute.WorkflowDetail.route) { inclusive = true }
                                            }
                                        }
                                    )
                                }
                                // The app's and the data's topic pages
                                val back: () -> Unit = { navController.popBackStack() }
                                composable(SettingsRoute.Connection.route) { ConnectionSettingsPage(settingsViewModel, back) }
                                composable(SettingsRoute.Generation.route) { GenerationSettingsPage(settingsViewModel, back) }
                                composable(SettingsRoute.MediaPrivacy.route) { MediaPrivacySettingsPage(settingsViewModel, back) }
                                composable(SettingsRoute.Look.route) { LookSettingsPage(back) }
                                composable(SettingsRoute.Language.route) { LanguageSettingsPage(back) }
                                composable(SettingsRoute.WorkflowEditor.route) { WorkflowEditorSettingsPage(settingsViewModel, back) }
                                composable(SettingsRoute.Backup.route) { BackupSettingsPage(settingsViewModel, back) }
                                composable(SettingsRoute.Cache.route) { CacheSettingsPage(settingsViewModel, back) }
                                composable(SettingsRoute.DebugLog.route) { DebugLogSettingsPage(settingsViewModel, back) }
                                composable(SettingsRoute.Reset.route) { ResetSettingsPage(settingsViewModel, back) }
                                composable(SettingsRoute.About.route) {
                                    AboutSettingsScreen(
                                        onNavigateBack = back,
                                        onOpenWhatsNew = { navController.navigate(SettingsRoute.WhatsNew.route) },
                                        onOpenLicense = { navController.navigate(SettingsRoute.License.route) },
                                        onOpenLicenses = { navController.navigate(SettingsRoute.Licenses.route) }
                                    )
                                }
                                composable(SettingsRoute.WhatsNew.route) { WhatsNewSettingsScreen(back) }
                                composable(SettingsRoute.License.route) { LicenseSettingsScreen(back) }
                                composable(SettingsRoute.Licenses.route) { LicensesSettingsScreen(back) }

                                composable(MainRoute.ImageToVideo.route) {
                                    ImageToVideoScreen(
                                        generationViewModel = generationViewModel,
                                        imageToVideoViewModel = imageToVideoViewModel,
                                        onUseAsSource = useAsSource
                                    )
                                }

                                composable(MainRoute.VideoToVideo.route) {
                                    VideoToVideoScreen(
                                        generationViewModel = generationViewModel,
                                        videoToVideoViewModel = videoToVideoViewModel,
                                        onUseAsSource = useAsSource
                                    )
                                }

                                composable(MainRoute.H3Still.route) {
                                    ReferenceToVideoScreen(
                                        generationViewModel = generationViewModel,
                                        referenceToVideoViewModel = stillImageViewModel,
                                        onUseAsSource = useAsSource,
                                        still = true,
                                        ownerId = sh.hnet.comfychair.viewmodel.StillImageViewModel.OWNER_ID
                                    )
                                }

                                composable(MainRoute.Films.route) { FilmsScreen() }
                                composable(MainRoute.Story.route) { StoryScreen(generationViewModel, storyboardViewModel) }
                                composable(MainRoute.Storyboard.route) { StoryboardScreen(generationViewModel, storyboardViewModel) }

                                composable(MainRoute.ReferenceToVideo.route) {
                                    ReferenceToVideoScreen(
                                        generationViewModel = generationViewModel,
                                        referenceToVideoViewModel = referenceToVideoViewModel,
                                        onUseAsSource = useAsSource
                                    )
                                }
                            }
                            // One switch for the tab over the screens, so choosing a source animates it as a toggle
                            // group does; each screen's top bar keeps its place (SourceSwitchPlaceholder)
                            SourceSwitchOverlay(currentScreen?.takeIf { it.showsSourceSwitch(editing) }, sourceSwitchAnchors)
                        }
                    }
                }
            }
            // Messages and the restore confirmation of every settings page
            SettingsEventsHost(settingsViewModel)
            QueueSheetHost(generationViewModel)
            MediaViewerOverlay(mediaViewerViewModel, onUseAsSource = { target, media -> useAsSource(target) { media } })
        }
    }
}

/** How often the server is asked how a storyboard's film is getting on */
private const val FILM_REFRESH_MS = 5000L

/**
 * Transitions between screens, timed by the theme's (standard) motion scheme:
 * - another tab: fade through (the old screen fades out quickly, the new one fades in growing slightly);
 * - another source in the same tab: a quick crossfade, as it's a choice within one place;
 * - Settings list and its pages: shared axis X (the page comes in from the end, and goes back there on Back);
 * - a screen shown anew from its tab (tapped again): as another tab.
 */
private class ScreenTransitions(
    private val fastFade: FiniteAnimationSpec<Float>,
    private val fade: FiniteAnimationSpec<Float>,
    private val scale: FiniteAnimationSpec<Float>,
    private val slide: FiniteAnimationSpec<IntOffset>,
    private val axisOffsetPx: Int
) {
    private enum class Kind { TAB, SOURCE, AXIS }

    /** A screen shown anew from its tab ([reopenScreen]): entered as from another tab; cleared once it's shown */
    var reopening = false

    private fun kind(from: String?, to: String?): Kind {
        if (reopening) return Kind.TAB
        val fromScreen = mainRouteOf(from)
        val toScreen = mainRouteOf(to)
        return when {
            isSettingsRoute(from) && isSettingsRoute(to) -> Kind.AXIS
            fromScreen?.outputTab != null && fromScreen.outputTab == toScreen?.outputTab -> Kind.SOURCE
            else -> Kind.TAB
        }
    }

    fun enter(from: String?, to: String?, back: Boolean): EnterTransition = when (kind(from, to)) {
        Kind.TAB -> fadeIn(fade) + scaleIn(scale, initialScale = 0.92f)
        Kind.SOURCE -> fadeIn(fastFade)
        Kind.AXIS -> slideInHorizontally(slide) { if (back) -axisOffsetPx else axisOffsetPx } + fadeIn(fade)
    }

    fun exit(from: String?, to: String?, back: Boolean): ExitTransition = when (kind(from, to)) {
        Kind.TAB, Kind.SOURCE -> fadeOut(fastFade)
        Kind.AXIS -> slideOutHorizontally(slide) { if (back) axisOffsetPx else -axisOffsetPx } + fadeOut(fastFade)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun rememberScreenTransitions(): ScreenTransitions {
    val motion = MaterialTheme.motionScheme
    val axisOffsetPx = with(LocalDensity.current) { 30.dp.roundToPx() }
    return remember(motion, axisOffsetPx) {
        ScreenTransitions(
            fastFade = motion.fastEffectsSpec(),
            fade = motion.defaultEffectsSpec(),
            scale = motion.defaultSpatialSpec(),
            slide = motion.defaultSpatialSpec(),
            axisOffsetPx = axisOffsetPx
        )
    }
}

package sh.hnet.comfychair.ui.components

import sh.hnet.comfychair.util.DebugLogger

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import sh.hnet.comfychair.cache.InMemoryVideo
import sh.hnet.comfychair.storage.AppSettings
import sh.hnet.comfychair.util.SharpEffect
import sh.hnet.comfychair.util.SharpLook
import sh.hnet.comfychair.util.SharpVideo

/**
 * Singleton manager for a shared ExoPlayer instance.
 *
 * Since only one video plays at a time in the app, we can reuse a single
 * ExoPlayer instance across all video playback locations. This eliminates
 * the initialization delay and surface setup issues that occur when creating
 * new ExoPlayer instances.
 *
 * Uses reference counting to track active consumers. Playback is only paused
 * when all consumers have released the player.
 *
 * Benefits:
 * - No stretched first frame during player initialization
 * - Faster video switching (no player creation overhead)
 * - Lower memory usage (single player instance)
 * - Smooth transitions between preview and fullscreen modes
 */
object SharedVideoPlayer {

    /** Where a video is shown: it decides the sound and the looping (spec §14.4: each surface has its own defaults). */
    enum class Surface { PREVIEW, VIEWER }

    /**
     * What the controls show for the loaded video. The position isn't here: controls poll it while shown.
     *
     * @param hasAudio Null until the tracks are known
     * @param frameRate Frames per second of the video track, null when the container doesn't say
     * @param ended Stopped on the last frame (only with looping off, in the viewer)
     * @param sharpen The viewer sharpens the video while it plays ([SharpVideo])
     * @param look How it does that
     * @param compare Only right of [split], next to the rest as it was
     * @param tuning The controls for the look are open; they stay open from one video to the next
     */
    data class State(
        val isLoading: Boolean = true,
        val isPlaying: Boolean = false,
        val durationMs: Long? = null,
        val hasAudio: Boolean? = null,
        val frameRate: Float? = null,
        val muted: Boolean = true,
        val loop: Boolean = true,
        val ended: Boolean = false,
        val sharpen: Boolean = false,
        val look: SharpLook = SharpLook(),
        val compare: Boolean = false,
        val split: Float = 0.5f,
        val tuning: Boolean = false
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var surface = Surface.PREVIEW
    // The preview video the user turned the sound on for; any other preview video plays muted
    private var previewSoundUri: Uri? = null
    // The viewer's sound for this viewer session (on when it opens)
    private var viewerMuted = false
    // Where each video was left in this viewer session, to resume it there after swiping back to its page
    private val viewerPositions = HashMap<Uri, Long>()

    private var exoPlayer: ExoPlayer? = null
    // Whether the player's frames go through [SharpVideo]: only once it was asked for, as they take a longer way then
    private var sharpReady = false
    private var currentUri: Uri? = null
    private var isInitialized = false
    private var consumerCount = 0
    private val handler = Handler(Looper.getMainLooper())
    private var pendingStopRunnable: Runnable? = null
    private var splitRedraw: Runnable? = null

    /**
     * Get or create the shared ExoPlayer instance.
     * Must be called from a context that has access to Application context.
     */
    @OptIn(UnstableApi::class)
    fun getPlayer(context: Context): ExoPlayer {
        if (exoPlayer == null) {
            // In-memory videos (memory-first mode) are read straight from RAM, see InMemoryVideo
            exoPlayer = ExoPlayer.Builder(context.applicationContext)
                .setMediaSourceFactory(DefaultMediaSourceFactory(InMemoryVideo.dataSourceFactory(context)))
                .build().apply {
                repeatMode = Player.REPEAT_MODE_ONE
                playWhenReady = false
                volume = 0f
                addListener(stateListener)
            }
            isInitialized = true
        }
        return exoPlayer!!
    }

    /**
     * Register a consumer (VideoPlayer component) as active.
     * Call this when a VideoPlayer enters composition.
     * Cancels any pending stop since there's an active consumer.
     */
    fun registerConsumer(context: Context): ExoPlayer {
        consumerCount++
        // Cancel any pending stop since someone is using the player
        pendingStopRunnable?.let { handler.removeCallbacks(it) }
        pendingStopRunnable = null
        return getPlayer(context)
    }

    /**
     * Unregister a consumer. When count reaches 0, schedules a delayed stop
     * to allow for transitions (e.g., switching from preview to fullscreen).
     * Video is stopped (not paused) so it resets to the beginning on next play.
     */
    fun unregisterConsumer() {
        consumerCount--
        if (consumerCount <= 0) {
            consumerCount = 0
            // Schedule delayed stop to allow for transitions
            pendingStopRunnable?.let { handler.removeCallbacks(it) }
            pendingStopRunnable = Runnable {
                if (consumerCount == 0) {
                    rememberViewerPosition()
                    // Stop (not pause) so video resets to beginning on next play
                    exoPlayer?.stop()
                    currentUri = null  // Clear URI so prepareVideo will reload
                }
                pendingStopRunnable = null
            }
            handler.postDelayed(pendingStopRunnable!!, 100)
        }
    }

    /**
     * Prepare a video from the given URI without starting playback.
     * Call startPlayback() after the surface is ready to begin from frame 0.
     * Always resets to the beginning, even if the same URI is already loaded.
     *
     * @param surface Where it's shown: the preview plays muted (unless its sound was turned on for this very video)
     *   and always loops; the viewer plays with this session's sound and loops as its setting says
     */
    fun prepareVideo(context: Context, uri: Uri, surface: Surface = Surface.PREVIEW) {
        // Cancel any pending stop
        pendingStopRunnable?.let { handler.removeCallbacks(it) }
        pendingStopRunnable = null

        val player = getPlayer(context)
        if (uri != currentUri) rememberViewerPosition()
        this.surface = surface
        // Another preview video starts muted again (a new result, another page of results)
        if (surface == Surface.PREVIEW && uri != previewSoundUri) previewSoundUri = null
        player.repeatMode = if (surface == Surface.PREVIEW || AppSettings.isViewerLoop(context)) {
            Player.REPEAT_MODE_ONE
        } else {
            Player.REPEAT_MODE_OFF
        }
        applySound(player, muted = if (surface == Surface.PREVIEW) previewSoundUri != uri else viewerMuted)
        _state.update { it.copy(sharpen = AppSettings.isViewerSharpen(context), look = AppSettings.getViewerLook(context)) }
        val sharpStarts = applySharp(player)

        if (currentUri != uri || sharpStarts) {
            // New video - stop current, load new
            player.stop()
            player.setMediaItem(MediaItem.fromUri(uri))
            player.playWhenReady = false  // Don't auto-play
            player.prepare()
            currentUri = uri
        } else {
            // Same video - just reset to beginning and ensure it's ready
            player.playWhenReady = false
            player.seekTo(0)
        }
    }

    /**
     * Start playback from the beginning.
     * Call this after the video surface is ready to ensure playback starts from frame 0.
     */
    fun startPlayback() {
        exoPlayer?.let { player ->
            // In the viewer, a video swiped back to resumes where it was left
            val resumeAt = if (surface == Surface.VIEWER) currentUri?.let { viewerPositions.remove(it) } else null
            player.seekTo(resumeAt ?: 0)
            player.playWhenReady = true
            player.play()
        }
    }

    /** Turn the sound of the video shown off or on: in the preview for this video only, in the viewer for its session. */
    fun setMuted(muted: Boolean) {
        val player = exoPlayer ?: return
        when (surface) {
            Surface.PREVIEW -> previewSoundUri = if (muted) null else currentUri
            Surface.VIEWER -> viewerMuted = muted
        }
        applySound(player, muted)
    }

    /** A new viewer session: sound on until the user mutes it. */
    fun startViewerSession() {
        viewerMuted = false
        viewerPositions.clear()
        _state.update { it.copy(compare = false, split = 0.5f) }
        SharpVideo.split = 0.5f
    }

    private fun rememberViewerPosition() {
        val player = exoPlayer ?: return
        val uri = currentUri ?: return
        // One that ended starts over
        if (surface == Surface.VIEWER) viewerPositions[uri] = if (player.playbackState == Player.STATE_ENDED) 0L else player.currentPosition
    }

    /** The viewer's loop toggle: remembered app-wide, applied at once when the viewer shows the video. */
    fun setViewerLoop(context: Context, loop: Boolean) {
        AppSettings.setViewerLoop(context, loop)
        if (surface == Surface.VIEWER) exoPlayer?.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    /** The viewer's sharpening: remembered app-wide, and seen at once, playing or paused. */
    fun setSharpen(context: Context, sharpen: Boolean) {
        AppSettings.setViewerSharpen(context, sharpen)
        _state.update { it.copy(sharpen = sharpen, compare = false) }
        sharpChanged()
    }

    /** How it sharpens: remembered app-wide, and seen at once. */
    fun setLook(context: Context, look: SharpLook) {
        AppSettings.setViewerLook(context, look)
        _state.update { it.copy(look = AppSettings.getViewerLook(context)) }
        sharpChanged()
    }

    fun setTuning(tuning: Boolean) = _state.update { it.copy(tuning = tuning) }

    /** Sharpened next to how it was, for this viewer session. */
    fun setCompare(compare: Boolean) {
        _state.update { it.copy(compare = compare) }
        sharpChanged()
    }

    /** Where the two halves meet, following the finger. */
    fun setSplit(split: Float) {
        _state.update { it.copy(split = split.coerceIn(0f, 1f)) }
        SharpVideo.split = _state.value.split
        // Playing, the next frame has it. Stopped, the frame is drawn again, but not for each of the finger's movements
        if (exoPlayer?.isPlaying != false || splitRedraw != null) return
        splitRedraw = Runnable {
            splitRedraw = null
            exoPlayer?.let { if (!it.isPlaying) redraw(it) }
        }.also { handler.postDelayed(it, SPLIT_REDRAW_MS) }
    }

    private fun sharpChanged() {
        val player = exoPlayer ?: return
        if (applySharp(player)) {
            // The video starts anew on the longer way, from where it was (one that ended, from the beginning)
            val position = if (player.playbackState == Player.STATE_ENDED) 0L else player.currentPosition
            currentUri?.let { viewerPositions[it] = position }
            player.stop()
            player.seekTo(position)
            player.prepare()
        } else if (!player.isPlaying) {
            redraw(player)
        }
    }

    /** Tells [SharpVideo] what to do; true when the player has to load its video again for it. */
    @OptIn(UnstableApi::class)
    private fun applySharp(player: ExoPlayer): Boolean {
        val shown = _state.value
        SharpVideo.look = shown.look
        SharpVideo.mode = when {
            surface != Surface.VIEWER || !shown.sharpen -> SharpVideo.Mode.OFF
            shown.compare -> SharpVideo.Mode.COMPARE
            else -> SharpVideo.Mode.ON
        }
        if (SharpVideo.mode == SharpVideo.Mode.OFF || sharpReady) return false
        player.setVideoEffects(listOf(SharpEffect()))
        sharpReady = true
        return true
    }

    private fun lastFrame(fps: Double): Int? =
        _state.value.durationMs?.let { (kotlin.math.ceil(it * fps / 1000.0).toInt() - 1).coerceAtLeast(0) }

    /** Stopped on the last frame without having ended: stepped, slid or redrawn there. */
    private fun onLastFrame(player: ExoPlayer): Boolean {
        val fps = _state.value.frameRate?.toDouble() ?: DEFAULT_FRAME_RATE
        return !player.playWhenReady && lastFrame(fps)?.let { it > 0 && frameIndexAt(player.currentPosition, fps) >= it } == true
    }

    /** The frame shown once more. A seek to the very position is ignored, so it goes away and back. */
    private fun redraw(player: ExoPlayer) {
        // One that ended still means to play, and would run on
        player.pause()
        val fps = _state.value.frameRate?.toDouble() ?: DEFAULT_FRAME_RATE
        // Some videos don't tell their length
        val lastFrame = lastFrame(fps) ?: Int.MAX_VALUE
        val start = frameStartMs(frameIndexAt(player.currentPosition, fps).coerceAtMost(lastFrame), fps)
        seekTo(start + 1, exact = true)
        seekTo(start, exact = true)
    }

    /**
     * Play, or pause; a video that ended (looping off) starts again from the beginning. Goes by what was asked
     * (playWhenReady), not by whether frames are moving, so a video stuck buffering can still be paused; a player left
     * idle (stopped, or after a playback error) is prepared again first.
     */
    fun togglePlayback() {
        val player = exoPlayer ?: return
        when {
            player.playbackState == Player.STATE_ENDED || onLastFrame(player) -> {
                player.seekTo(0)
                player.play()
            }
            player.playbackState == Player.STATE_IDLE -> {
                if (player.mediaItemCount > 0) player.prepare()
                player.play()
            }
            player.playWhenReady -> player.pause()
            else -> player.play()
        }
    }

    /** Current position, for controls that poll it while shown. */
    fun positionMs(): Long = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L

    /** Seek to [positionMs]: [exact] lands on that very frame (frame steps), otherwise the player may pick a near one. */
    @OptIn(UnstableApi::class)
    fun seekTo(positionMs: Long, exact: Boolean = true) {
        val player = exoPlayer ?: return
        player.setSeekParameters(if (exact) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
        player.seekTo(positionMs.coerceAtLeast(0L))
    }

    /** One frame back ([direction] -1) or forward (+1), pausing first; it doesn't wrap past either end. */
    fun stepFrame(direction: Int) {
        val player = exoPlayer ?: return
        // Always, not only while it plays: one that ended still means to play, and would run on from the frame stepped to
        player.pause()
        val fps = _state.value.frameRate?.toDouble() ?: DEFAULT_FRAME_RATE
        val duration = _state.value.durationMs ?: return
        // At the very end the position is past the last frame, which is the one shown
        val lastFrame = (kotlin.math.ceil(duration * fps / 1000.0).toInt() - 1).coerceAtLeast(0)
        val shown = frameIndexAt(player.currentPosition, fps).coerceAtMost(lastFrame)
        val target = frameStartMs(shown + direction, fps).coerceIn(0L, duration)
        seekTo(target, exact = true)
    }

    /**
     * The slider's drag begins: ExoPlayer's scrubbing mode, made for many frequent seeks (a seek per finger movement,
     * frames decoded as fast as they're asked for). End it with [endScrub].
     */
    @OptIn(UnstableApi::class)
    fun startScrub() {
        exoPlayer?.setScrubbingModeEnabled(true)
    }

    /** Follow the finger: a plain seek per movement, as Media3's own scrubber bar does in scrubbing mode. */
    fun scrubTo(positionMs: Long) {
        exoPlayer?.seekTo(positionMs.coerceAtLeast(0L))
    }

    /** The finger is lifted: leave scrubbing mode and land exactly on the frame let go on ([seekToFrameAt]). */
    @OptIn(UnstableApi::class)
    fun endScrub(positionMs: Long) {
        exoPlayer?.setScrubbingModeEnabled(false)
        seekToFrameAt(positionMs)
    }

    /** Seek with the slider: to the start of the frame at [positionMs], so the frame shown is exactly that frame. */
    fun seekToFrameAt(positionMs: Long) {
        val fps = _state.value.frameRate?.toDouble() ?: DEFAULT_FRAME_RATE
        seekTo(frameStartMs(frameIndexAt(positionMs, fps), fps), exact = true)
    }

    /**
     * The frame shown at [positionMs]: the one started by then. Positions are whole milliseconds, floored from a
     * frame's start when seeking ([frameStartMs]), so up to 1 ms before a frame counts as that frame.
     */
    fun frameIndexAt(positionMs: Long, fps: Double): Int = kotlin.math.floor((positionMs + 1) * fps / 1000.0).toInt().coerceAtLeast(0)

    // A frame's start in whole milliseconds, floored: the exact seek then shows that very frame (the first starting
    // at or after the position)
    internal fun frameStartMs(index: Int, fps: Double): Long = kotlin.math.floor(index.coerceAtLeast(0) * 1000.0 / fps).toLong()

    // Mute by volume (instant, no rebuffering); only a video with sound takes the audio focus, so a muted preview
    // never interrupts another app's audio
    @OptIn(UnstableApi::class)
    private fun applySound(player: ExoPlayer, muted: Boolean) {
        player.volume = if (muted) 0f else 1f
        val attributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()
        player.setAudioAttributes(attributes, !muted)
        _state.update { it.copy(muted = muted) }
    }

    private val stateListener = object : Player.Listener {
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            DebugLogger.w("SharedVideoPlayer", "Playback error: ${error.errorCodeName}")
        }

        override fun onEvents(player: Player, events: Player.Events) {
            val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L }
            val tracks = player.currentTracks
            val known = !tracks.isEmpty
            val videoFormat = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO }?.takeIf { it.length > 0 }?.getTrackFormat(0)
            _state.value = _state.value.copy(
                // Not tied to a known length: some videos (e.g. MiniMax H3 with sound) report none, and the controls
                // would otherwise stay disabled while the video plays
                isLoading = (player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_IDLE) &&
                    !player.isPlaying,
                isPlaying = player.isPlaying,
                durationMs = duration,
                hasAudio = if (known) tracks.containsType(C.TRACK_TYPE_AUDIO) else null,
                frameRate = videoFormat?.frameRate?.takeIf { it > 0f },
                muted = player.volume == 0f,
                loop = player.repeatMode != Player.REPEAT_MODE_OFF,
                ended = player.playbackState == Player.STATE_ENDED
            )
        }
    }

    /**
     * Pause playback without releasing resources.
     * Called when a consumer is done but video might be reused.
     */
    fun pause() {
        exoPlayer?.pause()
    }

    /**
     * Resume playback if a video is loaded and there are active consumers.
     */
    fun resume() {
        exoPlayer?.let { player ->
            if (currentUri != null && consumerCount > 0) {
                player.play()
            }
        }
    }

    /**
     * Check if a specific URI is currently loaded.
     */
    fun isCurrentUri(uri: Uri?): Boolean {
        return uri != null && currentUri == uri
    }

    /**
     * Get the currently loaded URI.
     */
    fun getCurrentUri(): Uri? = currentUri

    /**
     * Release all resources. Call when app is being destroyed.
     */
    fun release() {
        pendingStopRunnable?.let { handler.removeCallbacks(it) }
        pendingStopRunnable = null
        exoPlayer?.release()
        exoPlayer = null
        sharpReady = false
        currentUri = null
        isInitialized = false
        consumerCount = 0
    }

    /**
     * Check if player is initialized.
     */
    fun isReady(): Boolean = isInitialized && exoPlayer != null

    // Assumed when the video track doesn't give its frame rate
    private const val DEFAULT_FRAME_RATE = 24.0
    private const val SPLIT_REDRAW_MS = 100L
}

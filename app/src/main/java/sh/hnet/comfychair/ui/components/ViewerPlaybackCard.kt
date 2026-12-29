package sh.hnet.comfychair.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import sh.hnet.comfychair.R

/**
 * The media viewer's playback card for a video page, small and in the thumb's corner: sharpening, a slim seek slider, and under it
 * one row with the time, previous frame / play-pause / next frame, the sound and loop toggles and the item's actions.
 * Give it [keepFromDismiss], so a finger slipping off a button doesn't close the viewer.
 *
 * @param onInteraction Any use of a control (restarts the overlays' auto-hide)
 * @param actionsShown The item's actions (save, share, delete...) are open; [onActions] opens or closes them
 * @param onCopy Makes a copy with the look it has here, to save or (true) to share
 * @param onAnimate Makes the next clip from the frame shown; offered while the video is stopped
 * @param onDraggingChange The slider is held (no auto-hide meanwhile)
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ViewerPlaybackCard(
    onInteraction: () -> Unit,
    onDraggingChange: (Boolean) -> Unit,
    actionsShown: Boolean,
    onActions: () -> Unit,
    onAnimate: () -> Unit,
    onCopy: (share: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val state by SharedVideoPlayer.state.collectAsState()
    var positionMs by remember { mutableLongStateOf(SharedVideoPlayer.positionMs()) }
    // The position while the slider is dragged, shown instead of the player's until it's let go
    var dragPosition by remember { mutableStateOf<Float?>(null) }
    // Whether the video played when a drag of the slider began: it pauses while scrubbing and plays on after
    var playedBeforeDrag by remember { mutableStateOf(false) }
    // A step or seek changes the position while paused: read it again right after
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.isPlaying, state.durationMs, state.ended, refresh) {
        do {
            positionMs = SharedVideoPlayer.positionMs()
            if (state.isPlaying) delay(100)
        } while (state.isPlaying)
    }

    // Loading is the first load of the video (its length still unknown): seeking buffers briefly, and must neither
    // disable the slider under the finger nor turn play/pause into a spinner
    val loading = state.durationMs == null && state.isLoading
    val durationMs = state.durationMs
    val shownMs = dragPosition?.toLong() ?: positionMs
    val elapsed = formatPlaybackTime(shownMs)
    val total = durationMs?.let { formatPlaybackTime(it, roundUp = true) } ?: UNKNOWN_DURATION
    val frameMs = 1000f / (state.frameRate ?: 24f)
    val atStart = shownMs <= 0L
    val atEnd = state.ended || (durationMs != null && shownMs >= durationMs - frameMs)

    fun act(action: () -> Unit) {
        onInteraction()
        action()
        refresh++
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.extraLarge,
        shadowElevation = FloatingToolbarDefaults.ContainerExpandedElevation,
        modifier = modifier
            .widthIn(max = 356.dp)
            .fillMaxWidth()
    ) {
        Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 6.dp)) {
            if (!loading && !state.isPlaying && dragPosition == null) {
                FilledTonalButton(onClick = onAnimate, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Icon(ImageVector.vectorResource(R.drawable.ic_animation), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.button_carry_on_this_frame), modifier = Modifier.padding(start = 8.dp))
                }
            }
            // Sharper while it plays, and next to how it was
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides CHIP_HEIGHT) {
                if (state.sharpen && state.tuning) {
                    LookControls(state.look, enabled = !loading, onChange = { look -> act { SharedVideoPlayer.setLook(context, look) } }, onCopy = { share -> act { onCopy(share) } })
                }
                // Onto two lines where the words are long
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                    itemVerticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(end = 8.dp)
                ) {
                    if (state.sharpen) {
                        FilterChip(
                            selected = state.compare,
                            onClick = { act { SharedVideoPlayer.setCompare(!state.compare) } },
                            enabled = !loading,
                            label = { Text(stringResource(R.string.video_sharpen_compare)) }
                        )
                    }
                    FilterChip(
                        selected = state.sharpen,
                        onClick = { act { SharedVideoPlayer.setSharpen(context, !state.sharpen) } },
                        enabled = !loading,
                        // How strongly, without having to open the controls for it
                        label = { Text(stringResource(R.string.video_sharpen) + if (state.sharpen) " +${state.look.amount}" else "") }
                    )
                    if (state.sharpen) {
                        IconToggleButton(
                            checked = state.tuning,
                            onCheckedChange = { open -> act { SharedVideoPlayer.setTuning(open) } },
                            modifier = Modifier.size(CHIP_HEIGHT)
                        ) {
                            Icon(ImageVector.vectorResource(R.drawable.ic_tune), contentDescription = stringResource(R.string.video_look))
                        }
                    }
                }
            }
            // Row 1: seeking
            val positionLabel = stringResource(R.string.video_position)
            val positionState = stringResource(R.string.content_description_video_position, elapsed, total)
            val back5 = stringResource(R.string.video_back_5s)
            val forward5 = stringResource(R.string.video_forward_5s)
            val positionRange = 0f..(durationMs ?: 1L).toFloat()
            val positionSlider = remember(positionRange) { SliderState(trackRange = positionRange) }
            positionSlider.value = shownMs.toFloat().coerceIn(0f, (durationMs ?: 1L).toFloat())
            // As tall as it's drawn, so it doesn't reach up over the buttons
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides SLIDER_HEIGHT) {
                Slider(
                    state = positionSlider,
                    // Scrubbing: the picture follows the finger (paused meanwhile), landing exactly on its frame at the end
                    onValueChange = { value ->
                        if (dragPosition == null) {
                            onDraggingChange(true)
                            playedBeforeDrag = state.isPlaying
                            // Always: one that ended would play on from where it's let go
                            SharedVideoPlayer.pause()
                            SharedVideoPlayer.startScrub()
                        }
                        dragPosition = value
                        SharedVideoPlayer.scrubTo(value.toLong())
                    },
                    onValueChangeFinished = {
                        dragPosition?.let { SharedVideoPlayer.endScrub(it.toLong()) }
                        dragPosition = null
                        if (playedBeforeDrag) SharedVideoPlayer.togglePlayback()
                        playedBeforeDrag = false
                        onDraggingChange(false)
                        act {}
                    },
                    enabled = !loading && durationMs != null,
                    thumb = {
                        SliderDefaults.Thumb(remember { MutableInteractionSource() }, thumbSize = DpSize(4.dp, 24.dp))
                    },
                    track = { sliderState ->
                        SliderDefaults.Track(sliderState = sliderState, modifier = Modifier.height(8.dp), drawStopIndicator = null)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(SLIDER_HEIGHT)
                        .padding(horizontal = 8.dp)
                        .semantics {
                            contentDescription = positionLabel
                            stateDescription = positionState
                            if (durationMs != null) {
                                customActions = listOf(
                                    CustomAccessibilityAction(back5) {
                                        act { SharedVideoPlayer.seekTo((positionMs - 5000).coerceAtLeast(0L)) }; true
                                    },
                                    CustomAccessibilityAction(forward5) {
                                        act { SharedVideoPlayer.seekTo((positionMs + 5000).coerceAtMost(durationMs)) }; true
                                    }
                                )
                            }
                        }
                )
            }

            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides BUTTON_SIZE) {
                // Row 2: time | frame back, play/pause, frame forward, sound, loop, actions
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(BUTTON_SIZE)
                ) {
                    Box(Modifier.weight(1f).padding(start = 8.dp), contentAlignment = Alignment.CenterStart) {
                        Text(
                            text = buildAnnotatedString {
                                append(elapsed)
                                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) { append(" / $total") }
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            maxLines = 2,
                            // The slider announces the position
                            modifier = Modifier.semantics { contentDescription = "" }
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FrameStepButton(
                            icon = ImageVector.vectorResource(R.drawable.ic_chevron_left),
                            label = stringResource(R.string.video_previous_frame),
                            enabled = !loading && !atStart,
                            onStep = { act { SharedVideoPlayer.stepFrame(-1) } }
                        )
                        val playLabel = stringResource(
                            if (state.isPlaying) R.string.content_description_pause_video else R.string.content_description_play_video
                        )
                        FilledIconButton(
                            onClick = { act { SharedVideoPlayer.togglePlayback() } },
                            enabled = !loading,
                            shapes = IconButtonDefaults.shapes(),
                            modifier = Modifier.size(BUTTON_SIZE)
                        ) {
                            if (loading) {
                                LoadingIndicator(Modifier.size(24.dp))
                            } else {
                                Icon(
                                    imageVector = if (state.isPlaying) ImageVector.vectorResource(R.drawable.ic_pause) else ImageVector.vectorResource(R.drawable.ic_play_arrow),
                                    contentDescription = playLabel
                                )
                            }
                        }
                        FrameStepButton(
                            icon = ImageVector.vectorResource(R.drawable.ic_chevron_right),
                            label = stringResource(R.string.video_next_frame),
                            enabled = !loading && !atEnd,
                            onStep = { act { SharedVideoPlayer.stepFrame(1) } }
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val toggleColors = IconButtonDefaults.iconToggleButtonColors(
                            checkedContentColor = MaterialTheme.colorScheme.onSurface
                        )
                        val noSound = state.hasAudio == false
                        val soundLabel = stringResource(if (noSound) R.string.video_no_sound else R.string.video_sound)
                        val soundState = stringResource(if (state.muted) R.string.video_sound_off else R.string.video_sound_on)
                        IconToggleButton(
                            checked = !state.muted && !noSound,
                            onCheckedChange = { soundOn -> act { SharedVideoPlayer.setMuted(!soundOn) } },
                            enabled = state.hasAudio == true,
                            colors = toggleColors,
                            modifier = Modifier.size(BUTTON_SIZE).semantics {
                                contentDescription = soundLabel
                                if (!noSound) stateDescription = soundState
                            }
                        ) {
                            Icon(
                                imageVector = if (state.muted || noSound) ImageVector.vectorResource(R.drawable.ic_volume_off) else ImageVector.vectorResource(R.drawable.ic_volume_up),
                                contentDescription = null
                            )
                        }
                        val loopLabel = stringResource(R.string.video_loop)
                        val loopState = stringResource(if (state.loop) R.string.video_loop_on else R.string.video_loop_off)
                        IconToggleButton(
                            checked = state.loop,
                            onCheckedChange = { loop -> act { SharedVideoPlayer.setViewerLoop(context, loop) } },
                            colors = toggleColors,
                            modifier = Modifier.size(BUTTON_SIZE).semantics {
                                contentDescription = loopLabel
                                stateDescription = loopState
                            }
                        ) {
                            Icon(
                                // A straight arrow when it plays once: repeat_on's filled box would read as a container
                                imageVector = if (state.loop) ImageVector.vectorResource(R.drawable.ic_repeat) else ImageVector.vectorResource(R.drawable.ic_arrow_right_alt),
                                contentDescription = null
                            )
                        }
                        IconToggleButton(
                            checked = actionsShown,
                            onCheckedChange = { act(onActions) },
                            colors = toggleColors,
                            modifier = Modifier.size(BUTTON_SIZE)
                        ) {
                            Icon(
                                ImageVector.vectorResource(R.drawable.ic_more_vert),
                                contentDescription = stringResource(R.string.button_more_options)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * A frame step (chevrons: a single small step; skip_previous/next would mean another recording, fast_rewind/forward
 * a fast seek): one step per tap (with a haptic tick); held, it repeats after 400 ms every 80 ms until let go.
 * TalkBack's activation, which doesn't press, steps once through the click.
 */
@Composable
private fun FrameStepButton(icon: ImageVector, label: String, enabled: Boolean, onStep: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    // Whether the press already stepped, so its click doesn't step again
    var steppedByPress by remember { mutableStateOf(false) }
    LaunchedEffect(pressed, enabled) {
        if (!pressed || !enabled) return@LaunchedEffect
        steppedByPress = true
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        onStep()
        delay(400)
        while (true) {
            onStep()
            delay(80)
        }
    }
    IconButton(
        modifier = Modifier.size(BUTTON_SIZE),
        onClick = {
            if (!steppedByPress) onStep()
            steppedByPress = false
        },
        enabled = enabled,
        interactionSource = interactionSource
    ) {
        Icon(icon, contentDescription = label)
    }
}

// Six of these and the time fit across a phone
private val BUTTON_SIZE = 42.dp
private val SLIDER_HEIGHT = 32.dp
private val CHIP_HEIGHT = 40.dp

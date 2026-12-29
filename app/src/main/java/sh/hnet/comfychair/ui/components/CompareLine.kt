package sh.hnet.comfychair.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import sh.hnet.comfychair.R

/**
 * The line between a video as it was and as it's sharpened, over the video itself ([modifier] gives it its size). It
 * can be taken anywhere along its length and moved sideways; the handle only shows that.
 */
@Composable
fun CompareLine(modifier: Modifier = Modifier) {
    val state by SharedVideoPlayer.state.collectAsState()
    if (!state.sharpen || !state.compare) return
    var size by remember { mutableStateOf(IntSize.Zero) }
    Box(
        modifier
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val from = SharedVideoPlayer.state.value.split
                    if (size.width == 0 || abs(down.position.x - from * size.width) > GRAB.toPx()) return@awaitEachGesture
                    var moving = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        // Two fingers zoom
                        if (!change.pressed || event.changes.size > 1) break
                        val moved = change.position - down.position
                        if (!moving) {
                            // Up or down it's not meant for the line. Taken sooner than the pages would take it
                            if (abs(moved.y) > viewConfiguration.touchSlop) break
                            moving = abs(moved.x) > viewConfiguration.touchSlop / 2 && abs(moved.x) > abs(moved.y)
                        }
                        if (moving) {
                            change.consume()
                            SharedVideoPlayer.setSplit(from + moved.x / size.width)
                        }
                    }
                }
            }
    ) {
        val label = stringResource(R.string.video_compare_line)
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .offset { IntOffset((state.split * size.width - HANDLE.toPx() / 2).roundToInt(), 0) }
                .fillMaxHeight()
                .width(HANDLE)
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(state.split, 0f..1f)
                    setProgress { SharedVideoPlayer.setSplit(it); true }
                }
        ) {
            Box(Modifier.width(2.dp).fillMaxHeight().background(Color.White))
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .offset { IntOffset(0, (size.height * HANDLE_AT - HANDLE.toPx() / 2).roundToInt()) }
                    .size(HANDLE)
                    .background(Color.White, CircleShape)
            ) {
                Icon(ImageVector.vectorResource(R.drawable.ic_chevron_left), null, Modifier.size(16.dp), tint = Color.Black)
                Icon(ImageVector.vectorResource(R.drawable.ic_chevron_right), null, Modifier.size(16.dp), tint = Color.Black)
            }
        }
    }
}

private val HANDLE = 36.dp

/** How far down the handle is: as low as the controls below leave it in sight. */
private const val HANDLE_AT = 0.42f

/** How far from the line a finger still takes it. */
private val GRAB = 28.dp

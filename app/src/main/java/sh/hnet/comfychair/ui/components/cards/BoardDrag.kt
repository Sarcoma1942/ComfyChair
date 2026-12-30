package sh.hnet.comfychair.ui.components.cards

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.drag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import sh.hnet.comfychair.model.Card
import sh.hnet.comfychair.model.LoraSelection
import sh.hnet.comfychair.viewmodel.ReferenceItem

/** Something held: a card, a LoRA, a picture, clip or sound added beside them, or a picture for the library's photo buttons. */
class Held(
    val card: Card? = null,
    val reference: ReferenceItem? = null,
    /** Already added, so it can be thrown away */
    val added: Boolean = false,
    /** The file name of a picture beside the photo buttons */
    val picture: String? = null,
    val lora: LoraSelection? = null
) {
    val id: String get() = card?.id ?: reference?.id ?: lora?.let { "lora/" + it.name } ?: picture.orEmpty()
}

/** What's being dragged on a board, where it is, and what it's over. All places are in window coordinates. */
class BoardDrag {
    var held by mutableStateOf<Held?>(null)
        private set
    var position by mutableStateOf(Offset.Zero)
        private set
    /** The board's card under the finger */
    var over by mutableStateOf<String?>(null)
        private set
    var overBoard by mutableStateOf(false)
        private set
    var overTrash by mutableStateOf(false)
        private set

    /** Where the board's cards are, by id */
    val cards = HashMap<String, Rect>()
    var board: Rect = Rect.Zero
    var trash: Rect = Rect.Zero

    fun start(item: Held, at: Offset) {
        held = item
        move(at)
    }

    fun move(to: Offset) {
        position = to
        val item = held ?: return
        overTrash = item.added && trash.contains(to)
        overBoard = !overTrash && (item.card != null || item.picture != null || item.lora != null) && board.contains(to)
        // A LoRA is for all of it, wherever it's dropped
        over = if (!overBoard || item.lora != null) null else cards.entries.firstOrNull { it.key != item.id && it.value.contains(to) }?.key
    }

    fun clear() {
        held = null
        over = null
        overBoard = false
        overTrash = false
    }
}

/**
 * Lets [item] be picked up: by holding it, and with [upwards] also by sliding it up at once (a card of the tray, whose
 * list scrolls sideways). [onDrop] is called where it's let go, before the drag is cleared; [onHold] instead when it was
 * held and let go in its place.
 */
@Composable
fun Modifier.dragSource(drag: BoardDrag, item: Held, upwards: Boolean = false, onHold: (() -> Unit)? = null, onDrop: () -> Unit): Modifier {
    val current by rememberUpdatedState(item)
    val drop by rememberUpdatedState(onDrop)
    val hold by rememberUpdatedState(onHold)
    val haptics = LocalHapticFeedback.current
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    fun window(local: Offset): Offset = place[0]?.takeIf { it.isAttached }?.localToWindow(local) ?: drag.position
    fun start(at: Offset) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        drag.start(current, window(at))
    }
    fun end() {
        drop()
        drag.clear()
    }
    val slideUp = if (!upwards) Modifier else Modifier.pointerInput(drag) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val first = awaitVerticalTouchSlopOrCancellation(down.id) { change, over -> if (over < 0) change.consume() }
            if (first != null) {
                start(first.position)
                val finished = drag(first.id) {
                    it.consume()
                    drag.move(window(it.position))
                }
                if (finished) end() else drag.clear()
            }
        }
    }
    // Where the finger is lifted counts, also when it got there faster than the last move told
    val lifted = Modifier.pointerInput(drag) {
        awaitPointerEventScope {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull() ?: continue
                if (change.changedToUpIgnoreConsumed() && drag.held?.id == current.id) drag.move(window(change.position))
            }
        }
    }
    return this
        .onGloballyPositioned { place[0] = it }
        .then(lifted)
        .then(slideUp)
        // Inside the other: it sees each move first, so once holding has begun a slide up doesn't begin too
        .pointerInput(drag) {
            var moved = 0f
            detectDragGesturesAfterLongPress(
                onDragStart = {
                    moved = 0f
                    start(it)
                },
                onDrag = { change, amount ->
                    change.consume()
                    moved += amount.getDistance()
                    drag.move(window(change.position))
                },
                onDragEnd = {
                    val held = hold
                    if (held != null && moved < viewConfiguration.touchSlop) {
                        drag.clear()
                        held()
                    } else {
                        end()
                    }
                },
                onDragCancel = { drag.clear() }
            )
        }
}

/** Tells [drag] where the board's card [id] is. */
@Composable
fun Modifier.dropTarget(drag: BoardDrag, id: String): Modifier {
    DisposableEffect(drag, id) { onDispose { drag.cards.remove(id) } }
    return onGloballyPositioned { drag.cards[id] = it.boundsInWindow() }
}

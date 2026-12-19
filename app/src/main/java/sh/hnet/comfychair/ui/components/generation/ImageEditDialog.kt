package sh.hnet.comfychair.ui.components.generation

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import sh.hnet.comfychair.R

/** One eraser stroke, in the image's own coordinates (0..1 across and down) with its width as a share of the image width. */
private class EraseStroke(val points: List<Offset>, val width: Float)

/**
 * Edits a reference image before it's used: Crop keeps a rectangle of it (drag a corner or the middle), Erase paints over
 * the parts that shouldn't count (they become plain white, which MiniMax H3 reads as nothing). [onDone] gets the result.
 */
@Composable
fun ImageEditDialog(image: Bitmap, onDismiss: () -> Unit, onDone: (Bitmap) -> Unit) {
    val imageBitmap = remember(image) { image.asImageBitmap() }
    var erasing by remember { mutableStateOf(false) }
    // The crop rectangle, in the image's own coordinates (0..1)
    var crop by remember { mutableStateOf(Rect(0f, 0f, 1f, 1f)) }
    val strokes = remember { mutableStateListOf<EraseStroke>() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var brush by remember { mutableFloatStateOf(0.06f) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    // Undo: crops and strokes in the order they were made
    val history = remember { mutableStateListOf<Any>() }

    // Where the image is drawn in the box (fitted, centred)
    val shown: Rect = run {
        if (boxSize.width == 0 || boxSize.height == 0) return@run Rect.Zero
        val scale = min(boxSize.width.toFloat() / image.width, boxSize.height.toFloat() / image.height)
        val w = image.width * scale
        val h = image.height * scale
        val left = (boxSize.width - w) / 2f
        val top = (boxSize.height - h) / 2f
        Rect(left, top, left + w, top + h)
    }
    fun toImage(p: Offset) = Offset(
        ((p.x - shown.left) / shown.width).coerceIn(0f, 1f),
        ((p.y - shown.top) / shown.height).coerceIn(0f, 1f)
    )
    fun toScreen(p: Offset) = Offset(shown.left + p.x * shown.width, shown.top + p.y * shown.height)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(4.dp)) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(android.R.string.cancel))
                }
                Text(
                    stringResource(R.string.edit_image_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        when (val last = history.removeLastOrNull()) {
                            is EraseStroke -> strokes.remove(last)
                            is Rect -> crop = last
                        }
                    },
                    enabled = history.isNotEmpty()
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = stringResource(R.string.edit_image_undo))
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp)
                    .onSizeChanged { boxSize = it }
                    .pointerInput(erasing, shown) {
                        if (erasing) {
                            detectDragGestures(
                                onDragStart = { current = listOf(toImage(it)) },
                                onDrag = { change, _ ->
                                    change.consume()
                                    current = current + toImage(change.position)
                                },
                                onDragEnd = {
                                    if (current.isNotEmpty()) {
                                        val stroke = EraseStroke(current, brush)
                                        strokes += stroke
                                        history += stroke
                                    }
                                    current = emptyList()
                                },
                                onDragCancel = { current = emptyList() }
                            )
                        } else {
                            // Which part of the crop rectangle the finger took: a corner, or the whole (moved)
                            var handle = -1
                            var before = crop
                            detectDragGestures(
                                onDragStart = { start ->
                                    before = crop
                                    val corners = listOf(crop.topLeft, crop.topRight, crop.bottomLeft, crop.bottomRight).map(::toScreen)
                                    val nearest = corners.indices.minBy { (corners[it] - start).getDistance() }
                                    handle = if ((corners[nearest] - start).getDistance() < 48.dp.toPx()) nearest else 4
                                },
                                onDrag = { change, drag ->
                                    change.consume()
                                    val d = Offset(drag.x / shown.width, drag.y / shown.height)
                                    val minSize = 0.05f
                                    crop = when (handle) {
                                        0 -> crop.copy(left = (crop.left + d.x).coerceIn(0f, crop.right - minSize), top = (crop.top + d.y).coerceIn(0f, crop.bottom - minSize))
                                        1 -> crop.copy(right = (crop.right + d.x).coerceIn(crop.left + minSize, 1f), top = (crop.top + d.y).coerceIn(0f, crop.bottom - minSize))
                                        2 -> crop.copy(left = (crop.left + d.x).coerceIn(0f, crop.right - minSize), bottom = (crop.bottom + d.y).coerceIn(crop.top + minSize, 1f))
                                        3 -> crop.copy(right = (crop.right + d.x).coerceIn(crop.left + minSize, 1f), bottom = (crop.bottom + d.y).coerceIn(crop.top + minSize, 1f))
                                        else -> {
                                            val dx = d.x.coerceIn(-crop.left, 1f - crop.right)
                                            val dy = d.y.coerceIn(-crop.top, 1f - crop.bottom)
                                            crop.translate(dx, dy)
                                        }
                                    }
                                },
                                onDragEnd = { if (crop != before) history += before }
                            )
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (shown == Rect.Zero) return@Canvas
                    drawImage(
                        imageBitmap,
                        dstOffset = IntOffset(shown.left.toInt(), shown.top.toInt()),
                        dstSize = IntSize(shown.width.toInt(), shown.height.toInt())
                    )
                    // Erased parts, as they'll come out: white
                    fun drawStroke(points: List<Offset>, width: Float) {
                        val strokeWidth = width * shown.width
                        if (points.size == 1) {
                            drawCircle(Color.White, strokeWidth / 2f, toScreen(points[0]))
                            return
                        }
                        val path = Path().apply {
                            val first = toScreen(points[0])
                            moveTo(first.x, first.y)
                            points.drop(1).forEach { val p = toScreen(it); lineTo(p.x, p.y) }
                        }
                        drawPath(path, Color.White, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                    strokes.forEach { drawStroke(it.points, it.width) }
                    if (current.isNotEmpty()) drawStroke(current, brush)

                    // Outside the crop: dimmed
                    val c = Rect(toScreen(crop.topLeft), toScreen(crop.bottomRight))
                    val dim = Color.Black.copy(alpha = 0.55f)
                    drawRect(dim, shown.topLeft, Size(shown.width, c.top - shown.top))
                    drawRect(dim, Offset(shown.left, c.bottom), Size(shown.width, shown.bottom - c.bottom))
                    drawRect(dim, Offset(shown.left, c.top), Size(c.left - shown.left, c.height))
                    drawRect(dim, Offset(c.right, c.top), Size(shown.right - c.right, c.height))
                    drawRect(Color.White, c.topLeft, c.size, style = Stroke(2.dp.toPx()))
                    if (!erasing) {
                        listOf(c.topLeft, c.topRight, c.bottomLeft, c.bottomRight).forEach {
                            drawCircle(Color.White, 8.dp.toPx(), it)
                        }
                    }
                }
            }

            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = !erasing,
                        onClick = { erasing = false },
                        label = { Text(stringResource(R.string.edit_image_crop)) },
                        leadingIcon = { Icon(Icons.Rounded.Crop, contentDescription = null) }
                    )
                    FilterChip(
                        selected = erasing,
                        onClick = { erasing = true },
                        label = { Text(stringResource(R.string.edit_image_erase)) },
                        leadingIcon = { Icon(Icons.Rounded.Brush, contentDescription = null) }
                    )
                    TextButton(onClick = {
                        history.clear()
                        strokes.clear()
                        crop = Rect(0f, 0f, 1f, 1f)
                    }) { Text(stringResource(R.string.edit_image_reset)) }
                }
                if (erasing) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.edit_image_brush), style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(64.dp))
                        Slider(value = brush, onValueChange = { brush = it }, valueRange = 0.01f..0.2f, modifier = Modifier.weight(1f))
                    }
                }
                Text(
                    stringResource(if (erasing) R.string.edit_image_erase_hint else R.string.edit_image_crop_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                Button(
                    onClick = { onDone(render(image, crop, strokes.toList())) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null)
                    Text(stringResource(R.string.edit_image_done), modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

/** The edited image: the strokes painted white over the original, then the crop rectangle cut out. */
private fun render(image: Bitmap, crop: Rect, strokes: List<EraseStroke>): Bitmap {
    val out = image.copy(Bitmap.Config.ARGB_8888, true)
    if (strokes.isNotEmpty()) {
        val canvas = android.graphics.Canvas(out)
        strokes.forEach { stroke ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = stroke.width * image.width
            }
            if (stroke.points.size == 1) {
                val p = stroke.points[0]
                canvas.drawCircle(p.x * image.width, p.y * image.height, paint.strokeWidth / 2f,
                    Paint(paint).apply { style = Paint.Style.FILL })
            } else {
                val path = android.graphics.Path()
                path.moveTo(stroke.points[0].x * image.width, stroke.points[0].y * image.height)
                stroke.points.drop(1).forEach { path.lineTo(it.x * image.width, it.y * image.height) }
                canvas.drawPath(path, paint)
            }
        }
    }
    val left = (crop.left * image.width).toInt().coerceIn(0, image.width - 1)
    val top = (crop.top * image.height).toInt().coerceIn(0, image.height - 1)
    val right = max(left + 1, min(image.width, (crop.right * image.width).toInt()))
    val bottom = max(top + 1, min(image.height, (crop.bottom * image.height).toInt()))
    if (left == 0 && top == 0 && right == image.width && bottom == image.height) return out
    return Bitmap.createBitmap(out, left, top, right - left, bottom - top).also { if (it !== out) out.recycle() }
}

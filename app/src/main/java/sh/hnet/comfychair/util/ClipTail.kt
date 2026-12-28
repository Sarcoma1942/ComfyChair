package sh.hnet.comfychair.util

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.ceil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.model.FilmGraph

/** The last moment of a clip kept on the phone, for the next one to carry on from: any clip will do, a cut one too. */
object ClipTail {
    private const val TAG = "ClipTail"
    private const val MAX_EDGE = 1920
    private const val QUALITY = 98
    /** Pictures read at once: each takes megabytes */
    private const val AT_ONCE = 8

    /** The width and height [clip] is shown at; null if it can't be read. */
    fun size(clip: File): Pair<Int, Int>? = reading(clip) { reader ->
        fun number(key: Int) = reader.extractMetadata(key)?.toIntOrNull() ?: 0
        val width = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
        val height = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
        if (width <= 0 || height <= 0) null
        else if (number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0) height to width else width to height
    }

    /** The last [FilmGraph.LEAD] pictures of [clip] before [endMs] (null: its end) at H3's rate, as JPEGs; null if it can't be read. */
    fun pictures(clip: File, endMs: Long?): List<ByteArray>? = reading(clip) { reader ->
        val count = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toIntOrNull() ?: 0
        val lengthMs = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        if (count <= 0 || lengthMs <= 0) return@reading null
        val wanted = FilmGraph.tail(count, lengthMs, endMs)
        val found = HashMap<Int, ByteArray>()
        wanted.distinct().chunked(AT_ONCE).forEach { part ->
            val from = part.first()
            // Those between them too, as reading them in one go is far quicker, unless there are many
            if (part.last() - from < AT_ONCE * 2) {
                reader.getFramesAtIndex(from, part.last() - from + 1).forEachIndexed { i, frame ->
                    if (from + i in part) found[from + i] = jpeg(frame)
                    frame.recycle()
                }
            } else part.forEach { index -> reader.getFrameAtIndex(index)?.let { found[index] = jpeg(it) } }
        }
        wanted.map { found[it] ?: return@reading null }
    }

    private fun jpeg(frame: Bitmap): ByteArray {
        val scale = MAX_EDGE.toFloat() / maxOf(frame.width, frame.height)
        val fitted = if (scale < 1f) Bitmap.createScaledBitmap(frame, (frame.width * scale).toInt(), (frame.height * scale).toInt(), true) else frame
        return ByteArrayOutputStream().also { fitted.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }.toByteArray()
    }

    private fun <T> reading(clip: File, block: (MediaMetadataRetriever) -> T?): T? = try {
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(clip.path)
            block(reader)
        } finally {
            reader.release()
        }
    } catch (e: Exception) {
        DebugLogger.w(TAG, "Clip not read: ${e.javaClass.simpleName}")
        null
    }

    /** The sound of the same moment of [clip], as an M4A; null when it has none. */
    @OptIn(UnstableApi::class)
    suspend fun sound(context: Context, clip: File, endMs: Long?): ByteArray? {
        val end = withContext(Dispatchers.IO) { soundEnd(clip) }?.let { minOf(it, endMs ?: it) } ?: return null
        val start = (end - ceil(FilmGraph.LEAD * 1000.0 / FilmGraph.FPS).toLong()).coerceAtLeast(0)
        val output = File(context.cacheDir, "clip_tail.m4a")
        val item = EditedMediaItem.Builder(
            MediaItem.Builder().setUri(Uri.fromFile(clip)).setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder().setStartPositionMs(start).setEndPositionMs(end).build()
            ).build()
        ).setRemoveVideo(true).build()
        val done = withContext(Dispatchers.Main) {
            output.delete()
            suspendCancellableCoroutine { continuation ->
                val transformer = Transformer.Builder(context.applicationContext).setAudioMimeType("audio/mp4a-latm")
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (continuation.isActive) continuation.resume(true)
                        }

                        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                            DebugLogger.w(TAG, "Sound not read: ${exportException.errorCodeName}")
                            if (continuation.isActive) continuation.resume(false)
                        }
                    }).build()
                transformer.start(item, output.absolutePath)
            }
        }
        return withContext(Dispatchers.IO) {
            output.takeIf { done && it.length() > 0 }?.readBytes().also { output.delete() }
        }
    }

    /** How long the sound of [clip] is, in ms; null when it has none. */
    private fun soundEnd(clip: File): Long? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(clip.path)
            (0 until extractor.trackCount).map(extractor::getTrackFormat)
                .firstOrNull { it.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }
                ?.let { if (it.containsKey(MediaFormat.KEY_DURATION)) it.getLong(MediaFormat.KEY_DURATION) / 1000 else null }
        } catch (_: Exception) {
            null
        } finally {
            extractor.release()
        }
    }
}

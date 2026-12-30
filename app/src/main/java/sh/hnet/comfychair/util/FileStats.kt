package sh.hnet.comfychair.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.cache.InMemoryVideo
import sh.hnet.comfychair.cache.MediaCache
import sh.hnet.comfychair.cache.MediaCacheKey
import sh.hnet.comfychair.viewmodel.MediaViewerItem
import java.io.File

/** A picture's or clip's file as it is: size on screen and on disk, and for a clip its length, frames and sound. */
data class FileStats(
    val name: String?,
    val width: Int,
    val height: Int,
    val sizeBytes: Long?,
    val format: String?,
    val durationMs: Long? = null,
    val frames: Int? = null,
    val bitrate: Long? = null,
    val hasAudio: Boolean? = null
) {
    val megapixels: Double get() = width.toLong() * height / 1_000_000.0
    val fps: Double? get() = if (frames != null && durationMs != null && durationMs > 0) frames * 1000.0 / durationMs else null

    /** The aspect ratio as a simple ratio (16:9) when there is one, else as x:1. */
    val aspect: String?
        get() {
            if (width <= 0 || height <= 0) return null
            tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
            val g = gcd(width, height)
            val w = width / g
            val h = height / g
            return if (w <= 32 && h <= 32) "$w:$h" else "%.2f:1".format(width.toDouble() / height)
        }

    companion object {
        /** A picture: read from the file itself (the shown bitmap may be scaled down), else from [bitmap]. */
        suspend fun ofImage(item: MediaViewerItem?, bitmap: Bitmap?): FileStats? {
            val bytes = item?.let { MediaCache.fetchImageBytes(MediaCacheKey(it.promptId, it.filename), it.subfolder, it.type) }
            return withContext(Dispatchers.Default) {
                if (bytes != null) {
                    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                    if (options.outWidth > 0) {
                        return@withContext FileStats(
                            item?.filename, options.outWidth, options.outHeight, bytes.size.toLong(),
                            options.outMimeType?.substringAfter('/')?.uppercase()
                        )
                    }
                }
                bitmap?.let { FileStats(item?.filename, it.width, it.height, null, null) }
            }
        }

        /** A file on the device (a reference): a picture, or a clip or sound when [video]. */
        suspend fun ofFile(context: Context, file: File, video: Boolean, name: String?): FileStats? {
            if (video) return ofVideo(context, null, Uri.fromFile(file))?.copy(name = name)
            return withContext(Dispatchers.IO) {
                if (!file.exists()) return@withContext null
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, options)
                if (options.outWidth <= 0) return@withContext null
                FileStats(name, options.outWidth, options.outHeight, file.length(), options.outMimeType?.substringAfter('/')?.uppercase())
            }
        }

        /** A clip, from its file on the device ([uri], else the cached copy of [item]). */
        suspend fun ofVideo(context: Context, item: MediaViewerItem?, uri: Uri?): FileStats? {
            val source = uri ?: item?.let { MediaCache.getVideoUri(MediaCacheKey(it.promptId, it.filename), context) } ?: return null
            return withContext(Dispatchers.IO) {
                val retriever = MediaMetadataRetriever()
                try {
                    InMemoryVideo.setDataSource(retriever, context, source)
                    fun key(k: Int) = retriever.extractMetadata(k)
                    var width = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    var height = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    // As it plays: a clip filmed turned is shown turned
                    val rotation = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                    if (rotation == 90 || rotation == 270) width = height.also { height = width }
                    val size = InMemoryVideo.bytes(source)?.size?.toLong() ?: try {
                        context.contentResolver.openAssetFileDescriptor(source, "r")?.use { it.length }?.takeIf { it > 0 }
                    } catch (_: Exception) {
                        null
                    } ?: source.path?.let { File(it) }?.takeIf { it.exists() }?.length()
                    FileStats(
                        name = item?.filename,
                        width = width,
                        height = height,
                        sizeBytes = size,
                        format = key(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)?.substringAfter('/')?.uppercase(),
                        durationMs = key(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull(),
                        frames = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toIntOrNull(),
                        bitrate = key(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull(),
                        hasAudio = key(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
                    )
                } catch (e: Exception) {
                    DebugLogger.w("FileStats", "Video not read: ${e.javaClass.simpleName}")
                    null
                } finally {
                    runCatching { retriever.release() }
                }
            }
        }
    }
}

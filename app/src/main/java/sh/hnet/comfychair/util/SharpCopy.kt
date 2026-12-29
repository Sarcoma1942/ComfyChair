package sh.hnet.comfychair.util

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.R

/**
 * Makes a copy of a video that looks everywhere as it does sharpened in the player ([SharpVideo]). One at a time, and
 * for as long as the app runs, not the screen it was started on.
 */
object SharpCopy {
    private const val TAG = "SharpCopy"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _progress = MutableStateFlow<Float?>(null)

    /** How far the copy being made is, 0 to 1; null while there's none. */
    val progress: StateFlow<Float?> = _progress.asStateFlow()

    /**
     * Makes the copy with [look], then saves it to the phone's gallery, or offers it to other apps ([share]).
     *
     * @param video Writes the video into the file it gets; false when it can't
     */
    fun make(context: Context, look: SharpLook, share: Boolean, video: suspend (File) -> Boolean) {
        if (_progress.value != null) return
        val app = context.applicationContext
        _progress.value = 0f
        scope.launch {
            val folder = File(app.cacheDir, "sharp_copy")
            val from = File(folder, "from.mp4")
            val to = File(folder, "to.mp4")
            try {
                val ready = withContext(Dispatchers.IO) {
                    folder.mkdirs()
                    to.delete()
                    video(from)
                }
                val done = ready && export(app, from, to, look)
                if (done && share) {
                    val uri = MediaExport.shareFile(app, MediaExport.Kind.VIDEO) { out -> to.inputStream().use { it.copyTo(out) } }
                    if (uri == null) AppErrors.report(app, R.string.error_sharp_copy)
                    else MediaExport.startShare(app, listOf(uri), MediaExport.Kind.VIDEO.mimeType, app.getString(R.string.share_video))
                } else {
                    val saved = done && MediaExport.saveVideo(app, Uri.fromFile(to), "ComfyChair-sharp")
                    AppErrors.notify(app, if (saved) R.string.msg_sharp_copy_saved else R.string.error_sharp_copy)
                }
            } catch (e: Exception) {
                DebugLogger.w(TAG, "No copy: ${e.javaClass.simpleName}")
                AppErrors.report(app, R.string.error_sharp_copy)
            } finally {
                withContext(Dispatchers.IO) { folder.deleteRecursively() }
                _progress.value = null
            }
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun export(context: Context, from: File, to: File, look: SharpLook): Boolean {
        val bitrate = withContext(Dispatchers.IO) { bitrate(from) }
        return withContext(Dispatchers.Main) {
            var transformer: Transformer? = null
            val poller = launch {
                val holder = ProgressHolder()
                while (true) {
                    delay(300)
                    if (transformer?.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) _progress.value = holder.progress / 100f
                }
            }
            try {
                suspendCancellableCoroutine { continuation ->
                    val created = Transformer.Builder(context)
                        // Upright videos as such, not on their side with a note to turn them, which some apps miss
                        .setPortraitEncodingEnabled(true)
                        .setEncoderFactory(
                            DefaultEncoderFactory.Builder(context)
                                .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build())
                                .build()
                        )
                        .addListener(object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                if (continuation.isActive) continuation.resume(true)
                            }

                            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                                DebugLogger.w(TAG, "Not made: ${exportException.errorCodeName}")
                                if (continuation.isActive) continuation.resume(false)
                            }
                        })
                        .build()
                    transformer = created
                    continuation.invokeOnCancellation { Handler(Looper.getMainLooper()).post { created.cancel() } }
                    val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(from)))
                        .setEffects(Effects(emptyList(), listOf(SharpEffect(look))))
                        .build()
                    created.start(item, to.absolutePath)
                }
            } finally {
                poller.cancel()
            }
        }
    }

    /** Bits per second, plenty for what the sharpening brings out, and more for grain, which is never the same twice. */
    private fun bitrate(video: File): Int {
        val reader = MediaMetadataRetriever()
        val pixels = try {
            reader.setDataSource(video.path)
            fun number(key: Int) = reader.extractMetadata(key)?.toIntOrNull() ?: 0
            val (width, height) = SharpVideo.savedAt(
                number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).coerceAtLeast(2),
                number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).coerceAtLeast(2)
            )
            width.toLong() * height
        } finally {
            reader.release()
        }
        return (pixels * 8).coerceIn(8_000_000L, 40_000_000L).toInt()
    }
}

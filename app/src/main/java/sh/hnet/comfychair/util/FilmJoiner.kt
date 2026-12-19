package sh.hnet.comfychair.util

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Joins a film's clips into one MP4, one after another, with Media3 Transformer on the device. Clips without a
 * soundtrack get silence, so the sound of the others stays in sync.
 */
object FilmJoiner {
    private const val TAG = "FilmJoiner"

    /** Join [clips] into [output]; true when it worked. */
    @OptIn(UnstableApi::class)
    suspend fun join(context: Context, clips: List<File>, output: File): Boolean = withContext(Dispatchers.Main) {
        if (clips.isEmpty()) return@withContext false
        output.delete()
        val items = clips.map { EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(it))).build() }
        val composition = Composition.Builder(EditedMediaItemSequence.withAudioAndVideoFrom(items)).build()
        suspendCancellableCoroutine { continuation ->
            val transformer = Transformer.Builder(context)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (continuation.isActive) continuation.resume(true)
                    }

                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        DebugLogger.w(TAG, "Join failed: ${exportException.errorCodeName}")
                        if (continuation.isActive) continuation.resume(false)
                    }
                })
                .build()
            continuation.invokeOnCancellation { Handler(Looper.getMainLooper()).post { transformer.cancel() } }
            transformer.start(composition, output.absolutePath)
        }
    }
}

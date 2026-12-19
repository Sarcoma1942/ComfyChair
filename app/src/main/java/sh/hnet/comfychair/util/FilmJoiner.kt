package sh.hnet.comfychair.util

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.R

/**
 * Joins a film's clips into one MP4 with Media3 Transformer, on the device. It runs for the app's lifetime, not a
 * screen's, so closing the Films sheet doesn't stop it. Clips that share a format are joined as they are (no
 * re-encoding: fast, full quality); otherwise they're re-encoded, with silence for clips without sound.
 */
object FilmJoiner {
    private const val TAG = "FilmJoiner"

    /** The join in progress, if any: the film, and how far it is (0..1, or -1 while unknown). */
    data class Progress(val filmId: String, val progress: Float)

    private val _current = MutableStateFlow<Progress?>(null)
    val current: StateFlow<Progress?> = _current

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var running: Job? = null

    /**
     * Join [clips] of film [filmId] and save the result to the gallery; tells the user how it went. The joined file is
     * kept at [output] to watch. Ignored while another join runs.
     */
    fun start(context: Context, filmId: String, clips: List<File>, output: File, onDone: (Boolean) -> Unit = {}) {
        if (running?.isActive == true || clips.isEmpty()) return
        val app = context.applicationContext
        _current.value = Progress(filmId, -1f)
        running = scope.launch {
            // As they are first; if their formats don't match, re-encoded
            val ok = join(app, clips, output, transmux = true) || join(app, clips, output, transmux = false)
            val saved = ok && MediaExport.saveVideo(app, Uri.fromFile(output), "ComfyChair-film")
            _current.value = null
            Toast.makeText(
                app,
                when {
                    saved -> R.string.films_saved
                    ok -> R.string.films_joined_not_saved
                    else -> R.string.films_join_failed
                },
                Toast.LENGTH_LONG
            ).show()
            onDone(ok)
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun join(context: Context, clips: List<File>, output: File, transmux: Boolean): Boolean =
        withContext(Dispatchers.Main) {
            output.delete()
            val items = clips.map { EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(it))).build() }
            val sequence = if (transmux) {
                EditedMediaItemSequence.Builder(items).build()
            } else {
                EditedMediaItemSequence.withAudioAndVideoFrom(items)
            }
            val composition = Composition.Builder(sequence)
                .setTransmuxVideo(transmux)
                .setTransmuxAudio(transmux)
                .build()
            var transformer: Transformer? = null
            val poller: Job = launch {
                val holder = ProgressHolder()
                while (true) {
                    delay(500)
                    val t = transformer ?: continue
                    if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                        _current.value = _current.value?.copy(progress = holder.progress / 100f)
                    }
                }
            }
            try {
                suspendCancellableCoroutine { continuation ->
                    val created = Transformer.Builder(context)
                        .addListener(object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                if (continuation.isActive) continuation.resume(true)
                            }

                            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                                DebugLogger.w(TAG, "Join failed (transmux=$transmux): ${exportException.errorCodeName}")
                                if (continuation.isActive) continuation.resume(false)
                            }
                        })
                        .build()
                    transformer = created
                    continuation.invokeOnCancellation { Handler(Looper.getMainLooper()).post { created.cancel() } }
                    created.start(composition, output.absolutePath)
                }
            } finally {
                poller.cancel()
            }
        }
}

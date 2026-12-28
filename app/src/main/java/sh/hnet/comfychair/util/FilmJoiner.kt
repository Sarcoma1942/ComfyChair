package sh.hnet.comfychair.util

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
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

    /**
     * Join [clips] of film [filmId] and save the result to the gallery; tells the user how it went. The joined file is
     * kept at [output] to watch. A clip in [ends] is joined only up to there (ms). [touches] adds a title, credits, fades
     * and music. Ignored while another join runs.
     */
    fun start(context: Context, filmId: String, clips: List<File>, output: File, ends: Map<File, Long> = emptyMap(), touches: FilmFinisher? = null, onDone: (Boolean) -> Unit = {}) {
        if (_current.value != null || clips.isEmpty()) return
        val app = context.applicationContext
        _current.value = Progress(filmId, -1f)
        scope.launch {
            val finisher = touches?.takeIf { !it.isPlain }
            val voices = try {
                finisher?.voices(app).orEmpty()
            } catch (e: Narrator.NoVoice) {
                // Not without the narrator: it would look finished
                _current.value = null
                Toast.makeText(app, e.text, Toast.LENGTH_LONG).show()
                onDone(false)
                return@launch
            }
            // As they are first; if their formats don't match, re-encoded
            // A cut can only be made on the exact frame by re-encoding
            val alike = finisher == null && ends.isEmpty() && withContext(Dispatchers.IO) { clips.map(::tracks).distinct().size == 1 }
            val ok = (alike && join(app, clips, output, transmux = true)) || join(app, clips, output, transmux = false, ends, finisher, voices)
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

    /** [clip] up to [endMs] as a file of its own at [output], to watch. */
    suspend fun cut(context: Context, clip: File, endMs: Long, output: File): Boolean =
        join(context.applicationContext, listOf(clip), output, transmux = false, mapOf(clip to endMs))

    /** Bits per second for the re-encoded film, plenty for its size so that nothing is seen of it. */
    private fun bitrate(clips: List<File>): Int = clips.maxOf { clip ->
        tracks(clip)?.maxOfOrNull { track -> ((track[1] as? Int) ?: 0).toLong() * ((track[2] as? Int) ?: 0) } ?: 0L
    }.let { pixels -> (pixels * 12).coerceIn(8_000_000L, 50_000_000L).toInt() }

    /**
     * What has to be the same for clips to be joined as they are: each track's kind, size and decoder settings. A file
     * has one set of these, so a clip with others (another encoder's, as a phone's own video) would come out garbled.
     */
    private fun tracks(clip: File): List<List<Any?>>? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(clip.path)
            (0 until extractor.trackCount).map { track ->
                val format = extractor.getTrackFormat(track)
                fun number(key: String) = if (format.containsKey(key)) runCatching { format.getInteger(key) }.getOrNull() else null
                fun settings(key: String) = format.getByteBuffer(key)?.duplicate()?.let { data -> List(data.remaining()) { data.get() } }
                listOf(
                    format.getString(MediaFormat.KEY_MIME), number(MediaFormat.KEY_WIDTH), number(MediaFormat.KEY_HEIGHT), number(MediaFormat.KEY_ROTATION),
                    number(MediaFormat.KEY_SAMPLE_RATE), number(MediaFormat.KEY_CHANNEL_COUNT), settings("csd-0"), settings("csd-1")
                )
            }.sortedBy { it.first().toString() }
        } catch (_: Exception) {
            null
        } finally {
            extractor.release()
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun join(context: Context, clips: List<File>, output: File, transmux: Boolean, ends: Map<File, Long> = emptyMap(), finisher: FilmFinisher? = null, voices: Map<Int, File> = emptyMap()): Boolean =
        withContext(Dispatchers.Main) {
            output.delete()
            val items = clips.map { clip ->
                val item = MediaItem.Builder().setUri(Uri.fromFile(clip))
                ends[clip]?.let { item.setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(it).build()) }
                EditedMediaItem.Builder(item.build()).build()
            }
            val bitrate = if (transmux) 0 else withContext(Dispatchers.IO) { bitrate(clips) }
            val parts = try {
                finisher?.let { withContext(Dispatchers.IO) { it.parts(context, clips, ends, voices) } }
            } catch (e: Exception) {
                DebugLogger.w(TAG, "Finishing touches not made: ${e.javaClass.simpleName}")
                return@withContext false
            }
            val sequence = if (transmux) {
                EditedMediaItemSequence.Builder(items).build()
            } else {
                parts?.film ?: EditedMediaItemSequence.withAudioAndVideoFrom(items)
            }
            val composition = Composition.Builder(listOf(sequence) + parts?.sounds.orEmpty())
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
                        .apply {
                            if (!transmux) setEncoderFactory(
                                DefaultEncoderFactory.Builder(context)
                                    .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build())
                                    .build()
                            )
                        }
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
                parts?.cards?.forEach { it.delete() }
            }
        }
}

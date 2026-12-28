package sh.hnet.comfychair.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.GainProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.RgbMatrix
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import sh.hnet.comfychair.model.Finish

/**
 * A film's finishing touches for [FilmJoiner]: the title and the credits as pictures before and after its clips, the
 * fades, and the music under it all.
 *
 * @param music The music's file, if there is any
 * @param straightOn The clips, by their place, that go straight on from the one before and aren't faded apart
 */
class FilmFinisher(private val finish: Finish, private val music: File?, private val straightOn: Set<Int>) {
    val isPlain: Boolean get() = finish.copy(music = finish.music.takeIf { music != null }).isPlain

    private class Look(val width: Int, val height: Int, val rate: Int)

    /** How long a file's pictures go on, and all of it */
    private class Length(val picturesMs: Long, val wholeMs: Long)

    /** The film's parts one after another, the music beside them, and the pictures made for it, to be deleted after. */
    class Parts(val film: EditedMediaItemSequence, val music: EditedMediaItemSequence?, val cards: List<File>)

    /** Reads the clips and draws the cards: not for the main thread. */
    @OptIn(UnstableApi::class)
    fun parts(context: Context, clips: List<File>, ends: Map<File, Long>): Parts {
        val look = look(clips.first())
        val folder = File(context.cacheDir, "film_cards").apply { mkdirs() }
        val cards = mutableListOf<File>()
        var filmMs = 0L
        fun card(text: String, title: Boolean, lengthMs: Long): EditedMediaItem {
            val file = File(folder, "${UUID.randomUUID()}.png").also { cards += it }
            val bitmap = draw(text, title, look.width, look.height)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            filmMs += lengthMs
            return EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.fromFile(file)).setImageDurationMs(lengthMs).build())
                .setFrameRate(look.rate)
                .setEffects(Effects(emptyList(), listOf(Fade(lengthMs, Finish.CARD_FADE_MS, Finish.CARD_FADE_MS))))
                .build()
        }

        val items = mutableListOf<EditedMediaItem>()
        if (finish.title.isNotBlank()) items += card(finish.title.trim(), title = true, Finish.TITLE_MS)
        clips.forEachIndexed { i, clip ->
            val end = ends[clip]
            val length = length(clip).let { if (end == null) it else Length(min(it.picturesMs, end), min(it.wholeMs, end)) }
            filmMs += length.wholeMs
            val fade = if (finish.fades) Finish.fadeMs(length.picturesMs) else 0
            val fadeIn = if (i in straightOn) 0 else fade
            val fadeOut = if (i + 1 in straightOn) 0 else fade
            val item = MediaItem.Builder().setUri(Uri.fromFile(clip))
            if (end != null) item.setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(end).build())
            val sound = mutableListOf<AudioProcessor>()
            if (fade > 0 || finish.clipsLoud < 1f) sound += loudness { ms -> finish.clipsLoud * Finish.level(ms, length.picturesMs, fadeIn, fadeOut) }
            items += EditedMediaItem.Builder(item.build())
                .setEffects(Effects(sound, if (fadeIn + fadeOut > 0) listOf(Fade(length.picturesMs, fadeIn, fadeOut)) else emptyList()))
                .build()
        }
        for (page in finish.pages) items += card(page, title = false, Finish.pageMs(page))

        val under = music?.let { file ->
            // A little shorter than the film, so it doesn't go on after the last picture
            Finish.stretches(length(file).wholeMs, filmMs - 100).map { stretch ->
                EditedMediaItem.Builder(
                    MediaItem.Builder().setUri(Uri.fromFile(file))
                        .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(stretch.lengthMs).build()).build()
                ).setRemoveVideo(true)
                    .setEffects(Effects(listOf(loudness { ms -> finish.musicLoud * Finish.musicLevel(stretch.startMs + ms, filmMs) }), emptyList()))
                    .build()
            }
        }?.takeIf { it.isNotEmpty() }
        return Parts(EditedMediaItemSequence.withAudioAndVideoFrom(items), under?.let { EditedMediaItemSequence.withAudioFrom(it) }, cards)
    }

    /** Darkens the pictures of one part of the film at its start and its end. */
    @OptIn(UnstableApi::class)
    private class Fade(private val lengthMs: Long, private val inMs: Long, private val outMs: Long) : RgbMatrix {
        // The times may be counted from the film's beginning, so the part's first picture tells where it starts
        private var startUs = -1L

        override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray {
            if (startUs < 0) startUs = presentationTimeUs
            val light = Finish.level((presentationTimeUs - startUs) / 1000f, lengthMs, inMs, outMs)
            return FloatArray(16).also {
                it[0] = light
                it[5] = light
                it[10] = light
                it[15] = 1f
            }
        }
    }

    companion object {
        private const val WHITE = 0xFFF2F2F2.toInt()

        /** Whether the file has sound this device can put in a film. */
        fun isMusic(file: File): Boolean = length(file).let { it.wholeMs >= 1000 } && formats(file).any { it.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") && channels(it) <= 2 }

        private fun channels(format: MediaFormat) = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2

        private fun formats(file: File): List<MediaFormat> {
            val extractor = MediaExtractor()
            return try {
                extractor.setDataSource(file.path)
                (0 until extractor.trackCount).map(extractor::getTrackFormat)
            } catch (_: Exception) {
                emptyList()
            } finally {
                extractor.release()
            }
        }

        private fun MediaFormat.number(key: String): Int? = if (containsKey(key)) runCatching { getInteger(key) }.getOrNull() else null

        private fun length(file: File): Length {
            val tracks = formats(file).filter { it.containsKey(MediaFormat.KEY_DURATION) }.map { it.getString(MediaFormat.KEY_MIME).orEmpty() to it.getLong(MediaFormat.KEY_DURATION) / 1000 }
            val whole = tracks.maxOfOrNull { it.second } ?: 0L
            return Length(tracks.firstOrNull { it.first.startsWith("video/") }?.second ?: whole, whole)
        }

        private fun look(clip: File): Look {
            val video = formats(clip).firstOrNull { it.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/") }
            val width = video?.number(MediaFormat.KEY_WIDTH) ?: 1280
            val height = video?.number(MediaFormat.KEY_HEIGHT) ?: 720
            val turned = (video?.number(MediaFormat.KEY_ROTATION) ?: 0) % 180 != 0
            return Look(if (turned) height else width, if (turned) width else height, (video?.number(MediaFormat.KEY_FRAME_RATE) ?: 24).coerceIn(10, 60))
        }

        @OptIn(UnstableApi::class)
        private fun loudness(level: (Float) -> Float): AudioProcessor = GainProcessor(object : GainProcessor.GainProvider {
            // Full loudness would have to come with how long it lasts
            override fun getGainFactorAtSamplePosition(samplePosition: Long, sampleRate: Int): Float =
                level(samplePosition * 1000f / sampleRate).coerceIn(0f, 0.9999f)

            override fun isUnityUntil(samplePosition: Long, sampleRate: Int): Long = androidx.media3.common.C.TIME_UNSET
        })

        /** [text] in the middle of a black picture, as big as fits. A [title]'s first line is bigger than the rest. */
        private fun draw(text: String, title: Boolean, width: Int, height: Int): Bitmap {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.BLACK)
            val room = (width * 0.84f).roundToInt()
            fun layout(words: String, size: Float, face: Typeface): StaticLayout {
                val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
                    color = WHITE
                    textSize = size
                    typeface = face
                }
                return StaticLayout.Builder.obtain(words, 0, words.length, paint, room).setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setLineSpacing(0f, 1.2f).setIncludePad(false).build()
            }
            val big = if (title) text.lines().first().trim() else ""
            val small = if (title) text.lines().drop(1).joinToString("\n") { it.trim() }.trim() else text
            var size = min(width, height) * 0.13f
            var parts: List<StaticLayout>
            while (true) {
                parts = listOfNotNull(
                    big.ifEmpty { null }?.let { layout(it, size, Typeface.create(Typeface.SERIF, Typeface.BOLD)) },
                    small.ifEmpty { null }?.let { layout(it, size * if (title) 0.5f else 0.62f, Typeface.SANS_SERIF) }
                )
                // No word is broken in two if it can be helped
                val broken = parts.any { part -> (0 until part.lineCount - 1).any { line -> part.getLineEnd(line).let { it > 0 && !part.text[it - 1].isWhitespace() && it < part.text.length && part.text[it - 1].isLetter() && part.text[it].isLetter() && part.text[it].code < 0x2E80 } } }
                if ((parts.sumOf { it.height } + size * 0.4f <= height * 0.84f && !broken) || size < 12f) break
                size *= 0.92f
            }
            val gap = if (parts.size > 1) size * 0.4f else 0f
            var y = max(0f, (height - parts.sumOf { it.height } - gap) / 2)
            for (part in parts) {
                canvas.save()
                canvas.translate((width - room) / 2f, y)
                part.draw(canvas)
                canvas.restore()
                y += part.height + gap
            }
            return bitmap
        }
    }
}

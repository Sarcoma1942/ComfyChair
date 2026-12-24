package sh.hnet.comfychair.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Movie
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * An animated GIF turned into an MP4 clip on the device, so it can be used where a video is wanted: ComfyUI's
 * LoadVideo only lists and takes video files. The GIF is played at [FPS] and its frames encoded as H.264, no sound.
 */
object GifVideo {
    private const val FPS = 24
    private const val MAX_EDGE = 1280
    private const val MIN_SHORT_EDGE = 360
    private const val MAX_MS = 15_000
    private const val STILL_MS = 1_000
    private const val TIMEOUT_US = 10_000L

    fun isGif(mimeType: String?, name: String): Boolean =
        mimeType.equals("image/gif", ignoreCase = true) || name.endsWith(".gif", ignoreCase = true)

    /** Writes [gif] to [out] as an MP4; false (and no file) if it can't be read or encoded. */
    @Suppress("DEPRECATION")
    fun convert(gif: File, out: File): Boolean {
        val bytes = gif.readBytes()
        val movie = Movie.decodeByteArray(bytes, 0, bytes.size) ?: return false
        val srcW = movie.width()
        val srcH = movie.height()
        if (srcW <= 0 || srcH <= 0) return false
        // Not larger than the model needs, not so small an encoder refuses it; sizes in 16s, which every encoder takes
        var scale = min(1f, MAX_EDGE.toFloat() / max(srcW, srcH))
        if (min(srcW, srcH) * scale < MIN_SHORT_EDGE) scale = min(MIN_SHORT_EDGE.toFloat() / min(srcW, srcH), MAX_EDGE.toFloat() / max(srcW, srcH))
        val w = max(16, (srcW * scale / 16f).roundToInt() * 16)
        val h = max(16, (srcH * scale / 16f).roundToInt() * 16)
        val durationMs = movie.duration().takeIf { it > 0 }?.coerceAtMost(MAX_MS) ?: STILL_MS
        val frames = max(1, ceil(durationMs * FPS / 1000.0).toInt())

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, (w * h * 6).coerceAtLeast(1_000_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        var muxer: MediaMuxer? = null
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        var ok = false
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val mux = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mux
            val canvas = Canvas(bitmap)
            val pixels = IntArray(w * h)
            val info = MediaCodec.BufferInfo()
            var track = -1
            var frame = 0
            var inputDone = false
            while (true) {
                if (!inputDone) {
                    val index = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (index >= 0) {
                        if (frame >= frames) {
                            codec.queueInputBuffer(index, 0, 0, frame * 1_000_000L / FPS, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            movie.setTime((frame * 1000L / FPS).toInt().coerceAtMost(durationMs))
                            canvas.drawColor(Color.BLACK)
                            canvas.save()
                            canvas.scale(w.toFloat() / srcW, h.toFloat() / srcH)
                            movie.draw(canvas, 0f, 0f)
                            canvas.restore()
                            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                            val image = codec.getInputImage(index) ?: return false
                            fillYuv(image, pixels, w, h)
                            codec.queueInputBuffer(index, 0, w * h * 3 / 2, frame * 1_000_000L / FPS, 0)
                            frame++
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = mux.addTrack(codec.outputFormat)
                        mux.start()
                    }
                    outIndex >= 0 -> {
                        val buffer = codec.getOutputBuffer(outIndex)
                        if (buffer != null && track >= 0 && info.size > 0 &&
                            info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0
                        ) {
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            mux.writeSampleData(track, buffer, info)
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
            }
            ok = track >= 0
        } catch (e: Exception) {
            DebugLogger.w("GifVideo", "Not converted: ${e.javaClass.simpleName}")
        } finally {
            runCatching { codec.stop() }
            codec.release()
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            bitmap.recycle()
            if (!ok) out.delete()
        }
        return ok
    }

    /** ARGB pixels into the encoder's YUV 4:2:0 planes, whatever their strides (BT.601, limited range). */
    private fun fillYuv(image: android.media.Image, argb: IntArray, w: Int, h: Int) {
        val (yPlane, uPlane, vPlane) = image.planes
        val yBuf = yPlane.buffer
        val yRow = yPlane.rowStride
        val yPix = yPlane.pixelStride
        for (row in 0 until h) {
            val base = row * w
            val outBase = row * yRow
            for (col in 0 until w) {
                val c = argb[base + col]
                val r = (c shr 16) and 0xff
                val g = (c shr 8) and 0xff
                val b = c and 0xff
                yBuf.put(outBase + col * yPix, (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).toByte())
            }
        }
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer
        for (row in 0 until h / 2) {
            for (col in 0 until w / 2) {
                val c = argb[(row * 2) * w + col * 2]
                val r = (c shr 16) and 0xff
                val g = (c shr 8) and 0xff
                val b = c and 0xff
                uBuf.put(row * uPlane.rowStride + col * uPlane.pixelStride, (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).toByte())
                vBuf.put(row * vPlane.rowStride + col * vPlane.pixelStride, (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).toByte())
            }
        }
    }
}

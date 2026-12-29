package sh.hnet.comfychair.util

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLES30
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import kotlin.math.roundToInt
import kotlin.math.sqrt
import sh.hnet.comfychair.R

/**
 * How the player makes videos sharper ([SharpVideo]).
 *
 * @param amount How strongly it sharpens, see [SharpVideo.strength]
 * @param cleanUp Blocky and noisy videos are smoothed as well: the same network, taught on such pictures
 * @param colour Richer colours and more contrast, 0 for as they are
 * @param grain Film grain on top, 0 for none
 */
data class SharpLook(
    val amount: Int = SharpVideo.DEFAULT_AMOUNT,
    val cleanUp: Boolean = false,
    val colour: Int = 0,
    val grain: Int = 0
)

/**
 * Makes videos sharper while they play, on the phone's graphics chip: a small network doubles the picture, then AMD's
 * RCAS sharpens it. Quick, so it sharpens what's there; it doesn't think up new detail as the server's upscaler does.
 *
 * The network is built as Anime4K's Upscale CNN x2 (its VL size, and M where that's too much) and was taught further on
 * photos, mostly of people: those are what's in most videos, not drawings.
 */
object SharpVideo {
    enum class Mode { OFF, ON, COMPARE }

    /** Read for every frame, so a change shows at once. COMPARE: as it was left of [split], sharper right of it. */
    @Volatile
    var mode = Mode.OFF

    @Volatile
    var look = SharpLook()

    /** Where the two halves meet, from the left (0) to the right (1). */
    @Volatile
    var split = 0.5f

    /** What there is to choose from, shown as +1 to +10: the network with RCAS as it is, up to very strong. */
    val AMOUNTS = 1..10
    const val DEFAULT_AMOUNT = 3

    /** Colour and grain: none, up to a lot. */
    val EXTRAS = 0..10

    /** How much is added on top of RCAS, which stops by itself where it would overdo it: nothing at +1. */
    fun strength(amount: Int): Float = (amount.coerceIn(AMOUNTS) - 1) * 0.4f

    /** Above this many pixels (a bit over 1080p) there's nothing left to double on a phone: only sharpened. */
    const val MAX_PIXELS_TO_DOUBLE = 2_100_000L

    /** What the large network takes on: a bit over 720p. */
    const val MAX_PIXELS_FOR_LARGE = 1_200_000L

    fun doubles(width: Int, height: Int): Boolean = width.toLong() * height <= MAX_PIXELS_TO_DOUBLE

    enum class Net(val plain: Int, val clean: Int) {
        LARGE(R.raw.sharp_net_large, R.raw.sharp_net_large_clean),
        SMALL(R.raw.sharp_net_small, R.raw.sharp_net_small_clean)
    }

    /**
     * How the phone keeps up. Each network is used up to a number of pixels, which goes down when it turns out to be
     * too slow, for as long as the app runs.
     */
    class Pace {
        /** What the last pictures took, in ms; null until it's known. */
        @Volatile
        var ms: Float? = null
            private set

        /** Whether it had to make do with less. */
        @Volatile
        var eased = false
            private set
        private var largeUpTo = MAX_PIXELS_FOR_LARGE
        private var smallUpTo = MAX_PIXELS_TO_DOUBLE
        private var slowInARow = 0

        /** The network for a video of this size; null for only sharpening it. */
        fun net(width: Int, height: Int): Net? {
            val pixels = width.toLong() * height
            return when {
                pixels <= largeUpTo -> Net.LARGE
                pixels <= smallUpTo -> Net.SMALL
                else -> null
            }
        }

        /** A picture of this size took [tookMs], and there's [everyMs] from one to the next. True when it eases off. */
        fun measured(width: Int, height: Int, tookMs: Float, everyMs: Float): Boolean {
            ms = ms?.let { it * 0.7f + tookMs * 0.3f } ?: tookMs
            val room = minOf(everyMs * MOST_OF_THE_TIME, MOST_MS)
            // The odd slow one is something else's doing
            slowInARow = if (tookMs > room) slowInARow + 1 else 0
            if (slowInARow < SLOW_BEFORE_EASING) return false
            slowInARow = 0
            val less = width.toLong() * height - 1
            when (net(width, height)) {
                Net.LARGE -> largeUpTo = less
                Net.SMALL -> smallUpTo = less
                null -> return false
            }
            ms = null
            eased = true
            return true
        }

        private companion object {
            const val MOST_OF_THE_TIME = 0.6f
            const val MOST_MS = 22f
            const val SLOW_BEFORE_EASING = 4
        }
    }

    val pace = Pace()

    /**
     * The size to draw a video at: as large as the screen shows it, so nothing blurs it afterwards and the half that's
     * left as it was looks just as it does without sharpening.
     */
    fun drawnAt(width: Int, height: Int, screenWidth: Int, screenHeight: Int): Pair<Int, Int> {
        if (!doubles(width, height)) return width to height
        val scale = minOf(screenWidth.toFloat() / width, screenHeight.toFloat() / height).coerceIn(1f, 3f)
        return (width * scale).roundToInt() to (height * scale).roundToInt()
    }

    /** The size of a sharpened copy: twice as large, up to about 1440p, which every phone can make and play. */
    fun savedAt(width: Int, height: Int): Pair<Int, Int> {
        val scale = sqrt(MAX_PIXELS_SAVED / (width.toDouble() * height)).coerceIn(1.0, 2.0)
        // Video encoders want even numbers
        fun even(side: Int) = (side * scale / 2).roundToInt() * 2
        return even(width) to even(height)
    }

    private const val MAX_PIXELS_SAVED = 2560.0 * 1440

    /** One layer of the network: what it reads and how many textures of four values each it fills at once. */
    class Layer(val source: String, val inputs: Int, val outputs: Int)

    /** The network's layers as fragment shaders, in the order they run; the last one reads what all the others made. */
    fun layers(weights: String): List<Layer> {
        val layers = mutableListOf<MutableList<String>>()
        weights.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
            if (line.startsWith("layer ")) layers.add(mutableListOf()) else layers.last().add(line)
        }
        return layers.map(::layer)
    }

    private fun layer(lines: List<String>): Layer {
        // What's done with each value read, so that it's read only once
        val uses = LinkedHashMap<String, MutableList<String>>()
        val biases = mutableListOf<String>()
        var inputs = 0
        for (line in lines) {
            val parts = line.split(' ')
            when (parts[0]) {
                "out" -> biases.add("")
                "bias" -> biases[biases.lastIndex] = "vec4(${parts.drop(1).joinToString { glFloat(it) }})"
                else -> {
                    val input = parts[0].drop(1).toInt()
                    inputs = maxOf(inputs, input + 1)
                    val value = when (parts[0][0]) {
                        'p' -> "max(v, 0.0)"
                        'n' -> "max(-v, 0.0)"
                        else -> "v"
                    }
                    uses.getOrPut("texelFetch(t$input, at(p, ${parts[1]}, ${parts[2]}), 0)") { mutableListOf() }
                        .add("s${biases.lastIndex} += mat4(${parts.drop(3).joinToString { glFloat(it) }}) * $value;")
                }
            }
        }
        val source = buildString {
            append("#version 300 es\nprecision mediump float;\nprecision highp int;\n")
            repeat(inputs) { append("uniform mediump sampler2D t$it;\n") }
            biases.indices.forEach { append("layout(location = $it) out vec4 color$it;\n") }
            append("ivec2 last;\n")
            // The picture's top is the texture's highest row, while the weights count rows downwards
            append("ivec2 at(ivec2 p, int x, int y) { return clamp(p + ivec2(x, -y), ivec2(0), last); }\n")
            append("void main() {\n  ivec2 p = ivec2(gl_FragCoord.xy);\n  last = textureSize(t0, 0) - 1;\n  vec4 v;\n")
            biases.forEachIndexed { i, bias -> append("  vec4 s$i = $bias;\n") }
            for ((texel, sums) in uses) {
                append("  v = $texel;\n")
                sums.forEach { append("  $it\n") }
            }
            biases.indices.forEach { append("  color$it = s$it;\n") }
            append("}\n")
        }
        return Layer(source, inputs, biases.size)
    }

    // GLSL wants a point or an exponent in every float
    private fun glFloat(value: String) = if (value.any { it == '.' || it == 'e' }) value else "$value.0"
}

/**
 * [SharpVideo] for the player, or for a copy of a video.
 *
 * @param saved How a copy is to look: all of it, however long it takes. Without, it's as [SharpVideo] says at the time
 */
@OptIn(UnstableApi::class)
class SharpEffect(private val saved: SharpLook? = null) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = SharpProgram(context, useHdr, saved)
}

@OptIn(UnstableApi::class)
private class SharpProgram(context: Context, private val hdr: Boolean, private val saved: SharpLook?) : BaseGlShaderProgram(hdr, 1) {
    private val resources = context.resources
    private val screen = resources.displayMetrics
    private val join: Int
    private val finish: Int
    // Whether this graphics chip can draw into the networks' textures; without, the picture is only sharpened
    private var netWorks: Boolean
    // The networks' layers by their weights, made when they're first wanted
    private val nets = HashMap<Int, List<Ready>>()
    private var width = 0
    private var height = 0
    // The network the textures are for
    private var roomFor: SharpVideo.Net? = null
    private val made = mutableListOf<List<Int>>()
    private var doubled = 0
    private val textures = mutableListOf<Int>()
    private val framebuffers = mutableListOf<Int>()
    private val pace = if (saved == null) SharpVideo.pace else SharpVideo.Pace()
    private var frames = 0
    private var shownAtUs = 0L
    private var everyMs = 40f

    private class Ready(val program: Int, val outputs: Int)

    init {
        val extensions = GLES20.glGetString(GLES20.GL_EXTENSIONS).orEmpty()
        netWorks = !hdr && ("GL_EXT_color_buffer_float" in extensions || "GL_EXT_color_buffer_half_float" in extensions)
        join = program(JOIN)
        finish = program(FINISH)
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        freeTextures()
        width = inputWidth
        height = inputHeight
        frames = 0
        val (outWidth, outHeight) = if (saved != null) SharpVideo.savedAt(width, height)
            else SharpVideo.drawnAt(width, height, screen.widthPixels, screen.heightPixels)
        return Size(outWidth, outHeight)
    }

    /** The layers of the network for this video, with their textures; null for only sharpening. */
    private fun ready(cleanUp: Boolean): List<Ready>? {
        val net = (if (netWorks) pace.net(width, height) else null) ?: return null
        try {
            val weights = if (cleanUp) net.clean else net.plain
            val layers = nets.getOrPut(weights) {
                SharpVideo.layers(resources.openRawResource(weights).bufferedReader().use { it.readText() }).map { Ready(program(it.source), it.outputs) }
            }
            if (roomFor != net) {
                freeTextures()
                layers.forEach { made.add(target(width, height, GLES30.GL_RGBA16F, GLES30.GL_HALF_FLOAT, GLES20.GL_NEAREST, it.outputs)) }
                doubled = target(width * 2, height * 2, GLES30.GL_RGBA8, GLES20.GL_UNSIGNED_BYTE, GLES20.GL_LINEAR, 1).single()
                check("setting up")
                roomFor = net
                frames = 0
            }
            return layers
        } catch (e: VideoFrameProcessingException) {
            // Better only sharpened than no video
            DebugLogger.w("SharpVideo", "The network doesn't run on this graphics chip: ${width}x$height")
            freeTextures()
            while (GLES20.glGetError() != GLES20.GL_NO_ERROR) Unit
            netWorks = false
            return null
        }
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val mode = if (hdr) SharpVideo.Mode.OFF else if (saved != null) SharpVideo.Mode.ON else SharpVideo.mode
        val look = saved ?: SharpVideo.look
        val framebuffer = IntArray(1)
        val viewport = IntArray(4)
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, framebuffer, 0)
        GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, viewport, 0)
        var sharper = inputTexId
        val net = if (mode != SharpVideo.Mode.OFF) ready(look.cleanUp) else null
        // How long a picture takes, now and then: the chip works on its own, so it has to be waited for
        val apart = (presentationTimeUs - shownAtUs) / 1000f
        if (apart in 5f..100f) everyMs = apart
        shownAtUs = presentationTimeUs
        val measuring = saved == null && mode != SharpVideo.Mode.OFF && ++frames > FRAMES_TO_WARM_UP && frames % FRAMES_BETWEEN == 0
        if (measuring) GLES20.glFinish()
        val startNs = System.nanoTime()
        if (net != null) {
            net.forEachIndexed { i, layer ->
                val inputs = when (i) {
                    0 -> listOf(inputTexId)
                    net.lastIndex -> made.subList(0, i).flatten()
                    else -> made[i - 1]
                }
                draw(layer.program, framebuffers[i], width, height, inputs)
            }
            draw(join, framebuffers.last(), width * 2, height * 2, listOf(inputTexId) + made.last())
            sharper = doubled
        }
        GLES20.glUseProgram(finish)
        fun uniform(name: String, value: Float) = GLES20.glUniform1f(GLES20.glGetUniformLocation(finish, name), value)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(finish, "mode"), mode.ordinal)
        uniform("split", SharpVideo.split)
        uniform("strength", SharpVideo.strength(look.amount))
        uniform("colour", look.colour / 10f)
        uniform("grain", look.grain / 10f)
        // Other grain for every picture, the same for the same one
        uniform("seed", (presentationTimeUs / 1000 % 1009).toFloat())
        draw(finish, framebuffer[0], viewport[2], viewport[3], listOf(inputTexId, sharper), viewport[0], viewport[1])
        check("drawing")
        if (measuring) {
            GLES20.glFinish()
            if (pace.measured(width, height, (System.nanoTime() - startNs) / 1e6f, everyMs)) {
                DebugLogger.i("SharpVideo", "Too slow for ${width}x$height, easing off")
            }
        }
    }

    override fun release() {
        super.release()
        freeTextures()
        (nets.values.flatten().map { it.program } + join + finish).forEach { GLES20.glDeleteProgram(it) }
    }

    /** Draws over the whole [framebuffer] with [program], which reads [inputs] as t0, t1... */
    private fun draw(program: Int, framebuffer: Int, w: Int, h: Int, inputs: List<Int>, x: Int = 0, y: Int = 0) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer)
        GLES20.glViewport(x, y, w, h)
        GLES20.glUseProgram(program)
        inputs.forEachIndexed { i, texture ->
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + i)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
            GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "t$i"), i)
        }
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 3)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
    }

    /** A framebuffer with [count] textures drawn into at once. */
    private fun target(w: Int, h: Int, format: Int, type: Int, filter: Int, count: Int): List<Int> {
        val id = IntArray(1)
        GLES20.glGenFramebuffers(1, id, 0)
        framebuffers.add(id[0])
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, id[0])
        val new = List(count) { i ->
            GLES20.glGenTextures(1, id, 0)
            textures.add(id[0])
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id[0])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, filter)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, filter)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, format, w, h, 0, GLES20.GL_RGBA, type, null)
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0 + i, GLES20.GL_TEXTURE_2D, id[0], 0)
            id[0]
        }
        GLES30.glDrawBuffers(count, IntArray(count) { GLES20.GL_COLOR_ATTACHMENT0 + it }, 0)
        if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) {
            throw VideoFrameProcessingException("Can't draw into a texture of format $format")
        }
        return new
    }

    private fun freeTextures() {
        roomFor = null
        made.clear()
        if (framebuffers.isEmpty()) return
        GLES20.glDeleteTextures(textures.size, textures.toIntArray(), 0)
        GLES20.glDeleteFramebuffers(framebuffers.size, framebuffers.toIntArray(), 0)
        textures.clear()
        framebuffers.clear()
    }

    private fun check(what: String) {
        val error = GLES20.glGetError()
        if (error != GLES20.GL_NO_ERROR) throw VideoFrameProcessingException("Sharpening failed $what: $error")
    }

    private fun program(fragment: String): Int {
        val program = GLES20.glCreateProgram()
        for ((type, source) in listOf(GLES20.GL_VERTEX_SHADER to WHOLE, GLES20.GL_FRAGMENT_SHADER to fragment)) {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
            GLES20.glAttachShader(program, shader)
            // Goes with the program
            GLES20.glDeleteShader(shader)
        }
        GLES20.glLinkProgram(program)
        val linked = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linked, 0)
        if (linked[0] == 0) throw VideoFrameProcessingException("Shader: ${GLES20.glGetProgramInfoLog(program)}")
        return program
    }

    private companion object {
        // The chip only gets going, and what's needed is still being made
        const val FRAMES_TO_WARM_UP = 24
        const val FRAMES_BETWEEN = 12

        /** One triangle over the whole picture. */
        const val WHOLE = """#version 300 es
out highp vec2 uv;
void main() {
  uv = vec2(float((gl_VertexID & 1) * 2), float((gl_VertexID >> 1) * 2));
  gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
}
"""

        /** The enlarged picture (t0) and what the network adds to its red, green and blue: four values for each pixel's four new ones. */
        const val JOIN = """#version 300 es
precision mediump float;
precision highp int;
in highp vec2 uv;
uniform mediump sampler2D t0;
uniform mediump sampler2D t1;
uniform mediump sampler2D t2;
uniform mediump sampler2D t3;
out vec4 color;
void main() {
  ivec2 p = ivec2(gl_FragCoord.xy);
  int part = (1 - p.y % 2) * 2 + p.x % 2;
  p /= 2;
  vec4 red = texelFetch(t1, p, 0);
  vec4 green = texelFetch(t2, p, 0);
  vec4 blue = texelFetch(t3, p, 0);
  vec3 more = vec3(red[part], green[part], blue[part]);
  color = vec4(clamp(texture(t0, uv).rgb + more, 0.0, 1.0), 1.0);
}
"""

        /**
         * RCAS, from AMD FidelityFX Super Resolution 1.0: MIT License, Copyright (c) 2021 Advanced Micro Devices, Inc.
         * t0 is the picture as it was, t1 the enlarged one. On top of it, by [strength], how the brightness differs from
         * a little further around: that's what shows on a small, dense screen. It levels off, so edges get no bright rims.
         * Then the colours: dull ones gain the most and skin little, or faces turn orange. Last the grain, strongest where
         * it's neither dark nor bright, as on film.
         */
        const val FINISH = """#version 300 es
precision highp float;
in vec2 uv;
uniform mediump sampler2D t0;
uniform mediump sampler2D t1;
uniform int mode;
uniform float split;
uniform float strength;
uniform float colour;
uniform float grain;
uniform float seed;
out vec4 color;
const vec3 LIGHT = vec3(0.299, 0.587, 0.114);
float dice(vec2 p) {
  vec3 q = fract(vec3(p.xyx) * 0.1031);
  q += dot(q, q.yzx + 33.33);
  return fract((q.x + q.y) * q.z);
}
float speck(vec2 p) {
  vec2 i = floor(p);
  vec2 f = p - i;
  return mix(mix(dice(i), dice(i + vec2(1.0, 0.0)), f.x), mix(dice(i + vec2(0.0, 1.0)), dice(i + 1.0), f.x), f.y) - 0.5;
}
vec3 around(vec2 p, vec2 d) { return texture(t1, p + d).rgb + texture(t1, p - d).rgb; }
void main() {
  if (mode == 0 || (mode == 2 && uv.x < split)) {
    color = vec4(texture(t0, uv).rgb, 1.0);
  } else {
    vec2 px = 1.0 / vec2(textureSize(t1, 0));
    vec3 b = texture(t1, uv + vec2(0.0, -px.y)).rgb;
    vec3 d = texture(t1, uv + vec2(-px.x, 0.0)).rgb;
    vec3 e = texture(t1, uv).rgb;
    vec3 f = texture(t1, uv + vec2(px.x, 0.0)).rgb;
    vec3 h = texture(t1, uv + vec2(0.0, px.y)).rgb;
    vec3 low = min(min(b, d), min(f, h));
    vec3 high = max(max(b, d), max(f, h));
    vec3 hitLow = min(low, e) / (4.0 * high + 1e-5);
    vec3 hitHigh = (1.0 - max(high, e)) / (4.0 * low - 4.0 - 1e-5);
    vec3 lobes = max(-hitLow, hitHigh);
    float lobe = clamp(max(lobes.r, max(lobes.g, lobes.b)), -0.1875, 0.0) * 0.87;
    vec3 sharp = (lobe * (b + d + f + h) + e) / (4.0 * lobe + 1.0);
    if (strength > 0.0) {
      vec3 near = b + d + e + f + h + around(uv, vec2(3.0, 0.0) * px) + around(uv, vec2(0.0, 3.0) * px) +
        around(uv, vec2(2.0, 2.0) * px) + around(uv, vec2(2.0, -2.0) * px);
      float more = dot(e - near / 13.0, LIGHT) * strength * 0.6;
      float most = 0.02 + 0.05 * strength;
      sharp += most * tanh(more / most);
    }
    sharp = clamp(sharp, 0.0, 1.0);
    if (colour > 0.0) {
      float light = dot(sharp, LIGHT);
      float full = max(sharp.r, max(sharp.g, sharp.b)) - min(sharp.r, min(sharp.g, sharp.b));
      float skin = smoothstep(0.04, 0.2, sharp.r - sharp.g) * smoothstep(-0.02, 0.08, sharp.g - sharp.b);
      sharp = clamp(mix(vec3(light), sharp, 1.0 + colour * 0.8 * (1.0 - 0.6 * full) * (1.0 - 0.6 * skin)), 0.0, 1.0);
      sharp = mix(sharp, sharp * sharp * (3.0 - 2.0 * sharp), colour * 0.45);
    }
    if (grain > 0.0) {
      vec2 p = gl_FragCoord.xy + vec2(seed * 7.31, seed * 3.17);
      float light = dot(sharp, LIGHT);
      sharp += (speck(p / 1.9) + 0.5 * speck(p / 1.1 + 57.0)) * grain * 0.26 * (0.3 + 2.8 * light * (1.0 - light));
    }
    color = vec4(clamp(sharp, 0.0, 1.0), 1.0);
  }
}
"""
    }
}

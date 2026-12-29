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
import sh.hnet.comfychair.R

/**
 * Makes videos sharper while they play, on the phone's graphics chip: a small network (Anime4K's Upscale CNN x2, M)
 * doubles the picture, then AMD's RCAS sharpens it. Quick, so it sharpens what's there; it doesn't think up new detail
 * as the server's upscaler does.
 */
object SharpVideo {
    enum class Mode { OFF, ON, COMPARE }

    /** Read for every frame, so a change shows at once. COMPARE: the left half as it was, the right half sharper. */
    @Volatile
    var mode = Mode.OFF

    /** What there is to choose from, shown as +1 to +10: the network with RCAS as it is, up to very strong. */
    val AMOUNTS = 1..10
    const val DEFAULT_AMOUNT = 3

    @Volatile
    var amount = DEFAULT_AMOUNT

    /** How much is added on top of RCAS, which stops by itself where it would overdo it: nothing at +1. */
    fun strength(amount: Int): Float = (amount.coerceIn(AMOUNTS) - 1) * 0.4f

    /** Above this many pixels (a bit over 1080p) there's nothing left to double on a phone: only sharpened. */
    const val MAX_PIXELS_TO_DOUBLE = 2_100_000L

    fun doubles(width: Int, height: Int): Boolean = width.toLong() * height <= MAX_PIXELS_TO_DOUBLE

    /**
     * The size to draw a video at: as large as the screen shows it, so nothing blurs it afterwards and the half that's
     * left as it was looks just as it does without sharpening.
     */
    fun drawnAt(width: Int, height: Int, screenWidth: Int, screenHeight: Int): Pair<Int, Int> {
        if (!doubles(width, height)) return width to height
        val scale = minOf(screenWidth.toFloat() / width, screenHeight.toFloat() / height).coerceIn(1f, 3f)
        return (width * scale).roundToInt() to (height * scale).roundToInt()
    }

    /** The network's layers as fragment shaders, in the order they run; the last one reads what all the others made. */
    fun shaders(weights: String): List<String> {
        val layers = mutableListOf<MutableList<String>>()
        weights.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
            if (line.startsWith("layer ")) layers.add(mutableListOf()) else layers.last().add(line)
        }
        return layers.map(::shader)
    }

    private fun shader(lines: List<String>): String {
        val inputs = lines.filter { !it.startsWith("bias ") }.maxOf { it.substringBefore(' ').drop(1).toInt() } + 1
        return buildString {
            append("#version 300 es\nprecision mediump float;\nprecision highp int;\n")
            repeat(inputs) { append("uniform mediump sampler2D t$it;\n") }
            append("out vec4 color;\nivec2 last;\n")
            // The picture's top is the texture's highest row, while the weights count rows downwards
            append("ivec2 at(ivec2 p, int x, int y) { return clamp(p + ivec2(x, -y), ivec2(0), last); }\n")
            append("void main() {\n  ivec2 p = ivec2(gl_FragCoord.xy);\n  last = textureSize(t0, 0) - 1;\n  vec4 sum = vec4(0.0);\n")
            for (line in lines) {
                val parts = line.split(' ')
                if (parts[0] == "bias") {
                    append("  sum += vec4(${parts.drop(1).joinToString { glFloat(it) }});\n")
                    continue
                }
                val texel = "texelFetch(t${parts[0].drop(1)}, at(p, ${parts[1]}, ${parts[2]}), 0)"
                val input = when (parts[0][0]) {
                    'p' -> "max($texel, 0.0)"
                    'n' -> "max(-$texel, 0.0)"
                    else -> texel
                }
                append("  sum += mat4(${parts.drop(3).joinToString { glFloat(it) }}) * $input;\n")
            }
            append("  color = sum;\n}\n")
        }
    }

    // GLSL wants a point or an exponent in every float
    private fun glFloat(value: String) = if (value.any { it == '.' || it == 'e' }) value else "$value.0"
}

/** [SharpVideo] for the player. */
@OptIn(UnstableApi::class)
class SharpEffect : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = SharpProgram(context, useHdr)
}

@OptIn(UnstableApi::class)
private class SharpProgram(context: Context, private val hdr: Boolean) : BaseGlShaderProgram(hdr, 1) {
    private val screen = context.resources.displayMetrics
    private val net: IntArray
    private val join: Int
    private val finish: Int
    // Whether this graphics chip can draw into the network's textures; without, the picture is only sharpened
    private val netWorks: Boolean
    private var width = 0
    private var height = 0
    private var doubled = false
    private val textures = mutableListOf<Int>()
    private val framebuffers = mutableListOf<Int>()

    init {
        val extensions = GLES20.glGetString(GLES20.GL_EXTENSIONS).orEmpty()
        val floats = "GL_EXT_color_buffer_float" in extensions || "GL_EXT_color_buffer_half_float" in extensions
        var programs = IntArray(0)
        if (floats && !hdr) {
            try {
                val weights = context.resources.openRawResource(R.raw.sharp_net).bufferedReader().use { it.readText() }
                programs = SharpVideo.shaders(weights).map(::program).toIntArray()
            } catch (e: VideoFrameProcessingException) {
                DebugLogger.w("SharpVideo", "The network doesn't run on this graphics chip")
            }
        }
        net = programs
        netWorks = programs.isNotEmpty()
        join = program(JOIN)
        finish = program(FINISH)
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        freeTextures()
        width = inputWidth
        height = inputHeight
        doubled = netWorks && SharpVideo.doubles(width, height)
        val (outWidth, outHeight) = SharpVideo.drawnAt(width, height, screen.widthPixels, screen.heightPixels)
        if (!doubled) return Size(outWidth, outHeight)
        try {
            repeat(net.size) { target(width, height, GLES30.GL_RGBA16F, GLES30.GL_HALF_FLOAT, GLES20.GL_NEAREST) }
            target(width * 2, height * 2, GLES30.GL_RGBA8, GLES20.GL_UNSIGNED_BYTE, GLES20.GL_LINEAR)
            check("setting up")
        } catch (e: VideoFrameProcessingException) {
            // Better only sharpened than no video
            DebugLogger.w("SharpVideo", "No room for the network: ${width}x$height")
            freeTextures()
            doubled = false
        }
        return Size(outWidth, outHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val mode = if (hdr) SharpVideo.Mode.OFF else SharpVideo.mode
        val framebuffer = IntArray(1)
        val viewport = IntArray(4)
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, framebuffer, 0)
        GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, viewport, 0)
        var sharper = inputTexId
        if (doubled && mode != SharpVideo.Mode.OFF) {
            for (i in net.indices) {
                val inputs = when (i) {
                    0 -> listOf(inputTexId)
                    net.lastIndex -> textures.subList(0, net.lastIndex)
                    else -> listOf(textures[i - 1])
                }
                draw(net[i], framebuffers[i], width, height, inputs)
            }
            draw(join, framebuffers.last(), width * 2, height * 2, listOf(inputTexId, textures[net.lastIndex]))
            sharper = textures.last()
        }
        GLES20.glUseProgram(finish)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(finish, "mode"), mode.ordinal)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(finish, "strength"), SharpVideo.strength(SharpVideo.amount))
        draw(finish, framebuffer[0], viewport[2], viewport[3], listOf(inputTexId, sharper), viewport[0], viewport[1])
        check("drawing")
    }

    override fun release() {
        super.release()
        freeTextures()
        (net.toList() + join + finish).forEach { GLES20.glDeleteProgram(it) }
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

    private fun target(w: Int, h: Int, format: Int, type: Int, filter: Int) {
        val id = IntArray(1)
        GLES20.glGenTextures(1, id, 0)
        textures.add(id[0])
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, filter)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, filter)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, format, w, h, 0, GLES20.GL_RGBA, type, null)
        GLES20.glGenFramebuffers(1, id, 0)
        framebuffers.add(id[0])
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, id[0])
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, textures.last(), 0)
        if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) {
            throw VideoFrameProcessingException("Can't draw into a texture of format $format")
        }
    }

    private fun freeTextures() {
        if (textures.isEmpty()) return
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
        /** One triangle over the whole picture. */
        const val WHOLE = """#version 300 es
out highp vec2 uv;
void main() {
  uv = vec2(float((gl_VertexID & 1) * 2), float((gl_VertexID >> 1) * 2));
  gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
}
"""

        /** The enlarged picture (t0) and what the network adds to it: four values (t1) for each pixel's four new ones. */
        const val JOIN = """#version 300 es
precision mediump float;
precision highp int;
in highp vec2 uv;
uniform mediump sampler2D t0;
uniform mediump sampler2D t1;
out vec4 color;
void main() {
  ivec2 p = ivec2(gl_FragCoord.xy);
  vec4 add = texelFetch(t1, p / 2, 0);
  int part = (1 - p.y % 2) * 2 + p.x % 2;
  float more = part == 0 ? add.x : part == 1 ? add.y : part == 2 ? add.z : add.w;
  color = vec4(clamp(texture(t0, uv).rgb + more, 0.0, 1.0), 1.0);
}
"""

        /**
         * RCAS, from AMD FidelityFX Super Resolution 1.0: MIT License, Copyright (c) 2021 Advanced Micro Devices, Inc.
         * t0 is the picture as it was, t1 the enlarged one. On top of it, by [strength], how the brightness differs from
         * a little further around: that's what shows on a small, dense screen. It levels off, so edges get no bright rims.
         */
        const val FINISH = """#version 300 es
precision highp float;
in vec2 uv;
uniform mediump sampler2D t0;
uniform mediump sampler2D t1;
uniform int mode;
uniform float strength;
out vec4 color;
vec3 around(vec2 p, vec2 d) { return texture(t1, p + d).rgb + texture(t1, p - d).rgb; }
void main() {
  float side = (uv.x - 0.5) * float(textureSize(t1, 0).x);
  if (mode == 0 || (mode == 2 && side < 0.0)) {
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
      float more = dot(e - near / 13.0, vec3(0.299, 0.587, 0.114)) * strength * 0.6;
      float most = 0.02 + 0.05 * strength;
      sharp += most * tanh(more / most);
    }
    color = vec4(clamp(sharp, 0.0, 1.0), 1.0);
  }
  if (mode == 2 && abs(side) < 1.5) color = vec4(1.0);
}
"""
    }
}

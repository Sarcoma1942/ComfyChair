package sh.hnet.comfychair.model

import java.math.BigDecimal
import java.math.RoundingMode
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * A clip's length as people think of it, in seconds, for models that count frames at [fps] and only make certain
 * numbers of them: [min], then steps of [step]. What is kept and sent stays the number of frames.
 */
data class ClipLength(val fps: Double, val min: Int, val max: Int, val step: Int) {

    /** The longest clip in whole seconds. */
    val maxSeconds: Int get() = (max / fps).toInt().coerceAtLeast(1)

    /** The nearest number of frames the model can make; past the longest, or nothing at all, there is none. */
    fun frames(seconds: Double): Int? {
        if (seconds <= 0 || seconds > maxSeconds) return null
        return nearest(seconds * fps)
    }

    /** The number of frames the model can make that is closest to [frames]. */
    fun nearest(frames: Double): Int {
        val by = step.coerceAtLeast(1)
        val steps = ((frames - min) / by).roundToInt().coerceIn(0, ((max - min) / by).coerceAtLeast(0))
        return min + steps * by
    }

    /**
     * [frames] in seconds, as shown and as typed. A length that is as close as the model gets to a whole second is that
     * second (243 frames is what 10 seconds makes, though it is 10.1 by the clock); others have one decimal.
     */
    fun seconds(frames: Int): String {
        val exact = frames / fps
        val whole = exact.roundToInt()
        if (whole >= 1 && nearest(whole * fps) == frames) return whole.toString()
        return BigDecimal(exact).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }

    companion object {
        /** MiniMax H3 makes 24 frames a second, whatever smoother rate its video is brought to afterwards. */
        const val H3_FPS = 24

        /**
         * The frames a second that [workflow] (its JSON) makes, or null when it doesn't say, so its length can only be
         * told in frames. [chosen] is the frame rate set on the screen, if the workflow has one to set.
         */
        fun fps(workflow: String, chosen: String?): Double? {
            if (workflow.contains("\"MiniMaxH3")) return H3_FPS.toDouble()
            if (chosen != null) return chosen.trim().toDoubleOrNull()?.takeIf { it > 0 }
            val nodes = runCatching { JSONObject(workflow) }.getOrNull()?.let { it.optJSONObject("nodes") ?: it } ?: return null
            for (id in nodes.keys()) {
                val inputs = nodes.optJSONObject(id)?.optJSONObject("inputs") ?: continue
                for (name in listOf("fps", "frame_rate")) {
                    (inputs.opt(name) as? Number)?.toDouble()?.takeIf { it > 0 }?.let { return it }
                }
            }
            return null
        }
    }
}

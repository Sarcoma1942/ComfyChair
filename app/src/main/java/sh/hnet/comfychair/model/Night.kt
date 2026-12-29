package sh.hnet.comfychair.model

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import org.json.JSONArray
import org.json.JSONObject

/**
 * The films to be made at night: the [stories] in the order they're made in, and how far it is.
 *
 * @param hour When it begins, with [minute]
 * @param at That moment (ms), once it's set
 * @param retried What wasn't made has been tried once more
 */
data class Night(
    val stories: List<String> = emptyList(), val hour: Int = 1, val minute: Int = 0,
    val phase: Phase = Phase.PLANNED, val at: Long = 0, val retried: Boolean = false, val trouble: Trouble? = null
) {
    enum class Phase {
        /** Stories may be lined up, but it isn't to begin yet */
        PLANNED,
        /** It begins by itself at its time */
        SET,
        /** The scenes are being got ready and sent */
        SENDING,
        /** The server has them */
        MAKING,
        /** Nothing is made any more */
        OVER
    }

    enum class Trouble { NO_SERVER }

    val going: Boolean get() = phase == Phase.SENDING || phase == Phase.MAKING

    fun with(story: String): Night = if (story in stories) this else copy(stories = stories + story)

    fun without(story: String): Night = copy(stories = stories - story)

    /** [story] is made [by] places later, or earlier. */
    fun moved(story: String, by: Int): Night {
        val from = stories.indexOf(story)
        val to = from + by
        if (from < 0 || to !in stories.indices) return this
        return copy(stories = stories.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** To begin at its time, the next time it's that late. */
    fun set(now: Long, zone: ZoneId = ZoneId.systemDefault()): Night {
        val here = Instant.ofEpochMilli(now).atZone(zone)
        // (a time the clocks skip is moved on, not lost)
        val today = here.toLocalDate().atTime(LocalTime.of(hour, minute)).atZone(zone)
        val next = if (today.toInstant().toEpochMilli() > now) today else here.toLocalDate().plusDays(1).atTime(LocalTime.of(hour, minute)).atZone(zone)
        return copy(phase = Phase.SET, at = next.toInstant().toEpochMilli(), retried = false, trouble = null)
    }

    /** It's too late for the server to turn up. */
    fun isLost(now: Long): Boolean = now - at > if (phase == Phase.MAKING) MOST_MAKING_MS else MOST_WAITING_MS

    /** When the phone is to look again (ms), however it goes until then; null when there's nothing to wait for. */
    fun next(now: Long): Long? = when (phase) {
        // One that was slept through begins now
        Phase.SET -> maxOf(at, now + SOON_MS)
        Phase.SENDING, Phase.MAKING -> now + LOOK_MS
        else -> null
    }

    fun toJson(): JSONObject = JSONObject().put("stories", JSONArray(stories)).put("hour", hour).put("minute", minute)
        .put("phase", phase.name).put("at", at).put("retried", retried).put("trouble", trouble?.name.orEmpty())

    companion object {
        const val LOOK_MS = 15 * 60_000L
        private const val SOON_MS = 5_000L
        private const val MOST_WAITING_MS = 3 * 3600_000L
        private const val MOST_MAKING_MS = 24 * 3600_000L

        fun fromJson(o: JSONObject): Night = Night(
            stories = o.optJSONArray("stories")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty().filter { it.isNotEmpty() }.distinct(),
            hour = o.optInt("hour", 1).coerceIn(0, 23), minute = o.optInt("minute", 0).coerceIn(0, 59),
            phase = Phase.entries.firstOrNull { it.name == o.optString("phase") } ?: Phase.PLANNED,
            at = o.optLong("at"), retried = o.optBoolean("retried"), trouble = Trouble.entries.firstOrNull { it.name == o.optString("trouble") }
        )
    }
}

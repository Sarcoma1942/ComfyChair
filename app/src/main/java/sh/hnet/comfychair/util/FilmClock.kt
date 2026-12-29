package sh.hnet.comfychair.util

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import sh.hnet.comfychair.model.JobClock
import sh.hnet.comfychair.model.Storyboard

/** How far the clips being made are, and how long they still take, from what the server says while it's at them. */
object FilmClock {
    const val PREFS = "FilmClockPrefs"
    private const val TIMES = "times"

    private var app: Context? = null
    private val times = HashMap<String, Double>()
    private var saved: Map<String, Double> = emptyMap()
    private val jobs = LinkedHashMap<String, JobClock>()
    private var running: String? = null

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (app != null) return
        app = context.applicationContext
        val text = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(TIMES, null) ?: return
        runCatching { JSONObject(text).let { o -> o.keys().forEach { key -> o.optDouble(key).takeIf { it >= 0 }?.let { times[key] = it } } } }
        saved = times.toMap()
    }

    /** What the server's [queue] has of the storyboards' jobs. [seconds]: how long each clip is to be, by its take. */
    @Synchronized
    fun queue(queue: JSONObject, wanted: Set<String>, seconds: Map<String, Int>) {
        fun entries(key: String) = queue.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull(a::optJSONArray) }.orEmpty()
        val working = entries("queue_running")
        val all = (working + entries("queue_pending")).filter { it.optString(1) in wanted }
        jobs.keys.retainAll(all.map { it.optString(1) }.toSet())
        all.forEach { entry -> jobs.getOrPut(entry.optString(1)) { JobClock(entry.optJSONObject(2) ?: JSONObject(), seconds, times) } }
        running = working.map { it.optString(1) }.firstOrNull(jobs::containsKey)
        keep()
    }

    private fun keep() {
        if (times == saved) return
        saved = times.toMap()
        app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit { putString(TIMES, JSONObject(saved).toString()) }
    }

    /** A message of the server's: [type] with its [data]. */
    @Synchronized
    fun heard(type: String, data: JSONObject?) {
        if (jobs.isEmpty() || data == null) return
        val id = data.optString("prompt_id").ifEmpty { running }
        val job = jobs[id] ?: return
        val now = System.currentTimeMillis()
        fun node(): String? = if (data.isNull("node")) null else data.optString("node").ifEmpty { null }
        when (type) {
            "executing" -> job.at(node(), now, seen = data.has("prompt_id"))
            "progress" -> job.step(node(), data.optInt("value"), data.optInt("max"), now)
            "execution_cached" -> job.cached((data.optJSONArray("nodes") ?: JSONArray()).let { a -> (0 until a.length()).map(a::optString) })
        }
    }

    /** The connection was away for a while. */
    @Synchronized
    fun lost() = jobs.values.forEach(JobClock::lost)

    /** How far the films are: the [clip] being made now, how much of it is [done] and the seconds [left] for all. */
    class Reading(val clip: String?, val done: Float?, val left: Int?)

    /** How far [boards] are right now. */
    @Synchronized
    fun read(boards: List<Storyboard>): Reading {
        val scenes = boards.flatMap { it.scenes }
        val job = running?.let(jobs::get)
        val mine = scenes.filter { it.promptId == running }.mapNotNull { it.making?.id } + scenes.flatMap { it.tries }.filter { it.promptId == running }.map { it.take.id }
        val now = System.currentTimeMillis()
        // They're made in the order they're in the job; one that's through is only on its way here
        val clip = job?.takes?.filter { it in mine }?.let { left -> left.firstOrNull { (job.done(it, now) ?: 0f) < 0.985f } ?: left.lastOrNull() }
        val waiting = scenes.mapNotNull { s -> s.making?.let { s.promptId to it.id } } + scenes.flatMap { it.tries }.map { it.promptId to it.take.id }
        // Those that aren't on the server yet can't be told
        val left = if (waiting.isEmpty() || waiting.any { it.first !in jobs }) null else waiting.groupBy({ it.first!! }, { it.second })
            .map { (id, takes) -> jobs.getValue(id).left(takes, now) }.let { all -> if (all.any { it == null }) null else all.sumOf { it!! } }
        return Reading(clip, clip?.let { job.done(it, now) }, left?.toInt())
    }
}

package sh.hnet.comfychair.util

import android.content.Context
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import sh.hnet.comfychair.R
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.Details

/**
 * Has scenes written out in full by the server's language model before they're made, as H3 wants 350 to 500 words and
 * cards come to about 20. All that's asked for at once is written before any of it is made, so the two models don't take
 * turns. What was written is kept by what it was written from: made again, a scene needn't be written again, and a scene
 * that has been changed is. Whatever goes wrong here, the scene is made from its cards as they are.
 */
object SceneWriter {
    const val DIR = "written_scenes"
    private const val FILE = "written.json"
    private const val TAG = "SceneWriter"
    /** What the jobs in [TextWriter] are called, with the scene's key after it */
    private const val KEY = "full/"
    /** The newest are kept */
    private const val MOST = 500
    private const val REFRESH_MS = 1500L
    /** Without a word from the server for so long, it's given up */
    private const val PATIENCE_MS = 3 * 60_000L

    /**
     * A scene to be written out.
     *
     * @param prompt What its cards come to, in sections
     * @param pictures What goes along, by their tags
     * @param goesOn It carries on from the last moment of another
     */
    class Ask(val prompt: String, val pictures: List<Pair<String, File>>, val seconds: Int, val goesOn: Boolean) {
        val question: String = Details.question(prompt, pictures.map { it.first }, seconds, goesOn, ahead = true)
        val key: String = MessageDigest.getInstance("SHA-256")
            .digest((question + pictures.joinToString { it.second.name }).toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }
    }

    /** How far the scenes of a film or a screen are. */
    data class Work(val done: Int, val all: Int)

    /** Goes on whichever screen is shown, and after the one that asked is gone. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _written = MutableStateFlow<Map<String, String>>(emptyMap())
    /** What was written, by the [Ask.key] of its scene */
    val written: StateFlow<Map<String, String>> = _written.asStateFlow()
    private val _automatic = MutableStateFlow(true)
    /** Scenes are written out before they're made */
    val automatic: StateFlow<Boolean> = _automatic.asStateFlow()
    private val _works = MutableStateFlow<Map<String, Work>>(emptyMap())
    /** What's being written now, by who asked for it */
    val works: StateFlow<Map<String, Work>> = _works.asStateFlow()
    private val stopped = MutableStateFlow<Set<String>>(emptySet())

    private lateinit var app: Context

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        try {
            File(File(app.filesDir, DIR), FILE).takeIf { it.exists() }?.let { JSONObject(it.readText()) }?.let { o ->
                _automatic.value = o.optBoolean("automatic", true)
                val list = o.optJSONArray("scenes")
                _written.value = (0 until (list?.length() ?: 0)).mapNotNull { list?.optJSONObject(it) }.associate { it.optString("key") to it.optString("text") }
            }
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Not read: ${e.javaClass.simpleName}")
        }
        TextWriter.ensureLoaded(app)
        // Also those that were written while the app was closed
        scope.launch {
            TextWriter.jobs.collect { jobs -> jobs.filter { it.key.startsWith(KEY) && it.answer != null }.forEach(::keep) }
        }
    }

    private fun keep(job: WritingJob) {
        val text = Details.merge(JSONObject(job.data).optString("prompt"), job.answer.orEmpty(), ahead = true)
        if (text != null) change { it - job.key.removePrefix(KEY) + (job.key.removePrefix(KEY) to text) }
        TextWriter.take(job.key)
        if (text == null) TextWriter.failed(app, job.key)
    }

    @Synchronized
    private fun change(edit: (Map<String, String>) -> Map<String, String>) {
        _written.value = edit(_written.value).let { all -> if (all.size > MOST) all.entries.drop(all.size - MOST).associate { it.key to it.value } else all }
        save()
    }

    private fun save() = try {
        val dir = File(app.filesDir, DIR).apply { mkdirs() }
        val temp = File(dir, "$FILE.tmp")
        val scenes = org.json.JSONArray().apply { _written.value.forEach { (key, text) -> put(JSONObject().put("key", key).put("text", text)) } }
        temp.writeText(JSONObject().put("automatic", _automatic.value).put("scenes", scenes).toString())
        temp.renameTo(File(dir, FILE))
        Unit
    } catch (e: Exception) {
        DebugLogger.w(TAG, "Not saved: ${e.javaClass.simpleName}")
    }

    @Synchronized
    fun setAutomatic(on: Boolean) {
        _automatic.value = on
        save()
    }

    fun textOf(ask: Ask): String? = _written.value[ask.key]

    /** [ask] is to be written anew. */
    fun forget(ask: Ask) = change { it - ask.key }

    /** What [owner] is waiting for isn't wanted any more. */
    fun stop(owner: String) = stopped.update { it + owner }

    /**
     * Has everything in [asks], by who asks, written that hasn't been, and waits for it.
     *
     * @param wanted Whether someone who asked still wants it
     * @return Those whose scenes can be made now: all that weren't stopped
     */
    suspend fun write(asks: Map<String, List<Ask>>, wanted: (String) -> Boolean = { true }): Set<String> {
        val open = asks.mapValues { (_, list) -> list.filter { textOf(it) == null }.distinctBy { it.key } }.filterValues { it.isNotEmpty() }
        if (open.isEmpty()) return asks.keys
        stopped.update { it - open.keys }
        val connected = suspendCancellableCoroutine { c -> ConnectionManager.ensureConnection(app) { if (c.isActive) c.resume(it) } }
        // The connection dialog has said why
        if (!connected) return emptySet()
        if (VideoWatcher.modelIfThere() == null) {
            // Only this once: it's made as it always was
            AppErrors.notify(app, R.string.full_no_model)
            return asks.keys
        }
        fun going() = open.keys.filter { it !in stopped.value && wanted(it) }.toSet()
        val all = open.values.flatten().distinctBy { it.key }
        fun job(ask: Ask) = TextWriter.jobs.value.firstOrNull { it.key == KEY + ask.key }
        for (ask in all) if (job(ask)?.running != true) {
            TextWriter.start(app, KEY + ask.key, ask.question, ask.pictures.map { it.second }, JSONObject().put("prompt", ask.prompt).toString(), Details.MAX_LENGTH, front = true)
        }
        try {
            var heard = System.currentTimeMillis()
            while (true) {
                val going = going()
                fun waiting(ask: Ask) = textOf(ask) == null && job(ask)?.error == null && job(ask) != null
                _works.update { works -> works - open.keys + going.associateWith { o -> Work(open.getValue(o).count { !waiting(it) }, open.getValue(o).size) } }
                // Nobody waits for these now
                all.filter { ask -> open.none { (o, list) -> o in going && list.any { it.key == ask.key } } }.forEach { ask -> job(ask)?.let { TextWriter.cancel(it.id) } }
                if (going.isEmpty() || all.none(::waiting)) break
                delay(REFRESH_MS)
                val now = System.currentTimeMillis()
                if (TextWriter.refresh() || !TextWriter.hasJobs()) heard = now
                else if (now - heard > PATIENCE_MS) {
                    all.forEach { ask -> job(ask)?.let { TextWriter.cancel(it.id) } }
                    break
                }
            }
            val going = going()
            val failed = all.filter { ask -> textOf(ask) == null && open.any { (o, list) -> o in going && list.any { it.key == ask.key } } }
            if (failed.isNotEmpty()) AppErrors.notify(app, R.string.full_failed)
            failed.forEach { ask -> job(ask)?.let { TextWriter.cancel(it.id) } }
            return asks.keys - open.keys + going
        } finally {
            _works.update { it - open.keys }
        }
    }

    /**
     * Keeps the app going while [work] is done, even with the screen off: what's been written still has to be sent to be
     * made.
     */
    suspend fun <T> awake(work: suspend () -> T): T {
        WritingService.begin(app)
        try {
            return withContext(Dispatchers.Main.immediate) { work() }
        } finally {
            WritingService.end(app)
        }
    }
}

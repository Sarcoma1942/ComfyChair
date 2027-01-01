package sh.hnet.comfychair.util

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import sh.hnet.comfychair.ComfyUIClient
import sh.hnet.comfychair.R
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.AngleChoice
import sh.hnet.comfychair.model.AngleFinder
import sh.hnet.comfychair.model.AngleGraph
import sh.hnet.comfychair.model.AnglePicture
import sh.hnet.comfychair.model.AngleSet
import sh.hnet.comfychair.model.FilmGraph
import sh.hnet.comfychair.model.FrameLook
import sh.hnet.comfychair.model.JobClock
import sh.hnet.comfychair.repository.GalleryRepository
import sh.hnet.comfychair.storage.KeptGallery
import sh.hnet.comfychair.viewmodel.GalleryItem

/**
 * Many angles of one scene out of a single clip, as pictures of one clip have the same people and place. The server
 * makes the clip, the phone finds the sharpest moment of each angle in it, and the server saves those as pictures. They
 * stay there; what's kept here is which there are, for each server, with the clip and a small copy of each.
 */
object AngleMaker {
    const val DIR = "angles"
    private const val CHOICE = "choice.json"
    private const val TIMES = "times.json"
    /** How long it takes from a clip to its pictures, for each of them */
    private const val PICTURES = "pictures"
    /** How much of the bar the clip has; the pictures are quick after that */
    private const val CLIP_PART = 0.95f
    private const val TAG = "AngleMaker"
    private const val MAX_SEED = 999_999_999_999
    /** What the pictures are called in place of a job: they have one between them, and each is kept and deleted by itself */
    private const val PICTURE = "angle-"
    /** The longer side of the frames as they're looked at for sharpness, and as they're shown until the pictures are here */
    private const val LOOK_PX = 768
    private const val SHOWN_PX = 720

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _sets = MutableStateFlow<List<AngleSet>>(emptyList())
    /** Those of the server connected to, the newest first */
    val sets: StateFlow<List<AngleSet>> = _sets.asStateFlow()
    private val _openId = MutableStateFlow<String?>(null)
    /** The [AngleSet.scene] shown */
    val openId: StateFlow<String?> = _openId.asStateFlow()
    private val _choice = MutableStateFlow(AngleChoice())
    /** The angles last chosen */
    val choice: StateFlow<AngleChoice> = _choice.asStateFlow()
    private val _across = MutableStateFlow(2)
    val across: StateFlow<Int> = _across.asStateFlow()

    private lateinit var app: Context
    private var server: String? = null
    private val refreshing = Mutex()
    private val looking = Mutex()
    /** How far each clip's job is. All of these are only touched in a [timed] block. */
    private val clocks = HashMap<String, JobClock>()
    private val times = HashMap<String, Double>()
    /** Jobs that wait for others on the server */
    private var waiting: Set<String> = emptySet()
    /** When the clip of each set had come, which its pictures are still made of */
    private val clipCame = HashMap<String, Long>()

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (!::app.isInitialized) {
            app = context.applicationContext
            runCatching { File(folder(), CHOICE).takeIf { it.exists() }?.let { JSONObject(it.readText()) } }.getOrNull()?.let { o ->
                _across.value = o.optInt("across", 2).coerceIn(WallMaker.ACROSS.first(), WallMaker.ACROSS.last())
                _choice.value = AngleChoice.fromJson(o)
            }
            runCatching { JSONObject(File(folder(), TIMES).readText()) }.getOrNull()?.let { o -> timed { o.keys().forEach { key -> o.optDouble(key).takeIf { it >= 0 }?.let { times[key] = it } } } }
        }
        val now = ConnectionManager.currentServerId
        if (now == null || now == server) return
        server = now
        _sets.value = try {
            val saved = file(now).takeIf { it.exists() }?.let { JSONArray(it.readText()) } ?: JSONArray()
            (0 until saved.length()).map { AngleSet.fromJson(saved.getJSONObject(it)) }
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Not read: ${e.javaClass.simpleName}")
            emptyList()
        }
        _openId.value = _sets.value.firstOrNull()?.scene
        // What the app was in the middle of when it ended
        _sets.value.filter { it.busy && it.job == null }.forEach { set -> scope.launch { goOn(set.id) } }
    }

    private fun folder() = File(app.filesDir, DIR).apply { mkdirs() }
    private fun file(server: String) = File(folder(), "${server.replace(Regex("[^A-Za-z0-9_-]"), "_")}.json")
    private fun workflow(id: String) = File(folder(), "$id.job.json")
    fun clip(set: AngleSet): File = File(folder(), "${set.id}.mp4")
    /** The picture as it is in the clip, small */
    fun shown(picture: AnglePicture): File = File(folder(), "${picture.id}.jpg")

    @Synchronized
    private fun change(edit: (List<AngleSet>) -> List<AngleSet>) {
        _sets.value = edit(_sets.value)
        val server = server ?: return
        try {
            val temp = File(folder(), "angles.tmp")
            temp.writeText(JSONArray(_sets.value.map { it.toJson() }).toString())
            temp.renameTo(file(server))
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Not saved: ${e.javaClass.simpleName}")
        }
    }

    private fun changeSet(id: String, edit: (AngleSet) -> AngleSet) = change { all -> all.map { if (it.id == id) edit(it) else it } }
    private fun find(id: String): AngleSet? = _sets.value.firstOrNull { it.id == id }

    /** The picture the viewer and the Gallery know by [job]. */
    fun ofJob(job: String): AnglePicture? = if (!job.startsWith(PICTURE)) null else _sets.value.firstNotNullOfOrNull { set -> set.pictures.firstOrNull { it.id == job } }

    private fun saveChoice() {
        runCatching { File(folder(), CHOICE).writeText(_choice.value.toJson().put("across", _across.value).toString()) }
    }

    fun choose(choice: AngleChoice) {
        _choice.value = choice
        saveChoice()
    }

    fun setAcross(across: Int) {
        _across.value = across
        saveChoice()
    }

    fun show(scene: String) {
        _openId.value = scene
    }

    // Making

    /** Has the scene [workflow] would make a clip of seen from each angle of [choice]. False when it isn't one this works with. */
    fun start(title: String, workflow: String, choice: AngleChoice, scene: String? = null): Boolean {
        val set = FilmMaker.newId().let { AngleSet(it, title, choice, Random.nextLong(0, MAX_SEED), scene = scene ?: it) }
        if (runCatching { AngleGraph.clip(workflow, set) }.getOrNull() == null) return false
        workflow(set.id).writeText(workflow)
        change { listOf(set) + it }
        show(set.scene)
        scope.launch { goOn(set.id) }
        return true
    }

    /** The same scene and angles once more, another take on it; with sound if that's switched on by now. */
    fun another(id: String) {
        val set = find(id) ?: return
        val workflow = runCatching { workflow(id).readText() }.getOrNull() ?: return
        start(set.title, workflow, set.choice.copy(sound = _choice.value.sound), set.scene)
    }

    /** After it went wrong: on from what there is. */
    fun again(id: String) {
        changeSet(id) { it.copy(error = null, job = null) }
        scope.launch { goOn(id) }
    }

    /** Does the next thing the set [id] needs. */
    private suspend fun goOn(id: String) {
        val set = find(id) ?: return
        when {
            !set.clip -> send(set) { AngleGraph.clip(it, set) }
            !set.looked -> look(id)
            !set.done -> send(set) { AngleGraph.pictures(it, set) }
        }
    }

    private suspend fun send(set: AngleSet, make: (String) -> String?) {
        val client = ConnectionManager.clientOrNull
        val job = runCatching { make(workflow(set.id).readText()) }.getOrNull()
        // The pictures of a clip go before other clips: they take a moment, and somebody is waiting for them
        val (sent, error) = if (client == null || job == null) null to null else suspendCancellableCoroutine<Pair<String?, String?>> { c ->
            client.submitPrompt(job, set.clip) { ok, promptId, message, _, _ -> if (c.isActive) c.resume(promptId.takeIf { ok && !it.isNullOrEmpty() } to message) }
        }
        if (find(set.id) == null) return sent?.let { VideoWatcher.cancelOnServer(it) } ?: Unit
        if (sent == null) return fail(set.id, error ?: app.getString(R.string.test_not_sent))
        if (!set.clip) AngleGraph.sent(job!!)?.let { nodes -> timed { clocks.getOrPut(sent) { clockOf(set.id, nodes) } } }
        changeSet(set.id) { it.copy(job = sent) }
    }

    private fun fail(id: String, error: String?) {
        // How long the pictures take can't be told by one that went wrong
        timed { clipCame.remove(id) }
        changeSet(id) { it.copy(job = null, error = error?.ifBlank { null } ?: app.getString(R.string.wall_error)) }
    }

    /** Finds the angles in the clip of the set [id], and has them saved. One clip at a time, as its frames take room. */
    private suspend fun look(id: String) = looking.withLock {
        val set = find(id)?.takeIf { it.clip && !it.looked } ?: return@withLock
        val found = withContext(Dispatchers.Default) {
            runCatching {
                val looks = mutableListOf<FrameLook>()
                if (!VideoFrames.eachFrame(clip(set).path) { _, frame -> looks += lookOf(frame) }) return@runCatching emptyList()
                val pictures = AngleFinder.find(looks, set.choice).map { (angle, frame) -> AnglePicture(PICTURE + FilmMaker.newId(), angle, frame) }
                VideoFrames.eachFrame(clip(set).path) { i, frame ->
                    pictures.filter { it.frame == i }.forEach { picture ->
                        shown(picture).outputStream().use { scaled(frame, SHOWN_PX).compress(Bitmap.CompressFormat.JPEG, 88, it) }
                    }
                }
                pictures
            }.onFailure { DebugLogger.w(TAG, "Not looked at: ${it.javaClass.simpleName}") }.getOrDefault(emptyList())
        }
        if (found.isEmpty()) return@withLock fail(id, app.getString(R.string.angles_unreadable))
        changeSet(id) { it.copy(looked = true, pictures = found, found = found.distinctBy { one -> one.angle }.size) }
        goOn(id)
    }

    private fun scaled(frame: Bitmap, longest: Int): Bitmap {
        val by = longest.toFloat() / maxOf(frame.width, frame.height)
        return if (by >= 1) frame else Bitmap.createScaledBitmap(frame, (frame.width * by).roundToInt().coerceAtLeast(1), (frame.height * by).roundToInt().coerceAtLeast(1), true)
    }

    private fun lookOf(frame: Bitmap): FrameLook {
        val small = scaled(frame, LOOK_PX)
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        for (i in pixels.indices) {
            val p = pixels[i]
            pixels[i] = ((p shr 16 and 0xff) * 77 + (p shr 8 and 0xff) * 150 + (p and 0xff) * 29) shr 8
        }
        return FrameLook.of(pixels, small.width, small.height).also { if (small !== frame) small.recycle() }
    }

    // Following

    /** The jobs on the server, each with what its set is called. */
    fun jobs(sets: List<AngleSet>): Map<String, String> = sets.mapNotNull { set -> set.job?.let { it to set.title } }.toMap()

    fun hasJobs(): Boolean = _sets.value.any { it.job != null }

    /** A message of the server's: [type] with its [data]. */
    fun heard(type: String, data: JSONObject?) {
        val job = data?.optString("prompt_id").orEmpty().ifEmpty { return }
        when (type) {
            "executing", "progress", "execution_cached" -> timed {
                val clock = clocks[job] ?: return@timed
                val now = System.currentTimeMillis()
                val node = if (data == null || data.isNull("node")) null else data.optString("node").ifEmpty { null }
                when (type) {
                    "executing" -> clock.at(node, now)
                    "progress" -> clock.step(node, data?.optInt("value") ?: 0, data?.optInt("max") ?: 0, now)
                    else -> clock.cached((data?.optJSONArray("nodes") ?: JSONArray()).let { a -> (0 until a.length()).map(a::optString) })
                }
            }
            "execution_success", "execution_error", "execution_interrupted" -> if (_sets.value.any { it.job == job }) scope.launch { refresh() }
        }
    }

    private inline fun <T> timed(block: () -> T): T = synchronized(clocks, block)

    private fun clockOf(set: String, nodes: JSONObject) = JobClock(nodes, mapOf(set to AngleGraph.size(nodes)), times, set)

    private fun saveTimes() = timed { runCatching { File(folder(), TIMES).writeText(JSONObject(times.toMap()).toString()) } }

    /** The connection was away for a while. */
    fun lost() = timed { clocks.values.forEach(JobClock::lost) }

    /** How far a set is: how much of it is [done], 0 to 1, and the seconds [left]; each null when it can't be told. */
    class Reading(val waiting: Boolean, val done: Float?, val left: Int?)

    /** How far [set] is right now. */
    fun read(set: AngleSet): Reading = timed {
        val now = System.currentTimeMillis()
        val clock = set.job?.let(clocks::get)
        if (!set.clip) {
            val after = (times[PICTURES] ?: 0.0) * set.choice.angles.size
            Reading(set.job in waiting && clock?.heard != true, clock?.done(set.id, now)?.times(CLIP_PART), clock?.left(listOf(set.id), now)?.plus(after)?.toInt())
        } else {
            val all = times[PICTURES]?.times(set.choice.angles.size)
            val gone = clipCame[set.id]?.let { (now - it) / 1000.0 }
            if (all == null || gone == null || all <= 0) Reading(false, CLIP_PART, null)
            else Reading(false, CLIP_PART + (0.99f - CLIP_PART) * (gone / all).coerceIn(0.0, 1.0).toFloat(), (all - gone).coerceAtLeast(1.0).toInt())
        }
    }

    /** Asks the server about the jobs that aren't done yet, and goes on with what they've made. */
    suspend fun refresh() = refreshing.withLock {
        val client = ConnectionManager.clientOrNull
        val out = _sets.value.filter { it.job != null }
        if (client == null || out.isEmpty()) return@withLock
        withContext(Dispatchers.IO) {
            val queue = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchQueue { if (c.isActive) c.resume(it) } } ?: return@withContext
            val busy = listOf("queue_running", "queue_pending").flatMap { key ->
                queue.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONArray(it)?.optString(1) } }.orEmpty()
            }.toSet()
            timed {
                waiting = queue.optJSONArray("queue_pending")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONArray(it)?.optString(1) } }.orEmpty().toSet()
                // From before the app was started again
                for (key in listOf("queue_running", "queue_pending")) queue.optJSONArray(key)?.let { a ->
                    (0 until a.length()).mapNotNull(a::optJSONArray).forEach { entry ->
                        val set = out.firstOrNull { it.job == entry.optString(1) && !it.clip } ?: return@forEach
                        entry.optJSONObject(2)?.let { nodes -> clocks.getOrPut(entry.optString(1)) { clockOf(set.id, nodes) } }
                    }
                }
            }
            for (set in out) {
                val job = set.job ?: continue
                if (job in busy) continue
                val history = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchHistory(job) { if (c.isActive) c.resume(it) } } ?: continue
                val entry = history.optJSONObject(job)
                val done = if (set.clip) takePictures(set, job, entry) else takeClip(client, set)
                if (find(set.id)?.job != job) continue
                timed { clocks.remove(job) }
                saveTimes()
                if (done) {
                    // The Gallery doesn't show these
                    suspendCancellableCoroutine { c -> client.deleteHistoryItem(job) { if (c.isActive) c.resume(Unit) } }
                    changeSet(set.id) { it.copy(job = null) }
                    if (find(set.id)?.done == false) scope.launch { goOn(set.id) }
                } else {
                    // Only a server that still answers can say it isn't there
                    if (client.getText("/queue", 64L * 1024 * 1024) !is ComfyUIClient.TextResult.Ok) continue
                    fail(set.id, VideoWatcher.errorOf(entry?.optJSONObject("status")?.optJSONArray("messages")))
                }
            }
        }
    }

    private suspend fun takeClip(client: ComfyUIClient, set: AngleSet): Boolean {
        val bytes = suspendCancellableCoroutine<ByteArray?> { c ->
            client.fetchRawBytes(AngleGraph.clipName(set.id), AngleGraph.FOLDER, "output") { b, _ -> if (c.isActive) c.resume(b) }
        }?.takeIf(FilmGraph::isWhole) ?: return false
        if (find(set.id) == null) return true
        clip(set).writeBytes(bytes)
        timed { clipCame[set.id] = System.currentTimeMillis() }
        changeSet(set.id) { it.copy(clip = true) }
        return true
    }

    /** The pictures the job has saved, in the order they were asked for. */
    private fun takePictures(set: AngleSet, job: String, entry: JSONObject?): Boolean {
        val made = GenerationOutputs.parse(entry?.optJSONObject("outputs") ?: JSONObject(), job).filter { !it.isVideo }.sortedBy { it.filename }
        if (made.size < set.pictures.size) return false
        val time = System.currentTimeMillis()
        timed { clipCame.remove(set.id)?.let { times[PICTURES] = (time - it) / 1000.0 / set.choice.angles.size } }
        val by = set.pictures.map { it.id }.zip(made).toMap()
        changeSet(set.id) { now -> now.copy(pictures = now.pictures.map { p -> by[p.id]?.let { p.copy(file = it.filename, folder = it.subfolder, type = it.type, time = time) } ?: p }) }
        return true
    }

    // Keeping and deleting

    private fun AnglePicture.inGallery() = GalleryItem(id, file.orEmpty(), folder, type, isVideo = false, time = time)

    /** Those of [server] that are to be in the Gallery as well. */
    fun kept(server: String): List<GalleryItem> =
        if (server != this.server) emptyList() else _sets.value.flatMap { it.pictures }.filter { it.kept && it.ready }.map { it.inGallery() }

    /** Puts the picture [id] in the Gallery, or takes it out again; whether it's in there now. */
    fun keep(id: String): Boolean {
        val picture = ofJob(id)?.takeIf { it.ready } ?: return false
        val kept = !picture.kept
        setKept(listOf(picture), kept)
        return kept
    }

    /** Puts all pictures of the set [id] in the Gallery. */
    fun keepAll(id: String) = setKept(find(id)?.pictures.orEmpty().filter { it.ready && !it.kept }, true)

    private fun setKept(pictures: List<AnglePicture>, kept: Boolean) {
        val ids = pictures.map { it.id }.toSet()
        change { all -> all.map { set -> set.copy(pictures = set.pictures.map { if (it.id in ids) it.copy(kept = kept) else it }) } }
        val server = server ?: return
        scope.launch {
            val others = KeptGallery.load(app, server).filter { it.promptId !in ids }
            KeptGallery.save(app, server, if (kept) others + pictures.map { it.inGallery() } else others)
            GalleryRepository.getInstance().refresh()
        }
    }

    /** The pictures [jobs] were deleted, here or in the Gallery. */
    fun forget(jobs: Set<String>) {
        val gone = _sets.value.flatMap { it.pictures }.filter { it.id in jobs }.ifEmpty { return }
        change { all -> all.map { set -> set.copy(pictures = set.pictures.filter { it !in gone }) } }
        gone.forEach { shown(it).delete() }
        // Nothing left of it to show
        _sets.value.filter { it.looked && it.pictures.isEmpty() }.forEach { remove(it.id) }
    }

    /** Takes the set [id] away, here; its files stay on the server, and the pictures kept in the Gallery. */
    fun remove(id: String) {
        val set = find(id) ?: return
        change { all -> all.filter { it.id != id } }
        if (_sets.value.none { it.scene == _openId.value }) _openId.value = _sets.value.firstOrNull()?.scene
        clip(set).delete()
        workflow(id).delete()
        set.pictures.forEach { shown(it).delete() }
        set.job?.let { job -> scope.launch { VideoWatcher.cancelOnServer(job) } }
    }
}

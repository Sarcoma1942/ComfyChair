package sh.hnet.comfychair.util

import android.content.Context
import java.io.File
import kotlin.coroutines.resume
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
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
import sh.hnet.comfychair.model.PictureWall
import sh.hnet.comfychair.model.WallGraph
import sh.hnet.comfychair.model.WallPart
import sh.hnet.comfychair.model.WallPicture
import sh.hnet.comfychair.repository.GalleryRepository
import sh.hnet.comfychair.storage.KeptGallery
import sh.hnet.comfychair.viewmodel.GalleryItem

/**
 * The walls of pictures. Only a few jobs are on the server at a time, sent as others finish and for as long as the wall
 * is looked at and scrolled, so anything else sent there needn't wait for more than those. The pictures stay on the
 * server; what's kept here is which there are, for each server.
 */
object WallMaker {
    const val DIR = "picture_wall"
    private const val CHOICE = "choice.json"
    private const val TAG = "WallMaker"
    private const val MAX_SEED = 999_999_999_999
    /** Enough for the server never to wait for the phone */
    private const val AT_ONCE = 4
    private const val SAVE_MS = 1500L
    /** How many pictures are made ahead of the last one in sight, so scrolling on finds them there */
    const val AHEAD = 12
    val ACROSS = listOf(2, 3, 4)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _walls = MutableStateFlow<List<PictureWall>>(emptyList())
    /** Those of the server connected to, the newest first */
    val walls: StateFlow<List<PictureWall>> = _walls.asStateFlow()
    private val _openId = MutableStateFlow<String?>(null)
    val openId: StateFlow<String?> = _openId.asStateFlow()
    private val _going = MutableStateFlow(true)
    /** More pictures are made as they're wanted */
    val going: StateFlow<Boolean> = _going.asStateFlow()
    private val _problem = MutableStateFlow<String?>(null)
    /** Why no more are made, when something went wrong */
    val problem: StateFlow<String?> = _problem.asStateFlow()
    private val _across = MutableStateFlow(3)
    val across: StateFlow<Int> = _across.asStateFlow()
    private val _pictures = MutableStateFlow(false)
    /** Whether the Previews tab was last left on the pictures */
    val pictures: StateFlow<Boolean> = _pictures.asStateFlow()

    private lateinit var app: Context
    private var server: String? = null
    @Volatile
    private var watched = false
    @Volatile
    private var wanted = 0
    private val sending = Mutex()
    private val refreshing = Mutex()
    private var saving: Job? = null
    /** What each job has made so far, as the server tells it; and those it has finished before their sending was over */
    private val outputs = HashMap<String, JSONObject>()
    private val early = HashSet<String>()

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (!::app.isInitialized) {
            app = context.applicationContext
            runCatching { File(folder(), CHOICE).takeIf { it.exists() }?.let { JSONObject(it.readText()) } }.getOrNull()?.let { o ->
                _across.value = o.optInt("across", 3).coerceIn(ACROSS.first(), ACROSS.last())
                _pictures.value = o.optBoolean("pictures")
            }
        }
        val now = ConnectionManager.currentServerId
        if (now == null || now == server) return
        if (server != null) write()
        server = now
        _walls.value = try {
            val saved = file(now).takeIf { it.exists() }?.let { JSONArray(it.readText()) } ?: JSONArray()
            // What hadn't been sent when the app ended isn't on its way
            (0 until saved.length()).map { PictureWall.fromJson(saved.getJSONObject(it)) }
                .map { wall -> wall.copy(pictures = wall.pictures.filter { !it.making || it.promptId != null }) }
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Not read: ${e.javaClass.simpleName}")
            emptyList()
        }
        _openId.value = _walls.value.firstOrNull()?.id
        _problem.value = null
        wanted = 0
    }

    private fun folder() = File(app.filesDir, DIR).apply { mkdirs() }
    private fun file(server: String) = File(folder(), "${server.replace(Regex("[^A-Za-z0-9_-]"), "_")}.json")
    /** What the part [part] is made with; only there while it's the last of its wall */
    private fun workflow(part: String) = File(folder(), "$part.job.json")

    @Synchronized
    private fun change(edit: (List<PictureWall>) -> List<PictureWall>) {
        _walls.value = edit(_walls.value)
        // Something changes every second here: written now and then
        if (saving?.isActive != true) saving = scope.launch {
            delay(SAVE_MS)
            write()
        }
    }

    @Synchronized
    private fun write() {
        val server = server ?: return
        try {
            val temp = File(folder(), "walls.tmp")
            temp.writeText(JSONArray(_walls.value.map { it.toJson() }).toString())
            temp.renameTo(file(server))
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Not saved: ${e.javaClass.simpleName}")
        }
    }

    private fun changePicture(id: String, edit: (WallPicture) -> WallPicture?) = change { all ->
        all.map { wall -> if (wall.pictures.none { it.id == id }) wall else wall.copy(pictures = wall.pictures.mapNotNull { if (it.id == id) edit(it) else it }) }
    }

    private fun find(test: (WallPicture) -> Boolean): WallPicture? = _walls.value.firstNotNullOfOrNull { wall -> wall.pictures.firstOrNull(test) }
    fun ofJob(promptId: String): WallPicture? = if (promptId.isEmpty()) null else find { it.promptId == promptId }

    private fun saveChoice() {
        runCatching { File(folder(), CHOICE).writeText(JSONObject().put("across", _across.value).put("pictures", _pictures.value).toString()) }
    }

    fun setAcross(across: Int) {
        _across.value = across
        saveChoice()
    }

    fun showPictures(pictures: Boolean) {
        _pictures.value = pictures
        saveChoice()
    }

    // Making

    /**
     * Pictures of [prompt], made with [workflow]: the open wall goes on with them, or a [fresh] one begins. The part
     * they're in, which is the one that was being made if nothing has changed; null when the workflow would only make
     * one and the same picture.
     */
    fun make(prompt: String, negative: String, workflow: String, fresh: Boolean): WallPart? {
        fun plain(job: String) = runCatching { WallGraph.job(job, "", 0) }.getOrNull()
        val made = plain(workflow) ?: return null
        val wall = _walls.value.firstOrNull { it.id == _openId.value }.takeIf { !fresh }
        val last = wall?.parts?.last()
        if (last != null && last.prompt == prompt && runCatching { plain(workflow(last.id).readText()) }.getOrNull() == made) {
            wanted = maxOf(wanted, wall.pictures.size + AHEAD)
            setGoing(true)
            return last
        }
        val part = WallPart(FilmMaker.newId(), prompt, negative)
        workflow(part.id).writeText(workflow)
        if (wall == null || last == null) {
            change { listOf(PictureWall(part.id, listOf(part))) + it }
            show(part.id)
        } else {
            var dropped = emptyList<String>()
            change { all ->
                all.map { one ->
                    if (one.id != wall.id) return@map one
                    dropped = one.pictures.filter { it.making }.mapNotNull { it.promptId }
                    one.with(part).also { wanted = it.pictures.size + AHEAD }
                }
            }
            workflow(last.id).delete()
            // The new prompt needn't wait for them
            if (dropped.isNotEmpty()) scope.launch { VideoWatcher.cancelOnServer(dropped) }
        }
        setGoing(true)
        return part
    }

    fun show(id: String) {
        if (_openId.value != id) wanted = 0
        _openId.value = id
    }

    fun setGoing(going: Boolean) {
        _problem.value = null
        _going.value = going
        if (going) fill()
    }

    /** Whether the wall is on screen: nothing more is sent while it isn't. */
    fun watch(on: Boolean) {
        watched = on
        if (on) fill()
    }

    /** The open wall is to have [count] pictures; it never has to have fewer. */
    fun want(count: Int) {
        if (count <= wanted) return
        wanted = count
        fill()
    }

    private fun fill() {
        scope.launch {
            sending.withLock {
                while (true) {
                    val wall = _walls.value.firstOrNull { it.id == _openId.value } ?: return@withLock
                    if (!watched || !_going.value || _problem.value != null) return@withLock
                    if (wall.pictures.size >= wanted || _walls.value.sumOf { it.making } >= AT_ONCE) return@withLock
                    send(wall)
                }
            }
        }
    }

    private suspend fun send(wall: PictureWall) {
        val part = wall.parts.last().id
        val picture = WallPicture(FilmMaker.newId(), part)
        change { all -> all.map { if (it.id == wall.id && it.parts.last().id == part) it.copy(pictures = it.pictures + picture) else it } }
        val client = ConnectionManager.clientOrNull
        val job = runCatching { WallGraph.job(workflow(part).readText(), picture.id, Random.nextLong(0, MAX_SEED)) }.getOrNull()
        val (sent, error) = if (client == null || job == null) null to null else suspendCancellableCoroutine<Pair<String?, String?>> { c ->
            client.submitPrompt(job, false) { ok, promptId, message, _, _ -> if (c.isActive) c.resume(promptId.takeIf { ok && !it.isNullOrEmpty() } to message) }
        }
        // Its wall was deleted or went on with another prompt meanwhile
        if (find { it.id == picture.id } == null) return sent?.let { VideoWatcher.cancelOnServer(it) } ?: Unit
        if (sent == null) return fail(picture.id, error)
        changePicture(picture.id) { it.copy(promptId = sent) }
        if (synchronized(outputs) { early.remove(sent) }) finished(sent)
    }

    private fun fail(id: String, error: String?) {
        _problem.value = error?.ifBlank { null } ?: app.getString(R.string.wall_error)
        changePicture(id) { null }
    }

    // Following

    /** The jobs on the server, each with its prompt. */
    fun jobs(walls: List<PictureWall>): Map<String, String> =
        walls.flatMap { wall -> wall.pictures.filter { it.making }.mapNotNull { it.promptId }.map { it to wall.prompt } }.toMap()

    fun hasJobs(): Boolean = _walls.value.any { it.making > 0 }

    /** A message of the server's: [type] with its [data]. A picture takes a second, so nothing is asked that it tells by itself. */
    fun heard(type: String, data: JSONObject?) {
        if (data == null || !hasJobs()) return
        val job = data.optString("prompt_id").ifEmpty { return }
        when (type) {
            "executed" -> data.optJSONObject("output")?.let { output ->
                synchronized(outputs) {
                    if (outputs.size > 50) outputs.clear()
                    outputs.getOrPut(job) { JSONObject() }.put(data.optString("node"), output)
                }
            }
            "execution_success" -> if (ofJob(job) != null) scope.launch { finished(job) } else synchronized(outputs) {
                if (early.size > 50) early.clear()
                early.add(job)
            }
            "execution_error" -> ofJob(job)?.takeIf { it.making }?.let { fail(it.id, data.optString("exception_message").trim().take(400)) }
            "execution_interrupted" -> ofJob(job)?.takeIf { it.making }?.let { stopped(it) }
        }
    }

    /** Taken off the queue by hand: that's to say it's enough. */
    private fun stopped(picture: WallPicture) {
        _going.value = false
        changePicture(picture.id) { null }
    }

    private suspend fun finished(job: String) {
        val told = synchronized(outputs) { outputs.remove(job) }
        if (told == null || !take(job, told)) refresh()
    }

    /** The picture among what the job [job] has made ([made], by node); false when there's none. */
    private suspend fun take(job: String, made: JSONObject): Boolean {
        val picture = ofJob(job)?.takeIf { it.making } ?: return true
        val file = GenerationOutputs.parse(made, job).firstOrNull { !it.isVideo } ?: return false
        changePicture(picture.id) { it.copy(file = file.filename, folder = file.subfolder, type = file.type, time = System.currentTimeMillis()) }
        fill()
        // What it was made with is in the file; hundreds of jobs would only make the server's history slow to read
        ConnectionManager.clientOrNull?.let { client -> suspendCancellableCoroutine { c -> client.deleteHistoryItem(job) { if (c.isActive) c.resume(Unit) } } }
        return true
    }

    /** Asks the server about the jobs it hasn't told the end of, as when the app was away. */
    suspend fun refresh() = refreshing.withLock {
        val client = ConnectionManager.clientOrNull
        val out = _walls.value.flatMap { it.pictures }.filter { it.making && it.promptId != null }
        if (client == null || out.isEmpty()) return@withLock
        withContext(Dispatchers.IO) {
            val queue = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchQueue { if (c.isActive) c.resume(it) } } ?: return@withContext
            val busy = listOf("queue_running", "queue_pending").flatMap { key ->
                queue.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONArray(it)?.optString(1) } }.orEmpty()
            }.toSet()
            for (picture in out) {
                val job = picture.promptId ?: continue
                if (job in busy) continue
                val history = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchHistory(job) { if (c.isActive) c.resume(it) } } ?: continue
                val entry = history.optJSONObject(job)
                if (entry != null && take(job, entry.optJSONObject("outputs") ?: JSONObject())) continue
                // The server may have told of its end while it was asked
                if (find { it.id == picture.id }?.making != true) continue
                val error = VideoWatcher.errorOf(entry?.optJSONObject("status")?.optJSONArray("messages"))
                if (entry == null || error == null && entry.optJSONObject("status")?.optString("status_str") == "error") stopped(picture)
                else fail(picture.id, error)
            }
        }
    }

    // Keeping and deleting

    private fun WallPicture.inGallery() = GalleryItem(promptId.orEmpty(), file.orEmpty(), folder, type, isVideo = false, time = time)

    /** Those of [server] that are to be in the Gallery as well. */
    fun kept(server: String): List<GalleryItem> =
        if (server != this.server) emptyList() else _walls.value.flatMap { it.pictures }.filter { it.kept && !it.making }.map { it.inGallery() }

    /** Puts the picture of [job] in the Gallery, or takes it out again; whether it's in there now. */
    fun keep(job: String): Boolean {
        val picture = ofJob(job)?.takeIf { !it.making } ?: return false
        val kept = !picture.kept
        changePicture(picture.id) { it.copy(kept = kept) }
        val server = server ?: return kept
        scope.launch {
            val others = KeptGallery.load(app, server).filter { it.promptId != job }
            KeptGallery.save(app, server, if (kept) others + picture.inGallery() else others)
            GalleryRepository.getInstance().refresh()
        }
        return kept
    }

    /** The jobs [jobs] were deleted, here or in the Gallery. */
    fun forget(jobs: Set<String>) {
        if (_walls.value.none { wall -> wall.pictures.any { it.promptId in jobs } }) return
        change { all -> all.map { wall -> wall.copy(pictures = wall.pictures.filter { it.making || it.promptId !in jobs }).tidy() } }
    }

    /** Takes the wall [id] away, here; its files stay on the server, and those kept in the Gallery. */
    fun remove(id: String) {
        val wall = _walls.value.firstOrNull { it.id == id } ?: return
        change { all -> all.filter { it.id != id } }
        if (_openId.value == id) {
            wanted = 0
            _openId.value = _walls.value.firstOrNull()?.id
        }
        workflow(wall.parts.last().id).delete()
        scope.launch { wall.pictures.filter { it.making }.mapNotNull { it.promptId }.ifEmpty { null }?.let { VideoWatcher.cancelOnServer(it) } }
    }
}

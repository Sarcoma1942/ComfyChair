package sh.hnet.comfychair.util

import android.content.Context
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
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
    /** How large the pictures are at first, in megapixels; 0 for in full straight away. SDXL gets bodies and faces wrong below these */
    val SIZES = listOf(0.4, 0.25, 0.0)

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
    private val _size = MutableStateFlow(SIZES.first())
    /** One of [SIZES] */
    val size: StateFlow<Double> = _size.asStateFlow()
    private val _replaced = MutableSharedFlow<Pair<String, WallPicture>>(extraBufferCapacity = 16)
    /** Small pictures that are there in full now, with the job each was made by when it was small */
    val replaced: SharedFlow<Pair<String, WallPicture>> = _replaced.asSharedFlow()
    /** The same, small job to full one: what's on screen may still know a picture by the first */
    private val followed = ConcurrentHashMap<String, String>()
    /** What the Previews tab can show */
    enum class Page { CLIPS, PICTURES, ANGLES }
    private val _page = MutableStateFlow(Page.CLIPS)
    /** Where the Previews tab was last left */
    val page: StateFlow<Page> = _page.asStateFlow()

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
                // Up to build 364 there were only the first two
                _page.value = Page.entries.firstOrNull { it.name == o.optString("page") } ?: if (o.optBoolean("pictures")) Page.PICTURES else Page.CLIPS
                _size.value = o.optDouble("size", SIZES.first()).takeIf { it in SIZES } ?: SIZES.first()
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
                .map { wall -> wall.copy(pictures = wall.pictures.filter { !it.making || it.promptId != null }.map { if (it.fullJob == "") it.copy(fullJob = null) else it }) }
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
    /** What the part [part] is made with: its small pictures may be wanted in full at any time */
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
    /** The picture the job [promptId] made or makes, small or in full. */
    fun ofJob(promptId: String): WallPicture? =
        if (promptId.isEmpty()) null else (followed[promptId] ?: promptId).let { job -> find { it.promptId == job || it.fullJob == job } }
    private fun waiting(job: String): WallPicture? = find { it.waitsFor == job }

    private fun saveChoice() {
        runCatching { File(folder(), CHOICE).writeText(JSONObject().put("across", _across.value).put("page", _page.value.name).put("size", _size.value).toString()) }
    }

    fun setAcross(across: Int) {
        _across.value = across
        saveChoice()
    }

    /** For the pictures from now on. */
    fun setSize(size: Double) {
        _size.value = size
        saveChoice()
    }

    fun open(page: Page) {
        _page.value = page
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
                    one.with(part).also { wanted = it.pictures.size + AHEAD }.also { dropWorkflows(one, it) }
                }
            }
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
        val id = FilmMaker.newId()
        val seed = Random.nextLong(0, MAX_SEED)
        val whole = runCatching { workflow(part).readText() }.getOrNull()
        val size = _size.value
        // Where it can't be made small it's made in full
        val small = if (whole == null || size == 0.0) null else runCatching { WallGraph.small(whole, id, seed, size) }.getOrNull()
        val picture = WallPicture(id, part, small = small != null, seed = seed)
        change { all -> all.map { if (it.id == wall.id && it.parts.last().id == part) it.copy(pictures = it.pictures + picture) else it } }
        val (sent, error) = submit(small ?: whole?.let { runCatching { WallGraph.job(it, id, seed) }.getOrNull() }, front = false)
        // Its wall was deleted or went on with another prompt meanwhile
        if (find { it.id == picture.id } == null) return sent?.let { VideoWatcher.cancelOnServer(it) } ?: Unit
        if (sent == null) return fail(picture.id, error)
        changePicture(picture.id) { it.copy(promptId = sent) }
        if (synchronized(outputs) { early.remove(sent) }) finished(sent)
    }

    private suspend fun submit(job: String?, front: Boolean): Pair<String?, String?> {
        val client = ConnectionManager.clientOrNull
        if (client == null || job == null) return null to null
        return suspendCancellableCoroutine { c ->
            client.submitPrompt(job, front) { ok, promptId, message, _, _ -> if (c.isActive) c.resume(promptId.takeIf { ok && !it.isNullOrEmpty() } to message) }
        }
    }

    /** Has the small picture [id] made in full, before anything else of the wall. */
    fun grow(id: String) {
        var began: WallPicture? = null
        changePicture(id) { if (it.small && !it.making && !it.growing) it.copy(fullJob = "").also { one -> began = one } else it }
        val picture = began ?: return
        scope.launch {
            val job = runCatching { WallGraph.full(workflow(picture.part).readText(), picture.file.orEmpty(), "${picture.id}_full", picture.seed) }.getOrNull()
            val (sent, error) = submit(job, front = true)
            when {
                find { it.id == id } == null -> sent?.let { VideoWatcher.cancelOnServer(it) }
                sent == null -> fail(id, error)
                else -> {
                    changePicture(id) { it.copy(fullJob = sent) }
                    if (synchronized(outputs) { early.remove(sent) }) finished(sent)
                }
            }
        }
    }

    private fun fail(id: String, error: String?) {
        val why = error?.ifBlank { null } ?: app.getString(R.string.wall_error)
        // The small one is still there, and the wall can go on
        if (find { it.id == id }?.growing == true) {
            changePicture(id) { it.copy(fullJob = null, kept = false) }
            AppErrors.report(why)
            return
        }
        _problem.value = why
        changePicture(id) { null }
    }

    /** The workflows of parts that are in [was] but not in [now]. */
    private fun dropWorkflows(was: PictureWall, now: PictureWall?) {
        val left = now?.parts?.map { it.id }.orEmpty().toSet()
        was.parts.filter { it.id !in left }.forEach { workflow(it.id).delete() }
    }

    // Following

    /** The jobs on the server, each with its prompt. */
    fun jobs(walls: List<PictureWall>): Map<String, String> =
        walls.flatMap { wall -> wall.pictures.mapNotNull { one -> one.waitsFor?.let { it to (wall.parts.firstOrNull { it.id == one.part } ?: wall.parts.last()).prompt } } }.toMap()

    fun hasJobs(): Boolean = _walls.value.any { wall -> wall.pictures.any { it.making || it.growing } }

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
            "execution_success" -> if (waiting(job) != null) scope.launch { finished(job) } else synchronized(outputs) {
                if (early.size > 50) early.clear()
                early.add(job)
            }
            "execution_error" -> waiting(job)?.let { fail(it.id, data.optString("exception_message").trim().take(400)) }
            "execution_interrupted" -> waiting(job)?.let { stopped(it) }
        }
    }

    /** Taken off the queue by hand: that's to say it's enough. */
    private fun stopped(picture: WallPicture) {
        if (picture.growing) return changePicture(picture.id) { it.copy(fullJob = null, kept = false) }
        _going.value = false
        changePicture(picture.id) { null }
    }

    private suspend fun finished(job: String) {
        val told = synchronized(outputs) { outputs.remove(job) }
        if (told == null || !take(job, told)) refresh()
    }

    /** The picture among what the job [job] has made ([made], by node); false when there's none. */
    private suspend fun take(job: String, made: JSONObject): Boolean =
        GenerationOutputs.parse(made, job).firstOrNull { !it.isVideo }?.let { take(job, it.filename, it.subfolder, it.type) } ?: (waiting(job) == null)

    private suspend fun take(job: String, name: String, subfolder: String, type: String): Boolean {
        val picture = waiting(job) ?: return true
        fun WallPicture.there() = copy(file = name, folder = subfolder, type = type, time = System.currentTimeMillis())
        if (picture.growing) {
            var full: WallPicture? = null
            changePicture(picture.id) { it.there().copy(promptId = job, small = false, fullJob = null).also { one -> full = one } }
            full?.let {
                followed[picture.promptId.orEmpty()] = job
                _replaced.tryEmit(picture.promptId.orEmpty() to it)
                if (it.kept) showInGallery(it)
            }
        } else {
            changePicture(picture.id) { it.there() }
            fill()
        }
        // What it was made with is in the file; hundreds of jobs would only make the server's history slow to read
        ConnectionManager.clientOrNull?.let { client -> suspendCancellableCoroutine { c -> client.deleteHistoryItem(job) { if (c.isActive) c.resume(Unit) } } }
        return true
    }

    /** Asks the server about the jobs it hasn't told the end of, as when the app was away. */
    suspend fun refresh() = refreshing.withLock {
        val client = ConnectionManager.clientOrNull
        val out = _walls.value.flatMap { it.pictures }.filter { it.waitsFor != null }
        if (client == null || out.isEmpty()) return@withLock
        withContext(Dispatchers.IO) {
            val queue = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchQueue { if (c.isActive) c.resume(it) } } ?: return@withContext
            val busy = listOf("queue_running", "queue_pending").flatMap { key ->
                queue.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONArray(it)?.optString(1) } }.orEmpty()
            }.toSet()
            for (picture in out) {
                val job = picture.waitsFor ?: continue
                if (job in busy) continue
                val history = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchHistory(job) { if (c.isActive) c.resume(it) } } ?: continue
                val entry = history.optJSONObject(job)
                if (entry != null && take(job, entry.optJSONObject("outputs") ?: JSONObject())) continue
                // The server may have told of its end while it was asked
                if (waiting(job) == null) continue
                if (entry == null) {
                    // Done and off the history before the app could write it down, as when it was closed right then
                    val name = "${picture.id}${if (picture.growing) "_full" else ""}_00001_.png"
                    val there = suspendCancellableCoroutine<Boolean> { c -> client.fetchRawBytes(name, WallGraph.FOLDER) { bytes, _ -> if (c.isActive) c.resume(bytes != null && bytes.isNotEmpty()) } }
                    if (there) { take(job, name, WallGraph.FOLDER, "output"); continue }
                }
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
        if (server != this.server) emptyList() else _walls.value.flatMap { it.pictures }.filter { it.kept && !it.making && !it.small }.map { it.inGallery() }

    /** Puts the picture of [job] in the Gallery, or takes it out again; whether it's in there now. */
    fun keep(job: String): Boolean {
        val picture = ofJob(job)?.takeIf { !it.making } ?: return false
        val kept = !picture.kept
        changePicture(picture.id) { it.copy(kept = kept) }
        // What goes there is the one in full
        if (picture.small) { if (kept) grow(picture.id) }
        else showInGallery(picture.copy(kept = kept))
        return kept
    }

    private fun showInGallery(picture: WallPicture) {
        val server = server ?: return
        scope.launch {
            val others = KeptGallery.load(app, server).filter { it.promptId != picture.promptId }
            KeptGallery.save(app, server, if (picture.kept) others + picture.inGallery() else others)
            GalleryRepository.getInstance().refresh()
        }
    }

    /** The jobs [jobs] were deleted, here or in the Gallery. */
    fun forget(jobs: Set<String>) {
        val gone = jobs + jobs.mapNotNull { followed[it] }
        val making = _walls.value.flatMap { it.pictures }.filter { it.promptId in gone }.ifEmpty { return }.mapNotNull { it.waitsFor }
        change { all ->
            all.map { wall -> wall.copy(pictures = wall.pictures.filter { it.making || it.promptId !in gone }).tidy().also { dropWorkflows(wall, it) } }
        }
        if (making.isNotEmpty()) scope.launch { VideoWatcher.cancelOnServer(making) }
    }

    /** Takes the wall [id] away, here; its files stay on the server, and those kept in the Gallery. */
    fun remove(id: String) {
        val wall = _walls.value.firstOrNull { it.id == id } ?: return
        change { all -> all.filter { it.id != id } }
        if (_openId.value == id) {
            wanted = 0
            _openId.value = _walls.value.firstOrNull()?.id
        }
        dropWorkflows(wall, null)
        scope.launch { wall.pictures.mapNotNull { it.waitsFor }.ifEmpty { null }?.let { VideoWatcher.cancelOnServer(it) } }
    }
}

package sh.hnet.comfychair.util

import android.content.Context
import java.io.File
import kotlin.coroutines.resume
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
import sh.hnet.comfychair.R
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.PictureTest
import sh.hnet.comfychair.model.TestPicture
import sh.hnet.comfychair.model.WallGraph
import sh.hnet.comfychair.repository.GalleryRepository
import sh.hnet.comfychair.storage.KeptGallery
import sh.hnet.comfychair.viewmodel.GalleryItem

/**
 * The tests with pictures: the same one with one LoRA and another. Like those of a wall they stay on the server, in the
 * same folder; what's kept here is which there are, for each server.
 */
object PictureTester {
    const val DIR = "picture_tests"
    private const val CHOICE = "choice.json"
    private const val TAG = "PictureTester"
    private const val MAX_SEED = 999_999_999_999

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _tests = MutableStateFlow<List<PictureTest>>(emptyList())
    /** Those of the server connected to, the newest first */
    val tests: StateFlow<List<PictureTest>> = _tests.asStateFlow()
    private val _openId = MutableStateFlow<String?>(null)
    val openId: StateFlow<String?> = _openId.asStateFlow()
    private val _across = MutableStateFlow(3)
    val across: StateFlow<Int> = _across.asStateFlow()
    private val _pictures = MutableStateFlow(false)
    /** Whether the Test tab was last left on the pictures */
    val pictures: StateFlow<Boolean> = _pictures.asStateFlow()

    private lateinit var app: Context
    private var server: String? = null
    private val sending = Mutex()
    private val refreshing = Mutex()

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (!::app.isInitialized) {
            app = context.applicationContext
            runCatching { File(folder(), CHOICE).takeIf { it.exists() }?.let { JSONObject(it.readText()) } }.getOrNull()?.let { o ->
                _across.value = o.optInt("across", 3).coerceIn(WallMaker.ACROSS.first(), WallMaker.ACROSS.last())
                _pictures.value = o.optBoolean("pictures")
            }
        }
        val now = ConnectionManager.currentServerId
        if (now == null || now == server) return
        server = now
        _tests.value = try {
            val saved = file(now).takeIf { it.exists() }?.let { JSONArray(it.readText()) } ?: JSONArray()
            // What hadn't been sent when the app ended isn't on its way
            (0 until saved.length()).map { PictureTest.fromJson(saved.getJSONObject(it)) }.map { test ->
                test.copy(pictures = test.pictures.map { if (it.making && it.promptId == null) it.copy(error = app.getString(R.string.test_not_sent)) else it })
            }
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Not read: ${e.javaClass.simpleName}")
            emptyList()
        }
        _openId.value = _tests.value.firstOrNull()?.id
    }

    private fun folder() = File(app.filesDir, DIR).apply { mkdirs() }
    private fun file(server: String) = File(folder(), "${server.replace(Regex("[^A-Za-z0-9_-]"), "_")}.json")
    /** What the pictures of the test [id] are made with, one workflow for each of its names */
    private fun workflows(id: String) = File(folder(), "$id.jobs.json")

    @Synchronized
    private fun change(edit: (List<PictureTest>) -> List<PictureTest>) {
        _tests.value = edit(_tests.value)
        val server = server ?: return
        try {
            val temp = File(folder(), "tests.tmp")
            temp.writeText(JSONArray(_tests.value.map { it.toJson() }).toString())
            temp.renameTo(file(server))
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Not saved: ${e.javaClass.simpleName}")
        }
    }

    private fun changePicture(id: String, edit: (TestPicture) -> TestPicture?) = change { all ->
        all.map { test -> if (test.pictures.none { it.id == id }) test else test.copy(pictures = test.pictures.mapNotNull { if (it.id == id) edit(it) else it }) }
    }

    private fun find(id: String): TestPicture? = _tests.value.firstNotNullOfOrNull { test -> test.pictures.firstOrNull { it.id == id } }
    fun ofJob(promptId: String): TestPicture? = if (promptId.isEmpty()) null else _tests.value.firstNotNullOfOrNull { test -> test.pictures.firstOrNull { it.promptId == promptId } }

    /** What sets the picture of the job [promptId] apart from the others of its test; null when it's of none. */
    fun nameOf(promptId: String): String? {
        val picture = ofJob(promptId) ?: return null
        val test = _tests.value.firstOrNull { picture in it.pictures } ?: return null
        val name = test.nameOf(picture)
        // By strength they're all of the one the test is called after
        return if (test.loras.getOrNull(picture.source) != null && test.names.size > 2 && test.loras.filterNotNull().distinctBy { it.name }.size == 1) "${test.title} $name" else name
    }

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

    fun show(id: String) {
        _openId.value = id
    }

    // Making

    /** Makes the pictures of [test], each of its names with the workflow at its place. False when they have no seed to share. */
    fun start(test: PictureTest, workflows: List<String>): Boolean {
        if (workflows.any { runCatching { WallGraph.job(it, "", 0) }.getOrNull() == null }) return false
        workflows(test.id).writeText(JSONArray(workflows).toString())
        change { listOf(test) + it }
        show(test.id)
        more(test.id)
        return true
    }

    /** Another round of the test [id], with a seed of its own. */
    fun more(id: String) {
        val round = _tests.value.firstOrNull { it.id == id }?.round(Random.nextLong(0, MAX_SEED), FilmMaker::newId) ?: return
        change { all -> all.map { if (it.id == id) it.copy(pictures = it.pictures + round) else it } }
        send(id, round)
    }

    /** The picture [id] went wrong: the same once more. */
    fun again(id: String) {
        val test = _tests.value.firstOrNull { test -> test.pictures.any { it.id == id } } ?: return
        changePicture(id) { it.copy(error = null, promptId = null) }
        send(test.id, listOfNotNull(find(id)))
    }

    private fun send(id: String, pictures: List<TestPicture>) {
        scope.launch {
            sending.withLock {
                val jobs = runCatching { JSONArray(workflows(id).readText()) }.getOrNull()
                for (picture in pictures) {
                    val client = ConnectionManager.clientOrNull
                    val job = runCatching { WallGraph.job(jobs!!.getString(picture.source), picture.id, picture.seed) }.getOrNull()
                    // Deleted meanwhile
                    if (find(picture.id) == null) continue
                    val (sent, error) = if (client == null || job == null) null to null else suspendCancellableCoroutine<Pair<String?, String?>> { c ->
                        client.submitPrompt(job, false) { ok, promptId, message, _, _ -> if (c.isActive) c.resume(promptId.takeIf { ok && !it.isNullOrEmpty() } to message) }
                    }
                    when {
                        sent == null -> changePicture(picture.id) { it.copy(error = error?.ifBlank { null } ?: app.getString(R.string.test_not_sent)) }
                        find(picture.id) == null -> VideoWatcher.cancelOnServer(sent)
                        else -> changePicture(picture.id) { it.copy(promptId = sent) }
                    }
                }
            }
            // The first may have been done before its job was noted
            refresh()
        }
    }

    // Following

    private fun out(tests: List<PictureTest>) = tests.flatMap { it.pictures }.filter { it.making && it.promptId != null }

    /** The jobs on the server, each with what its test is called. */
    fun jobs(tests: List<PictureTest>): Map<String, String> = tests.flatMap { test -> out(listOf(test)).map { it.promptId.orEmpty() to test.title } }.toMap()

    fun hasJobs(): Boolean = out(_tests.value).isNotEmpty()

    /** A message of the server's: [type] with its [data]. */
    fun heard(type: String, data: JSONObject?) {
        if (type != "execution_success" && type != "execution_error" && type != "execution_interrupted") return
        if (ofJob(data?.optString("prompt_id").orEmpty())?.making == true) scope.launch { refresh() }
    }

    /** Asks the server about the jobs that aren't done yet. */
    suspend fun refresh() = refreshing.withLock {
        val client = ConnectionManager.clientOrNull
        val out = out(_tests.value)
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
                val made = GenerationOutputs.parse(entry?.optJSONObject("outputs") ?: JSONObject(), job).firstOrNull { !it.isVideo }
                if (made == null) {
                    val error = VideoWatcher.errorOf(entry?.optJSONObject("status")?.optJSONArray("messages")) ?: app.getString(R.string.wall_error)
                    changePicture(picture.id) { it.copy(error = error, promptId = null) }
                    continue
                }
                changePicture(picture.id) { it.copy(file = made.filename, folder = made.subfolder, type = made.type, time = System.currentTimeMillis()) }
                // What it was made with is in the file; the server's history is for the Gallery, which doesn't show these
                suspendCancellableCoroutine { c -> client.deleteHistoryItem(job) { if (c.isActive) c.resume(Unit) } }
            }
        }
    }

    // Keeping and deleting

    private fun TestPicture.inGallery() = GalleryItem(promptId.orEmpty(), file.orEmpty(), folder, type, isVideo = false, time = time)

    /** Those of [server] that are to be in the Gallery as well. */
    fun kept(server: String): List<GalleryItem> =
        if (server != this.server) emptyList() else _tests.value.flatMap { it.pictures }.filter { it.kept && it.ready }.map { it.inGallery() }

    /** Puts the picture of [job] in the Gallery, or takes it out again; whether it's in there now. */
    fun keep(job: String): Boolean {
        val picture = ofJob(job)?.takeIf { it.ready } ?: return false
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
        if (_tests.value.none { test -> test.pictures.any { it.promptId in jobs } }) return
        change { all -> all.map { test -> test.copy(pictures = test.pictures.filter { it.promptId == null || it.promptId !in jobs }) } }
    }

    /** Takes the picture [id] away, here; its file stays on the server. */
    fun removePicture(id: String) {
        val job = find(id)?.takeIf { it.making }?.promptId
        changePicture(id) { null }
        if (job != null) scope.launch { VideoWatcher.cancelOnServer(job) }
    }

    /** Takes the test [id] away, here; its files stay on the server, and those kept in the Gallery. */
    fun remove(id: String) {
        val test = _tests.value.firstOrNull { it.id == id } ?: return
        change { all -> all.filter { it.id != id } }
        if (_openId.value == id) _openId.value = _tests.value.firstOrNull()?.id
        workflows(id).delete()
        scope.launch { out(listOf(test)).mapNotNull { it.promptId }.ifEmpty { null }?.let { VideoWatcher.cancelOnServer(it) } }
    }
}

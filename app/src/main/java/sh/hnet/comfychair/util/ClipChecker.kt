package sh.hnet.comfychair.util

import android.content.Context
import java.io.File
import java.util.UUID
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
import org.json.JSONObject
import sh.hnet.comfychair.ComfyUIClient
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.Board
import sh.hnet.comfychair.model.CheckPlan
import sh.hnet.comfychair.model.CheckPoint
import sh.hnet.comfychair.model.ClipCheck
import sh.hnet.comfychair.model.Scene
import sh.hnet.comfychair.model.WatchPlan
import sh.hnet.comfychair.storage.FilmStorage
import sh.hnet.comfychair.storage.GalleryTags
import sh.hnet.comfychair.storage.PeopleStorage
import sh.hnet.comfychair.viewmodel.SourceUploads

/**
 * The checks of films' clips: the model that watches videos looks at each and says what isn't as it was meant to be.
 * New clips are looked at in the job that makes them, so the answers are there in the morning; others when asked. A
 * check is kept by its clip's name (its take's id), which it keeps when it goes into a film.
 */
object ClipChecker {
    const val DIR = "clip_checks"
    private const val FILE = "checks.json"
    private const val TAG = "ClipChecker"
    private const val MAX_PICTURES = 4

    /** A clip to be checked: [board] tells what it was made with. */
    class Clip(val key: String, val file: File, val board: suspend () -> Board)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _checks = MutableStateFlow<Map<String, ClipCheck>>(emptyMap())
    val checks: StateFlow<Map<String, ClipCheck>> = _checks.asStateFlow()
    private val _automatic = MutableStateFlow(true)
    /** New clips are checked by themselves */
    val automatic: StateFlow<Boolean> = _automatic.asStateFlow()

    private lateinit var app: Context
    private val sending = Mutex()
    private val refreshing = Mutex()

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (::app.isInitialized) return
        val application = context.applicationContext
        VideoWatcher.ensureLoaded(application)
        FilmMaker.ensureLoaded(application)
        app = application
        try {
            val o = File(folder(), FILE).takeIf { it.exists() }?.let { JSONObject(it.readText()) } ?: return
            _automatic.value = o.optBoolean("automatic", true)
            val saved = o.optJSONObject("checks") ?: return
            // Those of clips that are gone go too
            val clips = FilmMaker.boards.value.flatMap { it.scenes }.flatMap { scene -> (scene.takes + listOfNotNull(scene.making)).map { it.id } }.toSet() +
                FilmStorage(app).films().flatMap { it.clips }.map { it.substringBeforeLast('.') }
            _checks.value = saved.keys().asSequence().filter { it in clips }.associateWith { ClipCheck.fromJson(saved.getJSONObject(it)) }
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Not read: ${e.javaClass.simpleName}")
        }
    }

    private fun folder() = File(app.filesDir, DIR).apply { mkdirs() }

    @Synchronized
    private fun change(edit: (Map<String, ClipCheck>) -> Map<String, ClipCheck>) {
        _checks.value = edit(_checks.value)
        save()
    }

    private fun save() {
        val all = JSONObject()
        _checks.value.forEach { (key, check) -> all.put(key, check.toJson()) }
        try {
            val temp = File(folder(), "$FILE.tmp")
            temp.writeText(JSONObject().put("automatic", _automatic.value).put("checks", all).toString())
            temp.renameTo(File(folder(), FILE))
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Not saved: ${e.javaClass.simpleName}")
        }
    }

    @Synchronized
    fun setAutomatic(on: Boolean) {
        _automatic.value = on
        save()
    }

    /** The user finds nothing wrong with the clip [key]. */
    fun fine(key: String) = change { all -> all[key]?.let { all + (key to it.copy(fine = true)) } ?: all }

    /** What to look for in a clip made with [board]. */
    fun points(board: Board): List<CheckPoint> {
        val people = PeopleStorage(app).people().associateBy { it.id }
        val known = board.people.mapNotNull { card -> people[card.personId]?.let { card.id to it } }.toMap()
        return CheckPlan.points(board, known.mapValues { it.value.description }, known.mapValues { it.value.wardrobe })
    }

    // Asking

    /** The checks in a job that makes clips have been sent with it. */
    fun sent(asked: Map<String, ClipCheck>, promptId: String) = change { it + asked.mapValues { (_, check) -> check.copy(promptId = promptId) } }

    /** What the clip [clip] of [film] was made with: as it was kept, or as far as the file itself tells. */
    suspend fun boardOf(film: FilmStorage.Film, clip: String, file: File): Board =
        film.scenes[clip]?.let { runCatching { Scene.fromJson(JSONObject(it)) }.getOrNull() }?.board ?: FilmMaker.boardOf(GalleryTags.ofFile(app, file))

    /** Has [clips] looked at, one after another. */
    fun check(clips: List<Clip>) {
        // Marked at once, so another tap doesn't send them twice
        val chosen = clips.filter { _checks.value[it.key]?.busy != true }
        if (chosen.isEmpty()) return
        change { all -> all + chosen.associate { it.key to ClipCheck(emptyList()) } }
        scope.launch {
            sending.withLock {
                val model = VideoWatcher.readyModel()
                val client = ConnectionManager.clientOrNull
                // It has been said what's missing
                if (model == null || client == null) return@withLock change { all -> all - chosen.map { it.key }.toSet() }
                for (clip in chosen) {
                    val sent = try {
                        send(client, model, clip)
                    } catch (e: Exception) {
                        DebugLogger.w(TAG, "Not sent: ${e.javaClass.simpleName}")
                        null
                    }
                    change { it + (clip.key to (sent ?: ClipCheck(emptyList(), failed = true))) }
                }
            }
        }
    }

    private suspend fun send(client: ComfyUIClient, model: String, clip: Clip): ClipCheck? {
        val board = clip.board()
        val points = points(board)
        val storage = PeopleStorage(app)
        val people = storage.people().associateBy { it.id }
        val names = CheckPlan.names(board)
        val pictures = board.people.mapIndexedNotNull { i, card ->
            val person = people[card.personId] ?: return@mapIndexedNotNull null
            val photo = card.photos.firstOrNull { it in person.photos } ?: person.photos.firstOrNull() ?: return@mapIndexedNotNull null
            names[i] to storage.photoFile(person, photo)
        }.filter { it.second.exists() }.take(MAX_PICTURES).map { (name, file) ->
            val png = file.extension.lowercase() !in listOf("jpg", "jpeg")
            name to (SourceUploads.bytes(client, "check", file.readBytes(), if (png) "png" else "jpg", if (png) "image/png" else "image/jpeg").filename ?: return null)
        }
        val video = SourceUploads.bytes(client, "check", clip.file.readBytes(), "mp4", "video/mp4").filename ?: return null
        val (frames, fps) = VideoWatcher.framesOf(clip.file)
        val pieces = CheckPlan.pieces(frames, fps)
        val file = UUID.randomUUID().toString()
        val job = CheckPlan.workflow(video, model, pieces, pictures.map { it.second }, CheckPlan.question(points, pieces.size, pictures.map { it.first }), file, Random.nextLong(0, Int.MAX_VALUE.toLong()))
        val promptId = suspendCancellableCoroutine<String?> { c ->
            client.submitPrompt(job) { ok, promptId, _, _, _ -> if (c.isActive) c.resume(promptId.takeIf { ok }) }
        }
        return if (promptId.isNullOrEmpty()) null else ClipCheck(points, promptId, file)
    }

    fun hasJobs(): Boolean = _checks.value.values.any { it.busy && it.promptId != null }

    /** Asks the server how the checks are getting on, and brings back the answers. */
    suspend fun refresh() = refreshing.withLock {
        val out = _checks.value.filterValues { it.busy && it.promptId != null }
        val client = ConnectionManager.clientOrNull
        if (out.isEmpty() || client == null) return@withLock
        withContext(Dispatchers.IO) {
            val queue = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchQueue { if (c.isActive) c.resume(it) } } ?: return@withContext
            val busy = listOf("queue_running", "queue_pending").flatMap { key ->
                queue.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONArray(it)?.optString(1) } }.orEmpty()
            }.toSet()
            for ((key, check) in out) {
                if (check.promptId in busy) continue
                val answer = suspendCancellableCoroutine<ByteArray?> { c ->
                    client.fetchRawBytes(WatchPlan.notesFile(check.file), CheckPlan.FOLDER, "output") { b, _ -> if (c.isActive) c.resume(b) }
                }?.toString(Charsets.UTF_8)
                val read = answer?.let { CheckPlan.read(it, check.points) }
                // The queue answered but the file didn't: only a server that still answers can say it isn't there
                if (answer == null && client.getText("/queue", 64L * 1024 * 1024) !is ComfyUIClient.TextResult.Ok) continue
                change { all ->
                    // Asked again meanwhile
                    if (all[key]?.file != check.file) all
                    else all + (key to if (read != null) check.copy(points = read, promptId = null, done = true) else check.copy(promptId = null, failed = true))
                }
            }
        }
    }
}

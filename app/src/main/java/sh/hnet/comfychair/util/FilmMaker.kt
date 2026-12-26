package sh.hnet.comfychair.util

import android.content.Context
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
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
import sh.hnet.comfychair.model.FilmGraph
import sh.hnet.comfychair.model.Scene
import sh.hnet.comfychair.model.SceneTake
import sh.hnet.comfychair.model.SceneTry
import sh.hnet.comfychair.model.Storyboard
import sh.hnet.comfychair.storage.StoryboardStorage

/**
 * The storyboards, and the making of their films: the scenes' jobs on the server are followed, each clip is brought here
 * as soon as it's done, and once all are here they're joined. The jobs need nothing from the phone, so it can be off
 * meanwhile: the clips wait on the server under names of their own.
 */
object FilmMaker {
    private const val TAG = "FilmMaker"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _boards = MutableStateFlow<List<Storyboard>>(emptyList())
    val boards: StateFlow<List<Storyboard>> = _boards.asStateFlow()
    private val _openId = MutableStateFlow("")
    val openId: StateFlow<String> = _openId.asStateFlow()

    private lateinit var app: Context
    private lateinit var storage: StoryboardStorage
    private val refreshing = Mutex()
    private val writing = Any()

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (::storage.isInitialized) return
        app = context.applicationContext
        val store = StoryboardStorage(app)
        val saved = store.load()
        _boards.value = saved.boards.filter { it.scenes.isNotEmpty() }
        storage = store
        val open = saved.boards.firstOrNull { it.id == saved.openId } ?: _boards.value.firstOrNull()
        if (open != null) _openId.value = open.id else add()
        // A film put off while another was being joined
        scope.launch { FilmJoiner.current.collect { if (it == null) nextJoin() } }
    }

    fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(16)

    fun clip(take: SceneTake): File = storage.clip(take.id)

    fun clip(takeId: String): File = storage.clip(takeId)

    /** When the clip of the take [id] came in */
    fun clipTime(id: String): Long = storage.clip(id).lastModified()

    fun end(take: SceneTake): File = storage.end(take.id)

    fun film(board: Storyboard): File = storage.film(board.id)

    /** The storyboard shown. */
    fun open(): Storyboard = _boards.value.let { boards -> boards.firstOrNull { it.id == _openId.value } ?: boards.first() }

    private fun change(edit: (List<Storyboard>) -> List<Storyboard>) = synchronized(writing) {
        _boards.value = edit(_boards.value)
        storage.save(_boards.value, _openId.value)
    }

    fun changeBoard(id: String, edit: (Storyboard) -> Storyboard) = change { list -> list.map { if (it.id == id) edit(it) else it } }

    fun changeScene(sceneId: String, edit: (Scene) -> Scene) = change { list ->
        list.map { board -> if (board.scenes.any { it.id == sceneId }) board.with(sceneId, edit) else board }
    }

    /** A new storyboard with one empty scene, or [scenes]; returns its id. */
    fun add(title: String = "", scenes: List<Scene> = listOf(Scene(newId())), show: Boolean = true): String {
        val names = _boards.value.map { it.name }.toSet()
        val name = title.ifBlank { generateSequence(1) { it + 1 }.map { app.getString(R.string.story_name, it) }.first { it !in names } }
        val board = Storyboard(newId(), name, scenes)
        change { it + board }
        if (show) show(board.id)
        return board.id
    }

    fun show(id: String) = synchronized(writing) {
        _openId.value = id
        storage.save(_boards.value, id)
    }

    /** Takes the storyboard [id] away; another one is shown, a new one if it was the last. */
    fun remove(id: String) {
        stop(id)
        if (_openId.value == id) _boards.value.firstOrNull { it.id != id }?.let { show(it.id) } ?: add()
        change { list -> list.filterNot { it.id == id } }
    }

    // Making

    /** Whether the server can carry a scene on; null when it doesn't say. */
    suspend fun canCarryOn(client: ComfyUIClient): Boolean? {
        val answer = client.getText("/object_info/${FilmGraph.GUIDE_NODE}", 1024L * 1024)
        return when {
            answer is ComfyUIClient.TextResult.HttpError && answer.code == 404 -> false
            answer !is ComfyUIClient.TextResult.Ok -> null
            // An unknown node's answer is an empty object
            else -> "\"frame_idx\"" in answer.text
        }
    }

    /** The scenes are being got ready to send: no other tap sends them again. */
    fun prepare(boardId: String, takes: Map<String, SceneTake>) = changeBoard(boardId) { board ->
        board.copy(scenes = board.scenes.map { scene -> takes[scene.id]?.let { scene.copy(making = it, promptId = null, running = false, error = null) } ?: scene })
    }

    /** The same for more [takes] of one scene, beside those it has. */
    fun prepareTries(sceneId: String, takes: List<SceneTake>) = changeScene(sceneId) { scene ->
        scene.copy(tries = scene.tries + takes.map { SceneTry(it) }, error = null)
    }

    private fun wanted(takeId: String): Boolean = _boards.value.any { board ->
        board.scenes.any { scene -> scene.making?.id == takeId || scene.tries.any { it.take.id == takeId } }
    }

    private fun changeScenes(edit: (Scene) -> Scene) = change { list -> list.map { b -> b.copy(scenes = b.scenes.map(edit)) } }

    /** Sends [job], which makes [takes]. */
    suspend fun send(client: ComfyUIClient, takes: List<SceneTake>, job: String) {
        // Stopped meanwhile
        if (takes.none { wanted(it.id) }) return
        val (promptId, error) = suspendCancellableCoroutine { c ->
            client.submitPrompt(job) { ok, promptId, message, _, _ -> if (c.isActive) c.resume(promptId.takeIf { ok } to message) }
        }
        if (promptId.isNullOrEmpty()) return fail(takes, error ?: app.getString(R.string.story_error_send))
        if (takes.none { wanted(it.id) }) return VideoWatcher.cancelOnServer(promptId)
        val ids = takes.map { it.id }
        changeScenes { scene ->
            val tries = scene.tries.map { if (it.take.id in ids) it.copy(promptId = promptId) else it }
            if (scene.making?.id in ids) scene.copy(promptId = promptId, tries = tries) else scene.copy(tries = tries)
        }
    }

    /** [takes] aren't made: the first says why, unless that has been said already. */
    fun fail(takes: List<SceneTake>, reason: String?) {
        val ids = takes.map { it.id }
        changeScenes { s ->
            when {
                s.making?.id in ids -> s.copy(making = null, promptId = null, running = false, error = reason.takeIf { s.making?.id == ids.first() })
                s.tries.any { it.take.id in ids } -> s.copy(tries = s.tries.filter { it.take.id !in ids }, error = reason)
                else -> s
            }
        }
    }

    fun stop(boardId: String) {
        val board = _boards.value.firstOrNull { it.id == boardId } ?: return
        val jobs = board.scenes.flatMap { scene -> scene.tries.map { it.promptId } + scene.promptId }.filterNotNull().distinct()
        changeBoard(boardId) { b -> b.copy(scenes = b.scenes.map { it.copy(making = null, promptId = null, running = false, tries = emptyList()) }) }
        scope.launch { jobs.forEach { VideoWatcher.cancelOnServer(it) } }
    }

    fun hasJobs(): Boolean = _boards.value.any { b -> b.scenes.any { scene -> scene.promptId != null || scene.tries.any { it.promptId != null } } }

    /** Asks the server how the jobs are getting on, and brings back the clips that are done. */
    suspend fun refresh() = refreshing.withLock {
        val client = ConnectionManager.clientOrNull
        if (client == null || !hasJobs()) return@withLock
        withContext(Dispatchers.IO) {
            val queue = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchQueue { if (c.isActive) c.resume(it) } } ?: return@withContext
            fun ids(key: String) = queue.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONArray(it)?.optString(1) } }.orEmpty().toSet()
            val running = ids("queue_running")
            val pending = ids("queue_pending")
            for (board in _boards.value) {
                val jobs = board.scenes.filter { it.promptId != null }.groupBy { it.promptId!! }
                for ((promptId, scenes) in jobs) {
                    if (promptId in pending) continue
                    follow(client, promptId, scenes.mapNotNull { it.making }, promptId in running)
                }
                for (more in board.scenes.flatMap { it.tries }) {
                    val promptId = more.promptId ?: continue
                    if (promptId !in pending) follow(client, promptId, listOf(more.take), promptId in running)
                }
                if (jobs.isNotEmpty()) _boards.value.firstOrNull { it.id == board.id }?.let { if (it.complete && !it.making) join(it.id) }
            }
        }
    }

    /** Brings back what the job [promptId] has made of [takes]; they're made in that order. */
    private suspend fun follow(client: ComfyUIClient, promptId: String, takes: List<SceneTake>, running: Boolean) {
        if (running && _boards.value.any { b -> b.scenes.any { s -> (s.promptId == promptId && !s.running) || s.tries.any { it.promptId == promptId && !it.running } } }) {
            changeScenes { scene ->
                scene.copy(
                    running = scene.running || scene.promptId == promptId,
                    tries = scene.tries.map { if (it.promptId == promptId) it.copy(running = true) else it }
                )
            }
        }
        val left = takes.toMutableList()
        while (left.isNotEmpty()) {
            if (!bring(client, left.first(), needsEnd = running)) break
            left.removeAt(0)
        }
        if (running || left.isEmpty()) return
        // Out of the queue: only a server that still answers can say it isn't there
        val history = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchHistory(promptId) { if (c.isActive) c.resume(it) } }
        if (client.getText("/queue", 64L * 1024 * 1024) !is ComfyUIClient.TextResult.Ok) return
        // A workflow may save its clips under other names
        val outputs = GenerationOutputs.parse(history?.optJSONObject(promptId)?.optJSONObject("outputs"), promptId).filter { it.isVideo }
        while (left.isNotEmpty()) {
            val name = outputs.firstOrNull { it.subfolder.isEmpty() && left.first().id in it.filename }?.filename ?: break
            if (!bring(client, left.first(), needsEnd = false, name = name)) break
            left.removeAt(0)
        }
        if (left.isEmpty()) return
        val reason = VideoWatcher.errorOf(history?.optJSONObject(promptId)?.optJSONObject("status")?.optJSONArray("messages"))
        DebugLogger.w(TAG, "${left.size} scene(s) not made")
        fail(left, reason ?: app.getString(R.string.story_error_no_clip))
    }

    /** Fetches the clip of [take], and its last moment, if they're there already. */
    private suspend fun bring(client: ComfyUIClient, take: SceneTake, needsEnd: Boolean, name: String = FilmGraph.savedName(FilmGraph.CLIP_PREFIX + take.id)): Boolean {
        val clip = fetch(client, name, "") ?: return false
        val end = fetch(client, FilmGraph.savedName(take.id), FilmGraph.TAIL_FOLDER)
        if (end == null && needsEnd) return false
        storage.clip(take.id).writeBytes(clip)
        end?.let { storage.end(take.id).writeBytes(it) }
        changeScenes { scene ->
            when {
                scene.making?.id == take.id -> scene.received(take, chosen = true).copy(making = null, promptId = null, running = false, error = null)
                scene.tries.any { it.take.id == take.id } -> scene.received(take, chosen = false)
                else -> scene
            }
        }
        return true
    }

    /** A video of the server's output, or null while it isn't there or is still being written. */
    private suspend fun fetch(client: ComfyUIClient, name: String, folder: String): ByteArray? = suspendCancellableCoroutine<ByteArray?> { c ->
        client.fetchRawBytes(name, folder, "output") { bytes, _ -> if (c.isActive) c.resume(bytes) }
    }?.takeIf(FilmGraph::isWhole)

    /** The films to be joined, one after another */
    private val toJoin = LinkedHashSet<String>()

    /** Joins the clips of the storyboard [id] into its film, after those being joined already. */
    fun join(id: String) {
        synchronized(toJoin) { toJoin += id }
        nextJoin()
    }

    private fun nextJoin() {
        if (FilmJoiner.current.value != null) return
        val id = synchronized(toJoin) { toJoin.firstOrNull()?.also { toJoin -= it } } ?: return
        scope.launch(Dispatchers.Main) {
            // Another one began meanwhile
            if (FilmJoiner.current.value != null) synchronized(toJoin) { toJoin += id } else startJoin(id)
        }
    }

    private fun startJoin(id: String) {
        val board = _boards.value.firstOrNull { it.id == id }
        if (board == null || !board.complete) return nextJoin()
        val takes = board.takes
        val output = storage.film(id)
        FilmJoiner.start(app, id, takes.map(storage::clip), output) { ok -> if (ok) changeBoard(id) { it.copy(joined = takes) } }
    }

    // The scenes

    /** [scene]'s pictures, clips and sounds under files of their own, as it's a copy of another. */
    fun withOwnFiles(scene: Scene): Scene {
        val dir = File(app.filesDir, StoryboardStorage.REFERENCES_DIR)
        val own = JSONArray()
        for (i in 0 until scene.references.length()) {
            val item = JSONObject(scene.references.getJSONObject(i).toString())
            val file = File(dir, item.optString("file"))
            val copy = File(dir, "${UUID.randomUUID()}.${file.extension}")
            if (runCatching { file.copyTo(copy) }.isSuccess) own.put(item.put("file", copy.name))
        }
        return scene.copy(references = own)
    }
}

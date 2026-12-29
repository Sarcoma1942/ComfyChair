package sh.hnet.comfychair.util

import android.content.Context
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.roundToInt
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
import sh.hnet.comfychair.model.Board
import sh.hnet.comfychair.model.Card
import sh.hnet.comfychair.model.CardKind
import sh.hnet.comfychair.model.ClipCheck
import sh.hnet.comfychair.model.FilmGraph
import sh.hnet.comfychair.model.Finish
import sh.hnet.comfychair.model.NarratedScene
import sh.hnet.comfychair.model.Narration
import sh.hnet.comfychair.model.FilmPlace
import sh.hnet.comfychair.model.MadeWith
import sh.hnet.comfychair.model.Scene
import sh.hnet.comfychair.model.SceneTake
import sh.hnet.comfychair.model.SceneTry
import sh.hnet.comfychair.model.Storyboard
import sh.hnet.comfychair.storage.CardLibrary
import sh.hnet.comfychair.storage.FilmStorage
import sh.hnet.comfychair.storage.FinishStorage
import sh.hnet.comfychair.storage.GalleryTags
import sh.hnet.comfychair.storage.PeopleStorage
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
        FilmClock.ensureLoaded(app)
        val open = saved.boards.firstOrNull { it.id == saved.openId } ?: _boards.value.firstOrNull()
        if (open != null) _openId.value = open.id else add()
        // A clip that came in just before the app ended
        scope.launch { refreshing.withLock { deliver() } }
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
    fun add(title: String = "", scenes: List<Scene> = listOf(Scene(newId())), show: Boolean = true, page: Boolean = false): String {
        val names = _boards.value.map { it.name }.toSet()
        val name = title.ifBlank { generateSequence(1) { it + 1 }.map { app.getString(R.string.story_name, it) }.first { it !in names } }
        val board = Storyboard(newId(), name, scenes, page = page)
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
        if (_openId.value == id) _boards.value.firstOrNull { it.id != id && it.film == null && !it.page }?.let { show(it.id) } ?: add()
        change { list -> list.filterNot { it.id == id } }
        FinishStorage(app).forget(listOf(id))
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

    /**
     * A job that makes clips.
     *
     * @param workflow The job, with a look at each clip in it for those in [checks]
     * @param plain The same without, should the server not take it
     * @param checks What's looked for in the clips, by their takes' ids
     */
    class Job(val workflow: String, val plain: String = workflow, val checks: Map<String, ClipCheck> = emptyMap())

    private suspend fun submit(client: ComfyUIClient, workflow: String): Pair<String?, String?> = suspendCancellableCoroutine { c ->
        client.submitPrompt(workflow) { ok, promptId, message, _, _ -> if (c.isActive) c.resume(promptId.takeIf { ok } to message) }
    }

    /** Sends [job], which makes [takes]. */
    suspend fun send(client: ComfyUIClient, takes: List<SceneTake>, job: Job) {
        // Stopped meanwhile
        if (takes.none { wanted(it.id) }) return
        var (promptId, error) = submit(client, job.workflow)
        val checked = !promptId.isNullOrEmpty() && job.checks.isNotEmpty()
        // The film matters more than its check
        if (promptId.isNullOrEmpty() && job.checks.isNotEmpty() && error.orEmpty().startsWith("Server error")) submit(client, job.plain).let { (id, message) ->
            promptId = id
            error = message
        }
        val sent = promptId
        if (sent.isNullOrEmpty()) return fail(takes, error ?: app.getString(R.string.story_error_send))
        if (takes.none { wanted(it.id) }) return VideoWatcher.cancelOnServer(sent)
        if (checked) ClipChecker.sent(job.checks, sent)
        val ids = takes.map { it.id }
        changeScenes { scene ->
            val tries = scene.tries.map { if (it.take.id in ids) it.copy(promptId = sent) else it }
            if (scene.making?.id in ids) scene.copy(promptId = sent, tries = tries) else scene.copy(tries = tries)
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

    /** Whether clips of the storyboard [id] are to be made, sent or not. */
    fun isMaking(id: String): Boolean = _boards.value.any { it.id == id && (it.making || it.trying) }

    fun hasJobs(): Boolean = _boards.value.any { b -> b.scenes.any { scene -> scene.promptId != null || scene.tries.any { it.promptId != null } } }

    /** The clips of [takes] are to be checked once nothing is being made any more. */
    fun watchLater(takes: Set<String>) = changeScenes { scene -> scene.copy(making = scene.making?.let { if (it.id in takes) it.copy(unseen = true) else it }) }

    /** Has the clips checked that waited for the others to be made. */
    fun watchUnseen() {
        val scenes = _boards.value.flatMap { it.scenes }
        val unseen = scenes.filter { it.take?.unseen == true }
        if (unseen.isEmpty() || scenes.any { it.making != null || it.tries.isNotEmpty() } || ConnectionManager.clientOrNull == null) return
        changeScenes { scene -> if (scene.take?.unseen == true) scene.copy(take = scene.take.copy(unseen = false)) else scene }
        if (ClipChecker.automatic.value) ClipChecker.check(unseen.map { scene -> scene.take!!.let { ClipChecker.Clip(it.id, clip(it)) { scene.board } } })
    }

    /** Asks the server how the jobs are getting on, and brings back the clips that are done. */
    suspend fun refresh() = refreshing.withLock {
        val client = ConnectionManager.clientOrNull
        if (client == null || !hasJobs()) return@withLock
        withContext(Dispatchers.IO) {
            val queue = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchQueue { if (c.isActive) c.resume(it) } } ?: return@withContext
            fun ids(key: String) = queue.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONArray(it)?.optString(1) } }.orEmpty().toSet()
            val running = ids("queue_running")
            val pending = ids("queue_pending")
            val all = _boards.value.flatMap { it.scenes }
            FilmClock.queue(
                queue, all.flatMap { scene -> scene.tries.map { it.promptId } + scene.promptId }.filterNotNull().toSet(),
                all.flatMap { scene -> (scene.tries.map { it.take.id } + listOfNotNull(scene.making?.id)).map { it to scene.seconds } }.toMap()
            )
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
                if (jobs.isNotEmpty()) _boards.value.firstOrNull { it.id == board.id }?.let { if (it.film == null && !it.page && it.complete && !it.making) join(it.id) }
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
        deliver()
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
        val finishing = FinishStorage(app)
        val finish = finishing.of(id)
        val touches = FilmFinisher(finish, finishing.music(finish), Finish.straightOn(board), narrated(board))
        FilmJoiner.start(app, id, takes.map(storage::clip), storage.film(id), touches = touches) { ok ->
            // Not the film that's wanted if its finishing touches were changed meanwhile
            if (ok && finishing.of(id) == finish) changeBoard(id) { it.copy(joined = takes) }
        }
    }

    /** The finishing touches of the storyboard [id] are others now, so its film has to be joined again. */
    fun finish(id: String, finish: Finish) {
        FinishStorage(app).save(id, finish)
        changeBoard(id) { it.copy(joined = emptyList()) }
    }

    /** Joins the clips of the film [film] of the Films list at [output], with its finishing touches. */
    suspend fun joinFilm(film: FilmStorage.Film, output: File, onDone: (Boolean) -> Unit) {
        val scenes = narrated(film)
        val finishing = FinishStorage(app)
        val finish = finishing.of(film.id)
        val touches = FilmFinisher(finish, finishing.music(finish), Finish.straightOn(film.clips.map { made(film, it) }, film.clips.indices.filter { film.clips[it] in film.ends }.toSet()), scenes)
        FilmJoiner.start(app, film.id, film.clips.map { films.clipFile(film, it) }, output, film.ends.mapKeys { (clip, _) -> films.clipFile(film, clip) }, touches, onDone)
    }

    /** What [clip] was made from, if it was made in [film]. */
    private fun made(film: FilmStorage.Film, clip: String): Scene? = film.scenes[clip]?.let { runCatching { Scene.fromJson(JSONObject(it)) }.getOrNull() }

    /** The scenes of [board], for its film's narrator. */
    fun narrated(board: Storyboard): List<NarratedScene> = board.scenes.map { Narration.of(it) }

    /** The clips of [film], as far as it's known what happens in them. */
    suspend fun narrated(film: FilmStorage.Film): List<NarratedScene> = withContext(Dispatchers.IO) {
        film.clips.map { clip ->
            val seconds = (film.ends[clip] ?: FilmFinisher.lengthMs(films.clipFile(film, clip))) / 1000f
            Narration.of(made(film, clip) ?: Scene(clip, boardOf(GalleryTags.ofFile(app, films.clipFile(film, clip)))), clip, seconds.roundToInt())
        }
    }

    /** Who's in the clips of [film]. */
    suspend fun castOf(film: FilmStorage.Film): List<Pair<String, String?>> = withContext(Dispatchers.IO) {
        Finish.cast(film.clips.map { made(film, it)?.board ?: boardOf(GalleryTags.ofFile(app, films.clipFile(film, it))) })
    }

    // The next scenes of a film in the Films list

    private val films by lazy { FilmStorage(app) }
    private val opening = Mutex()

    /** The film the storyboard [board] makes scenes for; null when it has gone. */
    fun filmOf(board: Storyboard): FilmStorage.Film? = board.film?.let { films.film(it.id) }

    /** The clip [board]'s first new scene follows in its film, and where it's cut (ms), if it is. */
    fun clipBefore(board: Storyboard): Pair<File, Long?>? {
        val after = board.film?.after ?: return null
        val film = filmOf(board)?.takeIf { after in it.clips } ?: return null
        return films.clipFile(film, after) to film.ends[after]
    }

    /** The film [filmId] is deleted: so is what was planned for it. */
    fun forgetFilm(filmId: String) = _boards.value.filter { it.film?.id == filmId }.forEach { remove(it.id) }

    /** How many clips the film [board] makes scenes for has before the first of them: a scene is numbered as its clip will be. */
    fun numbersBefore(board: Storyboard): Int = board.film?.after?.let { filmOf(board)?.clips?.indexOf(it)?.coerceAtLeast(0) } ?: 0

    /**
     * Shows the storyboard of the film [filmId], to make what comes after the clip [after] (null: after its last). The
     * new scene has the people, the place and the look of that clip. Scenes begun before are still there, unless [again]
     * asks for one just like the clip after it, to make that once more.
     */
    suspend fun openFilm(filmId: String, after: String? = null, again: String? = null) = opening.withLock {
        withContext(Dispatchers.IO) {
            val film = films.film(filmId) ?: return@withContext
            val there = _boards.value.firstOrNull { it.film?.id == filmId }
            if (there != null) {
                // On its way: it goes where it was meant to
                if (there.making || there.trying) return@withContext show(there.id)
                changeBoard(there.id) { it.copy(name = film.name) }
            }
            val clip = when {
                again != null -> film.clips.getOrNull(film.clips.indexOf(again) - 1)
                else -> after?.takeIf { it in film.clips } ?: film.clips.lastOrNull()
            }
            if (there != null && again == null && there.film?.after == clip) return@withContext show(there.id)
            val before = clip?.let { sceneOf(film, it) }
            val copy = again?.let { sceneOf(film, it) }?.let { it.copy(id = newId(), take = null) }
            val next = withOwnFiles(copy ?: before?.next(newId()) ?: Scene(newId()))
            val board = there ?: Storyboard(newId(), film.name, emptyList(), film = FilmPlace(filmId))
            val changed = if (copy == null) board.goingOnFrom(clip, before, next) else board.copy(
                // What else was begun waits behind it
                scenes = listOfNotNull(before, next) + board.scenes.drop(board.firstNew).filter { it.begun }, film = FilmPlace(filmId, clip)
            )
            change { list -> if (there == null) list + changed else list.map { if (it.id == board.id) changed else it } }
            show(board.id)
        }
    }

    /** What [clip] of [film] was made from, as a scene that has it: as it was kept, or as far as the file itself tells. */
    private suspend fun sceneOf(film: FilmStorage.Film, clip: String): Scene {
        val kept = made(film, clip)
        val scene = kept?.let(::withOwnFiles) ?: Scene(newId(), boardOf(GalleryTags.ofFile(app, films.clipFile(film, clip))))
        return scene.copy(id = newId(), take = SceneTake(clip.substringBeforeLast('.'), scene.look)).settled()
    }

    internal fun boardOf(made: MadeWith): Board {
        CardLibrary.ensureLoaded(app)
        val people = PeopleStorage(app).people().map { person ->
            Card(newId(), "People", person.name, kind = CardKind.PERSON, personId = person.id, sex = person.sex) to person.wardrobe
        }
        return MadeWith.board(made, people, CardLibrary.cards.value).let { board -> board.copy(cards = board.cards.map { if (it.isPerson) it else it.copy(id = newId()) }) }
    }

    /** The clips made for films go into them, each after the one it was made to follow. */
    private fun deliver() {
        for (id in _boards.value.filter { it.film != null }.map { it.id }) {
            while (true) {
                val board = _boards.value.firstOrNull { it.id == id } ?: break
                val place = board.film ?: break
                val scene = board.scenes.getOrNull(board.firstNew) ?: break
                val take = scene.take ?: break
                val clip = storage.clip(take.id)
                val name = "${take.id}.mp4"
                val film = films.film(place.id)
                if (film == null) {
                    // The film was deleted meanwhile; the clip is still in the Gallery
                    remove(id)
                    break
                }
                if (name !in film.clips && !clip.exists()) {
                    changeScene(scene.id) { it.copy(take = null, error = app.getString(R.string.story_error_no_clip)) }
                    break
                }
                if (!films.insertClip(place.id, name, clip, place.after, withOwnFiles(scene.settled()).toJson().toString())) break
                val next = withOwnFiles(scene.next(newId()))
                changeBoard(id) { it.delivered(name, next) }
                clip.delete()
            }
        }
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

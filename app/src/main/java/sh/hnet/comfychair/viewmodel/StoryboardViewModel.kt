package sh.hnet.comfychair.viewmodel

import android.content.Context
import androidx.lifecycle.viewModelScope
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import sh.hnet.comfychair.model.LoraSelection
import sh.hnet.comfychair.ComfyUIClient
import sh.hnet.comfychair.R
import sh.hnet.comfychair.WorkflowManager
import sh.hnet.comfychair.WorkflowManager.ReferenceKind
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.Board
import sh.hnet.comfychair.model.Card
import sh.hnet.comfychair.model.CheckPlan
import sh.hnet.comfychair.model.ClipCheck
import sh.hnet.comfychair.model.FilmGraph
import sh.hnet.comfychair.model.MadeWith
import sh.hnet.comfychair.model.Periods
import sh.hnet.comfychair.model.PromptSections
import sh.hnet.comfychair.model.Scene
import sh.hnet.comfychair.model.SceneTake
import sh.hnet.comfychair.model.Storyboard
import sh.hnet.comfychair.model.Tagged
import sh.hnet.comfychair.storage.PeopleStorage
import sh.hnet.comfychair.storage.StoryboardStorage
import sh.hnet.comfychair.util.AppErrors
import sh.hnet.comfychair.util.ClipChecker
import sh.hnet.comfychair.util.ClipTail
import sh.hnet.comfychair.util.DebugLogger
import sh.hnet.comfychair.util.FilmMaker
import sh.hnet.comfychair.util.SceneWriter
import sh.hnet.comfychair.util.VideoWatcher

/**
 * The storyboard: scenes in a row, each a board of cards like Video's, made into one film. The scene chosen is the one
 * whose cards and pictures the screen has; [FilmMaker] keeps them all and follows the jobs. The model and its settings
 * are those of Video, as they're kept per workflow.
 */
class StoryboardViewModel : ReferenceToVideoViewModel() {
    companion object {
        const val OWNER_ID = "STORYBOARD"
        private const val VIDEO_PREFS = "ReferenceToVideoFragmentPrefs"
        private const val MODELS_WAIT_MS = 30_000L
        /** The people whose pictures are shown to the model that checks a clip */
        private const val MAX_SHOWN = 4
    }

    override val referencesDir = StoryboardStorage.REFERENCES_DIR
    override val tag = "Storyboard"
    override val ownerId = OWNER_ID
    override val prefsName = "StoryboardPrefs"

    // The clips are kept with their scenes, not as a screen's last result
    override fun currentVideoPromptId(): String? = null
    override fun clearCurrentVideoPromptId() = Unit
    override fun onClearShownMedia() = Unit

    /** Nobody looks at it, see [workAlone] */
    private var alone = false

    /** Opening a scene reads its pictures: one after another, so the last one chosen is the one shown */
    private val opening = Mutex()

    override fun restoreSaved(appContext: Context) {
        val context = appContext.applicationContext
        if (restored) return
        restored = true
        savedContext = context
        FilmMaker.ensureLoaded(context)
        viewModelScope.launch(Dispatchers.IO) {
            launch { followPeople(context) }
            show(firstOf(FilmMaker.open()).id)
            _uiState.map { Triple(it.sceneId, it.createBoard, it.references) }.distinctUntilChanged().collect { keep() }
        }
    }

    override fun shotSeconds(state: ReferenceToVideoUiState): Int =
        FilmMaker.boards.value.firstNotNullOfOrNull { b -> b.scenes.firstOrNull { it.id == state.sceneId } }?.seconds ?: super.shotSeconds(state)

    override fun goesOn(state: ReferenceToVideoUiState): Boolean {
        val board = FilmMaker.boards.value.firstOrNull { b -> b.scenes.any { it.id == state.sceneId } } ?: return false
        return board.carriesOn(board.scenes.indexOfFirst { it.id == state.sceneId })
    }

    /** The scene [i] of [board] as it would be shown, without opening it. */
    private suspend fun stateOf(context: Context, board: Storyboard, i: Int): ReferenceToVideoUiState = board.scenes[i].let { scene ->
        _uiState.value.copy(
            sceneId = scene.id, createBoard = scene.board, editMode = false,
            references = withContext(Dispatchers.IO) { itemsFromJson(context, scene.references.toString()) }
        )
    }

    /** Has the scenes [indices] of [board] that aren't yet written out in full. */
    private suspend fun toWrite(context: Context, board: Storyboard, indices: Collection<Int>): List<SceneWriter.Ask> = indices.mapNotNull { toWrite(stateOf(context, board, it)) }

    override fun arriving(state: ReferenceToVideoUiState): Set<String> {
        val board = FilmMaker.boards.value.firstOrNull { b -> b.scenes.any { it.id == state.sceneId } } ?: return emptySet()
        return board.with(state.sceneId.orEmpty()) { it.copy(board = state.createBoard) }.arriving(board.scenes.indexOfFirst { it.id == state.sceneId })
    }

    /** A time the scene shown was just set in ([period]; null: in none), that the scenes [others] may be set in too. */
    class TimeChange(val storyboardId: String, val others: List<String>, val period: Card?)

    private val _timeChange = MutableStateFlow<TimeChange?>(null)
    val timeChange: StateFlow<TimeChange?> = _timeChange

    /** LoRAs the scene shown was just given, that the scenes [others] may be made with too. */
    class LoraChange(val storyboardId: String, val others: List<String>, val loras: List<LoraSelection>)

    private val _loraChange = MutableStateFlow<LoraChange?>(null)
    val loraChange: StateFlow<LoraChange?> = _loraChange

    /** The answer to [loraChange]: whether it's for the whole film. */
    fun changeLoras(all: Boolean) {
        val change = _loraChange.value ?: return
        _loraChange.value = null
        if (all) FilmMaker.changeBoard(change.storyboardId) { it.withLoras(change.others, change.loras) }
    }

    /** Asks whether the LoRAs [now] are for the scenes that had the same as this one did [before], too. */
    private fun offerLoras(before: List<LoraSelection>, now: List<LoraSelection>) {
        val id = _uiState.value.sceneId ?: return
        val board = FilmMaker.boards.value.firstOrNull { b -> b.scenes.any { it.id == id } } ?: return
        // Changed again before that was answered: it's still about the same scenes
        val others = _loraChange.value?.takeIf { it.storyboardId == board.id }?.others ?: board.sameLoras(id, before)
        if (others.isNotEmpty()) _loraChange.value = LoraChange(board.id, others, now)
    }

    /** The time of a film is that of all its scenes; only once it has one is it asked whether another is for all of them. */
    override fun changeBoard(undoable: Boolean, change: (Board) -> Board) {
        val before = Periods.of(_uiState.value.createBoard)
        val loras = _uiState.value.createBoard.loras
        super.changeBoard(undoable, change)
        val state = _uiState.value
        if (state.createBoard.loras != loras) offerLoras(loras, state.createBoard.loras)
        val now = Periods.of(state.createBoard)
        val id = state.sceneId ?: return
        if (now?.text == before?.text && now?.name == before?.name) return
        val board = FilmMaker.boards.value.firstOrNull { b -> b.scenes.any { it.id == id } } ?: return
        val others = board.sameTime(id, before).ifEmpty { return }
        if (before == null) FilmMaker.changeBoard(board.id) { it.inTime(others, now) }
        else _timeChange.value = TimeChange(board.id, others, now)
    }

    /** One scene emptied says nothing about the time of the others. */
    override fun clearAll() {
        super.clearAll()
        _timeChange.value = null
        _loraChange.value = null
    }

    /** The answer to [timeChange]: whether it's for the whole film. */
    fun changeTime(all: Boolean) {
        val change = _timeChange.value ?: return
        _timeChange.value = null
        if (all) FilmMaker.changeBoard(change.storyboardId) { it.inTime(change.others, change.period) }
    }

    /** Whether the person of the card [cardId] comes in during the scene shown, or is there from its start. */
    fun setEnters(cardId: String, enters: Boolean) = changeBoard { board ->
        board.copy(cards = board.cards.map { if (it.id == cardId) it.copy(enters = enters) else it })
    }

    /** The scene a storyboard opens with: of a film's, the first still to be made. */
    private fun firstOf(board: Storyboard): Scene = board.scenes.getOrNull(board.firstNew) ?: board.scenes.first()

    /** Video's settings may have changed since this was last open; its workflow too, until one is chosen here. */
    fun refreshSettings() {
        val context = applicationContext ?: return
        val key = "${ConnectionManager.currentServerId ?: return}_$KEY_SELECTED_WORKFLOW_ID"
        val chosen = listOf(prefsName, VIDEO_PREFS).firstNotNullOfOrNull { name ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).getString(key, null)?.ifEmpty { null }
        } ?: currentParams.selectedWorkflowId
        val workflow = _uiState.value.workflows().let { all -> all.find { it.id == chosen } ?: all.find { it.id == currentParams.selectedWorkflowId } } ?: return
        loadWorkflowValues(workflow.id, workflow.name)
    }

    /** The cards and pictures shown go into their scene. */
    private fun keep() {
        val state = _uiState.value
        val id = state.sceneId ?: return
        val references = JSONArray().apply { state.references.forEach { put(itemToJson(it)) } }
        val scene = FilmMaker.boards.value.firstNotNullOfOrNull { b -> b.scenes.firstOrNull { it.id == id } } ?: return
        if (scene.board == state.createBoard && scene.references.toString() == references.toString()) return
        FilmMaker.changeScene(id) { it.copy(board = state.createBoard, references = references) }
    }

    private suspend fun show(sceneId: String) = opening.withLock {
        val context = savedContext ?: return@withLock
        val scene = FilmMaker.boards.value.firstNotNullOfOrNull { b -> b.scenes.firstOrNull { it.id == sceneId } } ?: return@withLock
        val references = withContext(Dispatchers.IO) { itemsFromJson(context, scene.references.toString()) }
        withContext(Dispatchers.Main) {
            keep()
            openBoard(sceneId, scene.board, references)
        }
    }

    fun openScene(sceneId: String) {
        if (sceneId != _uiState.value.sceneId) viewModelScope.launch { show(sceneId) }
    }

    /** Nothing is open any more: the scenes can be changed elsewhere without what's shown being put back over them. */
    fun leaveScene() {
        keep()
        _uiState.update { it.copy(sceneId = null) }
    }

    /** The screen is shown: it needs a scene of the storyboard that's open. */
    fun enterScene() {
        val board = FilmMaker.open()
        // The clip a film's scenes go on from is there already
        if (restored && board.scenes.drop(board.firstNew).none { it.id == _uiState.value.sceneId }) openScene(firstOf(board).id)
    }

    /** With cards only: a prompt written from scratch is the scene's own version, begun empty. */
    override fun onBoardModeChange(on: Boolean) {
        if (!on) writeOwn("")
    }

    // The scenes of the storyboard shown

    /** One more scene at the end, going on from the last. */
    fun addScene() {
        keep()
        viewModelScope.launch(Dispatchers.IO) {
            val board = FilmMaker.open()
            val scene = FilmMaker.withOwnFiles(board.scenes.last().next(FilmMaker.newId()))
            FilmMaker.changeBoard(board.id) { it.copy(scenes = it.scenes + scene) }
            show(scene.id)
        }
    }

    fun removeScene(sceneId: String) {
        val board = FilmMaker.open()
        val at = board.scenes.indexOfFirst { it.id == sceneId }
        if (at < 0) return
        val left = board.scenes - board.scenes[at]
        // There's always one to make, with who was in the clip before
        val rest = if (left.size > board.firstNew) left else left + (left.lastOrNull()?.next(FilmMaker.newId())?.let(FilmMaker::withOwnFiles) ?: Scene(FilmMaker.newId()))
        FilmMaker.changeBoard(board.id) { it.copy(scenes = rest) }
        if (_uiState.value.sceneId == sceneId) openScene(rest[at.coerceIn(board.firstNew, rest.lastIndex)].id)
    }

    /** The scenes' clips are left out, so they're made anew; they can still be chosen again. */
    fun makeAgain(sceneIds: List<String>) = FilmMaker.changeBoard(FilmMaker.open().id) { board ->
        board.copy(scenes = board.scenes.map { if (it.id in sceneIds) it.copy(take = null, spares = it.takes, error = null) else it })
    }

    fun openStoryboard(id: String, sceneId: String? = null) {
        keep()
        FilmMaker.show(id)
        val scenes = FilmMaker.open().scenes
        openScene((scenes.firstOrNull { it.id == sceneId } ?: firstOf(FilmMaker.open())).id)
    }

    fun newStoryboard() {
        keep()
        FilmMaker.add()
        openScene(FilmMaker.open().scenes.first().id)
    }

    fun removeStoryboard() {
        FilmMaker.remove(FilmMaker.open().id)
        openScene(firstOf(FilmMaker.open()).id)
    }

    // The film

    /** Makes the clips still missing of the storyboard shown, and the film of them all. */
    fun makeFilm() = makeFilms(listOf(FilmMaker.open().id))

    /** Makes the films of the storyboards [ids], one after another in the server's queue. */
    fun makeFilms(ids: List<String>) = makeFilms(ids, anySeed = false)

    /** Makes the clips of the scenes [sceneIds] of the storyboard shown once more, and the film with them. */
    fun makeOnceMore(sceneIds: List<String>) {
        makeAgain(sceneIds)
        // The same seed would make the same mistake
        makeFilms(listOf(FilmMaker.open().id), anySeed = true)
    }

    /** Makes every clip of the storyboard [id] anew; those there are can still be chosen again. */
    fun makeAnew(id: String) {
        keep()
        FilmMaker.changeBoard(id) { board -> board.copy(scenes = board.scenes.map { it.copy(take = null, spares = it.takes, error = null) }) }
        makeFilms(listOf(id), anySeed = true)
    }

    private fun makeFilms(ids: List<String>, anySeed: Boolean) {
        keep()
        val context = savedContext ?: return
        val films = ids.mapNotNull { id -> prepareFilm(context, id) }
        if (films.isEmpty()) return
        SceneWriter.scope.launch { sendFilms(context, films, anySeed) }
    }

    /**
     * Without a screen, and maybe beside the one that's shown: no scene is opened, so nothing is ever put back over what's
     * changed there.
     */
    suspend fun workAlone(context: Context, client: ComfyUIClient) {
        alone = true
        savedContext = context.applicationContext
        restored = true
        FilmMaker.ensureLoaded(context)
        val people = withContext(Dispatchers.IO) { PeopleStorage(context).people() }
        _uiState.update { it.copy(people = people, sceneId = null) }
        initialize(context, client)
        refreshSettings()
    }

    /** As [makeFilms]; returns once all is with the server. */
    suspend fun makeAndWait(ids: List<String>) {
        val context = savedContext ?: return
        val films = ids.mapNotNull { id -> prepareFilm(context, id) }
        if (films.isNotEmpty()) sendFilms(context, films, anySeed = false)
    }

    private suspend fun sendFilms(context: Context, films: List<Pair<Storyboard, Map<Int, SceneTake>>>, anySeed: Boolean) {
        SceneWriter.awake {
            val client = ready(context, films.any { (board, takes) -> takes.keys.any { board.carriesOn(it) } })
            if (client == null) {
                films.forEach { (_, takes) -> FilmMaker.fail(takes.values.toList(), null) }
                return@awake
            }
            // Every scene is written before the first is made. One that couldn't be is made from its cards
            SceneWriter.write(films.associate { (board, takes) -> board.id to toWrite(context, board, takes.keys) }) { id -> FilmMaker.isMaking(id) }
            val watcher = if (ClipChecker.automatic.value) VideoWatcher.modelIfThere() else null
            // Clips made in several jobs are looked at after the last of them, so H3 and Qwen don't take turns
            val later = watcher != null && films.all { (board, _) -> board.film == null } && films.sumOf { (board, takes) -> board.groups(takes.keys.toList()).size } > 1
            if (later) FilmMaker.watchLater(films.flatMap { (_, takes) -> takes.values.map { it.id } }.toSet())
            for ((board, takes) in films) for (group in board.groups(takes.keys.toList())) {
                val made = group.map(takes::getValue)
                val job = try {
                    job(context, client, board, group, takes, anySeed, watcher.takeUnless { later })
                } catch (e: Exception) {
                    DebugLogger.w(tag, "Scenes not prepared: ${e.javaClass.simpleName}")
                    null
                }
                if (job == null) FilmMaker.fail(made, context.getString(R.string.story_error_send)) else FilmMaker.send(client, made, job)
            }
        }
    }

    /** The scenes of the storyboard [id] still to be made, by their place in it; null when there's nothing to send. */
    private fun prepareFilm(context: Context, id: String): Pair<Storyboard, Map<Int, SceneTake>>? {
        val board = FilmMaker.boards.value.firstOrNull { it.id == id } ?: return null
        if (board.making || board.trying) return null
        // To carry on from a clip its last moment is needed: without it, the clip is made again
        val indices = board.toMake().toMutableList()
        for (i in board.scenes.indices.reversed()) {
            // (that of a clip in a film can be read from the clip itself)
            if (i > board.firstNew && i in indices && board.carriesOn(i) && i - 1 !in indices && board.scenes[i - 1].take?.let { FilmMaker.end(it).exists() } != true) indices += i - 1
        }
        indices.sort()
        indices.firstOrNull { board.scenes[it].isEmpty }?.let { empty ->
            if (board.id == FilmMaker.open().id && !alone) openScene(board.scenes[empty].id)
            AppErrors.report(context.getString(R.string.story_scene_empty, empty + 1 + FilmMaker.numbersBefore(board)))
            return null
        }
        if (indices.isEmpty()) {
            if (board.film == null) FilmMaker.join(board.id)
            return null
        }
        val takes = LinkedHashMap<Int, SceneTake>()
        for (i in indices) {
            val from = if (board.carriesOn(i)) (takes[i - 1] ?: board.scenes[i - 1].take)?.id else null
            takes[i] = SceneTake(FilmMaker.newId(), board.scenes[i].look, from, System.currentTimeMillis())
        }
        FilmMaker.prepare(board.id, takes.mapKeys { board.scenes[it.key].id })
        return board to takes
    }

    /** Makes [count] more takes of the scene [sceneId], each in a job of its own, to choose the best of. */
    fun makeTakes(sceneId: String, count: Int) {
        keep()
        val context = savedContext ?: return
        val board = FilmMaker.open()
        val i = board.scenes.indexOfFirst { it.id == sceneId }
        if (i < 0 || !board.canTry(i)) return
        val carriesOn = board.carriesOn(i)
        val before = if (carriesOn) board.scenes[i - 1].take else null
        // Its last moment is gone: the film's button makes both again
        if (before != null && !FilmMaker.end(before).exists()) return AppErrors.report(context, R.string.story_takes_first)
        val scene = board.scenes[i]
        val now = System.currentTimeMillis()
        val takes = List(count) { SceneTake(FilmMaker.newId(), scene.look, before?.id, now + it) }
        FilmMaker.prepareTries(sceneId, takes)
        SceneWriter.scope.launch { SceneWriter.awake {
            val client = ready(context, carriesOn) ?: return@awake FilmMaker.fail(takes, null)
            SceneWriter.write(mapOf(board.id to toWrite(context, board, listOf(i)))) { id -> FilmMaker.isMaking(id) }
            for (take in takes) {
                val job = try {
                    job(context, client, board, listOf(i), mapOf(i to take), anySeed = true)
                } catch (e: Exception) {
                    DebugLogger.w(tag, "Take not prepared: ${e.javaClass.simpleName}")
                    null
                }
                if (job == null) FilmMaker.fail(listOf(take), context.getString(R.string.story_error_send)) else FilmMaker.send(client, listOf(take), job)
            }
        } }
    }

    /** The server, connected and able to make this; null after saying why not. */
    private suspend fun ready(context: Context, carriesOn: Boolean): ComfyUIClient? {
        val connected = suspendCancellableCoroutine { c -> ConnectionManager.ensureConnection(context) { if (c.isActive) c.resume(it) } }
        if (!connected) return null
        val client = ConnectionManager.clientOrNull ?: return null
        // The models chosen are only known once the server has listed its own
        if (withTimeoutOrNull(MODELS_WAIT_MS) { _uiState.first { it.params.modelsLoaded } } == null) {
            AppErrors.report(context, R.string.error_models_refresh)
            return null
        }
        if (!WorkflowManager.getWorkflowById(currentParams.selectedWorkflowId)?.jsonContent.orEmpty().contains("\"MiniMaxH3ReferenceToVideo\"")) {
            AppErrors.report(context, R.string.error_r2v_no_reference_node)
            return null
        }
        if (carriesOn && FilmMaker.canCarryOn(client) == false) {
            AppErrors.report(context, R.string.story_needs_update)
            return null
        }
        return client
    }

    /**
     * The job that makes the scenes [group] of [board], each going on from the one before. [anySeed] takes a new seed
     * even if one is set, as takes of the same seed would all be the same. With [watcher], the model on the server that can
     * see, each clip is looked at once it's made.
     */
    private suspend fun job(context: Context, client: ComfyUIClient, board: Storyboard, group: List<Int>, takes: Map<Int, SceneTake>, anySeed: Boolean = false, watcher: String? = null): FilmMaker.Job? {
        val made = LinkedHashMap<String, MadeWith>()
        val checks = LinkedHashMap<String, ClipCheck>()
        // Clips of one film have one shape
        val shape = FilmMaker.clipBefore(board)?.let { (clip, _) -> withContext(Dispatchers.IO) { ClipTail.size(clip) } }
        val parts = group.map { i ->
            val scene = board.scenes[i]
            val carriesOn = board.carriesOn(i)
            // From the clip before: its end as the server kept it, else as it's read from the clip here
            val end = if (!carriesOn || i - 1 in group) null else FilmMaker.end(board.scenes[i - 1].take!!)
            val before = if (end != null && i == board.firstNew) FilmMaker.clipBefore(board) ?: return null else null
            val fromClip = before?.takeIf { (_, cutAt) -> cutAt != null || !end!!.exists() }
            val clip = if (end == null || fromClip != null) null
            else SourceUploads.bytes(client, "scene_end", withContext(Dispatchers.IO) { end.readBytes() }, "mp4", "video/mp4").filename ?: return null
            val stills = fromClip?.let { (file, cutAt) ->
                withContext(Dispatchers.IO) { ClipTail.pictures(file, cutAt) }?.map { SourceUploads.bytes(client, "scene_end", it, "jpg", "image/jpeg").filename ?: return null } ?: return null
            }.orEmpty()
            val sound = fromClip?.let { (file, cutAt) -> ClipTail.sound(context, file, cutAt) }
                ?.let { SourceUploads.bytes(client, "scene_end", it, "m4a", "audio/mp4").filename ?: return null }
            val state = stateOf(context, board, i)
            val cards = boardJob(state)
            made[FilmGraph.CLIP_PREFIX + takes.getValue(i).id] = madeWith(state)
            val uploaded = uploadReferences(client, context, cards.references) ?: return null
            val images = cards.references.count { it.kind == ReferenceKind.IMAGE }
            // The picture it starts from, where H3 can see it, if a place is left
            val showStart = carriesOn && images < MAX_IMAGES
            val prompt = PromptSections.forModel(withLoraWords(state, fullPrompt(state, cards)))
            val frames = FilmGraph.frames(scene.seconds, carriesOn)
            val (width, height) = shape?.let { (w, h) -> shaped(state.params, w, h) } ?: (state.params.width to state.params.height)
            val params = state.params.copy(
                positivePrompt = if (carriesOn) FilmGraph.carryOnPrompt(prompt, if (showStart) images + 1 else null) else prompt,
                length = frames.toString(), lengthError = null,
                width = width, height = height,
                randomSeed = anySeed || state.params.randomSeed
            )
            val workflow = WorkflowManager.prepareWorkflow(
                params.selectedWorkflowId, withLoras(withSubmittedSeed(params), state), WorkflowManager.WorkflowImages(mediaReferences = uploaded)
            ) ?: return null
            val check = if (watcher == null) null else {
                val points = ClipChecker.points(scene.board)
                val shown = cards.references.filter { it.kind == ReferenceKind.IMAGE }
                val names = CheckPlan.names(scene.board)
                val people = scene.board.people.mapIndexedNotNull { p, card -> shown.indexOfFirst { it.id.startsWith("${card.id}/") }.takeIf { it >= 0 }?.let { names[p] to it + 1 } }
                val file = FilmMaker.newId()
                checks[takes.getValue(i).id] = ClipCheck(points, file = file)
                FilmGraph.Check(points, people.take(MAX_SHOWN), file)
            }
            FilmGraph.Part(takes.getValue(i).id, workflow, frames, carriesOn, clip, images, showStart, stills, sound, check)
        }
        fun tagged(workflow: String) = Tagged.attach(workflow, Tagged.of(made))
        val plain = tagged(FilmGraph.build(parts) ?: return null)
        return if (watcher == null) FilmMaker.Job(plain) else FilmMaker.Job(tagged(FilmGraph.build(parts, watcher) ?: return null), plain, checks)
    }
}

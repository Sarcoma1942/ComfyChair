package sh.hnet.comfychair.viewmodel

import android.content.Context
import androidx.lifecycle.viewModelScope
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import sh.hnet.comfychair.ComfyUIClient
import sh.hnet.comfychair.R
import sh.hnet.comfychair.WorkflowManager
import sh.hnet.comfychair.WorkflowManager.ReferenceKind
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.FilmGraph
import sh.hnet.comfychair.model.PromptSections
import sh.hnet.comfychair.model.Scene
import sh.hnet.comfychair.model.SceneTake
import sh.hnet.comfychair.model.StoryPlan
import sh.hnet.comfychair.model.Storyboard
import sh.hnet.comfychair.storage.PeopleStorage
import sh.hnet.comfychair.storage.StoryboardStorage
import sh.hnet.comfychair.ui.components.cards.card
import sh.hnet.comfychair.util.AppErrors
import sh.hnet.comfychair.util.DebugLogger
import sh.hnet.comfychair.util.FilmMaker
import sh.hnet.comfychair.util.TextWriter

/**
 * The storyboard: scenes in a row, each a board of cards like Video's, made into one film. The scene chosen is the one
 * whose cards and pictures the screen has; [FilmMaker] keeps them all and follows the jobs. The model and its settings
 * are those of Video, as they're kept per workflow.
 */
class StoryboardViewModel : ReferenceToVideoViewModel() {
    companion object {
        const val OWNER_ID = "STORYBOARD"
        private const val VIDEO_PREFS = "ReferenceToVideoFragmentPrefs"
        /** What a story is written under in [TextWriter] */
        const val STORY_KEY = "$OWNER_ID/story"
        private const val KEY_STORY = "story"
        private const val MODELS_WAIT_MS = 30_000L
    }

    override val referencesDir = StoryboardStorage.REFERENCES_DIR
    override val tag = "Storyboard"
    override val ownerId = OWNER_ID
    override val prefsName = "StoryboardPrefs"

    // The clips are kept with their scenes, not as a screen's last result
    override fun currentVideoPromptId(): String? = null
    override fun clearCurrentVideoPromptId() = Unit
    override fun onClearShownMedia() = Unit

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
            show(FilmMaker.open().scenes.first().id)
            _uiState.map { Triple(it.sceneId, it.createBoard, it.references) }.distinctUntilChanged().collect { keep() }
        }
    }

    override fun shotSeconds(state: ReferenceToVideoUiState): Int =
        FilmMaker.boards.value.firstNotNullOfOrNull { b -> b.scenes.firstOrNull { it.id == state.sceneId } }?.seconds ?: super.shotSeconds(state)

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
        val rest = (board.scenes - board.scenes[at]).ifEmpty { listOf(Scene(FilmMaker.newId())) }
        FilmMaker.changeBoard(board.id) { it.copy(scenes = rest) }
        if (_uiState.value.sceneId == sceneId) openScene(rest[at.coerceAtMost(rest.lastIndex)].id)
    }

    /** The scenes' clips are left out, so they're made anew; they can still be chosen again. */
    fun makeAgain(sceneIds: List<String>) = FilmMaker.changeBoard(FilmMaker.open().id) { board ->
        board.copy(scenes = board.scenes.map { if (it.id in sceneIds) it.copy(take = null, spares = it.takes, error = null) else it })
    }

    fun openStoryboard(id: String) {
        keep()
        FilmMaker.show(id)
        openScene(FilmMaker.open().scenes.first().id)
    }

    fun newStoryboard() {
        keep()
        FilmMaker.add()
        openScene(FilmMaker.open().scenes.first().id)
    }

    fun removeStoryboard() {
        FilmMaker.remove(FilmMaker.open().id)
        openScene(FilmMaker.open().scenes.first().id)
    }

    // A story laid out as scenes

    /** The story last told, to change and tell again */
    var story: String
        get() = savedContext?.getSharedPreferences(prefsName, Context.MODE_PRIVATE)?.getString(KEY_STORY, null).orEmpty()
        set(value) {
            savedContext?.getSharedPreferences(prefsName, Context.MODE_PRIVATE)?.edit()?.putString(KEY_STORY, value)?.apply()
        }

    /** Has [text] laid out in [scenes] scenes, or as many as it takes, with the library's people; [useStory] takes it from there. */
    fun tellStory(text: String, scenes: Int?) {
        val context = savedContext ?: return
        story = text
        viewModelScope.launch(Dispatchers.IO) {
            val people = PeopleStorage(context).people().filter { it.name.isNotBlank() }.map { it.card(it.id).copy(text = it.description) }
            TextWriter.start(context, STORY_KEY, StoryPlan.question(text, people, scenes), emptyList(), "{}", StoryPlan.MAX_LENGTH, StoryPlan.FOLDER)
        }
    }

    /** The story that has come back becomes a storyboard: the one shown if there's nothing in it yet, else a new one. */
    fun useStory() {
        val context = savedContext ?: return
        val answer = TextWriter.take(STORY_KEY)?.answer ?: return
        viewModelScope.launch(Dispatchers.IO) {
            // What the people look like is in the library; the card only says who it is
            val people = PeopleStorage(context).people().filter { it.name.isNotBlank() }.map { it.card(FilmMaker.newId()) }
            val plan = StoryPlan.read(answer, people, FilmMaker::newId) ?: return@launch TextWriter.failed(context, STORY_KEY)
            keep()
            val old = FilmMaker.open().takeIf { b -> b.scenes.size == 1 && b.scenes[0].let { it.isEmpty && it.references.length() == 0 && it.takes.isEmpty() && it.making == null } }
            FilmMaker.add(plan.title, plan.scenes)
            old?.let { FilmMaker.remove(it.id) }
            show(plan.scenes.first().id)
        }
    }

    // The film

    /** Makes the clips still missing, and the film of them all. */
    fun makeFilm() {
        keep()
        val context = savedContext ?: return
        val board = FilmMaker.open()
        if (board.making || board.trying) return
        // To carry on from a clip its last moment is needed: without it, the clip is made again
        val indices = board.toMake().toMutableList()
        for (i in board.scenes.indices.reversed()) {
            if (i > 0 && i in indices && board.carriesOn(i) && i - 1 !in indices && board.scenes[i - 1].take?.let { FilmMaker.end(it).exists() } != true) indices += i - 1
        }
        indices.sort()
        indices.firstOrNull { board.scenes[it].isEmpty }?.let { empty ->
            openScene(board.scenes[empty].id)
            AppErrors.report(context.getString(R.string.story_scene_empty, empty + 1))
            return
        }
        if (indices.isEmpty()) return FilmMaker.join(board.id)

        val takes = LinkedHashMap<Int, SceneTake>()
        for (i in indices) {
            val from = if (board.carriesOn(i)) (takes[i - 1] ?: board.scenes[i - 1].take)?.id else null
            takes[i] = SceneTake(FilmMaker.newId(), board.scenes[i].look, from, System.currentTimeMillis())
        }
        FilmMaker.prepare(board.id, takes.mapKeys { board.scenes[it.key].id })
        viewModelScope.launch {
            val groups = board.groups(indices)
            val client = ready(context, takes.keys.any { board.carriesOn(it) })
            if (client == null) {
                FilmMaker.fail(takes.values.toList(), null)
                return@launch
            }
            for (group in groups) {
                val made = group.map(takes::getValue)
                val job = try {
                    job(context, client, board, group, takes)
                } catch (e: Exception) {
                    DebugLogger.w(tag, "Scenes not prepared: ${e.javaClass.simpleName}")
                    null
                }
                if (job == null) FilmMaker.fail(made, context.getString(R.string.story_error_send)) else FilmMaker.send(client, made, job)
            }
        }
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
        viewModelScope.launch {
            val client = ready(context, carriesOn) ?: return@launch FilmMaker.fail(takes, null)
            for (take in takes) {
                val job = try {
                    job(context, client, board, listOf(i), mapOf(i to take), anySeed = true)
                } catch (e: Exception) {
                    DebugLogger.w(tag, "Take not prepared: ${e.javaClass.simpleName}")
                    null
                }
                if (job == null) FilmMaker.fail(listOf(take), context.getString(R.string.story_error_send)) else FilmMaker.send(client, listOf(take), job)
            }
        }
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
     * even if one is set, as takes of the same seed would all be the same.
     */
    private suspend fun job(context: Context, client: ComfyUIClient, board: Storyboard, group: List<Int>, takes: Map<Int, SceneTake>, anySeed: Boolean = false): String? {
        val parts = group.map { i ->
            val scene = board.scenes[i]
            val carriesOn = board.carriesOn(i)
            val clip = if (!carriesOn || i - 1 in group) null else {
                val end = withContext(Dispatchers.IO) { FilmMaker.end(board.scenes[i - 1].take!!).readBytes() }
                SourceUploads.bytes(client, "scene_end", end, "mp4", "video/mp4").filename ?: return null
            }
            val state = _uiState.value.copy(
                createBoard = scene.board, editMode = false,
                references = withContext(Dispatchers.IO) { itemsFromJson(context, scene.references.toString()) }
            )
            val cards = boardJob(state)
            val uploaded = uploadReferences(client, context, cards.references) ?: return null
            val images = cards.references.count { it.kind == ReferenceKind.IMAGE }
            // The picture it starts from, where H3 can see it, if a place is left
            val showStart = carriesOn && images < MAX_IMAGES
            val prompt = PromptSections.forModel(cards.prompt)
            val frames = FilmGraph.frames(scene.seconds, carriesOn)
            val params = state.params.copy(
                positivePrompt = if (carriesOn) FilmGraph.carryOnPrompt(prompt, if (showStart) images + 1 else null) else prompt,
                length = frames.toString(), lengthError = null,
                randomSeed = anySeed || state.params.randomSeed
            )
            val workflow = WorkflowManager.prepareWorkflow(
                params.selectedWorkflowId, withSubmittedSeed(params), WorkflowManager.WorkflowImages(mediaReferences = uploaded)
            ) ?: return null
            FilmGraph.Part(takes.getValue(i).id, workflow, frames, carriesOn, clip, images, showStart)
        }
        return FilmGraph.build(parts)
    }
}

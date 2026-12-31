package sh.hnet.comfychair.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.lifecycle.viewModelScope
import java.io.File
import java.util.UUID
import kotlin.coroutines.suspendCoroutine
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.model.Aim
import sh.hnet.comfychair.model.PromptHelp
import sh.hnet.comfychair.storage.LoraDetails
import sh.hnet.comfychair.model.Loras
import sh.hnet.comfychair.model.LoraSelection
import sh.hnet.comfychair.R
import sh.hnet.comfychair.WorkflowManager
import sh.hnet.comfychair.WorkflowManager.ReferenceKind
import sh.hnet.comfychair.WorkflowType
import sh.hnet.comfychair.cache.MediaStateHolder
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.H3Layout
import sh.hnet.comfychair.model.FilmGraph
import sh.hnet.comfychair.model.PromptSections
import sh.hnet.comfychair.util.ClipIdea
import sh.hnet.comfychair.util.FilmMaker
import sh.hnet.comfychair.ComfyUIClient
import sh.hnet.comfychair.model.Board
import sh.hnet.comfychair.model.BoardPrompt
import sh.hnet.comfychair.model.MadeWith
import sh.hnet.comfychair.model.Moments
import sh.hnet.comfychair.model.PictureRole
import sh.hnet.comfychair.model.OwnPrompt
import sh.hnet.comfychair.model.Card
import sh.hnet.comfychair.model.ClipLength
import sh.hnet.comfychair.model.EditStyle
import sh.hnet.comfychair.model.Tagged
import sh.hnet.comfychair.storage.PeopleStorage
import sh.hnet.comfychair.ui.components.config.CommonGenerationState
import sh.hnet.comfychair.util.DebugLogger
import sh.hnet.comfychair.util.GenerationOutput
import sh.hnet.comfychair.util.MediaExport
import sh.hnet.comfychair.util.PromptHelper
import sh.hnet.comfychair.util.ValidationUtils
import sh.hnet.comfychair.util.VideoFrames
import sh.hnet.comfychair.util.VideoUtils
import sh.hnet.comfychair.viewmodel.base.BaseVideoGenerationViewModel
import sh.hnet.comfychair.viewmodel.base.GenerationParams
import sh.hnet.comfychair.viewmodel.base.VideoResult
import sh.hnet.comfychair.viewmodel.base.VideoResultState
import sh.hnet.comfychair.viewmodel.base.videoScreenDefaults
import sh.hnet.comfychair.model.Details
import sh.hnet.comfychair.model.Surprise
import sh.hnet.comfychair.util.SceneWriter
import sh.hnet.comfychair.util.TextWriter

/** What the Reference to Video preview shows full size: the references or the result. */
enum class ReferenceToVideoViewMode {
    SOURCE,
    PREVIEW
}

/**
 * A reference picked for Reference to Video, kept as a file in the app's cache until it's removed.
 *
 * @param thumbnail The image itself or a video's first frame, scaled down; null for audio
 * @param hasSound A video with a soundtrack
 * @param withSound The soundtrack is passed on too (it then takes an <Audio N> tag)
 * @param serverName The file's name in the server's input folder when it was picked there: used by name, not uploaded
 */
data class ReferenceItem(
    val id: String,
    val kind: ReferenceKind,
    val file: File,
    val extension: String,
    val mimeType: String,
    val name: String,
    val thumbnail: Bitmap? = null,
    val hasSound: Boolean = false,
    val withSound: Boolean = false,
    val serverName: String? = null
)

/** A saved set of references and a prompt. */
data class ReferenceSet(
    val id: String,
    val name: String,
    val prompt: String,
    val count: Int,
    val saved: Long,
    val thumbnail: Bitmap?
)

/**
 * The prompt tags of the references, numbered as MiniMax H3 presents them: <Picture N> by image, <Video N> by video,
 * <Audio N> first for the videos' soundtracks (in video order), then for the standalone audio clips.
 */
fun List<ReferenceItem>.tags(): Map<String, List<String>> {
    var pictures = 0
    var videos = 0
    var audios = 0
    val tags = mutableMapOf<String, MutableList<String>>()
    filter { it.kind == ReferenceKind.IMAGE }.forEach { tags.getOrPut(it.id) { mutableListOf() } += "<Picture ${++pictures}>" }
    filter { it.kind == ReferenceKind.VIDEO }.forEach { item ->
        val list = tags.getOrPut(item.id) { mutableListOf() }
        if (item.withSound) list += "<Audio ${++audios}>"
        list += "<Video ${++videos}>"
    }
    filter { it.kind == ReferenceKind.AUDIO }.forEach { tags.getOrPut(it.id) { mutableListOf() } += "<Audio ${++audios}>" }
    return tags
}

/**
 * UI state for the Reference to Video screen.
 *
 * Generation parameters and the video result are exposed directly through delegation.
 */
data class ReferenceToVideoUiState(
    val params: GenerationParams = videoScreenDefaults,
    val video: VideoResult = VideoResult(),
    val availableWorkflows: List<WorkflowItem> = emptyList(),
    val viewMode: ReferenceToVideoViewMode = ReferenceToVideoViewMode.SOURCE,
    val references: List<ReferenceItem> = emptyList(),
    val isUploading: Boolean = false,
    val stillMode: Boolean = false,
    /** Edit (H3 tab): one image or video is changed as the prompt says, instead of making something from references */
    val editMode: Boolean = false,
    /** The image (Still) or video (Video) being edited */
    val editItem: ReferenceItem? = null,
    /** The prompt is put together from cards; off: written by hand */
    val boardMode: Boolean = true,
    /** Create's cards */
    val createBoard: Board = Board(),
    /** Edit's cards */
    val editBoard: Board = Board(),
    val canUndoCreate: Boolean = false,
    val canUndoEdit: Boolean = false,
    /** The People library, for the faces to drag and their photos */
    val people: List<PeopleStorage.Person> = emptyList(),
    /** The scene of a storyboard that Create's cards are of */
    val sceneId: String? = null
) : CommonGenerationState by params, VideoResultState by video {
    /** The cards of the section shown, with the people on them as the library has them now */
    val board: Board
        get() {
            val shown = if (editMode) editBoard else createBoard
            if (shown.cards.none { it.personId != null }) return shown
            return shown.copy(cards = shown.cards.map { card ->
                people.firstOrNull { it.id == card.personId }?.let { card.copy(name = it.name, sex = it.sex) } ?: card
            })
        }
}

/** What the cards come to: the prompt in sections, and everything sent with it in the order of its tags. */
class BoardJob(
    /** What H3 is told: the user's own version of it while that's in use */
    val prompt: String,
    val references: List<ReferenceItem>,
    /** The tags of everything that goes along, by its id; Edit's picture or video as EDITED, whichever it is */
    val tags: Map<String, List<String>>
) {
    companion object {
        const val EDITED = "edited"
    }
}

/**
 * ViewModel for the Reference to Video screen: MiniMax H3 ref2va with up to 9 images, 3 videos and 3 audio clips as
 * references, wired into the workflow's MiniMaxH3ReferenceToVideo node when generating.
 *
 * The references are kept in the app's files with their list, and restored after a restart.
 */
open class ReferenceToVideoViewModel : BaseVideoGenerationViewModel<ReferenceToVideoUiState>() {

    companion object {
        const val OWNER_ID = "REFERENCE_TO_VIDEO"

        const val MAX_IMAGES = 9

        /** How far two shapes may be apart and still count as the same (sizes are rounded to 32) */
        private const val SAME_SHAPE = 0.05
        const val MAX_VIDEOS = 3
        const val MAX_AUDIOS = 3

        /** Largest reference file, as it's read whole when uploaded */
        const val MAX_REFERENCE_BYTES = 100L * 1024 * 1024

        private const val THUMB_MAX_PX = 512

        /** MiniMax H3 scales reference images down to a 2048 px short edge at most (never up): nothing above it counts */
        private const val IMAGE_MAX_SHORT_EDGE = 2048

        /** Still mode: the clip's length in frames (MiniMax H3's grid is 17k+5), short so a still comes back quickly */
        const val STILL_LENGTH = 39
        private const val SET_FILE = "set.json"
        private const val KEY_STILL_MODE = "stillMode"
        private const val KEY_REFERENCES = "references"
        private const val KEY_EDIT_MODE = "editMode"
        private const val KEY_EDIT_ITEM = "editItem"
        private const val KEY_BOARD_MODE = "boardMode"
        private const val KEY_CREATE_BOARD = "createBoard"
        private const val KEY_EDIT_BOARD = "editBoard"

        /** Photos of a person used unless they're chosen: enough angles for H3, with room left for others */
        const val PHOTOS_PER_PERSON = 4
        private const val MAX_UNDO = 30
        private const val STILL_PREFIX = "ComfyChair-still"
        // A still's one-frame clip, beside its picture: left out of the gallery
        const val STILL_CLIP_PREFIX = "ComfyChair-still-clip"
        private const val STILL_FRAME_NODE = "990001"
        private const val STILL_IMAGE_NODE = "990002"
        private const val LOG_TAG = "ReferenceToVideo"
    }

    override val initialState = ReferenceToVideoUiState()

    /** The app folder the references' files are kept in (each screen its own) */
    protected open val referencesDir = "r2v_references"

    /** Still only (the H3 Still screen): every job makes a still, the switch isn't offered */
    open val alwaysStill = false

    override val tag = "ReferenceToVideo"
    override val ownerId = OWNER_ID
    override val workflowType = WorkflowType.R2V
    override val prefsName = "ReferenceToVideoFragmentPrefs"
    override val videoFilePrefix = VideoUtils.FilePrefix.REFERENCE_TO_VIDEO
    override val previewKey: MediaStateHolder.MediaKey = MediaStateHolder.MediaKey.R2vPreview
    override fun videoKey(promptId: String): MediaStateHolder.MediaKey = MediaStateHolder.MediaKey.R2vVideo(promptId)
    override fun currentVideoPromptId(): String? = MediaStateHolder.getCurrentR2vPromptId()
    override fun clearCurrentVideoPromptId() = MediaStateHolder.clearCurrentR2vPromptId()
    // A new prompt starts as the main sections (People, Scene, Actions) to fill in
    override fun defaultPositivePrompt() = sh.hnet.comfychair.model.PromptSections.SKELETON

    override fun ReferenceToVideoUiState.params() = params
    override fun ReferenceToVideoUiState.withParams(params: GenerationParams) = copy(params = params)
    override fun ReferenceToVideoUiState.video() = video
    override fun ReferenceToVideoUiState.withVideo(video: VideoResult) = copy(video = video)
    override fun ReferenceToVideoUiState.workflows() = availableWorkflows
    override fun ReferenceToVideoUiState.withWorkflows(workflows: List<WorkflowItem>) = copy(availableWorkflows = workflows)

    /** MiniMax H3's range: up to ~1 megapixel (its 768p native canvas); 0.4 is the balanced default. */
    override fun validateMegapixels(megapixels: String): String? =
        ValidationUtils.validateMegapixels(megapixels, applicationContext, min = 0.01f, max = 1.0f,
            errorRes = R.string.error_megapixels_range_h3)

    override fun onInitialize() {
        super.onInitialize()
        // Stills have their own screen now (H3 → Still): Video always makes clips
        _uiState.update { it.copy(stillMode = alwaysStill) }
        // The references are kept in the app's files with their list, so they come back after a restart
        applicationContext?.let(::restoreSaved)
    }

    /** Brings back the cards, references and people, once; it needs no server, so it's there offline too. */
    open fun restoreSaved(appContext: Context) {
        val context = appContext.applicationContext
        if (restored) return
        restored = true
        savedContext = context
        viewModelScope.launch(Dispatchers.IO) {
            val items = loadSavedReferences(context)
            if (items.isNotEmpty() && _uiState.value.references.isEmpty()) {
                _uiState.update { it.copy(references = items) }
            }
            // The edit section's image or video and whether it's open
            val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            val edit = prefs.getString(KEY_EDIT_ITEM, null)?.let { json ->
                runCatching { itemsFromJson(context, "[$json]").firstOrNull() }.getOrNull()
            }
            _uiState.update {
                it.copy(
                    editMode = chosenEditMode ?: prefs.getBoolean(KEY_EDIT_MODE, false), editItem = it.editItem ?: edit,
                    boardMode = prefs.getBoolean(KEY_BOARD_MODE, true),
                    createBoard = if (it.createBoard == Board()) Board.fromJson(prefs.getString(KEY_CREATE_BOARD, null)) else it.createBoard,
                    editBoard = if (it.editBoard == Board()) Board.fromJson(prefs.getString(KEY_EDIT_BOARD, null)) else it.editBoard
                )
            }
            // Files nothing names any more (removed references, the old cache folder)
            val kept = (_uiState.value.references + listOfNotNull(_uiState.value.editItem)).map { it.file.name }.toSet()
            File(context.filesDir, referencesDir).listFiles()?.filter { it.name !in kept }?.forEach { it.delete() }
            File(context.cacheDir, referencesDir).deleteRecursively()
            // From now on every change of the cards and the list is saved
            launch {
                _uiState.map { Triple(it.boardMode, it.createBoard, it.editBoard) }.distinctUntilChanged().collect { (on, create, edited) ->
                    prefs.edit().putBoolean(KEY_BOARD_MODE, on).putString(KEY_CREATE_BOARD, create.toJson().toString())
                        .putString(KEY_EDIT_BOARD, edited.toJson().toString()).apply()
                }
            }
            launch { followPeople(context) }
            launch {
                _uiState.map { it.editItem }.distinctUntilChanged().collect { item ->
                    prefs.edit().putString(KEY_EDIT_ITEM, item?.let { itemToJson(it).toString() }).apply()
                }
            }
            _uiState.map { it.references }.distinctUntilChanged().collect { saveReferences(context, it) }
        }
    }

    /** Keeps the People library's faces as they are now. */
    protected suspend fun followPeople(context: Context) {
        PeopleStorage.changes.collect {
            val people = PeopleStorage(context).people()
            _uiState.update { it.copy(people = people) }
        }
    }

    protected var restored = false
    protected var savedContext: Context? = null

    protected fun itemToJson(item: ReferenceItem) = org.json.JSONObject().apply {
        put("id", item.id)
        put("kind", item.kind.name)
        put("file", item.file.name)
        put("extension", item.extension)
        put("mimeType", item.mimeType)
        put("name", item.name)
        put("hasSound", item.hasSound)
        put("withSound", item.withSound)
        item.serverName?.let { put("serverName", it) }
    }

    private fun saveReferences(context: Context, items: List<ReferenceItem>) {
        val array = org.json.JSONArray()
        items.forEach { array.put(itemToJson(it)) }
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().putString(KEY_REFERENCES, array.toString()).apply()
    }

    private fun loadSavedReferences(context: Context): List<ReferenceItem> {
        val json = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).getString(KEY_REFERENCES, null) ?: return emptyList()
        return itemsFromJson(context, json)
    }

    protected fun itemsFromJson(context: Context, json: String, dir: File = File(context.filesDir, referencesDir)): List<ReferenceItem> {
        return try {
            val array = org.json.JSONArray(json)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val file = File(dir, o.optString("file"))
                if (!file.exists()) return@mapNotNull null
                val kind = runCatching { ReferenceKind.valueOf(o.optString("kind")) }.getOrNull() ?: return@mapNotNull null
                val thumbnail = when (kind) {
                    ReferenceKind.IMAGE -> android.graphics.BitmapFactory.decodeFile(file.absolutePath)?.let { scaled(it, THUMB_MAX_PX) }
                    ReferenceKind.VIDEO -> VideoFrames.firstFrame(context, Uri.fromFile(file), THUMB_MAX_PX)
                    ReferenceKind.AUDIO -> null
                }
                ReferenceItem(
                    id = o.optString("id"),
                    kind = kind,
                    file = file,
                    extension = o.optString("extension"),
                    mimeType = o.optString("mimeType"),
                    name = o.optString("name"),
                    thumbnail = thumbnail,
                    hasSound = o.optBoolean("hasSound"),
                    withSound = o.optBoolean("withSound"),
                    serverName = o.optString("serverName").ifEmpty { null }
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    override fun onClearShownMedia() {
        super.onClearShownMedia()
        clearReferences()
    }

    /** Ready from the prompt alone, or with at least one image or video (audio alone isn't a reference MiniMax H3 can follow). */
    override fun hasValidConfiguration(): Boolean {
        val state = _uiState.value
        if (state.boardMode) {
            val job = boardJob(state)
            val enough = when {
                state.editMode -> state.editItem != null &&
                    (state.editBoard.own?.on == true || state.editBoard.cards.isNotEmpty() || (!alwaysStill && state.editBoard.editStyle != EditStyle.CHANGE))
                else -> job.references.isEmpty() || job.references.any { it.kind != ReferenceKind.AUDIO }
            }
            return enough && isReadyToGenerate(state.params.copy(positivePrompt = job.prompt))
        }
        // Create can run from the prompt alone (H3's references are all optional: it makes it from text)
        val ready = when {
            state.editMode -> state.editItem != null
            alwaysStill -> true
            else -> state.references.isEmpty() || state.references.any { it.kind != ReferenceKind.AUDIO }
        }
        return ready && isReadyToGenerate(state.params)
    }

    /** What Edit works on: an image on Still, a video on Video */
    val editKind: ReferenceKind get() = if (alwaysStill) ReferenceKind.IMAGE else ReferenceKind.VIDEO

    /** The prompt tag of the edited image or video, as the model is told about it */
    val editTag: String get() = if (alwaysStill) "<Picture 1>" else "<Video 1>"

    /** Create or Edit as chosen since the app started, which may be before this screen first opened and read what's saved */
    private var chosenEditMode: Boolean? = null

    /** Create or Edit (the H3 tab's switch), remembered */
    fun onEditModeChange(on: Boolean) {
        chosenEditMode = on
        _uiState.update { it.copy(editMode = on) }
        applicationContext?.getSharedPreferences(prefsName, Context.MODE_PRIVATE)?.edit()?.putBoolean(KEY_EDIT_MODE, on)?.apply()
    }

    // Cards: the prompt put together by dragging

    /** Each section's boards before their changes, for Undo */
    private val createUndo = ArrayDeque<Board>()
    private val editUndo = ArrayDeque<Board>()

    /** Cards, or the prompt written by hand (each keeps its own content). */
    open fun onBoardModeChange(on: Boolean) {
        _uiState.update { it.copy(boardMode = on) }
        val state = _uiState.value
        if (on || state.editMode || state.stillMode) return
        // The picture chosen on the cards to start from is still the start when the prompt is written by hand
        state.references.firstOrNull { it.kind == ReferenceKind.IMAGE && state.createBoard.pictureRoles[it.id] == PictureRole.START }?.let { sayStart(it.id) }
    }

    /** The prompt written by hand says itself which picture it starts from. */
    private fun sayStart(id: String) {
        val state = _uiState.value
        val number = state.references.filter { it.kind == ReferenceKind.IMAGE }.indexOfFirst { it.id == id } + 1
        if (number > 0) onPositivePromptChange(H3Layout.startingFrom(state.params.positivePrompt, number))
    }

    /** Changes the cards of the section shown; [undoable] steps can be taken back. */
    open fun changeBoard(undoable: Boolean = true, change: (Board) -> Board) {
        val state = _uiState.value
        val old = if (state.editMode) state.editBoard else state.createBoard
        val new = Moments.settle(change(old))
        if (new == old) return
        val undo = if (state.editMode) editUndo else createUndo
        if (undoable) {
            undo.addLast(old)
            if (undo.size > MAX_UNDO) undo.removeFirst()
        }
        showBoard(state.editMode, new)
    }

    /** Puts [lora] on Create's cards, whatever is shown, at its strength; false when there's no room for it. */
    fun useLora(lora: LoraSelection): Boolean {
        val old = _uiState.value.createBoard
        val new = old.copy(loras = Loras.put(old.loras, lora))
        if (!Loras.has(new.loras, lora.name)) return false
        LoraDetails.change(lora.name) { it.copy(strength = lora.strength) }
        if (new != old) {
            createUndo.addLast(old)
            if (createUndo.size > MAX_UNDO) createUndo.removeFirst()
            showBoard(false, new)
        }
        return true
    }

    /** The user's own version of the prompt, as it stands in [text]. */
    fun writeOwn(text: String) {
        val state = _uiState.value
        val before = state.board.own
        val tags = if (state.editMode && state.editItem == null && before != null) before.tags else boardJob(state).tags
        changeBoard(undoable = false) { it.copy(own = it.own?.takeIf { own -> own.on }?.typed(text, tags) ?: OwnPrompt(text, tags)) }
    }

    // The details filled in by the server's language model

    /** What the details are written for: this screen's cards, or the scene they're of. */
    fun detailsKey(state: ReferenceToVideoUiState): String = "$ownerId/${state.sceneId.orEmpty()}"

    /** How long the video is that the cards are for, in seconds. */
    protected open fun shotSeconds(state: ReferenceToVideoUiState): Int = ((state.params.length.toIntOrNull() ?: 0) / ClipLength.H3_FPS.toDouble()).roundToInt().coerceAtLeast(1)

    /** Who [SceneWriter] writes for when this screen asks. */
    val writesFor: String get() = ownerId

    /** The scene of [state] carries straight on from another. */
    protected open fun goesOn(state: ReferenceToVideoUiState): Boolean = false

    private fun pictures(job: BoardJob): List<Pair<String, File>> = job.references.filter { it.kind == ReferenceKind.IMAGE }
        .mapNotNull { item -> job.tags[item.id]?.firstOrNull { it.startsWith("<Picture") }?.let { it to item.file } }

    /**
     * What the video [state]'s cards come to is written out in full from, before it's made; null when it's made from the
     * prompt as it is: one the user has written, or one that says enough already.
     */
    fun toWrite(state: ReferenceToVideoUiState, job: BoardJob = boardJob(state)): SceneWriter.Ask? {
        if (!SceneWriter.automatic.value || state.editMode || alwaysStill || state.stillMode || state.board.own?.on == true) return null
        if (job.prompt.isBlank() || PromptSections.detailWords(job.prompt) >= Details.FULL) return null
        return SceneWriter.Ask(job.prompt, pictures(job), shotSeconds(state), goesOn(state))
    }

    /** The prompt of [job] as it was written out in full, if it was. */
    protected fun fullPrompt(state: ReferenceToVideoUiState, job: BoardJob): String = toWrite(state, job)?.let(SceneWriter::textOf) ?: job.prompt

    /** The LoRAs [state] is made with: those set in Options, and the cards' own. */
    private fun lorasOf(state: ReferenceToVideoUiState): List<LoraSelection> =
        if (state.boardMode) Loras.merge(state.params.loraChain, state.board.loras) else state.params.loraChain

    /** [prompt] with the words the LoRAs of [state] listen for. */
    fun withLoraWords(state: ReferenceToVideoUiState, prompt: String): String {
        LoraDetails.ensureLoaded(savedContext ?: return prompt)
        return Loras.withWords(prompt, lorasOf(state).map { LoraDetails.of(it.name).words })
    }

    /** Those said not to be on the server already */
    private val saidMissing = mutableSetOf<String>()

    /** [params] with the LoRAs of [state]. Those the server doesn't have are left out, as it would refuse the job. */
    protected suspend fun withLoras(params: GenerationParams, state: ReferenceToVideoUiState): GenerationParams {
        val available = ConnectionManager.modelCache.value.loras
        val (there, missing) = lorasOf(state).map { it to Loras.find(it, available) }.partition { it.second != null }
        val new = missing.map { Loras.label(it.first.name) }.filter { saidMissing.add(it) }
        val context = applicationContext
        if (new.isNotEmpty() && context != null) withContext(Dispatchers.Main) {
            android.widget.Toast.makeText(context, context.getString(R.string.lora_left_out, new.joinToString(", ")), android.widget.Toast.LENGTH_LONG).show()
        }
        return params.copy(loraChain = there.mapNotNull { it.second })
    }

    // An idea typed for tiny clips, in place of the cards

    /** [state] with nothing on its board but the people the idea has, what they wear, and the LoRAs. */
    private fun ideaState(state: ReferenceToVideoUiState): ReferenceToVideoUiState {
        val board = state.createBoard
        val cards = if (PromptHelper.idea.value.people && board.people.isNotEmpty()) board.cards.filter { it.isPerson || it.section == "People" } else emptyList()
        return state.copy(editMode = false, boardMode = true, references = emptyList(), createBoard = Board(cards, loras = board.loras))
    }

    /** What tiny clips of the idea are made from: the prompt written of it, or the user's own words, to be written out first like a card's. */
    fun ideaBoard(): Board {
        val idea = PromptHelper.idea.value
        val board = ideaState(_uiState.value).createBoard
        return if (idea.isWritten) board.copy(own = OwnPrompt(idea.text, idea.tags))
        else board.copy(cards = board.cards + Card("idea", "Actions", ideaTitle(), idea.text.trim()))
    }

    private fun ideaTitle(): String {
        val idea = PromptHelper.idea.value
        val words = if (!idea.isWritten) idea.text else PromptHelper.versions.value[PromptHelper.CLIP]?.mine?.prompt ?: idea.text
        return words.trim().replace(Regex("\\s+"), " ").take(60)
    }

    /** The idea was written out for other people than those who'd be in it now. */
    fun ideaIsOld(state: ReferenceToVideoUiState): Boolean = PromptHelper.idea.value.let { it.isWritten && it.basis != null && it.basis != boardJob(ideaState(state)).prompt }

    /** Has [rough] written out for H3, with the people on Create if they're to be in it; [readIdea] takes it from there. */
    fun writeIdea(rough: String) {
        val context = savedContext ?: return
        val state = ideaState(_uiState.value)
        val job = boardJob(state)
        val names = Aim.names(state.createBoard, "People")
        val who = state.createBoard.people.indices.map { i -> "<Subject ${i + 1}>".let { tag -> PromptHelp.Who(tag, names.filterValues { it == tag }.keys.toList()) } }
        val pictures = pictures(job)
        val data = org.json.JSONObject().put("idea", rough).put("shown", PromptHelper.idea.value.text).put("people", job.prompt).put("tags", ClipIdea.tagsJson(job.tags))
            .put("who", org.json.JSONArray(who.map { org.json.JSONArray(it.names) }))
        TextWriter.start(
            context, PromptHelper.CLIP, PromptHelp.clip(rough, job.prompt, who, pictures.map { it.first }, shotSeconds(state)), pictures.map { it.second },
            data.toString(), Details.MAX_LENGTH, PromptHelp.FOLDER, front = true
        )
    }

    /** The [answer] to [writeIdea], asked with [data], becomes the idea's text, to look over and change; null when there's nothing in it. */
    fun readIdea(answer: String, data: org.json.JSONObject): PromptHelp.Answer? {
        val people = data.optString("people")
        val names = data.optJSONArray("who") ?: org.json.JSONArray()
        val who = (0 until names.length()).map { i -> PromptHelp.Who("<Subject ${i + 1}>", names.optJSONArray(i)?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()) }
        val text = PromptHelp.readClip(answer, data.optString("idea"), people, who) ?: return null
        PromptHelper.changeIdea { it.copy(text = text, basis = people, tags = ClipIdea.tagsOf(data.optJSONObject("tags"))) }
        return PromptHelp.Answer(text)
    }

    /**
     * Has the scenes of [states] written out in full where that's still to be done, and then does [make], whichever
     * screen is shown meanwhile.
     *
     * @return false when nothing needs writing: [make] isn't done
     */
    fun writeFirst(states: List<ReferenceToVideoUiState>, make: suspend () -> Unit): Boolean {
        val asks = states.mapNotNull { toWrite(it) }.filter { SceneWriter.textOf(it) == null }
        if (asks.isEmpty()) return false
        SceneWriter.scope.launch { SceneWriter.awake { if (ownerId in SceneWriter.write(mapOf(ownerId to asks))) make() } }
        return true
    }

    /** Has the prompt, as the cards or the user have it now, written out in full; [useDetails] takes it from there. */
    fun fillInDetails() {
        val context = savedContext ?: return
        val state = _uiState.value
        if (state.editMode) return
        val job = boardJob(state)
        if (job.prompt.isBlank()) return
        val pictures = job.references.filter { it.kind == ReferenceKind.IMAGE }
        val question = Details.question(
            job.prompt, pictures.mapNotNull { item -> job.tags[item.id]?.firstOrNull { it.startsWith("<Picture") } },
            if (alwaysStill || state.stillMode) null else shotSeconds(state)
        )
        val data = OwnPrompt(job.prompt, job.tags, on = state.board.own?.on == true).toJson()
        TextWriter.start(context, detailsKey(state), question, pictures.map { it.file }, data.toString(), Details.MAX_LENGTH)
    }

    /** The details that have come in for the cards shown become their prompt, to look over and change. */
    fun useDetails() {
        val context = savedContext ?: return
        val state = _uiState.value
        if (state.editMode) return
        val key = detailsKey(state)
        val done = TextWriter.take(key) ?: return
        val asked = OwnPrompt.fromJson(org.json.JSONObject(done.data)) ?: return
        val text = Details.merge(asked.text, done.answer.orEmpty()) ?: return TextWriter.failed(context, key)
        val now = boardJob(state).tags
        changeBoard(undoable = false) { board ->
            // The user's own words from before, if they had any, to go back to
            val own = board.own?.takeIf { it.text.isNotBlank() }
            board.copy(own = OwnPrompt(OwnPrompt.retag(text, asked.tags, now), now, before = own?.with(now), version = (own?.version ?: 0) + 1))
        }
    }

    /** Back to what the prompt was before the details. */
    fun undoDetails() = changeBoard(undoable = false) { board ->
        val own = board.own ?: return@changeBoard board
        val before = own.before
        board.copy(own = if (before == null) own.copy(on = false) else own.copy(text = before, before = null, version = own.version + 1))
    }

    /** The user's own version is used, or kept for later while the cards are. */
    fun useOwn(on: Boolean) = changeBoard(undoable = false) { it.copy(own = it.own?.copy(on = on)) }

    /** Shows another [board] in Create with its [references]; there's nothing of it to undo yet. */
    protected fun openBoard(sceneId: String, board: Board, references: List<ReferenceItem>) {
        createUndo.clear()
        _uiState.update {
            it.copy(sceneId = sceneId, createBoard = board, references = references, canUndoCreate = false, boardMode = true, editMode = false)
        }
    }

    private fun showBoard(edit: Boolean, board: Board) = _uiState.update {
        (if (edit) it.copy(editBoard = board) else it.copy(createBoard = board))
            .copy(canUndoCreate = createUndo.isNotEmpty(), canUndoEdit = editUndo.isNotEmpty())
    }

    fun undoBoard() {
        val edit = _uiState.value.editMode
        val last = (if (edit) editUndo else createUndo).removeLastOrNull() ?: return
        // Undo is for the cards: what's been written since stays
        val own = (if (edit) _uiState.value.editBoard else _uiState.value.createBoard).own
        val board = if (own == null) last else last.copy(own = own)
        showBoard(edit, board)
    }

    /** The photos of each person on [state]'s board, by their card's id: a fair share of the image places left. */
    private fun boardPhotos(state: ReferenceToVideoUiState): Map<String, List<String>> {
        val taken = if (state.editMode) (if (alwaysStill) 1 else 0) else state.references.count { it.kind == ReferenceKind.IMAGE }
        val wanted = state.board.people.mapNotNull { card ->
            val person = state.people.firstOrNull { it.id == card.personId } ?: return@mapNotNull null
            val chosen = card.photos.filter { it in person.photos }
            card.id to chosen.ifEmpty { person.photos.take(PHOTOS_PER_PERSON) }
        }
        val share = wanted.associate { it.first to 0 }.toMutableMap()
        var free = (MAX_IMAGES - taken).coerceAtLeast(0)
        // One each in turn, so nobody is left out while another has several
        while (free > 0) {
            var given = false
            for ((id, photos) in wanted) {
                if (free > 0 && share.getValue(id) < photos.size) {
                    share[id] = share.getValue(id) + 1
                    free--
                    given = true
                }
            }
            if (!given) break
        }
        return wanted.associate { (id, photos) -> id to photos.take(share.getValue(id)) }
    }

    /** The files of the photos that go along with the people on the board, by their card's id. */
    fun boardPhotoFiles(state: ReferenceToVideoUiState): List<Pair<Card, File>> {
        val context = savedContext ?: return emptyList()
        val storage = PeopleStorage(context)
        val photos = boardPhotos(state)
        return state.board.people.flatMap { card ->
            val person = state.people.firstOrNull { it.id == card.personId } ?: return@flatMap emptyList()
            photos[card.id].orEmpty().map { card to storage.photoFile(person, it) }
        }
    }

    /**
     * The recordings of the voices of those who say something on [state]'s board, by their card's id: as many as there
     * are sound places left beside [shown]. H3 takes sounds only along with something to see.
     */
    private fun boardVoices(state: ReferenceToVideoUiState, shown: List<ReferenceItem>): List<Pair<String, ReferenceItem>> {
        val context = savedContext ?: return emptyList()
        if (state.stillMode || shown.none { it.kind != ReferenceKind.AUDIO }) return emptyList()
        val free = MAX_AUDIOS - shown.tags().values.flatten().count { it.startsWith("<Audio") }
        val board = state.board
        val storage = PeopleStorage(context)
        return board.cards.filter { it.isSpeech }.flatMap(board::doersOf).distinct().mapNotNull { card ->
            val person = state.people.firstOrNull { it.id == card.personId } ?: return@mapNotNull null
            val file = storage.recordingFile(person) ?: return@mapNotNull null
            card.id to ReferenceItem("${card.id}/voice", ReferenceKind.AUDIO, file, file.extension.lowercase().ifEmpty { "mp3" },
                android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "audio/mpeg", file.name)
        }.take(free.coerceAtLeast(0))
    }

    /** Those of [state]'s people who come in during the shot, by their cards' ids: only a scene can carry on without them. */
    protected open fun arriving(state: ReferenceToVideoUiState): Set<String> = emptySet()

    /** The prompt the cards of [state] come to, and what goes with it. */
    fun boardJob(state: ReferenceToVideoUiState = _uiState.value): BoardJob {
        val board = state.board
        val photos = boardPhotoFiles(state).map { (card, file) ->
            val extension = file.extension.lowercase().ifEmpty { "png" }
            card.id to ReferenceItem("${card.id}/${file.name}", ReferenceKind.IMAGE, file, extension,
                if (extension == "png") "image/png" else "image/jpeg", file.name)
        }
        val shown = if (state.editMode) listOfNotNull(state.editItem) + photos.map { it.second }
        else photos.map { it.second } + state.references
        val voices = boardVoices(state, shown)
        // Voices last, so the numbers of the other sounds stay theirs
        val references = shown + voices.map { it.second }
        val tags = references.tags()
        fun number(item: ReferenceItem) = tags[item.id]?.lastOrNull()?.filter(Char::isDigit)?.toIntOrNull() ?: 1
        val named = tags.mapKeys { (id, _) -> if (state.editMode && id == state.editItem?.id) BoardJob.EDITED else id }
        // While Edit has nothing to change, the numbers mean nothing: the text waits as it is
        val own = board.own?.takeIf { it.on }?.let { if (state.editMode && state.editItem == null) it.text else it.with(named) }
        val prompt = own ?: BoardPrompt.write(board, BoardPrompt.Media(
            edit = state.editMode,
            editTag = editTag,
            personPictures = photos.groupBy({ it.first }, { number(it.second) }),
            descriptions = board.people.mapNotNull { card ->
                state.people.firstOrNull { it.id == card.personId }?.let { card.id to it.description }
            }.toMap(),
            pictures = if (state.editMode) emptyList() else state.references.filter { it.kind == ReferenceKind.IMAGE }.map { number(it) to board.roleOf(it.id) },
            videos = references.count { it.kind == ReferenceKind.VIDEO },
            audios = tags.values.flatten().count { it.startsWith("<Audio") } - voices.size,
            wardrobes = board.people.mapNotNull { card ->
                state.people.firstOrNull { it.id == card.personId }?.let { card.id to it.wardrobe }
            }.toMap(),
            recordings = voices.associate { (id, item) -> id to number(item) },
            arriving = arriving(state)
        ))
        return BoardJob(prompt, references, named)
    }

    /**
     * A watched video's notes put to use: the clip as the first video of Create (so <Video 1> is the one its notes
     * speak of), or as Edit's video, with [cards] as the board.
     */
    fun useWatched(context: Context, clip: File, name: String, cards: List<Card>, edit: Boolean, style: EditStyle = EditStyle.CHANGE) {
        viewModelScope.launch(Dispatchers.IO) {
            val item = try {
                val dir = File(context.filesDir, referencesDir).apply { mkdirs() }
                val id = UUID.randomUUID().toString()
                val file = File(dir, "$id.mp4")
                clip.copyTo(file, overwrite = true)
                val hasSound = hasAudioTrack(file)
                ReferenceItem(id, ReferenceKind.VIDEO, file, "mp4", "video/mp4", "$name.mp4",
                    VideoFrames.firstFrame(context, Uri.fromFile(file), THUMB_MAX_PX), hasSound = hasSound, withSound = hasSound)
            } catch (e: Exception) {
                DebugLogger.w(LOG_TAG, "Watched video not used: ${e.javaClass.simpleName}")
                _events.emit(GenerationScreenEvent.ShowToast(R.string.error_reference_unreadable))
                return@launch
            }
            withContext(Dispatchers.Main) {
                if (edit) {
                    replaceEditItem(item)
                } else {
                    val before = _uiState.value.references
                    // The same clip used before moves out for this one; else the last video does when all places are taken
                    val videos = before.filter { it.kind == ReferenceKind.VIDEO }
                    val out = videos.firstOrNull { it.name == item.name } ?: videos.lastOrNull().takeIf { videos.size >= MAX_VIDEOS }
                    _uiState.update { it.copy(references = listOf(item) + (before - listOfNotNull(out).toSet())) }
                    retagPrompt(before, _uiState.value.references)
                    out?.let { withContext(Dispatchers.IO) { it.file.delete() } }
                    onEditModeChange(false)
                }
                _uiState.update { it.copy(boardMode = true, viewMode = ReferenceToVideoViewMode.SOURCE) }
                changeBoard { it.copy(cards = cards, editStyle = if (edit) style else it.editStyle, own = it.own?.copy(on = false)) }
            }
        }
    }

    private fun replaceEditItem(item: ReferenceItem?) {
        if (item == null) {
            viewModelScope.launch { _events.emit(GenerationScreenEvent.ShowToast(R.string.error_reference_unreadable)) }
            return
        }
        val old = _uiState.value.editItem
        chosenEditMode = true
        _uiState.update { it.copy(editItem = item, editMode = true) }
        applicationContext?.getSharedPreferences(prefsName, Context.MODE_PRIVATE)?.edit()?.putBoolean(KEY_EDIT_MODE, true)?.apply()
        if (old != null && old.file != item.file) old.file.delete()
    }

    /** The image or video to edit, picked on the device */
    fun setEditFromDevice(context: Context, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            replaceEditItem(runCatching { readReference(context, uri, editKind) }.getOrNull())
        }
    }

    /** The image or video to edit, from the server's input folder */
    fun setEditFromServer(context: Context, name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            replaceEditItem(runCatching { readServerReference(context, name, editKind) }.getOrNull())
        }
    }

    /** An image to edit (Still): sent from a result or the gallery, or the edited image after crop or erase */
    fun setEditBitmap(context: Context, bitmap: Bitmap) {
        viewModelScope.launch(Dispatchers.IO) {
            val item = try {
                val dir = File(context.filesDir, referencesDir).apply { mkdirs() }
                val id = UUID.randomUUID().toString()
                val file = File(dir, "$id.png")
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                ReferenceItem(id, ReferenceKind.IMAGE, file, "png", "image/png", "image.png", scaled(bitmap, THUMB_MAX_PX))
            } catch (e: Exception) {
                null
            }
            replaceEditItem(item)
        }
    }

    /** A video to edit (Video): sent from a result or the gallery */
    fun setEditVideoBytes(context: Context, bytes: ByteArray) {
        viewModelScope.launch(Dispatchers.IO) {
            val item = try {
                if (bytes.size > MAX_REFERENCE_BYTES) null else {
                    val dir = File(context.filesDir, referencesDir).apply { mkdirs() }
                    val id = UUID.randomUUID().toString()
                    val file = File(dir, "$id.mp4")
                    file.writeBytes(bytes)
                    val hasSound = hasAudioTrack(file)
                    ReferenceItem(id, ReferenceKind.VIDEO, file, "mp4", "video/mp4", "video.mp4",
                        VideoFrames.firstFrame(context, Uri.fromFile(file), THUMB_MAX_PX), hasSound = hasSound, withSound = hasSound)
                }
            } catch (e: Exception) {
                null
            }
            replaceEditItem(item)
        }
    }

    fun clearEditItem() {
        val old = _uiState.value.editItem ?: return
        _uiState.update { it.copy(editItem = null) }
        viewModelScope.launch(Dispatchers.IO) { old.file.delete() }
    }


    /** Still mode: a short clip is made and its middle frame saved to the gallery as an image. */
    fun onStillModeChange(on: Boolean) {
        if (alwaysStill) return
        _uiState.update { it.copy(stillMode = on) }
        applicationContext?.getSharedPreferences(prefsName, Context.MODE_PRIVATE)?.edit()?.putBoolean(KEY_STILL_MODE, on)?.apply()
    }

    /** A Still mode job's clip (its SaveVideo prefix says so, whatever else was queued meanwhile): its middle frame is saved. */
    // Still jobs make a picture only
    override val acceptsPictureResult: Boolean get() = _uiState.value.stillMode

    /** A Still job's picture: saved to the device's Pictures as before. */
    override fun onPictureFetched(bitmap: android.graphics.Bitmap, outputs: List<GenerationOutput>) {
        if (outputs.none { it.filename.contains(STILL_PREFIX) }) return
        val context = applicationContext ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val saved = MediaExport.saveImage(context, bitmap, "ComfyChair-still")
            _events.emit(GenerationScreenEvent.ShowToast(if (saved) R.string.msg_still_saved else R.string.error_still_not_saved))
        }
    }

    override fun onVideoFetched(uri: Uri, outputs: List<GenerationOutput>) {
        if (outputs.none { it.filename.contains(STILL_PREFIX) }) return
        val context = applicationContext ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val frame = VideoFrames.middleFrame(context, uri)
            val saved = frame != null && MediaExport.saveImage(context, frame, "ComfyChair-still")
            _events.emit(GenerationScreenEvent.ShowToast(if (saved) R.string.msg_still_saved else R.string.error_still_not_saved))
        }
    }

    fun onViewModeChange(mode: ReferenceToVideoViewMode) {
        _uiState.update { it.copy(viewMode = mode) }
    }

    /** Put a reference's tag(s) at the end of the prompt. */
    fun insertTag(item: ReferenceItem) {
        val tags = _uiState.value.references.tags()[item.id]?.joinToString(" ") ?: return
        val prompt = _uiState.value.params.positivePrompt
        val separator = if (prompt.isEmpty() || prompt.endsWith(" ") || prompt.endsWith("\n")) "" else " "
        onPositivePromptChange(prompt + separator + tags)
    }

    /** Edit: put the edited item's tag in the prompt */
    fun insertEditTag() {
        val prompt = _uiState.value.params.positivePrompt
        if (prompt.contains(editTag)) return
        val separator = if (prompt.isEmpty() || prompt.endsWith(" ") || prompt.endsWith("\n")) "" else " "
        onPositivePromptChange(prompt + separator + editTag)
    }

    /** A reference image at full size, to edit: from the server for a server file, else its stored copy. */
    suspend fun loadForEditing(item: ReferenceItem): Bitmap? = withContext(Dispatchers.IO) {
        if (item.kind != ReferenceKind.IMAGE) return@withContext null
        item.serverName?.let { SourceUploads.serverImage(it) }
            ?: runCatching { android.graphics.BitmapFactory.decodeFile(item.file.absolutePath) }.getOrNull()
    }

    /** Replace a reference image with its edited version: stored like a device pick, so it's uploaded when generating. */
    fun replaceReferenceImage(context: Context, id: String, bitmap: Bitmap) {
        val old = _uiState.value.references.firstOrNull { it.id == id } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val dir = File(context.filesDir, referencesDir).apply { mkdirs() }
            val file = File(dir, "${UUID.randomUUID()}.png")
            try {
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } catch (e: Exception) {
                DebugLogger.w(LOG_TAG, "Edited reference not stored: ${e.javaClass.simpleName}")
                _events.emit(GenerationScreenEvent.ShowToast(R.string.error_reference_unreadable))
                return@launch
            }
            val edited = old.copy(file = file, extension = "png", mimeType = "image/png",
                thumbnail = scaled(bitmap, THUMB_MAX_PX), serverName = null)
            _uiState.update { state -> state.copy(references = state.references.map { if (it.id == id) edited else it }) }
            old.file.delete()
        }
    }

    /**
     * Swap a reference for another file of the same kind, in the same place: it keeps its position and so its tag
     * (<Picture 2> stays <Picture 2>), and the prompt is left as it is.
     */
    fun swapReferenceFromDevice(context: Context, id: String, uri: Uri) {
        val old = _uiState.value.references.firstOrNull { it.id == id } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            swapIn(id, runCatching { readReference(context, uri, old.kind) }.getOrNull())
        }
    }

    /** As [swapReferenceFromDevice], with a file of the server's input folder. */
    fun swapReferenceFromServer(context: Context, id: String, name: String) {
        val old = _uiState.value.references.firstOrNull { it.id == id } ?: return
        if (old.kind == ReferenceKind.AUDIO) return
        viewModelScope.launch(Dispatchers.IO) {
            swapIn(id, runCatching { readServerReference(context, name, old.kind) }.getOrNull())
        }
    }

    private suspend fun swapIn(id: String, item: ReferenceItem?) {
        if (item == null) {
            _events.emit(GenerationScreenEvent.ShowToast(R.string.error_reference_unreadable))
            return
        }
        withContext(Dispatchers.Main) {
            val old = _uiState.value.references.firstOrNull { it.id == id }
            if (old == null) {
                item.file.delete()
                return@withContext
            }
            val before = _uiState.value.references
            val swapped = item.copy(id = id)
            _uiState.update { state -> state.copy(references = state.references.map { if (it.id == id) swapped else it }) }
            // Only a change in soundtrack (a video with or without sound) can move any tag
            retagPrompt(before, _uiState.value.references)
            _events.emit(GenerationScreenEvent.ShowToast(R.string.msg_reference_swapped))
            if (old.file != swapped.file) withContext(Dispatchers.IO) { old.file.delete() }
        }
    }

    /**
     * Recreate an output: its prompt, its seed (fixed, so the same picture comes back unless something is changed) and
     * the references it was made from, by their names in the server's input folder, in their original order.
     */
    fun applyRecipe(context: Context, metadata: sh.hnet.comfychair.util.GenerationMetadata) {
        viewModelScope.launch(Dispatchers.IO) {
            val items = metadata.references.mapNotNull { (kind, name) ->
                val k = when (kind) {
                    "video" -> ReferenceKind.VIDEO
                    "audio" -> ReferenceKind.AUDIO
                    else -> ReferenceKind.IMAGE
                }
                runCatching { readServerReference(context, name, k) }.getOrNull()
            }
            val missing = metadata.references.size - items.size
            withContext(Dispatchers.Main) {
                val old = _uiState.value.references
                // A recipe is a written prompt
                _uiState.update { it.copy(references = items, editMode = false, boardMode = false, viewMode = ReferenceToVideoViewMode.SOURCE) }
                applicationContext?.getSharedPreferences(prefsName, Context.MODE_PRIVATE)?.edit()?.putBoolean(KEY_EDIT_MODE, false)?.apply()
                metadata.positivePrompt?.let { onPositivePromptChange(sh.hnet.comfychair.model.PromptSections.fromModel(it) ?: it) }
                metadata.seed?.let { seed ->
                    if (_uiState.value.params.randomSeed) onRandomSeedToggle()
                    onSeedChange(seed.toString())
                }
                withContext(Dispatchers.IO) { old.forEach { it.file.delete() } }
                _events.emit(GenerationScreenEvent.ShowToast(if (missing > 0) R.string.msg_recipe_partly else R.string.msg_recipe_loaded))
            }
        }
    }

    // Saved sets: the references and the prompt, kept under a name to load again later

    private fun setsDir(context: Context) = File(context.filesDir, "${referencesDir}_sets")

    /** The saved sets, newest first. */
    suspend fun listSets(context: Context): List<ReferenceSet> = withContext(Dispatchers.IO) {
        setsDir(context).listFiles()?.mapNotNull { dir ->
            val o = runCatching { org.json.JSONObject(File(dir, SET_FILE).readText()) }.getOrNull() ?: return@mapNotNull null
            val items = o.optJSONArray("items") ?: org.json.JSONArray()
            val firstImage = (0 until items.length()).mapNotNull { items.optJSONObject(it) }
                .firstOrNull { it.optString("kind") != ReferenceKind.AUDIO.name }
            val thumbnail = firstImage?.let { first ->
                val file = File(dir, first.optString("file"))
                if (first.optString("kind") == ReferenceKind.IMAGE.name) {
                    runCatching { android.graphics.BitmapFactory.decodeFile(file.absolutePath)?.let { scaled(it, THUMB_MAX_PX) } }.getOrNull()
                } else {
                    runCatching { VideoFrames.firstFrame(context, Uri.fromFile(file), THUMB_MAX_PX) }.getOrNull()
                }
            }
            ReferenceSet(dir.name, o.optString("name"), o.optString("prompt"), items.length(), o.optLong("saved"), thumbnail)
        }.orEmpty().sortedByDescending { it.saved }
    }

    /** Save the current references and prompt as a set called [name] (a set of that name is replaced). */
    suspend fun saveSet(context: Context, name: String) {
        val state = _uiState.value
        val references = state.references
        // With cards, the prompt they come to is kept too, for the list
        val prompt = if (state.boardMode) boardJob(state.copy(editMode = false)).prompt else state.params.positivePrompt
        withContext(Dispatchers.IO) {
            val ok = try {
                val root = setsDir(context).apply { mkdirs() }
                // Same name: replace that set
                root.listFiles()?.forEach { dir ->
                    val existing = runCatching { org.json.JSONObject(File(dir, SET_FILE).readText()).optString("name") }.getOrNull()
                    if (existing.equals(name, ignoreCase = true)) dir.deleteRecursively()
                }
                val dir = File(root, UUID.randomUUID().toString()).apply { mkdirs() }
                val items = org.json.JSONArray()
                references.forEach { item ->
                    item.file.copyTo(File(dir, item.file.name), overwrite = true)
                    items.put(itemToJson(item))
                }
                File(dir, SET_FILE).writeText(org.json.JSONObject().apply {
                    put("name", name)
                    put("prompt", prompt)
                    if (state.boardMode) put("board", state.createBoard.toJson().toString())
                    put("saved", System.currentTimeMillis())
                    put("items", items)
                }.toString())
                true
            } catch (e: Exception) {
                DebugLogger.w(LOG_TAG, "Set not saved: ${e.javaClass.simpleName}")
                false
            }
            _events.emit(GenerationScreenEvent.ShowToast(if (ok) R.string.msg_set_saved else R.string.error_set_not_saved))
        }
    }

    /** Load a saved set: its references replace the current ones, and its prompt replaces the prompt. */
    fun loadSet(context: Context, setId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val loaded = try {
                val dir = File(setsDir(context), setId)
                val o = org.json.JSONObject(File(dir, SET_FILE).readText())
                val saved = itemsFromJson(context, (o.optJSONArray("items") ?: org.json.JSONArray()).toString(), dir)
                // Copies in the working folder, so the set itself stays as saved
                val work = File(context.filesDir, referencesDir).apply { mkdirs() }
                val items = saved.map { item ->
                    val copy = File(work, "${UUID.randomUUID()}.${item.file.extension.ifEmpty { item.extension }}")
                    item.file.copyTo(copy, overwrite = true)
                    item.copy(file = copy)
                }
                Triple(items, o.optString("prompt"), o.optString("board").takeIf { it.isNotEmpty() }?.let(Board::fromJson))
            } catch (e: Exception) {
                DebugLogger.w(LOG_TAG, "Set not loaded: ${e.javaClass.simpleName}")
                null
            }
            if (loaded == null) {
                _events.emit(GenerationScreenEvent.ShowToast(R.string.error_set_not_loaded))
                return@launch
            }
            withContext(Dispatchers.Main) {
                val old = _uiState.value.references
                _uiState.update {
                    it.copy(references = loaded.first, editMode = false, boardMode = loaded.third != null, viewMode = ReferenceToVideoViewMode.SOURCE)
                }
                applicationContext?.getSharedPreferences(prefsName, Context.MODE_PRIVATE)?.edit()?.putBoolean(KEY_EDIT_MODE, false)?.apply()
                val board = loaded.third
                if (board != null) changeBoard { board } else onPositivePromptChange(loaded.second)
                withContext(Dispatchers.IO) { old.forEach { it.file.delete() } }
                _events.emit(GenerationScreenEvent.ShowToast(R.string.msg_set_loaded))
            }
        }
    }

    suspend fun deleteSet(context: Context, setId: String) {
        withContext(Dispatchers.IO) { File(setsDir(context), setId).deleteRecursively() }
    }

    /** Pass a video's soundtrack on with it, or not. */
    fun onReferenceSoundChange(id: String, withSound: Boolean) {
        val before = _uiState.value.references
        _uiState.update { state ->
            state.copy(references = state.references.map { if (it.id == id && it.hasSound) it.copy(withSound = withSound) else it })
        }
        retagPrompt(before, _uiState.value.references)
    }

    /**
     * Keep the prompt's tags pointing at the same references after the list changed: a removed reference renumbers
     * the ones after it (<Picture 3> becomes <Picture 2>), so the prompt's tags are renumbered the same way, and the
     * removed reference's own tags are taken out.
     */
    /** Add references at the end, keeping the prompt's tags right (a video's soundtrack renumbers the audio clips). */
    private suspend fun appendReferences(items: List<ReferenceItem>) = withContext(Dispatchers.Main) {
        val before = _uiState.value.references
        _uiState.update { it.copy(references = it.references + items, viewMode = ReferenceToVideoViewMode.SOURCE) }
        retagPrompt(before, _uiState.value.references)
    }

    /**
     * A prepared workflow made into a Still mode job: its upscale switch off (a still needs one frame, not every frame
     * upscaled) and its clip saved under a prefix that marks it, so the right result is turned into a still.
     */
    private fun stillWorkflow(json: String): String = try {
        val root = org.json.JSONObject(json)
        val prompt = root.optJSONObject("nodes") ?: root
        val hasUpscaler = prompt.keys().asSequence().any { prompt.optJSONObject(it)?.optString("class_type") == "UpscaleModelLoader" }
        if (hasUpscaler) {
            prompt.keys().forEach { key ->
                val node = prompt.optJSONObject(key) ?: return@forEach
                val inputs = node.optJSONObject("inputs") ?: return@forEach
                val switch = inputs.opt("switch")
                if (node.optString("class_type") == "ComfySwitchNode" && (switch is Boolean || switch == "true" || switch == "false")) {
                    inputs.put("switch", false)
                }
            }
        }
        // One frame of the clip (its middle, as before), saved as a picture: the only file the job leaves (no video)
        val createVideo = prompt.keys().asSequence().firstOrNull { prompt.optJSONObject(it)?.optString("class_type") == "CreateVideo" }
        val frames = createVideo?.let { prompt.optJSONObject(it)?.optJSONObject("inputs")?.optJSONArray("images") }
        if (createVideo != null && frames != null) {
            prompt.put(STILL_FRAME_NODE, org.json.JSONObject()
                .put("class_type", "ImageFromBatch")
                .put("inputs", org.json.JSONObject().put("image", frames).put("batch_index", STILL_LENGTH / 2).put("length", 1)))
            prompt.put(STILL_IMAGE_NODE, org.json.JSONObject()
                .put("class_type", "SaveImage")
                .put("inputs", org.json.JSONObject().put("images", org.json.JSONArray().put(STILL_FRAME_NODE).put(0)).put("filename_prefix", STILL_PREFIX)))
            // The video's own steps go: ComfyUI runs only what an output needs
            val videoNodes = prompt.keys().asSequence().filter {
                prompt.optJSONObject(it)?.optString("class_type") in setOf("CreateVideo", "SaveVideo")
            }.toList()
            videoNodes.forEach { prompt.remove(it) }
        } else {
            prompt.keys().forEach { key ->
                val node = prompt.optJSONObject(key) ?: return@forEach
                if (node.optString("class_type") == "SaveVideo") node.optJSONObject("inputs")?.put("filename_prefix", STILL_PREFIX)
            }
        }
        root.toString()
    } catch (_: Exception) {
        json
    }

    private fun retagPrompt(before: List<ReferenceItem>, after: List<ReferenceItem>) {
        val prompt = OwnPrompt.retag(_uiState.value.params.positivePrompt, before.tags(), after.tags())
        if (prompt != _uiState.value.params.positivePrompt) onPositivePromptChange(prompt)
    }

    fun removeReference(id: String) {
        val item = _uiState.value.references.firstOrNull { it.id == id } ?: return
        val before = _uiState.value.references
        _uiState.update { state -> state.copy(references = state.references.filterNot { it.id == id }) }
        retagPrompt(before, _uiState.value.references)
        viewModelScope.launch(Dispatchers.IO) { item.file.delete() }
    }

    /** Clear all (owner's ask): the prompt back to its sections, the references and the Edit item gone. */
    open fun clearAll() {
        if (_uiState.value.boardMode) {
            // Only what the section shows; the prompt written by hand is another thing
            if (_uiState.value.editMode) clearEditItem() else clearReferences()
            changeBoard { Board() }
            return
        }
        clearReferences()
        clearEditItem()
        resetPromptToDefault()
    }

    private fun clearReferences() {
        val items = _uiState.value.references
        _uiState.update { it.copy(references = emptyList()) }
        viewModelScope.launch(Dispatchers.IO) { items.forEach { it.file.delete() } }
    }

    /** A file picked on the device as a reference of [kind]: copied to the cache, with a thumbnail where it has one. */
    fun addReference(context: Context, uri: Uri, kind: ReferenceKind) {
        val limitMessage = limitMessage(kind)
        if (limitMessage != null) {
            viewModelScope.launch { _events.emit(GenerationScreenEvent.ShowToast(limitMessage)) }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val item = try {
                readReference(context, uri, kind)
            } catch (e: Exception) {
                DebugLogger.w(LOG_TAG, "Reference not read: ${e.javaClass.simpleName}")
                null
            }
            if (item == null) {
                _events.emit(GenerationScreenEvent.ShowToast(R.string.error_reference_unreadable))
                return@launch
            }
            // Checked again: another pick may have filled the last place meanwhile
            if (limitMessage(kind) != null) {
                item.file.delete()
                _events.emit(GenerationScreenEvent.ShowToast(limitMessage(kind)!!))
                return@launch
            }
            appendReferences(listOf(item))
        }
    }

    /**
     * A person of the People library: their photos as reference images (as many as still fit), and their name with
     * the photos' tags at the end of the prompt, e.g. "Sarah (<Picture 1> <Picture 2>)".
     */
    /**
     * A person as MiniMax H3 reads them: their name and image tags, with several images said to be one person, and their
     * description. The tags stay in one pair of parentheses, so removing references (which drops their tags) leaves it
     * readable. Written in English, the language the model follows best.
     */
    private fun personPrompt(name: String, description: String, tags: List<String>): String {
        val described = description.trim().trimEnd('.').takeIf { it.isNotEmpty() }
        val group = tags.joinToString(" ")
        return if (tags.size > 1) {
            "$name ($group): the same person in each of these images" + (described?.let { ", $it" } ?: "") + "."
        } else {
            "$name ($group)" + (described?.let { ", $it" } ?: "") + "."
        }
    }

    fun addPerson(context: Context, personId: String, photos: List<String>? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val storage = PeopleStorage(context)
            val person = storage.person(personId) ?: return@launch
            if (person.photos.isEmpty()) {
                _events.emit(GenerationScreenEvent.ShowToast(R.string.msg_person_no_photos))
                return@launch
            }
            val free = MAX_IMAGES - _uiState.value.references.count { it.kind == ReferenceKind.IMAGE }
            if (free <= 0) {
                _events.emit(GenerationScreenEvent.ShowToast(R.string.msg_reference_limit_images))
                return@launch
            }
            val dir = File(context.filesDir, referencesDir).apply { mkdirs() }
            val chosen = photos?.filter { it in person.photos } ?: person.photos
            val items = chosen.take(free).mapNotNull { photo ->
                try {
                    val source = storage.photoFile(person, photo)
                    val id = UUID.randomUUID().toString()
                    val extension = source.extension.lowercase().ifEmpty { "png" }
                    val mimeType = if (extension == "png") "image/png" else "image/jpeg"
                    val file = File(dir, "$id.$extension")
                    source.copyTo(file, overwrite = true)
                    val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }
                    val thumbnail = android.graphics.BitmapFactory.decodeFile(file.absolutePath, options)
                    ReferenceItem(id, ReferenceKind.IMAGE, file, extension, mimeType, "${person.name} $photo", thumbnail)
                } catch (e: Exception) {
                    DebugLogger.w(LOG_TAG, "Person photo not read: ${e.javaClass.simpleName}")
                    null
                }
            }
            if (items.isEmpty()) {
                _events.emit(GenerationScreenEvent.ShowToast(R.string.error_reference_unreadable))
                return@launch
            }
            if (items.size < chosen.size) {
                _events.emit(GenerationScreenEvent.ShowToast(R.string.msg_person_some_photos))
            }
            appendReferences(items)
            val tags = _uiState.value.references.tags()
            val personTags = items.flatMap { tags[it.id].orEmpty() }
            val text = personPrompt(person.name, person.description, personTags)
            withContext(Dispatchers.Main) {
                val prompt = _uiState.value.params.positivePrompt
                // Into the People section when the prompt is written in sections
                if (sh.hnet.comfychair.model.PromptSections.isSectioned(prompt)) {
                    onPositivePromptChange(sh.hnet.comfychair.model.PromptSections.add(prompt, text, "People"))
                } else {
                    val separator = if (prompt.isEmpty() || prompt.endsWith(" ") || prompt.endsWith("\n")) "" else " "
                    onPositivePromptChange(prompt + separator + text)
                }
            }
        }
    }

    /**
     * An image sent from a result or the viewer (an image, or a frame of a video) as a reference image. Stored like a
     * device pick, so it's uploaded when generating.
     *
     * @param start The new video starts from it: a clip's last frame, to carry on from
     */
    fun addBitmapReference(context: Context, bitmap: Bitmap, start: Boolean = false) {
        limitMessage(ReferenceKind.IMAGE)?.let { message ->
            viewModelScope.launch { _events.emit(GenerationScreenEvent.ShowToast(message)) }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val item = try {
                val dir = File(context.filesDir, referencesDir).apply { mkdirs() }
                val id = UUID.randomUUID().toString()
                val file = File(dir, "$id.png")
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                ReferenceItem(id, ReferenceKind.IMAGE, file, "png", "image/png", "frame.png", scaled(bitmap, THUMB_MAX_PX))
            } catch (e: Exception) {
                DebugLogger.w(LOG_TAG, "Sent reference not stored: ${e.javaClass.simpleName}")
                null
            }
            if (item == null) {
                _events.emit(GenerationScreenEvent.ShowToast(R.string.error_reference_unreadable))
                return@launch
            }
            if (limitMessage(ReferenceKind.IMAGE) != null) {
                item.file.delete()
                _events.emit(GenerationScreenEvent.ShowToast(limitMessage(ReferenceKind.IMAGE)!!))
                return@launch
            }
            appendReferences(listOf(item))
            if (start) withContext(Dispatchers.Main) { startFrom(item.id, bitmap.width, bitmap.height) }
        }
    }

    /** Create's video starts from this picture, in place of the one it started from before, and has its shape. */
    private fun startFrom(id: String, width: Int, height: Int) {
        val roles = _uiState.value.createBoard.pictureRoles
        _uiState.value.references.filter { it.id != id && roles[it.id] == PictureRole.START }.forEach { removeReference(it.id) }
        changeBoard(undoable = false) { it.copy(pictureRoles = it.pictureRoles + (id to PictureRole.START)) }
        val state = _uiState.value
        if (!state.boardMode) sayStart(id)
        // As big as before, in the frame's shape; left alone when it has it already
        val (w, h) = shaped(state.params, width, height)
        if (w != state.params.width) onWidthChange(w)
        if (h != state.params.height) onHeightChange(h)
    }

    /** The size set in [params], as big as it is but in the shape of [width] x [height]. */
    protected fun shaped(params: GenerationParams, width: Int, height: Int): Pair<String, String> {
        val same = params.width to params.height
        val w = params.width.toIntOrNull() ?: return same
        val h = params.height.toIntOrNull() ?: return same
        if (w <= 0 || h <= 0 || width <= 0 || height <= 0) return same
        val shape = width.toDouble() / height
        if (kotlin.math.abs(w.toDouble() / h / shape - 1) < SAME_SHAPE) return same
        fun side(length: Double) = ((length / 32).roundToInt() * 32).coerceIn(32, 4096).toString()
        return side(kotlin.math.sqrt(w.toDouble() * h * shape)) to side(kotlin.math.sqrt(w.toDouble() * h / shape))
    }

    /**
     * A file of the server's input folder as a reference of [kind] (image or video): fetched once for its thumbnail
     * and kept in the cache like a device pick, but sent to the workflow by its server name, nothing uploaded.
     */
    fun addServerReference(context: Context, name: String, kind: ReferenceKind) {
        if (kind == ReferenceKind.AUDIO) return
        val limitMessage = limitMessage(kind)
        if (limitMessage != null) {
            viewModelScope.launch { _events.emit(GenerationScreenEvent.ShowToast(limitMessage)) }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val item = try {
                readServerReference(context, name, kind)
            } catch (e: Exception) {
                DebugLogger.w(LOG_TAG, "Server reference not read: ${e.javaClass.simpleName}")
                null
            }
            if (item == null) {
                _events.emit(GenerationScreenEvent.ShowToast(R.string.error_reference_unreadable))
                return@launch
            }
            if (limitMessage(kind) != null) {
                item.file.delete()
                _events.emit(GenerationScreenEvent.ShowToast(limitMessage(kind)!!))
                return@launch
            }
            appendReferences(listOf(item))
        }
    }

    private suspend fun readServerReference(context: Context, name: String, kind: ReferenceKind): ReferenceItem? {
        val dir = File(context.filesDir, referencesDir).apply { mkdirs() }
        val id = UUID.randomUUID().toString()
        val displayName = sh.hnet.comfychair.util.ServerInputs.File(name).filename
        val extension = displayName.substringAfterLast('.', "").lowercase().takeIf { it.isNotEmpty() && it.length <= 5 }
            ?: if (kind == ReferenceKind.VIDEO) "mp4" else "png"
        val mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            ?: if (kind == ReferenceKind.VIDEO) "video/mp4" else "image/png"

        if (kind == ReferenceKind.IMAGE) {
            val bitmap = SourceUploads.serverImage(name) ?: return null
            // Only the thumbnail is needed: the server already has the file
            val thumbnail = scaled(bitmap, THUMB_MAX_PX)
            val file = File(dir, "$id.png")
            file.outputStream().use { thumbnail.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return ReferenceItem(id, kind, file, extension, mimeType, displayName, thumbnail, serverName = name)
        }

        val bytes = SourceUploads.serverVideo(name) ?: return null
        if (bytes.size > MAX_REFERENCE_BYTES) return null
        val file = File(dir, "$id.$extension")
        file.writeBytes(bytes)
        val thumbnail = VideoFrames.firstFrame(context, Uri.fromFile(file), THUMB_MAX_PX)
        val hasSound = hasAudioTrack(file)
        return ReferenceItem(id, kind, file, extension, mimeType, displayName, thumbnail,
            hasSound = hasSound, withSound = hasSound, serverName = name)
    }

    /** The message when no more references of [kind] fit; null while they do. */
    private fun limitMessage(kind: ReferenceKind): Int? {
        val count = _uiState.value.references.count { it.kind == kind }
        return when (kind) {
            ReferenceKind.IMAGE -> R.string.msg_reference_limit_images.takeIf { count >= MAX_IMAGES }
            ReferenceKind.VIDEO -> R.string.msg_reference_limit_videos.takeIf { count >= MAX_VIDEOS }
            ReferenceKind.AUDIO -> R.string.msg_reference_limit_audios.takeIf { count >= MAX_AUDIOS }
        }
    }

    private suspend fun readReference(context: Context, uri: Uri, kind: ReferenceKind): ReferenceItem? {
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
        } ?: uri.lastPathSegment ?: kind.name.lowercase()
        val dir = File(context.filesDir, referencesDir).apply { mkdirs() }
        val id = UUID.randomUUID().toString()

        if (kind == ReferenceKind.IMAGE) {
            // Decoded and stored as PNG: any format the device reads reaches the server in one it reads
            val decoded = SourceUploads.decodeImage(context, uri) ?: return null
            // No larger than the model reads it, so a photo isn't uploaded at full size for nothing
            val shortEdge = minOf(decoded.width, decoded.height)
            val bitmap = if (shortEdge > IMAGE_MAX_SHORT_EDGE) {
                val longer = maxOf(decoded.width, decoded.height)
                scaled(decoded, (longer.toLong() * IMAGE_MAX_SHORT_EDGE / shortEdge).toInt()).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }
            val file = File(dir, "$id.png")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val thumbnail = scaled(bitmap, THUMB_MAX_PX)
            if (thumbnail !== bitmap) bitmap.recycle()
            return ReferenceItem(id, kind, file, "png", "image/png", name, thumbnail)
        }

        val declaredSize = resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else null
        }
        if (declaredSize != null && declaredSize > MAX_REFERENCE_BYTES) return null
        val mimeType = resolver.getType(uri) ?: if (kind == ReferenceKind.VIDEO) "video/mp4" else "audio/mpeg"
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)?.takeIf { it.isNotEmpty() }
            ?: name.substringAfterLast('.', "").lowercase().takeIf { it.isNotEmpty() && it.length <= 5 }
            ?: if (kind == ReferenceKind.VIDEO) "mp4" else "mp3"
        val file = File(dir, "$id.$extension")
        val copied = resolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { output ->
                var total = 0L
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_REFERENCE_BYTES) return@use false
                    output.write(buffer, 0, read)
                }
                true
            }
        } ?: false
        if (!copied) {
            file.delete()
            return null
        }
        // A GIF picked as a video: made into an MP4 clip here, as the server only takes video files there
        if (kind == ReferenceKind.VIDEO && sh.hnet.comfychair.util.GifVideo.isGif(mimeType, name)) {
            val mp4 = File(dir, "$id.mp4")
            val converted = sh.hnet.comfychair.util.GifVideo.convert(file, mp4)
            file.delete()
            if (!converted) return null
            val thumbnail = VideoFrames.firstFrame(context, Uri.fromFile(mp4), THUMB_MAX_PX)
            return ReferenceItem(id, kind, mp4, "mp4", "video/mp4", name.substringBeforeLast('.') + ".mp4", thumbnail, hasSound = false, withSound = false)
        }

        return if (kind == ReferenceKind.VIDEO) {
            val thumbnail = VideoFrames.firstFrame(context, Uri.fromFile(file), THUMB_MAX_PX)
            val hasSound = hasAudioTrack(file)
            ReferenceItem(id, kind, file, extension, mimeType, name, thumbnail, hasSound = hasSound, withSound = hasSound)
        } else {
            ReferenceItem(id, kind, file, extension, mimeType, name)
        }
    }

    private fun scaled(bitmap: Bitmap, maxPx: Int): Bitmap {
        val longer = maxOf(bitmap.width, bitmap.height)
        if (longer <= maxPx) return bitmap
        val scale = maxPx.toFloat() / longer
        return Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1), true)
    }

    private fun hasAudioTrack(file: File): Boolean {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            (0 until extractor.trackCount).any {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
        } catch (_: Exception) {
            false
        } finally {
            extractor.release()
        }
    }

    /**
     * Upload the references to ComfyUI and prepare the workflow with them.
     *
     * @param held It's for pictures of one moment: nothing is written out as a scene that goes on, and the camera has no
     *   moves of its own
     */
    suspend fun prepareWorkflow(state: ReferenceToVideoUiState = _uiState.value, held: Boolean = false): String? {
        val client = comfyUIClient ?: return null
        val context = applicationContext ?: return null

        // Check connection before uploading
        val connected = suspendCoroutine { cont ->
            ConnectionManager.ensureConnection(context) { success ->
                cont.resumeWith(Result.success(success))
            }
        }
        if (!connected) return null  // Dialog already shown by ensureConnection

        // Still mode: a short clip, whatever length is set
        // Still mode: a short clip at H3's own 24 fps (no frame interpolation), whatever is set
        val written = if (state.stillMode) state.params.copy(length = STILL_LENGTH.toString(), fps = "24") else state.params
        // Cards: the prompt they come to, with the photos of the people on them
        val cards = if (state.boardMode) boardJob(state).let { BoardJob(withLoraWords(state, if (held) it.prompt else fullPrompt(state, it)), it.references, it.tags) } else null
        val stillParams = (if (cards != null) written.copy(positivePrompt = if (state.editMode) cards.prompt else startSaid(state, cards)) else written)
            .let { if (held) it.copy(positivePrompt = sh.hnet.comfychair.model.AnglePrompt.still(it.positivePrompt)) else it }
        // Edit: the one image or video, named in the prompt so the model works from it
        // Anything not in H3's reference layout yet is put in it (Edit's tag among the subjects)
        val p = if (stillParams.positivePrompt.isNotBlank() && !sh.hnet.comfychair.model.H3Layout.isLaidOut(stillParams.positivePrompt)) {
            stillParams.copy(positivePrompt = sh.hnet.comfychair.model.PromptSections.forModel(
                stillParams.positivePrompt, extraSubject = if (state.editMode) editTag else null
            ))
        } else if (state.editMode && !stillParams.positivePrompt.contains(editTag)) {
            stillParams.copy(positivePrompt = "$editTag ${stillParams.positivePrompt}".trim())
        } else {
            stillParams
        }
        val references = cards?.references ?: if (state.editMode) listOfNotNull(state.editItem) else state.references
        if (state.editMode && state.editItem == null) {
            _events.emit(GenerationScreenEvent.ShowToast(R.string.msg_no_edit_item))
            return null
        }
        val promptOnly = !state.editMode && references.isEmpty()
        if (!promptOnly && references.none { it.kind != ReferenceKind.AUDIO }) {
            _events.emit(GenerationScreenEvent.ShowToast(
                if (references.isEmpty()) R.string.msg_no_references else R.string.msg_audio_needs_visual
            ))
            return null
        }
        if (p.hasErrors) return null
        // A workflow without MiniMax H3's reference node would run without the references, as if they weren't there
        val workflowJson = WorkflowManager.getWorkflowById(p.selectedWorkflowId)?.jsonContent.orEmpty()
        if (!workflowJson.contains("\"MiniMaxH3ReferenceToVideo\"")) {
            _events.emit(GenerationScreenEvent.ShowToast(R.string.error_r2v_no_reference_node))
            return null
        }

        _uiState.update { it.copy(isUploading = true) }
        return try {
            val uploaded = uploadReferences(client, context, references) ?: return null
            WorkflowManager.prepareWorkflow(
                p.selectedWorkflowId, withLoras(withSubmittedSeed(p), state), WorkflowManager.WorkflowImages(mediaReferences = uploaded)
            )?.let { json -> if (state.stillMode) stillWorkflow(json) else if (state.editMode) json else heldStart(client, json, p.positivePrompt) }
                ?.let { json -> if (cards != null) Tagged.attach(json, Tagged(madeWith(state))) else json }
        } finally {
            _uiState.update { it.copy(isUploading = false) }
        }
    }

    /** The cards of [state], for the Gallery to sort what's made by. */
    protected fun madeWith(state: ReferenceToVideoUiState): MadeWith {
        val board = state.board
        return MadeWith.of(board, board.people.mapNotNull { card ->
            state.people.firstOrNull { it.id == card.personId }?.let { card.id to it.wardrobe }
        }.toMap())
    }

    /**
     * The prompt of [cards] with the picture it starts from, whatever the prompt was when that was chosen: one the user
     * has edited, or with its details filled in, stays as it is when a picture's use is changed.
     */
    private fun startSaid(state: ReferenceToVideoUiState, cards: BoardJob): String {
        fun number(id: String) = cards.tags[id]?.lastOrNull()?.filter(Char::isDigit)?.toIntOrNull()
        val roles = state.board.pictureRoles
        val pictures = state.references.filter { it.kind == ReferenceKind.IMAGE }
        pictures.firstOrNull { roles[it.id] == PictureRole.START }?.let { start ->
            return number(start.id)?.let { H3Layout.startingFrom(cards.prompt, it) } ?: cards.prompt
        }
        // Said of a picture that has been given another use since
        val said = H3Layout.firstFrame(cards.prompt) ?: return cards.prompt
        return if (pictures.any { number(it.id) == said && it.id in roles }) H3Layout.withoutStart(cards.prompt) else cards.prompt
    }

    /**
     * The video in [json] made to begin with the very picture its [prompt] says it starts from. A server without the
     * node for it is only told about the picture.
     */
    private suspend fun heldStart(client: ComfyUIClient, json: String, prompt: String): String {
        val picture = H3Layout.firstFrame(prompt) ?: return json
        when (FilmMaker.canCarryOn(client)) {
            true -> return FilmGraph.startFrom(json, picture) ?: json
            false -> _events.emit(GenerationScreenEvent.ShowToast(R.string.msg_start_not_held))
            null -> Unit
        }
        return json
    }

    /**
     * Surprise me: a job for each of [mixes], one after another, whichever screen is shown meanwhile. All of them are in
     * the server's queue in the end, so the phone needn't stay on.
     *
     * @param submit Queues a workflow under a title; false when that failed
     */
    fun makeMixes(mixes: List<Surprise.Mix>, submit: suspend (json: String, title: String) -> Boolean) {
        val context = applicationContext ?: return
        val state = _uiState.value
        val states = mixes.map { state.copy(createBoard = it.board, editMode = false) }
        val make = suspend {
            var queued = 0
            for ((mix, mixed) in mixes.zip(states)) {
                val json = prepareWorkflow(mixed) ?: break
                if (!submit(json, mix.names.joinToString(" · "))) break
                queued++
            }
            val left = mixes.size - queued
            val said = context.resources.getQuantityString(R.plurals.surprise_queued, queued, queued)
            if (left == 0) android.widget.Toast.makeText(context, said, android.widget.Toast.LENGTH_LONG).show()
            else _events.emit(GenerationScreenEvent.ShowToastMessage(said + " " + context.getString(R.string.surprise_failed, left)))
        }
        if (!writeFirst(states, make)) viewModelScope.launch { make() }
    }

    /**
     * Tiny previews of the cards as they are now, or of each of [mixes], for the page they're picked on.
     *
     * @param compared The mixes are LoRAs to compare, so they have the same seed
     * @param idea They're of the idea typed for them ([ideaBoard]), not of the cards
     * @param onReady They're on their way
     */
    fun makePreviews(mixes: List<Surprise.Mix>?, compared: Boolean = false, idea: Boolean = false, onReady: () -> Unit) {
        val context = applicationContext ?: return
        // Of what's on Create, wherever this is asked from
        val state = if (idea) ideaState(_uiState.value).copy(createBoard = ideaBoard()) else _uiState.value.copy(editMode = false)
        val states = mixes?.map { state.copy(createBoard = it.board) } ?: listOf(state)
        val names = mixes?.map { it.names.joinToString(" · ") } ?: listOf(if (idea) ideaTitle() else state.createBoard.cards.map { it.name }.filter { it.isNotBlank() }.take(4).joinToString(" · "))
        val make = suspend {
            val workflows = mutableListOf<Pair<String, String>>()
            for ((name, one) in names.zip(states)) {
                val json = prepareWorkflow(one) ?: break
                if (!sh.hnet.comfychair.model.PreviewGraph.works(json)) {
                    _events.emit(GenerationScreenEvent.ShowToast(R.string.preview_other_workflow))
                    break
                }
                workflows += name to json
            }
            // What went wrong has been said already
            if (workflows.size == states.size) {
                sh.hnet.comfychair.util.PreviewMaker.ensureLoaded(context)
                val loras = if (compared) mixes.orEmpty().map { it.lora } else emptyList()
                val title = when {
                    mixes == null -> names.first()
                    compared -> loras.filterNotNull().map { Loras.label(it.name) }.distinct().joinToString(", ")
                    else -> context.getString(R.string.surprise_title)
                }
                sh.hnet.comfychair.util.PreviewMaker.start(title.ifBlank { context.getString(R.string.preview_title) }, workflows, compared, loras)
                withContext(Dispatchers.Main) { onReady() }
            }
        }
        if (!writeFirst(states, make)) viewModelScope.launch { make() }
    }

    /** One clip of the cards as they are now, or of the idea typed for it ([idea]), that goes through the angles of [choice], for pictures to be taken out of. */
    fun makeAngles(choice: sh.hnet.comfychair.model.AngleChoice, idea: Boolean) {
        val context = applicationContext ?: return
        val state = if (idea) ideaState(_uiState.value).copy(createBoard = ideaBoard()) else _uiState.value.copy(editMode = false)
        val title = if (idea) ideaTitle() else state.createBoard.cards.map { it.name }.filter { it.isNotBlank() }.take(4).joinToString(" · ")
        viewModelScope.launch {
            // What went wrong has been said already
            val json = prepareWorkflow(state, held = true) ?: return@launch
            sh.hnet.comfychair.util.AngleMaker.ensureLoaded(context)
            if (!sh.hnet.comfychair.util.AngleMaker.start(title.ifBlank { context.getString(R.string.angles_title) }, json, choice)) {
                _events.emit(GenerationScreenEvent.ShowToast(R.string.preview_other_workflow))
            }
        }
    }

    /** Gets [references] into the server's input folder, by the names a workflow takes them under; null after saying why not. */
    protected suspend fun uploadReferences(
        client: sh.hnet.comfychair.ComfyUIClient,
        context: Context,
        references: List<ReferenceItem>
    ): List<WorkflowManager.WorkflowReference>? {
        val uploaded = mutableListOf<WorkflowManager.WorkflowReference>()
        for (item in references) {
            // Already on the server: used by its name there
            val serverName = item.serverName
            if (serverName != null) {
                uploaded += WorkflowManager.WorkflowReference(item.kind, serverName, withSound = item.withSound)
                continue
            }
            val bytes = withContext(Dispatchers.IO) { runCatching { item.file.readBytes() }.getOrNull() } ?: run {
                _events.emit(GenerationScreenEvent.ShowToast(R.string.error_reference_unreadable))
                return null
            }
            // Named by content: a reference sent before isn't sent again
            val result = SourceUploads.bytes(client, "r2v_ref", bytes, item.extension, item.mimeType)
            val filename = result.filename ?: run {
                if (!SourceUploads.alertIfConnection(context, result.failure)) {
                    _events.emit(GenerationScreenEvent.ShowToast(R.string.error_upload_reference))
                }
                return null
            }
            uploaded += WorkflowManager.WorkflowReference(item.kind, filename, withSound = item.withSound)
        }
        return uploaded
    }
}

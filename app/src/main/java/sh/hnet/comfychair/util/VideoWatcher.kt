package sh.hnet.comfychair.util

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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
import sh.hnet.comfychair.model.Card
import sh.hnet.comfychair.model.Closeness
import sh.hnet.comfychair.model.Telling
import sh.hnet.comfychair.model.WatchAsk
import sh.hnet.comfychair.model.WatchLook
import sh.hnet.comfychair.model.WatchPlan
import sh.hnet.comfychair.storage.WatchItem
import sh.hnet.comfychair.storage.WatchNotes
import sh.hnet.comfychair.storage.WatchStatus
import sh.hnet.comfychair.storage.WatchStorage
import sh.hnet.comfychair.viewmodel.SourceUploads

/**
 * The Watch tab's work: videos kept on a list, watched by a vision model on the server as jobs of their own, and the
 * notes brought back. All the jobs go into the server's queue at once and each saves its notes there as a file, so the
 * phone needn't stay on, or connected, while they run.
 */
object VideoWatcher {
    private const val TAG = "VideoWatcher"
    private const val MAX_BYTES = 100L * 1024 * 1024
    private const val MAX_NOTES = 5

    /** What the server lacks for watching. */
    enum class Setup { READY, UNKNOWN, OLD_COMFYUI, NO_MODEL }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _items = MutableStateFlow<List<WatchItem>>(emptyList())
    val items: StateFlow<List<WatchItem>> = _items.asStateFlow()
    /** The buttons for videos: the ready-made ones and the user's own */
    private val _looks = MutableStateFlow<List<WatchLook>>(emptyList())
    val looks: StateFlow<List<WatchLook>> = _looks.asStateFlow()
    private val _setup = MutableStateFlow(Setup.UNKNOWN)
    val setup: StateFlow<Setup> = _setup.asStateFlow()
    /** How many videos are being added (copied, or a GIF made into a clip) */
    private val _adding = MutableStateFlow(0)
    val adding: StateFlow<Int> = _adding.asStateFlow()

    private lateinit var app: Context
    private lateinit var storage: WatchStorage
    private var model: String? = null
    private val sending = Mutex()
    private val storing = Mutex()
    private val refreshing = Mutex()
    private val writing = Any()

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (::storage.isInitialized) return
        app = context.applicationContext
        storage = WatchStorage(app)
        _items.value = storage.load()
        _looks.value = storage.loadLooks(::named) ?: WatchLook.READY_MADE.map(::named)
    }

    private fun named(look: WatchLook) = look.copy(name = app.getString(readyMadeName(look.id)))

    private fun readyMadeName(id: String): Int = when (id) {
        WatchLook.PEOPLE -> R.string.watch_focus_people
        WatchLook.CLOTHES -> R.string.watch_focus_clothes
        WatchLook.MOVEMENT -> R.string.watch_focus_movement
        WatchLook.HANDS -> R.string.watch_focus_hands
        WatchLook.FACE -> R.string.watch_focus_face
        WatchLook.CAMERA -> R.string.watch_focus_camera
        else -> R.string.watch_focus_background
    }

    fun file(item: WatchItem): File = storage.file(item)

    private fun change(edit: (List<WatchItem>) -> List<WatchItem>) = synchronized(writing) {
        _items.value = edit(_items.value)
        storage.save(_items.value)
    }

    private fun changeItem(id: String, edit: (WatchItem) -> WatchItem) = change { list -> list.map { if (it.id == id) edit(it) else it } }

    // The list

    /** Videos or GIFs picked on the device. */
    fun addFromDevice(uris: List<Uri>) {
        uris.forEach { uri ->
            adding {
                val resolver = app.contentResolver
                val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
                } ?: uri.lastPathSegment ?: "video"
                val bytes = resolver.openInputStream(uri)?.use { VideoFrames.readAtMost(it, MAX_BYTES) }
                val gif = GifVideo.isGif(resolver.getType(uri), name)
                // The phone's gallery picker tells a number instead of the name
                val hidden = name.substringBeforeLast('.').let { n -> n.length > 5 && n.all { it.isDigit() } }
                store(if (hidden) numberedName(gif) else name, bytes, gif)
            }
        }
    }

    /** "Video 1", "GIF 2": the first number not on the list yet. */
    private fun numberedName(gif: Boolean): String {
        val taken = _items.value.map { it.name }.toSet()
        return generateSequence(1) { it + 1 }.map { if (gif) "GIF $it" else app.getString(R.string.watch_video_name, it) }.first { it !in taken }
    }

    /** A video of the server's input folder. */
    fun addFromServer(name: String) = adding { store(ServerInputs.File(name).filename, SourceUploads.serverVideo(name), false) }

    /** A clip sent from the gallery or a result. */
    fun addClip(name: String, bytes: ByteArray) = adding { store(name, bytes, false) }

    private fun adding(add: suspend () -> Boolean) {
        _adding.update { it + 1 }
        scope.launch {
            val ok = try {
                // One after another: each is held in memory while it's copied
                storing.withLock { add() }
            } catch (e: Exception) {
                DebugLogger.w(TAG, "Video not added: ${e.javaClass.simpleName}")
                false
            } finally {
                _adding.update { it - 1 }
            }
            if (!ok) AppErrors.report(app, R.string.error_reference_unreadable)
        }
    }

    private fun store(name: String, bytes: ByteArray?, gif: Boolean): Boolean {
        if (bytes == null || bytes.isEmpty() || bytes.size > MAX_BYTES) return false
        val id = UUID.randomUUID().toString()
        val file = File(storage.folder, "$id.mp4")
        if (gif) {
            val source = File(storage.folder, "$id.gif")
            source.writeBytes(bytes)
            val converted = GifVideo.convert(source, file)
            source.delete()
            if (!converted) return false
        } else {
            file.writeBytes(bytes)
        }
        change { it + WatchItem(id, name.substringBeforeLast('.').ifEmpty { name }, file.name) }
        return true
    }

    fun remove(id: String) {
        val item = _items.value.firstOrNull { it.id == id } ?: return
        change { list -> list.filterNot { it.id == id } }
        scope.launch {
            storage.file(item).delete()
            cancelOnServer(item)
        }
    }

    fun rename(id: String, name: String) = changeItem(id) { it.copy(name = name.trim().ifEmpty { it.name }) }

    /** How it's to be watched next: it waits for Start again. */
    fun setUp(id: String, closeness: Closeness, telling: Telling, focus: Set<String>) = changeItem(id) {
        it.copy(closeness = closeness, telling = telling, focus = focus, status = if (it.busy) it.status else WatchStatus.WAITING, error = null)
    }

    /**
     * How every video that isn't being watched is to be watched next. Those with notes already stay as they are for
     * Start them all, unless they're to be watched [again].
     */
    fun setUpAll(closeness: Closeness, telling: Telling, focus: Set<String>, again: Boolean) = change { list ->
        list.map {
            when {
                it.busy -> it
                it.status == WatchStatus.READY && !again -> it.copy(closeness = closeness, telling = telling, focus = focus)
                else -> it.copy(closeness = closeness, telling = telling, focus = focus, status = WatchStatus.WAITING, error = null)
            }
        }
    }

    /** [look] in the place of the one with its id, or last. */
    fun saveLook(look: WatchLook) = synchronized(writing) {
        val list = _looks.value
        _looks.value = if (list.any { it.id == look.id }) list.map { if (it.id == look.id) look else it } else list + look
        storage.saveLooks(_looks.value)
    }

    fun removeLook(id: String) {
        synchronized(writing) {
            _looks.value = _looks.value.filterNot { it.id == id }
            storage.saveLooks(_looks.value)
        }
        change { list -> list.map { if (id in it.focus) it.copy(focus = it.focus - id) else it } }
    }

    /** The notes at [index] as the user has edited them. */
    fun saveNotes(id: String, index: Int, cards: List<Card>) = changeItem(id) { item ->
        item.copy(notes = item.notes.mapIndexed { i, n -> if (i == index) n.copy(cards = cards) else n })
    }

    // Watching

    /** Looks at what the server has: the node and the model. */
    suspend fun checkSetup(): Setup {
        val client = ConnectionManager.clientOrNull ?: return Setup.UNKNOWN.also { _setup.value = it }
        val node = client.getText("/object_info/${WatchPlan.NODE}", 2L * 1024 * 1024)
        val result = when {
            node is ComfyUIClient.TextResult.HttpError && node.code == 404 -> Setup.OLD_COMFYUI
            node !is ComfyUIClient.TextResult.Ok -> Setup.UNKNOWN
            // An unknown node's answer is an empty object
            !node.text.contains("\"videos\"") -> Setup.OLD_COMFYUI
            else -> {
                val loader = client.getText("/object_info/CLIPLoader", 2L * 1024 * 1024)
                if (loader !is ComfyUIClient.TextResult.Ok) Setup.UNKNOWN else {
                    model = WatchPlan.chooseModel(ServerInputs.parseOptions(loader.text, "CLIPLoader", "clip_name").orEmpty())
                    if (model == null) Setup.NO_MODEL else Setup.READY
                }
            }
        }
        _setup.value = result
        return result
    }

    /** The model that can see, or null without a word when the server connected to has none, or no way to use it. */
    suspend fun modelIfThere(): String? = if (checkSetup() == Setup.READY) model else null

    /** Connects if need be and returns the model that can see, or null after saying what's missing. */
    suspend fun readyModel(): String? {
        val connected = withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { c -> ConnectionManager.ensureConnection(app) { ok -> if (c.isActive) c.resume(ok) } }
        }
        // Not reached: the connection dialog has said why
        if (!connected) return null
        when (checkSetup()) {
            Setup.READY -> return model
            Setup.OLD_COMFYUI -> AppErrors.report(app, R.string.watch_needs_update)
            Setup.NO_MODEL -> AppErrors.report(app, R.string.watch_needs_model)
            Setup.UNKNOWN -> AppErrors.report(app, R.string.watch_error_server)
        }
        return null
    }

    /** Sends the videos of [ids] (all that wait, without) to the server's queue, one after another. */
    fun start(ids: List<String>? = null) {
        // Marked at once, so another tap doesn't send them twice
        val chosen = _items.value.filter { if (ids == null) it.status == WatchStatus.WAITING || it.status == WatchStatus.FAILED else it.id in ids }
            .filter { it.status == WatchStatus.WAITING || it.status == WatchStatus.FAILED || it.status == WatchStatus.READY }
            .map { it.id }
        if (chosen.isEmpty()) return
        change { list -> list.map { if (it.id in chosen) it.copy(status = WatchStatus.SENDING, error = null) else it } }
        scope.launch {
            sending.withLock {
                // Not ready: they wait again
                if (readyModel() == null) {
                    change { list -> list.map { if (it.id in chosen) it.copy(status = WatchStatus.WAITING) else it } }
                    return@withLock
                }
                chosen.forEach { id ->
                    try {
                        send(id)
                    } catch (e: Exception) {
                        DebugLogger.w(TAG, "Not sent: ${e.javaClass.simpleName}")
                        fail(id, app.getString(R.string.watch_error_send))
                    }
                }
            }
        }
    }

    private fun fail(id: String, message: String) = changeItem(id) { it.copy(status = WatchStatus.FAILED, promptId = null, error = message) }

    private suspend fun send(id: String) {
        val item = _items.value.firstOrNull { it.id == id } ?: return
        val client = ConnectionManager.clientOrNull
        val model = model
        val file = storage.file(item)
        if (client == null || model == null || !file.exists()) return fail(id, app.getString(R.string.watch_error_send))
        val uploaded = SourceUploads.bytes(client, "watch", file.readBytes(), "mp4", "video/mp4").filename
            ?: return fail(id, app.getString(R.string.watch_error_send))
        val (frames, fps) = framesOf(file)
        val pieces = WatchPlan.pieces(frames, fps, item.closeness)
        val prefix = UUID.randomUUID().toString()
        val asks = WatchAsk.of(item.focus, _looks.value)
        val job = WatchPlan.workflow(uploaded, model, pieces, asks, prefix,
            Random.nextLong(0, Int.MAX_VALUE.toLong()), item.telling)
        val (promptId, error) = suspendCancellableCoroutine { c ->
            client.submitPrompt(job) { ok, promptId, message, _, _ -> if (c.isActive) c.resume(promptId.takeIf { ok } to message) }
        }
        if (promptId.isNullOrEmpty()) return fail(id, error ?: app.getString(R.string.watch_error_send))
        if (_items.value.none { it.id == id }) {
            // Taken off the list meanwhile
            cancelOnServer(item.copy(promptId = promptId))
            return
        }
        changeItem(id) { it.copy(status = WatchStatus.QUEUED, promptId = promptId, prefix = prefix, sentCloseness = item.closeness, asks = asks) }
    }

    /** The clip's frames and frame rate, as far as the phone can tell (24 fps and its length, if not). */
    internal fun framesOf(file: File): Pair<Int, Double> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val seconds = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000.0
            val count = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toIntOrNull()
            when {
                count != null && count > 0 && seconds > 0 -> count to (count / seconds).coerceIn(1.0, 240.0)
                seconds > 0 -> (seconds * 24).roundToInt().coerceAtLeast(1) to 24.0
                else -> (count ?: 24) to 24.0
            }
        } catch (_: Exception) {
            24 to 24.0
        } finally {
            retriever.release()
        }
    }

    /** Whether jobs are out, so it's worth asking after them. */
    fun hasJobs(): Boolean = _items.value.any { it.promptId != null }

    /** Asks the server how the jobs are getting on, and brings back finished notes. */
    suspend fun refresh() = refreshing.withLock {
        val out = _items.value.filter { it.promptId != null }
        val client = ConnectionManager.clientOrNull
        if (out.isEmpty() || client == null) return@withLock
        withContext(Dispatchers.IO) {
            val queue = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchQueue { if (c.isActive) c.resume(it) } } ?: return@withContext
            fun ids(key: String) = queue.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONArray(it)?.optString(1) } }.orEmpty().toSet()
            val running = ids("queue_running")
            val pending = ids("queue_pending")
            for (item in out) {
                val promptId = item.promptId ?: continue
                val status = if (promptId in running) WatchStatus.WATCHING else if (promptId in pending) WatchStatus.QUEUED else null
                if (status != null) {
                    if (status != item.status) changeItem(item.id) { if (it.promptId == promptId) it.copy(status = status) else it }
                    continue
                }
                // Out of the queue: its notes, or why there are none
                suspend fun answer(prefix: String): String? = suspendCancellableCoroutine<ByteArray?> { c ->
                    client.fetchRawBytes(WatchPlan.notesFile(prefix), WatchPlan.FOLDER, "output") { b, _ -> if (c.isActive) c.resume(b) }
                }?.toString(Charsets.UTF_8)
                val newId = { UUID.randomUUID().toString() }
                // One file for each question; a job from before that has a single one
                val answers = item.prefix?.let { prefix ->
                    if (item.asks.isEmpty()) listOf(answer(prefix)) else item.asks.indices.map { answer(WatchPlan.answerPrefix(prefix, it)) }
                }.orEmpty()
                // Some are missing: what there is will do, but only if the server can say that they aren't there
                if (answers.any { it == null } && answers.any { it != null } && client.getText("/queue", 64L * 1024 * 1024) !is ComfyUIClient.TextResult.Ok) continue
                val cards = answers.flatMapIndexed { i, text ->
                    if (text == null) emptyList() else item.asks.getOrNull(i)?.let { WatchPlan.read(text, it, item.telling, newId) } ?: WatchPlan.read(text, item.telling, newId)
                }
                if (cards.isNotEmpty()) {
                    changeItem(item.id) {
                        if (it.promptId != promptId) it else it.copy(
                            status = WatchStatus.READY, promptId = null, prefix = null, asks = emptyList(), error = null,
                            notes = withNotes(it, cards)
                        )
                    }
                    continue
                }
                // The queue answered but the file didn't: only a server that still answers can say it isn't there
                if (client.getText("/queue", 64L * 1024 * 1024) !is ComfyUIClient.TextResult.Ok) continue
                val history = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchHistory(promptId) { if (c.isActive) c.resume(it) } }
                val reason = errorOf(history?.optJSONObject(promptId)?.optJSONObject("status")?.optJSONArray("messages"))
                changeItem(item.id) {
                    if (it.promptId != promptId) it else it.copy(status = WatchStatus.FAILED, promptId = null, error = reason ?: app.getString(R.string.watch_error_no_notes))
                }
            }
        }
    }

    /** [item]'s notes with the new [cards]: what only buttons found goes with the notes there are, a watch of the whole clip makes new ones. */
    private fun withNotes(item: WatchItem, cards: List<Card>): List<WatchNotes> {
        val last = item.notes.lastOrNull()
        return if (last != null && item.asks.isNotEmpty() && item.asks.all { it.look != null }) item.notes.dropLast(1) + last.copy(time = System.currentTimeMillis(), cards = last.cards + cards)
        else (item.notes + WatchNotes(System.currentTimeMillis(), item.sentCloseness ?: item.closeness, cards)).takeLast(MAX_NOTES)
    }

    internal fun errorOf(messages: JSONArray?): String? {
        if (messages == null) return null
        for (i in 0 until messages.length()) {
            val message = messages.optJSONArray(i) ?: continue
            if (message.optString(0) == "execution_error") return message.optJSONObject(1)?.optString("exception_message")?.trim()?.take(400)?.ifEmpty { null }
        }
        return null
    }

    /** Takes a video out of the queue, or stops it: it waits again. */
    fun stop(id: String) {
        val item = _items.value.firstOrNull { it.id == id } ?: return
        changeItem(id) { it.copy(status = if (it.notes.isEmpty()) WatchStatus.WAITING else WatchStatus.READY, promptId = null, prefix = null) }
        scope.launch { cancelOnServer(item) }
    }

    private suspend fun cancelOnServer(item: WatchItem) {
        cancelOnServer(item.promptId ?: return)
    }

    internal suspend fun cancelOnServer(promptId: String) = cancelOnServer(listOf(promptId))

    internal suspend fun cancelOnServer(promptIds: List<String>) {
        val client = ConnectionManager.clientOrNull ?: return
        suspendCancellableCoroutine { c -> client.deleteFromQueue(promptIds) { if (c.isActive) c.resume(Unit) } }
        // Interrupts one of these only, if it's the one running
        val queue = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchQueue { if (c.isActive) c.resume(it) } }
        val running = queue?.optJSONArray("queue_running")?.optJSONArray(0)?.optString(1)
        if (running != null && running in promptIds) suspendCancellableCoroutine { c -> client.interruptExecution(running) { if (c.isActive) c.resume(Unit) } }
    }
}

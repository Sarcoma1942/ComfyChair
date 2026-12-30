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
import sh.hnet.comfychair.ComfyUIClient
import sh.hnet.comfychair.R
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.FilmGraph
import sh.hnet.comfychair.model.FullClip
import sh.hnet.comfychair.model.LoraSelection
import sh.hnet.comfychair.model.Preview
import sh.hnet.comfychair.model.PreviewChoice
import sh.hnet.comfychair.model.PreviewGraph
import sh.hnet.comfychair.model.PreviewSet

/**
 * The tiny previews, and the whole clips made from those that were tapped. Each is a job of its own on the server that
 * needs nothing from the phone; the clips are brought here as they come in, while the app is open.
 */
object PreviewMaker {
    const val DIR = "previews"
    private const val FILE = "previews.json"
    private const val TAG = "PreviewMaker"
    private const val MAX_SEED = 999_999_999_999

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _sets = MutableStateFlow<List<PreviewSet>>(emptyList())
    /** The newest first */
    val sets: StateFlow<List<PreviewSet>> = _sets.asStateFlow()
    private val _choice = MutableStateFlow(PreviewChoice())
    val choice: StateFlow<PreviewChoice> = _choice.asStateFlow()
    private val _openId = MutableStateFlow<String?>(null)
    /** The set that's shown */
    val openId: StateFlow<String?> = _openId.asStateFlow()
    private val _openTest = MutableStateFlow<String?>(null)
    /** The one that's shown of those that compare, which have a tab of their own */
    val openTest: StateFlow<String?> = _openTest.asStateFlow()
    private val _testAsked = MutableStateFlow(false)
    /** A new test was asked for elsewhere: its tab opens with that */
    val testAsked: StateFlow<Boolean> = _testAsked.asStateFlow()
    private val _progress = MutableStateFlow<Pair<String, Float>?>(null)
    /** The job that's being made, and how much of its steps is done */
    val progress: StateFlow<Pair<String, Float>?> = _progress.asStateFlow()

    private lateinit var app: Context
    private val sending = Mutex()
    private val refreshing = Mutex()
    /** The node each job spends its time in */
    private val samplers = java.util.concurrent.ConcurrentHashMap<String, String>()

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        try {
            val o = File(folder(), FILE).takeIf { it.exists() }?.let { JSONObject(it.readText()) } ?: return
            _choice.value = PreviewChoice.fromJson(o.optJSONObject("choice"))
            val saved = o.optJSONArray("sets") ?: return
            // What hadn't been sent when the app ended isn't on its way
            val lost = app.getString(R.string.preview_error)
            _sets.value = (0 until saved.length()).map { PreviewSet.fromJson(saved.getJSONObject(it)) }.map { set ->
                set.copy(previews = set.previews.map { p ->
                    val full = p.full?.let { if (it.making && it.promptId == null) it.copy(error = lost) else it }
                    if (p.making && p.promptId == null) p.copy(error = lost, full = full) else p.copy(full = full)
                })
            }
            _openId.value = _sets.value.firstOrNull { !it.compared }?.id
            _openTest.value = _sets.value.firstOrNull { it.compared }?.id
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Not read: ${e.javaClass.simpleName}")
        }
    }

    private fun folder() = File(app.filesDir, DIR).apply { mkdirs() }

    fun clip(preview: Preview): File = File(folder(), "${preview.id}.mp4")
    fun clip(full: FullClip): File = File(folder(), "${full.id}_full.mp4")
    private fun workflow(set: String, source: Int) = File(folder(), "${set}_$source.json")

    @Synchronized
    private fun change(edit: (List<PreviewSet>) -> List<PreviewSet>) {
        _sets.value = edit(_sets.value)
        save()
    }

    private fun changePreview(id: String, edit: (Preview) -> Preview) = change { all -> all.map { it.with(id, edit) } }

    private fun save() {
        try {
            val temp = File(folder(), "$FILE.tmp")
            temp.writeText(JSONObject().put("choice", _choice.value.toJson()).put("sets", JSONArray().apply { _sets.value.forEach { put(it.toJson()) } }).toString())
            temp.renameTo(File(folder(), FILE))
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Not saved: ${e.javaClass.simpleName}")
        }
    }

    @Synchronized
    fun choose(choice: PreviewChoice) {
        _choice.value = choice
        save()
    }

    fun show(id: String) {
        if (_sets.value.any { it.id == id && it.compared }) _openTest.value = id else _openId.value = id
    }

    fun askTest(asked: Boolean) {
        _testAsked.value = asked
    }

    private fun find(id: String): Pair<PreviewSet, Preview>? = _sets.value.firstNotNullOfOrNull { set -> set.previews.firstOrNull { it.id == id }?.let { set to it } }

    // Making

    /** A new set of previews of [workflows], each with what it is; as many of them as chosen, or one of each. Those [compared] have the same seed, and are there to try [loras]. */
    suspend fun start(title: String, workflows: List<Pair<String, String>>, compared: Boolean = false, loras: List<LoraSelection?> = emptyList()) = withContext(Dispatchers.IO) {
        val set = PreviewSet(FilmMaker.newId(), title, workflows.map { it.first }, compared = compared, loras = loras)
        workflows.forEachIndexed { i, (_, workflow) -> workflow(set.id, i).writeText(workflow) }
        change { listOf(set) + it }
        show(set.id)
        val count = if (workflows.size > 1) workflows.size else _choice.value.count
        // The first of each has the seed it was given
        if (compared) add(set.id, set.nextSeeded(count) { Random.nextLong(0, MAX_SEED) })
        else add(set.id, set.next(count).mapIndexed { i, source -> source to PreviewGraph.seedOf(workflows[source].second).takeIf { i < workflows.size } })
    }

    /** More of the set [id]: the same with other seeds. */
    fun more(id: String) {
        val set = _sets.value.firstOrNull { it.id == id } ?: return
        add(id, set.nextSeeded(_choice.value.count) { Random.nextLong(0, MAX_SEED) })
    }

    /** More of the cards the preview [id] was made of. */
    fun moreLike(id: String) {
        val (set, preview) = find(id) ?: return
        add(set.id, List(_choice.value.count) { preview.source to null })
    }

    private fun add(setId: String, wanted: List<Pair<Int, Long?>>) {
        val new = wanted.map { (source, seed) -> Preview(FilmMaker.newId(), source, seed ?: Random.nextLong(0, MAX_SEED)) }
        change { all -> all.map { if (it.id == setId) it.copy(previews = it.previews + new) else it } }
        scope.launch { sending.withLock { new.forEach { send(it.id) } } }
    }

    /** The preview [id] once more, after it went wrong. */
    fun again(id: String) {
        changePreview(id) { it.copy(promptId = null, ready = false, error = null) }
        scope.launch { sending.withLock { send(id) } }
    }

    private suspend fun submit(client: ComfyUIClient, workflow: String, front: Boolean): Pair<String?, String?> = suspendCancellableCoroutine { c ->
        client.submitPrompt(workflow, front) { ok, promptId, message, _, _ -> if (c.isActive) c.resume(promptId.takeIf { ok && !it.isNullOrEmpty() } to message) }
    }

    private suspend fun send(id: String) {
        // Deleted meanwhile
        val (set, preview) = find(id) ?: return
        val client = ConnectionManager.clientOrNull
        val job = runCatching { PreviewGraph.preview(PreviewGraph.withSeed(workflow(set.id, preview.source).readText(), preview.seed), id, _choice.value.megapixels) }.getOrNull()
        val (sent, error) = if (client == null || job == null) null to null else submit(client, job, front = false)
        if (sent == null) return changePreview(id) { it.copy(error = error ?: app.getString(R.string.preview_error)) }
        if (find(id) == null) return VideoWatcher.cancelOnServer(sent)
        PreviewGraph.samplerOf(job!!)?.let { samplers[sent] = it }
        changePreview(id) { it.copy(promptId = sent) }
    }

    /** Makes the whole clip of the preview [id], ahead of the previews that are waiting. One there was is replaced here; the Gallery keeps it. */
    fun makeFull(id: String) {
        val (_, preview) = find(id) ?: return
        if (!preview.ready || preview.full?.making == true) return
        val before = preview.full
        val full = FullClip(FilmMaker.newId())
        changePreview(id) { it.copy(full = full) }
        before?.let { clip(it).delete() }
        scope.launch { sendFull(id, full) }
    }

    private suspend fun sendFull(id: String, full: FullClip) {
        val (set, preview) = find(id) ?: return
        fun put(edit: (FullClip) -> FullClip) = changePreview(id) { p -> if (p.full?.id == full.id) p.copy(full = edit(p.full)) else p }
        val client = ConnectionManager.clientOrNull
        val upscaler = if (client == null || full.plain) null else upscaler(client)
        val job = runCatching {
            PreviewGraph.full(PreviewGraph.withSeed(workflow(set.id, preview.source).readText(), preview.seed), id, full.id, _choice.value.redraw, upscaler)
        }.getOrNull()
        val (sent, error) = if (client == null || job == null) null to null else submit(client, job, front = true)
        if (sent == null) return put { it.copy(error = error ?: app.getString(R.string.preview_error)) }
        // Stopped meanwhile
        if (find(id)?.second?.full?.id != full.id) return VideoWatcher.cancelOnServer(sent)
        PreviewGraph.samplerOf(job!!)?.let { samplers[sent] = it }
        put { it.copy(promptId = sent, plain = upscaler == null) }
    }

    /** The server's model for making H3's latents bigger; null when it has none, or not the node for it. */
    suspend fun upscaler(client: ComfyUIClient): String? {
        suspend fun info(type: String) = (client.getText("/object_info/$type", 1024L * 1024) as? ComfyUIClient.TextResult.Ok)?.text.orEmpty()
        if ("\"samples\"" !in info(PreviewGraph.UPSCALE_NODE)) return null
        return PreviewGraph.upscaler(PreviewGraph.files(info(PreviewGraph.UPSCALE_LOADER), PreviewGraph.UPSCALE_LOADER, "model_name"))
    }

    /** The whole clip of the preview [id] isn't wanted after all. */
    fun stopFull(id: String) {
        val job = find(id)?.second?.full?.takeIf { it.making }?.promptId
        changePreview(id) { p -> if (p.full?.making == true) p.copy(full = null) else p }
        if (job != null) scope.launch { VideoWatcher.cancelOnServer(job) }
    }

    /** Takes the previews [gone] away, here; whole clips stay in the Gallery. */
    private fun forget(gone: List<Preview>) {
        val jobs = gone.flatMap { p -> listOfNotNull(p.promptId.takeIf { p.making }, p.full?.takeIf { it.making }?.promptId) }
        gone.forEach { p ->
            clip(p).delete()
            p.full?.let { clip(it).delete() }
        }
        scope.launch { jobs.forEach { VideoWatcher.cancelOnServer(it) } }
    }

    fun remove(id: String) {
        val (_, preview) = find(id) ?: return
        change { all -> all.map { set -> set.copy(previews = set.previews.filter { it.id != id }) } }
        forget(listOf(preview))
    }

    fun removeSet(id: String) {
        val set = _sets.value.firstOrNull { it.id == id } ?: return
        change { all -> all.filter { it.id != id } }
        if (_openId.value == id) _openId.value = _sets.value.firstOrNull { !it.compared }?.id
        if (_openTest.value == id) _openTest.value = _sets.value.firstOrNull { it.compared }?.id
        forget(set.previews)
        set.names.indices.forEach { workflow(id, it).delete() }
    }

    // Following

    /** The jobs on the server, each with the title of its set. */
    fun jobs(sets: List<PreviewSet>): Map<String, String> = sets.flatMap { set ->
        set.previews.flatMap { p -> listOfNotNull(p.promptId.takeIf { p.making }, p.full?.takeIf { it.making }?.promptId) }.map { it to set.title }
    }.toMap()

    fun hasJobs(): Boolean = jobs(_sets.value).isNotEmpty()

    /** A message of the server's: [type] with its [data]. */
    fun heard(type: String, data: JSONObject?) {
        if (type != "progress" || data == null) return
        val job = data.optString("prompt_id")
        val max = data.optInt("max")
        if (max <= 0 || (samplers[job] ?: return) != data.optString("node")) return
        _progress.value = job to (data.optInt("value").toFloat() / max).coerceIn(0f, 1f)
    }

    /** Asks the server how the jobs are getting on, and brings back the clips that are done. */
    suspend fun refresh() = refreshing.withLock {
        val client = ConnectionManager.clientOrNull
        val out = _sets.value.flatMap { it.previews }.filter { p -> p.making && p.promptId != null || p.full?.let { it.making && it.promptId != null } == true }
        if (client == null || out.isEmpty()) return@withLock
        withContext(Dispatchers.IO) {
            val queue = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchQueue { if (c.isActive) c.resume(it) } } ?: return@withContext
            val busy = listOf("queue_running", "queue_pending").flatMap { key ->
                queue.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONArray(it)?.optString(1) } }.orEmpty()
            }.toSet()
            for (p in out) {
                if (p.making && p.promptId != null && p.promptId !in busy) {
                    val (bytes, error) = bring(client, p.promptId, PreviewGraph.previewName(p.id), PreviewGraph.FOLDER) ?: continue
                    if (find(p.id)?.second?.promptId != p.promptId) continue
                    if (bytes != null) clip(p).writeBytes(bytes)
                    samplers.remove(p.promptId)
                    changePreview(p.id) { if (bytes != null) it.copy(ready = true, promptId = null) else it.copy(error = error, promptId = null) }
                }
                val full = p.full ?: continue
                if (!full.making || full.promptId == null || full.promptId in busy) continue
                val (bytes, error) = bring(client, full.promptId, PreviewGraph.fullName(full.id), "") ?: continue
                if (find(p.id)?.second?.full?.id != full.id) continue
                samplers.remove(full.promptId)
                if (bytes != null) clip(full).writeBytes(bytes)
                val next = when {
                    bytes != null -> full.copy(ready = true, promptId = null)
                    // The upscaler may be one the server can't use after all: once more without it
                    !full.plain -> full.copy(promptId = null, plain = true)
                    else -> full.copy(error = error, promptId = null)
                }
                changePreview(p.id) { if (it.full?.id == full.id) it.copy(full = next) else it }
                if (next.making) scope.launch { sendFull(p.id, next) }
            }
        }
    }

    /** What came of the job [promptId], which has left the queue: its clip or what went wrong. Null while the server doesn't say. */
    private suspend fun bring(client: ComfyUIClient, promptId: String, name: String, folder: String): Pair<ByteArray?, String?>? {
        val bytes = suspendCancellableCoroutine<ByteArray?> { c ->
            client.fetchRawBytes(name, folder, "output") { b, _ -> if (c.isActive) c.resume(b) }
        }?.takeIf(FilmGraph::isWhole)
        if (bytes != null) return bytes to null
        val history = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchHistory(promptId) { if (c.isActive) c.resume(it) } }
        // Only a server that still answers can say it isn't there
        if (client.getText("/queue", 64L * 1024 * 1024) !is ComfyUIClient.TextResult.Ok) return null
        val reason = VideoWatcher.errorOf(history?.optJSONObject(promptId)?.optJSONObject("status")?.optJSONArray("messages"))
        return null to (reason ?: app.getString(R.string.preview_error))
    }
}

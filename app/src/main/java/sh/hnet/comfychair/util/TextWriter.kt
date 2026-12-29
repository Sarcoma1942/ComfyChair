package sh.hnet.comfychair.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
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
import org.json.JSONArray
import org.json.JSONObject
import sh.hnet.comfychair.ComfyUIClient
import sh.hnet.comfychair.R
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.Details
import sh.hnet.comfychair.model.WatchPlan
import sh.hnet.comfychair.viewmodel.SourceUploads

/**
 * Something the server's language model is writing.
 *
 * @param key What it's for: one at a time for each
 * @param data Whatever the one who asked needs to go on once the [answer] is there
 */
data class WritingJob(val id: String, val key: String, val data: String, val promptId: String? = null, val answer: String? = null, val error: String? = null) {
    val running: Boolean get() = answer == null && error == null
}

/**
 * Has the model that watches videos write something: a job in the server's queue that leaves its words there as a file,
 * so the app can be closed meanwhile. An [answer][WritingJob.answer] waits until whoever asked [take]s it.
 */
object TextWriter {
    private const val FILE = "text_writer.json"
    private const val TAG = "TextWriter"
    /** Pictures are only looked at for what's in them */
    private const val MAX_EDGE = 768

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _jobs = MutableStateFlow<List<WritingJob>>(emptyList())
    val jobs: StateFlow<List<WritingJob>> = _jobs.asStateFlow()

    private lateinit var app: Context
    private val sending = Mutex()
    private val refreshing = Mutex()

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        VideoWatcher.ensureLoaded(app)
        _jobs.value = try {
            val a = File(app.filesDir, FILE).takeIf { it.exists() }?.let { JSONArray(it.readText()) } ?: JSONArray()
            (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                // Sending ended with the app
                val promptId = o.optString("promptId").ifEmpty { return@mapNotNull null }
                WritingJob(o.optString("id"), o.optString("key"), o.optString("data"), promptId, o.optString("answer").ifEmpty { null })
            }
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Not read: ${e.javaClass.simpleName}")
            emptyList()
        }
    }

    @Synchronized
    private fun change(edit: (List<WritingJob>) -> List<WritingJob>) {
        _jobs.value = edit(_jobs.value)
        val a = JSONArray()
        _jobs.value.filter { it.promptId != null }.forEach { job ->
            a.put(JSONObject().put("id", job.id).put("key", job.key).put("data", job.data).put("promptId", job.promptId).put("answer", job.answer.orEmpty()))
        }
        try {
            val temp = File(app.filesDir, "$FILE.tmp")
            temp.writeText(a.toString())
            temp.renameTo(File(app.filesDir, FILE))
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Not saved: ${e.javaClass.simpleName}")
        }
    }

    private fun changeJob(id: String, edit: (WritingJob) -> WritingJob) = change { list -> list.map { if (it.id == id) edit(it) else it } }

    private fun fail(id: String, message: String?) = changeJob(id) { it.copy(promptId = null, error = message ?: app.getString(R.string.details_error)) }

    /** Asks [question] about [pictures], for [key]; what was asked for it before is dropped. [front]: before all that waits. */
    fun start(context: Context, key: String, question: String, pictures: List<File>, data: String, maxLength: Int, folder: String = Details.FOLDER, front: Boolean = false) {
        ensureLoaded(context)
        _jobs.value.filter { it.key == key }.forEach { cancel(it.id) }
        val id = UUID.randomUUID().toString()
        change { it + WritingJob(id, key, data) }
        scope.launch {
            sending.withLock {
                if (_jobs.value.none { it.id == id }) return@withLock
                try {
                    send(id, question, pictures, maxLength, folder, front)
                } catch (e: Exception) {
                    DebugLogger.w(TAG, "Not sent: ${e.javaClass.simpleName}")
                    fail(id, null)
                }
            }
        }
    }

    private suspend fun send(id: String, question: String, pictures: List<File>, maxLength: Int, folder: String, front: Boolean) {
        val model = VideoWatcher.readyModel()
        val client = ConnectionManager.clientOrNull
        // It has been said what's missing
        if (model == null || client == null) return change { list -> list.filterNot { it.id == id } }
        val names = pictures.map { file ->
            SourceUploads.bytes(client, "details", small(file) ?: return fail(id, null), "jpg", "image/jpeg").filename ?: return fail(id, null)
        }
        val workflow = Details.workflow(names, model, question, folder, id, maxLength, Random.nextLong(0, Int.MAX_VALUE.toLong()))
        val (promptId, error) = suspendCancellableCoroutine { c ->
            client.submitPrompt(workflow, front) { ok, promptId, message, _, _ -> if (c.isActive) c.resume(promptId.takeIf { ok } to message) }
        }
        if (promptId.isNullOrEmpty()) return fail(id, error)
        // Taken back meanwhile
        if (_jobs.value.none { it.id == id }) return VideoWatcher.cancelOnServer(promptId)
        changeJob(id) { it.copy(promptId = promptId, data = JSONObject(it.data).put("folder", folder).toString()) }
    }

    private fun small(file: File): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val edge = maxOf(bounds.outWidth, bounds.outHeight)
        if (edge <= 0) return null
        var sample = 1
        while (edge / (sample * 2) >= MAX_EDGE) sample *= 2
        val bitmap = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val factor = MAX_EDGE.toFloat() / maxOf(bitmap.width, bitmap.height)
        val scaled = if (factor >= 1f) bitmap else
            Bitmap.createScaledBitmap(bitmap, (bitmap.width * factor).toInt().coerceAtLeast(1), (bitmap.height * factor).toInt().coerceAtLeast(1), true)
        return ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    /** Takes the job [id] back, off the server's queue too. */
    fun cancel(id: String) {
        val job = _jobs.value.firstOrNull { it.id == id } ?: return
        change { list -> list.filterNot { it.id == id } }
        val promptId = job.promptId ?: return
        if (job.running) scope.launch { VideoWatcher.cancelOnServer(promptId) }
    }

    /** The finished job for [key], which is then done with. */
    fun take(key: String): WritingJob? {
        val job = _jobs.value.firstOrNull { it.key == key && it.answer != null } ?: return null
        change { list -> list.filterNot { it.id == job.id } }
        return job
    }

    /** What was asked for [key] came to nothing after all. */
    fun failed(context: Context, key: String) = change { list ->
        list.filterNot { it.key == key } + WritingJob(UUID.randomUUID().toString(), key, "{}", error = context.getString(R.string.details_error))
    }

    fun hasJobs(): Boolean = _jobs.value.any { it.running && it.promptId != null }

    /** Asks the server how the jobs are getting on, and fetches the words of finished ones; false when it doesn't answer. */
    suspend fun refresh(): Boolean = refreshing.withLock {
        val out = _jobs.value.filter { it.running && it.promptId != null }
        val client = ConnectionManager.clientOrNull
        if (out.isEmpty() || client == null) return@withLock out.isEmpty()
        withContext(Dispatchers.IO) {
            val queue = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchQueue { if (c.isActive) c.resume(it) } } ?: return@withContext false
            val busy = listOf("queue_running", "queue_pending").flatMap { key ->
                queue.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONArray(it)?.optString(1) } }.orEmpty()
            }.toSet()
            for (job in out) {
                val promptId = job.promptId ?: continue
                if (promptId in busy) continue
                val folder = JSONObject(job.data).optString("folder").ifEmpty { Details.FOLDER }
                val words = suspendCancellableCoroutine<ByteArray?> { c ->
                    client.fetchRawBytes(WatchPlan.notesFile(job.id), folder, "output") { b, _ -> if (c.isActive) c.resume(b) }
                }?.toString(Charsets.UTF_8)?.trim()
                if (!words.isNullOrEmpty()) {
                    changeJob(job.id) { it.copy(answer = words) }
                    continue
                }
                // The queue answered but the file didn't: only a server that still answers can say it isn't there
                if (client.getText("/queue", 64L * 1024 * 1024) !is ComfyUIClient.TextResult.Ok) continue
                val history = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchHistory(promptId) { if (c.isActive) c.resume(it) } }
                fail(job.id, VideoWatcher.errorOf(history?.optJSONObject(promptId)?.optJSONObject("status")?.optJSONArray("messages")))
            }
            true
        }
    }
}

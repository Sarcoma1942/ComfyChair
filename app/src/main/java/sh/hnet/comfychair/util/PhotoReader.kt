package sh.hnet.comfychair.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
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
import sh.hnet.comfychair.model.Card
import sh.hnet.comfychair.model.PhotoButton
import sh.hnet.comfychair.model.PhotoPlan
import sh.hnet.comfychair.model.WatchPlan
import sh.hnet.comfychair.storage.CardLibrary
import sh.hnet.comfychair.viewmodel.SourceUploads

/** A picture dropped on a button, on its way to being a card. [promptId] is its job once it's in the server's queue; [first] an answer that said too little, while it's asked once more. */
data class PhotoJob(val id: String, val picture: String, val button: PhotoButton, val promptId: String? = null, val error: String? = null,
    val first: String? = null)

/**
 * The library's photo buttons: pictures kept beside them, and the vision model's words on one thing of a picture made
 * into a card. Like the watched videos, each is a job in the server's queue that leaves its words there as a file, so
 * the app can be closed meanwhile.
 */
object PhotoReader {
    const val DIR = "photo_buttons"
    private const val FILE = "photo_buttons.json"
    private const val TAG = "PhotoReader"
    /** Enough for a pattern or a buckle to be seen, small enough to be sent at once */
    private const val MAX_EDGE = 1536
    private const val THUMB_EDGE = 256

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _buttons = MutableStateFlow<List<PhotoButton>>(emptyList())
    val buttons: StateFlow<List<PhotoButton>> = _buttons.asStateFlow()
    /** The pictures beside the buttons, by file name, newest first */
    private val _pictures = MutableStateFlow<List<String>>(emptyList())
    val pictures: StateFlow<List<String>> = _pictures.asStateFlow()
    private val _jobs = MutableStateFlow<List<PhotoJob>>(emptyList())
    val jobs: StateFlow<List<PhotoJob>> = _jobs.asStateFlow()

    private lateinit var app: Context
    private val sending = Mutex()
    private val refreshing = Mutex()

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        VideoWatcher.ensureLoaded(app)
        CardLibrary.ensureLoaded(app)
        val saved = try {
            File(folder(), FILE).takeIf { it.exists() }?.let { JSONObject(it.readText()) }
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Not read: ${e.javaClass.simpleName}")
            null
        }
        _buttons.value = if (saved == null) PhotoButton.READY_MADE else PhotoButton.listFromJson(saved.optJSONArray("buttons"))
        _pictures.value = saved?.optJSONArray("pictures")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty().filter { file(it).exists() }
        _jobs.value = saved?.optJSONArray("jobs")?.let { a ->
            (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                PhotoJob(
                    o.optString("id"), o.optString("picture"), PhotoButton.fromJson(o.optJSONObject("button") ?: JSONObject()) ?: return@mapNotNull null,
                    // Sending ended with the app
                    promptId = o.optString("promptId").ifEmpty { return@mapNotNull null },
                    first = o.optString("first").ifEmpty { null }
                )
            }
        }.orEmpty()
        // Pictures nothing names any more
        val kept = _pictures.value.toSet() + _jobs.value.map { it.picture }
        folder().listFiles()?.filter { it.extension == "jpg" && it.name !in kept }?.forEach { it.delete() }
    }

    private fun folder() = File(app.filesDir, DIR).apply { mkdirs() }

    fun file(picture: String): File = File(folder(), picture)

    @Synchronized
    private fun save() {
        val o = JSONObject()
            .put("buttons", JSONArray().apply { _buttons.value.forEach { put(it.toJson()) } })
            .put("pictures", JSONArray(_pictures.value))
            .put("jobs", JSONArray().apply {
                _jobs.value.forEach { job ->
                    if (job.promptId != null) put(JSONObject().put("id", job.id).put("picture", job.picture).put("button", job.button.toJson()).put("promptId", job.promptId).put("first", job.first.orEmpty()))
                }
            })
        try {
            val temp = File(folder(), "$FILE.tmp")
            temp.writeText(o.toString())
            temp.renameTo(File(folder(), FILE))
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Not saved: ${e.javaClass.simpleName}")
        }
    }

    @Synchronized
    private fun changeJobs(edit: (List<PhotoJob>) -> List<PhotoJob>) {
        _jobs.value = edit(_jobs.value)
        save()
    }

    // The buttons

    /** [button] in the place of the one with its id, or last. */
    @Synchronized
    fun saveButton(button: PhotoButton) {
        val list = _buttons.value
        _buttons.value = if (list.any { it.id == button.id }) list.map { if (it.id == button.id) button else it } else list + button
        save()
    }

    @Synchronized
    fun removeButton(id: String) {
        _buttons.value = _buttons.value.filterNot { it.id == id }
        save()
    }

    // The pictures

    /** Pictures picked on the device; with [button], read by it at once. */
    fun addFromDevice(uris: List<Uri>, button: PhotoButton? = null) = uris.forEach { uri ->
        adding(button) {
            // Upright: ImageDecoder applies a camera photo's EXIF orientation
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(app.contentResolver, uri)) { decoder, _, _ -> decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
        }
    }

    fun addFromServer(name: String, button: PhotoButton? = null) = adding(button) { SourceUploads.serverImage(name) }

    private fun adding(button: PhotoButton?, load: suspend () -> Bitmap?) {
        scope.launch {
            val name = "${UUID.randomUUID()}.jpg"
            val ok = try {
                load()?.let { write(it, file(name), MAX_EDGE) } != null
            } catch (e: Exception) {
                DebugLogger.w(TAG, "Picture not added: ${e.javaClass.simpleName}")
                false
            }
            if (ok) {
                synchronized(this@PhotoReader) {
                    _pictures.value = listOf(name) + _pictures.value
                    save()
                }
                button?.let { read(name, it) }
            } else {
                AppErrors.report(app, R.string.error_reference_unreadable)
            }
        }
    }

    private fun write(bitmap: Bitmap, to: File, maxEdge: Int) {
        val factor = maxEdge.toFloat() / maxOf(bitmap.width, bitmap.height)
        val scaled = if (factor >= 1f) bitmap else
            Bitmap.createScaledBitmap(bitmap, (bitmap.width * factor).toInt().coerceAtLeast(1), (bitmap.height * factor).toInt().coerceAtLeast(1), true)
        to.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    }

    @Synchronized
    fun removePicture(name: String) {
        _pictures.value = _pictures.value - name
        save()
        // A job still needs it for its card's thumbnail: refresh() deletes it then
        if (_jobs.value.none { it.picture == name }) file(name).delete()
    }

    // Reading

    /** [picture] dropped on [button]. */
    fun read(picture: String, button: PhotoButton) {
        // Dropped twice is once
        if (_jobs.value.any { it.picture == picture && it.button.id == button.id && it.error == null }) return
        val id = UUID.randomUUID().toString()
        changeJobs { jobs -> jobs.filterNot { it.picture == picture && it.button.id == button.id } + PhotoJob(id, picture, button) }
        scope.launch { sending.withLock { send(id) } }
    }

    fun dismiss(id: String) {
        val job = _jobs.value.firstOrNull { it.id == id } ?: return
        changeJobs { jobs -> jobs.filterNot { it.id == id } }
        tidy(job.picture)
        val promptId = job.promptId ?: return
        scope.launch { VideoWatcher.cancelOnServer(promptId) }
    }

    /** Deletes [picture] once it's neither beside the buttons nor being read. */
    private fun tidy(picture: String) {
        if (picture !in _pictures.value && _jobs.value.none { it.picture == picture }) file(picture).delete()
    }

    private fun fail(id: String, message: String) {
        // Asking once more came to nothing: what was said before will do
        val job = _jobs.value.firstOrNull { it.id == id }
        val before = job?.first?.let { PhotoPlan.read(it, job.button, CardLibrary.newId()) }
        if (before != null) finish(job, before)
        else changeJobs { jobs -> jobs.map { if (it.id == id) it.copy(promptId = null, error = message) else it } }
    }

    /** [job] is done: [card] goes to the library with a small copy of the picture. */
    private fun finish(job: PhotoJob, card: Card) {
        CardLibrary.save(card.copy(picture = thumbnail(job.picture)))
        changeJobs { jobs -> jobs.filterNot { it.id == job.id } }
        tidy(job.picture)
    }

    private suspend fun send(id: String) {
        val job = _jobs.value.firstOrNull { it.id == id } ?: return
        val failed = app.getString(R.string.photo_error_send)
        try {
            val model = VideoWatcher.readyModel()
            val client = ConnectionManager.clientOrNull
            if (model == null || client == null) return fail(id, failed)
            val uploaded = SourceUploads.bytes(client, "photo", file(job.picture).readBytes(), "jpg", "image/jpeg").filename ?: return fail(id, failed)
            val workflow = PhotoPlan.workflow(uploaded, model, PhotoPlan.question(job.button, again = job.first != null), id, Random.nextLong(0, Int.MAX_VALUE.toLong()))
            val (promptId, error) = suspendCancellableCoroutine { c ->
                client.submitPrompt(workflow) { ok, promptId, message, _, _ -> if (c.isActive) c.resume(promptId.takeIf { ok } to message) }
            }
            if (promptId.isNullOrEmpty()) return fail(id, error ?: failed)
            // Taken away meanwhile
            if (_jobs.value.none { it.id == id }) return VideoWatcher.cancelOnServer(promptId)
            changeJobs { jobs -> jobs.map { if (it.id == id) it.copy(promptId = promptId) else it } }
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Not sent: ${e.javaClass.simpleName}")
            fail(id, failed)
        }
    }

    fun hasJobs(): Boolean = _jobs.value.any { it.promptId != null }

    /** Asks the server how the jobs are getting on, and makes cards of finished ones. */
    suspend fun refresh() = refreshing.withLock {
        val out = _jobs.value.filter { it.promptId != null }
        val client = ConnectionManager.clientOrNull
        if (out.isEmpty() || client == null) return@withLock
        withContext(Dispatchers.IO) {
            val queue = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchQueue { if (c.isActive) c.resume(it) } } ?: return@withContext
            val busy = listOf("queue_running", "queue_pending").flatMap { key ->
                queue.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONArray(it)?.optString(1) } }.orEmpty()
            }.toSet()
            for (job in out) {
                val promptId = job.promptId ?: continue
                if (promptId in busy) continue
                val words = suspendCancellableCoroutine<ByteArray?> { c ->
                    client.fetchRawBytes(WatchPlan.notesFile(job.id), PhotoPlan.FOLDER, "output") { b, _ -> if (c.isActive) c.resume(b) }
                }
                val answer = words?.toString(Charsets.UTF_8)
                val card = answer?.let { PhotoPlan.read(it, job.button, CardLibrary.newId()) }
                if (card != null) {
                    // Taken away while its words were fetched
                    if (_jobs.value.none { it.id == job.id }) continue
                    if (job.first == null && PhotoPlan.isThin(card, job.button)) {
                        // Under a new id, which names the file its next answer is saved in
                        val next = UUID.randomUUID().toString()
                        changeJobs { jobs -> jobs.map { if (it.id == job.id) it.copy(id = next, promptId = null, first = answer) else it } }
                        scope.launch { sending.withLock { send(next) } }
                        continue
                    }
                    val before = job.first?.let { PhotoPlan.read(it, job.button, CardLibrary.newId()) }
                    finish(job, if (before != null && before.text.length > card.text.length) before else card)
                    continue
                }
                // The queue answered but the file didn't: only a server that still answers can say it isn't there
                if (client.getText("/queue", 64L * 1024 * 1024) !is ComfyUIClient.TextResult.Ok) continue
                val history = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchHistory(promptId) { if (c.isActive) c.resume(it) } }
                val reason = VideoWatcher.errorOf(history?.optJSONObject(promptId)?.optJSONObject("status")?.optJSONArray("messages"))
                fail(job.id, reason ?: app.getString(R.string.photo_error_send))
            }
        }
    }

    /** A small copy of [picture] for a card, kept with the library's cards. */
    private fun thumbnail(picture: String): String? = try {
        val name = "${UUID.randomUUID()}.jpg"
        BitmapFactory.decodeFile(file(picture).absolutePath)?.let {
            write(it, File(CardLibrary.pictures(app), name), THUMB_EDGE)
            name
        }
    } catch (_: Exception) {
        null
    }
}

package sh.hnet.comfychair.storage

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import sh.hnet.comfychair.model.Finish
import sh.hnet.comfychair.util.DebugLogger

/**
 * The finishing touches of films (their title, credits, fades and music) by the id of what makes the film: one of the
 * Films, a storyboard or a story. A JSON file, with the music beside it.
 */
class FinishStorage(context: Context) {
    companion object {
        const val DIR = "finishing"
        private const val FILE = "finishing.json"
        private val LOCK = Any()

        private val _changes = MutableStateFlow(0)
        /** Goes up with every change, whoever made it */
        val changes: StateFlow<Int> = _changes.asStateFlow()
    }

    private val app = context.applicationContext
    private val folder = File(app.filesDir, DIR)

    fun music(finish: Finish): File? = finish.music?.let { File(folder, it) }?.takeIf { it.exists() }

    fun of(id: String): Finish = synchronized(LOCK) { load()[id] } ?: Finish()

    fun save(id: String, finish: Finish) = change { it + (id to finish) }

    fun forget(ids: List<String>) = change { it - ids.toSet() }

    /** The film [to] gets what [from] has. */
    fun copy(from: String, to: String) = change { all -> all[from]?.let { all + (to to it) } ?: (all - to) }

    /** Brings the music at [uri] here; returns its file's name, or null when it can't be read. It goes again unless a film gets it. */
    fun bring(uri: Uri): String? {
        val file = File(folder.apply { mkdirs() }, "${UUID.randomUUID()}.audio")
        return try {
            app.contentResolver.openInputStream(uri)?.use { from -> file.outputStream().use { from.copyTo(it) } } ?: return null
            file.name
        } catch (e: Exception) {
            DebugLogger.w("FinishStorage", "Music not read: ${e.javaClass.simpleName}")
            file.delete()
            null
        }
    }

    /** What the file at [uri] is called, without its ending. */
    fun nameOf(uri: Uri): String = try {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (_: Exception) {
        null
    }.orEmpty().substringBeforeLast('.')

    fun discard(music: String) {
        File(folder, music).delete()
    }

    private fun load(): Map<String, Finish> = try {
        val o = JSONObject(File(folder, FILE).takeIf { it.exists() }?.readText() ?: "{}")
        o.keys().asSequence().toList().mapNotNull { id -> o.optJSONObject(id)?.let { id to Finish.fromJson(it) } }.toMap()
    } catch (e: Exception) {
        DebugLogger.w("FinishStorage", "Not read: ${e.javaClass.simpleName}")
        emptyMap()
    }

    private fun change(edit: (Map<String, Finish>) -> Map<String, Finish>) = synchronized(LOCK) {
        val before = load()
        val after = edit(before).filterValues { it != Finish() }
        if (after == before) return@synchronized
        try {
            folder.mkdirs()
            val temp = File(folder, "$FILE.tmp")
            temp.writeText(JSONObject().apply { after.forEach { (id, finish) -> put(id, finish.toJson()) } }.toString())
            temp.renameTo(File(folder, FILE))
            _changes.update { it + 1 }
            // Music no film has any more
            val used = after.values.mapNotNull { it.music }.toSet()
            before.values.mapNotNull { it.music }.filter { it !in used }.forEach(::discard)
        } catch (e: Exception) {
            DebugLogger.w("FinishStorage", "Not saved: ${e.javaClass.simpleName}")
        }
    }
}

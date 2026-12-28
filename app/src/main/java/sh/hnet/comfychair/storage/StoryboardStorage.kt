package sh.hnet.comfychair.storage

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import sh.hnet.comfychair.model.Scene
import sh.hnet.comfychair.model.Storyboard
import sh.hnet.comfychair.util.DebugLogger

/** The storyboards, in a JSON file, with their scenes' clips and joined films beside it in the app's own storage. */
class StoryboardStorage(private val context: Context) {
    companion object {
        const val DIR = "storyboards"
        /** The pictures, clips and sounds beside the scenes' cards */
        const val REFERENCES_DIR = "storyboard_references"
        private const val FILE = "storyboards.json"
    }

    class Saved(val boards: List<Storyboard>, val openId: String?)

    private val folder = File(context.applicationContext.filesDir, DIR).apply { mkdirs() }
    private val references = File(context.applicationContext.filesDir, REFERENCES_DIR)

    /** A take's clip, as it goes into the film */
    fun clip(takeId: String) = File(folder, "$takeId.mp4")

    /** A take's last moment, for the next scene to carry on from */
    fun end(takeId: String) = File(folder, "${takeId}_end.mp4")

    fun film(boardId: String) = File(folder, "film_$boardId.mp4")

    fun load(): Saved {
        val file = File(folder, FILE)
        if (!file.exists()) return Saved(emptyList(), null)
        return try {
            val o = JSONObject(file.readText())
            val array = o.optJSONArray("boards") ?: JSONArray()
            val saved = Saved((0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(Storyboard::fromJson) }, o.optString("open").ifEmpty { null })
            clear(saved.boards)
            saved
        } catch (e: Exception) {
            DebugLogger.w("StoryboardStorage", "Not read: ${e.javaClass.simpleName}")
            file.renameTo(File(folder, "$FILE.unreadable"))
            Saved(emptyList(), null)
        }
    }

    /** Files nothing uses any more: clips made again since, and what went with removed scenes. */
    private fun clear(boards: List<Storyboard>) {
        val scenes = boards.flatMap { it.scenes }
        val kept = scenes.flatMap { it.takes }.flatMap { listOf(clip(it.id), end(it.id)) }.toSet() + boards.map { film(it.id) }
        folder.listFiles()?.filter { it.extension == "mp4" && it !in kept }?.forEach { it.delete() }
        // The clips made in films keep what they were made from
        val made = FilmStorage(context).films().flatMap { it.scenes.values }.mapNotNull { text -> runCatching { Scene.fromJson(JSONObject(text)) }.getOrNull() }
        val used = (scenes + made).flatMap { s -> (0 until s.references.length()).mapNotNull { s.references.optJSONObject(it)?.optString("file") } }.toSet()
        references.listFiles()?.filter { it.name !in used }?.forEach { it.delete() }
    }

    fun save(boards: List<Storyboard>, openId: String?) {
        try {
            val temp = File(folder, "$FILE.tmp")
            temp.writeText(JSONObject().put("boards", JSONArray().apply { boards.forEach { put(it.toJson()) } }).put("open", openId.orEmpty()).toString())
            temp.renameTo(File(folder, FILE))
        } catch (e: Exception) {
            DebugLogger.w("StoryboardStorage", "Not saved: ${e.javaClass.simpleName}")
        }
    }
}

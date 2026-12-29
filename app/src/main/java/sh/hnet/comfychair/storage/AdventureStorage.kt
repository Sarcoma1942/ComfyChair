package sh.hnet.comfychair.storage

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import sh.hnet.comfychair.model.Adventure
import sh.hnet.comfychair.util.DebugLogger

/** The adventures, in a JSON file, with the films of the ways taken through them beside it. */
class AdventureStorage(context: Context) {
    companion object {
        const val DIR = "adventures"
        private const val FILE = "adventures.json"
    }

    class Saved(val adventures: List<Adventure>, val openId: String?)

    private val folder = File(context.applicationContext.filesDir, DIR).apply { mkdirs() }

    /** The film of the way to the page [pageId] of the adventure [id]. */
    fun film(id: String, pageId: String) = File(folder, "film_${id}_$pageId.mp4")

    /** Deletes the films of the adventure [id], or only those of the ways to [pageIds]. */
    fun forget(id: String, pageIds: List<String>? = null) {
        folder.listFiles()?.filter { it.name.startsWith("film_${id}_") && (pageIds == null || it.nameWithoutExtension.substringAfterLast('_') in pageIds) }?.forEach { it.delete() }
    }

    fun load(): Saved {
        val file = File(folder, FILE)
        if (!file.exists()) return Saved(emptyList(), null)
        return try {
            val o = JSONObject(file.readText())
            val array = o.optJSONArray("adventures") ?: JSONArray()
            Saved((0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(Adventure::fromJson) }, o.optString("open").ifEmpty { null })
        } catch (e: Exception) {
            DebugLogger.w("AdventureStorage", "Not read: ${e.javaClass.simpleName}")
            file.renameTo(File(folder, "$FILE.unreadable"))
            Saved(emptyList(), null)
        }
    }

    fun save(adventures: List<Adventure>, openId: String?) {
        try {
            val temp = File(folder, "$FILE.tmp")
            temp.writeText(JSONObject().put("adventures", JSONArray().apply { adventures.forEach { put(it.toJson()) } }).put("open", openId.orEmpty()).toString())
            temp.renameTo(File(folder, FILE))
        } catch (e: Exception) {
            DebugLogger.w("AdventureStorage", "Not saved: ${e.javaClass.simpleName}")
        }
    }
}

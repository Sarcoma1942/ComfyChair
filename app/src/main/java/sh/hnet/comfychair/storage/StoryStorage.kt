package sh.hnet.comfychair.storage

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import sh.hnet.comfychair.model.Story
import sh.hnet.comfychair.util.DebugLogger

/** The stories to be acted out, in a JSON file, with the whole films made of them beside it. */
class StoryStorage(context: Context) {
    companion object {
        const val DIR = "stories"
        private const val FILE = "stories.json"
    }

    class Saved(val stories: List<Story>, val openId: String?)

    private val folder = File(context.applicationContext.filesDir, DIR).apply { mkdirs() }

    fun film(storyId: String) = File(folder, "film_$storyId.mp4")

    fun load(): Saved {
        val file = File(folder, FILE)
        if (!file.exists()) return Saved(emptyList(), null)
        return try {
            val o = JSONObject(file.readText())
            val array = o.optJSONArray("stories") ?: JSONArray()
            Saved((0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(Story::fromJson) }, o.optString("open").ifEmpty { null })
        } catch (e: Exception) {
            DebugLogger.w("StoryStorage", "Not read: ${e.javaClass.simpleName}")
            file.renameTo(File(folder, "$FILE.unreadable"))
            Saved(emptyList(), null)
        }
    }

    fun save(stories: List<Story>, openId: String?) {
        try {
            val temp = File(folder, "$FILE.tmp")
            temp.writeText(JSONObject().put("stories", JSONArray().apply { stories.forEach { put(it.toJson()) } }).put("open", openId.orEmpty()).toString())
            temp.renameTo(File(folder, FILE))
        } catch (e: Exception) {
            DebugLogger.w("StoryStorage", "Not saved: ${e.javaClass.simpleName}")
        }
    }
}

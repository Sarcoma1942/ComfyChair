package sh.hnet.comfychair.storage

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import sh.hnet.comfychair.util.DebugLogger
import sh.hnet.comfychair.viewmodel.GalleryItem

/**
 * The gallery as last seen, per server, kept in the app's files: ComfyUI keeps its job history in memory only, so a
 * restart of the server (or llama-swap putting it to sleep) empties /history while the files stay in its output
 * folder. Saved files from earlier jobs are shown from here, newest first after the server's own history.
 * Temporary previews are left out: ComfyUI clears its temp folder on start.
 */
object KeptGallery {
    private const val TAG = "KeptGallery"
    private const val DIR = "kept_gallery"

    private fun file(context: Context, serverId: String) =
        File(File(context.filesDir, DIR).apply { mkdirs() }, "${serverId.replace(Regex("[^A-Za-z0-9_-]"), "_")}.json")

    @Synchronized
    fun load(context: Context, serverId: String): List<GalleryItem> = try {
        val f = file(context, serverId)
        if (!f.exists()) emptyList() else {
            val array = JSONArray(f.readText())
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                GalleryItem(
                    promptId = o.optString("promptId").ifEmpty { return@mapNotNull null },
                    filename = o.optString("filename").ifEmpty { return@mapNotNull null },
                    subfolder = o.optString("subfolder"),
                    type = o.optString("type", "output"),
                    isVideo = o.optBoolean("isVideo")
                )
            }
        }
    } catch (e: Exception) {
        DebugLogger.w(TAG, "Kept gallery not read: ${e.javaClass.simpleName}")
        emptyList()
    }

    @Synchronized
    fun save(context: Context, serverId: String, items: List<GalleryItem>) {
        try {
            val array = JSONArray()
            items.filter { it.type == "output" }.forEach { item ->
                array.put(JSONObject().apply {
                    put("promptId", item.promptId)
                    put("filename", item.filename)
                    put("subfolder", item.subfolder)
                    put("type", item.type)
                    put("isVideo", item.isVideo)
                })
            }
            val f = file(context, serverId)
            val temp = File(f.parentFile, f.name + ".tmp")
            temp.writeText(array.toString())
            temp.renameTo(f)
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Kept gallery not saved: ${e.javaClass.simpleName}")
        }
    }

    /**
     * The server's items (newest first) followed by kept items the server no longer lists, numbered again so that
     * sorting by index keeps this order.
     */
    fun merge(server: List<GalleryItem>, kept: List<GalleryItem>, excluded: Set<String>): List<GalleryItem> {
        val seen = server.mapTo(HashSet()) { it.promptId to it.filename }
        val older = kept.filter { (it.promptId to it.filename) !in seen && it.promptId !in excluded && it.type == "output" }
        val all = server + older
        return all.mapIndexed { i, item -> item.copy(index = all.size - i) }
    }
}

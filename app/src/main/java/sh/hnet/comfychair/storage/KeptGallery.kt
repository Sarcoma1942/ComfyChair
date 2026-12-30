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
                    isVideo = o.optBoolean("isVideo"),
                    time = o.optLong("time")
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
            items.filter { it.type == "output" && !it.promptId.startsWith(OUTPUT_PREFIX) }.forEach { item ->
                array.put(JSONObject().apply {
                    put("promptId", item.promptId)
                    put("filename", item.filename)
                    put("subfolder", item.subfolder)
                    put("type", item.type)
                    put("isVideo", item.isVideo)
                    put("time", item.time)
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

    /** The prompt id given to a file found in the output folder with no job behind it */
    const val OUTPUT_PREFIX = "output:"

    private fun hiddenFile(context: Context, serverId: String) =
        File(File(context.filesDir, DIR).apply { mkdirs() }, "${serverId.replace(Regex("[^A-Za-z0-9_-]"), "_")}.hidden.json")

    /** The files of [items] that the output folder's listing (its top level) shows by themselves. */
    fun listedFiles(items: List<GalleryItem>): List<String> =
        items.filter { it.type == "output" && it.subfolder.isEmpty() }.map { it.filename }

    /** Output-folder files deleted from the gallery: the file stays on the server, so it is hidden from then on. */
    @Synchronized
    fun hidden(context: Context, serverId: String): Set<String> = try {
        val f = hiddenFile(context, serverId)
        if (!f.exists()) emptySet() else JSONArray(f.readText()).let { a -> (0 until a.length()).map { a.optString(it) }.toSet() }
    } catch (_: Exception) {
        emptySet()
    }

    @Synchronized
    fun hide(context: Context, serverId: String, names: Collection<String>) {
        try {
            val all = hidden(context, serverId) + names
            hiddenFile(context, serverId).writeText(JSONArray(all.toList()).toString())
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Hidden list not saved: ${e.javaClass.simpleName}")
        }
    }

    /**
     * Files of the output folder ([names], newest first by file date) that no job in [items] shows: work from before
     * the gallery was kept, or from the server's own web page. The listing gives no dates, so each file takes the time
     * of the nearest newer file a known job made (just after it), or just ahead of the newest known one if none is newer,
     * and everything is sorted newest first. With no known jobs in the folder they go after the rest.
     */
    fun withOutputFolder(items: List<GalleryItem>, names: List<String>, hidden: Set<String>, isVideo: (String) -> Boolean): List<GalleryItem> {
        val timeOf = HashMap<String, Long>()
        for (item in items) {
            val key = (if (item.subfolder.isEmpty()) "" else item.subfolder + "/") + item.filename
            if (item.time > 0) timeOf[key] = maxOf(timeOf[key] ?: 0L, item.time)
            else timeOf.putIfAbsent(key, 0L)
        }
        val firstAnchor = names.firstNotNullOfOrNull { n -> timeOf[n]?.takeIf { it > 0 } }
        var anchor = firstAnchor?.plus(1) ?: 0L
        val extra = ArrayList<GalleryItem>()
        // Known files whose job's time isn't: they get theirs the same way
        val timeless = HashMap<String, Long>()
        for (name in names) {
            val known = timeOf[name]
            if (known != null) {
                if (known > 0) anchor = known else timeless[name] = anchor
                continue
            }
            if (name in hidden) continue
            // An H3 still's one-frame clip: its picture is listed instead
            if (name.contains(sh.hnet.comfychair.viewmodel.ReferenceToVideoViewModel.STILL_CLIP_PREFIX)) continue
            extra += GalleryItem(
                promptId = OUTPUT_PREFIX + name, filename = name, subfolder = "", type = "output",
                isVideo = isVideo(name), time = anchor
            )
        }
        val timed = items.map { item -> if (item.time > 0 || item.subfolder.isNotEmpty()) item else timeless[item.filename]?.let { item.copy(time = it) } ?: item }
        val all = (timed + extra).withIndex()
            .sortedWith(compareByDescending<IndexedValue<GalleryItem>> { it.value.time }.thenBy { it.index })
            .map { it.value }
        return all.mapIndexed { i, item -> item.copy(index = all.size - i) }
    }

    /**
     * [items] without those whose file was deleted on the server: it isn't among [names], all there is in the output
     * folder. Only left out, not forgotten, so whatever comes back is there again. What [names] can't tell stays: files
     * in subfolders, which the listing leaves out, and other kinds than [listed]. The server gives a deleted file's name
     * to a new one: that's the newest job's then ([items] come newest first).
     */
    fun withoutGone(items: List<GalleryItem>, names: List<String>, listed: (String) -> Boolean): List<GalleryItem> {
        val there = names.toHashSet()
        val seen = HashSet<String>()
        return items.filter { it.type != "output" || it.subfolder.isNotEmpty() || !listed(it.filename) || it.filename in there && seen.add(it.filename) }
    }

    private fun goneFile(context: Context, serverId: String) =
        File(File(context.filesDir, DIR).apply { mkdirs() }, "${serverId.replace(Regex("[^A-Za-z0-9_-]"), "_")}.gone.json")

    /** The kept items whose files were gone when the server last said what there is, for when it says nothing. */
    @Synchronized
    fun gone(context: Context, serverId: String): Set<Pair<String, String>> = try {
        val f = goneFile(context, serverId)
        if (!f.exists()) emptySet() else JSONArray(f.readText()).let { a ->
            (0 until a.length()).mapNotNull { i -> a.optJSONArray(i)?.let { it.optString(0) to it.optString(1) } }.toSet()
        }
    } catch (_: Exception) {
        emptySet()
    }

    @Synchronized
    fun setGone(context: Context, serverId: String, items: List<GalleryItem>) {
        try {
            if (items.isEmpty()) goneFile(context, serverId).delete()
            else goneFile(context, serverId).writeText(JSONArray(items.map { JSONArray(listOf(it.promptId, it.filename)) }).toString())
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Gone files not saved: ${e.javaClass.simpleName}")
        }
    }

    /**
     * The server's items (newest first) followed by kept items the server no longer lists, numbered again so that
     * sorting by index keeps this order.
     */
    fun merge(server: List<GalleryItem>, kept: List<GalleryItem>, excluded: Set<String>): List<GalleryItem> {
        val seen = server.mapTo(HashSet()) { it.promptId to it.filename }
        val older = kept.filter { (it.promptId to it.filename) !in seen && it.promptId !in excluded && it.type == "output" }
        // Newest first by when the job ran; items without a time (kept before times were) after the ones with,
        // in the order they had
        val all = (server + older).withIndex()
            .sortedWith(compareByDescending<IndexedValue<GalleryItem>> { it.value.time }.thenBy { it.index })
            .map { it.value }
        return all.mapIndexed { i, item -> item.copy(index = all.size - i) }
    }
}

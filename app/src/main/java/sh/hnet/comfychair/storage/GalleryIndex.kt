package sh.hnet.comfychair.storage

import android.content.Context
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import sh.hnet.comfychair.util.DebugLogger
import sh.hnet.comfychair.util.MetadataParser
import sh.hnet.comfychair.viewmodel.GalleryItem

/**
 * What the Gallery searches and filters by, kept per server in the app's files: each job's prompt (read once from the
 * server's history, which forgets it on a restart) and the items marked as favourites.
 */
object GalleryIndex {
    private const val TAG = "GalleryIndex"
    private const val DIR = "gallery_index"

    private val _prompts = MutableStateFlow<Map<String, String>>(emptyMap())
    /** Job id -> positive prompt */
    val prompts: StateFlow<Map<String, String>> = _prompts

    private val _favourites = MutableStateFlow<Set<String>>(emptySet())
    /** Item keys ("promptId_filename") */
    val favourites: StateFlow<Set<String>> = _favourites

    private var loadedFor: String? = null

    private fun file(context: Context, serverId: String, kind: String) =
        File(File(context.filesDir, DIR).apply { mkdirs() }, "${serverId.replace(Regex("[^A-Za-z0-9_-]"), "_")}.$kind.json")

    /** The prompts, a line a job. It ends in "json" as the backup keeps those files in the backup itself. */
    private fun promptNotes(context: Context, serverId: String) =
        JobNotes(file(context, serverId, "prompts.lines"), file(context, serverId, "prompts"))

    @Synchronized
    fun ensureLoaded(context: Context, serverId: String) {
        if (loadedFor == serverId) return
        loadedFor = serverId
        _prompts.value = try {
            promptNotes(context, serverId).read { it as? String }
        } catch (_: Exception) {
            emptyMap()
        }
        _favourites.value = try {
            val a = JSONArray(file(context, serverId, "favourites").takeIf { it.exists() }?.readText() ?: "[]")
            (0 until a.length()).map { a.optString(it) }.toSet()
        } catch (_: Exception) {
            emptySet()
        }
    }

    /** The prompts of the history's jobs not indexed yet ([history]: ComfyUI's /history answer). */
    @Synchronized
    fun indexHistory(context: Context, serverId: String, history: JSONObject) {
        ensureLoaded(context, serverId)
        val known = _prompts.value
        val found = mutableMapOf<String, String>()
        history.keys().forEach { promptId ->
            if (promptId in known) return@forEach
            val workflow = history.optJSONObject(promptId)?.optJSONArray("prompt")?.optJSONObject(2) ?: return@forEach
            val prompt = MetadataParser.parseWorkflowJson(workflow.toString())?.positivePrompt.orEmpty()
            found[promptId] = prompt
        }
        addPrompts(context, serverId, found)
    }

    /** Keeps the prompts [found], by their jobs' ids. */
    @Synchronized
    fun addPrompts(context: Context, serverId: String, found: Map<String, String>) {
        if (found.isEmpty()) return
        ensureLoaded(context, serverId)
        _prompts.value = _prompts.value + found
        try {
            promptNotes(context, serverId).add(found)
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Prompts not saved: ${e.javaClass.simpleName}")
        }
    }

    @Synchronized
    fun toggleFavourites(context: Context, serverId: String, keys: Set<String>) {
        ensureLoaded(context, serverId)
        val current = _favourites.value
        // All of them favourites already: unmark; else mark them all
        _favourites.value = if (keys.all { it in current }) current - keys else current + keys
        try {
            file(context, serverId, "favourites").writeText(JSONArray(_favourites.value.toList()).toString())
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Favourites not saved: ${e.javaClass.simpleName}")
        }
    }

    /** A still made on H3 Still (a one-frame clip on the server) counts as a picture. */
    fun isPicture(item: GalleryItem): Boolean = !item.isVideo || item.filename.contains("ComfyChair-still")
}

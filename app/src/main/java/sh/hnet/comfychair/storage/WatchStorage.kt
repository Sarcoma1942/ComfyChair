package sh.hnet.comfychair.storage

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import sh.hnet.comfychair.model.Card
import sh.hnet.comfychair.model.Closeness
import sh.hnet.comfychair.model.Telling
import sh.hnet.comfychair.model.WatchAsk
import sh.hnet.comfychair.model.WatchLook
import sh.hnet.comfychair.util.DebugLogger

enum class WatchStatus {
    /** Waiting for Start */
    WAITING,
    /** Being sent to the server */
    SENDING,
    /** In the server's queue */
    QUEUED,
    WATCHING,
    /** Notes made (or nothing asked for since) */
    READY,
    FAILED
}

/** What one watch of a video saw, as cards the user can edit. */
data class WatchNotes(val time: Long, val closeness: Closeness, val cards: List<Card>)

/**
 * A video on the Watch list.
 *
 * @param file The clip's name in the list's own folder
 * @param telling How much is written down of the whole clip
 * @param focus The ids of the buttons ticked for it, and [WatchLook.WHOLE]
 * @param promptId Its job on the server while there is one; [prefix] names the notes the job saves there
 * @param asks What that job asks, in order; empty for one sent before each question was asked by itself
 * @param error Why it failed
 */
data class WatchItem(
    val id: String,
    val name: String,
    val file: String,
    val status: WatchStatus = WatchStatus.WAITING,
    val closeness: Closeness = Closeness.CLOSE,
    val telling: Telling = Telling.FULL,
    val focus: Set<String> = setOf(WatchLook.WHOLE),
    val promptId: String? = null,
    val prefix: String? = null,
    val sentCloseness: Closeness? = null,
    val asks: List<WatchAsk> = emptyList(),
    val error: String? = null,
    val notes: List<WatchNotes> = emptyList()
) {
    /** On its way to being watched */
    val busy: Boolean get() = status == WatchStatus.SENDING || status == WatchStatus.QUEUED || status == WatchStatus.WATCHING
}

/** The Watch list: its videos as files, and a JSON file with the rest, in the app's own storage. */
class WatchStorage(context: Context) {
    companion object {
        const val DIR = "watch"
        private const val FILE = "watch.json"
        private const val LOOKS_FILE = "looks.json"
    }

    val folder: File = File(context.applicationContext.filesDir, DIR).apply { mkdirs() }

    fun file(item: WatchItem): File = File(folder, item.file)

    fun load(): List<WatchItem> {
        val file = File(folder, FILE)
        if (!file.exists()) return emptyList()
        return try {
            val array = JSONArray(file.readText())
            (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(::read) }
        } catch (e: Exception) {
            DebugLogger.w("WatchStorage", "List not read: ${e.javaClass.simpleName}")
            file.renameTo(File(folder, "$FILE.unreadable"))
            emptyList()
        }
    }

    private fun read(o: JSONObject): WatchItem? {
        val status = WatchStatus.entries.firstOrNull { it.name == o.optString("status") } ?: WatchStatus.WAITING
        val notes = o.optJSONArray("notes")
        return WatchItem(
            id = o.optString("id").ifEmpty { return null },
            name = o.optString("name"),
            file = o.optString("file"),
            // Sending ended with the app
            status = if (status == WatchStatus.SENDING) WatchStatus.WAITING else status,
            closeness = Closeness.of(o.optString("closeness")),
            telling = Telling.of(o.optString("telling")),
            focus = o.optJSONArray("focus")?.let { a ->
                (0 until a.length()).map { i -> a.optString(i) }.filter { it.isNotEmpty() }.toSet()
            }.orEmpty().let { ticked ->
                when {
                    o.has("asks") -> ticked
                    // From when what was ticked was only a hint for the whole clip; two were ticked from the start
                    ticked == setOf(WatchLook.PEOPLE, WatchLook.MOVEMENT) -> setOf(WatchLook.WHOLE)
                    else -> ticked + WatchLook.WHOLE
                }
            },
            promptId = o.optString("promptId").ifEmpty { null },
            prefix = o.optString("prefix").ifEmpty { null },
            sentCloseness = o.optString("sentCloseness").ifEmpty { null }?.let(Closeness::of),
            asks = o.optJSONArray("asks")?.let { a -> (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let(WatchAsk::fromJson) } }.orEmpty(),
            error = o.optString("error").ifEmpty { null },
            notes = if (notes == null) emptyList() else (0 until notes.length()).mapNotNull { i ->
                val n = notes.optJSONObject(i) ?: return@mapNotNull null
                WatchNotes(n.optLong("time"), Closeness.of(n.optString("closeness")), Card.listFromJson(n.optJSONArray("cards")))
            }
        )
    }

    fun save(items: List<WatchItem>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(JSONObject().apply {
                put("id", item.id)
                put("name", item.name)
                put("file", item.file)
                put("status", item.status.name)
                put("closeness", item.closeness.name)
                put("telling", item.telling.name)
                put("focus", JSONArray(item.focus.toList()))
                item.promptId?.let { put("promptId", it) }
                item.prefix?.let { put("prefix", it) }
                item.sentCloseness?.let { put("sentCloseness", it.name) }
                put("asks", JSONArray().apply { item.asks.forEach { put(it.toJson()) } })
                item.error?.let { put("error", it) }
                put("notes", JSONArray().apply {
                    item.notes.forEach { n ->
                        put(JSONObject().put("time", n.time).put("closeness", n.closeness.name).put("cards", Card.listToJson(n.cards)))
                    }
                })
            })
        }
        write(FILE, array)
    }

    /** The buttons for videos, or null while the user has changed nothing. [named] gives a ready-made one its name. */
    fun loadLooks(named: (WatchLook) -> WatchLook): List<WatchLook>? {
        val file = File(folder, LOOKS_FILE)
        if (!file.exists()) return null
        return try {
            WatchLook.listFromJson(JSONArray(file.readText()), named)
        } catch (e: Exception) {
            DebugLogger.w("WatchStorage", "Looks not read: ${e.javaClass.simpleName}")
            file.renameTo(File(folder, "$LOOKS_FILE.unreadable"))
            null
        }
    }

    fun saveLooks(looks: List<WatchLook>) = write(LOOKS_FILE, JSONArray().apply { looks.forEach { put(it.toJson()) } })

    private fun write(name: String, array: JSONArray) {
        try {
            val temp = File(folder, "$name.tmp")
            temp.writeText(array.toString())
            temp.renameTo(File(folder, name))
        } catch (e: Exception) {
            DebugLogger.w("WatchStorage", "$name not saved: ${e.javaClass.simpleName}")
        }
    }
}

package sh.hnet.comfychair.storage

import android.content.Context
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import sh.hnet.comfychair.ComfyUIClient
import sh.hnet.comfychair.model.MadeWith
import sh.hnet.comfychair.model.Tagged
import sh.hnet.comfychair.util.DebugLogger
import sh.hnet.comfychair.util.FileNotes
import sh.hnet.comfychair.util.MetadataParser
import sh.hnet.comfychair.util.UuidUtils
import sh.hnet.comfychair.viewmodel.GalleryItem

/**
 * The cards everything in the Gallery was made with, by its job. New files say so themselves ([Tagged]). Of older ones
 * the pictures that went along are kept, and with the prompt they tell who and what is in it, as far as the library
 * still has them. Kept per server beside the [GalleryIndex].
 */
object GalleryTags {
    private const val TAG = "GalleryTags"
    private const val DIR = "gallery_index"
    /** Files read between two saves */
    private const val BATCH = 20
    /** What uploaded reference pictures are called on the server, before the hash of their content */
    private const val PICTURE_PREFIX = "r2v_ref"

    /** What a job's files say: the cards, or for an older one the [pictures] it was given. */
    private data class Note(val made: Tagged?, val pictures: List<String> = emptyList())

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val notes = MutableStateFlow<Map<String, Note>>(emptyMap())
    private val _made = MutableStateFlow<Map<String, Tagged>>(emptyMap())

    /** Job id -> the cards it was made with, named as the library names them now; a job without any isn't in it */
    val made: StateFlow<Map<String, Tagged>> = _made.asStateFlow()

    private val _unread = MutableStateFlow(0)
    /** How many files are still to be looked at */
    val unread: StateFlow<Int> = _unread.asStateFlow()

    private var loadedFor: String? = null
    private var watching = false

    /** The name on the server of each photo in the library, by its file. A changed photo is another file. */
    private val photoNames = ConcurrentHashMap<String, String>()

    fun of(promptId: String, filename: String): MadeWith? = made.value[promptId]?.of(filename)

    private fun file(context: Context, serverId: String) =
        File(File(context.filesDir, DIR).apply { mkdirs() }, "${serverId.replace(Regex("[^A-Za-z0-9_-]"), "_")}.cards.json")

    @Synchronized
    fun ensureLoaded(context: Context, serverId: String) {
        follow(context.applicationContext)
        if (loadedFor == serverId) return
        loadedFor = serverId
        notes.value = try {
            val o = JSONObject(file(context, serverId).takeIf { it.exists() }?.readText() ?: "{}")
            o.keys().asSequence().associateWith { id ->
                val note = o.optJSONObject(id)
                Note(
                    note?.optJSONObject("made")?.let(Tagged::fromJson),
                    note?.optJSONArray("pictures")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
                )
            }
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Cards not read: ${e.javaClass.simpleName}")
            emptyMap()
        }
    }

    @Synchronized
    private fun add(context: Context, serverId: String, found: Map<String, Note>) {
        if (found.isEmpty()) return
        ensureLoaded(context, serverId)
        notes.value = notes.value + found
        try {
            val all = JSONObject()
            notes.value.forEach { (id, note) ->
                all.put(id, JSONObject().apply {
                    note.made?.let { put("made", it.toJson()) }
                    if (note.pictures.isNotEmpty()) put("pictures", JSONArray(note.pictures))
                })
            }
            val target = file(context, serverId)
            val temp = File(target.parentFile, target.name + ".tmp")
            temp.writeText(all.toString())
            temp.renameTo(target)
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Cards not saved: ${e.javaClass.simpleName}")
        }
    }

    private fun note(made: Tagged?, workflow: String?): Pair<Note, String?> {
        val parsed = workflow?.let(MetadataParser::parseWorkflowJson)
        val pictures = if (made != null) emptyList() else parsed?.references.orEmpty().filter { it.first == "image" }.map { it.second }
        return Note(made, pictures) to parsed?.positivePrompt
    }

    /** The cards of the history's jobs not known yet ([history]: ComfyUI's /history answer). */
    fun indexHistory(context: Context, serverId: String, history: JSONObject) {
        ensureLoaded(context, serverId)
        val known = notes.value
        add(context, serverId, history.keys().asSequence().filter { it !in known }.mapNotNull { id ->
            val job = history.optJSONObject(id)?.optJSONArray("prompt") ?: return@mapNotNull null
            id to note(Tagged.ofJob(job.optJSONObject(3)), job.optJSONObject(2)?.toString()).first
        }.toMap())
    }

    /**
     * Looks into the files of [items] whose job the app knows nothing of, a small part of each, one after another. To
     * be called while the Gallery is open only, so a server asleep isn't woken; it goes on where it stopped.
     */
    suspend fun readFiles(context: Context, serverId: String, client: ComfyUIClient, items: List<GalleryItem>) = withContext(Dispatchers.IO) {
        ensureLoaded(context, serverId)
        val known = notes.value
        val left = items.filter { it.type == "output" && it.promptId !in known }.distinctBy { it.promptId }
        _unread.value = left.size
        val found = LinkedHashMap<String, Note>()
        val prompts = LinkedHashMap<String, String>()
        fun save() {
            add(context, serverId, found.toMap())
            GalleryIndex.addPrompts(context, serverId, prompts.toMap())
            found.clear()
            prompts.clear()
        }
        try {
            var failed = 0
            for (item in left) {
                val texts = FileNotes.read(item.filename) { from, length -> client.fetchPart(item.filename, item.subfolder, item.type, from, length) }
                if (texts == null) {
                    // The server is gone: another time
                    if (++failed >= 3) break
                    delay(1000)
                    continue
                }
                failed = 0
                val (note, prompt) = note(Tagged.parse(texts[Tagged.FILE_KEY]), texts["prompt"])
                found[item.promptId] = note
                if (!prompt.isNullOrEmpty() && GalleryIndex.prompts.value[item.promptId].isNullOrEmpty()) prompts[item.promptId] = prompt
                _unread.value -= 1
                if (found.size >= BATCH) save()
            }
        } finally {
            save()
            _unread.value = 0
        }
    }

    /** Works out [made] again whenever there's more to know, or the library changes. */
    private fun follow(context: Context) {
        if (watching) return
        watching = true
        CardLibrary.ensureLoaded(context)
        scope.launch {
            var library: MadeWith.Library? = null
            var from: Any? = null
            // What was told of each job with this library, and what from
            val told = HashMap<String, Pair<Pair<Note, String>, Tagged>>()
            combine(notes, GalleryIndex.prompts, CardLibrary.cards, PeopleStorage.changes) { all, prompts, cards, people ->
                Triple(all, prompts, cards to people)
            }.conflate().collect { (all, prompts, version) ->
                try {
                    val shelf = library?.takeIf { from == version } ?: read(context, version.first).also {
                        library = it
                        from = version
                        told.clear()
                    }
                    _made.value = all.mapNotNull { (id, note) ->
                        val source = note to if (note.made == null) prompts[id].orEmpty() else ""
                        val made = told[id]?.takeIf { it.first == source }?.second
                            ?: (note.made?.map(shelf::current) ?: Tagged(shelf.recognise(source.second, note.pictures))).also { told[id] = source to it }
                        if (made.all.isEmpty) null else id to made
                    }.toMap()
                } catch (e: Exception) {
                    DebugLogger.w(TAG, "Cards not worked out: ${e.javaClass.simpleName}")
                }
            }
        }
    }

    private suspend fun read(context: Context, cards: List<sh.hnet.comfychair.model.Card>): MadeWith.Library = withContext(Dispatchers.IO) {
        val storage = PeopleStorage(context)
        val people = storage.people()
        MadeWith.Library(
            people.map { person ->
                val photos = person.photos.mapNotNull { photo ->
                    val file = storage.photoFile(person, photo)
                    photoNames[file.path] ?: runCatching {
                        UuidUtils.contentUploadFilename(PICTURE_PREFIX, file.readBytes(), file.extension.lowercase().ifEmpty { "png" })
                    }.getOrNull()?.also { photoNames[file.path] = it }
                }
                MadeWith.Library.Known(person.id, person.name, person.sex, person.description, photos.toSet())
            },
            cards + people.flatMap { it.wardrobe.outfits + it.wardrobe.hair }
        )
    }
}

package sh.hnet.comfychair.storage

import android.content.Context
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flatMapMerge
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.takeWhile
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
    /** How often what was read is kept and shown, in ms: working out the Gallery anew takes a moment for a big one */
    private const val SAVE_EVERY = 4000L
    /** Files read at the same time, leaving some of the connections to the server to everything else */
    private const val AT_ONCE = 3
    /** Files in a row that couldn't be fetched before it's left for another time */
    private const val MAX_FAILED = 9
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

    /** The notes, a line a job. They end in "json" as the backup keeps those files in the backup itself. */
    private fun jobNotes(context: Context, serverId: String): JobNotes {
        val folder = File(context.filesDir, DIR).apply { mkdirs() }
        val name = serverId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return JobNotes(File(folder, "$name.cards.lines.json"), File(folder, "$name.cards.json"))
    }

    @Synchronized
    fun ensureLoaded(context: Context, serverId: String) {
        follow(context.applicationContext)
        if (loadedFor == serverId) return
        loadedFor = serverId
        notes.value = try {
            jobNotes(context, serverId).read { it as? JSONObject }.mapValues { (_, note) ->
                Note(
                    note.optJSONObject("made")?.let(Tagged::fromJson),
                    note.optJSONArray("pictures")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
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
            jobNotes(context, serverId).add(found.mapValues { (_, note) ->
                JSONObject().apply {
                    note.made?.let { put("made", it.toJson()) }
                    if (note.pictures.isNotEmpty()) put("pictures", JSONArray(note.pictures))
                }
            })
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
     * Looks into the files of [items] whose job the app knows nothing of, a small part of each, a few at a time. To
     * be called while the Gallery is open only, so a server asleep isn't woken; it goes on where it stopped.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun readFiles(context: Context, serverId: String, client: ComfyUIClient, items: List<GalleryItem>) = withContext(Dispatchers.IO) {
        ensureLoaded(context, serverId)
        val known = notes.value
        val left = items.filter { it.type == "output" && it.promptId !in known }.distinctBy { it.promptId }
        _unread.value = left.size
        val found = LinkedHashMap<String, Note>()
        val prompts = LinkedHashMap<String, String>()
        var toRead = left.size
        var savedAt = System.nanoTime()
        fun save() {
            // The prompts first: who's in it is told from them
            GalleryIndex.addPrompts(context, serverId, prompts.toMap())
            add(context, serverId, found.toMap())
            found.clear()
            prompts.clear()
            _unread.value = toRead
            savedAt = System.nanoTime()
        }
        try {
            var failed = 0
            left.asFlow().flatMapMerge(AT_ONCE) { item ->
                flow {
                    val texts = FileNotes.read(item.filename) { from, length -> client.fetchPart(item.filename, item.subfolder, item.type, from, length) }
                    if (texts == null) delay(1000)
                    emit(item.promptId to texts?.let { note(Tagged.parse(it[Tagged.FILE_KEY]), it["prompt"]) })
                }
            }.takeWhile { (_, read) ->
                failed = if (read == null) failed + 1 else 0
                // The server is gone: another time
                failed < MAX_FAILED
            }.collect { (id, read) ->
                val (note, prompt) = read ?: return@collect
                found[id] = note
                if (!prompt.isNullOrEmpty() && GalleryIndex.prompts.value[id].isNullOrEmpty()) prompts[id] = prompt
                toRead--
                if (System.nanoTime() - savedAt >= SAVE_EVERY * 1_000_000) save()
            }
        } finally {
            save()
            _unread.value = 0
        }
    }

    /** The cards the video [file], kept on the phone, was made with, as far as it says and the library knows them. */
    suspend fun ofFile(context: Context, file: File): MadeWith = withContext(Dispatchers.IO) {
        try {
            CardLibrary.ensureLoaded(context)
            val texts = java.io.RandomAccessFile(file, "r").use { input ->
                FileNotes.read(file.name) { from, length ->
                    val part = ByteArray(minOf(length.toLong(), (input.length() - from).coerceAtLeast(0)).toInt())
                    input.seek(from)
                    input.readFully(part)
                    part
                }
            }.orEmpty()
            val (note, prompt) = note(Tagged.parse(texts[Tagged.FILE_KEY]), texts["prompt"])
            val library = read(context.applicationContext, CardLibrary.cards.value)
            note.made?.map(library::current)?.all ?: library.recognise(prompt.orEmpty(), note.pictures)
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Clip not read: ${e.javaClass.simpleName}")
            MadeWith()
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

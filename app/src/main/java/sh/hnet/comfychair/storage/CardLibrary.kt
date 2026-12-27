package sh.hnet.comfychair.storage

import android.content.Context
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import sh.hnet.comfychair.model.Card
import sh.hnet.comfychair.model.NameOrder
import sh.hnet.comfychair.model.PromptSections
import sh.hnet.comfychair.model.ScreenType
import sh.hnet.comfychair.util.DebugLogger

/**
 * The library's cards: things to put in a prompt by dragging them, set up once. It starts with ready-made ones and the
 * user's own saved H3 prompts that name a section; after that it's only what the user makes of it. (People are kept in
 * [PeopleStorage].) A JSON file in the app's own storage.
 */
object CardLibrary {
    const val DIR = "cards"
    private const val FILE = "cards.json"

    /** Which ready-made cards a library has been given, so those the user removes stay away */
    private const val READY = "ready"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val _cards = MutableStateFlow<List<Card>>(emptyList())

    /** As they're kept: the user's newest first. Only touched in [scope], one at a time. */
    private var kept = emptyList<Card>()

    /** The cards, in the order they're shown: by name. */
    val cards: StateFlow<List<Card>> = _cards.asStateFlow()

    private var appContext: Context? = null

    /** Reads the cards once per start of the app. */
    @Synchronized
    fun ensureLoaded(context: Context) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        scope.launch {
            val file = file(app)
            var old = false
            val saved = if (!file.exists()) null else try {
                val json = JSONObject(file.readText())
                val given = json.optInt(READY)
                old = given < Card.READY
                Card.listFromJson(json.getJSONArray("cards")).let { if (old) Card.withLater(it, given) else it }
            } catch (e: Exception) {
                DebugLogger.w("CardLibrary", "Cards not read: ${e.javaClass.simpleName}")
                // Kept aside rather than written over
                file.renameTo(File(file.parentFile, "$FILE.unreadable"))
                null
            }
            val cards = saved ?: firstCards(app)
            show(cards)
            if (saved == null || old) write(app, cards)
        }
    }

    /** The ready-made cards after the user's own saved H3 prompts of one section. */
    private fun firstCards(context: Context): List<Card> {
        val examples = PromptSections.EXAMPLES.mapTo(HashSet()) { it.third }
        val own = PromptPresetStorage(context).getPresetsForScreen(ScreenType.REFERENCE_TO_VIDEO).mapNotNull { preset ->
            val section = PromptSections.sectionOfTags(preset.tags) ?: return@mapNotNull null
            if (preset.prompt.isBlank() || preset.prompt in examples || PromptSections.isSectioned(preset.prompt)) return@mapNotNull null
            Card.fromSavedPrompt(newId(), section, preset.name, preset.prompt)
        }
        return own + Card.READY_MADE
    }

    fun newId(): String = UUID.randomUUID().toString()

    /** The small picture a card's words were taken from; null for a card written by hand. */
    fun pictureFile(context: Context, card: Card): File? = card.picture?.let { File(pictures(context), it) }

    /** The folder of the cards' small pictures. Boards and saved sets hold copies of cards, so a picture outlives its card. */
    fun pictures(context: Context): File = File(File(context.filesDir, DIR), "pictures").apply { mkdirs() }

    /** [card] saved: in the place of the one with its id, or first. */
    fun save(card: Card) = change { cards -> if (cards.any { it.id == card.id }) cards.map { if (it.id == card.id) card else it } else listOf(card) + cards }

    fun remove(id: String) = change { cards -> cards.filterNot { it.id == id } }

    private fun change(edit: (List<Card>) -> List<Card>) {
        val app = appContext ?: return
        scope.launch {
            show(edit(kept))
            write(app, kept)
        }
    }

    private fun show(cards: List<Card>) {
        kept = cards
        _cards.value = cards.sortedWith(compareBy(NameOrder()) { it.name })
    }

    private fun file(context: Context) = File(File(context.filesDir, DIR).apply { mkdirs() }, FILE)

    private fun write(context: Context, cards: List<Card>) {
        try {
            val file = file(context)
            val temp = File(file.parentFile, "$FILE.tmp")
            temp.writeText(JSONObject().put(READY, Card.READY).put("cards", Card.listToJson(cards)).toString())
            temp.renameTo(file)
        } catch (e: Exception) {
            DebugLogger.w("CardLibrary", "Cards not saved: ${e.javaClass.simpleName}")
        }
    }
}

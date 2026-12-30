package sh.hnet.comfychair.util

import android.content.Context
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import sh.hnet.comfychair.model.LoraSelection
import sh.hnet.comfychair.R
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.Adventure
import sh.hnet.comfychair.model.AdventureWriter
import sh.hnet.comfychair.model.Card
import sh.hnet.comfychair.model.Character
import sh.hnet.comfychair.model.Page
import sh.hnet.comfychair.model.PageRewrite
import sh.hnet.comfychair.model.Periods
import sh.hnet.comfychair.model.Sex
import sh.hnet.comfychair.model.Story
import sh.hnet.comfychair.model.StoryPlan
import sh.hnet.comfychair.model.StoryText
import sh.hnet.comfychair.model.StoryWriter
import sh.hnet.comfychair.model.Storyboard
import sh.hnet.comfychair.storage.AdventureStorage
import sh.hnet.comfychair.storage.PeopleStorage
import sh.hnet.comfychair.ui.components.cards.card

/**
 * The adventures: each page is written by the server's language model once it has been chosen, laid out as a storyboard
 * of its own and filmed, one step after another. That goes on with the screen off until the clips are asked for; what
 * was done of a page is kept, so it can be gone on with later.
 */
object AdventureMaker {
    /** What the jobs in [TextWriter] are called: this, the page, and what's asked */
    private const val KEY = "ADVENTURE/"
    private const val REFRESH_MS = 1500L
    /** Without a word from the server for so long, it's given up */
    private const val PATIENCE_MS = 3 * 60_000L

    /** What's being done for a page before it's filmed. */
    enum class Step { WRITING, CHOICES, CASTING, SCENES, REWRITING }

    /**
     * What has been rewritten of a page that waits to be read.
     *
     * @param before Its text before each time, the last one last
     * @param part Where the newest words are
     */
    data class Rewrites(val before: List<String> = emptyList(), val part: IntRange? = null)

    private val _rewrites = MutableStateFlow<Map<String, Rewrites>>(emptyMap())
    /** What was rewritten, by the page, for as long as the app is open */
    val rewrites: StateFlow<Map<String, Rewrites>> = _rewrites.asStateFlow()

    private val _adventures = MutableStateFlow<List<Adventure>>(emptyList())
    val adventures: StateFlow<List<Adventure>> = _adventures.asStateFlow()
    private val _openId = MutableStateFlow("")
    /** The adventure that's shown; empty for none */
    val openId: StateFlow<String> = _openId.asStateFlow()
    private val _steps = MutableStateFlow<Map<String, Step>>(emptyMap())
    /** What's being done, by the page */
    val steps: StateFlow<Map<String, Step>> = _steps.asStateFlow()
    private val _errors = MutableStateFlow<Map<String, String>>(emptyMap())
    /** Why a page wasn't written or laid out, by the page */
    val errors: StateFlow<Map<String, String>> = _errors.asStateFlow()

    private lateinit var app: Context
    private lateinit var storage: AdventureStorage
    private val writing = Any()

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (::storage.isInitialized) return
        app = context.applicationContext
        FilmMaker.ensureLoaded(app)
        SceneWriter.ensureLoaded(app)
        val store = AdventureStorage(app)
        val saved = store.load()
        _adventures.value = saved.adventures
        _openId.value = saved.openId?.takeIf { id -> saved.adventures.any { it.id == id } }.orEmpty()
        storage = store
    }

    fun adventure(id: String): Adventure? = _adventures.value.firstOrNull { it.id == id }

    private fun save(edit: (List<Adventure>) -> List<Adventure>) = synchronized(writing) {
        _adventures.value = edit(_adventures.value)
        storage.save(_adventures.value, _openId.value)
    }

    /** What the pages still to be filmed are made with. */
    fun setLoras(id: String, loras: List<LoraSelection>) = change(id) { it.copy(story = it.story.copy(loras = loras)) }

    private fun change(id: String, edit: (Adventure) -> Adventure) = save { list -> list.map { if (it.id == id) edit(it) else it } }

    /** Shows the adventure [id]; false when there's none. Empty: the stories are shown again. */
    fun show(id: String): Boolean = synchronized(writing) {
        if (id.isNotEmpty() && adventure(id) == null) return false
        _openId.value = id
        storage.save(_adventures.value, id)
        true
    }

    /** Begins an adventure about [idea] with [players] in it, the hero first; [film] makes the clips of a storyboard. */
    fun begin(idea: String, players: List<Pair<String, Sex>>, length: Int, clips: Int, loras: List<LoraSelection> = emptyList(), readFirst: Boolean = true, film: (String) -> Unit) {
        val id = FilmMaker.newId()
        val period = StoryWriter.time(idea)?.let { (name, words) -> Card(FilmMaker.newId(), Periods.SECTION, name, words) }
        val first = Page(FilmMaker.newId())
        save { it + Adventure(id, idea.trim(), players, length, clips, Story(id, period = period, loras = loras), pages = listOf(first), openId = first.id, readFirst = readFirst) }
        show(id)
        goOn(id, first.id, film)
    }

    fun rename(id: String, title: String) = change(id) { it.copy(story = it.story.copy(title = title.trim())) }

    /** Takes the adventure [id] away, with its clips. */
    fun remove(id: String) {
        val adventure = adventure(id) ?: return
        adventure.pages.forEach { forget(it) }
        storage.forget(id)
        if (_openId.value == id) show("")
        save { list -> list.filterNot { it.id == id } }
    }

    private fun forget(page: Page) {
        stop(page.id)
        _rewrites.update { it - page.id }
        page.boardId?.let(FilmMaker::remove)
    }

    /** Shows the page [pageId] of the adventure [id]. */
    fun turnTo(id: String, pageId: String) = change(id) { it.turnTo(pageId) }

    /** The page [pageId] has been watched or read. */
    fun seen(id: String, pageId: String) {
        if (adventure(id)?.page(pageId)?.seen == false) change(id) { a -> a.with(pageId) { it.copy(seen = true) } }
    }

    /** The reader chooses [text] on the page [pageId]: on to the page that leads to, written and filmed if it's new. */
    fun choose(id: String, pageId: String, text: String, film: (String) -> Unit) {
        change(id) { it.choose(pageId, text.trim(), FilmMaker.newId()) }
        val page = adventure(id)?.open ?: return
        if (page.boardId == null) goOn(id, page.id, film)
    }

    /** Whether every page of the adventure [id] waits to be read before it's filmed. */
    fun readFirst(id: String, on: Boolean) = change(id) { it.copy(readFirst = on) }

    /** Keeps what has been made of the page [pageId] while it waits. */
    fun draft(id: String, pageId: String, text: String) {
        val page = adventure(id)?.page(pageId)?.takeIf { it.held } ?: return
        val draft = text.takeIf { it != page.text }
        if (draft != page.draft) change(id) { a -> a.with(pageId) { it.copy(draft = draft) } }
    }

    /** Has [part] of what the waiting page [pageId] tells now written in other words, as [wish] says. */
    fun rewrite(id: String, pageId: String, part: IntRange, wish: String) {
        val adventure = adventure(id) ?: return
        val page = adventure.page(pageId)?.takeIf { it.held } ?: return
        if (pageId in _steps.value) return
        val text = page.draft ?: page.text
        if (part.isEmpty() || part.last >= text.length) return
        // Nothing from before the app was closed
        stop(pageId)
        _errors.update { it - pageId }
        _steps.update { it + (pageId to Step.REWRITING) }
        SceneWriter.scope.launch {
            SceneWriter.awake {
                try {
                    val connected = suspendCancellableCoroutine { c -> ConnectionManager.ensureConnection(app) { if (c.isActive) c.resume(it) } }
                    val new = if (!connected) null else ask(pageId, Step.REWRITING, PageRewrite.question(adventure, page, text, part, wish), PageRewrite.LENGTH, app.getString(R.string.tale_change_failed)) { PageRewrite.read(text, part, it) }
                    // It may have been changed by hand meanwhile
                    if (new != null && adventure(id)?.page(pageId)?.let { it.held && (it.draft ?: it.text) == text } == true) {
                        draft(id, pageId, text.replaceRange(part, new))
                        _rewrites.update { it + (pageId to Rewrites(it[pageId]?.before.orEmpty() + text, part.first until part.first + new.length)) }
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    DebugLogger.w("AdventureMaker", "Part not rewritten: ${e.javaClass.simpleName}")
                    failed(pageId)
                } finally {
                    _steps.update { it - pageId }
                }
            }
        }
    }

    /** Takes the last [rewrite] of the page [pageId] back. */
    fun undoRewrite(id: String, pageId: String) {
        val before = _rewrites.value[pageId]?.before?.ifEmpty { null } ?: return
        draft(id, pageId, before.last())
        _rewrites.update { it + (pageId to Rewrites(before.dropLast(1))) }
    }

    /** The page [pageId] has been read: it's filmed with the words [text], and the story [ends] with it or goes on. */
    fun approve(id: String, pageId: String, text: String, ends: Boolean, film: (String) -> Unit) {
        change(id) { it.approve(pageId, text, ends) }
        _rewrites.update { it - pageId }
        goOn(id, pageId, film)
    }

    /** Has the page [pageId] written anew from the reader's own idea, now [text]. */
    fun rethink(id: String, pageId: String, text: String, film: (String) -> Unit) {
        change(id) { it.rethink(pageId, text.trim()) }
        writeAgain(id, pageId, film)
    }

    /** Has the page [pageId] written anew; what came after it goes. */
    fun writeAgain(id: String, pageId: String, film: (String) -> Unit) {
        val adventure = adventure(id) ?: return
        val gone = listOfNotNull(adventure.page(pageId)) + adventure.after(pageId)
        gone.forEach { forget(it) }
        storage.forget(id, gone.map { it.id })
        change(id) { a ->
            // The first page says who's in it
            val story = if (a.page(pageId)?.parent == null) Story(id, period = a.story.period.takeIf { StoryWriter.time(a.idea) != null }, loras = a.story.loras) else a.story
            a.unwrite(pageId).copy(story = story, isCast = a.isCast && a.page(pageId)?.parent != null)
        }
        goOn(id, pageId, film)
    }

    fun stop(pageId: String) {
        _steps.update { it - pageId }
        TextWriter.jobs.value.filter { it.key.startsWith("$KEY$pageId/") }.forEach { TextWriter.cancel(it.id) }
    }

    /** Whether something was asked for the page [pageId] before the app was closed. */
    fun isAsked(pageId: String): Boolean = TextWriter.jobs.value.any { it.key.startsWith("$KEY$pageId/") && it.error == null }

    /** Does what's still missing of the page [pageId], and then has it filmed. */
    fun goOn(id: String, pageId: String, film: (String) -> Unit) {
        if (pageId in _steps.value) return
        _errors.update { it - pageId }
        _steps.update { it + (pageId to Step.WRITING) }
        SceneWriter.scope.launch {
            SceneWriter.awake {
                val board = try {
                    make(id, pageId)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    DebugLogger.w("AdventureMaker", "Page not made: ${e.javaClass.simpleName}")
                    failed(pageId)
                    null
                } finally {
                    _steps.update { it - pageId }
                }
                if (board != null) film(board)
            }
        }
    }

    private fun failed(pageId: String, message: String? = null) = _errors.update { it + (pageId to (message ?: app.getString(R.string.quest_failed))) }

    /** The storyboard of the page [pageId], written and laid out as far as that hasn't been done; null when it was stopped or failed. */
    private suspend fun make(id: String, pageId: String): String? {
        val connected = suspendCancellableCoroutine { c -> ConnectionManager.ensureConnection(app) { if (c.isActive) c.resume(it) } }
        // It has been said why not
        if (!connected) return null
        fun now(): Pair<Adventure, Page>? = adventure(id)?.let { a -> a.page(pageId)?.let { a to it } }

        val (adventure, page) = now() ?: return null
        // Not before it has been read
        if (page.held) return null
        if (!page.written || page.undecided) {
            val written = ask(pageId, if (page.written) Step.CHOICES else Step.WRITING, AdventureWriter.question(adventure, page), AdventureWriter.LENGTH) { AdventureWriter.read(adventure, page, it) } ?: return null
            change(id) { a ->
                a.with(pageId) { it.copy(text = written.text, choices = written.choices, ending = written.ending, held = !page.written && a.readFirst) }
                    .let { if (it.title.isBlank() && written.title.isNotEmpty()) it.copy(story = it.story.copy(title = written.title)) else it }
            }
        }
        if (now()?.second?.held != false) return null
        val people = withContext(Dispatchers.IO) { PeopleStorage(app).people() }.filter { it.name.isNotBlank() }.map { it.card(it.id) }
        val first = now() ?: return null
        if (!first.first.isCast) {
            val text = first.first.pages.first().text
            val found = ask(pageId, Step.CASTING, StoryPlan.castQuestion(text, 0, 1), StoryPlan.CAST_LENGTH) { answer -> StoryPlan.readCast(answer, FilmMaker::newId).takeUnless { it.isEmpty } } ?: return null
            // Those who were picked play themselves
            val picked = first.first.players.map { it.first }
            val library = people.filter { it.name in picked }
            change(id) { a ->
                val story = StoryPlan.withCast(a.story.copy(text = text), listOf(found), library)
                // Somebody may only turn up on a later page
                val later = library.filter { one -> story.cast.none { it.personId == one.personId } }.map { Character(FilmMaker.newId(), it.name, it.sex, personId = it.personId) }
                a.copy(isCast = true, story = story.copy(cast = story.cast + later))
            }
        }
        val (whole, told) = now() ?: return null
        told.boardId?.let { board -> if (FilmMaker.boards.value.any { it.id == board }) return board }
        val story = AdventureWriter.story(whole, told)
        val before = whole.page(told.parent)?.let { StoryText.ending(it.text) }.orEmpty()
        val cards = people.associateBy { it.personId }
        val plan = ask(pageId, Step.SCENES, StoryPlan.scenesQuestion(story, told.text, before, whole.clips), StoryPlan.SCENES_LENGTH) { answer ->
            if (!StoryPlan.hasScenes(answer)) null else StoryPlan.readScenes(story, listOf(answer), listOf(told.text), { cards[it] }, FilmMaker::newId).takeIf { it.scenes.isNotEmpty() }
        } ?: return null
        val number = whole.path(pageId).size
        // Taken away meanwhile
        if (now() == null) return null
        val board = FilmMaker.add(app.getString(R.string.quest_board, whole.title.ifBlank { app.getString(R.string.quest_name) }, number), plan.scenes.map { it.copy(board = it.board.copy(loras = story.loras)) }, show = false, page = true)
        change(id) { a ->
            val cast = a.story.cast + plan.story.cast.filter { new -> a.story.cast.none { it.id == new.id } }
            a.copy(story = a.story.copy(cast = cast, places = plan.story.places)).with(pageId) { it.copy(boardId = board) }
        }
        return board
    }

    /** What [read] makes of the answer to [question], which is asked once more when that's nothing; null when it was stopped or failed. */
    private suspend fun <T : Any> ask(pageId: String, step: Step, question: String, length: Int, failure: String? = null, read: (String) -> T?): T? {
        if (pageId !in _steps.value) return null
        _steps.update { it + (pageId to step) }
        val key = "$KEY$pageId/${step.name}"
        fun job() = TextWriter.jobs.value.firstOrNull { it.key == key }
        repeat(2) {
            // One that was asked before the app was closed is waited for
            if (job()?.error != null || job() == null) TextWriter.start(app, key, question, emptyList(), "{}", length, StoryPlan.FOLDER, front = true)
            var heard = System.currentTimeMillis()
            while (true) {
                // Taken back, or there's no model, which has been said
                val job = job() ?: return null
                if (job.error != null) {
                    TextWriter.cancel(job.id)
                    failed(pageId, job.error)
                    return null
                }
                if (job.answer != null) break
                delay(REFRESH_MS)
                val now = System.currentTimeMillis()
                if (TextWriter.refresh() || !TextWriter.hasJobs()) heard = now
                else if (now - heard > PATIENCE_MS) {
                    TextWriter.cancel(job.id)
                    failed(pageId)
                    return null
                }
            }
            TextWriter.take(key)?.answer?.let(read)?.let { return it }
        }
        failed(pageId, failure)
        return null
    }

    // The films

    fun board(page: Page?): Storyboard? = page?.boardId?.let { id -> FilmMaker.boards.value.firstOrNull { it.id == id } }

    /** The film of the way to the page [pageId]. */
    fun film(id: String, pageId: String): File = storage.film(id, pageId)

    /** Whether the film of the way to the page [pageId] is there, and of the clips as they are now. */
    fun isJoined(adventure: Adventure, pageId: String): Boolean {
        val film = film(adventure.id, pageId)
        val newest = adventure.path(pageId).mapNotNull(::board).flatMap { it.takes }.maxOfOrNull(FilmMaker::clipTime) ?: 0L
        return film.exists() && film.length() > 0 && film.lastModified() >= newest
    }

    /** Joins the clips of all the pages that lead to [pageId] into one film. */
    fun join(adventure: Adventure, pageId: String, onDone: (Boolean) -> Unit) {
        val boards = adventure.path(pageId).mapNotNull(::board).filter { it.complete }
        FilmJoiner.start(app, adventure.id, boards.flatMap { it.takes }.map(FilmMaker::clip), film(adventure.id, pageId), onDone = onDone)
    }

    /** The adventures with a film that's put together, the newest first, for the list of films: the newest of each. */
    fun made(): List<StoryMaker.Made> = _adventures.value.asReversed().mapNotNull { adventure ->
        val page = adventure.pages.filter { isJoined(adventure, it.id) }.maxByOrNull { film(adventure.id, it.id).lastModified() } ?: return@mapNotNull null
        val takes = adventure.path(page.id).mapNotNull(::board).flatMap { it.takes }
        StoryMaker.Made(adventure.story, takes.size, takes.size, film(adventure.id, page.id), takes.firstOrNull()?.let(FilmMaker::clip))
    }
}

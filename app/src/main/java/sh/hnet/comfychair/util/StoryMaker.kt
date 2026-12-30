package sh.hnet.comfychair.util

import android.content.Context
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import sh.hnet.comfychair.model.LoraSelection
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Card
import sh.hnet.comfychair.model.Chapter
import sh.hnet.comfychair.model.Character
import sh.hnet.comfychair.model.FilmLength
import sh.hnet.comfychair.model.Finish
import sh.hnet.comfychair.model.NarratedScene
import sh.hnet.comfychair.model.Periods
import sh.hnet.comfychair.model.Scene
import sh.hnet.comfychair.model.SceneRewrite
import sh.hnet.comfychair.model.Story
import sh.hnet.comfychair.model.StoryPart
import sh.hnet.comfychair.model.StoryPlan
import sh.hnet.comfychair.model.StoryText
import sh.hnet.comfychair.model.StoryWriter
import sh.hnet.comfychair.model.Storyboard
import sh.hnet.comfychair.model.dress
import sh.hnet.comfychair.model.recast
import sh.hnet.comfychair.storage.FinishStorage
import sh.hnet.comfychair.storage.PeopleStorage
import sh.hnet.comfychair.storage.StoryStorage
import sh.hnet.comfychair.ui.components.cards.card

/**
 * The stories to be acted out: read by the server's language model a piece at a time to find who's in them, then laid
 * out as a storyboard for each chapter. All it's asked waits in the server's queue at once, so the app can be closed
 * meanwhile; what's still missing can be asked again.
 */
object StoryMaker {
    /** What the jobs in [TextWriter] are called: this, the story, "read" or the chapter, and the piece */
    const val KEY = "STORY/"
    private const val READ = "read"
    /** For having it written */
    const val WRITE = "write"
    /** What the jobs are called that write one scene again: this, the story and the scene */
    const val SCENE = "SCENE/"
    /** For having it changed, in place of a piece */
    private const val CHANGE = 1

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _stories = MutableStateFlow<List<Story>>(emptyList())
    val stories: StateFlow<List<Story>> = _stories.asStateFlow()
    private val _openId = MutableStateFlow("")
    val openId: StateFlow<String> = _openId.asStateFlow()

    /** The stories whose questions are just being sent */
    private val _asking = MutableStateFlow<Set<String>>(emptySet())
    val asking: StateFlow<Set<String>> = _asking.asStateFlow()

    private lateinit var app: Context
    private lateinit var storage: StoryStorage
    private val writing = Any()

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (::storage.isInitialized) return
        app = context.applicationContext
        FilmMaker.ensureLoaded(app)
        TextWriter.ensureLoaded(app)
        val store = StoryStorage(app)
        val saved = store.load()
        _stories.value = saved.stories.ifEmpty { listOf(Story(FilmMaker.newId())) }
        _openId.value = saved.stories.firstOrNull { it.id == saved.openId }?.id ?: _stories.value.first().id
        storage = store
        scope.launch {
            TextWriter.jobs.collect { jobs ->
                jobs.filter { it.key.startsWith(KEY) && it.answer != null }.forEach { take(it.key) }
                jobs.filter { it.key.startsWith(SCENE) && it.answer != null }.forEach { takeScene(it.key) }
            }
        }
    }

    fun story(id: String): Story? = _stories.value.firstOrNull { it.id == id }

    fun film(story: Story): File = storage.film(story.id)

    private fun save(edit: (List<Story>) -> List<Story>) = synchronized(writing) {
        _stories.value = edit(_stories.value)
        storage.save(_stories.value, _openId.value)
    }

    fun change(id: String, edit: (Story) -> Story) = save { list -> list.map { if (it.id == id) edit(it) else it } }

    fun show(id: String) = synchronized(writing) {
        _openId.value = id
        storage.save(_stories.value, id)
    }

    /** An empty story, shown: one there already, or a new one. */
    fun add() {
        val empty = _stories.value.firstOrNull { it.text.isBlank() } ?: Story(FilmMaker.newId()).also { new -> save { it + new } }
        show(empty.id)
    }

    /** Takes the story [id] away; the storyboards made of it stay. */
    fun remove(id: String) {
        stop(id)
        storage.film(id).delete()
        FinishStorage(app).forget(listOf(id) + story(id)?.chapters.orEmpty().map { it.id })
        save { list -> list.filterNot { it.id == id }.ifEmpty { listOf(Story(FilmMaker.newId())) } }
        if (_openId.value == id) show(_stories.value.first().id)
    }

    /** Another text for the story [id], which then has to be read again; who's in it and who plays them is kept until then. */
    fun write(id: String, text: String) {
        if (story(id)?.text == text) return
        stop(id)
        // Emptied, it's another story that comes
        change(id) { if (text.isBlank()) Story(id, highlights = it.highlights, idea = it.idea) else it.copy(text = text, reading = emptyList()) }
    }

    /** [text] from elsewhere, called [title], as a story of its own, shown; in place of the story [id] if that's empty. */
    fun bring(id: String, title: String, text: String) {
        if (story(id)?.text?.isBlank() != true) add()
        change(_openId.value) { it.copy(title = title, text = text, reading = emptyList()) }
    }

    // Having it written

    /** Has a story of [minutes] of film written for the story [id], from [idea] and with [people] in it. */
    fun compose(id: String, idea: String, people: List<StoryWriter.Player>, minutes: Int) {
        // The time it was asked for is the time it plays in, whatever it's taken for when it's read
        val period = StoryWriter.time(idea)?.let { (name, words) -> Card(FilmMaker.newId(), Periods.SECTION, name, words) }
        change(id) { it.copy(idea = idea.trim(), seconds = minutes * 60, period = period, periodRead = "") }
        haveWritten(id, 0, StoryWriter.newQuestion(idea, people, minutes))
    }

    /** Has the story [id] written out again with [wish] done to it at [spot]. */
    fun rewrite(id: String, wish: String, spot: StoryWriter.Spot) {
        val story = story(id) ?: return
        haveWritten(id, CHANGE, StoryWriter.changeQuestion(story.title, story.text, wish, spot))
    }

    private fun haveWritten(id: String, piece: Int, question: String) {
        stop(id)
        TextWriter.start(app, key(id, WRITE) + piece, question, emptyList(), "{}", StoryWriter.LENGTH, StoryPlan.FOLDER)
    }

    /** The story [id] as it was before it was last written here. */
    fun putBack(id: String) = change(id) { if (it.before.isBlank()) it else it.copy(text = it.before, before = it.text, reading = emptyList()) }

    // Asking

    /** What's asked for the story [id], its chapter [chapterId] or its reading, by the start of its jobs' keys. */
    fun key(id: String, chapterId: String? = null): String = "$KEY$id/" + chapterId?.let { "$it/" }.orEmpty()

    /** Takes back what's still asked about the story [id]. */
    fun stop(id: String, chapterId: String? = null) =
        TextWriter.jobs.value.filter { it.key.startsWith(key(id, chapterId)) || it.key.startsWith("$SCENE$id/") }.forEach { TextWriter.cancel(it.id) }

    /** Has the story [id] read from the start. */
    fun read(id: String) {
        stop(id)
        change(id) { story ->
            val text = StoryText.clean(story.text)
            story.copy(
                text = text,
                reading = StoryText.reading(text).map { StoryPart(it) },
                chapters = StoryText.chapters(text).map { (title, body) -> Chapter(FilmMaker.newId(), title, body) }
            )
        }
        goOn(id)
    }

    /**
     * Has the story [id] laid out from the start: as one film of [seconds], or with 0 chapter by chapter for as long as it
     * needs, every moment of it or its [highlights], and maybe only the first. Scenes there were with clips made already
     * stay in the storyboard.
     */
    fun plan(id: String, seconds: Int, highlights: Boolean = false, firstOnly: Boolean = false) {
        val story = story(id) ?: return
        stop(id)
        keepFinish(story, story.chapters)
        boards(story).filter { board -> !board.making && board.scenes.all { it.takes.isEmpty() && it.tries.isEmpty() } }.forEach { FilmMaker.remove(it.id) }
        val chapters = if (seconds > 0) listOf("" to StoryText.whole(story.text)) else StoryText.chapters(story.text)
        change(id) { it.copy(seconds = seconds, highlights = highlights, chapters = chapters.map { (title, body) -> Chapter(FilmMaker.newId(), title, body) }) }
        val all = story(id)?.chapters.orEmpty().map { it.id }
        layOut(id, if (firstOnly) all.take(1) else all)
    }

    /** Has [chapterIds] of the story [id] laid out as scenes, anew if they were before. */
    fun layOut(id: String, chapterIds: List<String>) {
        val story = story(id) ?: return
        val old = story.chapters.filter { it.id in chapterIds }.mapNotNull { it.boardId }
        chapterIds.forEach { stop(id, it) }
        keepFinish(story, story.chapters.filter { it.id in chapterIds })
        change(id) { s ->
            s.copy(chapters = s.chapters.map { c ->
                if (c.id in chapterIds) c.copy(parts = if (s.seconds > 0) FilmLength.parts(c.text, FilmLength.clips(s.seconds)) else StoryText.parts(c.text, s.highlights).map { StoryPart(it) }, boardId = null) else c
            })
        }
        old.filter { board -> FilmMaker.boards.value.any { it.id == board } }.forEach(FilmMaker::remove)
        goOn(id)
    }

    /** Asks for all that's still missing of the story [id]. */
    fun goOn(id: String) {
        if (id in _asking.value) return
        _asking.update { it + id }
        scope.launch {
            try {
                // Once for them all, as it says itself what's wrong
                if (VideoWatcher.readyModel() == null) return@launch
                val story = story(id) ?: return@launch
                fun ask(key: String, question: String, length: Int) {
                    if (TextWriter.jobs.value.none { it.key == key && it.error == null }) TextWriter.start(app, key, question, emptyList(), "{}", length, StoryPlan.FOLDER)
                }
                story.reading.forEachIndexed { i, part ->
                    if (part.answer == null) ask(key(id, READ) + i, StoryPlan.castQuestion(part.text, i, story.reading.size), StoryPlan.CAST_LENGTH)
                }
                for (chapter in story.chapters) chapter.parts.forEachIndexed { i, part ->
                    val before = if (i > 0) StoryText.ending(chapter.parts[i - 1].text) else ""
                    val after = chapter.parts.getOrNull(i + 1)?.let { StoryText.beginning(it.text) }.orEmpty()
                    if (part.answer == null) ask(key(id, chapter.id) + i, StoryPlan.scenesQuestion(story, part.text, before, part.clips, after), StoryPlan.SCENES_LENGTH)
                }
            } finally {
                _asking.update { it - id }
            }
        }
    }

    // The answers

    private fun people(): List<Card> = PeopleStorage(app).people().filter { it.name.isNotBlank() }.map { it.card(it.id) }

    /** An answer that has come in goes to its piece of the story; the last one missing makes the whole. */
    private fun take(key: String) {
        val answer = TextWriter.take(key)?.answer ?: return
        val (id, what, piece) = key.removePrefix(KEY).split('/').takeIf { it.size == 3 } ?: return
        val i = piece.toIntOrNull() ?: return
        val story = story(id) ?: return
        fun List<StoryPart>.with(): List<StoryPart> = mapIndexed { n, part -> if (n == i) part.copy(answer = answer) else part }
        if (what == WRITE) {
            val written = (if (i == CHANGE) StoryWriter.change(story.title, story.text, answer) else StoryWriter.read(answer)) ?: return TextWriter.failed(app, key)
            change(id) { it.copy(title = written.title.ifEmpty { it.title }, text = written.text, before = it.text, reading = emptyList()) }
        } else if (what == READ) {
            if (StoryPlan.readCast(answer, FilmMaker::newId).isEmpty) return TextWriter.failed(app, key)
            change(id) { it.copy(reading = it.reading.with()) }
            if (story(id)?.isRead == true) change(id) { s ->
                StoryPlan.withCast(s, s.reading.map { StoryPlan.readCast(it.answer.orEmpty(), FilmMaker::newId) }, people())
            }
        } else {
            if (story.chapters.none { it.id == what }) return
            if (!StoryPlan.hasScenes(answer)) return TextWriter.failed(app, key)
            change(id) { s -> s.withChapter(what) { it.copy(parts = it.parts.with()) } }
            layOutWhole(id, what)
        }
    }

    /** Once all pieces of a chapter are there, they're its storyboard. */
    private fun layOutWhole(id: String, chapterId: String) {
        val story = story(id) ?: return
        val chapter = story.chapters.firstOrNull { it.id == chapterId } ?: return
        if (!chapter.begun || chapter.parts.any { it.answer == null }) return
        val people = people().associateBy { it.personId }
        val plan = StoryPlan.readScenes(story, chapter.parts.mapNotNull { it.answer }, chapter.parts.map { it.text }, { people[it] }, FilmMaker::newId)
        val boardId = FilmMaker.add(name(story, chapter), plan.scenes.ifEmpty { return }.map { it.copy(board = it.board.copy(loras = story.loras)) }, show = false)
        FinishStorage(app).copy(finishKey(story, chapter), boardId)
        // Only what was found besides is taken over: somebody may have been given a part meanwhile
        change(id) { now ->
            val cast = now.cast + plan.story.cast.filter { new -> now.cast.none { it.id == new.id } }
            now.copy(cast = cast, places = plan.story.places).withChapter(chapterId) { it.copy(parts = emptyList(), boardId = boardId) }
        }
        renew(id, boardId)
    }

    // One scene written again

    /** The scenes as they were before they were written again */
    private val _older = MutableStateFlow<Map<String, Scene>>(emptyMap())
    val older: StateFlow<Map<String, Scene>> = _older.asStateFlow()

    fun sceneKey(id: String, sceneId: String): String = "$SCENE$id/$sceneId"

    /** Has the scene [sceneId] of the story [id] written again with [wish] done to it; when empty, with something in it that's not in the others. */
    fun rewriteScene(id: String, sceneId: String, wish: String) = askScene(id, sceneId, wish, null)

    /** Has every scene of the storyboard [boardId] of the story [id] written again that shows what was seen before, one after another; not those [tried] already. */
    fun renew(id: String, boardId: String, tried: List<String> = emptyList()) {
        val board = FilmMaker.boards.value.firstOrNull { it.id == boardId } ?: return
        val next = SceneRewrite.repeats(board).keys.map { board.scenes[it] }.firstOrNull { it.id !in tried && it.making == null && it.take == null } ?: return
        askScene(id, next.id, "", tried + next.id)
    }

    private fun askScene(id: String, sceneId: String, wish: String, tried: List<String>?, second: Boolean = false) {
        val story = story(id) ?: return
        val board = FilmMaker.boards.value.firstOrNull { b -> b.scenes.any { it.id == sceneId } } ?: return
        val data = JSONObject().put("wish", wish).put("board", board.id).put("second", second)
        tried?.let { data.put("tried", JSONArray(it)) }
        val question = SceneRewrite.question(story, board, board.scenes.indexOfFirst { it.id == sceneId }, wish)
        TextWriter.start(app, sceneKey(id, sceneId), question, emptyList(), data.toString(), SceneRewrite.LENGTH, StoryPlan.FOLDER)
    }

    private fun takeScene(key: String) {
        val job = TextWriter.take(key) ?: return
        val (id, sceneId) = key.removePrefix(SCENE).split('/').takeIf { it.size == 2 } ?: return
        val data = JSONObject(job.data)
        val boardId = data.optString("board")
        val tried = data.optJSONArray("tried")?.let { a -> (0 until a.length()).map(a::optString) }
        val story = story(id) ?: return
        val board = FilmMaker.boards.value.firstOrNull { it.id == boardId } ?: return
        val old = board.scenes.firstOrNull { it.id == sceneId } ?: return
        val people = people().associateBy { it.personId }
        val new = SceneRewrite.read(story, old, job.answer.orEmpty(), data.optString("wish"), { people[it] }, FilmMaker::newId)
        // Another thing that's in the film already: once more, and then by itself it's left as it was
        val good = new != null && (data.optString("wish").isNotBlank() || old.board.own?.on == true || SceneRewrite.isBetter(board, new) || tried == null && board.scenes.indexOf(old) !in SceneRewrite.repeats(board))
        if (!good && !data.optBoolean("second") && old.making == null) return askScene(id, sceneId, data.optString("wish"), tried, second = true)
        // Not while its clip is being made, nor after that unless it was asked for
        if (new != null && old.making == null && (tried == null || good && old.take == null)) {
            _older.update { it + (sceneId to old) }
            FilmMaker.changeScene(sceneId) { it.copy(board = new.board, title = new.title, error = null) }
        } else if (new == null && tried == null) TextWriter.failed(app, key)
        if (tried != null) renew(id, boardId, tried)
    }

    /** The scene [sceneId] as it was before it was last written again. */
    fun putSceneBack(sceneId: String) {
        val old = _older.value[sceneId] ?: return
        _older.update { it - sceneId }
        FilmMaker.changeScene(sceneId) { it.copy(board = old.board, title = old.title) }
    }

    /** What a chapter's film is called. */
    private fun name(story: Story, chapter: Chapter): String {
        val title = story.title.ifBlank { app.getString(R.string.tab_story) }
        if (story.chapters.size == 1) return title
        return "$title: " + chapter.title.ifEmpty { app.getString(R.string.tale_chapter, story.chapters.indexOf(chapter) + 1) }
    }

    // Who plays whom

    /** Changes who's in the story [id], and the scenes laid out already with them. */
    fun cast(id: String, edit: (Story) -> Story) {
        val before = story(id) ?: return
        change(id, edit)
        val story = story(id) ?: return
        val changed = story.cast.filter { c -> before.character(c.id).let { it != null && it != c } }
        fun worn(of: Story, id: String) = of.character(id)?.let { of.dressed(it).clothes }
        val dressed = story.cast.filter { c -> before.character(c.id) != null && worn(before, c.id) != worn(story, c.id) }
        val sameTime = before.period?.text == story.period?.text && before.period?.name == story.period?.name
        if (changed.isEmpty() && dressed.isEmpty() && sameTime) return
        scope.launch {
            val people = people().associateBy { it.personId }
            boards(story).forEach { board ->
                FilmMaker.changeBoard(board.id) { b ->
                    val timed = if (sameTime) b else b.inTime(b.sameTime("", before.period), story.period)
                    dressed.fold(changed.fold(timed) { all, c -> all.recast(card(c, people)) }) { all, c -> all.dress(story.dressed(c), FilmMaker::newId) }
                }
            }
        }
    }

    /** The time the story [id] is set in, and with it the scenes laid out already. */
    fun setPeriod(id: String, period: Card?) = cast(id) { it.copy(period = period) }

    /** The LoRAs the story [id] is made with, and with it the scenes laid out already; not those given their own. */
    fun setLoras(id: String, loras: List<LoraSelection>) {
        val before = story(id)?.loras ?: return
        change(id) { it.copy(loras = loras) }
        story(id)?.let(::boards)?.forEach { board -> FilmMaker.changeBoard(board.id) { it.withLoras(it.sameLoras("", before), loras) } }
    }

    private fun card(character: Character, people: Map<String?, Card>): Card = character.card(character.personId?.let(people::get))

    // The films

    /** The storyboard of [chapter], unless it's been deleted. */
    fun board(chapter: Chapter): Storyboard? = chapter.boardId?.let { id -> FilmMaker.boards.value.firstOrNull { it.id == id } }

    fun boards(story: Story): List<Storyboard> = story.chapters.mapNotNull(::board)

    /** A film made of a story, or one being made, for the list of films. */
    class Made(val story: Story, val clips: Int, val of: Int, val film: File?, val cover: File?)

    /** The stories that have been laid out, the newest first, with their films as far as they are. */
    fun made(): List<Made> = _stories.value.asReversed().mapNotNull { story ->
        val boards = boards(story).ifEmpty { return@mapNotNull null }
        val takes = boards.flatMap { it.takes }
        val single = boards.singleOrNull()?.takeIf { story.chapters.size == 1 }
        val whole = boards.size == story.chapters.size && boards.all { it.complete }
        val film = if (single != null) FilmMaker.film(single).takeIf { single.joined == single.takes }
        else storage.film(story.id).takeIf { it.lastModified() >= (takes.maxOfOrNull(FilmMaker::clipTime) ?: 0L) }
        Made(story, takes.size, boards.sumOf { it.scenes.size }, film?.takeIf { whole && it.exists() }, takes.firstOrNull()?.let(FilmMaker::clip))
    }

    /** The scenes of each of [boards], with the words of the chapter it was laid out from; none for one that wasn't. */
    fun narrated(boards: List<Storyboard>): List<Pair<String, List<NarratedScene>>> {
        return boards.map { board -> _stories.value.firstNotNullOfOrNull { story -> story.chapters.firstOrNull { it.boardId == board.id } }?.text.orEmpty() to FilmMaker.narrated(board) }
    }

    /** Joins the clips of every chapter into the film of the whole story. */
    fun join(story: Story) {
        val boards = boards(story)
        if (boards.isEmpty() || !boards.all { it.complete }) return
        val finishing = FinishStorage(app)
        val finish = finishing.of(story.id)
        // A chapter starts anew
        val straightOn = mutableSetOf<Int>()
        boards.fold(0) { before, board ->
            straightOn += Finish.straightOn(board).map { it + before }
            before + board.scenes.size
        }
        val output = storage.film(story.id)
        FilmJoiner.start(app, story.id, boards.flatMap { it.takes }.map(FilmMaker::clip), output, touches = FilmFinisher(finish, finishing.music(finish), straightOn, boards.flatMap(FilmMaker::narrated))) {
            // Not the film that's wanted if its finishing touches were changed meanwhile
            if (finishing.of(story.id) != finish) output.delete()
        }
    }

    /** The finishing touches of the whole film of the story [id] are others now, so it has to be joined again. */
    fun finish(id: String, finish: Finish) {
        FinishStorage(app).save(id, finish)
        storage.film(id).delete()
    }

    /** Where the finishing touches of the film of [chapter] are kept while it has no storyboard */
    private fun finishKey(story: Story, chapter: Chapter): String = if (story.chapters.size == 1) story.id else chapter.id

    /** Keeps the finishing touches of the films of [chapters] for when they're laid out again. */
    private fun keepFinish(story: Story, chapters: List<Chapter>) = chapters.forEach { c -> c.boardId?.let { FinishStorage(app).copy(it, finishKey(story, c)) } }
}

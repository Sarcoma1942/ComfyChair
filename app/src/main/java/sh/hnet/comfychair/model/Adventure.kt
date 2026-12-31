package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject

/** What becomes of a choice, which the reader isn't told. */
enum class Fate {
    /** It works out, and the story goes on */
    WORKS,
    /** It goes wrong and costs something, but the story goes on */
    COSTS,
    /** The story ends there */
    ENDS;

    companion object {
        fun of(name: String?): Fate? = entries.firstOrNull { it.name == name }
    }
}

/** How a story ended: as well as it could, or badly. */
enum class Ending { GOOD, BAD }

/**
 * Something that can be done at the end of a page.
 *
 * @param text As the reader sees it
 * @param fate What becomes of it; null when that's still open, as for what the reader thought of
 * @param secret What will come of it, in a few words
 * @param own The reader thought of it
 * @param pageId The page it leads to, once it has been chosen
 */
data class Choice(val text: String, val fate: Fate? = null, val secret: String = "", val own: Boolean = false, val pageId: String? = null) {
    fun toJson(): JSONObject = JSONObject().put("text", text).put("secret", secret).put("own", own).apply {
        fate?.let { put("fate", it.name) }
        pageId?.let { put("pageId", it) }
    }

    companion object {
        fun fromJson(o: JSONObject) = Choice(o.optString("text"), Fate.of(o.optString("fate")), o.optString("secret"), o.optBoolean("own"), o.optString("pageId").ifEmpty { null })
    }
}

/**
 * A page of an adventure: a little of the story, filmed as a storyboard of its own, and what can be done at its end.
 *
 * @param parent The page before it; null for the first
 * @param text The story; empty until it's written
 * @param ending How the story ended here; null when it goes on
 * @param boardId Its storyboard, once laid out
 * @param held It waits to be read, and changed where that's wanted, before it's filmed
 * @param draft What has been made of its text while it waits; null when nothing was changed
 * @param seen Its film has been watched to the end, or its words read: the choices are shown
 */
data class Page(
    val id: String, val parent: String? = null, val text: String = "", val choices: List<Choice> = emptyList(),
    val ending: Ending? = null, val boardId: String? = null, val seen: Boolean = false,
    val held: Boolean = false, val draft: String? = null
) {
    val written: Boolean get() = text.isNotEmpty()
    /** Its text is there, but not how it goes on from it */
    val undecided: Boolean get() = written && choices.isEmpty() && ending == null

    fun toJson(): JSONObject = JSONObject().put("id", id).put("text", text).put("seen", seen).put("held", held).put("choices", JSONArray().apply { choices.forEach { put(it.toJson()) } }).apply {
        parent?.let { put("parent", it) }
        ending?.let { put("ending", it.name) }
        boardId?.let { put("boardId", it) }
        draft?.let { put("draft", it) }
    }

    companion object {
        fun fromJson(o: JSONObject): Page? = Page(
            id = o.optString("id").ifEmpty { return null },
            parent = o.optString("parent").ifEmpty { null },
            text = o.optString("text"),
            choices = o.optJSONArray("choices")?.let { a -> (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let(Choice::fromJson) } }.orEmpty(),
            ending = Ending.entries.firstOrNull { it.name == o.optString("ending") },
            boardId = o.optString("boardId").ifEmpty { null },
            seen = o.optBoolean("seen"), held = o.optBoolean("held"), draft = if (o.has("draft")) o.optString("draft") else null
        )
    }
}

/**
 * A story that goes the way its reader chooses, page by page, as in a choose your own adventure book. Every way that
 * was tried is kept.
 *
 * @param idea What it's to be about; empty to leave that to the model
 * @param players Who's in it, by the names of the library: the hero first
 * @param length About how many pages it takes to the end
 * @param clips How many clips a page is filmed in
 * @param story Who and what is in it as it's filmed: the cast, the places, the look and the time
 * @param isCast It's been found out who's in it
 * @param openId The page that's shown
 * @param readFirst Every page waits to be read before it's filmed
 * @param lastId The page that was gone on to last: turning back from it doesn't lose sight of it
 */
data class Adventure(
    val id: String, val idea: String = "", val players: List<Pair<String, Sex>> = emptyList(), val length: Int = LENGTHS[1], val clips: Int = 2,
    val story: Story = Story(id), val isCast: Boolean = false, val pages: List<Page> = emptyList(), val openId: String = "",
    val readFirst: Boolean = true, val lastId: String = ""
) {
    val title: String get() = story.title

    fun page(id: String?): Page? = pages.firstOrNull { it.id == id }

    val open: Page? get() = page(openId) ?: pages.firstOrNull()

    fun with(pageId: String, change: (Page) -> Page): Adventure = copy(pages = pages.map { if (it.id == pageId) change(it) else it })

    /** The pages that lead to the page [id], from the first, and itself. */
    fun path(id: String?): List<Page> = generateSequence(page(id)) { page(it.parent) }.toList().asReversed()

    /** The pages of the way that's shown: those that lead to the open one, and those it has been gone on to from there. */
    val way: List<Page>
        get() {
            val taken = path(lastId).map { it.id }
            val before = path(open?.id)
            // Another way was tried: the one taken last
            val after = generateSequence(open) { now -> pages.filter { it.parent == now.id }.let { next -> next.firstOrNull { it.id in taken } ?: next.lastOrNull() } }.drop(1)
            return before + after
        }

    /** With the page [id] shown. */
    fun turnTo(id: String): Adventure = copy(openId = id, lastId = if (path(lastId).any { it.id == id }) lastId else id)

    /** What was chosen to get to [page]. */
    fun chosen(page: Page): Choice? = page(page.parent)?.choices?.firstOrNull { it.pageId == page.id }

    /**
     * The choice [text] taken on the page [pageId]: the page it leads to is shown, the one there is from before or a new
     * one, called [newId]. One that isn't among those there are is the reader's own.
     */
    fun choose(pageId: String, text: String, newId: String): Adventure {
        val page = page(pageId) ?: return this
        val known = page.choices.firstOrNull { it.text == text }
        if (known?.pageId != null && page(known.pageId) != null) return turnTo(known.pageId)
        val chosen = (known ?: Choice(text, own = true)).copy(pageId = newId)
        val choices = if (known == null) page.choices + chosen else page.choices.map { if (it == known) chosen else it }
        return with(pageId) { it.copy(choices = choices, seen = true) }.let { it.copy(pages = it.pages + Page(newId, pageId), openId = newId, lastId = newId) }
    }

    /** The reader's own choice that led to the page [id], in other words. */
    fun rethink(id: String, text: String): Adventure = page(id)?.parent?.let { parent ->
        with(parent) { before -> before.copy(choices = before.choices.map { if (it.pageId == id && it.own) it.copy(text = text) else it }) }
    } ?: this

    /**
     * The page [id] to be filmed with the words [text], as the last one if it [ends] there. Where it goes on from other
     * words than those that were written, how it does is to be thought of anew.
     */
    fun approve(id: String, text: String, ends: Boolean): Adventure = with(id) { page ->
        val told = text.trim().ifEmpty { page.text }
        page.copy(
            text = told, held = false, draft = null, ending = if (ends) page.ending ?: Ending.GOOD else null,
            choices = if (ends || told != page.text) emptyList() else page.choices
        )
    }

    /** All the pages that come after the page [id], whichever way. */
    fun after(id: String): List<Page> = pages.filter { it.parent == id }.flatMap { listOf(it) + after(it.id) }

    /** With the page [id] still to be written, and nothing after it. */
    fun unwrite(id: String): Adventure {
        val gone = after(id).map { it.id }.toSet()
        return copy(pages = pages.filter { it.id !in gone }.map { if (it.id == id) Page(it.id, it.parent) else it }, openId = if (openId in gone) id else openId)
    }

    fun toJson(): JSONObject = JSONObject().put("id", id).put("idea", idea).put("length", length).put("clips", clips).put("story", story.toJson()).put("isCast", isCast).put("openId", openId).put("readFirst", readFirst).put("lastId", lastId)
        .put("players", JSONArray().apply { players.forEach { (name, sex) -> put(JSONObject().put("name", name).put("sex", sex.name)) } })
        .put("pages", JSONArray().apply { pages.forEach { put(it.toJson()) } })

    companion object {
        /** The lengths to choose from, in pages */
        val LENGTHS = listOf(5, 8, 12)
        /** The clips a page can have */
        val CLIPS = listOf(1, 2, 3)

        fun fromJson(o: JSONObject): Adventure? {
            val id = o.optString("id").ifEmpty { return null }
            fun list(key: String) = o.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
            return Adventure(
                id = id, idea = o.optString("idea"), players = list("players").map { it.optString("name") to Sex.of(it.optString("sex")) },
                length = o.optInt("length", LENGTHS[1]), clips = o.optInt("clips", 2), story = o.optJSONObject("story")?.let(Story::fromJson) ?: Story(id),
                isCast = o.optBoolean("isCast"), pages = list("pages").mapNotNull(Page::fromJson), openId = o.optString("openId"),
                readFirst = o.optBoolean("readFirst", true), lastId = o.optString("lastId")
            )
        }
    }
}

/** Has the server's language model write an adventure page by page, and reads what it wrote. */
object AdventureWriter {
    /** Room for a page and its choices */
    const val LENGTH = 1500
    /** Fewer words than this isn't a page */
    private const val LEAST = 20
    /** Nobody's story ends before this many pages have been read */
    private const val SAFE_PAGES = 2
    /** Longer than this isn't something to do but more of the story */
    private const val LONGEST_CHOICE = 140

    /** A page as it was written. */
    class Written(val title: String, val text: String, val choices: List<Choice>, val ending: Ending?)

    /** The words that make [clips] clips. */
    private fun words(clips: Int): Int = 20 + 25 * clips

    /** Whether [page] of [adventure] is where the story ends, whatever is written: it's the last, or the choice was fatal. */
    fun ending(adventure: Adventure, page: Page): Ending? {
        // What's there has been read, and it was said whether that's the end
        if (page.written) return page.ending
        val fate = adventure.chosen(page)?.fate
        return when {
            fate == Fate.ENDS -> Ending.BAD
            adventure.path(page.id).size >= adventure.length -> Ending.GOOD
            else -> null
        }
    }

    /** Asks for [page] of [adventure], whose pages before it are written; only for its choices when its text is there. */
    fun question(adventure: Adventure, page: Page): String = buildString {
        val path = adventure.path(page.id)
        val before = path.dropLast(1)
        val number = path.size
        val first = before.isEmpty()
        val chosen = adventure.chosen(page)
        val ending = ending(adventure, page)
        val told = page.text.takeIf { page.written }
        val people = adventure.players
        val hero = people.firstOrNull()?.first
        val who = hero ?: "the hero"
        append("You write a choose your own adventure book for grown-ups, one page at a time. Every page is filmed. At the end of a page the reader chooses what $who does next, and one wrong choice can end the story.\n\n")
        append("WHAT IT'S ABOUT\n${adventure.idea.trim().ifEmpty { "Make up something thrilling that hasn't been told a hundred times." }}\n\n")
        if (people.isNotEmpty()) {
            append("THESE PEOPLE ARE IN IT, by these names\n")
            people.forEachIndexed { i, (name, sex) -> append("- $name, a ${sex.noun}${if (i == 0) ", the hero: the choices are about what $name does" else ""}\n") }
            append("Everybody knows their faces, so say nothing about those or their hair.\n\n")
        } else if (first) append("Give the hero a name, and say in the first sentence who they are.\n\n")
        StoryWriter.time(adventure.idea)?.let { append("THE TIME IT PLAYS IN\n${it.second}\n\n") }
        if (!first) {
            append("THE STORY SO FAR\n")
            before.forEachIndexed { i, p ->
                append("Page ${i + 1}: ${p.text.replace(Regex("\\s*\\n\\s*"), " ")}\n")
                path.getOrNull(i + 1)?.let(adventure::chosen)?.takeIf { i < before.lastIndex }?.let { append("The reader chose: ${it.text}\n") }
            }
            append("\nNOW THE READER CHOSE: ${chosen?.text.orEmpty()}\n\n")
        }
        if (told != null) {
            append("THIS PAGE, WHICH IS WRITTEN ALREADY\n${told.replace(Regex("\\s*\\n\\s*"), " ")}\n\n")
            append("RULES\n- The page stays as it is, so don't write it again. Think only of what $who could do next, right where it stops.")
            append(choiceRules(who, number))
            append("\nWrite the choices in the language that the page is written in. Answer only in this form, nothing else:\n")
            append(choiceForm(number))
            return@buildString
        }
        append("WHAT THIS PAGE TELLS\n")
        val secret = chosen?.secret?.trim()?.trimEnd('.')?.takeIf { it.isNotEmpty() }?.let { " This is what comes of it: $it." }.orEmpty()
        append(
            when {
                first -> "This is page 1 of about ${adventure.length}. Say where it is and what $who wants, and have trouble start at once."
                chosen?.fate == Fate.ENDS -> "It was the wrong choice, and the story ends here, badly.$secret Show $who doing what was chosen and what it leads to, step by step, up to a last picture that nobody forgets. No rescue, no dream, no second chance."
                ending != null -> "This is the last page. Show what comes of the choice${if (chosen?.fate == Fate.COSTS) ", which has its price" else ""}.$secret Then bring the whole story to a real, satisfying end that answers what it began with, with one last surprise."
                chosen?.fate == Fate.COSTS -> "It was a bad choice.$secret $who gets away with their life, but is hurt or loses something or somebody that matters. Then things go on, worse than before."
                chosen?.fate == null -> "The reader thought of this themselves. Take it at its word and show honestly what comes of it: a clever idea works, a stupid one is paid for. Then something new goes wrong. Only if $who can't possibly come out of it, tell how it ends and write the line ENDING | BAD in place of the choices."
                else -> "The choice works.$secret Then something new and worse happens."
            }
        )
        if (!first && ending == null) append(" This is page $number of about ${adventure.length}${if (number == adventure.length - 1) ", and the next one is the last: come to the moment that decides everything" else ""}.")
        append("\n\nRULES\n")
        append("- About ${words(adventure.clips)} words, in two to four short paragraphs.")
        if (!first) append(" Begin with $who doing what was chosen, and don't tell again what was told before.")
        append("\n")
        append(
            """
            |- Only what can be seen and heard, in simple sentences: no thoughts, nothing that's explained, and never a word about a camera. Tell it from outside, with names, never as "you" or "I".
            |- One place, or two at the most. Say in a few words what a new one looks like. A new person gets a name or is always called the same.
            |- People talk, in "double quotes", at most 12 words at a time, and it says who.
            |- It's not a children's book: danger is real, people get hurt and can die, they swear when they would, and those who are nasty are really nasty. Nobody learns a lesson. A funny idea stays funny. Leave out nudity and sex, and don't linger on wounds.
            """.trimMargin()
        )
        if (ending == null) append(
            "\n- Stop at the most exciting moment, when it isn't known yet how it turns out and $who has to do something now." + choiceRules(who, number)
        ) else append("\n- The story is over after this page. Write no choices.\n")
        append("\nWrite the page and the choices in the language that WHAT IT'S ABOUT is written in. Answer only in this form, nothing else:\n")
        if (first) append("TITLE | a title of at most five words\n")
        append("then the page in plain paragraphs, without headings or stars\n")
        if (ending == null) append(choiceForm(number))
    }

    private fun choiceRules(who: String, number: Int): String =
        "\n- Then three CHOICE lines: three quite different things $who could do at that moment, each beginning with a verb, at most 10 words. All of them sound like good ideas. None gives away how it turns out.\n" +
            if (number < SAFE_PAGES) "- One of them WORKS, two of them COST something but the story goes on.\n"
            else "- One of them WORKS, one COSTS something but the story goes on, and one ENDS the story: a trap that a careful reader could have seen coming from what was told.\n"

    private fun choiceForm(number: Int): String =
            "CHOICE | WORKS | what the reader can choose | what will come of it, which the reader isn't told\n" +
                "CHOICE | COSTS | what the reader can choose | what will come of it\n" +
                "CHOICE | ${if (number < SAFE_PAGES) "COSTS" else "ENDS"} | what the reader can choose | what will come of it\n\n" +
                "In another story the choices would be:\n" +
                "CHOICE | WORKS | Crawl into the air duct | it leads out behind the guards, but her lamp falls and wakes the dog\n" +
                "CHOICE | COSTS | Bluff the guard with the stolen badge | he lets her through but keeps her bag, with the map in it\n" +
                if (number < SAFE_PAGES) "CHOICE | COSTS | Climb down the wet drainpipe | it breaks and she sprains her ankle" else "CHOICE | ENDS | Hide in the cold store | the door locks behind her and nobody hears her knocking"

    private val label = Regex("^(TITLE|PAGE(?:\\s*\\d+)?|TEXT|STORY|CHOICE(?:\\s*\\d+)?|OPTION(?:\\s*\\d+)?|ENDING)\\s*[|:]\\s*(.*)$", RegexOption.IGNORE_CASE)

    private fun fate(word: String): Fate? = when (word.trim().uppercase().trimEnd('.')) {
        "WORKS", "WORK" -> Fate.WORKS
        "COSTS", "COST" -> Fate.COSTS
        "ENDS", "END" -> Fate.ENDS
        else -> null
    }

    /** The page in the [answer] about [page] of [adventure], with the text it has already if it has; null when there isn't one that can be used. [order] mixes the choices. */
    fun read(adventure: Adventure, page: Page, answer: String, order: (List<Choice>) -> List<Choice> = { it.shuffled() }): Written? {
        var title = ""
        var saidEnd = false
        val text = mutableListOf<String>()
        val choices = mutableListOf<Choice>()
        for (raw in answer.replace(Regex("(?s)^.*</think>"), "").lines()) {
            val line = raw.replace("**", "").replace("__", "").trim().trimStart('#', ' ')
            if (line.isEmpty() || line.all { it in "-=*_`" }) {
                text += ""
                continue
            }
            val found = label.find(line.trimStart('-', '•', ' '))
            if (found == null) {
                // What comes after the choices is only chat
                if (choices.isEmpty() && line.trim('(', ')', '.', '*').lowercase() !in listOf("the end", "end")) text += line
                continue
            }
            val rest = found.groupValues[2].trim()
            when (found.groupValues[1].uppercase().takeWhile(Char::isLetter)) {
                "TITLE" -> title = rest.substringBefore('|').trim('"', '“', '”', '.', ' ', '*').take(60)
                "ENDING" -> saidEnd = true
                "CHOICE", "OPTION" -> {
                    val parts = rest.split('|').map { it.trim() }.filter { it.isNotEmpty() }
                    val at = parts.indexOfFirst { fate(it) != null }
                    val told = parts.filterIndexed { i, _ -> i != at }
                    val what = told.firstOrNull()?.trim('"', '“', '”', ' ')?.trimEnd('.') ?: continue
                    if (what.any(Char::isLetter) && what.length <= LONGEST_CHOICE && choices.none { it.text.equals(what, ignoreCase = true) }) choices += Choice(what, parts.getOrNull(at)?.let(::fate), told.getOrElse(1) { "" })
                }
                else -> if (rest.isNotEmpty()) text += rest
            }
        }
        val told = if (page.written) page.text else StoryText.clean(text.joinToString("\n"))
        if (!page.written && StoryText.words(told) < LEAST) return null
        // Only what the reader thought of may end the story by surprise
        val own = adventure.chosen(page)?.let { it.fate == null } == true
        val ending = ending(adventure, page) ?: if (own && !page.written && saidEnd) Ending.BAD else null
        if (ending != null) return Written(title, told, emptyList(), ending)
        return if (choices.size < 2) null else Written(title, told, order(fair(choices.take(3), adventure.path(page.id).size)), null)
    }

    /** [choices] at the end of page [number], of which one ends the story at most, and that not too soon, and one works at least. */
    private fun fair(choices: List<Choice>, number: Int): List<Choice> {
        var fatal = number < SAFE_PAGES
        val some = choices.map { c ->
            val fate = c.fate ?: Fate.WORKS
            // What was to come of it was the end
            if (fate == Fate.ENDS && fatal) c.copy(fate = Fate.COSTS, secret = "") else c.copy(fate = fate).also { if (fate == Fate.ENDS) fatal = true }
        }
        if (some.any { it.fate == Fate.WORKS }) return some
        val at = some.indexOfFirst { it.fate == Fate.COSTS }
        return some.mapIndexed { i, c -> if (i == at) c.copy(fate = Fate.WORKS, secret = "") else c }
    }

    /** The story of [adventure] as it's laid out for [page]: in as many clips as a page has. */
    fun story(adventure: Adventure, page: Page): Story = adventure.story.copy(text = page.text, seconds = (adventure.clips * (FilmLength.SHORT + FilmLength.LONG) + 1) / 2)
}

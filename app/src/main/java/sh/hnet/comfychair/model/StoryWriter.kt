package sh.hnet.comfychair.model

/** Has the server's language model write a story from an idea, or change one that's there, so that it can be filmed. */
object StoryWriter {
    /** Room for the longest story, and what's around it */
    const val LENGTH = 4000
    /** A longer story can't be written out again in one go */
    const val MOST_CHANGED = 1500
    /** The films to write for, in minutes */
    val MINUTES = listOf(1, 2, 3, 5)
    /** Fewer words than this isn't a story */
    private const val LEAST = 25

    /** Somebody of the library who's to be in it. */
    class Player(val name: String, val sex: Sex)

    class Written(val title: String, val text: String)

    /** The words that make about [minutes] of film. */
    fun words(minutes: Int): Int = 40 + 160 * minutes

    private val RULES = """
        |- Write it as a film would show it: only what can be seen and heard. Show thoughts and feelings by what people do, how they look and what they say.
        |- Few people, two to four, every one with a name, and use the names often. Tell it from outside, as "Tom" and "she", never as "I".
        |- Few places, one to three. Say in a few words what each looks like when it first comes up.
        |- Let people talk a lot. Put what they say in "double quotes", at most 12 words at a time, and say who says it.
        |- Simple, clear sentences, with one thing happening after another. Every action has a reason, and leads to the next one.
        |- Nothing in it belongs to a later time than the one it plays in: no alarms, phones or electric things before there were any.
    """.trimMargin()

    private const val FORM = "Answer only with the story, nothing after it, in this form:\nTITLE | a title of at most five words\n"
    private const val PLAN = "PLAN | what they want | what goes wrong | the surprise it ends with\n"
    private const val BODY = "then an empty line, then the story in plain paragraphs, without headings or stars."

    /** Asks for a story about [idea] with [people] in it, long enough for [minutes] of film. */
    fun newQuestion(idea: String, people: List<Player>, minutes: Int): String = buildString {
        append("Write a short story to be made into a film of $minutes ${if (minutes == 1) "minute" else "minutes"}. Write it in the language that THE IDEA is written in, title and all.\n\nTHE IDEA\n${idea.trim()}\n\n")
        if (people.isNotEmpty()) {
            append("THESE PEOPLE ARE IN IT, by these names\n")
            people.forEach { append("- ${it.name}, a ${it.sex.noun}\n") }
            append("Everybody knows their faces, so say nothing about those or their hair.\n\n")
        }
        time(idea)?.let { append("THE TIME IT PLAYS IN\n${it.second}\n\n") }
        append("RULES\n- About ${words(minutes)} words. It has a beginning, something that goes wrong or changes, and a real ending.\n")
        append("- Keep to everything the idea says, and make up the rest.\n$RULES\n\n$FORM$PLAN$BODY Write all of it in the language that THE IDEA is written in: a German idea gets a German story, an English idea an English one.")
    }

    /** The time named in [idea], if it's one the library has ready, by its name and words. */
    fun time(idea: String): Pair<String, String>? = Periods.READY_MADE.firstOrNull { (name, _) ->
        Regex("(?<![\\p{L}\\p{N}])${Regex.escape(name.removeSuffix(" London"))}(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE).containsMatchIn(idea)
    }

    /** What of a story a change is about. */
    enum class Spot { START, PART, ENDING, ALL }

    private val starts = Regex("\\b(?:begin(?:s|ning)?|starts?|opens?|opening|first scene|anfang|beginn\\p{L}*|comienz\\p{L}*|principio|empie\\p{L}*|début|commenc\\p{L}*|początk\\p{L}*|zaczyna\\p{L}*)\\b|开头|开始", RegexOption.IGNORE_CASE)
    private val ends = Regex("\\b(?:end(?:s|ing)?|last scene|ende|schluss|endet|final|termin\\p{L}*|fin|finit|zakończ\\p{L}*|koniec|kończy)\\b|结局|结尾", RegexOption.IGNORE_CASE)

    /** What [wish] is most likely about. */
    fun spot(wish: String): Spot = when {
        starts.containsMatchIn(wish) -> Spot.START
        ends.containsMatchIn(wish) -> Spot.ENDING
        else -> Spot.ALL
    }

    private const val SEEN = "- Only what can be seen and heard in a film: no thoughts. What people say is in \"double quotes\", at most 12 words at a time.\n" +
        "- Write in the language of the story, in ordinary sentences, never all in capitals.\n"

    /**
     * Asks for the story [text] with [wish] done to it, at [spot]. Only for the part that's new, and where it goes: asked for
     * the whole story again, the model mostly copies it.
     */
    fun changeQuestion(title: String, text: String, wish: String, spot: Spot): String {
        val paragraphs = StoryText.paragraphs(text)
        val story = "Here is a short story that is going to be made into a film, with its paragraphs numbered.\n\nTHE STORY${if (title.isBlank()) "" else ", called \"${title.trim()}\""}\n" +
            paragraphs.mapIndexed { i, p -> "[${i + 1}] $p" }.joinToString("\n") + "\n\nWHAT THE WRITER WANTS CHANGED\n${wish.trim()}\n\n"
        val end = "\nRemember what is wanted: ${wish.trim()}"
        if (spot == Spot.ALL) return story + "The change is about all of the story. Tell the whole story anew with it, paragraph by paragraph.\n\n" +
            "RULES\n- Be bold: write every paragraph the change can be seen in with new words, at least half of them. Somebody who reads both stories has to see the difference at once.\n" +
            "- What happens has to fit together from the first paragraph to the last. Somebody who becomes someone else is that in every paragraph, by their new name and as he or she.\n" + SEEN +
            "\nAnswer only in this form:\nPLAN | in one sentence, what will be different\nTITLE | a new title, only if the old one no longer fits\n" +
            "[1] the new words of paragraph 1\n[2] the new words of paragraph 2\nand so on, up to [${paragraphs.size}].\n" + end
        val places = when (spot) {
            Spot.START -> "  START, for something new that happens before the story. The whole old story goes on after it.\n  1-2, for a new beginning instead of the paragraphs 1 to 2, or up to whichever number fits.\n"
            Spot.ENDING -> (paragraphs.size - 2).coerceAtLeast(1).let { "  $it-${paragraphs.size}, for a new ending instead of the paragraphs from $it on, or from whichever number the story has to go another way.\n  AFTER ${paragraphs.size}, only for something more that happens after the old ending.\n" }
            else -> "  AFTER 7, for something new that happens after paragraph 7, or whichever number fits.\n  7-9, for new paragraphs instead of the paragraphs 7 to 9, or whichever numbers fit.\n"
        }
        return story + "First decide where the change goes. Then write only the new part, which is put into the story there. The rest of the story stays by itself, so don't write any of it.\n\n" +
            "Answer in this form:\nWHERE | one of these:\n$places" +
            "PLAN | in one sentence, what happens in the new part\nthen an empty line, then the new part in plain paragraphs, without numbers.\n\n" +
            "RULES\n- The new part is a scene of its own, with 4 to 8 paragraphs, unless the wish is only about something small.\n" +
            "- It fits to what comes before and after it, and doesn't tell anything that the rest of the story tells. Say where it is.\n" + SEEN + end
    }

    private val where = Regex("^(?:WHERE\\s*[|:]\\s*(.+)|((?:START|(?:AFTER|BEFORE) \\d+|\\d+(?: ?[-–] ?\\d+)?)[.,]?))$", RegexOption.IGNORE_CASE)
    private val number = Regex("^\\[\\d+\\+?\\]\\s*")

    /** The story [text] called [name] with the part in [answer] put in where it belongs; null when nothing changes. */
    fun change(name: String, text: String, answer: String): Written? {
        val lines = answer.replace(Regex("(?s)^.*</think>"), "").lines().map { it.replace("**", "").trim() }
        val at = lines.indexOfFirst(where::matches)
        if (at < 0) return edit(name, text, answer)
        val old = StoryText.paragraphs(text)
        var called = name
        val part = lines.drop(at + 1).filter { line ->
            title.find(line)?.let { called = quiet(it.groupValues[1].substringBefore('|').trim('"', '“', '”', '.', ' ').take(60)) }
            line.any(Char::isLetterOrDigit) && !title.matches(line) && !plan.matches(line) && line.trim('(', ')', '.').lowercase() != "the end"
        }.map { number.replace(it, "") }.filter { it.isNotEmpty() }
        val place = where.find(lines[at])!!.groupValues.drop(1).first { it.isNotEmpty() }.uppercase()
        val numbers = Regex("\\d+").findAll(place).mapNotNull { it.value.toIntOrNull() }.toList()
        // The old story, where it's told again after all, is there already
        val new = part.dropWhile { it in old }.let { some -> some.take(some.indexOfFirst { it in old }.takeIf { it >= 0 } ?: some.size) }
        val all = when {
            "ALL" in place -> part.takeIf { it.sumOf(StoryText::words) * 3 >= StoryText.words(text) } ?: return null
            new.isEmpty() -> return null
            "START" in place || "BEFORE" in place && (numbers.firstOrNull() ?: 1) <= 1 -> new + old
            numbers.isEmpty() -> if ("END" in place) old + new else return null
            "AFTER" in place -> numbers.first().coerceIn(0, old.size).let { old.take(it) + new + old.drop(it) }
            "BEFORE" in place -> (numbers.first() - 1).coerceIn(0, old.size).let { old.take(it) + new + old.drop(it) }
            else -> old.take((numbers.first() - 1).coerceIn(0, old.size)) + new + old.drop(numbers.getOrElse(1) { numbers.first() }.coerceAtLeast(numbers.first()))
        }
        return if (all == old) null else Written(called, all.joinToString("\n\n"))
    }

    private val edited = Regex("^[-*\\s]*\\[\\s*(\\d+)\\s*(\\+?)[^\\]]*\\](\\+?)\\s*[|:]?\\s*(.*)$")

    /** The same from an [answer] that says paragraph by paragraph what becomes of it: "[3] new words", "[3+] one more", "[3] CUT". */
    private fun edit(name: String, text: String, answer: String): Written? {
        val old = StoryText.paragraphs(text)
        val new = listOf(mutableListOf<String>()) + old.map { mutableListOf(it) }
        val seen = mutableSetOf<Int>()
        var called = name
        var at: MutableList<String>? = null
        // All that's given, as it comes, and how much of it is only the old story with other numbers
        val given = mutableListOf<String>()
        var moved = 0
        var copied = -1
        for (raw in answer.replace(Regex("(?s)^.*</think>"), "").lines()) {
            val line = raw.replace("**", "").trim()
            val edit = edited.find(line)
            if (edit != null) {
                // Past the end is after the last
                val number = edit.groupValues[1].toIntOrNull() ?: continue
                val i = number.coerceAtMost(old.size)
                val words = edit.groupValues[4].trim()
                at = null
                if (words.isEmpty()) continue
                val cut = words.trim('.', '|', ' ', '"', '(', ')').uppercase() == "CUT"
                val more = edit.groupValues[2].isNotEmpty() || edit.groupValues[3].isNotEmpty() || i in seen || i == 0 || number > old.size
                if (!more) {
                    seen += i
                    new[i].removeAt(0)
                }
                if (!cut) new[i] += words
                at = new[i].takeUnless { cut }
                if (!cut) given += words
                val from = old.indexOf(words)
                if (from >= 0 && from != i - 1) moved++
                if (from >= 0) copied = from
            } else {
                title.find(line)?.let { called = it.groupValues[1].substringBefore('|').substringBefore('(').trim('"', '“', '”', '.', ' ').take(60).ifEmpty { called } }
                // More of the paragraph before
                if (line.isNotEmpty() && title.find(line) == null && !plan.matches(line) && !line.all { it in "-=*_`" }) at?.add(line)
            }
        }
        // Told from start to end after all and numbered anew, that's the story; where it breaks off copying, the old one goes on
        val all = if (moved < 2) new.flatten() else given + if (given.last() in old) old.drop(copied + 1) else emptyList()
        return if (all == old || StoryText.words(all.joinToString(" ")) < LEAST) null else Written(quiet(called), all.joinToString("\n\n"))
    }

    /** What's different in [after]: the paragraphs that were there [before] and those that are there instead. */
    fun differences(before: String, after: String): List<Pair<String, String>> {
        val a = StoryText.paragraphs(before)
        val b = StoryText.paragraphs(after)
        // The most paragraphs that stay, from each place on
        val same = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) for (j in b.indices.reversed()) same[i][j] = if (a[i] == b[j]) same[i + 1][j + 1] + 1 else maxOf(same[i + 1][j], same[i][j + 1])
        val out = mutableListOf<Pair<String, String>>()
        val gone = mutableListOf<String>()
        val come = mutableListOf<String>()
        fun close() {
            if (gone.isNotEmpty() || come.isNotEmpty()) out += gone.joinToString("\n\n") to come.joinToString("\n\n")
            gone.clear()
            come.clear()
        }
        var i = 0
        var j = 0
        while (i < a.size || j < b.size) when {
            i < a.size && j < b.size && a[i] == b[j] -> { close(); i++; j++ }
            j == b.size || i < a.size && same[i + 1][j] >= same[i][j + 1] -> gone += a[i++]
            else -> come += b[j++]
        }
        close()
        return out
    }

    private val title = Regex("^(?:title|titel|titre|t[ií]tulo|tytuł|标题)\\s*[|:：]\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val plan = Regex("^PLAN\\s*[|:].*", RegexOption.IGNORE_CASE)
    private val chat = Regex("^(?:sure|certainly|of course|okay|ok|here(?:'s| is|’s))\\b.{0,120}[:!.]$", RegexOption.IGNORE_CASE)

    private fun titled(line: String, next: String): Boolean = line.substringBefore('|').trim().let { first ->
        first.isNotEmpty() && first.last().let { it.isLetterOrDigit() || it in "!?\"”" } && '"' !in first.dropLast(1).drop(1) && first.split(' ').size <= 8 && ('|' in line || next.isEmpty() || plan.matches(next))
    }

    /** "THE BANK JOB" as it's written otherwise. */
    private fun quiet(title: String): String =
        if (title.any { it.isLowerCase() } || title.none { it == ' ' }) title else title.lowercase().split(' ').joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }

    /** The story in [answer]; null when there isn't one. */
    fun read(answer: String): Written? {
        var name = ""
        val lines = answer.replace(Regex("(?s)^.*</think>"), "").lines().map { it.trim().replace("**", "").replace("__", "") }.toMutableList()
        while (lines.isNotEmpty()) {
            val line = lines.first().trimStart('#', ' ')
            val found = title.find(line)?.groupValues?.get(1)
            when {
                found != null -> name = found
                line.isEmpty() || line.all { it in "-=*_`" } || chat.matches(line) || plan.matches(line) || line.equals("the story", ignoreCase = true) -> Unit
                // A heading, before anything has been told
                lines.first().startsWith("#") -> if (name.isEmpty()) name = line
                // A title that isn't called one: a few words by themselves
                name.isEmpty() && titled(line, lines.getOrNull(1).orEmpty()) -> name = line
                // The rest of a line of the form
                '|' in line -> Unit
                else -> break
            }
            lines.removeAt(0)
        }
        while (lines.isNotEmpty() && lines.last().let { it.isEmpty() || it.all { c -> c in "-=*_`" } || it.trim('(', ')', '.', '*').lowercase() in listOf("the end", "end") }) lines.removeAt(lines.lastIndex)
        val text = StoryText.clean(lines.joinToString("\n"))
        return if (StoryText.words(text) < LEAST) null else Written(quiet(name.substringBefore('|').trim('"', '“', '”', '.', ' ', '*').take(60)), text)
    }
}

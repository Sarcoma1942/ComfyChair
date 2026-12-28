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
    private const val CHANGES = "PLAN | which parts of the story will be different | what happens there now instead\n"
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

    /** Asks for the story [text] again with [wish] done to it. */
    fun changeQuestion(title: String, text: String, wish: String): String =
        "Here is a short story that is going to be made into a film.\n\nTHE STORY${if (title.isBlank()) "" else ", called \"${title.trim()}\""}\n${text.trim()}\n\nCHANGE THIS ABOUT IT\n${wish.trim()}\n\n" +
            "RULES\n- Write the whole story out again, from its first sentence to its last, with that change made so that anybody notices it. Write new sentences wherever it calls for them, and drop those that no longer fit.\n- What the change has nothing to do with stays as it is.\n" +
            "- What you write anew can be seen and heard in a film: no thoughts, and what people say in \"double quotes\".\n- Keep to the language of the story.\n\n$FORM$CHANGES$BODY Remember the change: ${wish.trim()}"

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

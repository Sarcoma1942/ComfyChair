package sh.hnet.comfychair.model

/** Has the server's language model rewrite a few sentences of an adventure's page, or all of it, as the reader wishes. */
object PageRewrite {
    /** Room for the new words */
    const val LENGTH = 900

    private const val OPEN = "[["
    private const val CLOSE = "]]"

    /** The end of a sentence, with the quotes and brackets that close after it, up to where the next begins */
    private val stop = Regex("[.!?…]+[\"”’»')\\]]*(?=\\s)|[。！？]+[」』”’）]*|\\n+")
    private val chat = Regex("^(?:sure|certainly|of course|okay|here(?:'s| is|’s))\\b.{0,120}[:!.]$", RegexOption.IGNORE_CASE)
    private val bold = Regex("(\\*\\*|__)(?=\\S)(.+?)(?<=\\S)\\1")
    /** Who says it, after what's said: "Run!" Ben yells. */
    private val sayer = Regex("^\\s*[^\\s\"“”.!?…]+(?:[ \\t]+[^\\s\"“”.!?…]+){1,3}[.!?…]")
    private val label = Regex("^(?:new words|new text|rewritten|rewrite|part|page)\\s*[|:]\\s*", RegexOption.IGNORE_CASE)

    /** Where the sentences of [text] are. What's said stays together with who says it. */
    fun sentences(text: String): List<IntRange> {
        val found = mutableListOf<IntRange>()
        var start = 0
        fun add(end: Int) {
            var from = start
            var to = end
            while (from < to && text[from].isWhitespace()) from++
            while (to > from && text[to - 1].isWhitespace()) to--
            if (to > from) found += from until to
            start = end
        }
        for (match in stop.findAll(text)) {
            val end = match.range.last + 1
            val next = text.drop(end).firstOrNull { !it.isWhitespace() }
            val same = '\n' !in match.value && '\n' !in text.substring(end).takeWhile(Char::isWhitespace)
            if (same && (next?.isLowerCase() == true || match.value.last() in "\"”" && sayer.containsMatchIn(text.substring(end)))) continue
            add(end)
        }
        add(text.length)
        return found
    }

    /** What's picked once the sentence [at] is tapped while [picked] are: those from the first to the last, one after another. */
    fun pick(picked: IntRange?, at: Int): IntRange? = when {
        picked == null -> at..at
        at < picked.first -> at..picked.last
        at > picked.last -> picked.first..at
        picked.first == picked.last -> null
        at == picked.first -> at + 1..picked.last
        at == picked.last -> picked.first until at
        else -> at..at
    }

    /** Asks for other words for [part] of [text], the page [page] of [adventure] as it is now. */
    fun question(adventure: Adventure, page: Page, text: String, part: IntRange, wish: String): String = buildString {
        val whole = part.first == 0 && part.last >= text.length - 1
        val old = text.substring(part)
        append("You're the editor of a choose your own adventure book for grown-ups. Every page of it is filmed.\n\n")
        val path = adventure.path(page.id).dropLast(1)
        if (path.isNotEmpty()) append("THE PAGE BEFORE\n${path.last().text.trim()}\n\n")
        adventure.chosen(page)?.let { append("THEN THE READER CHOSE: ${it.text}\n\n") }
        append("THE PAGE NOW\n")
        append(if (whole) text.trim() else text.substring(0, part.first) + OPEN + old + CLOSE + text.substring(part.last + 1))
        append("\n\nWHAT THE READER WANTS OF ${if (whole) "THIS PAGE" else "THE PART BETWEEN $OPEN AND $CLOSE"}\n${wish.trim()}\n\n")
        append("RULES\n")
        append("- Rewrite ${if (whole) "the page" else "only that part"} so that anybody would notice what was asked for: with other pictures, sounds or words that are said, not just one word more. It still tells of the same people and the same moment as the old words, unless the reader wants something else.\n")
        append("- About ${(StoryText.words(old) * 5 / 4).coerceAtLeast(12)} words, unless the reader wants it shorter or longer.\n")
        if (!whole) append("- What's before and after it stays as it is, so the new words have to fit between. Don't repeat any of it.\n")
        append(
            """
            |- Only what can be seen and heard, in simple sentences: no thoughts, nothing that's explained, and never a word about a camera. Tell it from outside, with the same names, never as "you" or "I".
            |- People talk in "double quotes", at most 12 words at a time, and it says who.
            |- It's not a children's book: danger is real, and people may swear where it fits, but not every time. Leave out nudity and sex, and don't linger on wounds.
            |
            |
            """.trimMargin()
        )
        if (!whole) append("THESE ARE THE OLD WORDS TO REPLACE\n$old\n\n")
        append("Write in the language of the page. Answer only with the new words for ${if (whole) "the page" else "that part"}, nothing else.")
    }

    /** The new words for [part] of [text] in the [answer]; null when there are none, or nothing came out different. */
    fun read(text: String, part: IntRange, answer: String): String? {
        val lines = answer.replace(Regex("(?s)^.*</think>"), "").lines().map { it.replace(bold, "$2").trim() }.dropWhile { it.isEmpty() || chat.matches(it) }
        var new = lines.joinToString("\n").trim()
        // The whole page after all, with the part marked in it or not
        if (OPEN in new && CLOSE in new.substringAfter(OPEN)) new = new.substringAfter(OPEN).substringBefore(CLOSE)
        new = new.replace(OPEN, "").replace(CLOSE, "").replace(label, "").trim()
        val before = text.substring(0, part.first).trim()
        val after = text.substring(part.last + 1).trim()
        if (before.isNotEmpty()) new = new.removePrefix(before).trim()
        if (after.isNotEmpty()) new = new.removeSuffix(after).trim()
        // In quotes from end to end though what it stands for isn't
        if (new.length > 2 && new.first() in "\"“" && new.last() in "\"”" && new.drop(1).dropLast(1).none { it in "\"“”" } && text[part.first] !in "\"“") new = new.drop(1).dropLast(1).trim()
        fun bare(words: String) = words.lowercase().filter(Char::isLetterOrDigit)
        // Neither what stays around it, nor anything twice
        val told = (sentences(before).map { before.substring(it) } + sentences(after).map { after.substring(it) }).map(::bare).toMutableSet()
        sentences(new).asReversed().filter { !told.add(bare(new.substring(it))) && bare(new.substring(it)).isNotEmpty() }.forEach { new = new.removeRange(it) }
        new = StoryText.clean(new.replace(Regex(" {2,}"), " "))
        return new.takeIf { bare(it).isNotEmpty() && bare(it) != bare(text.substring(part)) }
    }
}

package sh.hnet.comfychair.model

/**
 * One scene of a film as its narrator knows it.
 *
 * @param key What its line is kept under: the scene's id, or the clip's name in the Films
 * @param beats What happens in it and what's said, in order
 * @param spoken How many words people say in it
 * @param late People talk first, so the narrator waits until the end
 */
data class NarratedScene(val key: String, val title: String, val place: String, val beats: List<String>, val seconds: Int, val spoken: Int = 0, val late: Boolean = false) {
    /** The words the narrator has time for; 0 when there's no time for any */
    val room: Int get() = ((seconds - 1 - if (spoken > 0) spoken / 2.4f + 1.2f else 0f) * Narration.WORDS_A_SECOND).toInt().let { if (it < Narration.FEWEST) 0 else it }
}

/** The narrator of a film: what the server's language model is asked to have them say, and when they say it. */
object Narration {
    const val WORDS_A_SECOND = 2.3f
    /** With time for fewer words the narrator had better be quiet */
    const val FEWEST = 8
    const val LENGTH = 1500
    /** The scenes asked for at once */
    private const val AT_ONCE = 10

    /** How far the narrator's line is from the start or the end of its scene */
    private const val INTO_MS = 400L
    /** The breath between two lines */
    private const val BREATH_MS = 350L
    /** What's left of the clips' own sound, and of the music, while the narrator talks */
    const val CLIPS_UNDER = 0.35f
    const val MUSIC_UNDER = 0.6f
    private const val DUCK_MS = 250f

    /** The [scene], as it's told to the narrator; [seconds] is how long its clip is. */
    fun of(scene: Scene, key: String = scene.id, seconds: Int = scene.seconds): NarratedScene {
        val board = scene.board
        val beats = SceneTime.beats(board.cards)
        fun name(card: Card) = card.roles.firstOrNull() ?: card.name
        return NarratedScene(
            key, scene.title, board.cards.firstOrNull { it.section == "Scene" }?.name.orEmpty(),
            beats.map { beat ->
                val who = board.doersOf(beat).joinToString(" and ", transform = ::name)
                if (beat.isSpeech) "${who.ifEmpty { "Somebody" }} says: \"${beat.text}\"" else (if (Card.SUBJECT in beat.text) "$who " else "") + beat.plainText
            },
            seconds, beats.filter { it.isSpeech }.sumOf { StoryText.words(it.text) }, beats.firstOrNull()?.isSpeech == true
        )
    }

    /** One question: the scenes it's about, and the [rooms] in them. */
    class Question(val keys: List<String>, val rooms: List<Int>, val text: String)

    /**
     * Asks what the narrator says over [scenes], which tell [story]; empty when nobody wrote one. As many questions as
     * it takes, each with its own stretch of the story.
     */
    fun questions(title: String, story: String, scenes: List<NarratedScene>): List<Question> {
        if (scenes.none { it.room > 0 }) return emptyList()
        val groups = Math.ceil(scenes.size / AT_ONCE.toDouble()).toInt().let { n -> (0 until n).map { scenes.subList(scenes.size * it / n, scenes.size * (it + 1) / n) } }
        var at = 0
        return groups.map { group ->
            val from = at
            at += group.size
            Question(group.map { it.key }, group.map { it.room }, question(title, stretch(story, from.toFloat() / scenes.size, at.toFloat() / scenes.size), group, first = from == 0, last = at == scenes.size))
        }
    }

    /** The part of [story] from [from] to [to] of its length, and a little before and after. */
    private fun stretch(story: String, from: Float, to: Float): String {
        if (from <= 0f && to >= 1f) return story.trim()
        val sentences = StoryText.paragraphs(story).flatMap { StoryText.sentences(it) + "" }
        val total = sentences.sumOf(StoryText::words).coerceAtLeast(1)
        val more = (to - from) / 5
        var at = 0
        return sentences.filter { s ->
            val here = at.toFloat() / total
            at += StoryText.words(s)
            here >= from - more && here <= to + more
        }.joinToString("\n").replace(Regex("\\n{2,}"), "\n\n").trim()
    }

    private fun question(title: String, story: String, scenes: List<NarratedScene>, first: Boolean, last: Boolean): String = buildString {
        append("You write the narrator's words for a short film")
        if (title.isNotBlank()) append(" called \"${title.trim()}\"")
        append(". The scenes are filmed already. The narrator is a voice heard over them, like somebody reading the story aloud.\n\n")
        if (story.isNotBlank()) append("THE STORY\n$story\n\n")
        append("THE SCENES\n")
        scenes.forEachIndexed { i, scene ->
            append("${i + 1}. ${listOf(scene.title, scene.place).filter { it.isNotBlank() }.joinToString(", ").ifEmpty { "Scene" }}")
            append(if (scene.room > 0) " (at most ${scene.room} words)" else " (no time for the narrator)")
            append("\n")
            scene.beats.forEach { append("   $it\n") }
        }
        append("\nRULES\n")
        if (story.isNotBlank()) append(
            "- Use the story's own sentences and words wherever they fit, made shorter where they are too long, in the language, the tense and the person the story is told in. Add nothing that isn't in it.\n" +
                "- Tell what can't be seen: what happens between the scenes, how much time has passed, what somebody thinks, feels or remembers, why they do it.\n"
        ) else append("- Tell it simply, in the past tense, from what happens in the scenes. Add no new people and nothing that goes against the scenes.\n")
        append(
            """
            |- Don't only describe what everybody can see in the scene, and never repeat or quote what people say.
            |- Every line belongs to its own scene and moment. Together the lines read as one story, each going on from the one before, and nothing is told twice.
            |- Whole sentences that sound good read aloud, never longer than the number of words given for that scene.
            |- Where the scene speaks for itself, or there is no time, write only - for it.
            """.trimMargin()
        )
        if (first) append("\n- The first line opens the story: who it is about, and where or when.")
        if (last) append("\n- The last line closes it, if the story has words for that.")
        // Said again right where it's needed, it keeps to them better
        append("\n\nAnswer with one line for every scene, its number, | and the narrator's words, nothing else. In this form:\n")
        scenes.forEachIndexed { i, scene -> append("${i + 1} | ${if (scene.room > 0) "one sentence of at most ${scene.room} words" else "-"}\n") }
        append("\nWrite ${if (scenes.size == 1) "the line for scene 1" else "the lines 1 to ${scenes.size}"} now.")
    }

    /** The lines in an [answer] to a question about the scenes [keys] with their [rooms]; null when there are none in it. */
    fun read(answer: String, keys: List<String>, rooms: List<Int>): Map<String, String>? {
        val lines = answer.lines().mapNotNull { Regex("^\\W*(?:scene\\s*)?(\\d{1,3})[\\s*]*[|:.)]\\s*(.*)$", RegexOption.IGNORE_CASE).find(it.trim()) }
        val found = LinkedHashMap<String, String>()
        for (line in lines) {
            val key = keys.getOrNull(line.groupValues[1].toInt() - 1) ?: continue
            val words = line.groupValues[2].replace("*", "").replace(Regex("\\s*\\(\\d+ words\\)\\s*$"), "").trim().trim('|', ' ').let { w ->
                // Quoted as a whole
                if (w.length > 2 && w.first() in "\"“" && w.last() in "\"”" && w.count { it in "\"“”" } == 2) w.drop(1).dropLast(1).trim() else w
            }
            found[key] = if (words.any(Char::isLetterOrDigit)) fitted(words, rooms.getOrElse(keys.indexOf(key)) { Int.MAX_VALUE }) else ""
        }
        return found.takeIf { it.isNotEmpty() }
    }

    /** [line] without what there's no time for after its first sentence, if it has more than one. */
    private fun fitted(line: String, room: Int): String {
        if (room == 0) return ""
        fun fits(words: String) = StoryText.words(words) <= room + room / 5
        if (fits(line)) return line
        val ends = Regex("[.!?;][\"”’']?(?=\\s)").findAll(line).map { line.take(it.range.last + 1) }
        return ends.lastOrNull { fits(it) && StoryText.words(it) >= FEWEST / 2 }?.let { if (it.last() == ';') it.dropLast(1) + "." else it } ?: line
    }

    /** A line to be said over the clip that's in the film from [clipMs] for [clipLengthMs]. */
    data class Line(val clipMs: Long, val clipLengthMs: Long, val lengthMs: Long, val late: Boolean)

    /** When each of [lines] begins, in a film of [filmMs]: one after another, close to its own scene. */
    fun starts(lines: List<Line>, filmMs: Long): List<Long> {
        val starts = LongArray(lines.size)
        var free = 0L
        lines.forEachIndexed { i, line ->
            val wanted = if (line.late) maxOf(line.clipMs + INTO_MS, line.clipMs + line.clipLengthMs - INTO_MS - line.lengthMs) else line.clipMs + INTO_MS
            starts[i] = maxOf(wanted, free)
            free = starts[i] + line.lengthMs + BREATH_MS
        }
        // Those that would go on after the film are said earlier, as far as there's room before them
        var end = filmMs
        for (i in lines.indices.reversed()) {
            if (starts[i] + lines[i].lengthMs <= end) break
            starts[i] = maxOf(0L, end - lines[i].lengthMs)
            end = starts[i] - BREATH_MS
        }
        return starts.toList()
    }

    /** How much there is of the other sounds at [atMs], while the narrator talks at [spans]: 1, or [under]. */
    fun under(atMs: Float, spans: List<LongRange>, under: Float): Float {
        var most = 0f
        for (span in spans) {
            val near = minOf((atMs - span.first) / DUCK_MS + 1, (span.last - atMs) / DUCK_MS + 1).coerceIn(0f, 1f)
            if (near > most) most = near
        }
        return 1f - most * (1f - under)
    }
}

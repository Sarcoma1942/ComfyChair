package sh.hnet.comfychair.model

/** Finds the scenes of a story that show what an earlier one showed already, and has one scene written again. */
object SceneRewrite {
    /** The most a scene takes to write */
    const val LENGTH = 900

    /** Something done again so soon stands out even in other words */
    private const val NEAR = 4
    /** The words of a story shown whole, and the scenes shown on each side of the one that's written again */
    private const val MOST_WORDS = 900
    private const val AROUND = 7

    private val small = setOf(
        "the", "a", "an", "and", "or", "of", "to", "at", "in", "on", "onto", "into", "from", "with", "by", "for", "up", "down", "out", "off", "over", "his", "her", "hers", "their", "its", "him", "them",
        "it", "he", "she", "they", "is", "are", "as", "while", "then", "that", "this", "again", "still", "slowly", "quickly", "softly", "gently", "tightly", "carefully", "quietly", "suddenly", "own", "both"
    )

    /** What [text] is about, whatever form its words have. */
    private fun words(text: String): Set<String> = text.replace(Card.SUBJECT, " ").lowercase().replace(Regex("['’]s\\b"), "").split(Regex("[^\\p{L}\\p{N}]+"))
        .filter { it.isNotEmpty() && it !in small }.map { word ->
            listOf("ing", "ed", "es", "s").firstOrNull { word.endsWith(it) && word.length - it.length >= 3 && !word.endsWith("ss") }?.let(word::removeSuffix)?.removeSuffix("e") ?: word.removeSuffix("e")
        }.toSet()

    private fun same(one: Scene, a: Card, two: Scene, b: Card, near: Boolean): Boolean {
        if (a.section != b.section || one.board.doersOf(a).map { it.id }.toSet() != two.board.doersOf(b).map { it.id }.toSet()) return false
        val x = words(a.text)
        val y = words(b.text)
        val both = x.intersect(y).size.toFloat()
        val all = x.union(y).size
        if (a.isSpeech) return x == y && x.size > 1
        if (x == y) return x.isNotEmpty()
        val less = minOf(x.size, y.size)
        // Told at more length it's still the same
        return less > 1 && if (near) both / less >= 0.75f && both / all >= 0.5f || both > 2 && both / less >= 0.7f else both / all >= 0.8f
    }

    /** What happens in a scene that happened before, and where. */
    class Repeat(val beat: Card, val before: Int)

    /** The scenes of [board] in which something is done or said again, by their place in it. */
    fun repeats(board: Storyboard): Map<Int, Repeat> {
        val told = board.scenes.map { if (it.board.own?.on == true) emptyList() else SceneTime.beats(it.board.cards) }
        val found = LinkedHashMap<Int, Repeat>()
        told.forEachIndexed { i, beats ->
            for (j in i - 1 downTo 0) {
                val beat = beats.firstOrNull { a -> told[j].any { b -> same(board.scenes[i], a, board.scenes[j], b, i - j <= NEAR) } } ?: continue
                found[i] = Repeat(beat, j)
                break
            }
        }
        return found
    }

    /** Whether [new] in place of the scene it was leaves [board] with less that's shown twice, and takes nothing from the scenes after it. */
    fun isBetter(board: Storyboard, new: Scene): Boolean = repeats(board.with(new.id) { new }).size < repeats(board).size

    /** What happens in [scene], in words: Anna picks up the kite. Ben: "Come down!" */
    private fun told(scene: Scene): String = SceneTime.beats(scene.board.cards).joinToString(" ") { beat ->
        val who = scene.board.doersOf(beat).joinToString(" and ") { it.roles.firstOrNull() ?: it.name }
        if (beat.isSpeech) "$who: \"${beat.text.trim()}\"" else beat.text.replace(Card.SUBJECT, who).trim().trimEnd('.') + "."
    }

    /**
     * Asks for the scene at [index] of [board], a film of [story], written again: with [wish] done to it, or, when that's
     * empty, with something new in it.
     */
    fun question(story: Story, board: Storyboard, index: Int, wish: String = ""): String = buildString {
        val scene = board.scenes[index]
        val repeat = repeats(board)[index]
        fun place(of: Scene) = of.board.cards.firstOrNull { it.section == "Scene" }?.name
        val lines = SceneTime.beats(scene.board.cards).filter { it.isSpeech }
        append("You write the scenes of a film for a video model. Each scene is one continuous shot of ${scene.seconds} seconds. One of them has to be written again.\n\n")
        append("PEOPLE, by the names to use for them\n")
        story.cast.filter { !it.out }.forEach { append("- ${it.name}, a ${it.sex.noun}\n") }
        if (story.places.isNotEmpty()) append("\nPLACES, by the names to use for them\n" + story.places.joinToString("") { "- ${it.name}: ${it.text}\n" })
        story.period?.let { append("\nTHE TIME IT'S SET IN: write nothing that belongs to a later one\n${Periods.said(it.text)}\n") }
        if (StoryText.words(story.text) <= MOST_WORDS) append("\nTHE STORY\n${story.text.trim()}\n")
        append("\nTHE SCENES OF THE FILM\n")
        board.scenes.forEachIndexed { i, one ->
            if (kotlin.math.abs(i - index) > AROUND && i != repeat?.before) return@forEachIndexed
            append("SCENE ${i + 1}${place(one)?.let { " ($it)" }.orEmpty()}: ${told(one)}${if (i == index) "   <- write this one again" else ""}\n")
        }
        append("\nWRITE SCENE ${index + 1} AGAIN\n")
        if (wish.isNotBlank()) append("What has to change: ${wish.trim()}\nKeep the rest of the scene as it is.\n")
        else {
            if (repeat != null) append("It shows what SCENE ${repeat.before + 1} has shown already: \"${repeat.beat.text.replace(Card.SUBJECT, "").trim()}\". Nobody wants to see that twice.\n")
            append("Think of what happens between the scene before it and the scene after it, and show a moment of that which none of the other scenes has: another movement, another part of the place, something they pick up, turn to or react to. It has to fit the story and change nothing in what comes after.\n")
            append("Do not use an action that is in any other scene, not in other words either.${if (index < board.scenes.lastIndex) " Leave what SCENE ${index + 2} shows for that scene: it has not happened yet." else ""}\n")
        }
        if (lines.isNotEmpty()) append(if (wish.isBlank()) "Keep what is said in it, word for word: ${lines.joinToString(" ") { "\"${it.text}\"" }}\n" else "Keep what is said in it word for word, unless that is what has to change.\n")
        else if (wish.isBlank()) append("Nobody speaks in it.\n")
        append(
            """
            |
            |RULES
            |- At most two ACTION lines, each one simple thing somebody does with the body, in at most 15 words${if (lines.isNotEmpty()) "; with a SAYS line, one ACTION line" else ""}.
            |- Write only what a camera sees and a microphone hears. Turn feelings into a face or a movement.
            |- Someone who sees only this scene has to understand it: use people's names, never he, she or they.
            |- An ACTION line never says that somebody speaks: words go only in a SAYS line, and a SAYS line has only the words.
            |- Stay in the same place${if (wish.isBlank()) ", with the same people" else ", unless that is what has to change"}.
            |
            |Answer in English, but leave what people say in its own language, only with this one scene in these lines, the parts separated by |, nothing else:
            |SCENE | what it's about, in at most eight words
            |WHO | the names of everyone seen in it, separated by commas
            |PLACE | name of the place
            |ACTION | the names of who does it, separated by commas | what they do, starting with the verb: "runs along the pavement"
            |SAYS | name | the words they say
            |CAMERA | short name | one sentence on the framing and the camera's movement
            |SOUND | short name | the sounds of the place and of what happens, no music
            """.trimMargin()
        )
    }

    /**
     * The scene [old] of [story] as [answer] has it, or null when there's nothing in that to film. What it's filmed with
     * besides stays: the people, unless [wish] was for something else, their clothes, the light and the style.
     */
    fun read(story: Story, old: Scene, answer: String, wish: String, actor: (String) -> Card?, newId: () -> String): Scene? {
        if (!StoryPlan.hasScenes(answer)) return null
        val one = answer.lines().let { all ->
            // Only the first, if it went on
            val scenes = all.indices.filter { all[it].trim(' ', '*', '#', '-').startsWith("SCENE", ignoreCase = true) }
            all.take(scenes.getOrNull(1) ?: all.size).joinToString("\n")
        }
        val lines = SceneTime.beats(old.board.cards).filter { it.isSpeech }
        // What may be said in it: what was, and what's wished for
        val spoken = if (wish.isBlank()) lines.joinToString("\n") { "\"${it.text}\"" } else ""
        val made = StoryPlan.readScenes(
            // Where a wish is for new words, the story doesn't have them
            if (wish.isBlank()) story.copy(seconds = old.seconds) else story.copy(seconds = old.seconds, text = ""), listOf(one), listOf(spoken), actor, newId
        ).scenes.firstOrNull() ?: return null
        val new = SceneTime.beats(made.board.cards).let { beats ->
            if (wish.isNotBlank()) beats
            else if (lines.isEmpty()) beats.filterNot { it.isSpeech }
            // They still say all they said
            else beats.filterNot { it.isSpeech }.take(1).ifEmpty { return null } + lines
        }
        if (new.isEmpty()) return null
        val cards = old.board.cards
        val beats = SceneTime.beats(cards).toSet()
        val how = made.board.cards.filter { it.section == "Camera" || it.section == "Sound" }
        val place = made.board.cards.firstOrNull { it.section == "Scene" }.takeIf { wish.isNotBlank() }
        val gone = if (wish.isBlank()) emptySet() else old.board.people.map { it.id }.toSet() - made.board.people.map { it.id }.toSet()
        val rest = cards.filterNot { card ->
            card in beats || how.any { it.section == card.section } || card.id in gone || (card.section == "People" && !card.isPerson && card.by.isNotEmpty() && gone.containsAll(card.by)) || (place != null && card.section == "Scene")
        }
        val come = made.board.cards.filter { card -> card.section == "People" && (if (card.isPerson) card.id else card.by.firstOrNull()).let { id -> id != null && old.board.people.none { it.id == id } } }
        return old.copy(
            board = old.board.copy(cards = come + rest + listOfNotNull(place) + new + how),
            title = made.title.ifEmpty { old.title }, error = null
        )
    }
}

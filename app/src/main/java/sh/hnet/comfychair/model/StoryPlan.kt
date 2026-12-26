package sh.hnet.comfychair.model

import kotlin.math.abs

/**
 * A story told in a few words, laid out as the scenes of a storyboard by the server's language model (the one that
 * watches videos): what it's asked, and its answer as boards of cards.
 */
object StoryPlan {
    /** The folder of ComfyUI's output the plans are saved in */
    const val FOLDER = "comfychair_stories"

    /** Room for the most scenes there can be */
    const val MAX_LENGTH = 3000
    const val MAX_SCENES = 10

    /** The numbers of scenes to choose from, besides leaving it to the story */
    val COUNTS = listOf(3, 4, 6, 8)

    class Plan(val title: String, val scenes: List<Scene>)

    /**
     * What the model is asked.
     *
     * @param people Who can play in it: person cards, with what they look like as their words
     * @param scenes How many scenes; null for as many as it takes
     */
    fun question(story: String, people: List<Card>, scenes: Int?): String = buildString {
        append("You plan short films. Split the story below into scenes, each one continuous shot for a video model.\n\nTHE STORY\n")
        append(story.trim())
        append("\n\n")
        if (people.isNotEmpty()) {
            append("PEOPLE WHO CAN BE IN IT, by the names to use for them\n")
            people.forEach { append("- ${it.name}, a ${it.sex.noun}${it.text.trim().let { t -> if (t.isEmpty()) "" else ", $t" }}\n") }
            append("Use only those the story is about.\n\n")
        }
        append(if (scenes == null) "Use as many scenes as the story needs, from 2 to 8.\n" else "Use exactly $scenes scenes.\n")
        append(
            """
            |RULES
            |- Tell the whole story in order, with a clear beginning and end. Add no big events of your own.
            |- A scene has one or two actions, small enough to happen in its seconds.
            |- Write only what can be seen or heard, in plain, exact English: no thoughts and no feelings. Somebody who sees only that scene has to understand it.
            |- While the film stays in one place, repeat the PLACE line word for word. A new place gets a new PLACE line.
            |- Only write a SAYS line for words the story has somebody say, or that it clearly needs.
            |
            |Answer only with lines in these forms, the parts separated by |, nothing else. First, once:
            |TITLE | a title of at most five words
            |STYLE | short name | one sentence on the look of the whole film
            |PERSON | man or woman | short name | what they look like, starting with the word with
            |WEARS | name | short name of the outfit | the clothes they wear in the whole film
            |Then for every scene:
            |SCENE | its length in seconds: 5, 6, 8 or 10
            |WHO | the names of the people in it, separated by commas
            |PLACE | short name | one or two sentences on where it is, with the weather or time of day
            |ACTION | the names of who does it, separated by commas | short name of the action | what they do
            |SAYS | name | the words they say
            |CAMERA | short name | one sentence on the framing and the camera's movement
            |LIGHT | short name | one sentence
            |SOUND | short name | the sounds of the place and of what happens, no music
            |PERSON lines are only for people in the story who aren't in the list above. One WEARS line for each person whose clothes matter.
            |In an ACTION line, start with the verb: "runs along the pavement" for one person, "hug each other" for several.
            |Short names have at most four words.
            """.trimMargin()
        )
    }

    private val sections = mapOf("PLACE" to "Scene", "CAMERA" to "Camera", "LIGHT" to "Lighting", "LIGHTING" to "Lighting", "STYLE" to "Style", "SOUND" to "Sound", "MUSIC" to "Music")

    private class Draft(val seconds: Int) {
        val who = LinkedHashSet<Card>()
        var place: Card? = null
        val cards = mutableListOf<Card>()
    }

    /** The scenes of the model's [answer], played by [people] and whoever it brought in; null when there are none in it. */
    fun read(answer: String, people: List<Card>, newId: () -> String): Plan? {
        val known = people.toMutableList()
        val outfits = LinkedHashMap<String, Card>()
        val places = HashMap<String, Card>()
        val drafts = mutableListOf<Draft>()
        var title = ""
        var style: Card? = null

        /** The people named in [text], in the order they're named */
        fun named(text: String): List<Card> = known
            .mapNotNull { p -> Regex("(?<![\\p{L}\\d])${Regex.escape(p.name.trim())}(?![\\p{L}\\d])", RegexOption.IGNORE_CASE).find(text)?.let { it.range.first to p } }
            .sortedBy { it.first }.map { it.second }.distinctBy { it.id }

        for (raw in answer.lines()) {
            val parts = raw.replace("*", "").replace("#", "").trim().trimStart('-', '•', ' ').trim('|').split('|').map { it.trim() }
            val label = parts[0].uppercase().trimEnd(':').replace(Regex("\\s*\\d+$"), "")
            val last = parts.last()
            if (label == "SCENE") {
                if (drafts.size == MAX_SCENES) break
                val asked = parts.drop(1).firstNotNullOfOrNull { Regex("\\d+").find(it)?.value?.toIntOrNull() } ?: Scene.DEFAULT_SECONDS
                drafts += Draft(Scene.SECONDS.minBy { abs(it - asked) })
                continue
            }
            if (parts.size < 2 || last.isEmpty()) continue
            fun name() = parts.takeIf { it.size >= 3 }?.get(parts.size - 2)?.trimEnd('.')?.ifEmpty { null } ?: Card.nameFor(last)
            val scene = drafts.lastOrNull()
            when (label) {
                "TITLE" -> title = last.trim('"', '.', ' ')
                "PERSON" -> if (parts.size >= 3 && known.none { it.name.equals(parts[2], ignoreCase = true) }) {
                    val sex = when {
                        Regex("\\b(woman|girl|female|lady)\\b", RegexOption.IGNORE_CASE).containsMatchIn(parts[1]) -> Sex.FEMALE
                        Regex("\\b(man|boy|male)\\b", RegexOption.IGNORE_CASE).containsMatchIn(parts[1]) -> Sex.MALE
                        else -> Sex.UNSET
                    }
                    known += Card(newId(), "People", parts[2].trimEnd('.'), parts.getOrElse(3) { "" }.trimEnd('.'), kind = CardKind.PERSON, sex = sex)
                }
                "WEARS" -> named(parts[1]).firstOrNull()?.let { person ->
                    val clothes = last.replaceFirst(Regex("^(?:(?:she|he|they) )?(?:wears|wear|wearing) ", RegexOption.IGNORE_CASE), "")
                    outfits[person.id] = Card(newId(), "People", name(), "${Card.SUBJECT} wears ${lower(clothes)}", by = listOf(person.id))
                }
                "WHO" -> scene?.who?.addAll(named(last))
                "PLACE" -> scene?.place = places.getOrPut(name().lowercase()) { Card(newId(), "Scene", name(), last) }
                "ACTION" -> if (scene != null) {
                    val by = if (parts.size < 3) emptyList() else named(parts[1])
                    // A name again before the verb
                    val text = by.fold(last) { t, p -> t.replaceFirst(Regex("^${Regex.escape(p.name)} (?:and )?", RegexOption.IGNORE_CASE), "") }
                        .replaceFirst(Regex("^(?:they|she|he) ", RegexOption.IGNORE_CASE), "")
                    scene.who += by
                    val words = "${Card.SUBJECT} ${lower(text)}"
                    scene.cards += Card(newId(), "Actions", if (parts.size >= 4) name() else Card.nameFor(text), words, plural = if (by.size > 1) words else "", pair = by.size == 2, by = by.map { it.id })
                }
                "SAYS" -> if (scene != null && parts.size >= 3) {
                    val words = last.trim('"', '“', '”', ' ')
                    val by = named(parts[1]).take(1)
                    scene.who += by
                    if (words.isNotEmpty()) scene.cards += Card(newId(), "Dialogue", Card.nameFor(words), words, by = by.map { it.id })
                }
                "STYLE" -> style = Card(newId(), "Style", name(), last)
                else -> sections[label]?.let { section -> scene?.cards?.add(Card(newId(), section, name(), last)) }
            }
        }

        // A scene in which nothing is said of the place goes on where the last one was
        var place: Card? = null
        val scenes = drafts.mapNotNull { draft ->
            place = draft.place ?: place
            val who = draft.who.toList()
            val cards = who + listOfNotNull(place) + who.mapNotNull { outfits[it.id] } + draft.cards + listOfNotNull(style)
            if (draft.cards.isEmpty() && draft.place == null) null else Scene(newId(), Board(cards), seconds = draft.seconds)
        }
        return if (scenes.isEmpty()) null else Plan(title, scenes)
    }

    /** [text] to go on in a sentence. */
    private fun lower(text: String): String =
        if (text.length > 1 && text[0].isUpperCase() && text[1].isLowerCase()) text.replaceFirstChar { it.lowercase() } else text
}

package sh.hnet.comfychair.model

/**
 * What the server's language model (the one that watches videos) is asked about a story, and what its answers mean:
 * first who's in it and where it plays, then each piece of it as scenes of cards.
 */
object StoryPlan {
    /** The folder of ComfyUI's output the answers are saved in */
    const val FOLDER = "comfychair_stories"

    /** Room for the answers */
    const val CAST_LENGTH = 2500
    const val SCENES_LENGTH = 4000

    /** Scenes in a row that go on from one another in one place, before a fresh shot: each adds to what went wrong before it */
    private const val MOST_CARRIED_ON = 4

    // Who's in it

    /** Asks who's in [part] of a story, and where it plays. */
    fun castQuestion(part: String, index: Int, count: Int): String = buildString {
        append("You prepare the filming of a story: who is in it, and where it happens.")
        if (count > 1) append(" This is part ${index + 1} of $count of the story.")
        append("\n\nTHE STORY\n")
        append(part.trim())
        append("\n\n")
        append(
            """
            |RULES
            |- One PERSON line for everyone who does something or says something, the most important first. An animal that matters gets one too. Leave out people who are only talked about, and crowds.
            |- One person gets one line, even when the story uses several names for them (Tom, Thomas, Dad, the old man).
            |- If the story is told by an "I", that person gets a line too: under their own name if the story says it, otherwise as Narrator, with "I" as the other name.
            |- What they look like and wear: from the story where it says so. Where it doesn't, choose something that fits them and the time the story is set in. Only what a camera sees: age, build, hair, face. No character traits, no jobs, no feelings.
            |- One PLACE line for every place where something happens, the streets, paths and rooms in between too, each different enough to tell apart.
            |
            |Answer in English, only with lines in these forms, the parts separated by |, nothing else:
            |TITLE | a title of at most five words
            |STYLE | short name | the look of the whole film in one sentence: colours and light
            |TIME | the years or age it's set in, in at most four words, such as 1950s, or - when it plays today or the story doesn't say | one sentence on what people wear then, the buildings, the vehicles and the things around them
            |PERSON | name | man, woman, boy, girl, or the kind of animal | their other names in the story, separated by commas, or - | what they look like, in at most 20 words | the clothes they wear, in at most 15 words
            |PLACE | short name | what it looks like, in one sentence
            |
            |For another story that would be:
            |TITLE | The Lighthouse Keeper
            |STYLE | Cold sea light | Muted blues and greys under a pale winter sky.
            |TIME | 1950s | People wear wool coats, headscarves and flat caps, among oil lamps, wooden boats and small rounded cars.
            |PERSON | Tom | man | Thomas, Dad, I | in his forties, broad shoulders, short grey beard, tired eyes | a navy wool jumper and black oilskin trousers
            |PERSON | Rosie | girl | the little one | about eight, freckles, long red plaits | a yellow raincoat and red wellies
            |PERSON | Skipper | dog | - | a shaggy black sheepdog with one white paw | -
            |PLACE | Cliff path | A narrow muddy path along a windy cliff, with rough sea far below.
            |PLACE | Lamp room | A round glass room at the top of the lighthouse, with a huge brass lamp.
            """.trimMargin()
        )
    }

    /** What an answer says of a story. */
    class Found(val title: String, val style: Card?, val cast: List<Character>, val places: List<Card>, val period: Card? = null) {
        val isEmpty: Boolean get() = cast.isEmpty() && places.isEmpty()
    }

    /** The parts of each line of an [answer], its label first. */
    private fun lines(answer: String): List<List<String>> = answer.lines().mapNotNull { raw ->
        val line = raw.replace("*", "").replace("`", "").trim().trimStart('-', '•', '#', ' ').trim()
        val parts = line.split('|').map { it.trim() }.dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }
        if (parts.isEmpty()) return@mapNotNull null
        // "PLACE: Kitchen | …" is as good, and so is "SCENE 7 (Kitchen): …"
        val label = Regex("^([A-Za-z]+)(?:\\s*\\d+)?(?:\\s*\\([^)]*\\))?\\s*(?::\\s*(.*))?$").find(parts[0])
        if (label == null) null else listOf(label.groupValues[1].uppercase()) + listOf(label.groupValues[2]).filter { it.isNotEmpty() } + parts.drop(1)
    }

    private fun none(text: String): Boolean = text.trim('.', ' ', '"', '(', ')').lowercase() in listOf("", "-", "–", "—", "none", "n/a", "na", "unknown", "not specified", "not mentioned", "no other names", "no dialogue", "no speech", "no lines")

    private fun sexOf(text: String): Sex = when {
        Regex("\\b(?:woman|girl|female|lady)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> Sex.FEMALE
        Regex("\\b(?:man|boy|male|gentleman)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> Sex.MALE
        else -> Sex.UNSET
    }

    fun readCast(answer: String, newId: () -> String): Found {
        var title = ""
        var style: Card? = null
        var period: Card? = null
        val cast = mutableListOf<Character>()
        val places = mutableListOf<Card>()
        for (parts in lines(answer)) {
            if (parts.size < 2) continue
            when (parts[0]) {
                "TITLE" -> title = parts[1].trim('"', '“', '”', '.', ' ')
                "STYLE" -> style = Card(newId(), "Style", name(parts), parts.last())
                "TIME", "PERIOD" -> if (!none(parts[1])) period = Periods.found(newId(), parts[1], parts.getOrElse(2) { "" }.takeUnless(::none).orEmpty())
                "PERSON" -> {
                    val name = parts[1].trim('"', '.', ' ')
                    val kind = parts.getOrElse(2) { "" }.trim('.', ' ')
                    if (none(name) || name.length > 60) continue
                    val aliases = parts.getOrElse(3) { "" }.split(',', ';', '/').map { it.trim().trim('"', '“', '”', '.', '(', ')') }
                        .filter { !none(it) && !it.equals(name, ignoreCase = true) && it.length <= 40 && key(it) !in noNames }
                    cast += Character(newId(), name, sexOf(kind), look(parts.getOrElse(4) { "" }.takeUnless(::none).orEmpty(), kind), parts.getOrElse(5) { "" }.takeUnless(::none).orEmpty().trimEnd('.'), aliases)
                        .let { it.copy(read = it.clothes) }
                }
                "PLACE" -> if (!none(parts[1])) places += parts.filterNot(::none).let { Card(newId(), "Scene", name(it), it.last()) }
            }
        }
        // Read a line at a time, so somebody given two is one already
        val merged = cast.fold(emptyList<Character>()) { all, one -> meet(all, one) }
        return Found(title, style, merged, places.distinctBy { key(it.name) }, period)
    }

    /** What someone looks like, saying what they are unless that's plainly a man or a woman. */
    private fun look(text: String, kind: String): String {
        val words = text.trim().trimEnd('.')
        val article = Regex("^(?:an?|the) ", RegexOption.IGNORE_CASE)
        fun a(what: String) = if (article.containsMatchIn(what)) what else (if (what.first().lowercaseChar() in "aeiou") "an " else "a ") + what
        val what = kind.replace(article, "").lowercase()
        val noun = what.substringAfterLast(' ')
        return when {
            // "Tall woman with…"
            noun.isNotEmpty() && Regex("^(?:[\\p{L}\\d'’-]+[ ,]+){0,6}${Regex.escape(noun)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(words) -> a(words.replaceFirstChar { it.lowercase() })
            what in listOf("", "man", "woman", "male", "female", "person") -> words
            else -> a(what) + if (words.isEmpty()) "" else ", ${words.replaceFirst(article, "").replaceFirstChar { it.lowercase() }}"
        }
    }

    private fun name(parts: List<String>): String = (if (parts.size >= 3) parts[1].trimEnd('.').ifEmpty { null } else null)?.let { Card.nameFor(it) } ?: Card.nameFor(parts.last())

    private fun key(name: String): String = name.lowercase().replace(Regex("^(?:the|a|an) "), "").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    /** What anybody may be called: as another name of one person it would make them everybody */
    private val noNames = setOf("he", "she", "it", "they", "him", "her", "them", "you", "we", "nobody", "somebody", "someone", "everybody", "everyone")

    private val titles = setOf("mr", "mrs", "ms", "miss", "dr", "sir", "lady", "lord", "old", "young", "little", "uncle", "aunt", "the")

    /** [one] among [cast]: as somebody there already under one of their names, or else as someone new. */
    private fun meet(cast: List<Character>, one: Character): List<Character> {
        fun keys(c: Character) = c.names.map(::key).toSet()
        fun alike(a: Character, b: Character) = a.sex == Sex.UNSET || b.sex == Sex.UNSET || a.sex == b.sex
        val mine = keys(one)
        val same = cast.filter { key(it.name) == key(one.name) }.ifEmpty {
            // One's name is among the other's
            cast.filter { alike(it, one) && (key(it.name) in mine || key(one.name) in keys(it)) }
        }.ifEmpty {
            // Bob, and Mr Bob
            fun plain(name: String) = key(name).split(' ').let { it.size == 1 && it[0] !in titles }
            fun bare(name: String) = key(name).split(' ').dropWhile { it in titles }
            cast.filter { c -> alike(c, one) && plain(c.name) != plain(one.name) && bare(c.name).let { it.size == 1 && it == bare(one.name) } }
        }.ifEmpty {
            // Anna, and Anna Reed; but not Mr Reed and Tom Reed, who may be anybody's
            fun words(name: String) = key(name).split(' ').filter { it !in titles }
            val first = words(one.name)
            cast.filter { c -> alike(c, one) && words(c.name).let { w -> w.isNotEmpty() && first.isNotEmpty() && (w.size == 1) != (first.size == 1) && w[0] == first[0] } }
        }
        val known = same.singleOrNull() ?: return if (same.isEmpty()) cast + one else cast
        val both = known.copy(
            sex = if (known.sex == Sex.UNSET) one.sex else known.sex,
            look = known.look.ifBlank { one.look },
            clothes = known.clothes.ifBlank { one.clothes },
            read = if (known.clothes.isBlank()) one.read else known.read,
            aliases = (known.names + one.names).distinctBy(::key).drop(1)
        )
        return cast.map { if (it.id == known.id) both else it }
    }

    /** Somebody there is only a name of. */
    private fun stranger(name: String): Character = Character(
        "story_" + key(name).replace(' ', '_'), name.replaceFirstChar { it.uppercase() },
        when (key(name).substringBefore(' ')) {
            "mr", "sir", "lord", "uncle", "father" -> Sex.MALE
            "mrs", "ms", "miss", "lady", "aunt", "auntie", "sister" -> Sex.FEMALE
            else -> Sex.UNSET
        }
    )

    /**
     * [story] with what the [answers] to its reading say, all together. Those who were in it before under the same name
     * stay as they are, whoever plays them too, and [library] people play those named like them.
     */
    fun withCast(story: Story, answers: List<Found>, library: List<Card>): Story {
        val missed = StoryText.names(story.text).map { stranger(it) }
        val found = (answers.flatMap { it.cast } + missed).fold(emptyList<Character>()) { all, one -> meet(all, one) }
        val before = story.cast.associateBy { key(it.name) }
        val taken = mutableSetOf<String>()
        val kept = found.map { c -> before[key(c.name)]?.copy(aliases = c.aliases) ?: c }
        kept.mapNotNullTo(taken) { it.personId }
        val cast = kept.map { c ->
            if (c.personId != null) return@map c
            val keys = c.names.map(::key)
            library.firstOrNull { it.personId != null && it.personId !in taken && key(it.name) in keys && (it.sex == Sex.UNSET || c.sex == Sex.UNSET || it.sex == c.sex) }
                ?.let { taken += it.personId!!; c.copy(personId = it.personId) } ?: c
        }
        return story.copy(
            title = story.title.ifBlank { answers.firstOrNull { it.title.isNotEmpty() }?.title.orEmpty() },
            style = answers.firstNotNullOfOrNull { it.style },
            cast = cast,
            places = answers.flatMap { it.places }.distinctBy { key(it.name) }
        ).withTime(answers.firstNotNullOfOrNull { it.period })
    }

    // Its scenes

    /**
     * Asks for the scenes of [part] of [story].
     *
     * @param before The end of what comes before it, which isn't filmed again
     * @param clips How many it's to be told in; 0 for as many as it needs
     * @param after How it goes on, which another question is about
     */
    fun scenesQuestion(story: Story, part: String, before: String, clips: Int = 0, after: String = ""): String = buildString {
        val people = story.cast.filter { !it.out }
        append("You turn a story into a film, scene by scene. Each scene is one short continuous shot for a video model.\n\n")
        if (people.isNotEmpty()) {
            append("PEOPLE, by the names to use for them\n")
            people.forEach { c ->
                val also = c.names.drop(1)
                append("- ${c.name}, a ${c.sex.noun}${if (also.isEmpty()) "" else ", also called ${also.joinToString(", ")}"}\n")
            }
            append("\n")
        }
        if (story.places.isNotEmpty()) {
            append("PLACES, by the names to use for them\n")
            story.places.forEach { append("- ${it.name}: ${it.text}\n") }
            append("\n")
        }
        story.period?.let { append("THE TIME IT'S SET IN: write nothing that belongs to a later one\n${Periods.said(it.text)}\n\n") }
        if (before.isNotEmpty()) append("JUST BEFORE THIS (filmed already, only so you know where everybody is: don't film any of it)\n${before.trim()}\n\n")
        append("FILM THIS PART OF THE STORY\n${part.trim()}\n\n")
        // Left to guess how it goes on, it films that as well, and then it's there twice
        if (after.isNotEmpty()) append("WHAT COMES AFTER IT (somebody else films that: stop before any of it happens)\n${after.trim()}\n\n")
        val scenes = StoryText.scenes(part, story.highlights)
        val timed = clips > 0
        if (timed) append(
            when (StoryText.words(part) / clips) {
                in 0 until SLOW_WORDS -> "Tell it in exactly ${counted(clips)}, in order. There is time to spare, so take it slowly: give a moment more than one scene, with how it begins, the faces of those in it and what is around them.\n"
                in SLOW_WORDS..StoryText.WORDS_A_SCENE * 3 / 2 -> "Tell it in exactly ${counted(clips)}, in order, that together tell all that happens.\n"
                else -> "Tell it in exactly ${counted(clips)}, in order. That is not enough for everything: choose the moments that matter most, spread over the whole of this part up to its end, so that somebody who doesn't know the story can follow it.\n"
            }
        ) else append(
            if (story.highlights) "Choose only the most important moments: $scenes scenes, in order, that together still tell what happens.\n"
            else "Film every moment, in order, and leave nothing out: about $scenes scenes.\n"
        )
        append(
            """
            |RULES
            |${if (timed) TIMED_RULE else "- A scene has one or two ACTION lines, each one simple thing somebody does. Never put more in a scene: make another scene."}
            |- Copy what people say word for word from the story, in a SAYS line in the scene where they say it, put between the ACTION lines where it comes. Add no lines of your own.
            |- Write only what a camera sees and a microphone hears. Turn thoughts and feelings into a face or a movement that shows them.
            |- Someone who sees only that scene has to understand it: say what things are, and use people's names, never he, she or they.
            |- Use the names from the lists above, exactly as they are written. Only somebody who isn't listed gets a PERSON line, and a place that isn't listed gets a description.
            |- Every ACTION line has what one person does, or several together. What somebody else does goes in an ACTION line of its own, with their name first.
            |- An ACTION line is something to see, done with the body. Never write in it that somebody says, asks, tells, explains or whispers something: words go only in a SAYS line. A SAYS line has only the words out of somebody's mouth, never what they do.
            |- Nothing happens and nothing is said that the text doesn't tell.
            |- Every scene shows something the others don't. Never have the same person do the same thing in two scenes, not in other words either.
            |- Don't film what is only remembered, planned or told about.
            |
            |Answer in English, but leave what people say as it is, only with lines in these forms, the parts separated by |, nothing else. For every scene:
            |SCENE | what it's about, in at most eight words
            |WHO | the names of everyone seen in it, separated by commas
            |PLACE | name of the place, in every scene
            |ACTION | the names of who does it, separated by commas | what they do, starting with the verb: "runs along the pavement" for one person, "hug each other" for several
            |SAYS | name | the words they say
            |CAMERA | short name | one sentence on the framing and the camera's movement
            |LIGHT | short name | one sentence
            |SOUND | short name | the sounds of the place and of what happens, no music
            |
            |For somebody new, before the scene: PERSON | name | man, woman, boy, girl, or the kind of animal | - | what they look like | the clothes they wear
            |For a new place: PLACE | name of the place | what it looks like, in one sentence
            |
            |A scene of another story would be:
            |SCENE | Tom finds the door open
            |WHO | Tom, Rosie
            |PLACE | Lamp room
            |ACTION | Tom | pushes the heavy door open with his shoulder and looks inside
            |SAYS | Tom | Rosie? What are you doing up here?
            |ACTION | Rosie | turns round slowly with a torch in her hand
            |CAMERA | Over the shoulder | Medium shot from behind Tom, the camera slowly pushing in on Rosie.
            |LIGHT | Torchlight | The only light is the torch, throwing long shadows on the round wall.
            |SOUND | Wind and hinges | The door creaks and wind howls outside.
            """.trimMargin()
        )
        // Counted, it keeps to it better
        if (timed) append(
            if (clips == 1) "\n\nWrite only this one scene, SCENE 1, and stop after it."
            else "\n\nNumber the scenes: SCENE 1 | ..., SCENE 2 | ..., up to SCENE $clips, which has the end of this part of the story: \"${StoryText.sentences(part.replace(Regex("\\s+"), " ")).last()}\" Go no further than that, and stop after SCENE $clips."
        )
    }

    /** Fewer words of the story than this to a clip, and there's time to spare */
    private const val SLOW_WORDS = 18

    private const val TIMED_RULE = "- A scene lasts 8 seconds. That is enough for two ACTION lines, each one simple thing somebody does in at most 15 words, or for one ACTION line and one SAYS line of at most 12 words. Never put more in a scene. Where people say more than there is time for, keep the sentences that matter most and leave out the others."

    private fun counted(scenes: Int): String = if (scenes == 1) "1 scene" else "$scenes scenes"

    private val sections = mapOf("CAMERA" to "Camera", "LIGHT" to "Lighting", "LIGHTING" to "Lighting", "SOUND" to "Sound", "SOUNDS" to "Sound")

    private val nobody = setOf("crowd", "people", "everyone", "everybody", "nobody", "others", "other", "all", "both", "narrator", "voice", "voiceover", "family", "group", "no", "someone", "man", "woman", "camera")

    private val aName = Regex("\\p{Lu}[\\p{L}'’-]+(?: \\p{Lu}[\\p{L}'’-]+)?")

    private class Draft(val title: String) {
        val who = LinkedHashSet<String>()
        var place: Card? = null
        val beats = mutableListOf<Card>()
        val how = mutableListOf<Card>()

        /** What happens and is said in it, see [telling] */
        var told = emptySet<String>()

        /** Whether that's only what the scene before told already */
        var again = false
    }

    /** The scenes laid out from a chapter, and the story with whoever and wherever turned out to be in it besides. */
    class Plan(val story: Story, val scenes: List<Scene>)

    /** Whether [answer] has scenes in it at all. */
    fun hasScenes(answer: String): Boolean = lines(answer).let { all -> all.any { it[0] == "SCENE" } && all.any { it[0] == "ACTION" || it[0] == "SAYS" } }

    /**
     * The [answers] about the pieces of a chapter of [story], in order, as its scenes.
     *
     * @param texts Those pieces: where people talk in one, only what they say there is said
     * @param actor The library's card of a person, by their id
     */
    fun readScenes(story: Story, answers: List<String>, texts: List<String>, actor: (String) -> Card?, newId: () -> String): Plan {
        var cast = story.cast
        val places = story.places.toMutableList()
        val drafts = mutableListOf<Draft>()

        /** The place of that name, or the first known one of "Doorstep / Kitchen" or "Kitchen: a small room" */
        fun place(name: String): Card? = (listOf(name) + name.split('/', ':')).firstNotNullOfOrNull { one -> key(one).let { k -> places.firstOrNull { key(it.name) == k } } }

        /** Whether [text] is only the names of [names] */
        fun onlyNames(text: String, names: List<Character>): Boolean = names.isNotEmpty() && names.flatMap { it.names }.sortedByDescending { it.length }
            .fold(text) { t, n -> t.replace(Regex("(?<![\\p{L}\\d])${Regex.escape(n)}(?![\\p{L}\\d])", RegexOption.IGNORE_CASE), "") }
            .replace(Regex("\\b(?:and|the|both|with)\\b"), "").none(Char::isLetter)

        /** The characters named in [text], in the order they're named: the longest names first, so Anna Reed isn't Anna too */
        fun named(text: String): List<Character> {
            var left = text
            val at = mutableListOf<Pair<Int, Character>>()
            cast.flatMap { c -> c.names.map { it to c } }.sortedByDescending { it.first.length }.forEach { (name, c) ->
                val names = Regex("(?<![\\p{L}\\d])${Regex.escape(name)}(?![\\p{L}\\d])", if (name.length < 3) emptySet() else setOf(RegexOption.IGNORE_CASE))
                names.findAll(left).forEach { at += it.range.first to c }
                left = names.replace(left) { " ".repeat(it.value.length) }
            }
            return at.sortedBy { it.first }.map { it.second }.distinctBy { it.id }
        }

        /** The same, with those who aren't in the cast yet: anybody with a name, and whoever [speaks]. */
        fun everyone(text: String, speaks: Boolean = false): List<Character> {
            val left = cast.flatMap { it.names }.sortedByDescending { it.length }.fold(text) { t, n -> t.replace(Regex("(?<![\\p{L}\\d])${Regex.escape(n)}(?![\\p{L}\\d])", RegexOption.IGNORE_CASE), ",") }
            left.split(Regex("[,;&/()]|\\band\\b")).map { it.trim(' ', '.', '"') }.forEach { name ->
                val words = name.split(' ')
                val named = Regex("\\p{Lu}[\\p{L}.'’-]*(?: \\p{Lu}[\\p{L}.'’-]*){0,2}").matches(name)
                if (words.size <= 4 && name.any(Char::isLetter) && (named || speaks) && !none(name) && words.none { it.lowercase() in nobody }) cast = meet(cast, stranger(name))
            }
            return named(text)
        }

        /** The parts of a line, with whoever does the next thing apart from what's done before: "hums; Ben | comes in" is "hums | Ben | comes in". */
        fun apart(parts: List<String>): List<String> = parts.flatMapIndexed { i, part ->
            if (i == 0 || part.first() in OPENING) return@flatMapIndexed listOf(part)
            val done = mutableListOf<String>()
            var rest = part
            // Another one's turn within what's told of the first: "hums; Ben comes in"
            while (true) {
                val turn = Regex("[;,]\\s*(?:and |then |while )*").findAll(rest).firstOrNull { m ->
                    val next = rest.substring(m.range.last + 1)
                    // After a comma, only where they do something: not in "looks at Anna, Ben and Tom"
                    if (m.value.startsWith(",")) return@firstOrNull cast.any { c -> c.names.any { Regex("^(?:the )?${Regex.escape(it)} [a-z]{2,}s(?![\\p{L}'’])").containsMatchIn(next) } }
                    cast.any { c -> c.names.any { Regex("^(?:the )?${Regex.escape(it)}(?![\\p{L}\\d'’])", RegexOption.IGNORE_CASE).containsMatchIn(next) } } || i < parts.lastIndex && aName.matches(next)
                } ?: break
                done += rest.substring(0, turn.range.first)
                rest = rest.substring(turn.range.last + 1)
            }
            // Or only their name, with a comma or a full stop before it
            if (i < parts.lastIndex) Regex("[.,]\\s*(?:and |then |while )*|\\s+(?:and|then|while) ").findAll(rest).firstOrNull { m ->
                val next = rest.substring(m.range.last + 1)
                m.range.first > 0 && next.any(Char::isLetter) && (onlyNames(next, named(next)) && !onlyNames(rest, named(rest)))
            }?.let { m ->
                done += rest.substring(0, m.range.first)
                rest = rest.substring(m.range.last + 1)
            }
            (done + rest).map { it.trim() }.filter { it.any(Char::isLetterOrDigit) }
        }

        /** Something [by] do; [who] is what they were called when they're nobody of the cast */
        fun act(scene: Draft, by: List<Character>, what: String, who: String) {
            // A name again before the verb
            val text = by.flatMap { it.names }.sortedByDescending { it.length }.fold(what) { t, n -> t.replaceFirst(Regex("^(?:the )?${Regex.escape(n)}(?![\\p{L}\\d])[,:]? (?:and )?", RegexOption.IGNORE_CASE), "") }
                .replaceFirst(Regex("^(?:they|she|he|it|both) ", RegexOption.IGNORE_CASE), "").trim('"', ' ')
            if (text.none(Char::isLetter)) return
            val seen = by.filter { !it.out }.map { it.id }
            scene.who += seen
            val words = "${Card.SUBJECT} ${lower(text)}"
            scene.beats += if (seen.isEmpty()) Card(newId(), "Actions", Card.nameFor(text), if (none(who)) text else "$who ${lower(text)}")
            else Card(newId(), "Actions", Card.nameFor(text), words, plural = if (seen.size > 1) words else "", pair = seen.size == 2, by = seen)
        }

        answers.forEachIndexed { n, answer ->
            val text = texts.getOrElse(n) { "" }
            // Where people talk elsewhere in the story, nobody does in a piece without any speech
            val spoken = (StoryText.spoken(text) ?: if (StoryText.spoken(story.text) != null) emptyList() else null)?.flatMap(::pairs)?.toSet()

            /** What [one] says, if the story has it */
            fun say(scene: Draft, one: Character, line: String) {
                // "(growls softly)", "(silence)"
                if (line.trim().let { it.startsWith("(") && it.endsWith(")") }) return
                val words = quoted(line)
                val by = listOfNotNull(one.takeIf { !it.out }?.id)
                scene.who += by
                if (words.any(Char::isLetterOrDigit) && (if (spoken != null) isSaid(words, spoken) else !isDone(line))) {
                    scene.beats += Card(newId(), "Dialogue", Card.nameFor(words), words, by = by)
                } else if (isDone(line)) {
                    // What they do, where only what they say belongs
                    act(scene, listOf(one), line, "")
                }
            }

            // Each answer begins with a scene, but whoever is new may come first
            var scene: Draft? = null
            for (parts in lines(answer)) {
                val label = parts[0]
                val last = parts.last()
                if (label == "SCENE") {
                    scene = Draft(parts.getOrElse(1) { "" }.takeIf { it.any(Char::isLetter) }.orEmpty().trimEnd('.'))
                    drafts += scene
                    continue
                }
                if (parts.size < 2 || none(last)) continue
                when (label) {
                    "PERSON" -> cast = readCast(parts.joinToString(" | "), newId).cast.fold(cast) { all, one -> meet(all, one) }
                    "WHO" -> scene?.who?.addAll(everyone(parts.drop(1).joinToString(", ")).map { it.id })
                    "PLACE" -> scene?.place = place(parts[1]) ?: Card(newId(), "Scene", name(parts), last).also { places += it }
                    "ACTION" -> if (scene != null) {
                        val alone = apart(parts).size == 3
                        val names = if (parts.size >= 3 && parts[1].split(' ').size <= if (parts.size == 3) 6 else 2) everyone(parts[1]) else named(parts[1])
                        if (parts.size == 3 && alone && (names.isEmpty() || onlyNames(parts[1], names))) act(scene, names, last, parts[1]) else {
                            // Several things in one line, by one after another: "Anna | runs in | shuts the door | Tom | waves"
                            var by = emptyList<Character>()
                            val told = apart(parts).drop(1).filterNot(::none).onEach { if (aName.matches(it) && it != parts[1]) everyone(it) }
                            told.forEachIndexed { i, what ->
                                // Speech among it: "Tom | wipes his face | says | "Hello.""
                                if (what.first() in OPENING) {
                                    if (by.isNotEmpty()) say(scene, by.first(), what)
                                    return@forEachIndexed
                                }
                                if (speaks.matches(what) && told.getOrNull(i + 1)?.first()?.let { it in OPENING } == true) return@forEachIndexed
                                val all = named(what)
                                val start = cast.filter { c -> c.names.any { Regex("^(?:the )?${Regex.escape(it)}(?![\\p{L}\\d])", RegexOption.IGNORE_CASE).containsMatchIn(what) } }
                                by = if (onlyNames(what, all)) all else start.take(1).ifEmpty { by }
                                if (!onlyNames(what, all)) act(scene, by, what, "")
                            }
                        }
                    }
                    "SAYS" -> if (scene != null && parts.size >= 3) {
                        var by = everyone(parts[1], speaks = true).firstOrNull()
                        val said = apart(parts).drop(2)
                        // By one after another: "Anna | Hello! | Ben | Hi!"
                        if (said.dropLast(1).none { onlyNames(it, named(it)) }) by?.let { say(scene, it, last) }
                        else said.forEach { words -> if (onlyNames(words, named(words))) by = named(words).first() else by?.let { say(scene, it, words) } }
                    }
                    else -> sections[label]?.let { section -> scene?.how?.let { how -> if (how.none { it.section == section }) how += Card(newId(), section, name(parts), if (parts.size > 3) parts.drop(1).joinToString(", ") else last) } }
                }
            }
        }

        // What was already told in the scene before isn't told again
        drafts.forEachIndexed { i, draft ->
            val before = if (i == 0) emptySet() else drafts[i - 1].told
            unsaid(draft.beats, newId)
            draft.told = draft.beats.map(::telling).toSet()
            draft.again = draft.beats.isNotEmpty() && draft.told.all { it in before }
            draft.beats.removeAll { telling(it) in before }
        }

        val people = cast.associate { c -> c.id to c.card(c.personId?.let(actor)) }
        val clothes = cast.map(story::dressed).filter { it.clothes.isNotBlank() }.associate { c -> c.id to clothes(c, newId) }
        // A scene in which nothing is said of the place goes on where the last one was
        var place: Card? = null
        var carriedOn = 0
        drafts.forEach { draft ->
            place = draft.place ?: place
            draft.place = place
        }
        val timed = story.seconds > 0
        val pieces = drafts.filterNot { it.again || it.beats.isEmpty() && it.how.isEmpty() }.flatMap { draft ->
            val split = if (timed) SceneTime.split(draft.beats, newId, FilmLength.LONG.toFloat(), FilmLength.CROWDED) else SceneTime.split(draft.beats, newId)
            split.ifEmpty { listOf(emptyList()) }.map { FilmLength.Piece(listOf(draft), it) }
        }.let { all -> if (timed) FilmLength.fit(all, FilmLength.clips(story.seconds)) { a, b -> a.place?.id == b.place?.id } else all }
        val lengths = if (timed) FilmLength.each(story.seconds, pieces.map { SceneTime.needed(it.beats) }) else pieces.map { SceneTime.seconds(it.beats) }
        place = null
        val scenes = pieces.mapIndexed { i, piece ->
            val who = piece.of.flatMap { it.who }.distinct().filter { id -> cast.none { it.id == id && it.out } }
            val here = piece.of.first().place
            carriedOn = if (here != null && here.id != place?.id) 0 else carriedOn + 1
            place = here
            val how = piece.of.flatMap { it.how }.distinctBy { it.section }
            val cards = who.mapNotNull(people::get) + who.mapNotNull(clothes::get) + listOfNotNull(here, story.period) + piece.beats + how + listOfNotNull(story.style)
            val fresh = carriedOn == MOST_CARRIED_ON
            if (fresh) carriedOn = 0
            val title = piece.of.map { it.title }.filter { it.isNotEmpty() }.distinct().joinToString("; ")
            Scene(newId(), Board(cards), seconds = lengths[i], link = if (fresh) SceneLink.NEW_SHOT else SceneLink.AUTO, title = title)
        }
        return Plan(story.copy(cast = cast, places = places), scenes)
    }

    private fun plain(text: String): List<String> = text.lowercase().replace("’", "").replace("'", "").split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    /** The words of [text], alone and each with the one after it. */
    private fun pairs(text: String): Set<String> = plain(text).let { words -> words.toSet() + words.zipWithNext { a, b -> "$a $b" } }

    private fun telling(card: Card): String = "${card.by} ${plain(card.text).joinToString(" ")}"

    /** The marks speech begins with */
    private const val OPENING = "\"“„«"

    /** Only that somebody speaks */
    private val speaks = Regex("(?:then )?(?:says?|asks?|shouts?|repl(?:y|ies)|answers?|whispers?|yells?|tells?|calls?|mutters?)(?: \\S+){0,4}[:,]?", RegexOption.IGNORE_CASE)

    private val saying = Regex("(?:^|,? and |, )(?:then )?(?:says?|asks?|shouts?|replies|answers|whispers?|yells|tells|calls|mutters)\\b(.*)$", RegexOption.IGNORE_CASE)

    /** A word for speaking anywhere in a sentence of the story */
    private val speaking = Regex("\\b(?:sa(?:y|ys|id)|ask(?:s|ed)?|shout(?:s|ed)?|repl(?:y|ies|ied)|answer(?:s|ed)?|whisper(?:s|ed)?|yell(?:s|ed)?|t(?:ell|ells|old)|call(?:s|ed)?|mutter(?:s|ed)?|cr(?:ies|ied))\\b", RegexOption.IGNORE_CASE)

    /** Telling that something is said, without the words */
    private val reported = Regex("^(?:urges?|asks?|tells?|explains?|warns?|begs?|orders?|demands?|reminds?|insists?|suggests?|announces?|admits?|apologi[sz]es?|claims?|confesses|encourages?|informs?|says?|replies|answers?|declares?|complains?|identifies|introduces?|questions?|instructs?|assures?)\\b", RegexOption.IGNORE_CASE)

    private val notDone = setOf("yes", "this", "his", "its", "is", "was", "as", "us", "thanks", "always", "perhaps", "sometimes", "has", "does", "ours", "yours", "theirs", "hers", "cheers", "besides", "congratulations", "let's", "it's", "that's", "what's", "who's", "where's", "here's", "there's", "he's", "she's")

    /** Whether [line] reads as something somebody does: "hums softly" */
    private fun isDone(line: String): Boolean {
        if (line.trim().first() in OPENING) return false
        val words = line.trim().lowercase().replace("’", "'").split(Regex("\\s+"))
        val verb = words.first()
        return words.size > 1 && line.trim().first().isLowerCase() && Regex("[a-z-]{2,}s").matches(verb) && !verb.endsWith("ss") && verb !in notDone
    }

    private val goesOn = Regex(",? (?=(?:while|as|and|with|before|then) )")

    /**
     * Leaves out of what people do the words they say, which would be said twice, or that they say something at all where
     * the words are there as speech. Words that are only there become speech.
     */
    private fun unsaid(beats: MutableList<Card>, newId: () -> String) {
        // "says "Stay low" and points"
        for (i in beats.indices.reversed()) {
            val card = beats[i]
            if (card.section != "Actions") continue
            val m = Regex("[,:]?\\s*[\"“„«]([^\"“”„»]+)[\"”“»]").find(card.text) ?: continue
            if (!speaking.containsMatchIn(card.text.substring(0, m.range.first))) continue
            val words = m.groupValues[1].trim().trimEnd(',')
            if (card.by.size == 1 && beats.none { it.section == "Dialogue" && isSaid(words, pairs(it.text)) }) beats.add(i + 1, Card(newId(), "Dialogue", Card.nameFor(words), words, by = card.by))
            beats[i] = card.told(card.text.removeRange(m.range).trim())
        }
        val speech = beats.filter { it.section == "Dialogue" }
        val said = speech.flatMap { pairs(it.text) }.toSet()
        if (said.isEmpty()) return
        beats.replaceAll { card ->
            if (card.section != "Actions") return@replaceAll card
            val text = card.text.removePrefix("${Card.SUBJECT} ")
            fun left(words: String) = card.told(if (words.isEmpty() || card.text == text) words else "${Card.SUBJECT} $words")
            saying.find(text)?.let { found ->
                val words = found.groupValues[1]
                if (words.isBlank() || isSaid(words, said)) return@replaceAll left(text.take(found.range.first).trim())
                // Only the words go: "whispers Stay low while pointing to the left"
                goesOn.findAll(words).toList().asReversed().firstOrNull { words.take(it.range.first).any(Char::isLetter) && isSaid(words.take(it.range.first), said) }?.let { on ->
                    return@replaceAll left(text.take(found.groups[1]!!.range.first).trim() + " " + words.substring(on.range.last + 1))
                }
            }
            // "urges Ben to wait", and then says so
            if (reported.containsMatchIn(text) && speech.any { it.by.isNotEmpty() && it.by == card.by }) {
                val next = Regex(",? and (?:then )?(?=[a-z]+s\\b)").find(text)
                if (next != null) return@replaceAll left(text.substring(next.range.last + 1))
                if (!goesOn.containsMatchIn(text)) return@replaceAll left("")
            }
            card
        }
        beats.removeAll { it.text.isEmpty() || it.text == Card.SUBJECT }
    }

    /** This action in other [words]. */
    private fun Card.told(words: String): Card = copy(name = Card.nameFor(words.removePrefix("${Card.SUBJECT} ")), text = words, plural = if (plural.isEmpty()) "" else words)

    /** Whether [line] is said in the story, give or take a word, and not made up. */
    private fun isSaid(line: String, spoken: Set<String>): Boolean {
        val words = plain(line)
        val found = if (words.size < 2) words else words.zipWithNext { a, b -> "$a $b" }
        return found.count { it in spoken } * 2 >= found.size
    }

    /** Only what's said of [line]: "It is," said the Hatter, "the same" has more than that. */
    private fun quoted(line: String): String {
        val marks = charArrayOf('"', '“', '”', '«', '»', '„', ' ')
        val pieces = if (line.trim().firstOrNull() in setOf('"', '“', '„', '«')) Regex("[\"“„«]([^\"“”„»]+)[\"”“»]").findAll(line).map { it.groupValues[1].trim() }.toList() else emptyList()
        return (if (pieces.isEmpty()) line else pieces.joinToString(" ")).trim(*marks).let { if (it.endsWith(',')) it.dropLast(1) + "." else it }
    }

    /** What [character] wears, as a card. */
    fun clothes(character: Character, newId: () -> String): Card {
        val worn = character.clothes.trim().trimEnd('.').replaceFirst(Regex("^(?:(?:she|he|they|it) )?(?:is |are )?(?:wears|wear|wearing) ", RegexOption.IGNORE_CASE), "")
        return Card(newId(), "People", Card.nameFor(worn), "${Card.SUBJECT} wears ${lower(worn)}", by = listOf(character.id))
    }

    /** [text] to go on in a sentence. */
    private fun lower(text: String): String =
        if (text.length > 1 && text[0].isUpperCase() && text[1].isLowerCase()) text.replaceFirstChar { it.lowercase() } else text
}

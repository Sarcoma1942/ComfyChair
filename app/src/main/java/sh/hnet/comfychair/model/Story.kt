package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * Somebody in a story, to be played by a person of the library.
 *
 * @param look What they look like, for when nobody plays them
 * @param clothes What they wear; empty when it doesn't matter
 * @param aliases The other names the story has for them
 * @param personId Who plays them
 * @param out Left out of the film
 * @param read The clothes the model gave them when it read the story
 */
data class Character(
    val id: String,
    val name: String,
    val sex: Sex = Sex.UNSET,
    val look: String = "",
    val clothes: String = "",
    val aliases: List<String> = emptyList(),
    val personId: String? = null,
    val out: Boolean = false,
    val read: String = ""
) {
    /** All they're called */
    val names: List<String> get() = (listOf(name) + aliases).map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

    /** Them on a board, under the same id in every scene, so whoever plays them can change. [actor] is that person's card. */
    fun card(actor: Card?): Card = (actor ?: Card(id, "People", name, look.trim().trimEnd('.'), kind = CardKind.PERSON, sex = sex)).copy(id = id, roles = names)

    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("sex", sex.name).put("look", look).put("clothes", clothes)
        .put("aliases", JSONArray(aliases)).put("out", out).put("read", read).apply { personId?.let { put("personId", it) } }

    companion object {
        fun fromJson(o: JSONObject): Character? = Character(
            id = o.optString("id").ifEmpty { return null },
            name = o.optString("name"),
            sex = Sex.of(o.optString("sex")),
            look = o.optString("look"),
            clothes = o.optString("clothes"),
            aliases = o.optJSONArray("aliases")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(),
            personId = o.optString("personId").ifEmpty { null },
            out = o.optBoolean("out"),
            read = o.optString("read")
        )
    }
}

/**
 * A piece of a story, small enough for the model to take in at once, and what it made of it.
 *
 * @param clips How many clips it's to be told in; 0 when it takes as many as it needs
 */
data class StoryPart(val text: String, val answer: String? = null, val clips: Int = 0) {
    fun toJson(): JSONObject = JSONObject().put("text", text).put("clips", clips).apply { answer?.let { put("answer", it) } }

    companion object {
        fun fromJson(o: JSONObject) = StoryPart(o.optString("text"), o.optString("answer").ifEmpty { null }, o.optInt("clips"))
    }
}

/**
 * A chapter, which becomes a storyboard of its own.
 *
 * @param title Its heading; empty when the story has none
 * @param parts What it's laid out from, a piece at a time; empty until that has begun
 * @param boardId The storyboard, once laid out
 */
data class Chapter(val id: String, val title: String, val text: String, val parts: List<StoryPart> = emptyList(), val boardId: String? = null) {
    /** Being laid out, or left half way */
    val begun: Boolean get() = parts.isNotEmpty()

    fun toJson(): JSONObject = JSONObject().put("id", id).put("title", title).put("text", text)
        .put("parts", JSONArray().apply { parts.forEach { put(it.toJson()) } }).apply { boardId?.let { put("boardId", it) } }

    companion object {
        fun fromJson(o: JSONObject): Chapter? = Chapter(
            id = o.optString("id").ifEmpty { return null },
            title = o.optString("title"),
            text = o.optString("text"),
            parts = o.objects("parts").map(StoryPart::fromJson),
            boardId = o.optString("boardId").ifEmpty { null }
        )
    }
}

/**
 * A story to be acted out.
 *
 * @param highlights Only its most telling moments are filmed, not every one
 * @param reading What's read to find who's in it and where it plays
 * @param cast Who's in it
 * @param places Where it plays, as cards every scene there shares
 * @param style The look of the whole film
 * @param period The time it's set in; null for no time in particular
 * @param loras The LoRAs all of its scenes are made with
 * @param idea The idea it was written from here
 * @param before What it was before it was written or changed from here
 * @param periodRead What the model said that is, when it read the story
 * @param seconds How long the whole film is to be; 0 for as long as the story needs, chapter by chapter
 */
data class Story(
    val id: String,
    val title: String = "",
    val text: String = "",
    val highlights: Boolean = false,
    val reading: List<StoryPart> = emptyList(),
    val cast: List<Character> = emptyList(),
    val places: List<Card> = emptyList(),
    val style: Card? = null,
    val chapters: List<Chapter> = emptyList(),
    val seconds: Int = 0,
    val period: Card? = null,
    val periodRead: String = "",
    val idea: String = "",
    val before: String = "",
    val loras: List<LoraSelection> = emptyList()
) {
    /** The user chose the time themselves, or that there's none */
    private val ownPeriod: Boolean get() = period?.text.orEmpty() != periodRead

    /** [character] in what they wear: clothes the model thought of for another time give way to the time chosen. */
    fun dressed(character: Character): Character =
        if (period != null && ownPeriod && character.clothes == character.read) character.copy(clothes = "") else character

    /** Read again: with [found], unless the user chose the time. */
    fun withTime(found: Card?): Story = if (ownPeriod) copy(periodRead = found?.text.orEmpty()) else copy(period = found, periodRead = found?.text.orEmpty())


    /** It has been read to the end */
    val isRead: Boolean get() = reading.isNotEmpty() && reading.all { it.answer != null }

    fun character(id: String): Character? = cast.firstOrNull { it.id == id }

    fun with(characterId: String, change: (Character) -> Character): Story = copy(cast = cast.map { if (it.id == characterId) change(it) else it })

    fun withChapter(chapterId: String, change: (Chapter) -> Chapter): Story = copy(chapters = chapters.map { if (it.id == chapterId) change(it) else it })

    /** [personId] plays the character [id]; whoever they played before is free again. */
    fun play(id: String, personId: String?): Story = copy(cast = cast.map {
        when {
            it.id == id -> it.copy(personId = personId, out = false)
            personId != null && it.personId == personId -> it.copy(personId = null)
            else -> it
        }
    })

    /** The character [id] turns out to be [into] under another name. */
    fun same(id: String, into: String): Story {
        val one = character(id) ?: return this
        val other = character(into) ?: return this
        if (one.id == other.id) return this
        val both = other.copy(
            sex = if (other.sex == Sex.UNSET) one.sex else other.sex,
            look = other.look.ifBlank { one.look },
            clothes = other.clothes.ifBlank { one.clothes },
            read = if (other.clothes.isBlank()) one.read else other.read,
            aliases = (other.names + one.names).drop(1).distinctBy { it.lowercase() },
            personId = other.personId ?: one.personId
        )
        return copy(cast = cast.filter { it.id != id }.map { if (it.id == into) both else it })
    }

    fun toJson(): JSONObject = JSONObject().put("id", id).put("title", title).put("text", text).put("highlights", highlights).put("seconds", seconds)
        .put("reading", JSONArray().apply { reading.forEach { put(it.toJson()) } })
        .put("cast", JSONArray().apply { cast.forEach { put(it.toJson()) } })
        .put("places", Card.listToJson(places))
        .put("chapters", JSONArray().apply { chapters.forEach { put(it.toJson()) } })
        .put("periodRead", periodRead).put("idea", idea).put("before", before)
        .apply {
            style?.let { put("style", it.toJson()) }
            period?.let { put("period", it.toJson()) }
            if (loras.isNotEmpty()) put("loras", LoraSelection.toJsonString(loras))
        }

    companion object {
        fun fromJson(o: JSONObject): Story? = Story(
            id = o.optString("id").ifEmpty { return null },
            title = o.optString("title"),
            text = o.optString("text"),
            highlights = o.optBoolean("highlights"),
            seconds = o.optInt("seconds"),
            reading = o.objects("reading").map(StoryPart::fromJson),
            cast = o.objects("cast").mapNotNull(Character::fromJson),
            places = Card.listFromJson(o.optJSONArray("places")),
            style = o.optJSONObject("style")?.let(Card::fromJson),
            period = o.optJSONObject("period")?.let(Card::fromJson),
            periodRead = o.optString("periodRead"),
            idea = o.optString("idea"),
            before = o.optString("before"),
            loras = LoraSelection.fromJsonString(o.optString("loras")),
            chapters = o.objects("chapters").mapNotNull(Chapter::fromJson)
        )
    }
}

private fun JSONObject.objects(key: String): List<JSONObject> =
    optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()

/** Takes a story's text apart: into chapters, and those into pieces the model can take in. */
object StoryText {
    /** About as much as it reads at once to find who's in it */
    private const val READING_WORDS = 1500
    /** A chapter much longer than this is made into several */
    private const val CHAPTER_WORDS = 1200
    /** What it lays out at once: every moment of it, or its highlights */
    private const val MOMENTS_WORDS = 160
    private const val HIGHLIGHTS_WORDS = 1200
    /** The words told in one scene when every moment is filmed */
    const val WORDS_A_SCENE = 30
    /** The words a highlight stands for */
    const val WORDS_A_HIGHLIGHT = 220
    /** What it's told of the part before */
    private const val BEFORE_WORDS = 40

    private val word = Regex("[\\p{L}\\p{N}]+(?:['’-][\\p{L}\\p{N}]+)*")

    fun words(text: String): Int = word.findAll(text).count()

    /** Whether the file [bytes] are text, and that text. */
    fun decode(bytes: ByteArray): String? {
        val text = when {
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> String(bytes, Charsets.UTF_16LE)
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> String(bytes, Charsets.UTF_16BE)
            else -> String(bytes, Charsets.UTF_8).let { utf ->
                // Windows Notepad's older files
                if ('\uFFFD' in utf) String(bytes, charset("windows-1252")) else utf
            }
        }.removePrefix("\uFEFF")
        // A Word file or a picture
        return text.takeIf { '\u0000' !in it && it.isNotBlank() }
    }

    /** [text] without what's left of how it was laid out: its paragraphs with an empty line between them. */
    fun clean(text: String): String {
        val lines = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').replace('\u00A0', ' ').replace("\u200B", "").replace("\u00AD", "")
            .lines().map { it.trim() }
        // Lines broken at a width, with empty ones or none between paragraphs, are put together again
        val blocks = mutableListOf<MutableList<String>>(mutableListOf())
        lines.forEach { if (it.isEmpty()) blocks += mutableListOf<String>() else blocks.last() += it }
        return blocks.filter { it.isNotEmpty() }.flatMap { block ->
            val body = block.dropLast(1)
            val wrapped = body.isNotEmpty() && body.all { it.length in 45..100 } && body.maxOf { it.length } - body.minOf { it.length } < 30 && body.count { it.last() in ".!?\"”" } * 2 <= body.size
            if (!wrapped) block else listOf(block.reduce { all, line -> if (all.endsWith('-') && all.length > 1 && all[all.length - 2].isLetter()) all.dropLast(1) + line else "$all $line" })
        }.joinToString("\n\n")
    }

    fun paragraphs(text: String): List<String> = text.split(Regex("\\n\\s*\\n|\\n")).map { it.trim() }.filter { it.isNotEmpty() }

    private val heading = Regex(
        "^(?:#{1,3}\\s+\\S.*|[*_]*(?:chapter|part|book|act|kapitel|teil|chapitre|partie|cap[ií]tulo|parte|rozdzia[łl]|cz[eę][sś][cć])\\s+(?:\\d+|[ivxlc]+|[a-zà-ž]+(?:[- ][a-zà-ž]+)?)(?:\\s*[.:–—-].*)?[*_]*|[*_]*(?:prologue|epilogue|prolog|epilog|épilogue|prólogo|epílogo)\\b.{0,60}|第.{1,6}章.*)$",
        RegexOption.IGNORE_CASE
    )

    /** A line that only parts what's before it from what's after. */
    private val divider = Regex("^(?:[*#~=_•·◆—–-]\\s*){1,}$")

    /** A chapter that only has its number */
    private val number = Regex("^(?:[IVXLC]{1,7}|\\d{1,3})\\.?$")

    private fun isHeading(line: String): Boolean = number.matches(line) || line.length <= 80 && heading.matches(line) && (line.startsWith("#") || line.last() !in ",;\"”" && !(line.last() == '.' && words(line) > 4))

    /**
     * The chapters of [text] as they're headed, title and words; without headings it's cut where it's divided, or
     * between paragraphs, and long ones are made into several.
     */
    fun chapters(text: String): List<Pair<String, String>> {
        val found = mutableListOf<Pair<String, MutableList<String>>>("" to mutableListOf())
        paragraphs(text).forEach { line ->
            if (isHeading(line)) found += line.trim('#', '*', '_', ' ') to mutableListOf() else found.last().second += line
        }
        // A heading with nothing under it (Part One, Chapter 1) goes with the next, and a title before the first one with nobody
        val told = mutableListOf<Pair<String, List<String>>>()
        var over = ""
        found.forEachIndexed { i, (title, lines) ->
            val body = lines.filterNot(divider::matches)
            when {
                body.isEmpty() -> if (i > 0) over = title
                i == 0 && found.size > 1 && body.sumOf(::words) < 25 -> Unit
                else -> {
                    told += listOf(over, title).filter { it.isNotEmpty() }.joinToString(": ") to lines.dropWhile(divider::matches).dropLastWhile(divider::matches)
                    over = ""
                }
            }
        }
        return told.flatMap { (title, lines) ->
            val pieces = group(lines, CHAPTER_WORDS)
            pieces.mapIndexed { i, piece ->
                (if (pieces.size == 1 || title.isEmpty()) title else "$title (${i + 1})") to piece.filterNot(divider::matches).joinToString("\n\n")
            }
        }
    }

    /** [lines] in groups of about [most] words, cut at a divider when there's one near the end. */
    private fun group(lines: List<String>, most: Int): List<List<String>> {
        val total = lines.sumOf(::words)
        if (total <= most * 5 / 4) return listOf(lines)
        // All about as long, so there's no short end
        val size = total / Math.ceil(total / most.toDouble()).toInt()
        val groups = mutableListOf<MutableList<String>>(mutableListOf())
        var count = 0
        var left = total
        lines.flatMap { if (words(it) > size) sentences(it, size) else listOf(it) }.forEach { line ->
            val n = words(line)
            val here = groups.last()
            val full = count + n / 2 > size || (divider.matches(line) && count > size * 2 / 3)
            if (here.isNotEmpty() && full && left > size / 3) {
                groups += mutableListOf<String>()
                count = 0
            }
            groups.last() += line
            count += n
            left -= n
        }
        return groups
    }

    /** Sentences, the marks after them included. */
    fun sentences(text: String): List<String> =
        text.split(Regex("(?<=[.!?…][\"”’')]{0,2})\\s+(?=[\"“‘'(]?[\\p{Lu}\\p{N}])")).map { it.trim() }.filter { it.isNotEmpty() }

    /** The sentences of [text] together in pieces of up to [most] words, one that's longer cut between its words. */
    fun sentences(text: String, most: Int): List<String> {
        val pieces = mutableListOf<String>()
        sentences(text).flatMap { s -> if (words(s) <= most) listOf(s) else s.split(Regex("\\s+")).chunked(most).map { it.joinToString(" ") } }.forEach { s ->
            if (pieces.isNotEmpty() && words(pieces.last()) + words(s) <= most) pieces[pieces.lastIndex] += " $s" else pieces += s
        }
        return pieces
    }

    /** The pieces a story is read in to find who's in it. */
    fun reading(text: String): List<String> = group(paragraphs(text).filterNot(divider::matches), READING_WORDS).map { it.joinToString("\n\n") }

    /** The pieces a chapter is laid out in. */
    fun parts(text: String, highlights: Boolean): List<String> =
        pieces(text, if (highlights) HIGHLIGHTS_WORDS else MOMENTS_WORDS)

    /** [text] in pieces of about [most] words. */
    fun pieces(text: String, most: Int): List<String> = group(paragraphs(text), most).map { it.joinToString("\n\n") }

    /** The whole of [text] without its headings. */
    fun whole(text: String): String = chapters(text).joinToString("\n\n") { it.second }

    /** The end of [text], to be told what came before. */
    fun ending(text: String): String {
        val last = ArrayDeque<String>()
        for (s in sentences(text.replace(Regex("\\s+"), " ")).reversed()) {
            if (last.isNotEmpty() && last.sumOf(::words) + words(s) > BEFORE_WORDS) break
            last.addFirst(s)
        }
        return last.joinToString(" ")
    }

    /** The start of [text], to be told what comes after. */
    fun beginning(text: String): String = sentences(text.replace(Regex("\\s+"), " "), BEFORE_WORDS).firstOrNull().orEmpty()

    /**
     * What's said aloud in [text], by the marks around it; null when nobody seems to talk. Some write 'like this', which
     * is told from an apostrophe by how it ends.
     */
    fun spoken(text: String): List<String>? {
        val double = Regex("[“\"«„]([^”\"»“\\n]+)(?:[”\"»“]|\\n|$)").findAll(text).map { it.groupValues[1] }.toList()
        val single = Regex("(?<![\\p{L}\\p{N}])['‘](.+?[,.!?…—-])['’](?![\\p{L}\\p{N}])", RegexOption.DOT_MATCHES_ALL).findAll(text).map { it.groupValues[1] }.toList()
        // Where 'this' is speech, "that" is only something quoted in it
        return (if (single.size >= double.size) double + single else double).ifEmpty { null }
    }

    private const val NAME = "((?:(?:Mr|Mrs|Ms|Miss|Dr|Sir|Lady|Lord|Uncle|Aunt|Auntie|Old|Little|Captain|Father|Sister)\\.? )?\\p{Lu}[\\p{Ll}'’-]+(?: \\p{Lu}[\\p{Ll}'’-]+)?)"
    private const val SAID = "(?:said|says|asked|asks|shouted|shouts|replied|replies|whispered|whispers|cried|cries|yelled|yells|answered|answers|muttered|mutters|called|calls|laughed|laughs|sighed|sighs|screamed|screams)"
    private val speaker = Regex("[,.!?…][”\"'’»] $SAID $NAME|[”\"'’»] $NAME $SAID\\b|\\b((?:Mr|Mrs|Miss|Dr|Uncle|Aunt|Auntie)\\.? \\p{Lu}[\\p{Ll}'’-]+)")
    private val pronouns = setOf("He", "She", "They", "It", "We", "You", "The", "I", "Nobody", "Everyone", "Everybody", "Someone", "Somebody", "One", "This", "That", "Then", "And", "But")

    /** The names of those who talk in [text] or are spoken of with a title, in case the model misses somebody. */
    fun names(text: String): List<String> = speaker.findAll(text).map { m -> m.groupValues.drop(1).first { it.isNotEmpty() }.removeSuffix("'s").removeSuffix("’s") }
        .filter { it.substringBefore(' ') !in pronouns && it !in pronouns }.distinct().toList()

    /** About how many scenes [text] makes. */
    fun scenes(text: String, highlights: Boolean): Int {
        val words = words(text)
        return Math.round(words.toFloat() / if (highlights) WORDS_A_HIGHLIGHT else WORDS_A_SCENE).coerceAtLeast(if (words < 100) 3 else 2)
    }
}

/** How long things take on film, so that no scene has more in it than fits. */
object SceneTime {
    /** An action needs about this long to be seen */
    private const val ACTION = 3f
    /** Words spoken in a second, unhurried */
    private const val WORDS_A_SECOND = 2.4f
    /** The breath before and after a line */
    private const val BREATH = 0.6f
    /** Things done one after another in one scene */
    private const val MOST_ACTIONS = 2
    /** The most that goes in one scene: a little under H3's longest clip */
    private const val FULL = 13f
    /** The words that can be said in one scene */
    const val MOST_WORDS = 28

    /** What happens in a scene and what's said, in order. */
    fun beats(cards: List<Card>): List<Card> = cards.filter { it.kind == CardKind.WORDS && (it.section == "Actions" || it.section == "Dialogue") }

    private fun of(beat: Card): Float = when {
        beat.section == "Dialogue" -> StoryText.words(beat.text) / WORDS_A_SECOND + BREATH
        beat.alongside -> 0.5f
        else -> ACTION
    }

    fun needed(cards: List<Card>): Float = beats(cards).map(::of).sum()

    /** The length to give a scene of [cards]: the shortest there is that they fit in. */
    fun seconds(cards: List<Card>): Int = needed(cards).let { need -> Scene.SECONDS.firstOrNull { it >= need } ?: Scene.SECONDS.last() }

    fun fits(cards: List<Card>): Boolean = needed(cards) <= Scene.SECONDS.last()

    /** The words that can be said in [seconds] */
    private fun words(seconds: Float): Int = ((seconds - BREATH) * WORDS_A_SECOND).toInt()

    /** [beats] in as many scenes as they take, each with no more in it than fits in [full] seconds, or a single [line] a little longer. */
    fun split(beats: List<Card>, newId: () -> String, full: Float = FULL, line: Float = full): List<List<Card>> {
        val mostWords = minOf(MOST_WORDS, words(line))
        val scenes = mutableListOf<MutableList<Card>>()
        beats.flatMap { beat ->
            if (beat.section != "Dialogue" || StoryText.words(beat.text) <= mostWords) listOf(beat)
            else StoryText.sentences(beat.text, mostWords).map { beat.copy(id = newId(), text = it, name = Card.nameFor(it)) }
        }.forEach { beat ->
            val scene = scenes.lastOrNull()
            val over = scene == null || needed(scene) + of(beat) > full || (beat.section == "Actions" && !beat.alongside && scene.count { it.section == "Actions" && !it.alongside } == MOST_ACTIONS)
            if (over) scenes += mutableListOf(beat) else scene!! += beat
        }
        return scenes
    }

    /** [beats], two or more, cut in two where the time is halved. */
    fun halves(beats: List<Card>): Pair<List<Card>, List<Card>> {
        val total = needed(beats)
        val at = (1 until beats.size).minBy { kotlin.math.abs(needed(beats.take(it)) - total / 2) }
        return beats.take(at) to beats.drop(at).mapIndexed { i, c -> if (i == 0) c.copy(alongside = false) else c }
    }
}

/** Whether the scene at [index] can be made one with the next: in one place, and not too much for one clip. */
fun Storyboard.canJoin(index: Int): Boolean {
    val one = scenes.getOrNull(index) ?: return false
    val two = scenes.getOrNull(index + 1) ?: return false
    if (one.making != null || two.making != null || one.tries.isNotEmpty() || two.tries.isNotEmpty() || one.board.own?.on == true || two.board.own?.on == true) return false
    return two.references.length() == 0 && (two.place.isEmpty() || two.place == one.place) && SceneTime.fits(one.board.cards + two.board.cards)
}

/** With the scene at [index] and the next as one. */
fun Storyboard.joinNext(index: Int): Storyboard {
    if (!canJoin(index)) return this
    val one = scenes[index]
    val two = scenes[index + 1]
    // How it's filmed is the first one's; people, clothes, sounds and what happens are added
    val said = one.board.cards.map { it.section }.toSet()
    val more = two.board.cards.filter { card ->
        one.board.cards.none { it.id == card.id || (it.section == card.section && it.text == card.text && it.name == card.name && it.by == card.by && it.to == card.to) } &&
            (card.section in listOf("People", "Actions", "Dialogue") || card.section !in said)
    }
    val cards = (one.board.cards + more).let { all -> all.filterNot { it in SceneTime.beats(all) } + SceneTime.beats(all) }
    val joined = one.copy(
        board = one.board.copy(cards = cards), seconds = maxOf(SceneTime.seconds(cards), one.seconds), take = null, spares = emptyList(), error = null,
        title = listOf(one.title, two.title).filter { it.isNotEmpty() }.distinct().joinToString("; ")
    )
    return copy(scenes = scenes.take(index) + joined + scenes.drop(index + 2))
}

/** Whether there's more than one thing in the scene at [index], to be cut between them. */
fun Storyboard.canCut(index: Int): Boolean {
    val scene = scenes.getOrNull(index) ?: return false
    if (scene.making != null || scene.tries.isNotEmpty() || scene.board.own?.on == true) return false
    val beats = SceneTime.beats(scene.board.cards)
    return beats.size > 1 || beats.any { it.section == "Dialogue" && StoryText.sentences(it.text).size > 1 }
}

/** With the scene at [index] cut in two, half of what happens in each; [references] are the second's own pictures. */
fun Storyboard.cut(index: Int, references: JSONArray, newId: () -> String): Storyboard {
    if (!canCut(index)) return this
    val scene = scenes[index]
    var beats = SceneTime.beats(scene.board.cards)
    if (beats.size == 1) {
        val all = StoryText.sentences(beats[0].text)
        beats = listOf(all.take((all.size + 1) / 2), all.drop((all.size + 1) / 2)).map { it.joinToString(" ") }.map { beats[0].copy(id = newId(), text = it, name = Card.nameFor(it)) }
    }
    val rest = scene.board.cards - SceneTime.beats(scene.board.cards).toSet()
    val (first, second) = SceneTime.halves(beats).let { (one, two) -> rest + one to rest + two }
    val one = scene.copy(board = scene.board.copy(cards = first), seconds = SceneTime.seconds(first), take = null, spares = emptyList(), error = null)
    val two = Scene(newId(), scene.board.copy(cards = second), references, SceneTime.seconds(second), title = scene.title)
    return copy(scenes = scenes.take(index) + one + two + scenes.drop(index + 1))
}

/** With the character's [card] in place of the one they had, in every scene they're in. */
fun Storyboard.recast(card: Card): Storyboard = copy(scenes = scenes.map { scene ->
    if (scene.board.cards.none { it.id == card.id && it.isPerson }) scene
    else scene.copy(board = scene.board.copy(cards = scene.board.cards.map { if (it.id == card.id && it.isPerson) card else it }))
})

/** With what [character] wears changed in every scene they're in. */
fun Storyboard.dress(character: Character, newId: () -> String): Storyboard = copy(scenes = scenes.map { scene ->
    val cards = scene.board.cards
    if (cards.none { it.id == character.id && it.isPerson }) return@map scene
    fun worn(card: Card) = card.section == "People" && !card.isPerson && card.by == listOf(character.id)
    val clothes = character.takeIf { it.clothes.isNotBlank() }?.let { StoryPlan.clothes(it, newId) }
    val at = cards.indexOfFirst(::worn).takeIf { it >= 0 } ?: (cards.indexOfLast { it.isPerson } + 1)
    val rest = cards.filterNot(::worn)
    scene.copy(board = scene.board.copy(cards = rest.take(at) + listOfNotNull(clothes) + rest.drop(at)))
})

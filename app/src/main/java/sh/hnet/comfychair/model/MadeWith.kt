package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * The cards something was made with: who is in it, and the names of everything else on the board. It's written into the
 * files themselves ([Tagged.attach]), so the Gallery can sort them wherever they end up.
 */
data class MadeWith(val people: List<Who> = emptyList(), val cards: List<Used> = emptyList()) {
    /** Somebody in it: a person of the library ([id]), or someone only described (an empty [id]). */
    data class Who(val id: String, val name: String, val sex: Sex)

    /**
     * A card of a prompt section (or an outfit or hairstyle of a wardrobe).
     *
     * @param key Made of its words, to find it by once it has another name
     */
    data class Used(val section: String, val name: String, val key: String = "")

    val isEmpty: Boolean get() = people.isEmpty() && cards.isEmpty()

    operator fun plus(other: MadeWith) = MadeWith((people + other.people).distinct(), (cards + other.cards).distinct())

    fun toJson(): JSONObject = JSONObject().apply {
        put("people", JSONArray().apply {
            people.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("sex", it.sex.name)) }
        })
        put("cards", JSONArray().apply {
            cards.forEach { put(JSONObject().put("section", it.section).put("name", it.name).put("key", it.key)) }
        })
    }

    /** What the library has now, to name things by and to recognise older prompts with. */
    class Library(val people: List<Known>, cards: List<Card>) {
        /** @param photos The names their photos have on the server */
        class Known(val id: String, val name: String, val sex: Sex, val description: String = "", val photos: Set<String> = emptySet())

        private class Words(val used: Used, val ways: List<List<String>>)

        private val byId = people.associateBy { it.id }
        private val byPhoto = people.flatMap { person -> person.photos.map { it to person } }.toMap()
        private val words = cards.filter { !it.isPerson }.map { card ->
            Words(used(card), listOf(card.text, card.plural).map(::pieces).filter(::telling))
        }
        private val byKey = words.associate { it.used.key to it.used }
        // Somebody can only be told by their description if nobody else has the same
        private val described = people.map { it to pieces(it.description) }.filter { (_, p) -> p.sumOf { it.length } >= MIN_DESCRIPTION }
            .groupBy({ it.second }, { it.first }).filterValues { it.size == 1 }.map { (p, who) -> who[0] to p }

        /** [made] with the names and the sexes people and cards have now. */
        fun current(made: MadeWith) = MadeWith(
            made.people.map { who -> byId[who.id]?.let(::who) ?: who }.distinct(),
            made.cards.map { byKey[it.key] ?: it }.distinct()
        )

        /**
         * What can be told of something made before the cards were written down: people by their photos ([pictures], the
         * names of those that went along) or their description, cards by their words in the [prompt].
         */
        fun recognise(prompt: String, pictures: List<String>): MadeWith {
            val text = plain(prompt)
            val known = pictures.mapNotNull { byPhoto[it.substringAfterLast('/').removeSuffix(" [input]")] }.distinct()
                .ifEmpty { described.filter { (_, p) -> holds(text, p) }.map { it.first } }
                .map(::who)
            // Men and women nobody could put a name to
            val sexes = subject.findAll(text).map { if (it.groupValues[1] == "man") Sex.MALE else Sex.FEMALE }.toSet().ifEmpty {
                setOfNotNull(Sex.FEMALE.takeIf { women.containsMatchIn(text) }, Sex.MALE.takeIf { men.containsMatchIn(text) })
            }
            val others = sexes.filter { sex -> known.none { it.sex == sex } }.map { Who("", "", it) }
            return MadeWith(known + others, words.filter { w -> w.ways.any { holds(text, it) } }.map { it.used }.distinct())
        }

        private fun who(person: Known) = Who(person.id, person.name, person.sex)
    }

    companion object {
        private const val MIN_WORDS = 12
        private const val MIN_DESCRIPTION = 20
        private val subject = Regex("<subject \\d+> is (?:the|an?) (man|woman)\\b")
        private val women = Regex("\\b(?:wom[ae]n|lady|ladies|\\d?girls?|females?)\\b")
        private val men = Regex("\\b(?:m[ae]n|gentlem[ae]n|guys?|\\d?boys?|males?)\\b")
        private val marks = Regex(Regex.escape(Card.SUBJECT) + "|" + Regex.escape(Card.HIS))

        private fun used(card: Card) = Used(card.section, card.name, "%08x".format((card.section + card.text).hashCode()))

        private fun plain(text: String) = text.lowercase().replace(Regex("\\s+"), " ").trim()

        /** The words of a card between its marks for who does it. */
        private fun pieces(text: String): List<String> =
            plain(text.replace(marks, "\u0000")).split('\u0000').map { it.trim(' ', '.', ',', ';', '!', '?') }.filter { it.isNotEmpty() }

        /** Enough words that finding them is no accident. */
        private fun telling(pieces: List<String>) = pieces.sumOf { it.length } >= MIN_WORDS

        /** Whether [text] has all [pieces], one after another, as whole words. */
        private fun holds(text: String, pieces: List<String>): Boolean {
            var from = 0
            for (piece in pieces) {
                var at = text.indexOf(piece, from)
                while (at >= 0 && (text.getOrNull(at - 1)?.isLetterOrDigit() == true || text.getOrNull(at + piece.length)?.isLetterOrDigit() == true)) {
                    at = text.indexOf(piece, at + 1)
                }
                if (at < 0) return false
                from = at + piece.length
            }
            return true
        }

        /** What [board] is made of. @param wardrobes What its people have to wear, by their cards' ids */
        fun of(board: Board, wardrobes: Map<String, Wardrobe> = emptyMap()): MadeWith = MadeWith(
            board.people.map { Who(it.personId.orEmpty(), if (it.personId == null) "" else it.name, it.sex) }.distinct(),
            (board.people.flatMap { BoardPrompt.worn(it, board, wardrobes[it.id]) } + board.cards.filter { !it.isPerson }).map(::used).distinct()
        )

        /**
         * The board of something [made] with these cards, as far as the library still has them: who was there with what
         * they wore, the place and the look, but not what happened.
         *
         * @param people The library's people, as cards of their own, with their wardrobes
         */
        fun board(made: MadeWith, people: List<Pair<Card, Wardrobe>>, library: List<Card>): Board {
            fun has(card: Card) = made.cards.any { used -> used(card).let { it.key == used.key || (used.key.isEmpty() && it.section == used.section && it.name == used.name) } }
            val there = made.people.mapNotNull { who -> people.firstOrNull { who.id.isNotEmpty() && it.first.personId == who.id } }.map { (card, wardrobe) ->
                card.copy(outfit = wardrobe.outfits.firstOrNull(::has)?.id, hair = wardrobe.hair.firstOrNull(::has)?.id)
            }
            val others = library.filter { card ->
                // Whose clothes they were isn't known with more than one there
                !card.isPerson && card.section !in listOf("Actions", "Dialogue") && (card.section != "People" || there.size == 1) && has(card)
            }.distinctBy { it.section to it.text }
            return Board(there + others.map { it.copy(id = "${it.id}_${there.size}", by = emptyList(), to = emptyList()) })
        }

        fun fromJson(o: JSONObject): MadeWith {
            fun list(key: String) = o.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
            return MadeWith(
                list("people").map { Who(it.optString("id"), it.optString("name"), Sex.of(it.optString("sex"))) },
                list("cards").map { Used(it.optString("section"), it.optString("name"), it.optString("key")) }
            )
        }
    }
}

/**
 * What a job's files were made with.
 *
 * @param files For a job that makes several things: what each is made with, by a part of its file's name
 */
data class Tagged(val all: MadeWith, val files: Map<String, MadeWith> = emptyMap()) {
    fun of(filename: String): MadeWith = files.entries.firstOrNull { it.key in filename }?.value ?: all

    fun map(change: (MadeWith) -> MadeWith) = Tagged(change(all), files.mapValues { change(it.value) })

    fun toJson(): JSONObject = all.toJson().apply {
        if (files.isNotEmpty()) put("files", JSONObject().also { o -> files.forEach { (name, made) -> o.put(name, made.toJson()) } })
    }

    companion object {
        /** What it's called in the files: a text chunk of a PNG, a metadata key of a video */
        const val FILE_KEY = "comfychair"
        private const val WORKFLOW_KEY = "made_with"

        /** Several things of one job. */
        fun of(files: Map<String, MadeWith>) = Tagged(files.values.fold(MadeWith(), MadeWith::plus), if (files.size > 1) files else emptyMap())

        fun fromJson(o: JSONObject): Tagged {
            val files = o.optJSONObject("files")
            return Tagged(MadeWith.fromJson(o), files?.keys()?.asSequence()?.mapNotNull { name ->
                files.optJSONObject(name)?.let { name to MadeWith.fromJson(it) }
            }?.toMap().orEmpty())
        }

        fun parse(text: String?): Tagged? = text?.let { runCatching { fromJson(JSONObject(it)) }.getOrNull() }?.takeUnless { it.all.isEmpty }

        /** [workflow], ready to send, with what it's made with beside its nodes. */
        fun attach(workflow: String, tagged: Tagged): String =
            if (tagged.all.isEmpty) workflow else JSONObject(workflow).put(WORKFLOW_KEY, tagged.toJson()).toString()

        /** What the server is to write into every file of the job [workflow] was made for; null without cards. */
        fun forFiles(workflow: JSONObject): JSONObject? = workflow.optJSONObject(WORKFLOW_KEY)?.let { JSONObject().put(FILE_KEY, it) }

        /** What was sent along with a job, as the server's history lists it. */
        fun ofJob(extraData: JSONObject?): Tagged? = parse(extraData?.optJSONObject("extra_pnginfo")?.optJSONObject(FILE_KEY)?.toString())
    }
}

/**
 * What the Gallery is narrowed down to by cards. Men, women and people picked are all in it, so two people show what
 * they're in together; of the other cards one of each section will do.
 */
data class CardFilter(val sexes: Set<Sex> = emptySet(), val people: Set<String> = emptySet(), val cards: Set<Pair<String, String>> = emptySet()) {
    val isEmpty: Boolean get() = sexes.isEmpty() && people.isEmpty() && cards.isEmpty()

    fun toggle(sex: Sex) = copy(sexes = if (sex in sexes) sexes - sex else sexes + sex)
    fun toggle(person: String) = copy(people = if (person in people) people - person else people + person)
    fun toggle(card: MadeWith.Used) = (card.section to card.name).let { copy(cards = if (it in cards) cards - it else cards + it) }

    fun matches(made: MadeWith?): Boolean = isEmpty || made != null &&
        sexes.all { sex -> made.people.any { it.sex == sex } } &&
        people.all { id -> made.people.any { it.id == id } } &&
        cards.groupBy({ it.first }, { it.second }).all { (section, names) -> made.cards.any { it.section == section && it.name in names } }

    /** What there is to pick, each with how many it leads to; what leads to nothing is left out unless it's picked. */
    class Choices(val sexes: Map<Sex, Int>, val people: List<Pair<MadeWith.Who, Int>>, val cards: Map<String, List<Pair<MadeWith.Used, Int>>>)

    fun choices(all: List<MadeWith>): Choices {
        class Count<T>(val what: T) { var n = 0 }
        val picked = cards.groupBy({ it.first }, { it.second })
        val bySex = Sex.entries.associateWith { Count(it) }
        val byPerson = HashMap<String, Count<MadeWith.Who>>()
        val byCard = LinkedHashMap<String, LinkedHashMap<String, Count<MadeWith.Used>>>()
        // Once through them, as there may be tens of thousands
        for (made in all) {
            val who = sexes.all { sex -> made.people.any { it.sex == sex } } && people.all { id -> made.people.any { it.id == id } }
            // The sections it has none of the picked cards of: only their own cards could still lead to it
            val missing = picked.filter { (section, names) -> made.cards.none { it.section == section && it.name in names } }.keys
            val matches = who && missing.isEmpty()
            if (matches) bySex.forEach { (sex, count) -> if (made.people.any { it.sex == sex }) count.n++ }
            made.people.forEachIndexed { i, person ->
                // A person with another name or sex in some files is still one person
                if (person.id.isEmpty() || made.people.subList(0, i).any { it.id == person.id }) return@forEachIndexed
                val count = byPerson.getOrPut(person.id) { Count(person) }
                if (matches) count.n++
            }
            made.cards.forEachIndexed { i, card ->
                if (made.cards.subList(0, i).any { it.section == card.section && it.name == card.name }) return@forEachIndexed
                val count = byCard.getOrPut(card.section) { LinkedHashMap() }.getOrPut(card.name) { Count(card) }
                if (who && missing.all { it == card.section }) count.n++
            }
        }
        val byName = NameOrder()
        return Choices(
            listOf(Sex.FEMALE, Sex.MALE).associateWith { bySex.getValue(it).n }.filter { (sex, n) -> n > 0 || sex in sexes },
            byPerson.values.filter { (it.what.id in people) || it.n > 0 && (sexes.isEmpty() || it.what.sex in sexes) }
                .map { it.what to it.n }.sortedWith(compareBy(byName) { it.first.name }),
            byCard.mapValues { (section, counts) ->
                counts.values.filter { it.n > 0 || section to it.what.name in cards }.map { it.what to it.n }.sortedWith(compareBy(byName) { it.first.name })
            }.filterValues { it.isNotEmpty() }
        )
    }
}

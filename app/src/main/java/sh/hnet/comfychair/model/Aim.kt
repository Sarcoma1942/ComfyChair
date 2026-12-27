package sh.hnet.comfychair.model

/** Who a card's words are about besides those who do it: whoever it's done to, and people called by their names. */
internal object Aim {
    private val someone = Regex("\\b(?:some(?:one|body)(?: else)?|(?:the other|another) (?:person|man|woman|guy|girl|boy|one))\\b", RegexOption.IGNORE_CASE)
    private val him = Regex("\\b(?:him|them)\\b", RegexOption.IGNORE_CASE)
    private val her = Regex("\\bher\\b", RegexOption.IGNORE_CASE)
    /** After "her" on its own, rather than something of hers */
    private val herAlone = Regex("^(?:[.,;:!?]|$| (?:on|in|at|to|with|by|from|into|onto|for|off|over|around|up|down|away|back|close|closer|and|then|while|as|a|an|the|gently|slowly|softly|tightly|again)\\b)")
    private const val BODY = "back|head|shoulders?|cheek|face|arms?|hands?|hair|nose|lips|mouth|forehead|neck|waist|legs?|knee|chest|stomach|belly|ribs|ear|bum|bottom|wrist|elbow|side|chin"
    /** "pats on the back": somebody is missing after the first word */
    private val part = Regex("^(\\w+) (?=(?:[a-z]+ly )?(?:on|in|by|across|around|under) the (?:$BODY)\\b)", RegexOption.IGNORE_CASE)
    private val at = Regex("^(?:wav|smil|laugh|nod|point|look|wink|bow|glanc|star|shout|yell|frown|grin|clap|gestur|blow)", RegexOption.IGNORE_CASE)
    private val to = Regex("^(?:walk|run|go|com|turn|whisper|talk|speak|sing|step|kneel|listen)", RegexOption.IGNORE_CASE)

    /** [text] of a card with [other] as whoever it's done to, put where somebody is spoken of, or else added to it. */
    fun put(text: String, other: String, otherSex: Sex, doerSex: Sex): String {
        if (other in text) return text
        val start = if (text.startsWith("${Card.SUBJECT} ")) "${Card.SUBJECT} " else ""
        val words = text.removePrefix(start)
        fun first(mark: Regex) = mark.find(words)?.let { start + words.replaceRange(it.range, other) }
        first(someone)?.let { return it }
        first(him)?.let { return it }
        if (otherSex == Sex.FEMALE && doerSex != Sex.FEMALE) her.find(words)?.let { m ->
            val alone = herAlone.containsMatchIn(words.substring(m.range.last + 1))
            return start + words.replaceRange(m.range, if (alone) other else "$other's")
        }
        part.find(words)?.let { return start + words.replaceRange(it.range, "${it.groupValues[1]} $other ") }
        // What's said first is what's done; the rest goes on about it
        val end = Regex("[.!?](?=\\s|$)").find(words)?.range?.first ?: words.length
        val deed = words.substring(0, end).trimEnd()
        val added = when {
            ' ' in deed -> "$deed, directed at $other"
            at.containsMatchIn(deed) -> "$deed at $other"
            to.containsMatchIn(deed) -> "$deed to $other"
            else -> "$deed $other"
        }
        return start + added + words.substring(end)
    }

    /** Names that are words too, only taken for a name with a capital */
    private val words = ("will rose mark grace hope joy may art bill pat jack dawn summer autumn faith grant frank chase drew sue rob nick dean lily olive ruby amber jade " +
        "june april august sky star angel baby king prince duke harry woody sandy heather holly ivy iris violet daisy robin jay misty candy ginger rocky buddy max miles " +
        "guy hunter mason carter cooper penny gene ray dale cliff glen reed wade lance pierce chance ace jet storm snow winter river brook the her his him she he they man woman " +
        "person someone boy girl mum mom dad gran old young tall short blonde red black white brown green blue").split(' ').toSet()

    /** What each person of [board] may be called on a card, and their tag. Names two people share are nobody's. */
    fun names(board: Board, section: String): Map<String, String> {
        val found = mutableListOf<Pair<String, String>>()
        val roles = board.people.flatMapTo(HashSet()) { it.roles }
        board.people.forEachIndexed { i, person ->
            val tag = "<Subject ${i + 1}>"
            person.roles.filter { it.length > 1 && it[0].isUpperCase() }.forEach { found += it to tag }
            // A place may be called like somebody
            if (section !in NAMED || person.personId == null) return@forEachIndexed
            val name = person.name.trim()
            // Who they play comes before who they are
            if (name.length > 1 && name.any(Char::isLetter) && name !in roles) found += name to tag
            name.substringBefore(' ').takeIf { it != name && it.length > 2 && it !in roles && it.lowercase() !in words && it.all(Char::isLetter) }?.let { found += it to tag }
        }
        return found.distinct().groupBy({ it.first }, { it.second }).filterValues { it.size == 1 }.mapValues { it.value[0] }
    }

    /** Somebody by their tag where whoever does it is already */
    val doerTwice = Regex("^\\{S\\} (?=<Subject \\d+> )")
    private val tag = Regex("<Subject (\\d+)>")

    /** The people of [board] the words of [card] name, in order. */
    fun spokenOf(board: Board, card: Card): List<Card> = if (card.isSpeech) emptyList()
    else tag.findAll(named(card.text, names(board, card.section))).mapNotNull { board.people.getOrNull(it.groupValues[1].toInt() - 1) }.distinct().toList()

    /** Whom the words of [card] begin with, as in "Bob waves". */
    fun doer(board: Board, card: Card): Card? =
        if (card.isSpeech || !doerTwice.containsMatchIn(named(card.text, names(board, card.section)))) null else spokenOf(board, card).firstOrNull()

    private val NAMED = setOf("Actions", "People", "Camera")

    /** [text] with the people of [names] by their tags. */
    fun named(text: String, names: Map<String, String>): String {
        if (names.isEmpty() || text.isEmpty()) return text
        val any = names.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
        val byLower = names.entries.associate { it.key.lowercase() to it.value }
        return Regex("(?<![\\p{L}\\d<])(?:the )?($any)(?![\\p{L}\\d])", RegexOption.IGNORE_CASE).replace(text) { m ->
            val said = m.groupValues[1]
            names[said] ?: byLower[said.lowercase()]?.takeIf { said.lowercase() !in words && ' ' !in said } ?: m.value
        }
    }
}

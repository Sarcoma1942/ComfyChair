package sh.hnet.comfychair.model

/**
 * Whether actions can happen at the same moment, so that cards dropped one after the other needn't wait for each other:
 * H3 plays what it isn't told to overlap as a list. Different people always can; one person can when the actions don't
 * need the same part of them, like walking and waving. Only a first choice: the switch between two cards changes it.
 */
internal object Moments {
    private enum class Part { LEGS, HANDS, FACE, GAZE }

    /** More at once than this and H3 loses count */
    private const val MOST = 3

    private fun words(vararg stems: String) = Regex("\\b(?:${stems.joinToString("|")})(?:s|es|ed|ing|[bdgmnpt]{1}ing)?\\b", RegexOption.IGNORE_CASE)

    private val USES = mapOf(
        Part.LEGS to words(
            "walk", "run", "jog", "step", "stroll", "march", "sit", "stand", "kneel", "crouch", "jump", "hop", "danc", "dance", "climb", "lie", "lying", "spin", "twirl",
            "skip", "swim", "rid", "ride", "driv", "drive", "fall", "enter", "leav", "leave", "chas", "chase", "fight", "kick", "hug", "stretch", "bend", "lean"
        ),
        Part.HANDS to words(
            "wav", "wave", "hold", "lift", "rais", "raise", "point", "clap", "pick", "carr", "carry", "carries", "reach", "touch", "brush", "grab", "open", "clos", "close", "drink", "sip", "eat",
            "pour", "writ", "write", "typ", "type", "throw", "catch", "catches", "hug", "strok", "stroke", "danc", "dance", "climb", "swim", "fight", "cook", "driv", "drive", "hand", "arm", "finger", "stretch",
            "push", "pull", "tak", "take", "put", "adjust", "comb", "knock"
        ),
        Part.FACE to words("smil", "smile", "laugh", "grin", "frown", "cry", "cries", "sing", "talk", "speak", "whisper", "shout", "yawn", "kiss", "kisses", "eat", "drink", "sip", "bite", "biting", "chew", "pout", "scream"),
        Part.GAZE to words("look", "gaz", "gaze", "glanc", "glance", "stare", "staring", "watch", "watches", "nod", "head", "eye", "read", "wink", "blink")
    )

    /** Words that put it after what was before */
    private val after = Regex("^(?:\\{S\\} )?(?:then|after|afterwards|finally|next|later|suddenly)\\b", RegexOption.IGNORE_CASE)

    private fun uses(card: Card): Set<Part> = card.text.replace(Card.SUBJECT, "").let { text -> USES.filterValues { it.containsMatchIn(text) }.keys }

    /** Whether [card] can go along with all of the [others], which happen together. */
    fun fits(board: Board, others: List<Card>, card: Card): Boolean {
        if (others.size >= MOST || card.inTurn || others.any { it.inTurn } || after.containsMatchIn(card.text)) return false
        val nobody = board.people.isEmpty()
        val doers = board.doersOf(card).map { it.id }
        return others.all { other ->
            val shared = card.hasDoers && other.hasDoers && (nobody || board.doersOf(other).any { it.id in doers })
            if (!shared) return@all true
            val mine = uses(card)
            val theirs = uses(other)
            // What it takes isn't known: one after the other can always be done
            mine.isNotEmpty() && theirs.isNotEmpty() && mine.none { it in theirs }
        }
    }

    /** [board] with every action whose moment is left to the app at the same moment as the ones before it, or after them. */
    fun settle(board: Board): Board {
        if (board.cards.none { it.auto }) return board
        var together = emptyList<Card>()
        val cards = board.cards.map { card ->
            if (card.kind != CardKind.WORDS || card.section != "Actions") return@map card
            val settled = if (!card.auto) card else card.copy(alongside = together.isNotEmpty() && fits(board, together, card))
            together = if (settled.alongside) together + settled else listOf(settled)
            settled
        }
        return if (cards == board.cards) board else board.copy(cards = cards)
    }
}

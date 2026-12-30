package sh.hnet.comfychair.model

import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

/**
 * What Surprise me picks from: the ticked cards of the library and people of the People library, by their ids.
 *
 * @param together How many of the ticked people are in each mix, as far as there are that many
 * @param count How many mixes to make
 * @param dress People get a random outfit and hairstyle of their own wardrobes
 */
data class Surprise(
    val people: Set<String> = emptySet(),
    val cards: Set<String> = emptySet(),
    val together: Int = TOGETHER,
    val count: Int = 6,
    val dress: Boolean = false
) {
    /** One mix: what goes on the board, and the names of what was picked for it; [lora] is the one it's there to try. */
    data class Mix(val board: Board, val names: List<String>, val lora: LoraSelection? = null)

    fun toJson(): JSONObject = JSONObject().apply {
        put("people", JSONArray(people.toList()))
        put("cards", JSONArray(cards.toList()))
        put("cast", together)
        put("count", count)
        put("dress", dress)
    }

    /** The ticked cards left out of the mixes: they take two, and there's only one person for them. */
    fun leftOut(board: Board, everyone: List<Card>, library: List<Card>): List<Card> {
        val there = everyone.count { it.id in people }.let { if (it == 0) board.people.size else it }
        return if (there != 1) emptyList() else library.filter { it.id in cards && !it.isPerson && Aim.needsAnother(it) }
    }

    /** Deals [items] in a random order, each once before any comes again, so all of them get their turn. */
    private class Pile<T>(private val items: List<T>, private val random: Random) {
        private val left = ArrayDeque<T>()

        fun deal(except: Collection<T> = emptyList()): T {
            if (left.none { it !in except }) left.addAll(items.shuffled(random))
            val at = left.indexOfFirst { it !in except }.coerceAtLeast(0)
            return left.removeAt(at)
        }
    }

    /**
     * Different mixes of what's ticked, on top of what's on [board] already: a ticked kind of card takes the place of
     * the board's cards of that kind, everything else stays.
     *
     * @param everyone The People library's people as cards, with the person's id as the card's
     * @param library The library's cards
     * @param wardrobes What the people have to wear, by their ids
     * @return Up to [count] mixes, fewer when there aren't as many different ones
     */
    fun mixes(board: Board, everyone: List<Card>, library: List<Card>, random: Random, wardrobes: Map<String, Wardrobe> = emptyMap(), newId: () -> String): List<Mix> {
        val faces = everyone.filter { it.id in people }
        val alone = leftOut(board, everyone, library).toSet()
        val piles = library.filter { it.id in cards && !it.isPerson && it !in alone }.groupBy { it.section }.mapValues { Pile(it.value, random) }
        if (faces.isEmpty() && piles.isEmpty()) return emptyList()
        val facePile = Pile(faces, random)
        val own = if (!dress) emptyMap() else wardrobes.mapValues { (_, w) ->
            // Clothes ticked for everyone come before their own
            Pile(w.outfits, random).takeIf { w.outfits.isNotEmpty() && "People" !in piles } to Pile(w.hair, random).takeIf { w.hair.isNotEmpty() }
        }
        val before = board.people
        // What's done stays with the places of those who did it, but a hug isn't left to one of two
        fun shared(card: Card, cast: List<Card>): Card = when {
            !card.hasDoers || cast.isEmpty() -> card
            card.aimed && card.canAim -> card.copy(by = listOf(cast[0].id), to = cast.drop(1).let { if (Aim.mutual(card)) it else it.take(1) }.map { it.id })
            else -> card.copy(by = cast.map { it.id }.take(if (card.isSpeech) 1 else cast.size))
        }
        val kept = board.cards.filter { !it.isPerson && it.section !in piles }

        val seen = HashSet<Set<String>>()
        val mixes = mutableListOf<Mix>()
        var tries = 0
        while (mixes.size < count && tries++ < count * TRIES) {
            // What happens comes first, as it says how many it takes
            val action = piles["Actions"]?.deal()
            val picked = mutableListOf<Card>()
            val keys = mutableSetOf<String>()
            val cast = if (faces.isEmpty()) before else {
                val chosen = mutableListOf<Card>()
                val least = if (listOfNotNull(action).plus(kept).any(Aim::needsAnother)) 2 else 1
                repeat(together.coerceAtLeast(least).coerceAtMost(faces.size)) { chosen += facePile.deal(chosen) }
                chosen.forEach { keys += "who ${it.id}" }
                // In the places of those on the board, so what these did is theirs
                chosen.mapIndexed { i, face ->
                    val outfit = own[face.id]?.first?.deal()
                    val hair = own[face.id]?.second?.deal()
                    picked += listOfNotNull(face, outfit, hair)
                    listOfNotNull(outfit, hair).forEach { keys += "wears ${face.id} ${it.id}" }
                    face.copy(id = before.getOrNull(i)?.id ?: newId(), outfit = outfit?.id ?: face.outfit, hair = hair?.id ?: face.hair)
                }
            }
            val added = mutableListOf<Card>()
            PromptSections.ALL.forEach { section ->
                val pile = piles[section] ?: return@forEach
                if (section == "People") {
                    // Something else to wear for each of them
                    val worn = mutableListOf<Card>()
                    repeat(cast.size.coerceAtLeast(1)) { i ->
                        val card = pile.deal(worn)
                        worn += card
                        keys += "wears ${cast.getOrNull(i)?.personId ?: i} ${card.id}"
                        added += card.copy(id = newId(), by = listOfNotNull(cast.getOrNull(i)?.id))
                    }
                    picked += worn.distinct()
                } else {
                    val card = action?.takeIf { section == "Actions" } ?: pile.deal()
                    picked += card
                    keys += card.id
                    // Who gives and who gets makes another mix
                    if (card.aimed && card.canAim && !Aim.mutual(card)) cast.firstOrNull()?.let { keys += "${it.personId} does ${card.id}" }
                    // What's done is done by all of them together; a line is said by one
                    added += shared(card, cast).copy(id = newId())
                }
            }
            if (seen.add(keys)) mixes += Mix(board.copy(cards = cast + kept.map { if (faces.isNotEmpty() && Aim.needsAnother(it) && it.with(cast) < 2) shared(it, cast) else it } + added, own = null), picked.map { it.name })
        }
        return mixes
    }

    /** How many of [cast] have a part in this card. */
    private fun Card.with(cast: List<Card>): Int = cast.count { it.id in by || it.id in to }

    companion object {
        const val MAX = 50
        /** More at once than this, and H3 loses track of who is who */
        const val TOGETHER = 3
        private const val TRIES = 60

        /** One each was how it came, not what was chosen, until it was kept as "cast". */
        private fun cast(o: JSONObject): Int = if (o.has("cast")) o.optInt("cast", TOGETHER).coerceAtLeast(1) else o.optInt("together", 1).let { if (it > 1) it else TOGETHER }

        fun fromJson(text: String?): Surprise = try {
            val o = JSONObject(text.orEmpty())
            fun ids(key: String) = o.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty().toSet()
            Surprise(ids("people"), ids("cards"), cast(o), o.optInt("count", 6).coerceIn(1, MAX), o.optBoolean("dress"))
        } catch (_: Exception) {
            Surprise()
        }
    }
}

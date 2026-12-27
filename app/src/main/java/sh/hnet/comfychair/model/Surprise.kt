package sh.hnet.comfychair.model

import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

/**
 * What Surprise me picks from: the ticked cards of the library and people of the People library, by their ids.
 *
 * @param together How many of the ticked people are in each mix
 * @param count How many mixes to make
 * @param dress People get a random outfit and hairstyle of their own wardrobes
 */
data class Surprise(
    val people: Set<String> = emptySet(),
    val cards: Set<String> = emptySet(),
    val together: Int = 1,
    val count: Int = 6,
    val dress: Boolean = false
) {
    /** One mix: what goes on the board, and the names of what was picked for it. */
    data class Mix(val board: Board, val names: List<String>)

    fun toJson(): JSONObject = JSONObject().apply {
        put("people", JSONArray(people.toList()))
        put("cards", JSONArray(cards.toList()))
        put("together", together)
        put("count", count)
        put("dress", dress)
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
        val piles = library.filter { it.id in cards && !it.isPerson }.groupBy { it.section }.mapValues { Pile(it.value, random) }
        if (faces.isEmpty() && piles.isEmpty()) return emptyList()
        val facePile = Pile(faces, random)
        val own = if (!dress) emptyMap() else wardrobes.mapValues { (_, w) ->
            // Clothes ticked for everyone come before their own
            Pile(w.outfits, random).takeIf { w.outfits.isNotEmpty() && "People" !in piles } to Pile(w.hair, random).takeIf { w.hair.isNotEmpty() }
        }
        val before = board.people
        val kept = board.cards.filter { !it.isPerson && it.section !in piles }

        val seen = HashSet<Set<String>>()
        val mixes = mutableListOf<Mix>()
        var tries = 0
        while (mixes.size < count && tries++ < count * TRIES) {
            val picked = mutableListOf<Card>()
            val keys = mutableSetOf<String>()
            val cast = if (faces.isEmpty()) before else {
                val chosen = mutableListOf<Card>()
                repeat(together.coerceIn(1, faces.size)) { chosen += facePile.deal(chosen) }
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
                    val card = pile.deal()
                    picked += card
                    keys += card.id
                    // What's done is done by all of them; a line is said by one
                    val by = if (!card.hasDoers) emptyList() else cast.map { it.id }.take(if (card.isSpeech || card.aimed) 1 else if (card.pair) 2 else cast.size)
                    val to = if (card.aimed && card.canAim) listOfNotNull(cast.getOrNull(1)?.id) else emptyList()
                    added += card.copy(id = newId(), by = by, to = to)
                }
            }
            if (seen.add(keys)) mixes += Mix(board.copy(cards = cast + kept + added, own = null), picked.map { it.name })
        }
        return mixes
    }

    companion object {
        const val MAX = 50
        private const val TRIES = 60

        fun fromJson(text: String?): Surprise = try {
            val o = JSONObject(text.orEmpty())
            fun ids(key: String) = o.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty().toSet()
            Surprise(ids("people"), ids("cards"), o.optInt("together", 1).coerceAtLeast(1), o.optInt("count", 6).coerceIn(1, MAX), o.optBoolean("dress"))
        } catch (_: Exception) {
            Surprise()
        }
    }
}

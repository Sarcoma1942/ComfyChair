package sh.hnet.comfychair.model

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SurpriseTest {
    private var last = 0
    private val newId = { "n${last++}" }
    private val library = Card.READY_MADE
    private fun ids(section: String, n: Int) = library.filter { it.section == section }.take(n).map { it.id }
    private fun person(name: String, sex: Sex = Sex.FEMALE) = Card(name, "People", name, kind = CardKind.PERSON, personId = name, sex = sex)
    private val everyone = listOf(person("Anna"), person("Tom", Sex.MALE), person("Mia"))

    @Test
    fun everyMixIsDifferentAndEverythingGetsATurn() {
        val pick = Surprise(cards = (ids("People", 3) + ids("Scene", 3) + ids("Actions", 2)).toSet(), people = setOf("Anna"), count = 18)
        val mixes = pick.mixes(Board(), everyone, library, Random(1), newId = newId)
        assertEquals(18, mixes.size)
        assertEquals(18, mixes.map { it.names.toSet() }.toSet().size)
        mixes.forEach { mix -> assertEquals(listOf(1, 1, 1, 1), listOf(
            mix.board.people.size, mix.board.cards.count { !it.isPerson && it.section == "People" },
            mix.board.cards.count { it.section == "Scene" }, mix.board.cards.count { it.section == "Actions" })) }
        // The first three show each place once
        assertEquals(3, mixes.take(3).flatMap { m -> m.board.cards.filter { it.section == "Scene" }.map { it.name } }.toSet().size)
    }

    @Test
    fun noMoreThanThereAre() {
        assertEquals(3, Surprise(cards = ids("Scene", 3).toSet(), count = 10).mixes(Board(), everyone, library, Random(2), newId = newId).size)
        assertTrue(Surprise(count = 10).mixes(Board(), everyone, library, Random(2), newId = newId).isEmpty())
        // Ticked cards that are gone from the library don't count
        assertTrue(Surprise(cards = setOf("gone")).mixes(Board(), everyone, library, Random(2), newId = newId).isEmpty())
    }

    @Test
    fun theRestOfTheBoardStays() {
        val anna = everyone[0].copy(id = "a")
        val dance = library.first { it.name == "Dances" }.copy(id = "d", by = listOf("a"))
        val beach = library.first { it.name == "Beach at sunset" }.copy(id = "b")
        val board = Board(listOf(anna, dance, beach), own = OwnPrompt("Mine", on = true))
        val mixes = Surprise(people = setOf("Tom", "Mia"), cards = ids("Scene", 1).toSet(), together = 1, count = 5).mixes(board, everyone, library, Random(3), newId = newId)
        assertEquals(2, mixes.size)
        mixes.forEach { mix ->
            assertEquals(listOf("Cosy kitchen"), mix.board.cards.filter { it.section == "Scene" }.map { it.name })
            assertEquals(null, mix.board.own)
            // The dance is now done by whoever was picked
            assertEquals(mix.board.people, mix.board.doersOf(mix.board.cards.first { it.id == "d" }))
        }
        assertEquals(setOf("Tom", "Mia"), mixes.map { it.board.people.single().name }.toSet())
    }

    @Test
    fun twoPeopleDoItTogetherInTheirOwnClothes() {
        val pick = Surprise(setOf("Anna", "Tom", "Mia"), (ids("People", 3) + ids("Actions", 1)).toSet(), together = 2, count = 8)
        pick.mixes(Board(), everyone, library, Random(4), newId = newId).also { assertEquals(8, it.size) }.forEach { mix ->
            val people = mix.board.people
            assertEquals(2, people.map { it.personId }.toSet().size)
            people.forEach { p -> assertEquals(2, mix.board.of(p).size) }
            assertEquals(2, mix.board.cards.filter { !it.isPerson && it.section == "People" }.map { it.name }.toSet().size)
            assertTrue(BoardPrompt.write(mix.board, BoardPrompt.Media()).contains("<Subject 1> and <Subject 2>"))
        }
    }

    private fun does(name: String, words: String, aimed: Boolean = false) = Card(name, "Actions", name, "{S} $words", aimed = aimed)
    private fun told(mix: Surprise.Mix) = mix.board.cards.filter { it.section == "Actions" }.joinToString(" ") { BoardPrompt.words(it, mix.board) }
    private fun mix(card: Card, who: Set<String> = setOf("Anna", "Tom"), together: Int = Surprise.TOGETHER, board: Board = Board(), more: List<Card> = emptyList()) =
        Surprise(who, setOf(card.id) + more.map { it.id }, together, 6).mixes(board, everyone, library + card + more, Random(5), newId = newId)

    @Test
    fun aHugIsOneHug() {
        val both = Regex("<Subject 1>.*<Subject 2>")
        val hug = library.first { it.name == "Big hug" }
        listOf(hug, library.first { it.name == "Pat on the back" }, does("a", "hugs tightly"), does("b", "hugs someone"), does("c", "hug each other"), does("d", "shares a long kiss", true)).forEach { card ->
            // Whatever is chosen, it isn't done alone
            (mix(card) + mix(card, together = 1)).also { assertTrue(it.isNotEmpty()) }.forEach {
                assertEquals(card.name, 2, it.board.people.size)
                assertTrue(told(it), both.containsMatchIn(told(it)))
                assertTrue(told(it), "same" !in told(it) && "someone" !in told(it))
            }
        }
        // All three of them, as far as it goes
        assertEquals("<Subject 1>, <Subject 2> and <Subject 3> step towards each other and share a long, warm hug.", told(mix(hug, setOf("Anna", "Tom", "Mia")).first()))
        assertEquals("<Subject 1> pats <Subject 2> on the back.", told(mix(does("e", "pats someone on the back", true), setOf("Anna", "Tom", "Mia")).first()))
        // Either may be the one who does it
        assertEquals(2, mix(does("e", "pats someone on the back", true)).size)
    }

    @Test
    fun nobodyHugsAlone() {
        val hug = library.first { it.name == "Big hug" }
        val laugh = library.first { it.name == "Laughs" }
        val alone = mix(hug, setOf("Anna"), more = listOf(laugh))
        assertEquals(listOf(listOf("Anna", "Laughs")), alone.map { it.names })
        assertEquals(listOf(hug), Surprise(setOf("Anna"), setOf(hug.id, laugh.id)).leftOut(Board(), everyone, library))
        assertTrue(Surprise(setOf("Anna", "Tom"), setOf(hug.id)).leftOut(Board(), everyone, library).isEmpty())
        // One of two on the cards already is joined by the other
        val anna = everyone[0].copy(id = "a")
        val board = Board(listOf(anna, hug.copy(id = "h", by = listOf("a"))))
        Surprise(setOf("Tom", "Mia"), together = 1, count = 2).mixes(board, everyone, library, Random(6), newId = newId).also { assertTrue(it.isNotEmpty()) }
            .forEach { assertEquals("<Subject 1> and <Subject 2> step towards each other and share a long, warm hug.", told(it)) }
    }

    @Test
    fun choicesAreKept() {
        val pick = Surprise(setOf("Anna"), setOf("x", "y"), 2, 12)
        assertEquals(pick, Surprise.fromJson(pick.toJson().toString()))
        assertEquals(Surprise(), Surprise.fromJson("no"))
        // One each was only how it came
        assertEquals(listOf(3, 2, 1), listOf("{\"together\":1}", "{\"together\":2}", "{\"cast\":1}").map { Surprise.fromJson(it).together })
    }
}

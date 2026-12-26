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
        val mixes = Surprise(people = setOf("Tom", "Mia"), cards = ids("Scene", 1).toSet(), count = 5).mixes(board, everyone, library, Random(3), newId = newId)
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

    @Test
    fun choicesAreKept() {
        val pick = Surprise(setOf("Anna"), setOf("x", "y"), 2, 12)
        assertEquals(pick, Surprise.fromJson(pick.toJson().toString()))
        assertEquals(Surprise(), Surprise.fromJson("no"))
    }
}

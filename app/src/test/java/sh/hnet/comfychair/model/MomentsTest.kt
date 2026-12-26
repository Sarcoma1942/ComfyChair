package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MomentsTest {
    private val anna = Card("a", "People", "Anna", kind = CardKind.PERSON, personId = "1", sex = Sex.FEMALE)
    private val ben = Card("b", "People", "Ben", kind = CardKind.PERSON, personId = "2", sex = Sex.MALE)
    private var ids = 0

    private fun does(words: String) = Card("c${ids++}", "Actions", words, "{S} $words")

    private fun together(first: String, second: String): Boolean =
        Moments.settle(Board(listOf(anna)).drop(does(first)).drop(does(second))).cards.last().alongside

    @Test
    fun onePersonDoesWhatFitsTogetherAtOnce() {
        assertTrue(together("walks to the window.", "waves."))
        assertTrue(together("sits down.", "laughs naturally, tilting {his} head back."))
        assertTrue(together("dances freely.", "breaks into a warm smile."))
        // The same legs or hands, or who knows
        assertEquals(false, together("walks to the window.", "sits down."))
        assertEquals(false, together("lifts a mug, takes a slow sip, then lowers it.", "waves."))
        assertEquals(false, together("walks to the window.", "disappears."))
        assertEquals(false, together("walks to the window.", "then waves."))
    }

    @Test
    fun differentPeopleActAtOnce() {
        val walks = does("walks to the door.").copy(by = listOf("a"))
        val sits = does("sits down.")
        val board = Moments.settle(Board(listOf(anna, ben)).drop(walks).drop(sits, onto = "b"))
        assertTrue(board.cards.last().alongside)
        assertTrue(", while at the same moment <Subject 2> sits down." in BoardPrompt.write(board, BoardPrompt.Media()))
        // Given to the one who walks, it waits for that
        assertEquals(false, Moments.settle(board.replace(board.cards.last().copy(by = listOf("a")))).cards.last().alongside)
    }

    @Test
    fun theUsersChoiceStays() {
        var board = Moments.settle(Board(listOf(anna)).drop(does("walks away.")).drop(does("waves.")))
        board = Moments.settle(board.replace(board.cards.last().copy(alongside = false, auto = false)).drop(ben))
        assertEquals(false, board.cards.last { it.section == "Actions" }.alongside)
        // Stories and videos have an order of their own, and so do boards from before
        val told = Board(listOf(anna, does("walks away."), does("waves.")))
        assertEquals(told, Moments.settle(told))
        assertEquals(false, Moments.settle(Board(listOf(anna)).drop(does("walks.")).drop(does("waves.").copy(seen = true))).cards.last().alongside)
        val card = board.cards.first { it.auto }
        assertEquals(card, Card.fromJson(card.toJson()))
    }

    @Test
    fun noMoreThanThreeAtOnce() {
        val board = Moments.settle(listOf("walks.", "waves.", "laughs.", "looks up.").fold(Board(listOf(anna))) { b, words -> b.drop(does(words)) })
        assertEquals(listOf(false, true, true, false), board.cards.drop(1).map { it.alongside })
    }
}

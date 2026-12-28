package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PeriodsTest {
    private val anna = Card("a", "People", "Anna", kind = CardKind.PERSON, personId = "pa", sex = Sex.FEMALE)
    private val suit = Card.READY_MADE.first { it.name == "Smart suit" }.copy(by = listOf("a"))
    private val walk = Card.READY_MADE.first { it.name == "Walks closer" }.copy(by = listOf("a"))
    private fun time(words: String, id: String = "t") = Card(id, "Period", Card.nameFor(words), words)
    private fun ready(name: String) = Card.READY_MADE.first { it.section == "Period" && it.name == name }
    private val photo = BoardPrompt.Media(personPictures = mapOf("a" to listOf(1)))
    private fun sent(vararg cards: Card, media: BoardPrompt.Media = photo) = PromptSections.forModel(BoardPrompt.write(Board(cards.toList()), media))

    @Test
    fun aYearIsEnough() {
        assertEquals("The time period is 1923.", Periods.said("1923"))
        assertEquals("The time period is Victorian London.", Periods.said("set in Victorian London"))
        assertEquals("The time period is the 1920s. Men wear hats.", Periods.said("It is the 1920s. Men wear hats."))
        assertEquals("The time period is the roaring twenties.", Periods.said("The roaring twenties"))
        assertEquals("", Periods.said(" "))
        Periods.READY_MADE.forEach { (name, text) -> assertEquals(name, text, Periods.said(text)) }
        val prompt = sent(anna, time("1923"), walk)
        assertTrue(prompt, "[Shot 1] The time period is 1923. Everyone's clothes, the buildings" in prompt)
        assertTrue(prompt, "shows <Subject 1>. The time period is 1923. <Subject 1> walks" in prompt)
        assertTrue(prompt, "partially_preserved - the same identity, face, hair and build are retained, in clothes of the time" in prompt)
    }

    @Test
    fun chosenClothesWin() {
        val prompt = sent(anna, suit, ready("1920s"), walk)
        assertTrue(prompt, "The clothes described for people stay as described; all other clothes" in prompt)
        assertFalse(prompt, "Everyone's clothes" in prompt || "in clothes of the time" in prompt)
    }

    @Test
    fun andBackAgain() {
        val style = Card.READY_MADE.first { it.name == "Claymation" }
        val place = BoardPrompt.Media(personPictures = mapOf("a" to listOf(1)), pictures = listOf(2 to PictureRole.PLACE))
        val edit = BoardPrompt.Media(edit = true)
        val all = listOf(
            sent(anna, time("1923"), walk), sent(anna, suit, ready("Tudor"), walk), sent(anna, ready("1950s"), style, walk),
            sent(anna, ready("1950s"), walk, media = place), sent(ready("1950s"), style, media = edit), sent(ready("1950s"), media = edit), sent(ready("1950s"))
        )
        all.forEach { assertEquals(it, PromptSections.forModel(PromptSections.fromModel(it)!!)) }
        // Both, side by side
        assertTrue(all[2], "claymation" in all[2] && "tail fins" in all[2])
        assertTrue(all[3], "The setting is <Subject 2>, the place of <Picture 2>, as it was in this time." in all[3])
        assertTrue(all[5], "Keep <Video 1> exactly as it is, with the same movement and timing, apart from its new time period and these changes." in all[5])
        assertEquals("The time period is 1923.", PromptSections.sections(PromptSections.fromModel(all[0])!!)["Period"])
        // Written by hand
        assertTrue("The time period is 1850. Everyone's" in PromptSections.forModel("Period: 1850\nActions: A man walks."))
    }

    @Test
    fun oneTimeAtOnce() {
        val board = Board(listOf(anna, time("1923"))).drop(ready("1980s"))
        assertEquals(listOf("1980s"), board.cards.filter { it.section == "Period" }.map { it.name })
        assertEquals(CardRow.WHERE, ready("1980s").row)
        val later = Card.withLater(emptyList(), 2)
        assertEquals(Periods.READY_MADE.size, later.size)
    }

    @Test
    fun aWholeFilm() {
        fun scene(id: String, vararg cards: Card) = Scene(id, Board(cards.toList()))
        val film = Storyboard("f", "Film", listOf(scene("1", anna), scene("2"), scene("3")))
        val dated = film.inTime(film.sameTime("1", null) + "1", ready("1920s"))
        assertTrue(dated.scenes.all { Periods.of(it.board)?.name == "1920s" })
        assertTrue(dated.scenes[1].isEmpty)
        assertEquals("1920s", Periods.of(dated.scenes[0].next("n").board)?.name)
        // A look back in the second: the others are asked about, and stay
        assertEquals(listOf("1", "3"), dated.sameTime("2", ready("1920s")))
        val back = dated.inTime(listOf("2"), ready("Victorian London"))
        assertEquals(listOf("3"), back.sameTime("1", ready("1920s")))
        assertEquals(emptyList<String>(), back.sameTime("2", ready("Victorian London")))
        assertEquals(emptyList<String>(), back.sameTime("2", null))
        assertTrue(dated.inTime(listOf("1", "2", "3"), null).scenes.none { Periods.of(it.board) != null })
        // The clip a film goes on from isn't made again
        assertEquals(listOf("3"), film.copy(film = FilmPlace("x", "clip")).sameTime("2", null))
    }

    @Test
    fun detailsKeepIt() {
        val plan = BoardPrompt.write(Board(listOf(anna, ready("1920s"), walk)), photo)
        assertTrue("time period of the plan" in Details.question(plan, emptyList(), 5))
        val filled = Details.merge(plan, "SCENE | A parlour.\nACTION 1 | <Subject 1> walks slowly to the camera.")!!
        assertTrue(filled, "The time period is the 1920s." in filled)
    }
}

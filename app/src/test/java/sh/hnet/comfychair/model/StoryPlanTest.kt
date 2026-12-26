package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryPlanTest {
    private val anna = Card("a", "People", "Anna", "with red hair", kind = CardKind.PERSON, personId = "pa", sex = Sex.FEMALE)
    private val ben = Card("b", "People", "Ben", kind = CardKind.PERSON, personId = "pb", sex = Sex.MALE)
    private var ids = 0
    private fun read(answer: String) = StoryPlan.read(answer, listOf(anna, ben)) { "n${ids++}" }

    private val answer = """
        TITLE | "Caught in the Rain"
        STYLE | Warm film | Soft romantic film look with fine grain.
        PERSON | man | Old waiter | with a white moustache
        WEARS | Anna | Yellow raincoat | Wears a yellow raincoat and blue jeans.
        **SCENE 1** | 6 seconds
        WHO | Anna, Ben
        PLACE | Rainy street | A narrow city street in heavy rain at dusk.
        ACTION | Anna, Ben | Run for cover | Run along the wet pavement, holding a coat over their heads.
        CAMERA | Tracking shot | The camera follows them from the front.
        SCENE | 5
        WHO | Anna
        PLACE | rainy street | A narrow city street in heavy rain, at dusk.
        ACTION | Anna | Points | Anna points at a lit café window.
        SAYS | Anna | "Quick, in here!"
        SCENE | 7
        PLACE | Café | A small café with steamed-up windows.
        ACTION | Ben, Old waiter | Order | nod to each other
        SOUND | Café sounds | Cups clinking.
    """.trimIndent()

    @Test
    fun aStoryBecomesScenesOfCards() {
        val plan = read(answer)!!
        assertEquals("Caught in the Rain", plan.title)
        assertEquals(listOf(6, 5, 6), plan.scenes.map { it.seconds })
        val (street, points, cafe) = plan.scenes.map { it.board }
        assertEquals(listOf("Anna", "Ben"), street.people.map { it.name })
        assertEquals(listOf("pa", "pb"), street.people.map { it.personId })
        val run = street.cards.first { it.section == "Actions" }
        assertEquals("<Subject 1> and <Subject 2> run along the wet pavement, holding a coat over their heads.", BoardPrompt.words(run, street))
        val coat = street.cards.first { it.name == "Yellow raincoat" }
        assertEquals("<Subject 1> wears a yellow raincoat and blue jeans.", BoardPrompt.words(coat, street))
        assertTrue(points.cards.any { it.name == "Yellow raincoat" })
        assertEquals("<Subject 1> points at a lit café window.", BoardPrompt.words(points.cards.first { it.section == "Actions" }, points))
        assertEquals("Quick, in here!", points.cards.first { it.isSpeech }.text)
        assertEquals(listOf("Ben", "Old waiter"), cafe.people.map { it.name })
        assertFalse(cafe.cards.any { it.name == "Yellow raincoat" })
        assertTrue(plan.scenes.all { s -> s.board.cards.any { it.name == "Warm film" } })
    }

    @Test
    fun scenesInOnePlaceCarryOn() {
        val film = Storyboard("f", "Film", read(answer)!!.scenes)
        assertTrue(film.carriesOn(1))
        assertFalse(film.carriesOn(2))
        assertFalse(film.scenes.any { it.isEmpty })
    }

    @Test
    fun anAnswerWithoutScenesIsNone() {
        assertNull(read("I'm sorry, I can't help with that."))
        assertNull(read(""))
        // Without a place it goes on where it was
        val plan = read("SCENE\nPLACE | A beach\nACTION | Anna | waves\nSCENE\nACTION | Annabel | Sits | sits down")!!
        assertEquals("A beach", plan.scenes[1].board.cards.first { it.section == "Scene" }.text)
        assertTrue(plan.scenes[1].board.people.isEmpty())
        assertEquals(StoryPlan.MAX_SCENES, read("SCENE | 5\nACTION | Anna | Waves | waves\n".repeat(30))!!.scenes.size)
    }

    @Test
    fun theQuestionNamesThePeople() {
        val question = StoryPlan.question("Anna meets Ben", listOf(anna, ben), 4)
        assertTrue("- Anna, a woman, with red hair\n" in question)
        assertTrue("- Ben, a man\n" in question)
        assertTrue("exactly 4 scenes" in question)
        assertTrue("from 2 to 8" in StoryPlan.question("x", emptyList(), null))
    }
}

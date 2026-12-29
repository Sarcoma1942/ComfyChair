package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneRewriteTest {
    private var n = 0
    private val id = { "n${n++}" }
    private val anna = Character("a", "Anna", Sex.FEMALE)
    private val ben = Character("b", "Ben", Sex.MALE)
    private val story = Story("s", text = "Anna flies a kite. \"Come down!\" said Ben.", cast = listOf(anna, ben))

    private fun does(who: String, what: String) = Card(id(), "Actions", what, "${Card.SUBJECT} $what", by = listOf(who))
    private fun says(who: String, what: String) = Card(id(), "Dialogue", what, what, by = listOf(who))
    private fun scene(vararg beats: Card) = Scene(id(), Board(listOf(anna.card(null), ben.card(null), Card("p", "Scene", "Roof", "A flat roof")) + beats + Card(id(), "Style", "Film", "Warm film")), seconds = 9)
    private fun film(vararg scenes: Scene) = Storyboard("f", "Film", scenes.toList())
    private fun repeats(board: Storyboard) = SceneRewrite.repeats(board).mapValues { it.value.before }

    @Test
    fun whatIsShownTwiceIsFound() {
        val film = film(
            scene(does("a", "holds the string of the kite tightly")), scene(does("b", "waves from the garden")),
            scene(does("a", "is holding the kite's string")), scene(does("b", "holds the string of the kite tightly")), scene(does("a", "climbs down the ladder"))
        )
        assertEquals(mapOf(2 to 0), repeats(film))
    }

    @Test
    fun toldAtMoreLengthItsStillTheSame() = assertEquals(mapOf(1 to 0), repeats(film(
        scene(does("b", "lies down on the grass and holds out a hand")), scene(does("b", "lies down on the grass between the wooden shed and tall flower beds holding out his hand"))
    )))

    @Test
    fun nobodySpeaksWhereTheStoryIsSilent() {
        val plan = StoryPlan.readScenes(story.copy(seconds = 17), listOf("SCENE 1 | Kite\nWHO | Anna, Ben\nACTION | Anna | flies a kite\nSAYS | Anna | What a day!\nSAYS | Ben | (no dialogue)"), listOf("Anna flies a kite."), { null }, id)
        assertEquals(listOf("${Card.SUBJECT} flies a kite"), SceneTime.beats(plan.scenes.single().board.cards).map { it.text })
    }

    @Test
    fun furtherApartOnlyTheSameCounts() {
        val between = Array(5) { i -> scene(does("b", listOf("waves", "jumps", "sits down", "laughs", "sneezes")[i])) }
        assertEquals(emptyMap<Int, Int>(), repeats(film(scene(does("a", "looks at the kite")), *between, scene(does("a", "looks at the kite with a smile")))))
        assertEquals(mapOf(6 to 0), repeats(film(scene(does("a", "looks at the kite")), *between, scene(does("a", "looks at the kite")))))
    }

    @Test
    fun linesSaidTwiceCountToo() = assertEquals(mapOf(1 to 0), repeats(film(scene(says("b", "Come down now!")), scene(does("a", "nods"), says("b", "Come down now")))))

    @Test
    fun aSceneIsWrittenAgain() {
        val old = scene(does("a", "holds the string"), says("b", "Come down!"))
        val board = film(scene(does("a", "holds the string")), old)
        val question = SceneRewrite.question(story, board, 1)
        assertTrue("SCENE 1 has shown already" in question && "\"Come down!\"" in question && "<- write this one again" in question)
        val new = SceneRewrite.read(story, old, "SCENE 2 | Anna lets go\nWHO | Anna\nPLACE | Roof\nACTION | Anna | wipes dust off the kite\nCAMERA | Close | The camera is close.\nSCENE 3 | More\nACTION | Ben | runs", "", { null }, id)!!
        // They still say it, nobody is lost, and it's still filmed the same way
        assertEquals(listOf("${Card.SUBJECT} wipes dust off the kite", "Come down!"), SceneTime.beats(new.board.cards).map { it.text })
        assertEquals(listOf("a", "b"), new.board.people.map { it.id })
        assertEquals(1, new.board.cards.count { it.section == "Scene" })
        assertEquals(1, new.board.cards.count { it.section == "Style" })
        assertEquals("Anna lets go", new.title)
        assertEquals(old.id, new.id)
        assertEquals(9, new.seconds)
        assertNull(SceneRewrite.read(story, old, "Sorry, I can't.", "", { null }, id))
    }

    @Test
    fun anAnswerWithoutTheBarsIsReadToo() {
        val old = scene(does("a", "holds the string"), does("b", "runs"))
        val new = SceneRewrite.read(story, old, "SCENE 2 (Roof): Anna lets go\nWHO: Anna, Ben\nPLACE: Roof\nACTION: Anna wipes the kite | Ben holds out his palm\nSAYS:\nCAMERA: Static wide shot", "", { null }, id)!!
        assertEquals(listOf("a", "b"), SceneTime.beats(new.board.cards).map { it.by.single() })
        assertEquals("Anna lets go", new.title)
    }

    @Test
    fun eachDoesTheirOwnPartOfALine() {
        val old = scene(does("a", "holds the string"), does("b", "runs"))
        val beats = SceneTime.beats(SceneRewrite.read(story, old, "SCENE | Up\nWHO | Anna, Ben\nACTION | Anna | keeps her hand steady, Ben ties a knot", "", { null }, id)!!.board.cards)
        assertEquals(listOf("a" to "${Card.SUBJECT} keeps her hand steady", "b" to "${Card.SUBJECT} ties a knot"), beats.map { it.by.single() to it.text })
        val one = SceneTime.beats(SceneRewrite.read(story, old, "SCENE | Up\nWHO | Anna, Ben\nACTION | Anna | looks at the kite, Ben and the clouds", "", { null }, id)!!.board.cards)
        assertEquals(1, one.size)
    }

    @Test
    fun whatComesLaterIsNoImprovement() {
        val again = scene(does("a", "holds the string"))
        val board = film(scene(does("a", "holds the string")), again, scene(does("a", "climbs down the ladder")))
        fun with(what: String) = again.copy(board = again.board.copy(cards = again.board.cards.map { if (it.section == "Actions") it.copy(text = "${Card.SUBJECT} $what") else it }))
        assertTrue(SceneRewrite.isBetter(board, with("wipes dust off the kite")))
        assertTrue(!SceneRewrite.isBetter(board, with("climbs down a ladder")))
    }

    @Test
    fun aWishMayChangeWhoIsInIt() {
        val old = scene(does("a", "holds the string"))
        val new = SceneRewrite.read(story, old, "SCENE | Ben slips\nWHO | Ben\nPLACE | Roof\nACTION | Ben | slips on a tile\nSAYS | Ben | Oops, that hurt!", "Ben slips and says oops", { null }, id)!!
        assertEquals(listOf("b"), new.board.people.map { it.id })
        assertEquals(listOf("${Card.SUBJECT} slips on a tile", "Oops, that hurt!"), SceneTime.beats(new.board.cards).map { it.text })
    }
}

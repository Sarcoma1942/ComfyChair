package sh.hnet.comfychair.model

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StorySceneTest {
    private var ids = 0
    private val newId = { "n${ids++}" }
    private val tom = Character("t", "Tom", Sex.MALE).card(null)
    private val barn = Card("b", "Scene", "Barn", "A barn.")
    private fun act(what: String) = Card(newId(), "Actions", what, "{S} $what", by = listOf("t"))
    private fun say(words: Int) = Card(newId(), "Dialogue", "x", List(words) { if (it % 10 == 9) "end." else "Word" }.joinToString(" "), by = listOf("t"))
    private fun scene(vararg beats: Card, place: Card = barn) = Scene(newId(), Board(listOf(tom, place) + beats), title = "x")
    private fun film(vararg scenes: Scene) = Storyboard("f", "Film", scenes.toList())

    @Test
    fun clipsAreAsLongAsWhatHappens() {
        assertEquals(5, SceneTime.seconds(listOf(act("runs"))))
        assertEquals(6, SceneTime.seconds(listOf(act("runs"), act("jumps"))))
        assertEquals(8, SceneTime.seconds(listOf(act("runs"), say(10))))
        assertEquals(14, SceneTime.seconds(listOf(say(28))))
        assertEquals(5, SceneTime.seconds(emptyList()))
    }

    @Test
    fun whatDoesNotFitBecomesMoreScenes() {
        val speech = say(100)
        val scenes = SceneTime.split(listOf(act("runs"), speech, act("sits")), newId)
        assertTrue(scenes.all { SceneTime.needed(it) <= 14 })
        assertEquals(speech.text, scenes.flatten().filter { it.section == "Dialogue" }.joinToString(" ") { it.text })
        assertEquals("Actions", scenes.first().first().section)
        assertEquals("{S} sits", scenes.last().last().text)
        assertEquals(3, SceneTime.split(List(5) { act("$it") }, newId).size)
        // Without an end to its sentences
        val endless = say(5).copy(text = "word ".repeat(80).trim())
        assertTrue(SceneTime.split(listOf(endless), newId).all { SceneTime.fits(it) })
    }

    @Test
    fun scenesAreCutAndJoined() {
        val film = film(scene(act("runs"), say(8), act("sits")), scene(act("sleeps"), place = barn.copy(id = "c", text = "A house.")))
        assertFalse(film.canJoin(0))
        assertFalse(film.canJoin(1))
        assertTrue(film.canCut(0))
        assertFalse(film.canCut(1))
        val cut = film.cut(0, JSONArray(), newId)
        assertEquals(listOf(1, 2, 1), cut.scenes.map { SceneTime.beats(it.board.cards).size })
        assertTrue(cut.scenes.take(2).all { it.board.people.size == 1 && barn in it.board.cards })
        assertTrue(cut.carriesOn(1))
        assertTrue(cut.canJoin(0))
        val joined = cut.joinNext(0)
        assertEquals(SceneTime.beats(film.scenes[0].board.cards), SceneTime.beats(joined.scenes[0].board.cards))
        assertEquals(1, joined.scenes[0].board.people.size)
        assertEquals(SceneTime.seconds(film.scenes[0].board.cards), joined.scenes[0].seconds)
        // One long line is cut between its sentences
        val line = film(scene(say(20))).cut(0, JSONArray(), newId)
        assertEquals(listOf(10, 10), line.scenes.map { StoryText.words(SceneTime.beats(it.board.cards)[0].text) })
        // Too much for one clip
        assertFalse(film(scene(say(20)), scene(say(20))).canJoin(0))
    }
}

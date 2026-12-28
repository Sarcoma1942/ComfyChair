package sh.hnet.comfychair.model

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FinishTest {
    private fun place(name: String) = Card("p$name", "Scene", name, "in a $name")
    private fun scene(id: String, place: String?, link: SceneLink = SceneLink.AUTO) = Scene(id, Board(cards = listOfNotNull(place?.let(::place))), link = link)

    @Test
    fun isKeptAsItWas() {
        val finish = Finish("Our film\nPart one", "Anna\n\nBen", true, "a.audio", "Waltz", 0.5f, 0.25f)
        assertEquals(finish, Finish.fromJson(JSONObject(finish.toJson().toString())))
        assertEquals(Finish(), Finish.fromJson(JSONObject()))
        assertTrue(Finish(musicLoud = 0.9f).isPlain)
        assertFalse(Finish(fades = true).isPlain)
        assertFalse(finish.isPlain)
    }

    @Test
    fun creditsComeInPages() {
        assertEquals(listOf("Starring\nAnna", "Thanks"), Finish(credits = "Starring\n Anna \n \n\nThanks\n").pages)
        assertEquals(listOf(8, 3), Finish(credits = (1..11).joinToString("\n")).pages.map { it.lines().size })
        assertEquals(emptyList<String>(), Finish(credits = " \n\n ").pages)
    }

    @Test
    fun clipsFadeInAndOut() {
        assertEquals(500, Finish.fadeMs(8000))
        assertEquals(250, Finish.fadeMs(1000))
        fun at(ms: Int) = Finish.level(ms.toFloat(), 4000, 500, 500)
        assertEquals(listOf(0f, 0.5f, 1f, 1f, 0.5f, 0f, 0f), listOf(0, 250, 500, 3500, 3750, 4000, 4100).map(::at))
        assertEquals(1f, Finish.level(0f, 4000, 0, 0))
    }

    @Test
    fun musicLastsAsLongAsTheFilm() {
        assertEquals(listOf(Finish.Stretch(0, 4000), Finish.Stretch(4000, 4000), Finish.Stretch(8000, 1500)), Finish.stretches(4000, 9500))
        assertEquals(listOf(Finish.Stretch(0, 9500)), Finish.stretches(60_000, 9500))
        assertEquals(listOf(Finish.Stretch(0, 4000)), Finish.stretches(4000, 4050))
        assertEquals(emptyList<Finish.Stretch>(), Finish.stretches(0, 9500))
        assertEquals(1f, Finish.musicLevel(0f, 20_000))
        assertEquals(0.5f, Finish.musicLevel(18_750f, 20_000))
        assertEquals(0f, Finish.musicLevel(20_000f, 20_000))
    }

    @Test
    fun scenesThatCarryOnAreNotFadedApart() {
        val scenes = listOf(scene("1", "park"), scene("2", "park"), scene("3", "bar"), scene("4", "bar", SceneLink.NEW_SHOT))
        assertEquals(setOf(1), Finish.straightOn(Storyboard("b", "B", scenes)))
        // In a film nothing may be known of a clip, and a cut one is gone on from
        assertEquals(setOf(1, 5), Finish.straightOn(scenes + listOf(null, null), setOf(4)))
        assertEquals(setOf(1), Finish.straightOn(listOf(null, scene("2", "park")), emptySet()))
    }

    @Test
    fun castHasEverybodyOnce() {
        val anna = Card("1", "People", "Anna", "", kind = CardKind.PERSON, roles = listOf("Red"))
        val wolf = Card("2", "People", "Wolf", "", kind = CardKind.PERSON, roles = listOf("Wolf"))
        assertEquals(listOf("Anna" to "Red", "Wolf" to null), Finish.cast(listOf(Board(cards = listOf(anna)), Board(cards = listOf(wolf, anna)))))
    }
}

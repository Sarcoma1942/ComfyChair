package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NarrationTest {
    private val anna = Card("a", "People", "Mia", "", kind = CardKind.PERSON, roles = listOf("Anna"))
    private fun act(text: String) = Card("x" + text.length, "Actions", "", "${Card.SUBJECT} $text", by = listOf("a"))
    private fun says(text: String) = Card("s" + text.length, "Dialogue", "", text, by = listOf("a"))
    private fun scene(id: String, vararg cards: Card, seconds: Int = 8) = Scene(id, Board(cards = listOf(anna) + cards), seconds = seconds, title = "Scene $id")

    @Test
    fun scenesAreToldByTheStorysNames() {
        val scene = Narration.of(scene("1", act("opens the door"), says("Is anybody there?")))
        assertEquals(listOf("Anna opens the door", "Anna says: \"Is anybody there?\""), scene.beats)
        assertEquals(3, scene.spoken)
        assertFalse(scene.late)
        assertTrue(Narration.of(scene("2", says("Hello!"), act("waves"))).late)
    }

    @Test
    fun thereIsOnlyRoomWhereNobodyTalksAllTheTime() {
        assertEquals(16, Narration.of(scene("1", act("runs"))).room)
        assertTrue(Narration.of(scene("1", act("runs"), says("Come on then"))).room in 8..12)
        assertEquals(0, Narration.of(scene("1", says("one two three four five six seven eight nine ten eleven twelve thirteen fourteen"))).room)
    }

    @Test
    fun longFilmsAreAskedAboutAPieceAtATime() {
        val story = (1..60).joinToString(" ") { "Then thing number $it happened to Anna." }
        val scenes = (1..24).map { Narration.of(scene("$it", act("runs"))) }
        val questions = Narration.questions("Title", story, scenes)
        assertEquals(3, questions.size)
        assertEquals(scenes.map { it.key }, questions.flatMap { it.keys })
        assertTrue("number 1 " in questions[0].text && "number 60 " !in questions[0].text)
        assertTrue("number 60 " in questions[2].text && "number 1 " !in questions[2].text)
        assertTrue("opens the story" in questions[0].text && "opens the story" !in questions[1].text)
        assertTrue((1..60).all { n -> questions.any { "number $n " in it.text } })
    }

    @Test
    fun answersAreReadForgivingly() {
        val keys = listOf("a", "b", "c", "d")
        assertEquals(mapOf("a" to "Every evening he lit the lamp.", "b" to "", "c" to "Nobody came.", "d" to "He waited \"for her\"."), Narration.read("Here it is:\n1 | Every evening he lit the lamp.\n**2** | -\nScene 3: \"Nobody came.\" (2 words)\n4. He waited \"for her\".\n5 | too many", keys, listOf(16, 16, 16, 16)))
        // What there's no time for goes, as far as the rest is still a sentence
        assertEquals(mapOf("a" to "They waited until the fog lifted.", "b" to "One two three four five six seven eight nine ten eleven twelve.", "c" to ""), Narration.read("1 | They waited until the fog lifted; he walked her back up the lane to the house of her aunt.\n2 | One two three four five six seven eight nine ten eleven twelve.\n3 | Nobody came.", keys, listOf(9, 9, 0)))
        assertNull(Narration.read("I can't do that.", keys, emptyList()))
    }

    @Test
    fun linesStayWithTheirScenesAndApart() {
        fun line(clip: Long, long: Long, late: Boolean = false) = Narration.Line(clip, 8000, long, late)
        assertEquals(listOf(400L, 8400L, 19_600L), Narration.starts(listOf(line(0, 5000), line(8000, 5000), line(16_000, 4000, late = true)), 24_000))
        // One that's too long pushes the next
        assertEquals(listOf(400L, 9750L), Narration.starts(listOf(line(0, 9000), line(8000, 3000)), 16_000))
        // The last one has to end with the film
        assertEquals(listOf(400L, 10_000L), Narration.starts(listOf(line(0, 5000), Narration.Line(10_500, 5500, 6000, false)), 16_000))
        assertEquals(emptyList<Long>(), Narration.starts(emptyList(), 16_000))
    }

    @Test
    fun otherSoundsMakeWay() {
        val spans = listOf(1000L..3000L)
        assertEquals(1f, Narration.under(0f, spans, 0.35f))
        assertEquals(0.35f, Narration.under(2000f, spans, 0.35f), 0.001f)
        assertEquals(0.675f, Narration.under(875f, spans, 0.35f), 0.001f)
        assertEquals(1f, Narration.under(4000f, spans, 0.35f))
        assertEquals(1f, Narration.under(2000f, emptyList(), 0.35f))
    }

    @Test
    fun aNarratorIsKeptWithTheFilm() {
        val finish = Finish(voice = "acted:emma", voiceName = "Emma", voiceLoud = 0.5f, lines = mapOf("1" to "Once.", "2" to ""))
        assertEquals(finish, Finish.fromJson(org.json.JSONObject(finish.toJson().toString())))
        assertFalse(finish.isPlain)
        assertTrue(finish.copy(voice = "").isPlain)
        assertTrue(finish.copy(lines = mapOf("1" to " ")).isPlain)
    }
}

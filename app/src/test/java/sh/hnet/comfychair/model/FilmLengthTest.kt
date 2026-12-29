package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FilmLengthTest {
    private var ids = 0
    private val newId = { "n${ids++}" }
    private val kitchen = Card("k", "Scene", "Kitchen", "A kitchen.")
    private val hill = Card("h", "Scene", "Hill", "A hill.")
    private val cast = listOf(Character("a", "Anna", Sex.FEMALE), Character("t", "Tom", Sex.MALE))
    private fun story(seconds: Int) = Story("s", seconds = seconds, cast = cast, places = listOf(kitchen, hill))
    private fun prose(sentences: Int) = List(sentences) { "Anna walked along the river and Tom threw stone number $it." }.chunked(5).joinToString("\n\n") { it.joinToString(" ") }
    private fun film(seconds: Int, answer: String) = Storyboard("f", "Film", StoryPlan.readScenes(story(seconds), listOf(answer), emptyList(), { null }, newId).scenes)
    private fun scene(i: Int, place: String, vararg lines: String) = "SCENE | Scene $i\nWHO | Anna, Tom\nPLACE | $place\n" + lines.joinToString("\n")
    private fun said(film: Storyboard) = film.scenes.flatMap { s -> s.board.cards.filter { it.isSpeech }.map { it.text } }

    @Test
    fun aFilmIsAsLongAsAsked() {
        for (seconds in 60..3600 step 30) {
            val clips = FilmLength.clips(seconds)
            assertEquals(seconds, FilmLength.total(seconds))
            val each = FilmLength.each(seconds, List(clips) { (it % 9).toFloat() })
            assertEquals(seconds, each.sum())
            assertTrue(each.all { it == 8 || it == 9 })
        }
        assertEquals(14, FilmLength.clips(120))
        assertEquals(32, FilmLength.total(30))
        // The fullest get the longer time
        assertEquals(listOf(8, 9, 8), FilmLength.each(25, listOf(3f, 8.5f, 6f)))
    }

    @Test
    fun theLengthsSuitTheStory() {
        // Even with next to nothing in it there's a choice
        assertEquals(9..120, FilmLength.range(0))
        assertEquals(9..120, FilmLength.range(20))
        assertEquals(9, FilmLength.range(1200).first)
        assertEquals(17, FilmLength.range(1500).first)
        assertEquals(1260, FilmLength.range(1500).last)
        assertEquals(3600, FilmLength.range(4800).last)
        assertEquals(360..3600, FilmLength.range(50_000))
        assertEquals(17, FilmLength.suits(20))
        assertEquals(60, FilmLength.suits(70))
    }

    @Test
    fun theLengthGoesUpAndDown() {
        val all = generateSequence(9) { s -> FilmLength.longer(s).takeIf { it != s } }.toList()
        assertEquals(listOf(9, 17, 26, 34, 43, 51, 60, 90, 120), all.take(9))
        assertEquals(3600, all.last())
        // By a clip, until it's a minute
        assertEquals((1..7).toList(), all.take(7).map(FilmLength::clips))
        assertEquals(all, generateSequence(3600) { s -> FilmLength.shorter(s).takeIf { it != s } }.toList().reversed())
        // From a length that isn't one of them
        assertEquals(34, FilmLength.longer(30))
        assertEquals(26, FilmLength.shorter(30))
    }

    @Test
    fun everyPieceHasItsClips() {
        for (sentences in listOf(1, 3, 12, 90, 700)) for (clips in listOf(4, 7, 14, 71)) {
            val text = prose(sentences)
            val parts = FilmLength.parts(text, clips)
            assertEquals("$sentences $clips", clips, parts.sumOf { it.clips })
            assertTrue(parts.all { it.clips > 0 && it.text.isNotBlank() })
            assertEquals(StoryText.words(text), parts.sumOf { StoryText.words(it.text) })
        }
        assertEquals(StoryPart("x", "y", 3), StoryPart.fromJson(StoryPart("x", "y", 3).toJson()))
        assertEquals(90, Story.fromJson(story(90).toJson())?.seconds)
        assertEquals("One.\n\nTwo.", StoryText.whole("Chapter 1\n\nOne.\n\nChapter 2\n\nTwo."))
    }

    @Test
    fun tooManyScenesAreMadeOne() {
        val answer = (1..12).joinToString("\n") { scene(it, if (it <= 6) "Kitchen" else "Hill", "ACTION | Anna | does thing $it", if (it % 3 == 0) "SAYS | Tom | This is line number $it now." else "") }
        val film = film(60, answer)
        assertEquals(7, film.scenes.size)
        assertEquals(60, film.scenes.sumOf { it.seconds })
        assertEquals(4, said(film).size)
        assertEquals(12, film.scenes.sumOf { s -> s.board.cards.count { it.section == "Actions" } })
        assertTrue(film.scenes.all { s -> s.board.cards.count { it.section == "Scene" } == 1 && SceneTime.needed(s.board.cards) <= 10 })
    }

    @Test
    fun whatIsSaidIsNeverLeftOut() {
        val lines = arrayOf("ACTION | Anna | opens the door", "SAYS | Tom | One two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen.", "ACTION | Tom | sits", "ACTION | Anna | waves", "ACTION | Anna | turns")
        val film = film(60, (1..7).joinToString("\n") { i -> scene(i, if (i % 2 == 0) "Hill" else "Kitchen", *lines.map { if (it.startsWith("ACTION")) "$it $i" else it.dropLast(1) + " $i." }.toTypedArray()) })
        assertEquals(7, film.scenes.size)
        assertEquals(60, film.scenes.sumOf { it.seconds })
        assertEquals(7, said(film).size)
    }

    @Test
    fun fullScenesAreMadeShorter() {
        val film = film(60, (1..9).joinToString("\n") { scene(it, "Hill", "ACTION | Anna | runs $it", "ACTION | Tom | jumps $it", if (it == 4) "SAYS | Tom | Wait for me!" else "") })
        assertEquals(7, film.scenes.size)
        assertEquals(60, film.scenes.sumOf { it.seconds })
        assertEquals(listOf("Wait for me!"), said(film))
        // Every scene is still in it
        assertEquals((1..9).toList(), film.scenes.flatMap { s -> s.title.split("; ").map { it.removePrefix("Scene ").toInt() } })
    }

    @Test
    fun tooFewScenesAreCut() {
        val film = film(60, (1..4).joinToString("\n") { scene(it, "Hill", "ACTION | Anna | runs $it", "ACTION | Tom | jumps $it") })
        assertEquals(7, film.scenes.size)
        assertEquals((1..4).flatMap { listOf("{S} runs $it", "{S} jumps $it") }, film.scenes.flatMap { s -> SceneTime.beats(s.board.cards).map { it.text } })
        // There's no more in it than this
        assertEquals(1, film(60, scene(1, "Hill", "ACTION | Anna | runs")).scenes.size)
    }

    @Test
    fun speechAmongTheActions() {
        val film = film(30, "SCENE 1 | Hello\nWHO | Anna, Tom\nPLACE | Hill\nACTION | Anna | wipes her face slowly | says to nobody | \"I never wanted a dog,\"\nSCENE 2 | Rain\nPLACE | Kitchen\nACTION | Tom | calls Rex over | sits down")
        assertEquals(listOf("I never wanted a dog."), said(film))
        assertEquals(listOf("{S} wipes her face slowly", "{S} calls Rex over", "{S} sits down"), film.scenes.flatMap { s -> s.board.cards.filter { it.section == "Actions" }.map { it.text } })
    }

    @Test
    fun aSceneMadeOneWithAnotherIsNotLost() {
        val lines = (1..9).map { scene(it, "Hill", "ACTION | Anna | runs $it", "ACTION | Tom | jumps $it", "ACTION | Tom | sits $it", if (it % 2 == 0) "SAYS | Anna | Look at number $it over there, will you?" else "") }
        val film = film(60, lines.joinToString("\n"))
        assertEquals((1..9).toList(), film.scenes.flatMap { s -> s.title.split("; ") }.distinct().map { it.removePrefix("Scene ").toInt() })
        assertEquals(4, said(film).size)
    }

    @Test
    fun aStoryFullOfTalkKeepsToItsLength() {
        fun line(i: Int, k: Int) = List(24) { "word$i$k$it" }.joinToString(" ") + "."
        val film = film(60, (1..7).joinToString("\n") { i -> scene(i, "Hill", "ACTION | Anna | waves $i", "SAYS | Tom | ${line(i, 1)}", "SAYS | Anna | ${line(i, 2)}") })
        assertEquals(60, film.scenes.sumOf { it.seconds })
        // Something of every scene, and no line cut short
        assertEquals((1..7).map { "Scene $it" }, film.scenes.map { it.title })
        assertTrue(said(film).all { StoryText.words(it) == 24 })
    }

    @Test
    fun theQuestionAsksForThatMany() {
        fun question(words: Int, clips: Int) = StoryPlan.scenesQuestion(story(60), prose(words / 10), "", clips)
        assertTrue("exactly 5 scenes, in order. That is not enough" in question(900, 5))
        assertTrue("exactly 5 scenes, in order, that together" in question(150, 5))
        assertTrue("exactly 1 scene, in order" in question(900, 1))
        assertTrue("time to spare" in question(50, 5))
        assertTrue("up to SCENE 5" in question(150, 5))
        assertFalse("Number the scenes" in question(150, 0))
        assertFalse("in exactly" in question(150, 0))
        assertFalse("lasts 8 seconds" in question(150, 0))
    }
}

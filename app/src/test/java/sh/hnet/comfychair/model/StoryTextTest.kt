package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryTextTest {
    private fun prose(words: Int) = List(words / 10) { "Anna walked down the long road and saw a bird." }.chunked(4).joinToString("\n\n") { it.joinToString(" ") }

    @Test
    fun headingsMakeChapters() {
        val text = "My Tale\nby me\n\nChapter 1\n\nIt rained.\n\nCHAPTER TWO: The Farm\n\nThe sun came out.\n\n***\n\nLater it set.\n\nEpilogue\n\nAll was well."
        assertEquals(listOf("Chapter 1", "CHAPTER TWO: The Farm", "Epilogue"), StoryText.chapters(text).map { it.first })
        assertEquals("The sun came out.\n\nLater it set.", StoryText.chapters(text)[1].second)
        // A part and its first chapter
        assertEquals(listOf("Part One: Chapter 1", "Chapter 2"), StoryText.chapters("Part One\n\nChapter 1\n\nHe ran.\n\nChapter 2\n\nHe slept.").map { it.first })
        assertEquals(listOf("The Start"), StoryText.chapters("# The Start\nHe ran.").map { it.first })
        assertEquals(listOf("I", "II"), StoryText.chapters("I\n\nHe ran.\n\nII\n\nHe slept.").map { it.first })
        // Not every line that begins like one is a heading
        assertEquals(1, StoryText.chapters("Part of me wanted to go home.\n\nChapter and verse, he told me everything.\n\nAct normal, she said.").size)
    }

    @Test
    fun aLongStoryWithoutHeadingsIsCutBetweenParagraphs() {
        val chapters = StoryText.chapters(prose(5000))
        assertEquals(5, chapters.size)
        assertTrue(chapters.all { it.first.isEmpty() && StoryText.words(it.second) in 800..1300 })
        assertEquals(5000, chapters.sumOf { StoryText.words(it.second) })
        assertEquals(listOf("Chapter 1 (1)", "Chapter 1 (2)"), StoryText.chapters("Chapter 1\n\n" + prose(2000)).map { it.first })
    }

    @Test
    fun nothingIsLostInTheParts() {
        for (highlights in listOf(false, true)) for (text in listOf(prose(1100), prose(1100).replace("\n\n", " "), "word ".repeat(900), "“Go!”\n\n".repeat(400))) {
            val parts = StoryText.parts(text, highlights)
            assertEquals(StoryText.words(text), parts.sumOf(StoryText::words))
            assertTrue(parts.toString(), highlights || parts.all { StoryText.words(it) <= 260 })
        }
        assertEquals(listOf("Hi."), StoryText.parts("Hi.", false))
    }

    @Test
    fun brokenLinesArePutTogether() {
        val wrapped = "It was a dark and stormy night, and the rain fell in torrents,\nexcept at occasional intervals, when it was checked by a vio-\nlent gust of wind which swept up the streets of London.\n\nThen it stopped."
        assertEquals("It was a dark and stormy night, and the rain fell in torrents, except at occasional intervals, when it was checked by a violent gust of wind which swept up the streets of London.\n\nThen it stopped.", StoryText.clean(wrapped))
        // A line for each speaker stays one
        assertEquals("“Hello,” said Tom.\n\n“Hi,” said Ann.", StoryText.clean("\uFEFF“Hello,” said Tom.\r\n“Hi,” said Ann.\r\n"))
        assertEquals("", StoryText.clean(" \n\n "))
    }

    @Test
    fun filesAreRead() {
        assertEquals("Café", StoryText.decode("Café".toByteArray()))
        assertEquals("Café “x”", StoryText.decode("Café “x”".toByteArray(charset("windows-1252"))))
        assertEquals("Café", StoryText.decode(byteArrayOf(-1, -2) + "Café".toByteArray(Charsets.UTF_16LE)))
        assertNull(StoryText.decode(byteArrayOf(80, 75, 3, 4, 0, 0, 0)))
        assertNull(StoryText.decode(ByteArray(0)))
    }

    @Test
    fun whatCameBeforeIsShort() {
        assertTrue(StoryText.words(StoryText.ending(prose(500))) in 30..40)
        assertEquals("Hi there.", StoryText.ending("Hi there."))
        assertEquals("", StoryText.ending(""))
    }

    @Test
    fun aStoryIsKept() {
        val story = Story("s", "T", "Text", true, listOf(StoryPart("a", "b"), StoryPart("c")), listOf(Character("1", "Tom", Sex.MALE, "x", "y", listOf("Dad"), "p", true)),
            listOf(Card("k", "Scene", "Barn", "A barn")), Card("z", "Style", "Old", "Old film"), listOf(Chapter("c", "One", "t", listOf(StoryPart("q")), "b")))
        assertEquals(story, Story.fromJson(org.json.JSONObject(story.toJson().toString())))
        assertFalse(story.isRead)
    }
}

package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryWriterTest {
    private val body = "Bob ran into the bank with a big sack in his hand.\n\n\"Nobody move!\" he shouted.\n\nJim dropped the lamp and it rolled over the floor to the feet of the clerk."

    @Test
    fun theStoryIsFoundInTheAnswer() {
        for (start in listOf("TITLE | The Bank Job\n\n", "**Title: \"The Bank Job\"**\n\n", "# The Bank Job\n\n", "The Bank Job\n\n", "THE BANK JOB\nPLAN | Money | The lamp falls\n\n", "THE BANK JOB | Two thieves and a very long description of it | A lamp\n\nPLAN | Money | b\n\n", "TITLE | The Bank Job\nPLAN | Money | The lamp falls | The clerk is their mother\n\n", "Here's your story:\n\nTITLE | The Bank Job\n---\n", "<think>\nHm.\n</think>\nTITLE | The Bank Job\n\nTHE STORY\n"))
            for (end in listOf("", "\n\n**The End**", "\n\n---")) {
                val written = StoryWriter.read(start + body + end)!!
                assertEquals("The Bank Job", written.title)
                assertEquals(body, written.text)
            }
        assertEquals(body, StoryWriter.read("\"Stop!\"\n\n$body")!!.text.removePrefix("\"Stop!\"\n\n"))
        assertEquals("", StoryWriter.read(body)!!.title)
        assertNull(StoryWriter.read("I'm sorry, I can't help with that."))
        assertNull(StoryWriter.read(""))
    }

    @Test
    fun theQuestionSaysWhoAndHowLong() {
        val question = StoryWriter.newQuestion("They rob a bank", listOf(StoryWriter.Player("Bob", Sex.MALE), StoryWriter.Player("Kim", Sex.UNSET)), 2)
        assertTrue("- Bob, a man\n- Kim, a person\n" in question && "2 minutes" in question && "360 words" in question && "They rob a bank" in question)
        assertTrue("Edwardian England in the 1900s" in StoryWriter.newQuestion("They rob an edwardian bank", emptyList(), 1))
        assertFalse("THE TIME" in StoryWriter.newQuestion("They rob a bank", emptyList(), 1))
        assertFalse("THESE PEOPLE" in StoryWriter.newQuestion("x", emptyList(), 1))
        assertTrue("Make it funnier" in StoryWriter.changeQuestion("T", body, " Make it funnier ") && body in StoryWriter.changeQuestion("", body, "x"))
    }

    @Test
    fun everyLengthSuitsItsFilm() = StoryWriter.MINUTES.forEach { assertTrue(it * 60 in FilmLength.range(StoryWriter.words(it) * 2 / 3)) }

    @Test
    fun whatItWasIsKept() {
        val story = Story("s", idea = "x", before = "y")
        assertEquals(story, Story.fromJson(story.toJson()))
    }
}

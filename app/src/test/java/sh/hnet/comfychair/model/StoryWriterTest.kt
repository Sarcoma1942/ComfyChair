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
        for (spot in StoryWriter.Spot.entries) StoryWriter.changeQuestion("T", body, " Make it funnier ", spot).let { assertTrue("Remember what is wanted: Make it funnier" in it && "[2] \"Nobody move!\" he shouted." in it) }
        assertEquals(StoryWriter.Spot.START, StoryWriter.spot("It should begin in a pub"))
        assertEquals(StoryWriter.Spot.ENDING, StoryWriter.spot("Give it a sad ending"))
        assertEquals(StoryWriter.Spot.ALL, StoryWriter.spot("Make it funnier, my friend"))
    }

    @Test
    fun everyLengthSuitsItsFilm() = StoryWriter.MINUTES.forEach { assertTrue(it * 60 in FilmLength.range(StoryWriter.words(it) * 2 / 3)) }

    @Test
    fun whatItWasIsKept() {
        val story = Story("s", idea = "x", before = "y")
        assertEquals(story, Story.fromJson(story.toJson()))
    }

    @Test
    fun onlyWhatChangesIsChanged() {
        val (first, second, third) = StoryText.paragraphs(body)
        val written = StoryWriter.change("The Bank Job", body, "PLAN | It gets funnier\nTITLE | The Cake Job\n\n**[2]** \"Hands up, or I sing!\" he shouted.\n[2+] He sang.\nIt was awful.\n[9] They left.")!!
        assertEquals("The Cake Job", written.title)
        assertEquals(listOf(first, "\"Hands up, or I sing!\" he shouted.", "He sang.", "It was awful.", third, "They left."), StoryText.paragraphs(written.text))
        assertEquals(listOf(second to "\"Hands up, or I sing!\" he shouted.\n\nHe sang.\n\nIt was awful.", "" to "They left."), StoryWriter.differences(body, written.text))
        assertEquals("$first\n\n$third", StoryWriter.change("", body, "[2] CUT")!!.text)
        assertEquals("It rained.\n\n$body", StoryWriter.change("", body, "[0+] It rained.")!!.text)
        assertEquals("It rained.\n\n$first\n\n$second\n\n$third", StoryWriter.change("", body, "[1] It rained.\n[2] $first\n[3] $second")!!.text)
        assertNull(StoryWriter.change("", body, "[2] $second"))
        assertNull(StoryWriter.change("", body, "I'm sorry, I can't."))
        assertEquals(emptyList<Pair<String, String>>(), StoryWriter.differences(body, body))
    }

    @Test
    fun theNewPartGoesWhereItBelongs() {
        val (first, second, third) = StoryText.paragraphs(body)
        fun told(answer: String) = StoryWriter.change("The Bank Job", body, answer)?.let { StoryText.paragraphs(it.text) }
        assertEquals(listOf("A pub.", "\"Tonight!\"", first, second, third), told("WHERE | START\nPLAN | A pub\n\nA pub.\n\n\"Tonight!\"\n\n$first\n\n$second"))
        assertEquals(listOf(first, "It rains.", second, third), told("AFTER 1\nPLAN | x\n\nIt rains."))
        assertEquals(listOf(first, "They cry."), told("WHERE | 2-3, the ending\nPLAN | x\n\n[2] They cry.\n\nThe End"))
        assertEquals(listOf(first, "He sang.", third), told("WHERE | 2\n\nHe sang."))
        val long = "Everything is different here and a clown does the talking, over and over again."
        assertEquals(listOf(long, second), told("WHERE | ALL\nTITLE | Clowns\n\n$long\n\n$second"))
        assertNull(told("WHERE | ALL\n\nShort."))
        assertNull(told("WHERE | START\nPLAN | x\n\n$first\n\n$second"))
    }
}

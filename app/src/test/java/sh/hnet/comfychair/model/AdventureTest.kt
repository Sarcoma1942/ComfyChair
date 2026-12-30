package sh.hnet.comfychair.model

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdventureTest {
    private val words = "Anna runs down the dark hall of the old house. A door slams behind her. \"Who is there?\" she shouts. Something heavy is coming up the stairs, one step at a time."
    private val answer = "TITLE | The Long Night\n\n$words\n\nCHOICE | WORKS | Climb out of the window | she reaches the roof\n" +
        "**CHOICE | COSTS | Hide under the bed.** | it finds her shoe\nCHOICE 3: ENDS | Open the door | it was waiting\n\nWhat will Anna do?"
    private val begun = Adventure("a", "A haunted house", listOf("Anna" to Sex.FEMALE), length = 4, pages = listOf(Page("1")), openId = "1")

    private fun Adventure.told(id: String, choices: List<Choice> = listOf(Choice("Run", Fate.WORKS, "she gets away"), Choice("Hide", Fate.COSTS), Choice("Fight", Fate.ENDS, "it's too strong"))): Adventure =
        with(id) { it.copy(text = "$words Page $id.", choices = choices) }

    private fun read(adventure: Adventure, answer: String) = AdventureWriter.read(adventure, adventure.open!!, answer) { it }

    @Test
    fun aPageAndItsChoicesAreRead() {
        val on = begun.told("1").choose("1", "Run", "2")
        val page = read(on, answer)!!
        assertEquals("The Long Night", page.title)
        assertEquals(words, page.text)
        assertEquals(listOf("Climb out of the window", "Hide under the bed", "Open the door"), page.choices.map { it.text })
        assertEquals(listOf(Fate.WORKS, Fate.COSTS, Fate.ENDS), page.choices.map { it.fate })
        assertEquals("she reaches the roof", page.choices[0].secret)
        assertNull(page.ending)
    }

    @Test
    fun nobodyDiesOnTheFirstPageAndOneChoiceAlwaysWorks() {
        assertEquals(listOf(Fate.WORKS, Fate.COSTS, Fate.COSTS), read(begun, answer)!!.choices.map { it.fate })
        val on = begun.told("1").choose("1", "Run", "2")
        assertEquals(listOf(Fate.ENDS, Fate.WORKS), read(on, "$words\nCHOICE | ENDS | Jump\nCHOICE | ENDS | Swim")!!.choices.map { it.fate })
    }

    @Test
    fun withoutChoicesOrWordsItIsNoPage() {
        assertNull(read(begun, words))
        assertNull(read(begun, "I can't write that.\nCHOICE | WORKS | Run\nCHOICE | COSTS | Hide"))
    }

    @Test
    fun aFatalChoiceEndsTheStoryAndTheLastPageToo() {
        val on = begun.told("1").choose("1", "Run", "2").told("2")
        val dead = on.choose("2", "Fight", "3")
        assertEquals(Ending.BAD, read(dead, answer)!!.ending)
        assertTrue(read(dead, answer)!!.choices.isEmpty())
        val question = AdventureWriter.question(dead, dead.open!!)
        assertTrue("it's too strong" in question && "Write no choices" in question && "CHOICE |" !in question)
        val last = on.choose("2", "Run", "3").told("3").choose("3", "Run", "4")
        assertEquals(Ending.GOOD, read(last, words)!!.ending)
    }

    @Test
    fun whatTheReaderThoughtOfMayEndIt() {
        val on = begun.told("1").choose("1", "Drink the poison", "2")
        assertTrue(on.page("1")!!.choices.last().own)
        assertEquals(Ending.BAD, read(on, "$words\nENDING | BAD")!!.ending)
        assertNull(read(on, answer)!!.ending)
        assertTrue("Drink the poison" in AdventureWriter.question(on, on.open!!))
    }

    @Test
    fun aWayTakenBeforeIsTakenAgain() {
        val there = begun.told("1").choose("1", "Run", "2").told("2").copy(openId = "1")
        assertEquals("2", there.choose("1", "Run", "new").openId)
        assertEquals(2, there.choose("1", "Run", "new").pages.size)
        val other = there.choose("1", "Hide", "3")
        assertEquals(listOf("1", "3"), other.path("3").map { it.id })
        assertEquals("Hide", other.chosen(other.open!!)!!.text)
    }

    @Test
    fun aPageWrittenAgainLosesWhatCameAfterIt() {
        val on = begun.told("1").choose("1", "Run", "2").told("2").choose("2", "Hide", "3").told("3")
        val again = on.unwrite("2")
        assertEquals(listOf("1", "2"), again.pages.map { it.id })
        assertEquals("2", again.openId)
        assertFalse(again.page("2")!!.written)
        assertEquals("Run", again.chosen(again.page("2")!!)!!.text)
    }

    @Test
    fun itIsKept() {
        val on = begun.told("1").choose("1", "Run", "2").with("2") { it.copy(text = words, ending = Ending.BAD, boardId = "b", seen = true) }
        assertEquals(on, Adventure.fromJson(JSONObject(on.toJson().toString())))
    }

    @Test
    fun aPageHasTheClipsAskedFor() {
        for (clips in Adventure.CLIPS) assertEquals(clips, FilmLength.clips(AdventureWriter.story(begun.told("1").copy(clips = clips), begun.told("1").open!!).seconds))
        assertNotNull(Storyboard.fromJson(Storyboard("s", "", emptyList(), page = true).toJson())?.takeIf { it.page })
    }
}

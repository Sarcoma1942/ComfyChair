package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageRewriteTest {
    private val text = "Anna runs down the hall. \"Who is there?\" she shouts. A door slams!\n\nSomething heavy comes up the stairs... It breathes."
    private val parts = PageRewrite.sentences(text)

    @Test
    fun sentencesAreFound() {
        assertEquals(
            listOf("Anna runs down the hall.", "\"Who is there?\" she shouts.", "A door slams!", "Something heavy comes up the stairs...", "It breathes."),
            parts.map { text.substring(it) }
        )
        assertEquals(listOf("安娜跑了。", "门关上了！"), "安娜跑了。门关上了！".let { t -> PageRewrite.sentences(t).map { t.substring(it) } })
        assertEquals(listOf("\"Shit!\" Anna screams.", "\"Run!\"", "A door slams far away behind them."), "\"Shit!\" Anna screams. \"Run!\" A door slams far away behind them.".let { t -> PageRewrite.sentences(t).map { t.substring(it) } })
        assertTrue(PageRewrite.sentences("  ").isEmpty())
    }

    @Test
    fun neighboursArePicked() {
        assertEquals(2..2, PageRewrite.pick(null, 2))
        assertEquals(1..2, PageRewrite.pick(2..2, 1))
        assertEquals(1..4, PageRewrite.pick(1..2, 4))
        assertEquals(2..4, PageRewrite.pick(1..4, 1))
        assertEquals(1..3, PageRewrite.pick(1..4, 4))
        assertEquals(2..2, PageRewrite.pick(1..4, 2))
        assertNull(PageRewrite.pick(2..2, 2))
    }

    @Test
    fun onlyThePartIsAskedFor() {
        val adventure = Adventure("a", pages = listOf(Page("1", text = "Before."))).choose("1", "Eat the lamp", "2").with("2") { it.copy(text = text) }
        val question = PageRewrite.question(adventure, adventure.open!!, text, parts[2], "Make this more scary")
        assertTrue("shouts. [[A door slams!]]" in question && "Make this more scary" in question && "Eat the lamp" in question)
        assertFalse("[[" in PageRewrite.question(adventure, adventure.open!!, text, text.indices, "Funnier"))
    }

    @Test
    fun theNewWordsAreRead() {
        fun read(answer: String) = PageRewrite.read(text, parts[2], answer)
        assertEquals("The door bursts.", read("Here's the new part:\n\n\"The door bursts.\""))
        assertEquals("The door bursts.", read(text.replace("A door slams!", "[[The door bursts.]]")))
        assertEquals("The door bursts.", read(text.replace("A door slams!", "The door bursts.")))
        assertEquals("\"Run!\" Ben yells.", read("\"Run!\" Ben yells."))
        // What stays, told again, and all of it twice
        assertEquals("The door bursts.", read("The door bursts. It breathes. The door bursts. It breathes."))
        assertNull(read("It breathes."))
        assertNull(read("[[A door slams.]]"))
        assertNull(read(""))
        assertEquals("F***! It __bursts__.".replace("__", ""), read("F***! It __bursts__."))
    }
}

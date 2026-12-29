package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PolishTest {
    @Test
    fun asksForWhatTheCardNeeds() {
        val action = Polish.question("Actions", "Dances", "danses like crazy")
        assertTrue("danses like crazy" in action && "Called: Dances" in action && "starts with a verb" in action && "Mend spelling" in action)
        assertTrue("at most two short sentences" in Polish.question("Dialogue", "", "tell him to get lost"))
        assertFalse("plain English" in Polish.question("Dialogue", "", "hau ab"))
        assertTrue("first word is with" in Polish.question(Polish.PERSON, "Anna", "red hair"))
        assertTrue("starts the way" in Polish.question(Polish.PERSON, "Anna", "a woman with red hair", seen = true))
        assertTrue("The pictures show" in Polish.question(Polish.PERSON, "Anna", "red hair", seen = true))
        // Every kind of card has a form of its own
        val forms = (PromptSections.ALL + Polish.PERSON).map { Polish.question(it, "", "x") }
        assertEquals(forms.size, forms.toSet().size)
        assertTrue(forms.none { "It is part of what happens" in it })
    }

    @Test
    fun readsNameAndWords() {
        val a = Polish.read("**Red wool coat** | They wear a long red wool coat. They keep it buttoned.", "People", "red coat")!!
        assertEquals("Red wool coat", a.name)
        assertEquals("wears a long red wool coat. They keep it buttoned.", a.words)
        assertEquals("spins on one heel, arms wide.", Polish.read("Spin |\nShe spins on one heel, arms wide.", "Actions", "spins")!!.words)
        assertEquals("with long red hair and green eyes", Polish.read("Anna | With long red hair and green eyes.", Polish.PERSON, "red hair")!!.words)
        assertEquals("Oh, get lost!", Polish.read("Angry line | \"Oh, get lost!\"", "Dialogue", "tell him to go")!!.words)
        assertEquals("A quiet beach at dawn.", Polish.read("Description: a quiet beach at dawn. The sand is", "Scene", "beach")!!.words)
        assertNull(Polish.read(" | ", "Scene", "beach"))
    }

    @Test
    fun oneOfThem() {
        fun action(words: String) = Polish.read("Name | $words", "Actions", "x")!!.words
        assertEquals("dances wildly. They end with a stamp.", action("They dance wildly. They end with a stamp."))
        assertEquals("rushes off.", action("They rush off."))
        assertEquals("carries a box.", action("They carry a box."))
        assertEquals("sitting down.", action("They are sitting down."))
        assertEquals("walks away.", action("walks away."))
    }

    @Test
    fun keepsPictures() {
        assertEquals("The room in <Picture 2> Green tiles.", Polish.read("Room | green tiles.", "Scene", "The room in <Picture 2>")!!.words)
        assertEquals("The room in <Picture 2> has green tiles.", Polish.read("Room | The room in <Picture 2> has green tiles.", "Scene", "room <Picture 2>")!!.words)
    }

    @Test
    fun clearRequests() {
        val q = Polish.lookQuestion("People", "", "there shoos n that")
        assertTrue("Rough words: there shoos n that" in q && "how the person in the picture looks" in q && "Say nothing about how long" in q)
        assertFalse("Called:" in q)
        assertTrue("Keep what they say about how much" in Polish.lookQuestion("Style", "Colours", "the colors in 2 paragraphs"))
        fun look(answer: String, rough: String) = Polish.read(answer, Polish.LOOK, rough)!!
        val a = look("Footwear | the person's shoes: type, colour and material.", "there shoos n that")
        assertEquals("Footwear", a.name)
        assertEquals("The person's shoes: type, colour and material.", a.words)
        // How much to write is the user's to say
        assertEquals("The person's shoes.", look("Shoes | The person's shoes. Write three sentences.", "shoos").words)
        assertEquals("The colours. do it in 2 paragraphs", look("Colours | The colours.", "colors. do it in 2 paragraphs").words)
        assertEquals("The colours, in two paragraphs.", look("Colours | The colours, in two paragraphs.", "colors in 2 paragraphs").words)
    }
}

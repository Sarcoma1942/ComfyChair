package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptHelpTest {
    private val anna = listOf(PromptHelp.Who("<Subject 1>", "Anna"))
    private val people = "People: <Subject 1> is the woman shown in <Picture 1>, with the same face, hair and build."

    @Test
    fun `the model's file tells how it wants to be prompted`() {
        assertEquals(PromptKind.SDXL, PromptKind.guess("juggernautXL_v9.safetensors", "SDXL"))
        assertEquals(PromptKind.SDXL, PromptKind.guess("epic.safetensors", "", "SDXL"))
        assertEquals(PromptKind.PONY, PromptKind.guess("SDXL\\cyberrealisticPony_v8.safetensors", "SDXL"))
        assertEquals(PromptKind.ILLUSTRIOUS, PromptKind.guess("waiIllustriousSDXL_v14.safetensors", "SDXL"))
        assertEquals(PromptKind.SENTENCES, PromptKind.guess("", "flux1-dev.safetensors", "Flux"))
        assertEquals(PromptKind.H3, PromptKind.guess("minimax_h3_ref2va.safetensors"))
        assertNull(PromptKind.guess("model.safetensors", "Mine"))
    }

    @Test
    fun `words are counted as one would`() {
        assertEquals(0, PromptHelp.count("  "))
        assertEquals(7, PromptHelp.count("photo of a dog, wide-angle, 35mm film"))
        assertEquals(5, PromptHelp.count("People: <Subject 1> is a man\nActions: He waves."))
        assertEquals(3, PromptHelp.count("it's Anna’s <d>dog</d>"))
    }

    @Test
    fun `a picture's answer is read, with what was left out already first`() {
        val a = PromptHelp.readPicture(PromptKind.SDXL, "**PROMPT** | photo of a knight, silver armour, masterpiece, foggy forest.\nNEGATIVE | no blurry, extra arms, Watermark", "knight in a forest", "watermark, cars")!!
        assertEquals("photo of a knight, silver armour, foggy forest", a.prompt)
        assertEquals("watermark, cars, blurry, extra arms", a.negative)
        assertNull(PromptHelp.readPicture(PromptKind.SDXL, "I can't do that.", "x"))
        // It sometimes leaves the names of the lines out
        val bare = PromptHelp.readPicture(PromptKind.SDXL, "1girl, red hair, coat, night, rain\nblur, text, extra arms, fog, cars", "girl")!!
        assertEquals("1girl, red hair, coat, night, rain" to "blur, text, extra arms, fog, cars", bare.prompt to bare.negative)
    }

    @Test
    fun `too long for SDXL loses its end, but nothing that was asked for`() {
        val filler = (1..30).joinToString(", ") { "small thing number$it" }
        val a = PromptHelp.readPicture(PromptKind.SDXL, "PROMPT | photo of a knight, $filler, purple umbrella", "a knight with a purple umbrella")!!
        assertTrue(a.prompt, PromptHelp.count(a.prompt) <= 60)
        assertTrue(a.prompt, a.prompt.startsWith("photo of a knight, small") && a.prompt.endsWith("purple umbrella"))
    }

    @Test
    fun `scores and quality go where each model looks for them`() {
        assertEquals("score_9, score_8_up, score_7_up, 1girl, red hair", PromptHelp.readPicture(PromptKind.PONY, "PROMPT | score_9, 1girl, red hair", "girl")!!.prompt)
        val a = PromptHelp.readPicture(PromptKind.ILLUSTRIOUS, "PROMPT | 1girl, red hair\nNEGATIVE | hat", "girl")!!
        assertEquals("1girl, red hair, masterpiece, best quality", a.prompt)
        assertEquals("worst quality, bad quality, hat", a.negative)
    }

    @Test
    fun `a clip with somebody from the library keeps who they are`() {
        val text = PromptHelp.readClip(
            """
            |SCENE | A dark kitchen. In <Picture 1> there is a wall.
            |START | Anna stands by the sink.
            |ACTION | <Subject 1> lifts a cup. <Subject 4> laughs. The cup falls
            |and breaks.
            |SAY <Subject 1> | tired, low | "Not again"
            |CAMERA | A close shot.
            |MUSIC | Slow piano.
            """.trimMargin(), "Anna drops a cup and says not again", people, anna
        )!!
        assertEquals(
            """
            |People: <Subject 1> is the woman shown in <Picture 1>, with the same face, hair and build.
            |Scene: A dark kitchen.
            |Actions: <Subject 1> stands by the sink. <Subject 1> lifts a cup. The cup falls and breaks.
            |Dialogue: <Subject 1> (S1) says in a tired, low voice: <d>[English] Not again.</d>
            |Camera: A close shot.
            """.trimMargin(), text
        )
        // As the cards would have said it, so H3 is told in its own layout
        assertTrue(PromptSections.forModel(text).contains("detailed_description"))
    }

    @Test
    fun `an idea brings its own people`() {
        val text = PromptHelp.readClip(
            "PERSON <Subject 1> | man | An old man with a white beard, in a blue coat\nPERSON <Subject 2> | dog | small and brown\nSCENE | A pier.\nACTION | <Subject 1> throws a stick and <Subject 2> runs after it.",
            "old man and his dog on a pier", "", emptyList()
        )!!
        assertTrue(text, text.startsWith("People: <Subject 1> is a man, an old man with a white beard, in a blue coat. <Subject 2> is a dog, small and brown."))
        assertTrue(text, "<Subject 2> runs after it." in text)
        assertNull(PromptHelp.readClip("Sorry, no.", "x", "", emptyList()))
        // As Qwen puts it now and then: the looks aren't behind a bar of their own
        val loose = PromptHelp.readClip(
            "PERSON <Subject 1> | man, middle-aged, wearing a stained brown leather apron over a grey t-shirt.\nPERSON <Subject 2> | A creature, pale green skin, ragged clothes.\nACTION | <Subject 2> rams the door. <Subject 1> swings a pan.\nSAY <Subject 1> | gruff | Get off my bar!",
            "zombie and landlord", "", emptyList()
        )!!
        assertTrue(loose, "<Subject 1> is a man, middle-aged, wearing a stained brown leather apron over a grey t-shirt. <Subject 2> is a creature, pale green skin, ragged clothes." in loose)
        assertTrue(loose, "Actions: <Subject 2> rams the door. <Subject 1> swings a pan." in loose && "<Subject 1> (S1) says" in loose)
        // Words that say there are none would be spoken
        fun said(line: String, idea: String) = "Dialogue:" in PromptHelp.readClip("PERSON <Subject 1> | dragon | green\nACTION | <Subject 1> flies.\nSAY <Subject 1> | $line", idea, "", emptyList())!!
        assertFalse(said("no words | deep rumble of wind through throat but no speech sounds.", "a dragon"))
        assertFalse(said("deep | (roars loudly)", "a dragon"))
        assertFalse(said("calm | Silence", "a dragon"))
        assertTrue(said("calm | I have no words.", "a dragon says I have no words"))
        assertTrue(said("deep | Good morning.", "a dragon says good morning"))
        // Nothing that happens is lost without a word
        assertNull(PromptHelp.readClip("SCENE | A pub.\nACTION | <Subject 4> falls over.", "x", "", emptyList()))
    }

    @Test
    fun `the model is told which one it writes for`() {
        val sdxl = PromptHelp.picture(PromptKind.SDXL, "a cat", negative = true, width = 704, height = 1472)
        assertTrue("SDXL" in sdxl && "NEGATIVE |" in sdxl && "tall and narrow" in sdxl)
        assertFalse("NEGATIVE" in PromptHelp.picture(PromptKind.SENTENCES, "a cat", negative = false))
        val clip = PromptHelp.clip("Anna waves", people, anna, listOf("<Picture 1>"), 5)
        assertTrue("MiniMax H3" in clip && "about 5 seconds" in clip && "MUSIC" !in clip && "PERSON <Subject 2>" in clip)
    }
}

package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailsTest {
    private val plan = """
        People: <Subject 1> is the woman shown in <Picture 1>, with the same face, hair and build.
        Scene: The setting is the place shown in <Picture 2>, kept as it looks there.
        Actions: <Subject 1> laughs.
        Dialogue: <Subject 1> (S1) says in a warm, natural voice: <d>[English] Hi.</d>
        Sound: The sound follows <Audio 1>.
        Music: Soft piano.
    """.trimIndent()

    private val answer = """
        **SCENE** | A tiled kitchen with a wooden table. Rain runs down the window.
        ACTION | <Subject 1> stands by the table in a blue jumper. She laughs with her head back. <Subject 7> waves at her.
        It ends on her smile.
        CAMERA: A medium shot at eye level.
        LIGHT | Soft light from the left, as in <Picture 2>. The shadows are pale.
        STYLE | A realistic picture with muted colours.
        SOUND | Rain and a soft laugh.
    """.trimIndent()

    @Test
    fun theSceneIsFilledInAndTheRestStays() {
        assertEquals(
            """
            People: <Subject 1> is the woman shown in <Picture 1>, with the same face, hair and build.
            Scene: The setting is the place shown in <Picture 2>, kept as it looks there. A tiled kitchen with a wooden table. Rain runs down the window.
            Actions: <Subject 1> stands by the table in a blue jumper. She laughs with her head back. It ends on her smile.
            Dialogue: <Subject 1> (S1) says in a warm, natural voice: <d>[English] Hi.</d>
            Camera: A medium shot at eye level.
            Lighting: The shadows are pale.
            Style: A realistic picture with muted colours.
            Sound: The sound follows <Audio 1>. Rain and a soft laugh.
            Music: Soft piano.
            """.trimIndent(),
            Details.merge(plan, answer)
        )
    }

    @Test
    fun someoneForgottenKeepsWhatTheyDo() {
        val merged = Details.merge("People: <Subject 1> is a man. <Subject 2> is a woman.\nActions: <Subject 1> and <Subject 2> hug.", "ACTION | <Subject 1> smiles.")!!
        assertTrue(merged, "Actions: <Subject 1> and <Subject 2> hug. <Subject 1> smiles." in merged)
    }

    @Test
    fun anAnswerWithNothingInItIsNone() {
        assertNull(Details.merge(plan, "I'm sorry, I can't help with that."))
        assertNull(Details.merge(plan, "SCENE |\nACTION |"))
    }

    @Test
    fun theModelIsShownThePicturesAndToldTheLength() {
        val asked = Details.question(plan, listOf("<Picture 1>", "<Picture 2>"), 5)
        assertTrue("about 5 seconds" in asked && "In order they are <Picture 1>, <Picture 2>." in asked && plan in asked)
        assertTrue("frozen moment" in Details.question(plan, emptyList(), null))
        val job = Details.workflow(listOf("a.jpg", "b.jpg"), "qwen.safetensors", asked, Details.FOLDER, "x", 100, 1)
        assertTrue("\"images.image2\":[\"101\",0]" in job && "comfychair_details" in job)
    }

    @Test
    fun theWordsFromBeforeCanComeBack() {
        val own = OwnPrompt("New <Picture 1>.", mapOf("a" to listOf("<Picture 1>")), before = "Old <Picture 1>.", version = 2)
        assertEquals(own, OwnPrompt.fromJson(own.toJson()))
        val typed = own.typed("Newer <Picture 2>.", mapOf("a" to listOf("<Picture 2>")))
        assertEquals("Old <Picture 2>.", typed.before)
        assertEquals(2, typed.version)
        // Saved as it always was, so scenes made before aren't taken for changed ones
        assertFalse("version" in OwnPrompt("x").toJson().toString())
    }
}

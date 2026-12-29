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

    private val busy = "People: <Subject 1> is a man. <Subject 2> is a woman.\n" +
        "Actions: <Subject 1> walks to the door. <Subject 2> sits down, while at the same moment <Subject 1> waves. She smiles. <Subject 2> sips a drink. It starts from <Picture 1>, exactly as shown."

    @Test
    fun everyActionIsAskedForByItself() {
        val asked = Details.question(busy, emptyList(), 8)
        assertTrue(asked, "The plan has 3 actions, in this order." in asked && "exactly these 9 lines" in asked)
        assertTrue(asked, "\nACTION 1 | three or four sentences that write out only this, in full: <Subject 1> walks to the door.\n" in asked)
        assertTrue(asked, "\nACTION 2 | six to eight sentences that write out only this, in full, with all 2 things going on together from start to finish and each of them described: <Subject 2> sits down, while at the same moment <Subject 1> waves. She smiles.\n" in asked)
        assertTrue(asked, "\nACTION 3 | " in asked && "\nCAMERA | " in asked)
        assertTrue("\nACTION | six to eight sentences" in Details.question("Scene: A beach.", emptyList(), 5))
    }

    private fun actions(answer: String, prompt: String = busy) =
        Details.merge(prompt, answer)!!.lines().first { it.startsWith("Actions: ") }.removePrefix("Actions: ")

    @Test
    fun everyActionKeepsItsPlace() {
        val first = "It starts from <Picture 1>, exactly as shown. "
        assertEquals(
            first + "<Subject 1> stands left. <Subject 1> walks slowly, his hand out. <Subject 2> sits on the chair while <Subject 1> waves. <Subject 2> sips tea.",
            actions("START | <Subject 1> stands left.\nACTION 1 | He walks slowly, his hand out.\nACTION 2 | <Subject 2> sits on the chair while <Subject 1> waves.\nACTION 3 | <Subject 2> sips tea.")
        )
        // Only the first came back
        assertEquals(
            first + "<Subject 1> walks to the door and opens it. <Subject 2> sits down, while at the same moment <Subject 1> waves. She smiles. <Subject 2> sips a drink.",
            actions("ACTION 1 | <Subject 1> walks to the door and opens it.")
        )
        // Half of two things at once is missing, and the last line is about the first action again
        assertEquals(
            first + "<Subject 1> walks. <Subject 2> sits on a chair. At the same moment, <Subject 1> waves. She smiles. <Subject 2> sips a drink.",
            actions("ACTION 1 | <Subject 1> walks.\nACTION 2 | <Subject 2> sits on a chair.\nACTION 3 | <Subject 1> walks on to the door.")
        )
        // Both are there, but no longer at once
        assertTrue("All of this happens at the same moment." in actions("ACTION 2 | <Subject 2> sits. <Subject 1> waves."))
        // One line for all of them
        assertEquals(
            first + "<Subject 1> walks to the door. <Subject 2> sits down smiling as <Subject 1> waves. <Subject 2> sips a drink.",
            actions("ACTION | <Subject 1> walks to the door. <Subject 2> sits down smiling as <Subject 1> waves. <Subject 2> sips a drink.")
        )
    }

    @Test
    fun twoThingsAtOnceAreNeverLost() {
        val plan = "People: <Subject 1> is a woman.\nActions: <Subject 1> walks closer, while at the same moment <Subject 1> raises a hand and waves."
        assertEquals("<Subject 1> walks on. At the same moment, <Subject 1> raises a hand and waves.", actions("ACTION 1 | <Subject 1> walks on.", plan))
        // About something else
        assertEquals("<Subject 1> walks closer, while at the same moment <Subject 1> raises a hand and waves. <Subject 1> smiles.", actions("ACTION 1 | <Subject 1> smiles.", plan))
    }

    @Test
    fun otherWordsForAnActionAreTrusted() {
        val plan = "People: <Subject 1> is a man.\nActions: <Subject 1> lacht laut. <Subject 1> tanzt."
        assertEquals("<Subject 1> laughs. <Subject 1> dances.", actions("ACTION 1 | <Subject 1> laughs.\nACTION 2 | <Subject 1> dances.", plan))
        val speech = "People: <Subject 1> is a man.\nActions: <Subject 1> nods. <Subject 1> says: <d>Hi. You!</d> <Subject 1> leaves."
        assertEquals("<Subject 1> nods twice. <Subject 1> says: <d>Hi. You!</d> <Subject 1> leaves quickly.", actions("ACTION 1 | He nods twice.\nACTION 2 | He leaves quickly.", speech))
    }

    @Test
    fun anAnswerWithNothingInItIsNone() {
        assertNull(Details.merge(plan, "I'm sorry, I can't help with that."))
        assertNull(Details.merge(plan, "SCENE |\nACTION |"))
    }

    @Test
    fun ownWordsAboutClothesStay() {
        val prompt = "People: <Subject 1> is a man.\nActions: <Subject 1> takes off his coat and scarf. <Subject 1> waves."
        val answer = "SCENE | A hall.\nACTION 1 | <Subject 1> undoes the top button of the coat.\nACTION 2 | <Subject 1> lifts the right hand and waves."
        assertEquals(
            "<Subject 1> takes off his coat and scarf. <Subject 1> undoes the top button of the coat. <Subject 1> lifts the right hand and waves.",
            PromptSections.sections(Details.merge(prompt, answer, ahead = true).orEmpty())["Actions"]
        )
    }

    @Test
    fun aFrightStaysAFright() {
        fun tone(actions: String) = "Keep the tone of the plan" in Details.question("Actions: $actions", emptyList(), 8, ahead = true)
        assertTrue(tone("A zombie bites <Subject 1>'s arm.") && tone("<Subject 1> punches <Subject 2>."))
        assertTrue(!tone("<Subject 1> brushes his teeth.") && !tone("[Shot 2] <Subject 1> waves."))
    }

    @Test
    fun aSceneThatGoesOnHasNoStart() {
        val prompt = "Actions: <Subject 1> takes off his coat."
        val asked = Details.question(prompt, emptyList(), 8, goesOn = true, ahead = true)
        assertTrue(asked, "\nSTART |" !in asked && "exactly these 6 lines" in asked && "straight on from the last moment" in asked)
        assertTrue(asked, "opened first, button by button" in asked)
        // Nothing about clothes where none come off, or where the user asks for the details
        assertTrue("button by button" !in Details.question("Actions: <Subject 1> waves.", emptyList(), 8, ahead = true))
        assertTrue("button by button" !in Details.question(prompt, emptyList(), 8))
        assertTrue("\nSTART | " in Details.question(prompt, emptyList(), 8))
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

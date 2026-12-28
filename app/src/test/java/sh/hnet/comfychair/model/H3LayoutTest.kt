package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class H3LayoutTest {
    private fun ready(name: String) = Card.READY_MADE.first { it.name == name }.copy(id = name)
    private fun person(id: String, sex: Sex) = Card(id, "People", id, kind = CardKind.PERSON, personId = "p_$id", sex = sex)

    private val anna = person("Anna", Sex.FEMALE)
    private val ben = person("Ben", Sex.MALE)
    private val photos = mapOf("Anna" to listOf(1, 2), "Ben" to listOf(3))
    private val looks = mapOf("Anna" to "tall with red hair")

    private fun field(prompt: String, name: String) = prompt.substringAfter("$name:\n").substringBefore("\n\n")

    private val full = BoardPrompt.write(
        Board(listOf(anna, ben, ready("Smart suit").copy(by = listOf("Ben")), ready("Big hug"), ready("Slow push in"), ready("Golden hour"), ready("Cinematic"), ready("Rain"),
            ready("Says hello").copy(by = listOf("Ben")))),
        BoardPrompt.Media(personPictures = photos, descriptions = looks, pictures = listOf(4 to PictureRole.PLACE), audios = 1)
    )

    @Test
    fun aSceneIsLaidOutAsTheGuideSays() {
        assertEquals(
            """
            subject_definitions:
            <Subject 1> is the woman shown in <Picture 1> and <Picture 2>, the same person in each, with the same face, hair and build, tall with red hair.
            <Subject 2> is the man shown in <Picture 3>, with the same face, hair and build.
            <Subject 3> is the place shown in <Picture 4>.
            <Audio 1> is the sound reference for the target video.

            summary:
            [reference generation + audio reference] The target video shows <Subject 1> and <Subject 2> in <Subject 3>. <Subject 1> and <Subject 2> step towards each other and share a long, warm hug.

            retention_analysis:
            <Subject 1> (appears in [Shot 1]): fully_preserved - the same identity, face, hair and build are retained.
            <Subject 2> (appears in [Shot 1]): partially_preserved - the same identity, face and build are retained, with the new look described.
            <Subject 3> (appears in [Shot 1]): fully_preserved - the place and everything in it are retained.
            <Audio 1>: reference - the new sound follows it without copying the original signal.

            detailed_description:
            Cinematic look with a shallow depth of field and fine film grain.
            [Shot 1] The setting is <Subject 3>, looking exactly as it does in <Picture 4>. The people in this shot are <Subject 1>, the woman, tall with red hair; and <Subject 2>, the man. Everyone moves silently, with relaxed, closed lips, until the first spoken line. <Subject 2> wears a tailored charcoal suit with an open-collared white shirt. <Subject 1> and <Subject 2> step towards each other and share a long, warm hug. <Subject 2> (S1) says in a warm, natural voice: <d>[English] Hey, it's so good to see you.</d> The camera pushes in with small amplitude at slow speed. Warm golden hour sunlight with soft, long shadows.

            overall_soundscape:
            Steady rain pattering on the ground and the windows. The sound follows <Audio 1>.

            non_diegetic_music:
            N/A
            """.trimIndent(),
            PromptSections.forModel(full)
        )
    }

    @Test
    fun somebodyNewIsToldToComeIn() {
        fun sent(vararg cards: Card) = PromptSections.forModel(BoardPrompt.write(
            Board(cards.toList()), BoardPrompt.Media(personPictures = photos, arriving = setOf("Ben"))
        ))
        val comes = "<Subject 2> is not in the shot when it starts, then comes into view and joins <Subject 1>."
        val hug = sent(anna, ben, ready("Turns and smiles").copy(by = listOf("Anna")), ready("Big hug"))
        assertTrue(hug, "The person in this shot is <Subject 1>, the woman." in hug)
        val said = field(hug, "detailed_description")
        // After what she does alone, before what they do together
        assertTrue(said, said.indexOf("<Subject 1> turns") in 0 until said.indexOf(comes))
        assertTrue(said, said.indexOf(comes) < said.indexOf("share a long, warm hug"))
        assertTrue(comes in sent(anna, ben))
        assertTrue("<Subject 1> is not in the shot when it starts, then comes into view." in sent(ben))
        assertEquals(1, Regex("comes into view").findAll(field(hug, "detailed_description")).count())
        // The same after it was carried on and read back
        val on = H3Layout.carryOn(hug, 4)
        assertTrue(on, "The person in this shot is <Subject 1>" in on && comes in on)
        assertEquals(hug, PromptSections.forModel(PromptSections.fromModel(hug)!!))
    }

    @Test
    fun aPromptReadBackIsLaidOutTheSame() {
        val more = listOf(
            full,
            BoardPrompt.write(Board(listOf(anna, ready("Laughs"), ready("Cosy kitchen"))), BoardPrompt.Media(personPictures = photos)),
            BoardPrompt.write(Board(), BoardPrompt.Media(pictures = listOf(1 to PictureRole.START, 2 to PictureRole.STYLE, 3 to PictureRole.THING), videos = 1)),
            BoardPrompt.write(Board(listOf(anna)), BoardPrompt.Media(edit = true, personPictures = photos)),
            BoardPrompt.write(Board(editStyle = EditStyle.SMOOTH), BoardPrompt.Media(edit = true)),
            BoardPrompt.write(Board(editStyle = EditStyle.CARRY_ON), BoardPrompt.Media(edit = true))
        )
        more.forEach { written ->
            val sent = PromptSections.forModel(written)
            val back = PromptSections.fromModel(sent)!!
            assertEquals(written, sent, PromptSections.forModel(back))
            assertFalse(back, "in this shot" in back)
        }
        // Edited without a word about the clip: it's still known when it comes back
        val night = PromptSections.forModel("Actions: Make it night.", "<Video 1>")
        assertEquals(night, PromptSections.forModel(PromptSections.fromModel(night)!!))
    }

    @Test
    fun editingContinuingAndStartingAreNamedForWhatTheyAre() {
        fun kind(prompt: String) = field(prompt, "summary").substringBefore("]") + "]"
        val swap = PromptSections.forModel(BoardPrompt.write(Board(listOf(anna)), BoardPrompt.Media(edit = true, personPictures = photos)), "<Video 1>")
        assertEquals("[video editing + reference generation]", kind(swap))
        assertTrue(swap, "] The target video is an edited version of <Video 1>. Keep <Video 1> exactly" in swap)
        assertTrue(swap, "<Video 1> is the source video for the target video edit.\n<Subject 1> is" in swap)
        assertTrue(swap, "The target video keeps the visual style of <Video 1>.\n[Shot 1] Keep" in swap)
        assertEquals("[video continuation]", kind(PromptSections.forModel(BoardPrompt.write(Board(editStyle = EditStyle.CARRY_ON), BoardPrompt.Media(edit = true)), "<Video 1>")))
        assertEquals("[keyframe completion]", kind(PromptSections.forModel("Actions: Make it night.", "<Picture 1>")))
        val start = PromptSections.forModel(BoardPrompt.write(Board(listOf(ready("Rain"))), BoardPrompt.Media(pictures = listOf(1 to PictureRole.START))))
        assertEquals("[keyframe completion]", kind(start))
        assertTrue(start, "[Shot 1] The shot begins from <Picture 1>, exactly as shown." in start)
        // Nothing goes with it: no kind of reference is claimed
        val alone = PromptSections.forModel("Scene: A beach.\nActions: She waves. She runs.")
        assertEquals("She waves.", field(alone, "summary"))
        assertEquals("[Shot 1] A beach. Everyone moves silently, with relaxed, closed lips. She waves. She runs.", field(alone, "detailed_description"))
    }

    @Test
    fun shotsWrittenByHandKeepTheirPlaces() {
        val sent = PromptSections.forModel(
            "People: <Subject 1> is the man in <Picture 1>. <Subject 2> is the woman in <Picture 2>.\n" +
                "Actions: [Shot 1] <Subject 1> looks up. [Shot 2] At 00:03.000, the camera cuts to <Subject 2>.\nStyle: Grainy film.\nDialogue: (S1) She says: <d>[English] Hi.</d>"
        )
        assertTrue(sent, "<Subject 2> (appears in [Shot 1], [Shot 2]): fully_preserved" in sent)
        assertTrue(sent, "\n[Shot 2] At 00:03.000, the camera cuts to <Subject 2>. She (S1) says" in sent)
        assertTrue(sent, "detailed_description:\nGrainy film.\n[Shot 1] The people in this shot" in sent)
    }

    @Test
    fun whatIsKeptWrittenByHandIsLeftAlone() {
        val sent = PromptSections.forModel(full)
        assertNull(PromptSections.fromModel(sent.replace("the place and everything in it are retained.", "only the sofa stays.")))
        assertNull(PromptSections.fromModel("She waves."))
        // As laid out before the app said what is kept
        val old = "subject_definitions:\n<Subject 1> is a woman. The setting is a beach.\n\nsummary:\nShe waves.\n\nretention_analysis:\n\n\ndetailed_description:\n[Shot 1] She waves.\n\noverall_soundscape:\n\n\nnon_diegetic_music:\nN/A"
        assertEquals("People: <Subject 1> is a woman. The setting is a beach.\nScene: \nActions: She waves.", PromptSections.fromModel(old))
    }

    @Test
    fun aSceneThatCarriesOnNamesItsFirstPicture() {
        val sent = FilmGraph.carryOnPrompt(PromptSections.forModel(BoardPrompt.write(Board(listOf(anna, ready("Laughs"))), BoardPrompt.Media(personPictures = photos))), 5)
        assertEquals(1, Regex("<Picture 5> is the first frame of \\[Shot 1]").findAll(sent).count())
        assertTrue(sent, "[reference generation + keyframe completion] The target" in sent)
        assertTrue(sent, "\n<Picture 5> ([Shot 1] first frame): fully_preserved" in sent)
        assertTrue(sent, "detailed_description:\n[Shot 1] <Picture 5> is the first frame of this shot" in sent)
        assertTrue(sent, "(appears in [Shot 1]): fully" in sent)
        assertTrue(PromptSections.fromModel(sent)!!.startsWith("People: <Subject 1> is the woman"))
    }

    @Test
    fun aThinSceneIsNoticed() {
        assertEquals(listOf("Scene", "Camera", "Lighting", "Style", "Sound"), Board(listOf(anna, ready("Laughs"))).missing(emptyList(), clip = false, sound = false))
        assertEquals(listOf("Actions", "Camera"), Board(listOf(anna, ready("Rain"))).missing(listOf(PictureRole.PLACE, PictureRole.STYLE), clip = false, sound = false))
        assertTrue(PromptSections.detailWords(full) in 60..120)
        assertEquals(0, PromptSections.detailWords("integrated_multimodal_description: Plain words."))
    }

    @Test
    fun nobodyReadsTheirActionsAloud() {
        fun detail(prompt: String) = PromptSections.forModel(prompt).also { assertEquals(it, it, PromptSections.forModel(PromptSections.fromModel(it)!!)) }
        val person = "People: <Subject 1> is a man.\n"
        val quiet = "Everyone moves silently, with relaxed, closed lips."
        val stirs = detail(person + "Actions: <Subject 1> stirs a pot.\nCamera: A slow push in.")
        assertTrue(stirs, "$quiet <Subject 1> stirs a pot." in stirs)
        assertTrue(stirs, "rustle of clothes" in field(stirs, "overall_soundscape"))
        // Until they're given words
        val says = "Dialogue: <Subject 1> (S1) says in a warm, natural voice: <d>[English] Hi.</d>"
        assertTrue("closed lips, until the first spoken line. <Subject 1> stirs a pot. <Subject 1> (S1) says" in detail(person + "Actions: <Subject 1> stirs a pot.\n$says"))
        assertFalse("silently" in detail(person + says))
        // Lips can't be closed for these, and words are asked for in the last
        assertTrue("Everyone makes only natural, wordless sounds. <Subject 1> laughs" in detail(person + "Actions: <Subject 1> laughs."))
        listOf("whispers in her ear", "sings a song").forEach { act -> detail(person + "Actions: <Subject 1> $act.").let { assertFalse(it, "Everyone" in it) } }
        listOf("sees a single basket in sight").forEach { act -> assertTrue(quiet in detail(person + "Actions: <Subject 1> $act.")) }
        // Written by hand, without sections
        val loose = detail("A man walks along a beach.")
        assertTrue(loose, "[Shot 1] $quiet A man walks along a beach." in loose)
        assertEquals(loose, PromptSections.forModel(loose))
        // A video being edited keeps its voices
        assertFalse("silently" in PromptSections.forModel("Actions: Make it night.", "<Video 1>"))
        // One made before this reads back without the sound it was given
        assertFalse("Sound:" in PromptSections.fromModel(stirs.replace(Regex("Soft footsteps.*"), "The natural sounds of the scene and its movement."))!!)
    }
}

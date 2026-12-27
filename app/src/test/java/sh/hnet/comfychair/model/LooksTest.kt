package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LooksTest {
    private val anna = Card("Anna", "People", "Anna", kind = CardKind.PERSON, personId = "p1", sex = Sex.FEMALE)
    private val photos = mapOf("Anna" to listOf(1))
    private fun ready(name: String) = Card.READY_MADE.first { it.name == name }
    private val filmed = setOf("Film noir", "Silent movie", "80s VHS", "Old Technicolor", "Cinematic", "Phone video", "Slow motion")

    @Test
    fun tellsDrawnFromFilmed() {
        Card.READY_MADE.filter { it.section == "Style" }.forEach { assertEquals(it.name, it.name !in filmed, Looks.redraws(it.text)) }
        assertTrue(Looks.redraws("make it look like a cartoon"))
        assertFalse(Looks.redraws("Realistic, not a cartoon and not anime."))
        assertFalse(Looks.redraws("A photograph with a painted wall in warm light, rather than an illustration."))
        assertFalse(Looks.redraws(""))
        assertEquals(Card.READY_MADE.size, Card.READY_MADE.map { it.id }.toSet().size)
    }

    @Test
    fun aDrawnStyleRedrawsPeopleAndPlaces() {
        val board = Board(listOf(anna, ready("Laughs"), ready("Claymation")))
        val media = BoardPrompt.Media(personPictures = photos, pictures = listOf(2 to PictureRole.PLACE, 3 to PictureRole.THING))
        val sent = PromptSections.forModel(BoardPrompt.write(board, media))
        assertTrue(sent, "<Subject 1> (appears in [Shot 1]): partially_preserved - recognisable by the same face, hair and build, redrawn in the style of the video." in sent)
        assertTrue(sent, "The setting is <Subject 2>, the place of <Picture 2>, redrawn in the style of the video." in sent)
        assertFalse(sent, "fully_preserved" in sent || "exactly as it does" in sent)
        assertTrue(sent, "detailed_description:\nThe video is claymation" in sent && "nothing looks photographic.\n[Shot 1]" in sent)
        // Filmed ones leave faces alone
        val noir = PromptSections.forModel(BoardPrompt.write(board.copy(cards = listOf(anna, ready("Film noir"))), media))
        assertTrue(noir, "fully_preserved - the same identity" in noir && "photographic" !in noir)
        // Without anything from a photo there's nothing to say about it
        assertFalse("photographic" in PromptSections.forModel(BoardPrompt.write(Board(listOf(ready("Claymation"), ready("Cosy kitchen"))), BoardPrompt.Media())))
    }

    @Test
    fun aClipIsMadeOver() {
        fun edit(tag: String, style: String, how: EditStyle = EditStyle.CHANGE) =
            PromptSections.forModel(BoardPrompt.write(Board(listOf(ready(style)), editStyle = how), BoardPrompt.Media(edit = true, editTag = tag)), tag)
        val clip = edit("<Video 1>", "Anime")
        assertTrue(clip, "Remake <Video 1> entirely in the new style, with the same people, movement and timing" in clip && "exactly as it is" !in clip)
        assertTrue(clip, "<Video 1> (source video): partially_preserved - its people, composition and what happens are retained, everything redrawn" in clip)
        assertTrue("same people, poses and composition" in edit("<Picture 1>", "Watercolour"))
        assertTrue("now in the new style" in edit("<Video 1>", "Anime", EditStyle.CARRY_ON))
        val noir = edit("<Video 1>", "Film noir")
        assertTrue(noir, "Keep <Video 1> exactly as it is, with the same movement and timing, apart from its new look and these changes." in noir)
    }

    @Test
    fun readBackItIsLaidOutTheSame() {
        val media = BoardPrompt.Media(personPictures = photos, pictures = listOf(2 to PictureRole.PLACE, 3 to PictureRole.THING, 4 to PictureRole.STYLE))
        val written = listOf(
            BoardPrompt.write(Board(listOf(anna, ready("Laughs"), ready("Anime"))), media),
            BoardPrompt.write(Board(listOf(anna, ready("Rain jacket"), ready("Oil painting"))), media)
        ) + EditStyle.entries.map { BoardPrompt.write(Board(listOf(anna, ready("Puppets")), editStyle = it), BoardPrompt.Media(edit = true, personPictures = photos)) }
        written.forEach {
            val sent = PromptSections.forModel(it)
            val back = PromptSections.fromModel(sent)
            assertTrue(sent, back != null && "photographic" !in back)
            assertEquals(sent, PromptSections.forModel(back!!))
        }
    }

    @Test
    fun anOldLibraryGetsTheStyles() {
        val old = Card.READY_MADE.filter { it.name !in Looks.READY_MADE.map { l -> l.first } && it.name != "Says hello" }
            .map { if (it.name == "Anime") it.copy(text = "Anime style with clean lines and vibrant colours, not realistic.") else it }
        val mine = listOf(Card("1", "Style", "claymation", "My own clay."), Card("2", "Actions", "Puppets", "{S} plays with puppets."))
        val now = Card.withLater(mine + old, 0)
        assertEquals(mine, now.take(2))
        assertEquals(1, now.count { it.name.equals("Claymation", ignoreCase = true) })
        assertEquals(2, now.count { it.name == "Puppets" })
        assertEquals(ready("Anime"), now.first { it.name == "Anime" })
        // Ones that were removed stay away
        assertTrue(now.none { it.name == "Says hello" })
        val changed = Card.withLater(listOf(ready("Anime").copy(text = "Anime, but darker.")), 0)
        assertEquals("Anime, but darker.", changed.first().text)
    }

    @Test
    fun filledInDetailsKeepTheStyle() {
        val prompt = "People: <Subject 1> is a woman.\nActions: <Subject 1> laughs.\nStyle: ${ready("Watercolour").text}"
        assertTrue("call nothing realistic" in Details.question(prompt, emptyList(), 5))
        val merged = Details.merge(prompt, "SCENE | A green garden.\nACTION 1 | <Subject 1> laughs loudly.\nSTYLE | A realistic photo.")!!
        assertTrue(merged, ready("Watercolour").text in merged && "realistic photo" !in merged)
    }
}

package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoPlanTest {
    private fun button(id: String) = PhotoButton.READY_MADE.first { it.id == "ready_$id" }

    @Test
    fun clothesBecomeSomethingWorn() {
        val card = PhotoPlan.read("Red wool coat | wears a long red wool coat with black buttons and black ankle boots.", button("clothes"), "c")!!
        assertEquals("Red wool coat", card.name)
        assertEquals("{S} wears a long red wool coat with black buttons and black ankle boots.", card.text)
        assertTrue(card.hasDoers)
        assertEquals(CardRow.WEAR, card.row)
    }

    @Test
    fun answersInOtherWordsStillFit() {
        fun words(answer: String, id: String) = PhotoPlan.read(answer, button(id), "c")!!.text
        assertEquals("{S} has long brown hair in a loose plait.", words("**Loose plait** | The woman has long brown hair in a loose plait.", "hair"))
        assertEquals("{S} has long brown hair.", words("Long brown hair | Long brown hair.", "hair"))
        assertEquals("{S} wears a hat.", words("Hat | They wear a hat.", "clothes"))
        assertEquals("{S} wears a hat.", words("- Hat | She is wearing a hat.", "clothes"))
        assertEquals("{S} stands with folded arms.", words("Arms folded | Stands with folded arms.", "pose"))
        assertEquals("A foggy pier at dawn.", words("Foggy pier | A foggy pier at dawn.", "place"))
        // No line in the form asked for: the button names the card
        assertEquals("Place", PhotoPlan.read("A foggy pier\nat dawn.", button("place"), "c")!!.name)
        assertNull(PhotoPlan.read(" \n", button("place"), "c"))
    }

    @Test
    fun ownButtonsAreAskedInTheirWords() {
        val own = PhotoButton("x", "Tattoos", "Every tattoo, where it is and what it shows.", "People")
        assertTrue("Tattoos. Every tattoo, where it is" in PhotoPlan.question(own))
        assertEquals(listOf(own), PhotoButton.listFromJson(JSONArray().put(own.toJson())))
    }

    @Test
    fun thePictureIsShownToTheModel() {
        val nodes = JSONObject(PhotoPlan.workflow("a.jpg", "m", "q", "abc", 7)).getJSONObject("nodes")
        val ask = nodes.getJSONObject("4").getJSONObject("inputs")
        assertEquals("1", ask.getJSONArray("images.image1").getString(0))
        assertEquals("LoadImage", nodes.getJSONObject("1").getString("class_type"))
        assertEquals("comfychair_photo/abc", nodes.getJSONObject("5").getJSONObject("inputs").getString("filename_prefix"))
    }

    @Test
    fun newHairIsNotArguedWith() {
        val anna = Card("a", "People", "Anna", kind = CardKind.PERSON, personId = "p", sex = Sex.FEMALE)
        val ben = Card("b", "People", "Ben", kind = CardKind.PERSON, personId = "q", sex = Sex.MALE)
        val hair = Card("h", "People", "Bob", "{S} has a short black bob, the hair tucked behind one ear.", by = listOf("a"), picture = "x.jpg")
        val prompt = BoardPrompt.write(Board(listOf(anna, ben, hair)), BoardPrompt.Media(personPictures = mapOf("a" to listOf(1), "b" to listOf(2))))
        assertTrue("<Picture 1>, with the same face and build." in prompt)
        assertTrue("<Picture 2>, with the same face, hair and build." in prompt)
        assertFalse("{S}" in prompt)
        assertEquals(hair, Card.fromJson(hair.toJson()))
    }

    @Test
    fun theUsersOwnLengthIsNotArguedWith() {
        val own = PhotoButton("x", "Coat", "Write 2-3 complete paragraphs about the coat and its buttons.", "People")
        val question = PhotoPlan.question(own)
        assertTrue(question, "exactly as long as it says above" in question && "one full paragraph" !in question && "one or two" !in question)
        assertTrue("one full paragraph" in PhotoPlan.question(button("clothes")))
        assertTrue("one or two full sentences" in PhotoPlan.question(button("clothes").copy(telling = Telling.SHORT)))
        assertTrue("two or three full paragraphs" in PhotoPlan.question(button("place").copy(telling = Telling.LONG)))
        assertFalse(Telling.saidIn("every tattoo, where it is and what it shows"))
        assertTrue("Don't mention their face, age or name." in PhotoPlan.question(button("clothes")))
        // A button for make-up may speak of the face
        assertTrue("Don't mention their age or name." in PhotoPlan.question(PhotoButton("y", "Makeup", "Eye shadow and lipstick.", "People")))
    }

    @Test
    fun allParagraphsAreRead() {
        val card = PhotoPlan.read("Red wool coat |\nwears a long red coat. It has black buttons.\n\nThey wear black boots. The laces are und", button("clothes"), "c")!!
        assertEquals("Red wool coat", card.name)
        assertEquals("{S} wears a long red coat. It has black buttons. They wear black boots.", card.text)
        assertEquals("Foggy pier", PhotoPlan.read("Foggy pier\nA pier in fog. Planks.", button("place"), "c")!!.name)
        // A short one is only its line
        assertEquals("{S} wears a hat.", PhotoPlan.read("Hat | wears a hat.\nI hope this helps!", button("clothes").copy(telling = Telling.SHORT), "c")!!.text)
        assertTrue(PhotoPlan.isThin(card, button("clothes")))
        assertFalse(PhotoPlan.isThin(card, button("clothes").copy(telling = Telling.SHORT)))
        assertFalse(card.copy(text = "{S} wears a coat. Their hair is over the collar.").isHair)
        assertTrue("wasn't enough" !in PhotoPlan.question(button("place")) && "far too short" in PhotoPlan.question(button("place"), again = true))
    }

    @Test
    fun theLengthIsKept() {
        val long = button("hair").copy(telling = Telling.LONG)
        assertEquals(long, PhotoButton.fromJson(long.toJson()))
        assertEquals(Telling.FULL, PhotoButton.fromJson(JSONObject("""{"id":"a","name":"b","look":"c","section":"Scene"}"""))!!.telling)
    }

    @Test
    fun aCloseUpHasThreeParagraphsWithTheirOwnJobs() {
        val near = button("clothes").copy(telling = Telling.CLOSE_UP)
        val question = PhotoPlan.question(near)
        assertTrue(question, listOf("Paragraph 1, shape", "Paragraph 2, surface", "Paragraph 3, light", "three full paragraphs").all { it in question })
        assertTrue(question, "Don't mention their age or name." in question && "top down" !in question)
        assertEquals(near, PhotoButton.fromJson(near.toJson()))
        assertTrue("Paragraph 1" !in PhotoPlan.question(near.copy(look = "the coat, in two sentences")))
    }
}

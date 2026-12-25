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
        assertEquals(CardRow.WHO, card.row)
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
}

package sh.hnet.comfychair.model

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WardrobeTest {
    private val coat = Card("coat", "People", "Red coat", "{S} wears a long red wool coat.")
    private val suit = Card("suit", "People", "Suit", "{S} wears a black suit.")
    private val bob = Card("bob", "People", "Bob", "{S} has a short blond bob, {his} hair tucked behind one ear.")
    private val wardrobe = Wardrobe().with(suit, false).with(coat, false).with(bob, true).copy(voice = "Deep, gravelly")
    private val anna = Card("a", "People", "Anna", kind = CardKind.PERSON, personId = "anna", sex = Sex.FEMALE, outfit = "coat", hair = "bob")
    private val hello = Card("h", "Dialogue", "Hello", "Hello there.")
    private fun media(recordings: Map<String, Int> = emptyMap(), audios: Int = 0) =
        BoardPrompt.Media(personPictures = mapOf("a" to listOf(1)), wardrobes = mapOf("a" to wardrobe), recordings = recordings, audios = audios)

    @Test
    fun theyWearWhatWasChosen() {
        val prompt = BoardPrompt.write(Board(listOf(anna, hello)), media())
        assertTrue(prompt, "with the same face and build. <Subject 1> wears a long red wool coat. <Subject 1> has a short blond bob, her hair tucked" in prompt)
        assertTrue(prompt, "<Subject 1> (S1) says in a Deep, gravelly voice: <d>[English] Hello there.</d>" in prompt)
        val asInPhotos = BoardPrompt.write(Board(listOf(anna.copy(outfit = null, hair = null))), media())
        assertTrue(asInPhotos, "same face, hair and build" in asInPhotos)
        assertFalse(asInPhotos, "wears" in asInPhotos)
        // Gone from the wardrobe since
        assertFalse("wears" in BoardPrompt.write(Board(listOf(anna.copy(outfit = "gone"))), media()))
    }

    @Test
    fun aCardOnTheBoardComesFirst() {
        val prompt = BoardPrompt.write(Board(listOf(anna, suit.copy(id = "x", by = listOf("a")))), media())
        assertTrue(prompt, "black suit" in prompt && "blond bob" in prompt)
        assertFalse(prompt, "red wool coat" in prompt)
    }

    @Test
    fun aRecordingGivesTheVoice() {
        val prompt = BoardPrompt.write(Board(listOf(anna, hello)), media(mapOf("a" to 2), audios = 1))
        assertTrue(prompt, "<Audio 2> is the voice-timbre reference for <Subject 1> (S1)." in prompt)
        assertTrue(prompt, "The sound follows <Audio 1>." in prompt)
        assertFalse(prompt, "The sound follows <Audio 2>." in prompt)
        val h3 = PromptSections.forModel(prompt)
        assertTrue(h3, "<Audio 2> is the voice-timbre reference for <Subject 1> (S1).\n" in h3)
        assertTrue(h3, "<Audio 2>: reference - its vocal timbre guides the dialogue without copying the original signal." in h3)
        assertTrue(h3, "<Audio 1>: reference - the new sound follows it" in h3)
        assertTrue(h3, "audio reference" in h3)
        val back = PromptSections.fromModel(h3)!!
        assertTrue(back, "<Audio 2> is the voice-timbre reference for <Subject 1> (S1)." in back && "retention" !in back)
    }

    @Test
    fun voicesFitTheSentence() {
        assertEquals("a gravelly voice", Wardrobe.spoken(" gravelly. "))
        assertEquals("an old, tired voice", Wardrobe.spoken("old, tired voice"))
        assertEquals("a polished British accent", Wardrobe.spoken("A polished British accent"))
        assertEquals("a soft whisper", Wardrobe.spoken("in a soft whisper"))
        assertEquals("", Wardrobe.spoken(" "))
        Wardrobe.VOICES.forEach { assertEquals(it, Wardrobe.spoken(it)) }
    }

    @Test
    fun plainWordsWillDo() {
        assertEquals("{S} wears a red coat", Wardrobe().with(coat.copy(text = "{S} a red coat"), false).outfits.single().text)
        assertEquals("{S} has long curly hair", Wardrobe().with(bob.copy(text = "{S} long curly hair"), true).hair.single().text)
        assertEquals(coat, Wardrobe().with(coat, false).outfits.single())
    }

    @Test
    fun itIsKept() {
        val all = wardrobe.copy(recording = "voice.mp3")
        assertEquals(all, Wardrobe.fromJson(org.json.JSONObject(all.toJson().toString())))
        assertEquals(anna, Card.fromJson(org.json.JSONObject(anna.toJson().toString())))
        assertEquals("coat", wardrobe.wearing)
        assertEquals(null, wardrobe.without("coat").wearing)
        // Changed, not worn again because of it
        assertEquals("coat", wardrobe.with(suit.copy(name = "Dark suit"), false).wearing)
    }

    @Test
    fun aSurpriseFromTheirOwnWardrobe() {
        val face = anna.copy(id = "anna", outfit = null, hair = null)
        var n = 0
        fun mixes(cards: Set<String>) = Surprise(people = setOf("anna"), cards = cards, count = 9, dress = true)
            .mixes(Board(), listOf(face), Card.READY_MADE, Random(1), mapOf("anna" to wardrobe)) { "n${n++}" }
        assertEquals(setOf("suit", "coat"), mixes(emptySet()).map { it.board.people.single().outfit }.toSet())
        assertEquals(2, mixes(emptySet()).size)
        // Clothes ticked for everyone are worn instead
        mixes(Card.READY_MADE.filter { it.section == "People" }.map { it.id }.toSet()).also { assertEquals(3, it.size) }
            .forEach { assertEquals(null, it.board.people.single().outfit) }
    }
}

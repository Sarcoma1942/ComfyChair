package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchPlanTest {
    private var next = 0
    private val ids = { "c${next++}" }

    @Test
    fun piecesCoverTheClip() {
        assertEquals(listOf(0 to 24, 24 to 24, 48 to 24, 56 to 24), WatchPlan.pieces(80, 24.0, Closeness.CLOSE))
        assertEquals(listOf(0 to 48), WatchPlan.pieces(30, 24.0, Closeness.QUICK))
        // A long clip: longer pieces, not more than fit
        for (closeness in Closeness.entries) for (frames in listOf(1, 5, 100, 3000, 14407)) {
            val pieces = WatchPlan.pieces(frames, 30.0, closeness)
            assertTrue(pieces.size <= WatchPlan.MAX_PIECES)
            val seen = pieces.flatMap { (start, length) -> start until start + length }.toSet()
            assertTrue((0 until frames).all { it in seen })
        }
    }

    @Test
    fun everyQuestionSeesEveryPiece() {
        val asks = WatchAsk.of(setOf(WatchLook.WHOLE, "1"), listOf(WatchLook("1", "Hands", "their hands", "Actions", Telling.SHORT), WatchLook("2", "Hat", "")))
        assertEquals(listOf(WatchAsk.Part.DOING, WatchAsk.Part.AROUND, WatchAsk.Part.LOOK), asks.map { it.part })
        val nodes = JSONObject(WatchPlan.workflow("clip.mp4", "m", listOf(0 to 24, 24 to 24), asks, "abc", 7)).getJSONObject("nodes")
        assertEquals(24, nodes.getJSONObject("101").getJSONObject("inputs").getInt("batch_index"))
        asks.indices.forEach { n ->
            val ask = nodes.getJSONObject("${1000 + n}").getJSONObject("inputs")
            assertEquals("101", ask.getJSONArray("videos.video2").getString(0))
            val save = nodes.getJSONObject("${2000 + n}").getJSONObject("inputs")
            assertEquals("comfychair_watch/abc_q$n", save.getString("filename_prefix"))
            assertEquals("${1000 + n}", save.getJSONArray("text").getString(0))
        }
        assertEquals(asks, asks.map { WatchAsk.fromJson(JSONObject(it.toJson().toString())) })
        // Nothing ticked, or only a button that is gone, is the whole clip; a button alone is only that
        assertEquals(2, WatchAsk.of(setOf("gone"), emptyList()).size)
        assertEquals(listOf("2"), WatchAsk.of(setOf("2"), listOf(WatchLook("2", "Hat", ""))).map { it.look?.id })
    }

    @Test
    fun theSmallModelIsChosen() {
        assertEquals("sub/${WatchPlan.MODEL_FILE}", WatchPlan.chooseModel(listOf("qwen3.5_27b.safetensors", "sub/${WatchPlan.MODEL_FILE}")))
        assertNull(WatchPlan.chooseModel(listOf("qwen3vl_8b.safetensors", "qwen3.5_9b_flux3_prompt_upsampler.safetensors")))
    }

    @Test
    fun aButtonIsAskedByItself() {
        val own = WatchLook("1", "Hands", "what the hands pick up", "Actions", Telling.LONG)
        val question = WatchPlan.question(2, WatchAsk(WatchAsk.Part.LOOK, own))
        assertTrue(question, "What to describe: Hands. what the hands pick up\n" in question && "These 2 videos" in question)
        assertTrue(question, "PLACE" !in question && "picture" !in question.lowercase() && "MOMENT |" in question && "two or three full paragraphs" in question)
        assertTrue("for more than one person" in question)
        assertTrue("for more than one person" !in WatchPlan.question(2, WatchAsk(WatchAsk.Part.LOOK, own.copy(section = "Camera"))))
        assertEquals(own, WatchLook.fromJson(own.toJson()))
        assertTrue("picture each time" !in Polish.lookQuestion("Actions", "", "hands", clip = true))
    }

    @Test
    fun buttonsFromBeforeAreKept() {
        val old = JSONArray("""[{"id":"CLOTHES","name":"Clothes","words":"what each person wears, with colours and materials"},{"id":"CAMERA","name":"Cam","words":"only zooms"},{"id":"x","name":"Cups","words":"the cups"}]""")
        val looks = WatchLook.listFromJson(old) { it.copy(name = "named") }
        assertEquals(listOf("CLOTHES", "CAMERA", "x", "HANDS", "FACE"), looks.map { it.id })
        assertEquals(listOf("People", "Camera", "Actions", "Actions", "Actions"), looks.map { it.section })
        assertTrue(looks[0].words.startsWith("Everything each person wears"))
        assertEquals("only zooms", looks[1].words)
        assertEquals("named", looks[3].name)
        // Saved once, a removed one stays away
        val again = JSONArray().apply { looks.dropLast(1).forEach { put(it.toJson()) } }
        assertEquals(looks.dropLast(1), WatchLook.listFromJson(again))
    }

    @Test
    fun whatAButtonFoundBecomesCards() {
        val hands = WatchAsk(WatchAsk.Part.LOOK, WatchLook("1", "Hands", "hands"))
        val two = WatchPlan.read("Man in coat: lifts phone | lifts a phone with the right hand.\nHe smiles.\n\n- Woman: waves | The woman waves.", hands, Telling.FULL, ids)
        assertEquals(listOf("Man in coat: lifts phone", "Woman: waves"), two.map { it.name })
        assertEquals("{S} lifts a phone with the right hand. He smiles.", two[0].text)
        assertEquals("{S} waves.", two[1].text)
        val labelled = WatchPlan.read("MOMENT | x\nCARD | Man in coat | holds a phone. He smiles: at her.\nCARD | Woman | They wave.", hands, Telling.FULL, ids)
        assertEquals(listOf("{S} holds a phone. He smiles: at her.", "Woman"), listOf(labelled[0].text, labelled[1].name))
        val colon = WatchPlan.read("Man in coat: holds a phone.", hands, Telling.FULL, ids).single()
        assertEquals("Man in coat" to "{S} holds a phone.", colon.name to colon.text)
        assertTrue(two.all { it.seen && it.section == "Actions" })
        val camera = WatchAsk(WatchAsk.Part.LOOK, WatchLook("2", "Camera", "", "Camera"))
        assertEquals("It pans left. Then it stops.", WatchPlan.read("Slow pan | It pans left.\nThen it stops.", camera, Telling.FULL, ids).single().text)
        assertTrue(WatchPlan.read(" \n", camera, Telling.FULL, ids).isEmpty())
    }

    @Test
    fun anAnswerBecomesCards() {
        val cards = WatchPlan.read(
            """
            Here you go:
            PERSON | man | Man in coat | with short dark hair and a long dark coat
            - **PERSON** | woman | Woman in red | with auburn hair and a red dress.
            PLACE | Station at dusk | A railway platform at dusk.
            ACTION | Man in coat | Runs along | Runs along the platform.
            ACTION | Man in coat, Woman in red | Hug | hug each other
            SOUND | Train | A train engine rumbling.
            """.trimIndent(), newId = ids
        )
        assertEquals(listOf("People", "People", "Scene", "Actions", "Actions", "Sound"), cards.map { it.section })
        val board = Board(cards)
        val prompt = BoardPrompt.write(board, BoardPrompt.Media(edit = true, videos = 1))
        assertTrue(prompt, prompt.contains("<Subject 1> is the man in <Video 1> with short dark hair and a long dark coat."))
        assertTrue(prompt, prompt.contains("<Subject 1> runs along the platform. <Subject 1> and <Subject 2> hug each other."))
        // No swapping of people who are in the clip already
        assertTrue(!prompt.contains("Replace"))
    }

    @Test
    fun anAnswerInItsOwnWordsIsKept() {
        val cards = WatchPlan.read("A man runs along a platform\nand waves.", newId = ids)
        assertEquals("A man runs along a platform and waves.", cards.single().text)
        assertTrue(WatchPlan.read("  ", newId = ids).isEmpty())
    }

    @Test
    fun theModelsOwnNotesAreLeftOut() {
        val cards = WatchPlan.read("MOMENT | Man holds a phone.\n**MOMENT 2** | Same.\n\nPERSON | Man in grey | He wears glasses.\nPERSON | woman | Ann | Tall, in red.\nPERSON | woman | Eve | A woman wearing a hat.\nPERSON | Man in coat | dark hair, a beard | holds a phone\nACTION | Man in grey | Lifts a phone with his right hand.", newId = ids)
        assertEquals(listOf("who wears glasses", "with this look: Tall, in red", "wearing a hat", "with dark hair, a beard", "{S} lifts a phone with his right hand."), cards.map { it.text })
        assertEquals(listOf("Man in grey", "Ann"), cards.take(2).map { it.name })
        assertEquals(listOf(cards[0].id), cards[4].by)
        assertEquals(Sex.MALE, cards[0].sex)
        val hands = WatchAsk(WatchAsk.Part.LOOK, WatchLook("1", "Hands", "hands"))
        assertEquals("{S} opens a door.", WatchPlan.read("MOMENT | The hand is on the door.\nOpens door | opens a door.", hands, Telling.FULL, ids).single().text)
    }

    @Test
    fun aLostLabelAndCapitalsAreMended() {
        val around = WatchAsk(WatchAsk.Part.AROUND)
        val cards = WatchPlan.read("KITCHEN | MODERN KITCHEN | WHITE CABINETS. POTS ON THE STOVE.\nCAMERA | Fixed | It stays still.", around, Telling.FULL, ids)
        assertEquals(listOf("Scene", "Camera"), cards.map { it.section })
        assertEquals("Modern kitchen", cards[0].name)
        assertEquals("White cabinets. Pots on the stove.", cards[0].text)
        assertEquals(1, WatchPlan.read("CAMERA | Fixed | It stays still.", around, Telling.FULL, ids).size)
    }

    @Test
    fun aWomanIsNotTheManInHerName() {
        val cards = WatchPlan.read("PERSON | Man in coat | with a hood\nACTION | Man in coat, Woman in coat | hold phone | The man holds the phone.\nACTION | Woman in coat | laugh | laughs.\nACTION | the man in coat | nod | nods.", newId = ids)
        val (man, woman) = cards.filter { it.isPerson }
        assertEquals("Woman in coat" to Sex.FEMALE, woman.name to woman.sex)
        assertEquals("{S} holds the phone.", cards.first { it.section == "Actions" }.text)
        val hand = WatchPlan.read("PERSON | Woman | long black hair, a maroon dress, a pearl necklace | stands there\nACTION | Woman | keeps still | Her hand stays near her mouth.", newId = ids)
        assertEquals(listOf("Woman", "with long black hair, a maroon dress, a pearl necklace", "{S}'s hand stays near her mouth."), listOf(hand[0].name, hand[0].text, hand[1].text))
        assertEquals("their hand stays near her mouth.", hand[1].plainText)
        assertEquals(listOf(listOf(man.id), listOf(woman.id), listOf(man.id)), cards.filter { !it.isPerson }.map { it.by })
    }

    @Test
    fun moreCanBeWritten() {
        val parts = listOf(WatchAsk.Part.DOING, WatchAsk.Part.AROUND).map { WatchAsk(it) }
        val (doing, around) = parts.map { WatchPlan.question(1, it, Telling.SHORT) }
        assertTrue(doing, "what they do, in one full sentence" in doing && "Watch this short clip." in doing && "PLACE" !in doing)
        assertTrue(around, "The place, in one full sentence: where it is" in around && "PERSON" !in around)
        assertTrue("what they do, in four to six full sentences" in WatchPlan.question(1, parts[0], Telling.LONG))
        val cards = WatchPlan.read("Here:\nPERSON | man | Tom | with a coat.\nIt is long and grey.\nPLACE | Pier | A pier.\n\nFog lies over it.", Telling.LONG, ids)
        assertEquals(listOf("with a coat. It is long and grey.", "A pier. Fog lies over it."), cards.map { it.text })
    }
}

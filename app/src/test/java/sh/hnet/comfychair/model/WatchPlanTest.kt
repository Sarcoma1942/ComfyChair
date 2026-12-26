package sh.hnet.comfychair.model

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
    fun everyPieceIsAVideoInput() {
        val json = WatchPlan.workflow("clip.mp4", "m", listOf(0 to 24, 24 to 24), "q", "abc", 7)
        val nodes = JSONObject(json).getJSONObject("nodes")
        val ask = nodes.getJSONObject("4").getJSONObject("inputs")
        assertEquals("101", ask.getJSONArray("videos.video2").getString(0))
        assertEquals(24, nodes.getJSONObject("101").getJSONObject("inputs").getInt("batch_index"))
        assertEquals("comfychair_watch/abc", nodes.getJSONObject("5").getJSONObject("inputs").getString("filename_prefix"))
    }

    @Test
    fun theSmallModelIsChosen() {
        assertEquals("sub/${WatchPlan.MODEL_FILE}", WatchPlan.chooseModel(listOf("qwen3.5_27b.safetensors", "sub/${WatchPlan.MODEL_FILE}")))
        assertNull(WatchPlan.chooseModel(listOf("qwen3vl_8b.safetensors", "qwen3.5_9b_flux3_prompt_upsampler.safetensors")))
    }

    @Test
    fun theModelIsToldWhatToLookAtHardest() {
        val own = WatchLook("1", "Hands", "their hands,\n and what they pick up. ")
        val question = WatchPlan.question(2, listOf(own, WatchLook("2", "Tattoos", " ")))
        assertTrue(question, question.contains("Look hardest at: their hands, and what they pick up; Tattoos. Write what you see"))
        assertTrue("Look hardest" !in WatchPlan.question(2, emptyList()))
        assertEquals(own, WatchLook.fromJson(own.toJson()))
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
    fun moreCanBeWritten() {
        val short = WatchPlan.question(1, emptyList())
        val long = WatchPlan.question(1, listOf(WatchLook("1", "Hands", "their hands, in two sentences")), Telling.LONG)
        assertTrue(short, "PLACE | short name | one sentence on where it is\n" in short && "very specific" !in short)
        assertTrue(long, "PLACE | short name | a full paragraph of six to eight sentences on where it is and everything in it" in long)
        assertTrue(long, "write that much" in long && "very specific" in long)
        val cards = WatchPlan.read("Here:\nPERSON | man | Tom | with a coat.\nIt is long and grey.\nPLACE | Pier | A pier.\n\nFog lies over it.", Telling.LONG, ids)
        assertEquals(listOf("with a coat. It is long and grey.", "A pier. Fog lies over it."), cards.map { it.text })
    }
}

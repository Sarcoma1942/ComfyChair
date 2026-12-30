package sh.hnet.comfychair.model

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewsTest {
    private val set = PreviewSet("s", "Anna · Beach", listOf("one", "two"), listOf(
        Preview("a", 0, 123_456_789_012, ready = true, full = FullClip("f", "job", plain = true)), Preview("b", 1, 5, error = "no room")
    ))

    @Test
    fun aSetIsKeptAsItIs() = assertEquals(set, PreviewSet.fromJson(JSONObject(set.toJson().toString())))

    @Test
    fun theWorkflowsTakeTurns() = assertEquals(listOf(0, 1, 0), set.next(3))

    @Test
    fun onlyPreviewsToComeKeepItBusy() {
        assertFalse(set.busy)
        assertTrue(set.with("b") { it.copy(error = null) }.busy)
    }

    @Test
    fun choicesAreKept() {
        val choice = PreviewChoice(0.4, 0.35, 12, goOn = false)
        assertEquals(choice, PreviewChoice.fromJson(JSONObject(choice.toJson().toString())))
        assertEquals(PreviewChoice(), PreviewChoice.fromJson(null))
    }
}

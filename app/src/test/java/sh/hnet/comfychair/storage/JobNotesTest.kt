package sh.hnet.comfychair.storage

import java.io.File
import java.nio.file.Files
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class JobNotesTest {
    private val folder = Files.createTempDirectory("notes").toFile()
    private val file = File(folder, "a.prompts.lines.json")
    private val old = File(folder, "a.prompts.json")
    private val notes = JobNotes(file, old)
    private fun texts() = notes.read { it as? String }

    @Test
    fun whatIsAddedIsThereAgain() {
        assertEquals(emptyMap<String, String>(), texts())
        notes.add(mapOf("one" to "Two\nlines, \"quoted\"", "two" to ""))
        notes.add(mapOf("three" to "Anné", "two" to "later"))
        assertEquals(mapOf("one" to "Two\nlines, \"quoted\"", "two" to "later", "three" to "Anné"), texts())
    }

    @Test
    fun whatWasKeptBeforeIsTakenOver() {
        old.writeText(JSONObject().put("x", "from before").put("y", "older").toString())
        notes.add(mapOf("y" to "newer"))
        val all = mapOf("x" to "from before", "y" to "newer")
        assertEquals(all, texts())
        assertFalse(old.exists())
        assertEquals(all, texts())
    }

    @Test
    fun aLineCutShortSpoilsNoOther() {
        notes.add(mapOf("one" to "1", "two" to "a longer text"))
        file.writeText(file.readText().dropLast(6))
        notes.add(mapOf("three" to "3"))
        assertEquals(mapOf("one" to "1", "three" to "3"), texts())
    }
}

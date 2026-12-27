package sh.hnet.comfychair.util

import java.util.Base64
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sh.hnet.comfychair.model.Sex
import sh.hnet.comfychair.model.Tagged

/** Files as ComfyUI's SaveVideo and SaveImage write them, with the app's note on the cards. */
class FileNotesTest {
    private val video = Base64.getDecoder().decode("AAAAHGZ0eXBpc29tAAACAGlzb21pc28ybXA0MQAABMxtb292AAAAbG12aGQAAAAAAAAAAAAAAAAAAAPoAAAAfQABAAABAAAAAAAAAAAAAAAAAQAAAAAAAAAAAAAAAAAAAAEAAAAAAAAAAAAAAAAAAE" +
        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAACAAACZ3RyYWsAAABcdGtoZAAAAAMAAAAAAAAAAAAAAAEAAAAAAAAAfQAAAAAAAAAAAAAAAAAAAAAAAQAAAAAAAAAAAAAAAAAAAAEAAAAAAAAA" +
        "AAAAAAAAAEAAAAAAIAAAACAAAAAAACRlZHRzAAAAHGVsc3QAAAAAAAAAAQAAAH0AAAAAAAEAAAAAAd9tZGlhAAAAIG1kaGQAAAAAAAAAAAAAAAAAADAAAAAGAFXEAAAAAAAtaGRscgAAAAAAAAAAdm" +
        "lkZQAAAAAAAAAAAAAAAFZpZGVvSGFuZGxlcgAAAAGKbWluZgAAABR2bWhkAAAAAQAAAAAAAAAAAAAAJGRpbmYAAAAcZHJlZgAAAAAAAAABAAAADHVybCAAAAABAAABSnN0YmwAAADac3RzZAAAAAAA" +
        "AAABAAAAym1wNHYAAAAAAAAAAQAAAAAAAAAAAAAAAAAAAAAAIAAgAEgAAABIAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAY//8AAABgZXNkcwAAAAADgICATwABAASAgI" +
        "BBIBEAAAAAABcAAAAAAAWAgIAvAAABsAEAAAG1iRMAAAEAAAABIADEjYgAxQEEBBRDAAABskxhdmM2My4yNC4xMDAGgICAAQIAAAAUYnRydAAAAAAAABcAAAAAAAAAABhzdHRzAAAAAAAAAAEAAAAD" +
        "AAACAAAAABxzdHNjAAAAAAAAAAEAAAABAAAAAwAAAAEAAAAgc3RzegAAAAAAAAAAAAAAAwAAAB8AAAAfAAAAHgAAABRzdGNvAAAAAAAAAAEAAAT4AAAB8XVkdGEAAAHpbWV0YQAAAAAAAAAhaGRscg" +
        "AAAAAAAAAAbWR0YQAAAAAAAAAAAAAAAAAAAAA/a2V5cwAAAAAAAAADAAAAEm1kdGFjb21meWNoYWlyAAAADm1kdGFwcm9tcHQAAAAPbWR0YWVuY29kZXIAAAF9aWxzdAAAAFcAAAABAAAAT2RhdGEA" +
        "AAABAAAAAHsicGVvcGxlIjogW3siaWQiOiAiYSIsICJuYW1lIjogIkFublx1MDBlOSIsICJzZXgiOiAiRkVNQUxFIn1dfQAAAPkAAAACAAAA8WRhdGEAAAABAAAAAHsiMSI6IHsiY2xhc3NfdHlwZS" +
        "I6ICJMb2FkSW1hZ2UiLCAiaW5wdXRzIjogeyJpbWFnZSI6ICJyMnZfcmVmX2FiYWJhYmFiYWJhYmFiYWJhYmFiYWJhYmFiYWJhYmFiLmpwZyJ9fSwgIjIiOiB7ImNsYXNzX3R5cGUiOiAiTWluaU1h" +
        "eEgzUmVmZXJlbmNlVG9WaWRlbyIsICJpbnB1dHMiOiB7InByb21wdCI6ICJzdWJqZWN0X2RlZmluaXRpb25zOlxuPFN1YmplY3QgMT4gaXMgdGhlIHdvbWFuIn19fQAAACUAAAADAAAAHWRhdGEAAA" +
        "ABAAAAAExhdmY2My4xNi4xMDAAAAAIZnJlZQAAAGRtZGF0AAABswAQBwAAAbYQYFGCPbfxtt+/AADCRgj238bbfgAAAbMAEAcAAAG2EOBxgsW38bbfvwAAw0YLFt/G234AAAGzABAHAAABthFg0Yjb" +
        "fxtt+wAAxkYjbfxtt+8=")
    private val picture = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAQAAAAECAIAAAAmkwkpAAAAH3RFWHRwcm9tcHQAeyIxIjp7ImNsYXNzX3R5cGUiOiJYIn19Mtv95QAAAEp0RVh0Y29tZnljaGFpcgB7InBlb3BsZSI6IFt7ImlkIj" +
        "ogImEiLCAibmFtZSI6ICJBbm5cdTAwZTkiLCAic2V4IjogIkZFTUFMRSJ9XX3MFejAAAAADElEQVR4nGNgIB0AAAA0AAF2Xq7DAAAAAElFTkSuQmCC")

    private var fetched = 0
    private fun read(name: String, file: ByteArray): Map<String, String>? = runBlocking {
        FileNotes.read(name) { from, length ->
            val part = file.copyOfRange(minOf(from, file.size.toLong()).toInt(), minOf(from + length, file.size.toLong()).toInt())
            fetched += part.size
            part
        }
    }

    private fun check(texts: Map<String, String>?) {
        assertTrue("class_type" in texts!!.getValue("prompt"))
        val who = Tagged.parse(texts[Tagged.FILE_KEY])!!.all.people.single()
        assertEquals("Ann\u00e9", who.name)
        assertEquals(Sex.FEMALE, who.sex)
    }

    private fun box(size: Int, type: String) = byteArrayOf((size shr 24).toByte(), (size shr 16).toByte(), (size shr 8).toByte(), size.toByte()) + type.toByteArray() + ByteArray(size - 8)

    @Test
    fun aVideoWithItsTextsFirst() = check(read("a.mp4", video))

    @Test
    fun aLongVideoWithItsTextsLastIsNotFetchedWhole() {
        val head = video.copyOfRange(0, 28)
        val moov = video.copyOfRange(28, 28 + 1228)
        check(read("a.mp4", head + box(5_000_000, "mdat") + moov))
        assertTrue(fetched < 600_000)
    }

    @Test
    fun aPicture() = check(read("a.png", picture))

    @Test
    fun filesWithoutTexts() {
        assertEquals(emptyMap<String, String>(), read("a.mp4", ByteArray(0)))
        assertEquals(emptyMap<String, String>(), read("a.mp4", ByteArray(5000) { 7 }))
        assertEquals(emptyMap<String, String>(), read("a.png", ByteArray(300_000) { 7 }))
        assertEquals(emptyMap<String, String>(), read("a.jpg", picture))
        assertNull(runBlocking { FileNotes.read("a.mp4") { _, _ -> null } })
    }
}

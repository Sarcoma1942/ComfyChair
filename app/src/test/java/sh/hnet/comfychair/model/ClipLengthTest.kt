package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClipLengthTest {
    private val h3 = ClipLength(24.0, 5, 16384, 17)
    private val wan = ClipLength(16.0, 1, 16384, 4)

    @Test
    fun wholeSecondsComeBackAsPicked() {
        for (length in listOf(h3, wan)) for (s in 1..60) assertEquals(s.toString(), length.seconds(length.frames(s.toDouble())!!))
        assertEquals(243, h3.frames(10.0))
        assertEquals(124, h3.frames(5.0))
        assertEquals(81, wan.frames(5.0))
    }

    @Test
    fun inBetweenHasOneDecimal() {
        assertEquals("9.4", h3.seconds(226))
        assertEquals(226, h3.frames(9.4))
        assertEquals("0.2", h3.seconds(5))
    }

    @Test
    fun onlyLengthsTheModelMakes() {
        assertEquals(5, h3.frames(0.1))
        assertNull(h3.frames(0.0))
        assertNull(h3.frames(9999.0))
        assertEquals(124, h3.nearest(125.0))
    }

    @Test
    fun framesASecond() {
        assertEquals(24.0, ClipLength.fps("""{"nodes":{"1":{"class_type":"MiniMaxH3ReferenceToVideo"}}}""", "48")!!, 0.0)
        assertEquals(16.0, ClipLength.fps("""{"nodes":{}}""", "16")!!, 0.0)
        assertEquals(30.0, ClipLength.fps("""{"nodes":{"1":{"class_type":"CreateVideo","inputs":{"fps":30}}}}""", null)!!, 0.0)
        assertNull(ClipLength.fps("""{"nodes":{"1":{"class_type":"CreateVideo","inputs":{"fps":["2",0]}}}}""", null))
        assertNull(ClipLength.fps("""{"nodes":{}}""", ""))
    }
}

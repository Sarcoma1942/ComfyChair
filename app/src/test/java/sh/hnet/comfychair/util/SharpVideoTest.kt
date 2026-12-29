package sh.hnet.comfychair.util

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharpVideoTest {
    private fun layers(name: String) = SharpVideo.layers(File("src/main/res/raw/$name.txt").readText())
    private val large = listOf("sharp_net_large", "sharp_net_large_clean")
    private val small = listOf("sharp_net_small", "sharp_net_small_clean")
    private fun count(source: String, what: String) = source.split(what).size - 1

    @Test
    fun `the networks have all their layers`() {
        for ((names, textures) in listOf(large to 2, small to 1)) for (net in names.map(::layers)) {
            assertEquals(8, net.size)
            // Each reads what the one before made, and the last what all of them did, for red, green and blue
            assertEquals(listOf(1) + List(6) { textures } + 7 * textures, net.map { it.inputs })
            assertEquals(List(7) { textures } + 3, net.map { it.outputs })
            // 3x3 of the picture, 3x3 of both signs, then both signs of the seven before
            assertEquals(
                listOf(9 * textures) + List(6) { 18 * textures * textures } + 14 * textures * 3,
                net.map { count(it.source, "mat4(") }
            )
            // Every value is read once, whatever it's used for
            assertEquals(listOf(9) + List(6) { 9 * textures } + 7 * textures, net.map { count(it.source, "texelFetch(") })
            // Phones have to be able to read sixteen textures at once and draw into four, not more
            assertTrue(net.all { it.inputs <= 16 && it.outputs <= 4 })
        }
    }

    @Test
    fun `every number is a float to GLSL`() {
        for (net in (large + small).map(::layers)) {
            val matrices = Regex("mat4\\(([^)]*)\\)").findAll(net.joinToString("") { it.source }).map { it.groupValues[1].split(", ") }.toList()
            assertTrue(matrices.all { it.size == 16 })
            assertTrue(matrices.flatten().all { '.' in it || 'e' in it })
        }
    }

    @Test
    fun `it eases off only when it stays too slow`() {
        val pace = SharpVideo.Pace()
        assertEquals(SharpVideo.Net.LARGE, pace.net(720, 1280))
        assertEquals(SharpVideo.Net.SMALL, pace.net(1080, 1920))
        assertEquals(null, pace.net(1440, 2560))
        // The odd slow one doesn't count
        repeat(20) { assertFalse(pace.measured(720, 1280, if (it % 3 == 0) 60f else 8f, 41.7f)) }
        assertFalse(pace.eased)
        repeat(3) { assertFalse(pace.measured(720, 1280, 30f, 41.7f)) }
        assertTrue(pace.measured(720, 1280, 30f, 41.7f))
        assertTrue(pace.eased)
        assertEquals(SharpVideo.Net.SMALL, pace.net(720, 1280))
        // A smaller video still gets the large one
        assertEquals(SharpVideo.Net.LARGE, pace.net(480, 854))
        repeat(4) { pace.measured(720, 1280, 30f, 41.7f) }
        assertEquals(null, pace.net(720, 1280))
        repeat(8) { assertFalse(pace.measured(720, 1280, 30f, 41.7f)) }
    }

    @Test
    fun `twice the pictures leave half the time`() {
        val pace = SharpVideo.Pace()
        repeat(4) { pace.measured(720, 1280, 15f, 41.7f) }
        assertEquals(SharpVideo.Net.LARGE, pace.net(720, 1280))
        repeat(4) { pace.measured(720, 1280, 15f, 20.8f) }
        assertEquals(SharpVideo.Net.SMALL, pace.net(720, 1280))
    }

    @Test
    fun `a copy is twice as large, within reason`() {
        assertEquals(960 to 1728, SharpVideo.savedAt(480, 864))
        assertEquals(1440 to 2560, SharpVideo.savedAt(720, 1280))
        assertEquals(1440 to 2560, SharpVideo.savedAt(1080, 1920))
        assertEquals(2160 to 3840, SharpVideo.savedAt(2160, 3840))
        val (width, height) = SharpVideo.savedAt(1001, 777)
        assertTrue(width % 2 == 0 && height % 2 == 0)
    }

    @Test
    fun `only what a phone's screen has room for is doubled`() {
        assertTrue(SharpVideo.doubles(1088, 1920))
        assertFalse(SharpVideo.doubles(1440, 2560))
    }

    @Test
    fun `a video is drawn as large as the screen shows it`() {
        assertEquals(1440 to 2560, SharpVideo.drawnAt(720, 1280, 1440, 3136))
        assertEquals(1440 to 810, SharpVideo.drawnAt(1280, 720, 1440, 3136))
        // Never smaller than it is, and a large one as it is
        assertEquals(1920 to 1080, SharpVideo.drawnAt(1920, 1080, 1440, 3136))
        assertEquals(1440 to 2560, SharpVideo.drawnAt(1440, 2560, 1080, 2400))
    }

    @Test
    fun `each amount is stronger than the one before`() {
        assertEquals(0f, SharpVideo.strength(1), 0f)
        SharpVideo.AMOUNTS.zipWithNext { a, b -> assertTrue(SharpVideo.strength(b) > SharpVideo.strength(a)) }
        assertEquals(SharpVideo.strength(10), SharpVideo.strength(99), 0f)
    }
}

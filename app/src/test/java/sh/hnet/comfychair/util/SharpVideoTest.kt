package sh.hnet.comfychair.util

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharpVideoTest {
    private val shaders = SharpVideo.shaders(File("src/main/res/raw/sharp_net.txt").readText())

    @Test
    fun `the network has all its layers`() {
        assertEquals(8, shaders.size)
        // 3x3 of the picture, 3x3 of both signs, then both signs of the seven before
        assertEquals(listOf(9, 18, 18, 18, 18, 18, 18, 14), shaders.map { it.split("mat4(").size - 1 })
        assertEquals(7, shaders.last().split("uniform").size - 1)
        shaders.forEach { assertEquals(1, it.split("sum += vec4(").size - 1) }
    }

    @Test
    fun `every number is a float to GLSL`() {
        val numbers = Regex("mat4\\(([^)]*)\\)").findAll(shaders.joinToString("")).flatMap { it.groupValues[1].split(", ") }.toList()
        assertEquals(16 * (9 + 18 * 6 + 14), numbers.size)
        assertTrue(numbers.all { '.' in it || 'e' in it })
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

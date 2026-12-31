package sh.hnet.comfychair.model

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JobClockTest {
    private fun scene(n: Int, take: String) = """
        "s${n}_1": {"class_type": "RandomNoise", "inputs": {"noise_seed": $n}},
        "s${n}_2": {"class_type": "SamplerCustomAdvanced", "inputs": {"noise": ["s${n}_1", 0], "model": ["s1_9", 0]}},
        "s${n}_3": {"class_type": "VAEDecode", "inputs": {"samples": ["s${n}_2", 0]}},
        "s${n}_4": {"class_type": "SaveVideo", "inputs": {"video": ["s${n}_3", 0], "filename_prefix": "ComfyChair_scene_$take"}}"""
    private val graph = JSONObject("""{"s1_9": {"class_type": "UNETLoader", "inputs": {}}, ${scene(1, "a")}, ${scene(2, "b")}, "check_look": {"class_type": "TextGenerateV2", "inputs": {"video": ["s1_3", 0]}}}""")
    private val seconds = mapOf("a" to 8, "b" to 8)
    private val s = 1000L

    /** The first clip: 100 s for ten steps, 10 s to decode */
    private fun first(clock: JobClock) {
        clock.at("s1_9", 0)
        clock.at("s1_1", 5 * s)
        clock.at("s1_2", 5 * s)
        for (i in 1..10) clock.step("s1_2", i, 10, (5 + i * 10) * s)
        clock.at("s1_3", 105 * s)
        clock.at("s1_4", 115 * s)
        clock.at("s2_1", 116 * s)
        clock.at("s2_2", 116 * s)
    }

    @Test
    fun theFirstClipEver() {
        val clock = JobClock(graph, seconds, HashMap())
        assertEquals(setOf("a", "b"), clock.takes)
        assertNull(clock.done("a", 0))
        assertNull(clock.left(listOf("a", "b"), 0))
        clock.at("s1_2", 5 * s)
        clock.step("s1_2", 1, 10, 15 * s)
        assertNull(clock.left(listOf("a", "b"), 15 * s))
        clock.step("s1_2", 5, 10, 55 * s)
        // 50 s of sampling and what comes after it, and all of the second
        val left = clock.left(listOf("a", "b"), 55 * s)!!
        assertTrue("$left", left in 150.0..180.0)
        assertEquals(0.47f, clock.done("a", 55 * s)!!, 0.05f)
        assertEquals(0f, clock.done("b", 55 * s)!!, 0.01f)
        // Between two steps it goes on
        assertTrue(clock.done("a", 60 * s)!! > clock.done("a", 55 * s)!!)
        assertTrue(clock.left(listOf("a", "b"), 60 * s)!! < left)
    }

    @Test
    fun laterOnesGoByTheFirst() {
        val times = HashMap<String, Double>()
        val clock = JobClock(graph, seconds, times)
        first(clock)
        assertEquals(0.99f, clock.done("a", 116 * s)!!, 0f)
        assertEquals(111.0, clock.left(listOf("b"), 116 * s)!!, 1.0)
        // Before the first step's through, by how long it takes
        assertEquals(0.45f, clock.done("b", 166 * s)!!, 0.02f)
        // Another job, and longer clips
        val next = JobClock(graph, mapOf("a" to 16, "b" to 8), HashMap(times))
        assertEquals(222.0 + 111 + 10, next.left(listOf("a", "b"), 0)!!, 2.0)
        assertNull(next.done("a", 0))
        // The look at the clips comes on top once it's known
        clock.at("s2_3", 216 * s)
        clock.at("s2_4", 226 * s)
        clock.at("check_look", 227 * s)
        clock.at(null, 257 * s)
        assertEquals(30.0, times["TextGenerateV2"]!!, 0.0)
        assertEquals(222.0 + 5 + 30, JobClock(graph, seconds, times).left(listOf("a", "b"), 0)!!, 2.0)
    }

    @Test
    fun comingBackInTheMiddle() {
        val times = HashMap<String, Double>()
        first(JobClock(graph, seconds, times))
        val before = HashMap(times)
        val clock = JobClock(graph, seconds, times)
        clock.lost()
        clock.at("s2_2", 1000 * s, seen = false)
        clock.step("s2_2", 6, 10, 1001 * s)
        assertEquals(0.99f, clock.done("a", 1001 * s)!!, 0f)
        assertEquals(0.55f, clock.done("b", 1001 * s)!!, 0.05f)
        // How long it took isn't known, so nothing is learnt from it
        clock.at("s2_3", 1040 * s)
        assertEquals(before, times)
        // Nodes it doesn't know, and nothing at all
        clock.at("zzz", 1041 * s)
        clock.step("zzz", 1, 2, 1041 * s)
        assertNull(JobClock(JSONObject(), seconds, times).done("a", 0))
    }

    @Test
    fun aJobOfOneClip() {
        val job = JSONObject("""{"9": {"class_type": "UNETLoader", "inputs": {}}, "2": {"class_type": "SamplerCustomAdvanced", "inputs": {"model": ["9", 0]}},
            "3": {"class_type": "VAEDecode", "inputs": {"samples": ["2", 0]}}, "4": {"class_type": "SaveVideo", "inputs": {"video": ["3", 0], "filename_prefix": "comfychair_angles/x"}}}""")
        val times = HashMap<String, Double>()
        val clock = JobClock(job, mapOf("x" to 9.0), times, "x")
        clock.at("9", 0)
        assertNull(clock.left(listOf("x"), 1 * s))
        clock.at("2", 20 * s)
        for (i in 1..10) clock.step("2", i, 10, (20 + i * 9) * s)
        assertTrue(clock.done("x", 110 * s)!! > 0.8f)
        clock.at("3", 110 * s)
        clock.at("4", 119 * s)
        clock.at(null, 120 * s)
        assertEquals(10.0, times.getValue("SamplerCustomAdvanced@2"), 0.01)
        assertEquals(20.0, times.getValue("UNETLoader@9"), 0.01)
        // The next one is told from the start: loading as before, and half the clip half the time
        val next = JobClock(job, mapOf("x" to 4.5), times, "x")
        next.at("9", 0)
        assertEquals(20.0 + 45 + 4.5 + 1, next.left(listOf("x"), 0)!!, 0.6)
        // Loaded already
        val third = JobClock(job, mapOf("x" to 9.0), times, "x")
        third.cached(listOf("9"))
        third.at("2", 0)
        assertEquals(100.0, third.left(listOf("x"), 0)!!, 0.6)
        assertEquals(0.45f, third.done("x", 45 * s)!!, 0.03f)
    }
}

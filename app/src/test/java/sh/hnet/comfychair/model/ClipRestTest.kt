package sh.hnet.comfychair.model

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipRestTest {
    private val kj = ClipRest.Waiter("Sleep", "input", "seconds", "minutes")
    private fun raw(name: String): String = JSONObject(File("src/main/res/raw/$name.json").takeIf { it.exists() }?.readText() ?: File("app/src/main/res/raw/$name.json").readText())
        .let { JSONObject().put("nodes", it.getJSONObject("nodes")).toString() }
    private fun nodes(job: String) = JSONObject(job).getJSONObject("nodes")
    private fun JSONObject.inputs(id: String) = getJSONObject(id).getJSONObject("inputs")
    private fun JSONObject.rests() = keys().asSequence().filter { getJSONObject(it).getString("class_type") == "Sleep" }.toList()
    private fun rested(job: String, seconds: Int = 10) = nodes(ClipRest.add(job, kj, seconds))
    private fun time(job: String) = rested(job).let { it.inputs(it.rests().single()).getDouble("seconds") }

    @Test
    fun aClipWaitsRightBeforeItsMade() {
        val nodes = rested(raw("r2v_minimax_h3"))
        assertEquals("[\"24_rest\",0]", nodes.inputs("24").getJSONArray("guider").toString())
        assertEquals("[\"21\",0]", nodes.inputs("24_rest").getJSONArray("input").toString())
        assertEquals(0, nodes.inputs("24_rest").getInt("minutes"))
        assertTrue(nodes.inputs("24_rest").getDouble("seconds") in 10.0..10.9)
    }

    @Test
    fun aMinuteIsAMinuteAndNotSixtySeconds() {
        val inputs = rested(raw("r2v_minimax_h3"), 60).inputs("24_rest")
        assertEquals(1, inputs.getInt("minutes"))
        assertTrue(inputs.getDouble("seconds") < 1)
        val plain = nodes(ClipRest.add(raw("r2v_minimax_h3"), ClipRest.Waiter("ImpactSleep", "signal", "seconds", null), 60)).inputs("24_rest")
        assertFalse(plain.has("minutes"))
        assertTrue(plain.getDouble("seconds") in 60.0..60.9)
    }

    @Test
    fun anotherClipIsAnotherRestAndTheSameOneIsTheSame() {
        val job = PreviewGraph.withSeed(raw("r2v_minimax_h3"), 1)
        assertEquals(time(job), time(job), 0.0)
        // Only the seed is another, which the guider doesn't know of
        assertNotEquals(time(job), time(PreviewGraph.withSeed(job, 2)), 0.0)
        val longer = JSONObject(job).also { it.getJSONObject("nodes").inputs("7").put("length", 243) }.toString()
        assertNotEquals(time(job), time(longer), 0.0)
    }

    @Test
    fun everySceneOfAFilmHasItsOwn() {
        fun part(take: String, seed: Long, on: Boolean) = FilmGraph.Part(take, PreviewGraph.withSeed(raw("r2v_minimax_h3"), seed), 124, on, null, 0, false)
        val nodes = rested(FilmGraph.build(listOf(part("a", 1, false), part("b", 2, true)))!!)
        assertEquals(2, nodes.rests().size)
        assertEquals(2, nodes.rests().map { nodes.inputs(it).getDouble("seconds") }.toSet().size)
    }

    @Test
    fun theAnglesClipRestsButItsPicturesDont() {
        val set = AngleSet("x", "", AngleChoice(), 5, pictures = listOf(AnglePicture("p", Angle.WIDE, 3)))
        val workflow = JSONObject(raw("r2v_minimax_h3")).also { it.getJSONObject("nodes").inputs("7").put("prompt", "A pub") }.toString()
        assertTrue(ClipRest.any(AngleGraph.clip(workflow, set)!!))
        assertFalse(ClipRest.any(AngleGraph.pictures(workflow, set)!!))
    }

    @Test
    fun tinyPreviewsAndStillsGoStraightOnButTheWholeClipRests() {
        val workflow = raw("r2v_minimax_h3")
        assertFalse(ClipRest.any(PreviewGraph.preview(workflow, "a", 0.1)!!))
        assertTrue(ClipRest.any(PreviewGraph.full(workflow, "a", "b", 0.2, null)!!))
        val still = JSONObject(workflow).also { it.getJSONObject("nodes").inputs("28").put("filename_prefix", "ComfyChair-still-clip") }.toString()
        assertFalse(ClipRest.any(still))
        assertFalse(ClipRest.any("""{"nodes": {"1": {"class_type": "KSampler", "inputs": {}}, "2": {"class_type": "SaveImage", "inputs": {}}}}"""))
        assertFalse(ClipRest.any("not a job"))
    }

    @Test
    fun theOtherMiniMaxWorkflowsRestToo() {
        for (name in listOf("ttv_minimax_h3", "ttv_minimax_h3_turbo", "itv_minimax_h3", "itv_minimax_h3_turbo", "v2v_minimax_h3", "v2v_minimax_h3_turbo")) assertEquals(name, 1, rested(raw(name)).rests().size)
    }

    @Test
    fun whatTheServerWaitsWithIsReadFromTheServer() {
        val info = """{"Sleep": {"input": {"required": {"input": ["*", {}], "minutes": ["INT", {"default": 0}], "seconds": ["FLOAT", {"default": 0.0}]}}}}"""
        assertEquals(kj, ClipRest.waiter(info, "Sleep"))
        assertEquals(ClipRest.Waiter("ImpactSleep", "signal", "seconds", null),
            ClipRest.waiter("""{"ImpactSleep": {"input": {"required": {"signal": ["*"], "seconds": ["FLOAT", {}]}}}}""", "ImpactSleep"))
        assertNull(ClipRest.waiter("{}", "Sleep"))
        // Another pack's node of the same name
        assertNull(ClipRest.waiter("""{"Sleep": {"input": {"required": {"image": ["IMAGE"], "seconds": ["FLOAT", {}]}}}}""", "Sleep"))
    }
}

package sh.hnet.comfychair.model

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmoothClipsTest {
    private fun raw(name: String): String = JSONObject(File("src/main/res/raw/$name.json").takeIf { it.exists() }?.readText() ?: File("app/src/main/res/raw/$name.json").readText())
        .let { JSONObject().put("nodes", it.getJSONObject("nodes")).toString() }
    private fun smoothed(workflow: String) = JSONObject(SmoothClips.smooth(workflow, "rife.safetensors")).getJSONObject("nodes")
    private fun JSONObject.inputs(id: String) = getJSONObject(id).getJSONObject("inputs")
    private fun JSONObject.only(type: String) = keys().asSequence().filter { getJSONObject(it).getString("class_type") == type }.toList()

    @Test
    fun anH3ClipGetsTwiceTheFramesAtTwiceItsRate() {
        val nodes = smoothed(raw("r2v_minimax_h3"))
        assertEquals("[\"27_smooth\",0]", nodes.inputs("27").getJSONArray("images").toString())
        assertEquals("[\"48\",0]", nodes.inputs("27_smooth").getJSONArray("images").toString())
        assertEquals(2, nodes.inputs("27_smooth").getInt("multiplier"))
        assertEquals("rife.safetensors", nodes.inputs("smooth_model").getString("model_name"))
        assertEquals("[\"27_smooth_fps\",0]", nodes.inputs("27").getJSONArray("fps").toString())
        assertEquals("[\"47\",0]", nodes.inputs("27_smooth_fps").getJSONArray("values.a").toString())
        // The sound isn't touched
        assertEquals("[\"26\",0]", nodes.inputs("27").getJSONArray("audio").toString())
    }

    @Test
    fun aRateThatIsANumberIsDoubled() {
        val nodes = smoothed(raw("itv_minimax_h3"))
        assertEquals(48.0, nodes.inputs(nodes.only("CreateVideo").single()).getDouble("fps"), 0.0)
    }

    @Test
    fun aFilmsClipsAreSmoothedButNotWhatTheNextSceneStartsFrom() {
        val workflow = raw("r2v_minimax_h3")
        val film = FilmGraph.build(listOf(
            FilmGraph.Part("a", workflow, 124, false, null, 0, false),
            FilmGraph.Part("b", workflow, 124, true, null, 0, false)
        ))!!
        val before = JSONObject(film).getJSONObject("nodes")
        val nodes = smoothed(film)
        assertEquals(setOf("s1_27_smooth", "s2_27_smooth"), nodes.only("FrameInterpolate").filter { it.endsWith("_smooth") }.toSet())
        for (id in before.only("SaveVideo").filter { before.inputs(it).getString("filename_prefix").startsWith(FilmGraph.TAIL_FOLDER) }) {
            val end = before.inputs(id).getJSONArray("video").getString(0)
            assertEquals(before.getJSONObject(end).toString(), nodes.getJSONObject(end).toString())
        }
        for (id in before.only("MiniMaxH3AddGuide")) assertEquals(before.getJSONObject(id).toString(), nodes.getJSONObject(id).toString())
    }

    @Test
    fun whatIsNoNewClipStaysAsItIs() {
        val workflow = raw("itv_minimax_h3")
        fun named(prefix: String) = JSONObject(workflow).also { root ->
            root.getJSONObject("nodes").let { nodes -> nodes.inputs(nodes.only("SaveVideo").single()).put("filename_prefix", prefix) }
        }.toString()
        assertTrue(SmoothClips.any(named("ComfyChair_video")))
        assertTrue(SmoothClips.any(named("ComfyChair_scene_x")))
        assertFalse(SmoothClips.any(named("comfychair_previews/x")))
        assertFalse(SmoothClips.any(named("comfychair_scene_ends/x")))
        assertFalse(SmoothClips.any(named("ComfyChair-still-clip")))
        // A finished video that is worked on, at its own rate or a multiple of it
        assertFalse(SmoothClips.any(raw("v2v_seedvr2")))
        val again = JSONObject(raw("v2v_seedvr2")).apply {
            val nodes = getJSONObject("nodes")
            val inputs = nodes.inputs(nodes.only("CreateVideo").single())
            nodes.put("twice", JSONObject().put("class_type", "ComfyMathExpression").put("inputs", JSONObject().put("expression", "a * 2").put("values.a", inputs.get("fps"))))
            inputs.put("fps", JSONArray().put("twice").put(0))
        }.toString()
        assertFalse(SmoothClips.any(again))
        assertFalse(SmoothClips.any("not a workflow"))
    }

    @Test
    fun aTinyPreviewStaysAsItIsButItsWholeClipIsSmoothed() {
        val workflow = raw("r2v_minimax_h3")
        assertFalse(SmoothClips.any(PreviewGraph.preview(workflow, "abc", 0.2)!!))
        val nodes = smoothed(PreviewGraph.full(workflow, "abc", "xyz", 0.2, null)!!)
        assertEquals("[\"27_smooth\",0]", nodes.inputs("27").getJSONArray("images").toString())
    }
}

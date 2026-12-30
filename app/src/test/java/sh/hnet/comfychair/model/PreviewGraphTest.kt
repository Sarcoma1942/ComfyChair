package sh.hnet.comfychair.model

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewGraphTest {
    private val workflow = """{"nodes": {
        "noise": {"class_type": "RandomNoise", "inputs": {"noise_seed": 7}},
        "model": {"class_type": "UNETLoader", "inputs": {}},
        "vae": {"class_type": "VAELoader", "inputs": {}},
        "scene": {"class_type": "MiniMaxH3ReferenceToVideo", "inputs": {"width": 1280, "height": 720, "length": 97}},
        "guide": {"class_type": "BasicGuider", "inputs": {"model": ["model", 0], "conditioning": ["scene", 0]}},
        "steps": {"class_type": "BasicScheduler", "inputs": {"model": ["model", 0], "scheduler": "simple", "steps": 20, "denoise": 1.0}},
        "sample": {"class_type": "SamplerCustomAdvanced", "inputs": {"noise": ["noise", 0], "guider": ["guide", 0], "sigmas": ["steps", 0], "latent_image": ["scene", 2]}},
        "pictures": {"class_type": "VAEDecode", "inputs": {"samples": ["sample", 0], "vae": ["vae", 0]}},
        "sound": {"class_type": "VAEDecodeAudio", "inputs": {"samples": ["sample", 0], "vae": ["vae", 0]}},
        "upscale": {"class_type": "ImageUpscaleWithModel", "inputs": {"image": ["pictures", 0]}},
        "video": {"class_type": "CreateVideo", "inputs": {"images": ["upscale", 0], "audio": ["sound", 0], "fps": 48}},
        "save": {"class_type": "SaveVideo", "inputs": {"video": ["video", 0], "filename_prefix": "ComfyChair_video"}}
    }, "made_with": "cards"}"""

    private fun nodes(job: String?) = JSONObject(job!!).getJSONObject("nodes")
    private fun JSONObject.inputs(id: String) = getJSONObject(id).getJSONObject("inputs")

    @Test
    fun aPreviewIsSmallAndPlainAndKeepsItsLatents() {
        val job = nodes(PreviewGraph.preview(workflow, "abc", 0.2))
        assertFalse(job.has("upscale"))
        assertEquals("comfychair_previews/abc", job.inputs("save").getString("filename_prefix"))
        assertEquals("preview_width", job.inputs("scene").getJSONArray("width").getString(0))
        assertEquals(97, job.inputs("scene").getInt("length"))
        assertEquals("comfychair_previews/abc_v", job.inputs("preview_keep_v").getString("filename_prefix"))
        assertTrue(job.has("preview_keep_a"))
        assertEquals("abc_00001_.mp4", PreviewGraph.previewName("abc"))
    }

    @Test
    fun theWholeClipStartsFromThePreview() {
        val job = nodes(PreviewGraph.full(workflow, "abc", "xyz", 0.2, "h3_3d.safetensors"))
        assertTrue(job.has("upscale"))
        assertEquals("comfychair_previews/abc_v_00001_.latent [output]", job.inputs("full_kept_v").getString("latent"))
        assertEquals("full_start", job.inputs("sample").getJSONArray("latent_image").getString(0))
        assertEquals(4, job.inputs("full_steps").getInt("steps"))
        assertEquals(0.2, job.inputs("full_steps").getDouble("denoise"), 0.0)
        assertEquals("full_kept_a", job.inputs("sound").getJSONArray("samples").getString(0))
        assertEquals(1280, job.inputs("full_larger").getInt("width"))
        assertFalse(job.has("full_read"))
        assertEquals("ComfyChair_video_xyz", job.inputs("save").getString("filename_prefix"))
    }

    @Test
    fun withoutAnUpscalerThePicturesAreMadeBigger() {
        val job = nodes(PreviewGraph.full(workflow, "abc", "xyz", 0.35, null))
        assertEquals("ImageScale", job.getJSONObject("full_larger").getString("class_type"))
        assertEquals(7, job.inputs("full_steps").getInt("steps"))
        assertFalse(job.has("full_upscaler"))
    }

    @Test
    fun theRestOfTheWorkflowStays() {
        assertEquals("cards", JSONObject(PreviewGraph.preview(workflow, "a", 0.2)!!).getString("made_with"))
        assertEquals(7L, PreviewGraph.seedOf(workflow))
        assertEquals(99L, PreviewGraph.seedOf(PreviewGraph.withSeed(workflow, 99)))
        assertEquals("sample", PreviewGraph.samplerOf(PreviewGraph.full(workflow, "a", "b", 0.2, null)!!))
    }

    @Test
    fun otherWorkflowsAreLeftAlone() {
        val other = """{"nodes": {"a": {"class_type": "KSampler", "inputs": {}}}}"""
        assertTrue(PreviewGraph.works(workflow))
        assertFalse(PreviewGraph.works(other))
        assertNull(PreviewGraph.preview(other, "a", 0.2))
    }

    @Test
    fun onlyThe3dUpscalerFits() {
        val old = """{"L": {"input": {"required": {"model_name": [["ltx.safetensors", "minimax_h3_2d.safetensors", "minimax_h3_3d.safetensors"]]}}}}"""
        val new = """{"L": {"input": {"required": {"model_name": ["COMBO", {"options": ["minimax_H3_3D.pth"]}]}}}}"""
        assertEquals("minimax_h3_3d.safetensors", PreviewGraph.upscaler(PreviewGraph.files(old, "L", "model_name")))
        assertEquals("minimax_H3_3D.pth", PreviewGraph.upscaler(PreviewGraph.files(new, "L", "model_name")))
        assertNull(PreviewGraph.upscaler(PreviewGraph.files("{}", "L", "model_name")))
    }
}

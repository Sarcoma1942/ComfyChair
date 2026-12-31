package sh.hnet.comfychair.model

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PictureWallTest {
    private fun nodes(job: String?) = JSONObject(job!!).getJSONObject("nodes")
    private fun JSONObject.input(node: String, name: String) = getJSONObject(node).getJSONObject("inputs").get(name)

    @Test
    fun aWallIsKeptAsItIs() {
        val wall = PictureWall("w", listOf(WallPart("p", "a fox", "blurry")), listOf(WallPicture("a", "p", "job", "a_00001_.png", "comfychair_wall", kept = true, time = 5), WallPicture("b", "p"), WallPicture("c", "p", "j", "c.png", small = true, seed = 9, fullJob = "k")))
        assertEquals(wall, PictureWall.fromJson(JSONObject(wall.toJson().toString())))
        assertEquals(1, wall.making)
    }

    @Test
    fun aWallOfOnePromptIsStillRead() {
        val wall = PictureWall.fromJson(JSONObject("""{"id": "w", "prompt": "a fox", "pictures": [{"id": "a", "job": "j", "file": "a.png", "type": "output"}]}"""))
        assertEquals(listOf(WallPart("w", "a fox")), wall.parts)
        assertEquals("w", wall.pictures.single().part)
    }

    @Test
    fun aNewPromptGoesOnUnderTheOld() {
        val fox = PictureWall("w", listOf(WallPart("p", "a fox")), listOf(WallPicture("a", "p", "j", "a.png"), WallPicture("b", "p", "k")))
        val both = fox.with(WallPart("q", "an owl")).let { it.copy(pictures = it.pictures + WallPicture("c", "q")) }
        assertEquals(listOf("part-p", "a", "part-q", "c"), both.rows().map { it.id })
        assertEquals("an owl", both.prompt)
        // A prompt nothing was made of leaves no line behind
        assertEquals(listOf("part-p", "a", "part-r"), fox.with(WallPart("q", "an owl")).with(WallPart("r", "a hare")).rows().map { it.id })
    }

    @Test
    fun everyPictureHasItsOwnSeedAndFile() {
        val job = nodes(WallGraph.job("""{"nodes": {
            "1": {"class_type": "KSampler", "inputs": {"seed": 0, "steps": 6}},
            "2": {"class_type": "SaveImage", "inputs": {"images": ["1", 0], "filename_prefix": "ComfyChair"}},
            "3": {"class_type": "FaceDetailer", "inputs": {"seed": ["1", 1]}}}}""", "x", 77))
        assertEquals(77, (job.input("1", "seed") as Number).toInt())
        assertEquals("comfychair_wall/x", job.input("2", "filename_prefix"))
        assertEquals("1", job.getJSONObject("3").getJSONObject("inputs").getJSONArray("seed").getString(0))
    }

    @Test
    fun picturesOnlyShownAreSaved() {
        val job = nodes(WallGraph.job("""{"nodes": {
            "1": {"class_type": "RandomNoise", "inputs": {"noise_seed": 1}}, "2": {"class_type": "PreviewImage", "inputs": {"images": ["1", 0]}}}}""", "x", 2))
        assertEquals("SaveImage", job.getJSONObject("2").getString("class_type"))
        assertEquals("comfychair_wall/x", job.input("2", "filename_prefix"))
    }

    private val sdxl = """{"nodes": {
        "1": {"class_type": "CheckpointLoaderSimple", "inputs": {"ckpt_name": "a"}},
        "2": {"class_type": "EmptyLatentImage", "inputs": {"width": "1024", "height": 1280, "batch_size": 1}},
        "3": {"class_type": "KSampler", "inputs": {"seed": 0, "steps": STEPS, "denoise": 1, "model": ["1", 0], "latent_image": ["2", 0]}},
        "4": {"class_type": "LatentUpscaleBy", "inputs": {"samples": ["3", 0], "scale_by": 1.5}},
        "5": {"class_type": "KSampler", "inputs": {"seed": 0, "steps": 5, "denoise": 0.5, "model": ["1", 0], "latent_image": ["4", 0]}},
        "6": {"class_type": "VAEDecode", "inputs": {"samples": ["5", 0], "vae": ["1", 2]}},
        "7": {"class_type": "SaveImage", "inputs": {"images": ["6", 0], "filename_prefix": "ComfyChair"}}}}"""

    @Test
    fun aSmallPictureComesStraightFromTheFirstSampler() {
        val job = nodes(WallGraph.small(sdxl.replace("STEPS", "25"), "x", 5, 0.4))
        assertEquals(setOf("1", "2", "3", "wall_picture", "wall_save"), job.keys().asSequence().toSet())
        val (width, height) = listOf("width", "height").map { (job.input("2", it) as Number).toInt() }
        assertEquals(576 to 720, width to height)
        assertEquals("comfychair_wall/x", job.input("wall_save", "filename_prefix"))
    }

    @Test
    fun aSmallWorkflowIsLeftAsItIs() = assertNull(WallGraph.small(sdxl.replace("1024", "640").replace("1280", "640").replace("STEPS", "4"), "x", 5, 0.4))

    @Test
    fun inFullItGoesOnFromTheSmallOne() {
        val job = nodes(WallGraph.full(sdxl.replace("STEPS", "25"), "x_00001_.png", "x_full", 5))
        assertEquals("comfychair_wall/x_00001_.png [output]", job.input("wall_small", "image"))
        assertEquals("wall_start", job.getJSONObject("3").getJSONObject("inputs").getJSONArray("latent_image").getString(0))
        assertEquals(1280, (job.input("wall_large", "height") as Number).toInt())
        assertEquals(11, (job.input("3", "steps") as Number).toInt())
        assertEquals("comfychair_wall/x_full", job.input("7", "filename_prefix"))
        // A turbo workflow has too few steps to take a part of
        assertEquals(4, (nodes(WallGraph.full(sdxl.replace("STEPS", "4"), "a.png", "y", 5)).input("3", "steps") as Number).toInt())
    }

    @Test
    fun withoutASeedThereIsNoWall() = assertNull(WallGraph.job("""{"nodes": {"1": {"class_type": "SaveImage", "inputs": {"filename_prefix": "a"}}}}""", "x", 1))
}

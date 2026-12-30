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
        val wall = PictureWall("w", listOf(WallPart("p", "a fox", "blurry")), listOf(WallPicture("a", "p", "job", "a_00001_.png", "comfychair_wall", kept = true, time = 5), WallPicture("b", "p")))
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

    @Test
    fun withoutASeedThereIsNoWall() = assertNull(WallGraph.job("""{"nodes": {"1": {"class_type": "SaveImage", "inputs": {"filename_prefix": "a"}}}}""", "x", 1))
}

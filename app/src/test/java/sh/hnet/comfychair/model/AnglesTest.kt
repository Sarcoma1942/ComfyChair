package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnglesTest {
    private val four = AngleChoice(Angle.entries.take(4), 1.5)

    @Test
    fun theClipIsOneThatH3CanMake() {
        assertEquals(226, AngleChoice().frames)
        assertEquals(124, AngleChoice(listOf(Angle.WIDE), 1.0).frames)
        for (n in 1..AngleChoice.MOST) AngleChoice(Angle.entries.take(n), 3.0).let {
            assertEquals(5, it.frames % 17)
            assertTrue(it.frames <= 362 && it.frames >= n * it.each * 24)
        }
        assertEquals(1.5, AngleChoice(Angle.entries.take(10), 3.0).each, 0.0)
    }

    @Test
    fun aClipHasRoomForSoMany() {
        val full = AngleChoice(Angle.entries.take(AngleChoice.MOST))
        assertEquals(full, full.toggled(Angle.entries.last()))
        assertEquals(AngleChoice.MOST - 1, full.toggled(Angle.WIDE).angles.size)
        val all = Angle.entries.chunked(5).joinToString("\n") { AnglePrompt.write("detailed_description:\n[Shot 1] A cat.", AngleChoice(it)) }
        assertFalse(all, all.contains("%"))
    }

    @Test
    fun throughTheirEyesNobodyIsSeen() {
        val told = AnglePrompt.write("detailed_description:\n[Shot 1] A cat.", AngleChoice(listOf(Angle.WIDE, Angle.EYES)))
        assertTrue(told, told.contains("as in [Shot 1]: the same place and light."))
    }

    @Test
    fun eachAngleIsAShotWithItsTime() {
        val laid = PromptSections.forModel(AnglePrompt.still("People: <Subject 1> is the woman shown in <Picture 1>.\nScene: The setting is a wet street.\nActions: <Subject 1> looks up.\nCamera: The camera pushes in.\nLighting: Neon light."))
        val told = AnglePrompt.write(laid, four)
        assertFalse(told.contains("pushes in"))
        assertTrue(told, told.contains("[Shot 1] This is a wide shot from the front, showing <Subject 1> from head to toe"))
        assertTrue(told.contains("\n[Shot 2] At 00:01.500, the shot cuts to a close-up"))
        assertTrue(told.contains("\n[Shot 4] At 00:04.500, the shot cuts to"))
        assertTrue(told.contains("(appears in [Shot 1], [Shot 2], [Shot 3], [Shot 4])"))
        assertTrue(told.contains("Neon light."))
        assertTrue(told.indexOf("overall_soundscape:") > told.indexOf("[Shot 4] At"))
        assertEquals(1, Regex("overall_soundscape:").findAll(told).count())
    }

    @Test
    fun shotsOfItsOwnMakeRoom() {
        val told = AnglePrompt.write("detailed_description:\n[Shot 1] A cat sits.\n[Shot 2] At 00:02.000, the shot cuts to a dog.\n\noverall_soundscape:\nWind", four)
        assertFalse(told.contains("dog"))
        assertTrue(told.contains("A cat sits.\n[Shot 2] At 00:01.500"))
        assertTrue(told.endsWith("everything in sharp focus.\n\noverall_soundscape:\nWind"))
        assertTrue(told.contains("the main subject"))
    }

    @Test
    fun takesOfASceneBelongTogether() {
        val first = AngleSet("a", "Anna", four, 1)
        val second = AngleSet("b", "Anna", four, 2, scene = first.scene)
        assertEquals("a", AngleSet.fromJson(second.toJson()).scene)
        fun old(id: String) = AngleSet.fromJson(AngleSet(id, "Anna", four, 1).toJson().apply { remove("scene") }).scene
        assertEquals(old("x"), old("y"))
        assertFalse(old("x") == first.scene)
    }

    private val workflow = """{"nodes": {
        "noise": {"class_type": "RandomNoise", "inputs": {"noise_seed": 7}},
        "vae": {"class_type": "VAELoader", "inputs": {}},
        "scene": {"class_type": "MiniMaxH3ReferenceToVideo", "inputs": {"width": 1280, "height": 720, "length": 97, "prompt": "detailed_description:\n[Shot 1] A cat."}},
        "sample": {"class_type": "SamplerCustomAdvanced", "inputs": {"noise": ["noise", 0], "latent_image": ["scene", 1]}},
        "pictures": {"class_type": "VAEDecode", "inputs": {"samples": ["sample", 0], "vae": ["vae", 0]}},
        "sound": {"class_type": "VAEDecodeAudio", "inputs": {"samples": ["sample", 0], "vae": ["vae", 0]}},
        "upscale": {"class_type": "ImageUpscaleWithModel", "inputs": {"image": ["pictures", 0]}},
        "between": {"class_type": "FrameInterpolate", "inputs": {"images": ["upscale", 0], "multiplier": 2}},
        "video": {"class_type": "CreateVideo", "inputs": {"images": ["between", 0], "audio": ["sound", 0], "fps": 48}},
        "save": {"class_type": "SaveVideo", "inputs": {"video": ["video", 0], "filename_prefix": "ComfyChair_video"}}
    }}"""
    private fun nodes(job: String?) = JSONObject(job!!).getJSONObject("nodes")
    private fun JSONObject.inputs(id: String) = getJSONObject(id).getJSONObject("inputs")
    private fun JSONArray.from() = getString(0)

    @Test
    fun theClipIsPlainAndKeepsItsLatents() {
        val job = nodes(AngleGraph.clip(workflow, AngleSet("abc", "", four, 99)))
        assertFalse(job.has("upscale") || job.has("between") || job.has("sound"))
        val heard = four.copy(sound = true)
        assertEquals(heard, AngleChoice.fromJson(heard.toJson()))
        nodes(AngleGraph.clip(workflow, AngleSet("abc", "", heard, 99))).let {
            assertEquals("sound", it.inputs("angle_video").getJSONArray("audio").from())
            assertTrue(it.has("sound"))
        }
        assertEquals(99L, job.inputs("noise").getLong("noise_seed"))
        assertEquals(four.frames, job.inputs("scene").getInt("length"))
        assertTrue(job.inputs("scene").getString("prompt").contains("[Shot 4]"))
        assertEquals("comfychair_angles/abc", job.inputs("save").getString("filename_prefix"))
        assertEquals("comfychair_angles/abc_v", job.inputs("angle_keep").getString("filename_prefix"))
        assertNull(AngleGraph.clip("""{"nodes": {"a": {"class_type": "KSampler", "inputs": {}}}}""", AngleSet("abc", "", four, 1)))
    }

    @Test
    fun thePicturesAreEnlargedButNotFilledInBetween() {
        val set = AngleSet("abc", "", four, 99, pictures = listOf(AnglePicture("a", Angle.WIDE, 12), AnglePicture("b", Angle.CLOSE, 50), AnglePicture("c", Angle.LOW, 80)))
        val job = nodes(AngleGraph.pictures(workflow, set))
        assertEquals("upscale", job.inputs("angle_save").getJSONArray("images").from())
        assertEquals("angle_to_2", job.inputs("upscale").getJSONArray("image").from())
        assertEquals("angle_to_1", job.inputs("angle_to_2").getJSONArray("image1").from())
        assertEquals("angle_0", job.inputs("angle_to_1").getJSONArray("image1").from())
        assertEquals(50, job.inputs("angle_1").getInt("batch_index"))
        assertEquals("pictures", job.inputs("angle_1").getJSONArray("image").from())
        assertEquals("angle_kept", job.inputs("pictures").getJSONArray("samples").from())
        assertFalse(job.has("save"))
        // Told by the pictures later
        assertTrue(job.inputs("scene").getString("prompt").contains("[Shot 2]"))
        val one = nodes(AngleGraph.pictures(workflow, set.copy(pictures = set.pictures.take(1))))
        assertEquals("angle_0", one.inputs("upscale").getJSONArray("image").from())
    }

    /** Frames of shots as long as [lengths], each looking different, the frame [sharp] into each the sharpest. */
    private fun clip(vararg lengths: Int, sharp: Int = 9): List<FrameLook> = lengths.flatMapIndexed { shot, length ->
        List(length) { i -> FrameLook(if (i == sharp) 50.0 else 10.0, FloatArray(576) { c -> (if ((c + shot * 5) % 7 < 3) 200f else 40f) + i % 10 * 0.1f }) }
    }

    @Test
    fun cutsAreFoundWhereTheyAre() {
        assertEquals(listOf(30, 75, 110), AngleFinder.cuts(clip(30, 45, 35, 40)))
        val found = AngleFinder.find(clip(30, 45, 35, 40), four)
        assertEquals(four.angles, found.map { it.first })
        assertEquals(listOf(9, 39, 84, 119), found.map { it.second })
    }

    @Test
    fun aClipThatStaysPutIsOneAngle() {
        assertEquals(listOf(Angle.WIDE), AngleFinder.find(clip(158), four).map { it.first })
        // The second and third angle are missing: nothing was cut between
        assertEquals(listOf(Angle.WIDE, Angle.LOW), AngleFinder.find(clip(108, 50), four).map { it.first })
    }

    @Test
    fun aCameraThatMovesThereCountsToo() {
        val frames = List(158) { i -> FrameLook(10.0 + i % 5, FloatArray(576) { c -> if (c < i * 3.6) 200f else 40f }) }
        assertTrue(AngleFinder.cuts(frames).isEmpty())
        assertEquals(four.angles, AngleFinder.find(frames, four).map { it.first })
    }

    @Test
    fun aSharpPictureCountsMore() {
        val sharp = IntArray(100 * 100) { if (it % 100 / 5 % 2 == 0) 200 else 40 }
        val soft = IntArray(100 * 100) { i -> val x = i % 100; (maxOf(0, x - 3)..minOf(99, x + 3)).map { sharp[it] }.average().toInt() }
        assertTrue(FrameLook.of(sharp, 100, 100).sharpness > 2 * FrameLook.of(soft, 100, 100).sharpness)
    }

    @Test
    fun aSetIsReadBackAsItWas() {
        val set = AngleSet("abc", "Rain", four, 99, "job", clip = true, looked = true, pictures = listOf(AnglePicture("a", Angle.LOW, 12, "f.png", "x", kept = true, time = 5)), found = 1)
        assertEquals(set, AngleSet.fromJson(JSONObject(set.toJson().toString())))
    }
}

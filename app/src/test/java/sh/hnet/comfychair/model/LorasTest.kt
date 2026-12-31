package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LorasTest {
    private fun lora(name: String, strength: Float = 1f) = LoraSelection(name, strength)

    @Test
    fun `names say what a LoRA is made for`() {
        mapOf(
            "h3/film-grain.safetensors" to LoraFor.H3, "MiniMax_H3_walk.safetensors" to LoraFor.H3, "slowmo-h3-v2.safetensors" to LoraFor.H3,
            "minimax\\zoom.safetensors" to LoraFor.H3, "SDXL/ink.safetensors" to LoraFor.PICTURES, "DetailXL_v2.safetensors" to LoraFor.PICTURES,
            "pony/style.safetensors" to LoraFor.PICTURES, "Illustrious_lines.safetensors" to LoraFor.PICTURES, "wan2.2_lightning.safetensors" to LoraFor.OTHER,
            "flux-realism.safetensors" to LoraFor.OTHER, "sd15_eyes.safetensors" to LoraFor.OTHER, "sd1.5 eyes.safetensors" to LoraFor.OTHER,
            "swan lake.safetensors" to LoraFor.UNCLEAR, "wanda.safetensors" to LoraFor.UNCLEAR, "myface.safetensors" to LoraFor.UNCLEAR, "ch3ese.safetensors" to LoraFor.UNCLEAR
        ).forEach { (name, wanted) -> assertEquals(name, wanted, Loras.guess(name)) }
    }

    @Test
    fun `files say it when the name doesn't`() {
        assertEquals(LoraFor.PICTURES, Loras.guess(mapOf("ss_base_model_version" to "sdxl_base_v1-0")))
        assertEquals(LoraFor.PICTURES, Loras.guess(mapOf("modelspec.architecture" to "stable-diffusion-xl-v1-base/lora")))
        assertEquals(LoraFor.OTHER, Loras.guess(mapOf("modelspec.architecture" to "stable-diffusion-v1/lora", "ss_sd_model_name" to "pony.safetensors")))
        assertEquals(LoraFor.OTHER, Loras.guess(mapOf("modelspec.architecture" to "flux-1-dev/lora")))
        assertEquals(LoraFor.UNCLEAR, Loras.guess(mapOf("title" to "sdxl")))
    }

    @Test
    fun `the board has the last word`() {
        val chain = listOf(lora("a/one.safetensors", 0.5f), lora("two.safetensors"))
        assertEquals(listOf(lora("two.safetensors"), lora("b/one.safetensors", 0.8f)), Loras.merge(chain, listOf(lora("b/one.safetensors", 0.8f))))
        assertEquals(chain, Loras.merge(chain, emptyList()))
    }

    @Test
    fun `found on the server also in another folder`() {
        val there = listOf("h3/one.safetensors", "two.safetensors")
        assertEquals(lora("h3/one.safetensors", 0.4f), Loras.find(lora("old\\One.safetensors", 0.4f), there))
        assertNull(Loras.find(lora("three.safetensors"), there))
        assertEquals(lora("three.safetensors"), Loras.find(lora("three.safetensors"), emptyList()))
    }

    @Test
    fun `no more than fit`() {
        val full = (1..LoraSelection.MAX_CHAIN_LENGTH).fold(emptyList<LoraSelection>()) { all, i -> Loras.put(all, lora("$i.safetensors")) }
        assertEquals(full, Loras.put(full, lora("more.safetensors")))
        assertEquals(0.3f, Loras.put(full, lora("2.safetensors", 0.3f))[1].strength)
        assertEquals(LoraSelection.MAX_CHAIN_LENGTH, Loras.put(full, lora("2.safetensors", 0.3f)).size)
        assertFalse(Loras.has(Loras.remove(full, "x/2.safetensors"), "2.safetensors"))
    }

    @Test
    fun `sorted by use, then by name`() {
        val names = listOf("sdxl_b.safetensors", "zebra.safetensors", "Apple.safetensors", "h3_z.safetensors", "H3_a.safetensors")
        assertEquals(listOf("H3_a.safetensors", "h3_z.safetensors", "Apple.safetensors", "zebra.safetensors", "sdxl_b.safetensors"), Loras.sorted(names, LoraFor.H3, Loras::guess))
    }

    @Test
    fun `a board without LoRAs is saved as before`() {
        val board = Board(listOf(Card("1", "Scene", "Kitchen", "A kitchen.")))
        assertFalse(board.toJson().has("loras"))
        val with = board.copy(loras = listOf(lora("h3/one.safetensors", 0.7f)))
        assertEquals(with, Board.fromJson(with.toJson().toString()))
        assertEquals(board, Board.fromJson(board.toJson().toString()))
        assertNotEquals(Scene("a", board).look, Scene("a", with).look)
        assertEquals(with.loras, Scene("a", with).next("b").board.loras)
        assertTrue(Scene("a", Board(loras = with.loras)).isEmpty)
    }

    @Test
    fun `the words go where the look is said, once`() {
        val words = listOf("grainfilm, 8mm", " ")
        val sections = "People: She.\nScene: A park.\nActions: She walks."
        val said = Loras.withWords(sections, words)
        assertTrue(said, "Style: grainfilm, 8mm." in said)
        assertEquals(said, Loras.withWords(said, words))
        assertEquals("", Loras.withWords("", words))
        val laid = PromptSections.forModel(sections)
        val both = Loras.withWords(laid, words)
        assertTrue(both, "detailed_description:\ngrainfilm, 8mm.\n[Shot 1]" in both)
        val styled = Loras.withWords(PromptSections.forModel("$sections\nStyle: Anime."), words)
        assertTrue(styled, "detailed_description:\ngrainfilm, 8mm. Anime." in styled)
        assertTrue("grainfilm" in PromptSections.fromModel(both).orEmpty())
    }

    @Test
    fun `compared with the board as it is`() {
        val board = Board(loras = listOf(lora("a.safetensors"), lora("b.safetensors")))
        val mixes = Loras.compare(board, listOf(lora("b.safetensors", 0.5f), lora("c_d.safetensors")), "Without") { "$it" }
        assertEquals(listOf("Without", "b", "c d"), mixes.map { it.names.single() })
        assertEquals(listOf(listOf("a"), listOf("a", "b"), listOf("a", "c_d")), mixes.map { m -> m.board.loras.map { it.name.removeSuffix(".safetensors") } })
        assertEquals(0.5f, mixes[1].board.loras[1].strength)
    }

    @Test
    fun `one LoRA beside itself at other strengths`() {
        val board = Board(loras = listOf(lora("a.safetensors"), lora("b.safetensors", 0.9f)))
        val tried = listOf(lora("b.safetensors", 0.4f), lora("b.safetensors", 1.2f))
        val mixes = Loras.compare(board, tried, "Without") { "$it" }
        assertEquals(listOf("Without", "0.4", "1.2"), mixes.map { it.names.single() })
        assertEquals(listOf(listOf(1f), listOf(1f, 0.4f), listOf(1f, 1.2f)), mixes.map { m -> m.board.loras.map { it.strength } })
        assertEquals(listOf(null) + tried, mixes.map { it.lora })
        assertEquals("b.safetensors", Loras.single(tried))
        assertEquals(null, Loras.single(tried + lora("a.safetensors")))
        // One alone goes by its name
        assertEquals("b", Loras.compare(board, tried.take(1), "Without") { "$it" }[1].names.single())
        val set = PreviewSet("1", "b", mixes.map { it.names.single() }, compared = true, loras = mixes.map { it.lora })
        assertEquals(set, PreviewSet.fromJson(set.toJson()))
        assertEquals(3, set.round(6))
        assertEquals(6, set.copy(compared = false).round(6))
    }

    @Test
    fun `pictures compared with what's always on`() {
        val chain = listOf(lora("fast.safetensors", 0.8f), lora("ink.safetensors", 0.5f))
        val tried = listOf(lora("SDXL/ink.safetensors", 0.4f), lora("SDXL/ink.safetensors", 1f))
        val tries = Loras.tries(chain, tried, "Without") { "$it" }
        assertEquals(listOf(listOf("fast" to 0.8f), listOf("fast" to 0.8f, "ink" to 0.4f), listOf("fast" to 0.8f, "ink" to 1f)), tries.map { t -> t.chain.map { Loras.label(it.name) to it.strength } })
        val test = PictureTest("t", "ink", "A cat", tries.map { it.name }, tries.map { it.lora }, Loras.always(chain, tried))
        assertEquals(chain.take(1), test.always)
        var id = 0
        val round = test.round(7) { "${++id}" }
        assertEquals(listOf(0, 1, 2), round.map { it.source })
        assertEquals(setOf(7L), round.map { it.seed }.toSet())
        assertEquals("0.4", test.nameOf(round[1]))
        val whole = test.copy(pictures = round + round[0].copy(id = "x", promptId = "j", file = "a.png", folder = "f", kept = true, time = 5) + round[1].copy(id = "y", error = "Oh"))
        assertEquals(whole, PictureTest.fromJson(whole.toJson()))
    }

    @Test
    fun `several LoRAs at several strengths`() {
        val tried = Loras.atEach(listOf("a/ink_wash.safetensors", "b.safetensors"), listOf(0.4f, 1f))
        val tries = Loras.tries(emptyList(), tried, "Without") { "$it" }
        val names = tries.map { it.name }
        assertEquals(listOf("Without", "ink wash 0.4", "ink wash 1.0", "b 0.4", "b 1.0"), names)
        val loras = tries.map { it.lora }
        assertEquals(listOf(null, "ink wash", null, "b", null, "Without", "ink wash"), Loras.headings(names, loras, listOf(0, 1, 2, 3, 4, 0, 1)))
        assertEquals(listOf("Without", "0.4"), listOf(0, 1).map { Loras.underHeading(names[it], loras[it]) })
        // One LoRA, or each at one strength, needs none
        assertEquals(emptyList<String?>(), Loras.headings(names.take(3), loras.take(3), listOf(0, 1, 2)))
        assertEquals(emptyList<String?>(), Loras.headings(listOf("Without", "a", "b"), listOf(null, tried[0], tried[2]), listOf(0, 1, 2)))
    }

    @Test
    fun `tags in a prompt`() {
        assertEquals(listOf("rain", "neon lights", "\u96E8"), Loras.tags(" rain, #neon lights;; Rain\n\u96E8,"))
        assertEquals(listOf("Rain", "cat", "dog"), Loras.tagsInUse(listOf("Rain, dog", "", "cat, rain")))
        fun has(tag: String, prompt: String) = Loras.finder(tag).containsMatchIn(prompt)
        assertTrue(has("rain", "Heavy Rain, at night"))
        assertTrue(has("cat", "two cats."))
        assertTrue(has("neon lights", "neon_lights all over"))
        assertTrue(has("c++ (old)", "in C++ (old) style"))
        assertTrue(has("\u96E8", "\u5927\u96E8\u4E2D"))
        assertFalse(has("rain", "a train in the brainy trainer"))
        assertFalse(has("cat", "a category"))
        assertFalse(has("neon lights", "neon blue lights"))
    }

    @Test
    fun `by the model they're for`() {
        val names = listOf("a.safetensors", "Faces/b.safetensors", "flux\\c.safetensors", "h3/d.safetensors", "SDXL/e.safetensors", "SDXL/f_pony.safetensors", "video/wan2.2_g.safetensors", "h.safetensors")
        val shelves = Loras.byModel(names) { if (it.startsWith("h.")) LoraFor.OTHER else Loras.guess(it) }
        assertEquals(listOf("MiniMax H3", "SDXL", "Pony", "Flux", "Wan", "Faces", "", ""), shelves.map { it.model })
        assertEquals(listOf(LoraFor.OTHER, LoraFor.UNCLEAR), shelves.takeLast(2).map { it.made })
        assertEquals(names.size, shelves.sumOf { it.names.size })
        // The user has the last word
        assertEquals("MiniMax H3", Loras.modelOf("SDXL/e.safetensors", LoraFor.H3))
    }

    @Test
    fun `folders as they are on the PC`() {
        val names = listOf("top.safetensors", "SDXL\\styles\\ink.safetensors", "SDXL/b.safetensors", "SDXL/A.safetensors", "h3/ink.safetensors", "SDXL2/c.safetensors")
        val top = Loras.folder(names, "")
        assertEquals(listOf("h3", "SDXL", "SDXL2"), top.folders.map { it.path })
        assertEquals(listOf(1, 3, 1), top.folders.map { it.names.size })
        assertEquals(listOf("top.safetensors"), top.files)
        val inside = Loras.folder(names, "SDXL")
        assertEquals(listOf("SDXL/styles"), inside.folders.map { it.path })
        assertEquals(listOf("A", "b"), inside.files.map(Loras::label))
        assertEquals(1, Loras.folder(names, "SDXL/styles").files.size)
        val tries = Loras.tries(emptyList(), listOf(lora(names[1]), lora(names[4])), "Without") { "$it" }
        assertEquals(listOf("Without", "SDXL/styles/ink", "h3/ink"), tries.map { it.name })
    }

    @Test
    fun `those compared have one seed a round`() {
        var seed = 0L
        val set = PreviewSet("1", "t", listOf("a", "b", "c"), compared = true)
        assertEquals(listOf(0 to 1L, 1 to 1L, 2 to 1L), set.nextSeeded(6) { ++seed })
        assertEquals(set, PreviewSet.fromJson(set.toJson()))
        assertEquals(listOf(2L, 3L), set.copy(compared = false).nextSeeded(2) { ++seed }.map { it.second })
    }

    private fun scene(take: String, vararg loras: String): FilmGraph.Part {
        val nodes = JSONObject()
        fun node(id: String, type: String, vararg inputs: Pair<String, Any>) = nodes.put(id, JSONObject().put("class_type", type).put("inputs", JSONObject().apply { inputs.forEach { (k, v) -> put(k, v) } }))
        fun link(id: String, out: Int = 0) = JSONArray().put(id).put(out)
        node("10", "UNETLoader", "unet_name" to "h3")
        var model = "10"
        loras.forEachIndexed { i, name -> node("${100 + i}", "LoraLoaderModelOnly", "lora_name" to name, "model" to link(model)); model = "${100 + i}" }
        node("20", "MiniMaxH3ReferenceToVideo", "vae" to link("11"), "audio_vae" to link("12"), "prompt" to take)
        node("11", "VAELoader", "vae_name" to "v"); node("12", "VAELoader", "vae_name" to "a")
        node("21", "BasicGuider", "model" to link(model), "conditioning" to link("20"))
        node("30", "VAEDecode", "samples" to link("21"), "vae" to link("11")); node("31", "VAEDecodeAudio", "samples" to link("21"), "vae" to link("12"))
        node("32", "CreateVideo", "images" to link("30"), "audio" to link("31")); node("33", "SaveVideo", "video" to link("32"))
        return FilmGraph.Part(take, JSONObject().put("nodes", nodes).toString(), 73)
    }

    @Test
    fun `each scene of a film keeps its own LoRAs`() {
        val all = JSONObject(FilmGraph.build(listOf(scene("a", "x"), scene("b"), scene("c", "x"), scene("d", "y")))!!).getJSONObject("nodes")
        val ids = all.keys().asSequence().toList()
        fun type(id: String) = all.getJSONObject(id).getString("class_type")
        fun input(id: String, key: String) = all.getJSONObject(id).getJSONObject("inputs").getJSONArray(key).getString(0)
        assertEquals(1, ids.count { type(it) == "UNETLoader" })
        // Shared by those with the same
        assertEquals(2, ids.count { type(it) == "LoraLoaderModelOnly" })
        fun model(s: Int) = ids.first { type(it) == "BasicGuider" && it.startsWith("s${s}_") }.let { input(it, "model") }.let { m -> all.getJSONObject(m).getJSONObject("inputs").optString("lora_name") }
        assertEquals(listOf("x", "", "x", "y"), (1..4).map(::model))
    }

    @Test
    fun `the whole film or one scene`() {
        val one = listOf(lora("one.safetensors"))
        val film = Storyboard("f", "Film", scenes = listOf(Scene("a"), Scene("b", Board(loras = one)), Scene("c")))
        assertEquals(listOf("c"), film.sameLoras("a", emptyList()))
        assertEquals(listOf(0, 1, 1), film.withLoras(listOf("c"), one).scenes.map { it.board.loras.size })
    }

    @Test
    fun `a story keeps its LoRAs`() {
        val story = Story("s", loras = listOf(lora("one.safetensors", 0.6f)))
        assertEquals(story.loras, Story.fromJson(JSONObject(story.toJson().toString()))!!.loras)
        assertFalse(Story("s").toJson().has("loras"))
    }
}

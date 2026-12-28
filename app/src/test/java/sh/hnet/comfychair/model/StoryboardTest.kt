package sh.hnet.comfychair.model

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryboardTest {
    private fun ready(name: String) = Card.READY_MADE.first { it.name == name }.copy(id = name)
    private val anna = Card("Anna", "People", "Anna", kind = CardKind.PERSON, personId = "p", sex = Sex.FEMALE)
    private val opening = Scene("1", Board(listOf(anna, ready("Cosy kitchen"), ready("Turns and smiles"), ready("Cinematic"), ready("Says hello"))))

    private fun Storyboard.made(vararg indices: Int): Storyboard = indices.fold(this) { film, i ->
        val scene = film.scenes[i]
        film.with(scene.id) { it.copy(take = SceneTake("t${scene.id}", scene.look, film.scenes.getOrNull(i - 1)?.take?.id?.takeIf { film.carriesOn(i) })) }
    }

    private fun film() = Storyboard("f", "Film", listOf(opening, opening.next("2"), opening.next("3")))

    @Test
    fun theNextSceneKeepsEverythingButWhatHappens() {
        val image = { id: String -> JSONObject().put("id", id).put("kind", "IMAGE") }
        val scene = opening.copy(
            references = JSONArray().put(image("a")).put(image("b")).put(JSONObject().put("id", "c").put("kind", "VIDEO")),
            board = opening.board.copy(pictureRoles = mapOf("a" to PictureRole.START, "b" to PictureRole.STYLE), own = OwnPrompt("mine"))
        ).next("2")
        assertEquals(listOf("Anna", "Cosy kitchen", "Cinematic"), scene.board.cards.map { it.name })
        assertEquals(1, scene.references.length())
        assertEquals("b", scene.references.getJSONObject(0).getString("id"))
        assertNull(scene.board.own)
    }

    @Test
    fun aSceneCarriesOnUntilThePlaceChanges() {
        val film = film()
        assertFalse(film.carriesOn(0))
        assertTrue(film.carriesOn(1))
        val moved = film.with("2") { it.copy(board = Board(listOf(anna, ready("Beach at sunset")))) }
        assertFalse(moved.carriesOn(1))
        assertFalse(moved.carriesOn(2))
        assertTrue(moved.with("2") { it.copy(link = SceneLink.CARRY_ON) }.carriesOn(1))
        assertFalse(film.with("2") { it.copy(link = SceneLink.NEW_SHOT) }.carriesOn(1))
        assertTrue(film.with("2") { it.copy(board = Board(listOf(anna))) }.carriesOn(1))
    }

    @Test
    fun onlyWhatChangedIsMadeAgainWithWhatCarriesOnFromIt() {
        val film = film()
        assertEquals(listOf(0, 1, 2), film.toMake())
        val made = film.made(0, 1, 2)
        assertTrue(made.complete)
        val changed = made.with("2") { it.copy(seconds = 8) }
        assertEquals(listOf(1, 2), changed.toMake())
        assertEquals(listOf(2), made.with("3") { it.copy(seconds = 8) }.toMake())
        // A new shot doesn't care what's before it
        assertEquals(listOf(1), film.with("3") { it.copy(link = SceneLink.NEW_SHOT) }.made(0, 1, 2).with("2") { it.copy(seconds = 8) }.toMake())
        // Taken from the start, the next one can start the film; the one after a gap is joined on again
        assertTrue(made.copy(scenes = made.scenes.drop(1)).complete)
        assertEquals(listOf(1), made.copy(scenes = made.scenes - made.scenes[1]).toMake())
        // Keeping a version of the prompt for later changes nothing
        assertTrue(made.with("2") { it.copy(board = it.board.copy(own = OwnPrompt("later", on = false))) }.complete)
        assertFalse(made.with("2") { it.copy(board = it.board.copy(own = OwnPrompt("now"))) }.complete)
    }

    @Test
    fun scenesThatCarryOnAreMadeInOneGo() {
        val film = film().with("3") { it.copy(link = SceneLink.NEW_SHOT) }
        assertEquals(listOf(listOf(0, 1), listOf(2)), film.groups(listOf(0, 1, 2)))
        assertEquals(listOf(listOf(0), listOf(2)), film().groups(listOf(0, 2)))
    }

    @Test
    fun aStoryboardIsReadBackAsItWas() {
        val film = film().made(0, 1).with("3") { it.copy(making = SceneTake("x", "y", "z"), promptId = "job", link = SceneLink.NEW_SHOT, seconds = 10) }.copy(joined = listOf("a"))
        val read = Storyboard.fromJson(JSONObject(film.toJson().toString()))!!
        assertEquals(film.toMake(), read.toMake())
        assertEquals(film.scenes.map { it.look }, read.scenes.map { it.look })
        assertEquals(film.scenes[2].making, read.scenes[2].making)
        assertEquals(listOf("a"), read.joined)
        // Not sent yet when the app ended
        assertNull(Scene.fromJson(film.scenes[2].copy(promptId = null).toJson())!!.making)
        assertEquals(listOf("3", "1", "2"), film.move("3", 0).scenes.map { it.id })
    }

    @Test
    fun anotherTakeIsChosenAndWhatCarriesOnFollows() {
        val film = film().made(0, 1, 2)
        val more = SceneTake("b", film.scenes[0].look, at = 5)
        val tried = film.with("1") { it.copy(tries = listOf(SceneTry(more, "job"))) }
        assertTrue(tried.trying)
        val got = tried.with("1") { it.received(more, chosen = false) }
        assertFalse(got.trying)
        assertEquals("t1", got.scenes[0].take?.id)
        assertEquals(listOf("t1", "b"), got.choices(0).map { it.id })
        assertTrue(got.complete)
        // What went on from the other take is made again
        val chosen = got.choose("1", "b")
        assertEquals("b", chosen.scenes[0].take?.id)
        assertEquals(listOf(1, 2), chosen.toMake())
        assertFalse(chosen.canTry(2))
        assertTrue(chosen.canTry(1))
        // Going back finds the clips that went on from the first
        val second = SceneTake("c", chosen.scenes[1].look, "b", at = 9)
        val remade = chosen.with("2") { it.received(second, chosen = true) }
        assertEquals(listOf("c"), remade.choices(1).map { it.id })
        assertTrue(remade.choose("1", "t1").complete)
        assertEquals("c", remade.choose("1", "t1").choose("1", "b").scenes[1].take?.id)
        val read = Storyboard.fromJson(JSONObject(remade.with("1") { it.copy(tries = listOf(SceneTry(more, "job"), SceneTry(second))) }.toJson().toString()))!!
        assertEquals(remade.scenes.map { it.takes }, read.scenes.map { it.takes })
        assertEquals(listOf(SceneTry(more, "job")), read.scenes[0].tries)
    }

    @Test
    fun aTakeFillsASceneWithoutAFittingClipAndLetsOldOnesGo() {
        val film = film().made(0)
        val changed = film.with("1") { it.copy(seconds = 8) }
        val new = SceneTake("n", changed.scenes[0].look)
        val scene = changed.scenes[0].received(new, chosen = false)
        assertEquals("n", scene.take?.id)
        assertEquals(listOf("n"), scene.takes.map { it.id })
    }

    @Test
    fun lengthsAreOnesH3Makes() {
        for (seconds in Scene.SECONDS) for (carries in listOf(false, true)) {
            val frames = FilmGraph.frames(seconds, carries)
            assertEquals(5, frames % 17)
            assertTrue(frames <= 362)
            assertEquals(seconds.toDouble(), (frames - if (carries) 22 else 0) / 24.0, 0.7)
        }
        assertEquals(124, FilmGraph.frames(5, false))
        assertNotEquals(FilmGraph.frames(5, false), FilmGraph.frames(5, true))
    }

    private fun workflow(prompt: String, frames: Int): String {
        val text = File("src/main/res/raw/r2v_minimax_h3.json").takeIf { it.exists() } ?: File("app/src/main/res/raw/r2v_minimax_h3.json")
        val root = JSONObject(text.readText())
        root.getJSONObject("nodes").getJSONObject("7").getJSONObject("inputs").put("prompt", prompt).put("length", frames)
        return root.toString()
    }

    /** The type of the node an input leads to. */
    private fun JSONObject.from(node: String, input: String): String = getJSONObject(node).getJSONObject("inputs").getJSONArray(input).getString(0)
    private fun JSONObject.type(node: String): String = getJSONObject(node).getString("class_type")
    private fun JSONObject.all(type: String) = keys().asSequence().filter { type(it) == type }.toList().sorted()

    @Test
    fun oneJobMakesTheScenesOneFromTheOther() {
        val nodes = JSONObject(FilmGraph.build(listOf(
            FilmGraph.Part("aa", workflow("one", 124), 124),
            FilmGraph.Part("bb", workflow("two", 141), 141, carriesOn = true, images = 2, showStart = true),
            FilmGraph.Part("cc", workflow("three", 141), 141, carriesOn = true)
        ))!!).getJSONObject("nodes")
        // Every link leads somewhere
        nodes.keys().forEach { id ->
            val inputs = nodes.getJSONObject(id).getJSONObject("inputs")
            inputs.keys().forEach { key -> (inputs.get(key) as? JSONArray)?.let { assertTrue("$id.$key", nodes.has(it.getString(0))) } }
        }
        assertEquals(1, nodes.all("UNETLoader").size)
        assertEquals(1, nodes.all("CLIPLoader").size)
        assertEquals(2, nodes.all("VAELoader").size)
        assertEquals(3, nodes.all("MiniMaxH3ReferenceToVideo").size)
        assertEquals(listOf("s2_scene_guide", "s3_scene_guide"), nodes.all("MiniMaxH3AddGuide"))
        // The second is guided by the end of the first, which is told what it starts with
        assertEquals("s1_scene_end_images", nodes.from("s2_scene_guide", "image"))
        assertEquals("s1_scene_end_sound", nodes.from("s2_scene_guide", "audio"))
        assertEquals("s2_scene_end_images", nodes.from("s3_scene_guide", "image"))
        assertEquals("s2_scene_guide", nodes.from("s2_21", "conditioning"))
        assertEquals("s2_scene_start", nodes.from("s2_7", "ref_images.ref_image_2"))
        assertFalse(nodes.getJSONObject("s3_7").getJSONObject("inputs").has("ref_images.ref_image_0"))
        assertEquals(102, nodes.getJSONObject("s1_scene_end_images").getJSONObject("inputs").getInt("batch_index"))
        // Its film is without what the first has already; its end is of all of it
        assertEquals("s2_scene_images", nodes.from("s2_43", "on_false"))
        assertEquals("s2_scene_images", nodes.from("s2_41", "image"))
        assertEquals("s2_scene_sound", nodes.from("s2_27", "audio"))
        assertEquals("s2_25", nodes.from("s2_scene_images", "image"))
        assertEquals("s2_25", nodes.from("s2_scene_end_images", "image"))
        assertEquals("s1_25", nodes.from("s1_43", "on_false"))
        val saved = nodes.all("SaveVideo").map { nodes.getJSONObject(it).getJSONObject("inputs").getString("filename_prefix") }.toSet()
        assertEquals(6, saved.size)
        assertTrue("ComfyChair_scene_bb" in saved && "comfychair_scene_ends/bb" in saved)
    }

    @Test
    fun aSceneCanCarryOnFromOneMadeEarlier() {
        val nodes = JSONObject(FilmGraph.build(listOf(FilmGraph.Part("bb", workflow("two", 141), 141, carriesOn = true, clip = "end.mp4")))!!).getJSONObject("nodes")
        assertEquals("s1_scene_before_parts", nodes.from("s1_scene_guide", "image"))
        assertEquals("end.mp4", nodes.getJSONObject("s1_scene_before").getJSONObject("inputs").getString("file"))
        assertNull(FilmGraph.build(listOf(FilmGraph.Part("x", "{\"nodes\":{}}", 124))))
    }

    @Test
    fun aSceneCanCarryOnFromPicturesOfAnyClip() {
        val stills = List(FilmGraph.LEAD) { "still$it.png" }
        fun nodes(sound: String?) = JSONObject(FilmGraph.build(listOf(
            FilmGraph.Part("bb", workflow("two", 141), 141, carriesOn = true, stills = stills, sound = sound, showStart = true),
            FilmGraph.Part("cc", workflow("three", 141), 141, carriesOn = true)
        ))!!).getJSONObject("nodes")
        val nodes = nodes("end.m4a")
        assertEquals("s1_scene_stills_21", nodes.from("s1_scene_guide", "image"))
        // One after another, in their order
        var at = "s1_scene_stills_21"
        val order = mutableListOf<String>()
        while (nodes.type(at) == "ImageBatch") {
            order.add(0, nodes.getJSONObject(nodes.from(at, "image2")).getJSONObject("inputs").getString("image"))
            at = nodes.from(at, "image1")
        }
        order.add(0, nodes.getJSONObject(at).getJSONObject("inputs").getString("image"))
        assertEquals(stills, order)
        assertEquals("s1_scene_before_sound", nodes.from("s1_scene_guide", "audio"))
        assertEquals("end.m4a", nodes.getJSONObject("s1_scene_before_sound").getJSONObject("inputs").getString("audio"))
        assertEquals("s1_scene_end_images", nodes.from("s2_scene_guide", "image"))
        // A clip without sound
        assertFalse(nodes(null).getJSONObject("s1_scene_guide").getJSONObject("inputs").has("audio"))
    }

    private val ben = Card("Ben", "People", "Ben", kind = CardKind.PERSON, personId = "b", sex = Sex.MALE)
    private fun Board.ben(enters: Boolean) = copy(cards = cards.map { if (it.id == "Ben") it.copy(enters = enters) else it })

    @Test
    fun somebodyNewComesIntoASceneThatCarriesOn() {
        val film = film().with("2") { it.copy(board = it.board.copy(cards = it.board.cards + ben)) }
        assertEquals(setOf("Ben"), film.arriving(1))
        assertEquals(emptySet<String>(), film.arriving(0))
        // They may have been there all along, or it's another shot
        assertEquals(emptySet<String>(), film.with("2") { it.copy(board = it.board.ben(false)) }.arriving(1))
        assertEquals(listOf("Ben"), film.newcomers(1).map { it.name })
        assertEquals(emptySet<String>(), film.with("2") { it.copy(link = SceneLink.NEW_SHOT) }.arriving(1))
        // Once in, they're there; the same person with another card is no newcomer
        val next = film.scenes[1].copy(board = film.scenes[1].board.ben(true)).next("4")
        assertNull(next.board.people.first { it.id == "Ben" }.enters)
        val again = next.copy(board = Board(next.board.cards.map { if (it.id == "Ben") it.copy(id = "other") else it }))
        assertEquals(emptySet<String>(), film.copy(scenes = film.scenes.take(2) + again).arriving(2))
        // Nobody knows who was in it
        val unknown = Storyboard("f", "", listOf(Scene("0", Board()), film.scenes[1]), film = FilmPlace("x", "clip"))
        assertTrue(unknown.carriesOn(1))
        assertEquals(emptySet<String>(), unknown.arriving(1))
        assertEquals(setOf("Ben"), unknown.with("2") { it.copy(board = it.board.ben(true)) }.arriving(1))
    }

    @Test
    fun aFilmsNextSceneBecomesTheClipToGoOnFrom() {
        val start = Storyboard("s", "Film", listOf(opening), film = FilmPlace("x"))
        assertEquals(0, start.firstNew)
        val first = start.made(0).delivered("a.mp4", opening.next("n"))
        assertEquals(FilmPlace("x", "a.mp4"), first.film)
        assertEquals(listOf("1", "n"), first.scenes.map { it.id })
        assertEquals(1, first.firstNew)
        assertEquals(listOf(1), first.toMake())
        // It isn't made again, whatever it went on from
        val planned = first.copy(scenes = first.scenes + first.scenes[1].next("m")).made(1)
        val second = planned.delivered("b.mp4", opening.next("never"))
        assertEquals(listOf("n", "m"), second.scenes.map { it.id })
        assertEquals(listOf(1), second.toMake())
        assertEquals(second.film, Storyboard.fromJson(JSONObject(second.toJson().toString()))!!.film)
        assertNull(Storyboard.fromJson(film().toJson())!!.film)
    }

    @Test
    fun scenesBegunInAFilmStayWhenItGoesOnFromAnotherClip() {
        val wave = ready("Turns and smiles")
        val anchor = opening.copy(id = "a", take = SceneTake("a", "old")).settled()
        val film = Storyboard("s", "Film", emptyList(), film = FilmPlace("x")).goingOnFrom("a.mp4", anchor, anchor.next("n"))
        assertEquals(listOf("a", "n"), film.scenes.map { it.id })
        assertFalse(film.scenes[1].begun)
        val other = opening.copy(id = "b", take = SceneTake("b", "")).settled()
        assertEquals(listOf("b", "m"), film.goingOnFrom("b.mp4", other, other.next("m")).scenes.map { it.id })
        val begun = film.with("n") { it.copy(board = it.board.copy(cards = it.board.cards + wave)) }
        assertEquals(listOf("b", "n"), begun.goingOnFrom("b.mp4", other, other.next("m")).scenes.map { it.id })
        // The clip it follows is what it is: it's never made again, and stays first
        val changed = begun.with("a") { it.copy(seconds = 9) }
        assertEquals(listOf(1), changed.toMake())
        assertEquals(listOf("a", "n"), changed.move("n", 0).scenes.map { it.id })
    }

    @Test
    fun theEndOfAClipIsTakenAtH3sRate() {
        assertEquals((102..123).toList(), FilmGraph.tail(124, 5167, null))
        // Twice the rate: every second picture, up to the last
        val smooth = FilmGraph.tail(240, 5000, null)
        assertEquals(FilmGraph.LEAD, smooth.size)
        assertEquals(listOf(197, 199), smooth.take(2))
        assertEquals(239, smooth.last())
        // Cut at two seconds: the last picture before that
        assertEquals(47, FilmGraph.tail(120, 5000, 2000).last())
        assertEquals(26, FilmGraph.tail(120, 5000, 2000).first())
        assertEquals(List(13) { 0 } + (1..9), FilmGraph.tail(10, 417, null))
    }

    @Test
    fun aVideoIsHeldToThePictureItStartsFrom() {
        val sent = PromptSections.forModel("Scene: The setting is the place shown in <Picture 1>, kept as it looks there.\nActions: She waves. It starts from <Picture 2>, exactly as shown.")
        assertEquals(2, H3Layout.firstFrame(sent))
        assertEquals(3, H3Layout.firstFrame("A walk. " + H3Layout.startsFrom(3)))
        assertNull(H3Layout.firstFrame(PromptSections.forModel("Actions: She waves at <Picture 1>.")))
        assertEquals("A walk.", H3Layout.withoutStart("A walk. " + H3Layout.startsFrom(3)))

        val root = JSONObject(workflow(sent, 124))
        val scene = root.getJSONObject("nodes").getJSONObject("7").getJSONObject("inputs")
        scene.put("ref_images.ref_image_0", JSONArray("[\"r2v_image_0\", 0]")).put("ref_images.ref_image_1", JSONArray("[\"r2v_image_1\", 0]"))
        val nodes = JSONObject(FilmGraph.startFrom(root.toString(), 2)!!).getJSONObject("nodes")
        assertEquals("r2v_image_1", nodes.from("start_frame", "image"))
        assertEquals("52", nodes.from("start_frame", "width"))
        assertEquals("start_frame", nodes.from("start_guide", "image"))
        assertEquals("7", nodes.from("start_guide", "positive"))
        assertEquals("start_guide", nodes.from("21", "conditioning"))
        assertEquals("7", nodes.from("24", "latent_image"))
        assertEquals("r2v_image_1", nodes.from("7", "ref_images.ref_image_1"))
        assertNull(FilmGraph.startFrom(root.toString(), 3))
    }

    @Test
    fun anEditedPromptIsToldWhatItStartsFrom() {
        val edited = "Scene: The setting is the place shown in <Picture 2>, kept as it looks there. A park.\nActions: She waves."
        val said = H3Layout.startingFrom(edited, 2)
        assertEquals(2, H3Layout.firstFrame(said))
        assertFalse("the place shown in" in said)
        assertTrue(said, "A park." in said && "She waves." in said)
        assertEquals(said, H3Layout.startingFrom(said, 2))
        assertEquals(1, H3Layout.firstFrame(H3Layout.startingFrom(said, 1)))
        val sent = PromptSections.forModel(said)
        assertTrue(sent, "<Picture 2> is the first frame of [Shot 1]." in sent)
        assertEquals(1, H3Layout.firstFrame(H3Layout.startingFrom("She waves", 1)))
    }

    @Test
    fun aClipStillBeingWrittenIsLeftWhereItIs() {
        fun box(type: String, size: Int, length: Int = size) = byteArrayOf((size shr 24).toByte(), (size shr 16).toByte(), (size shr 8).toByte(), size.toByte()) + type.toByteArray() + ByteArray(length - 8)
        val whole = box("ftyp", 24) + box("mdat", 300) + box("moov", 40)
        assertTrue(FilmGraph.isWhole(whole))
        assertFalse(FilmGraph.isWhole(whole.copyOf(whole.size - 5)))
        assertFalse(FilmGraph.isWhole(box("ftyp", 24) + box("mdat", 0, 300)))
        assertFalse(FilmGraph.isWhole(box("ftyp", 24) + box("mdat", 300)))
        assertFalse(FilmGraph.isWhole(ByteArray(0)))
    }

    @Test
    fun h3IsToldThatItCarriesOn() {
        val prompt = PromptSections.forModel("People: <Subject 1> is a woman.\nActions: She waves.")
        assertTrue("[Shot 1] <Picture 3> is the first frame of this shot" in FilmGraph.carryOnPrompt(prompt, 3))
        assertTrue(FilmGraph.carryOnPrompt(prompt, null).contains("light. The person in this shot is <Subject 1>, the woman. Everyone moves silently, with relaxed, closed lips. She waves."))
        assertTrue("detailed_description:\n[Shot 1] This shot goes on" in FilmGraph.carryOnPrompt(PromptSections.forModel("People: <Subject 1> is a woman."), null))
        assertTrue(FilmGraph.carryOnPrompt("She waves.", null).endsWith("light. She waves."))
    }
}

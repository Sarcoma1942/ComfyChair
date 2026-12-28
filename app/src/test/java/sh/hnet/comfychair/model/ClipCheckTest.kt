package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipCheckTest {
    private fun ready(name: String) = Card.READY_MADE.first { it.name == name }.copy(id = name)
    private val bob = Card("bob", "People", "Bob", kind = CardKind.PERSON, personId = "b", sex = Sex.MALE)
    private val anna = Card("anna", "People", "Anna", kind = CardKind.PERSON, personId = "a", sex = Sex.FEMALE)
    private val board = Board(listOf(
        bob, anna, ready("Smart suit").copy(by = listOf("bob")), ready("Cosy kitchen"), ready("Pat on the back").copy(by = listOf("bob"), to = listOf("anna")),
        ready("Says hello"), ready("Slow push in"), ready("Cinematic"), ready("1920s")
    ))

    private fun points() = CheckPlan.points(board, mapOf("anna" to "with long red hair"))

    @Test
    fun theCardsBecomeWhatToLookFor() {
        val points = points()
        assertEquals(
            listOf(CheckKind.PERSON, CheckKind.PERSON, CheckKind.CLOTHES, CheckKind.ACTION, CheckKind.PLACE, CheckKind.PERIOD, CheckKind.BODIES, CheckKind.CUTS), points.map { it.kind }
        )
        assertEquals("Anna can be seen: a woman, with long red hair.", points[1].plan)
        assertEquals("Bob wears a tailored charcoal suit with an open-collared white shirt.", points[2].plan)
        assertEquals("Bob gives Anna a friendly pat on the back.", points[3].plan)
        assertTrue(points[5].plan.startsWith("The time period is the 1920s. "))
        assertTrue(points.none { "<Subject" in it.plan || "{" in it.plan })
    }

    @Test
    fun clothesSharedByTwoAreLookedAtOneByOne() {
        val points = CheckPlan.points(Board(listOf(bob, anna, ready("Casual").copy(by = listOf("bob", "anna"))))).filter { it.kind == CheckKind.CLOTHES }
        assertEquals(listOf("Bob", "Anna"), points.map { it.name })
        assertTrue(points[1].plan.startsWith("Anna wears a loose cream knit jumper"))
    }

    @Test
    fun aWardrobeOutfitCountsUnlessACardSaysOtherwise() {
        val coat = Card("coat", "People", "Coat", "{S} wears {his} long red coat.")
        val wardrobe = mapOf("bob" to Wardrobe(outfits = listOf(coat)))
        val worn = CheckPlan.points(Board(listOf(bob.copy(outfit = "coat"))), wardrobes = wardrobe)
        assertEquals("Bob wears his long red coat.", worn.single { it.kind == CheckKind.CLOTHES }.plan)
        val suit = CheckPlan.points(board.replace(bob.copy(outfit = "coat")), wardrobes = wardrobe)
        assertEquals(1, suit.count { it.kind == CheckKind.CLOTHES })
    }

    @Test
    fun aDrawnStyleIsCheckedAndOwnWordsOnlyForWhoIsThere() {
        assertTrue(CheckPlan.points(Board(listOf(ready("Claymation")))).any { it.kind == CheckKind.STYLE })
        assertEquals(listOf(CheckKind.PERSON, CheckKind.PERSON, CheckKind.BODIES, CheckKind.CUTS), CheckPlan.points(board.copy(own = OwnPrompt("mine"))).map { it.kind })
        assertEquals(listOf(CheckKind.BODIES, CheckKind.CUTS), CheckPlan.points(Board()).map { it.kind })
    }

    @Test
    fun twoOfOneNameAreToldApart() {
        assertEquals(listOf("Bob", "Bob 2", "The woman"), CheckPlan.names(Board(listOf(bob, bob.copy(id = "x", personId = "x"), anna.copy(name = "")))))
    }

    @Test
    fun longWordsAreCutAtASentence() {
        val coat = "{S} wears a coat. " + "It is red and it has very many buttons. ".repeat(12)
        val plan = CheckPlan.points(Board(listOf(bob, Card("c", "People", "Coat", coat)))).single { it.kind == CheckKind.CLOTHES }.plan
        assertTrue(plan, plan.endsWith("buttons.") && plan.split(" ").size <= 45)
    }

    @Test
    fun theAnswerIsRead() {
        val points = points()
        val read = CheckPlan.read(
            """
            Here is the check:
            1 | a man with short hair | YES
            2 | only one person is there | NO
            **3** | a green jumper, no suit | **NO**
            4. he waves at nobody | NO.
            5 | a kitchen with plants YES
            6 | can't be told | UNSURE
            7 | NO | his left arm splits in two
            """.trimIndent(), points
        )!!
        assertEquals(listOf(true, false, false, false, true, null, false, null), read.map { it.good })
        assertEquals("a green jumper, no suit", read[2].seen)
        assertEquals("a kitchen with plants", read[4].seen)
        assertEquals("his left arm splits in two", read[6].seen)
        assertNull(CheckPlan.read("I can't help with that.", points))
        assertNull(CheckPlan.read("", points))
    }

    @Test
    fun aNoInTheMiddleOfASentenceIsNoVerdict() {
        val read = CheckPlan.read("1 | there is NO man, only a dog on the grass", points())!!
        assertNull(read[0].good)
    }

    @Test
    fun whoIsMissingIsNotAlsoWronglyDressed() {
        val points = points().map { it.copy(good = it.kind !in listOf(CheckKind.PERSON, CheckKind.CLOTHES)) }
        val check = ClipCheck(points, done = true)
        assertEquals(listOf(CheckKind.PERSON, CheckKind.PERSON), check.wrong.map { it.kind })
        assertTrue(check.flagged)
        assertFalse(check.copy(fine = true).flagged)
        assertFalse(ClipCheck(points().map { it.copy(good = null) }, done = true).flagged)
    }

    @Test
    fun aCheckIsKept() {
        val check = ClipCheck(points().map { it.copy(good = false, seen = "x") } + CheckPoint(CheckKind.CUTS, "", "p"), "job", "file", done = true, fine = true)
        assertEquals(check, ClipCheck.fromJson(JSONObject(check.toJson().toString())))
        // The app was closed while it was being sent
        assertTrue(ClipCheck.fromJson(ClipCheck(points()).toJson()).failed)
        assertTrue(ClipCheck.fromJson(ClipCheck(points(), "job", "file").toJson()).busy)
    }

    private fun workflow(prompt: String): String = JSONObject().put("nodes", JSONObject()
        .put("8", WatchPlan.node("LoadImage", JSONObject().put("image", "bob.png")))
        .put("7", WatchPlan.node("MiniMaxH3ReferenceToVideo", JSONObject().put("prompt", prompt).put("vae", "v").put("audio_vae", "a").put("ref_images.ref_image_0", WatchPlan.link("8", 0))))
        .put("25", WatchPlan.node("VAEDecode", JSONObject().put("samples", WatchPlan.link("7", 1))))
        .put("26", WatchPlan.node("VAEDecodeAudio", JSONObject().put("samples", WatchPlan.link("7", 1))))
        .put("27", WatchPlan.node("CreateVideo", JSONObject().put("images", WatchPlan.link("25", 0)).put("audio", WatchPlan.link("26", 0))))
        .put("28", WatchPlan.node("SaveVideo", JSONObject().put("filename_prefix", "x").put("video", WatchPlan.link("27", 0))))
    ).toString()

    @Test
    fun theLooksWaitForEveryClipOfTheJob() {
        fun part(take: String, carriesOn: Boolean) = FilmGraph.Part(take, workflow(take), 141, carriesOn = carriesOn, images = 1, check = FilmGraph.Check(points(), listOf("Bob" to 1, "Anna" to 9), "f$take"))
        val nodes = JSONObject(FilmGraph.build(listOf(part("aa", false), part("bb", true)), "qwen")!!).getJSONObject("nodes")
        fun inputs(id: String) = nodes.getJSONObject(id).getJSONObject("inputs")
        // Nothing leads nowhere
        for (id in nodes.keys()) for (key in inputs(id).keys()) (inputs(id).get(key) as? JSONArray)?.let { assertTrue("$id $key", nodes.has(it.getString(0))) }
        fun before(id: String, found: MutableSet<String> = mutableSetOf()): Set<String> {
            for (key in inputs(id).keys()) (inputs(id).get(key) as? JSONArray)?.getString(0)?.let { if (found.add(it)) before(it, found) }
            return found
        }
        val clips = nodes.keys().asSequence().filter { nodes.getJSONObject(it).getString("class_type") == "SaveVideo" }.map { inputs(it).getJSONArray("video").getString(0) }.toSet()
        assertEquals(4, clips.size)
        for (take in listOf("aa", "bb")) {
            assertTrue(before("check_$take").containsAll(clips))
            assertEquals("comfychair_checks/f$take", inputs("check_${take}_save").getString("filename_prefix"))
            // Bob's picture is one the scene has; Anna has none
            assertTrue(inputs("check_$take").has("images.image1") && !inputs("check_$take").has("images.image2"))
            assertTrue("The picture shows what Bob looks like." in inputs("check_$take").getString("prompt"))
        }
        // Only what's new in a scene that carries on
        assertEquals(0, inputs("check_aa_piece0").getInt("batch_index"))
        assertEquals(FilmGraph.LEAD, inputs("check_bb_piece0").getInt("batch_index"))
        // Without the model, or anything to check, the job is what it was
        assertFalse(FilmGraph.build(listOf(part("aa", false)))!!.contains("check_"))
        assertFalse(FilmGraph.build(listOf(FilmGraph.Part("aa", workflow("aa"), 141)), "qwen")!!.contains("check_"))
    }

    @Test
    fun aVerdictBeforeWhatWasSeenIsReadToo() {
        val points = listOf(CheckPoint(CheckKind.PERSON, "Bob", "Bob."), CheckPoint(CheckKind.PERSON, "Anna", "Anna."), CheckPoint(CheckKind.BODIES, "", "Fine."), CheckPoint(CheckKind.CUTS, "", "One shot."))
        val read = CheckPlan.read("1 | YES - Bob is visible.\n2 | NO - Anna is not seen; only Bob is.\n3 | UNSURE: too dark\n4 | YES", points)!!
        assertEquals(listOf(true, false, null, true), read.map { it.good })
        assertEquals("Anna is not seen; only Bob is.", read[1].seen)
        assertEquals("too dark", read[2].seen)
    }

    @Test
    fun thePlanOverAgainIsNotWhatWasSeen() {
        val points = CheckPlan.points(Board(emptyList()))
        val read = CheckPlan.read("1 | A third arm appears beside the table. | NO\n2 | The video consists of one steady shot with no sudden jumps or broken frames. | NO", points)!!
        assertEquals(listOf("A third arm appears beside the table.", ""), read.map { it.seen })
        assertEquals(listOf(false, false), read.map { it.good })
    }
}

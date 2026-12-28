package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sh.hnet.comfychair.model.MadeWith.Used
import sh.hnet.comfychair.model.MadeWith.Who
import sh.hnet.comfychair.queue.QueueSnapshot

class MadeWithTest {
    private fun ready(name: String) = Card.READY_MADE.first { it.name == name }
    private val anna = Card("1", "People", "Anna", kind = CardKind.PERSON, personId = "a", sex = Sex.FEMALE)
    private val ben = Card("2", "People", "Ben", kind = CardKind.PERSON, personId = "b", sex = Sex.MALE)
    private val board = Board(listOf(anna, ben, ready("Smart suit").copy(id = "3"), ready("Cosy kitchen").copy(id = "4"), ready("Big hug").copy(id = "5")))
    private val library = MadeWith.Library(listOf(
        MadeWith.Library.Known("a", "Anna", Sex.FEMALE, "with long red hair and freckles", setOf("r2v_ref_aa.jpg")),
        MadeWith.Library.Known("b", "Ben", Sex.MALE, "", setOf("r2v_ref_bb.jpg", "r2v_ref_b2.jpg"))
    ), Card.READY_MADE)

    private fun names(made: MadeWith) = made.people.map { it.name } to made.cards.map { it.name }.toSet()

    @Test
    fun aBoardIsWrittenDownAndReadBack() {
        val made = MadeWith.of(board)
        assertEquals(listOf("Anna", "Ben") to setOf("Smart suit", "Cosy kitchen", "Big hug"), names(made))
        val job = Tagged.attach("""{"nodes":{"1":{}}}""", Tagged(made))
        assertEquals(1, JSONObject(job).getJSONObject("nodes").length())
        val sent = Tagged.forFiles(JSONObject(job))!!
        assertEquals(made, Tagged.ofJob(JSONObject().put("extra_pnginfo", sent))!!.all)
        // Nothing is added to a job without cards
        assertEquals("{}", Tagged.attach("{}", Tagged(MadeWith())))
        assertNull(Tagged.forFiles(JSONObject("""{"nodes":{}}""")))
        assertNull(Tagged.ofJob(JSONObject()))
    }

    @Test
    fun whatSomebodyWearsFromTheirWardrobeCounts() {
        val coat = Card("coat", "People", "Red coat", "{S} wears a long red coat.")
        val wardrobe = mapOf("1" to Wardrobe(outfits = listOf(coat)))
        assertEquals(setOf("Red coat"), names(MadeWith.of(Board(listOf(anna.copy(outfit = "coat"))), wardrobe)).second)
        // A clothes card wins over it
        val suited = Board(listOf(anna.copy(outfit = "coat"), ready("Smart suit").copy(id = "s")))
        assertEquals(setOf("Smart suit"), names(MadeWith.of(suited, wardrobe)).second)
    }

    @Test
    fun theSamePeopleAndPlaceArePutOnABoardAgain() {
        val coat = Card("coat", "People", "Red coat", "{S} wears a long red coat.")
        val wardrobe = Wardrobe(outfits = listOf(coat))
        val made = MadeWith.of(Board(listOf(anna.copy(outfit = "coat"), ben, ready("Cosy kitchen").copy(id = "4"), ready("Big hug").copy(id = "5"), ready("Cinematic").copy(id = "6"))), mapOf("1" to wardrobe))
        val people = listOf(anna.copy(id = "x") to wardrobe, ben.copy(id = "y") to Wardrobe())
        val again = MadeWith.board(made, people, Card.READY_MADE)
        assertEquals(listOf("Anna", "Ben"), again.people.map { it.name })
        assertEquals(listOf("coat", null), again.people.map { it.outfit })
        assertEquals(setOf("Cosy kitchen", "Cinematic"), again.cards.filter { !it.isPerson }.map { it.name }.toSet())
        assertEquals(again.cards.size, again.cards.map { it.id }.toSet().size)
        // Somebody the library no longer has is left out, and an empty note makes an empty board
        assertEquals(listOf("Ben"), MadeWith.board(made, people.drop(1), emptyList()).people.map { it.name })
        assertTrue(MadeWith.board(MadeWith(), people, Card.READY_MADE).cards.isEmpty())
    }

    @Test
    fun theScenesOfOneJobAreToldApart() {
        val kitchen = MadeWith.of(Board(listOf(anna, ready("Cosy kitchen"))))
        val beach = MadeWith.of(Board(listOf(ben, ready("Beach at sunset"))))
        val tagged = Tagged.parse(Tagged.of(mapOf("scene_x" to kitchen, "scene_y" to beach)).toJson().toString())!!
        assertEquals(beach, tagged.of("ComfyChair_scene_y_00001_.mp4"))
        assertEquals(4, tagged.all.people.size + tagged.all.cards.size)
    }

    @Test
    fun olderPromptsAreRecognised() {
        val media = BoardPrompt.Media(personPictures = mapOf("1" to listOf(1), "2" to listOf(2)))
        val prompt = PromptSections.forModel(BoardPrompt.write(board, media))
        val made = library.recognise(prompt, listOf("r2v_ref_aa.jpg", "r2v_ref_bb.jpg [input]"))
        assertEquals(listOf("Anna", "Ben") to setOf("Smart suit", "Cosy kitchen", "Big hug"), names(made))
        // Without a photo the library knows, it's still a man and a woman
        assertEquals(listOf(Sex.FEMALE, Sex.MALE), library.recognise(prompt, listOf("other.jpg")).people.map { it.sex }.sorted().reversed())
        assertEquals(listOf("Anna"), library.recognise("A photo of someone with long red hair and freckles.", emptyList()).people.map { it.name })
        assertEquals(listOf(Who("", "", Sex.MALE)), library.recognise("An old man managing a mannequin shop", emptyList()).people)
        assertTrue(library.recognise("A mountain at dawn", emptyList()).isEmpty)
    }

    @Test
    fun namesFollowTheLibrary() {
        val old = MadeWith(listOf(Who("a", "Annie", Sex.UNSET), Who("gone", "Carl", Sex.MALE)), MadeWith.of(board).cards.map { it.copy(name = "Old ${it.name}") } + Used("Scene", "Moon", "x"))
        val now = library.current(old)
        assertEquals(listOf("Anna", "Carl") to setOf("Smart suit", "Cosy kitchen", "Big hug", "Moon"), names(now))
        assertEquals(Sex.FEMALE, now.people[0].sex)
    }

    @Test
    fun theGalleryIsNarrowedDown() {
        val both = MadeWith.of(board)
        val a = MadeWith.of(Board(listOf(anna, ready("Beach at sunset"))))
        val b = MadeWith.of(Board(listOf(ben, ready("Cosy kitchen"))))
        val all = listOf(both, a, b)
        fun found(filter: CardFilter) = all.filter(filter::matches)
        assertEquals(listOf(both, a), found(CardFilter().toggle(Sex.FEMALE)))
        assertEquals(listOf(both), found(CardFilter().toggle("a").toggle("b")))
        val kitchen = both.cards.first { it.section == "Scene" }
        val beach = a.cards.first()
        assertEquals(all, found(CardFilter().toggle(kitchen).toggle(beach)))
        assertEquals(listOf(a), found(CardFilter().toggle(kitchen).toggle(beach).toggle(kitchen)))
        assertFalse(CardFilter().toggle("a").matches(null))
        assertTrue(CardFilter().matches(null))

        val choices = CardFilter().choices(all)
        assertEquals(mapOf(Sex.FEMALE to 2, Sex.MALE to 2), choices.sexes)
        assertEquals(listOf("Anna" to 2, "Ben" to 2), choices.people.map { it.first.name to it.second })
        assertEquals(listOf("Beach at sunset" to 1, "Cosy kitchen" to 2), choices.cards.getValue("Scene").map { it.first.name to it.second })
        // Women only: Ben isn't offered, and the counts are of what's left; another place can still be added
        val women = CardFilter().toggle(Sex.FEMALE).toggle(beach).choices(all)
        assertEquals(listOf("Anna" to 1), women.people.map { it.first.name to it.second })
        assertEquals(listOf("Beach at sunset" to 1, "Cosy kitchen" to 1), women.cards.getValue("Scene").map { it.first.name to it.second })
    }

    @Test
    fun aJobMovedInTheQueueKeepsItsCards() {
        val info = Tagged.forFiles(JSONObject(Tagged.attach("""{"nodes":{}}""", Tagged(MadeWith.of(board)))))!!
        val entry = JSONArray().put(1).put("p").put(JSONObject()).put(JSONObject().put("extra_pnginfo", info))
        val queue = JSONObject().put("queue_pending", JSONArray().put(entry))
        assertEquals(info.toString(), QueueSnapshot.pendingFileInfo(queue, "p").toString())
        assertNull(QueueSnapshot.pendingFileInfo(queue, "q"))
    }
}

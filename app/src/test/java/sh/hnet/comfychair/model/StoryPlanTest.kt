package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryPlanTest {
    private var ids = 0
    private val newId = { "n${ids++}" }

    private val castAnswer = """
        **TITLE** | "The Lost Dog"
        STYLE | Damp morning | Grey light over a northern town.
        PERSON | Dave | man | I, Dad, - | middle-aged man with short hair | a brown coat
        - PERSON | Ellie | girl | the little one | nine-year-old girl with large eyes | -
        PERSON | Biscuit | dog | None | scruffy, with sad eyes | -
        PERSON | Mr Hargreaves | old man | the farmer | in a flat cap | wears a tweed jacket.
        PERSON | - | - | -
        PLACE | The House | front door and kitchen | -
        PLACE: Estate | Wet streets with lamp posts.
    """.trimIndent()

    private fun found(answer: String) = StoryPlan.readCast(answer, newId)
    private fun story() = StoryPlan.withCast(Story("s"), listOf(found(castAnswer)), emptyList())

    @Test
    fun whoIsInTheStory() {
        val story = story()
        assertEquals("The Lost Dog", story.title)
        assertEquals(listOf("Dave", "Ellie", "Biscuit", "Mr Hargreaves"), story.cast.map { it.name })
        assertEquals(listOf(Sex.MALE, Sex.FEMALE, Sex.UNSET, Sex.MALE), story.cast.map { it.sex })
        assertEquals(listOf("I", "Dad"), story.cast[0].aliases)
        assertEquals(listOf("a middle-aged man with short hair", "a nine-year-old girl with large eyes", "a dog, scruffy, with sad eyes", "an old man, in a flat cap"), story.cast.map { it.look })
        assertEquals(listOf("a brown coat", "", "", "wears a tweed jacket"), story.cast.map { it.clothes })
        assertEquals(listOf("The House" to "front door and kitchen", "Estate" to "Wet streets with lamp posts."), story.places.map { it.name to it.text })
        assertTrue(found("I'm sorry, I can't help with that.").isEmpty)
        assertTrue(found("").isEmpty)
    }

    @Test
    fun theSamePersonInSeveralParts() {
        val parts = listOf(
            "PERSON | Anna | woman | Annie | red hair | -\nPERSON | Mr Reed | man | - | tall | -\nPLACE | Kitchen | A kitchen.",
            "PERSON | Anna Reed | woman | - | - | a blue dress\nPERSON | Tom Reed | man | - | small | -\nPLACE | the kitchen | Another one.",
            "PERSON | Annie | woman | Mum | - | -\nPERSON | tom reed | man | Tommy | - | -"
        ).map(::found)
        val story = StoryPlan.withCast(Story("s", title = "Mine"), parts, emptyList())
        assertEquals("Mine", story.title)
        assertEquals(listOf("Anna", "Mr Reed", "Tom Reed"), story.cast.map { it.name })
        assertEquals("a blue dress", story.cast[0].clothes)
        assertEquals(setOf("Annie", "Anna Reed", "Mum"), story.cast[0].aliases.toSet())
        assertEquals(1, story.places.size)
    }

    @Test
    fun peopleOfTheSameNamePlayThem() {
        val library = listOf(Card("pa", "People", "ellie", kind = CardKind.PERSON, personId = "pa", sex = Sex.FEMALE), Card("pb", "People", "Dave", kind = CardKind.PERSON, personId = "pb", sex = Sex.FEMALE))
        val story = StoryPlan.withCast(Story("s"), listOf(found(castAnswer)), library)
        assertEquals("pa", story.cast[1].personId)
        // A woman called Dave isn't him
        assertEquals(null, story.cast[0].personId)
        // Read again, those chosen stay
        val again = StoryPlan.withCast(story.play(story.cast[0].id, "pb"), listOf(found(castAnswer)), library)
        assertEquals(listOf("pb", "pa", null, null), again.cast.map { it.personId })
        // One person plays one part
        assertEquals(listOf(null, "pb", null, null), again.play(again.cast[1].id, "pb").cast.map { it.personId })
    }

    @Test
    fun oneUnderTwoNames() {
        val story = story()
        val (dave, ellie) = story.cast
        val one = story.play(dave.id, "p").same(dave.id, ellie.id)
        assertEquals(3, one.cast.size)
        assertEquals(listOf("the little one", "Dave", "I", "Dad"), one.cast[0].aliases)
        assertEquals("p", one.cast[0].personId)
    }

    private val scenes = """
        SCENE | Dave opens the door
        WHO | Dave, Biscuit
        PLACE | The House
        ACTION | I | Dave opens the front door and looks at Biscuit
        ACTION | Dave | Shuts it again.
        ACTION | Biscuit | barks
        CAMERA | Low angle | From the mat, looking up at Dave.
        CAMERA | Another | Not this one.
        SOUND | Rain | rain on the path | a low whine

        **SCENE 2** | At the farm
        PERSON | Sarah | woman | - | wet hair | a towel
        WHO | Sarah and the farmer
        PLACE | Farmyard | A muddy yard.
        ACTION | Sarah and Mr Hargreaves | hug each other
        SAYS | Mr Hargreaves | “Thank you, Dave.”
        SAYS | the postman | Morning!
    """.trimIndent()

    @Test
    fun aTitleMakesNobodyElse() {
        val text = "\"You are late, Mr. Bob,\" said Finch. \"Sorry,\" said Bob. Mr Reed and Tom Reed laughed."
        val names = StoryPlan.withCast(Story("s", text = text), listOf(found("PERSON | Bob | man | - | tall | a coat\nPERSON | Finch | man | - | - | -")), emptyList()).cast.map { it.name }
        assertEquals(listOf("Bob", "Finch", "Mr Reed"), names)
    }

    @Test
    fun aChapterBecomesScenes() {
        val story = story()
        val plan = StoryPlan.readScenes(story, listOf(scenes, "SCENE | Home\nACTION | Ellie waves | runs in | Biscuit follows her"), emptyList(), { null }, newId)
        val film = Storyboard("b", "Film", plan.scenes)
        // Three things are too many for one
        assertEquals(listOf("Dave opens the door", "Dave opens the door", "At the farm", "Home", "Home"), film.scenes.map { it.title })
        assertEquals(listOf(false, true, false, true, true), film.scenes.indices.map(film::carriesOn))
        val (first, second, farm, home) = film.scenes.map { it.board }
        fun said(board: Board) = SceneTime.beats(board.cards).map { BoardPrompt.words(it, board) }
        assertEquals(listOf("<Subject 1> opens the front door and looks at <Subject 2>.", "<Subject 1> shuts it again."), said(first))
        assertEquals(listOf("<Subject 2> barks."), said(second))
        assertEquals("From the mat, looking up at <Subject 1>.", BoardPrompt.words(first.cards.first { it.section == "Camera" }, first))
        assertEquals("rain on the path, a low whine".length, first.cards.first { it.section == "Sound" }.text.substringAfter("Rain, ").length)
        // Names that are spoken stay
        assertEquals("<Subject 1> and <Subject 2> hug each other.", said(farm)[0])
        assertTrue("<d>[English] Thank you, Dave.</d>" in said(farm)[1])
        assertEquals(listOf("Sarah", "The postman"), plan.story.cast.drop(4).map { it.name })
        assertEquals("A muddy yard.", plan.story.places.last().text)
        assertEquals(listOf("<Subject 1> waves.", "<Subject 1> runs in."), said(home))
        // The same clothes and people everywhere
        assertEquals(story.cast[0].id, first.people[0].id)
        assertEquals("<Subject 1> wears a brown coat.", BoardPrompt.words(first.cards.first { it.section == "People" && !it.isPerson }, first))
        assertTrue(film.scenes.none { it.isEmpty })
        assertTrue("<Subject 2> is a dog, scruffy" in BoardPrompt.write(first, BoardPrompt.Media()))
        assertTrue("the dog, scruffy" in PromptSections.forModel(BoardPrompt.write(first, BoardPrompt.Media())))
    }

    @Test
    fun severalThingsInOneLine() {
        val answer = """
            SCENE | Mr Hargreaves asks
            PLACE | The House / Estate
            ACTION | Mr Hargreaves | stands on the wet mat | says slowly I think you've got my Biscuit
            SAYS | Mr Hargreaves | I think you've got my Biscuit
            SCENE | Biscuit jumps up
            ACTION | Biscuit | runs down the hall | Mr Hargreaves | gets down on his knees
            SAYS | (None)
            SCENE | The last word
            ACTION | Dave | looks at nobody and says I never wanted a dog
            SAYS | Dave | I never wanted a dog
            SCENE | The last word again
            ACTION | Dave | looks at nobody
            SAYS | Dave | I never wanted a dog.
        """.trimIndent()
        val plan = StoryPlan.readScenes(story(), listOf(answer), emptyList(), { null }, newId)
        assertEquals(listOf("Mr Hargreaves asks", "Biscuit jumps up", "The last word"), plan.scenes.map { it.title })
        assertEquals(2, plan.story.places.size)
        fun done(i: Int) = SceneTime.beats(plan.scenes[i].board.cards).filter { !it.isSpeech }.map { it.text.substringAfter(' ') to it.by.map { id -> plan.story.cast.first { c -> c.id == id }.name } }
        assertEquals(listOf("stands on the wet mat" to listOf("Mr Hargreaves")), done(0))
        assertEquals(listOf("runs down the hall" to listOf("Biscuit"), "gets down on his knees" to listOf("Mr Hargreaves")), done(1))
        assertEquals(listOf("looks at nobody" to listOf("Dave")), done(2))
        assertEquals(listOf(1, 0, 1), plan.scenes.map { s -> s.board.cards.count { it.isSpeech } })
    }

    @Test
    fun everybodyDoesTheirOwn() {
        val cast = StoryPlan.withCast(Story("s"), listOf(found("PERSON | Anna | woman\nPERSON | Ben | man")), emptyList())
        fun beats(line: String, text: String = ""): List<String> {
            val plan = StoryPlan.readScenes(cast, listOf("SCENE | One\nWHO | Anna, Ben\n$line"), listOf(text), { null }, newId)
            return plan.scenes.flatMap { SceneTime.beats(it.board.cards) }.map { b -> b.by.joinToString("+") { id -> plan.story.cast.first { it.id == id }.name } + ": " + b.text.removePrefix("${Card.SUBJECT} ") }
        }
        val both = listOf("Anna: stands under the stream and hums softly", "Ben: enters from the hallway and sees the door ajar.")
        for (line in listOf(
            "ACTION | Anna | stands under the stream and hums softly; Ben | enters from the hallway and sees the door ajar.",
            "ACTION | Anna | stands under the stream and hums softly; Ben enters from the hallway and sees the door ajar.",
            "ACTION | Anna | stands under the stream and hums softly, Ben | enters from the hallway and sees the door ajar.",
            "ACTION | Anna | stands under the stream and hums softly. Ben | enters from the hallway and sees the door ajar.",
            "ACTION | Anna | stands under the stream and hums softly | Ben | enters from the hallway and sees the door ajar.",
            "ACTION | Anna: stands under the stream and hums softly; Ben: enters from the hallway and sees the door ajar."
        )) assertEquals(line, both, beats(line).map { it.replace(": : ", ": ") })
        assertEquals(listOf("Anna: runs in", "Tom: waves"), beats("ACTION | Anna | runs in; Tom | waves"))
        assertEquals(listOf("Anna: looks at Ben, smiles; and waves"), beats("ACTION | Anna | looks at Ben, smiles; and waves"))
        assertEquals(listOf("Anna+Ben: hug each other"), beats("ACTION | Anna, Ben | hug each other"))
        assertEquals(listOf("Anna: Hello there!", "Ben: Good morning!"), beats("SAYS | Anna | Hello there!; Ben | Good morning!"))
    }

    @Test
    fun whatIsDoneIsNotSaid() {
        val cast = StoryPlan.withCast(Story("s"), listOf(found("PERSON | Anna | woman\nPERSON | Ben | man")), emptyList())
        fun beats(lines: String, text: String): List<String> {
            val plan = StoryPlan.readScenes(cast, listOf("SCENE | One\nWHO | Anna, Ben\n$lines"), listOf(text), { null }, newId)
            return plan.scenes.flatMap { SceneTime.beats(it.board.cards) }.map { (if (it.isSpeech) "says " else "does ") + it.text.removePrefix("${Card.SUBJECT} ") }
        }
        // A part of the story in which nobody talks
        assertEquals(listOf("does hums softly under the stream"), beats("SAYS | Anna | hums softly under the stream", "Anna hummed softly under the stream."))
        assertEquals(listOf("says Where am I?"), beats("SAYS | Anna | Where am I?", "Anna woke up in the dark."))
        // Or in which they do, without any marks
        assertEquals(listOf("says I am going home"), beats("SAYS | Anna | I am going home", "Anna said I am going home. Ben nodded."))
        assertEquals(listOf("says Good morning, Ben."), beats("SAYS | Anna | Good morning, Ben.", "Anna: Good morning, Ben.\nBen: Morning."))
        // Among what's said
        assertEquals(listOf("does turns off the tap", "says Who is there?"), beats("SAYS | Anna | turns off the tap\nSAYS | Anna | Who is there?", "Anna turned off the tap. \"Who is there?\""))
        val low = "\"Stay low,\" Ben whispered, and pointed left."
        assertEquals(listOf("does whispers while pointing to the left", "says Stay low."), beats("ACTION | Ben | whispers Stay low while pointing to the left\nSAYS | Ben | Stay low.", low))
        assertEquals(listOf("does whispers and points to the left", "says Stay low"), beats("ACTION | Ben | whispers, \"Stay low,\" and points to the left", low))
        assertEquals(listOf("does wipes his brow", "says Stay low."), beats("ACTION | Ben | urges Anna to stay down and wipes his brow\nSAYS | Ben | Stay low.", low))
        assertEquals(listOf("says Stay low."), beats("ACTION | Ben | urges Anna to stay down\nSAYS | Ben | Stay low.", low))
    }

    @Test
    fun speechInSingleQuotes() {
        val text = "'You might just as well say,' said Dave, 'that \"I eat what I see\" is the same!'\n\n'It IS the same\nwith you,' said Ellie. 'What day is it?'"
        val answer = """
            SCENE | They talk
            SAYS | Dave | "You might just as well say," added Dave, "that 'I eat what I see' is the same!"
            SCENE | On
            SAYS | Ellie | "It IS the same with you," said Ellie, and sat down
            SCENE | Then
            SAYS | Ellie | What day is it?
        """.trimIndent()
        val plan = StoryPlan.readScenes(story(), listOf(answer), listOf(text), { null }, newId)
        assertEquals(listOf("You might just as well say, that 'I eat what I see' is the same!", "It IS the same with you.", "What day is it?"),
            plan.scenes.flatMap { s -> s.board.cards.filter { it.isSpeech }.map { it.text } })
    }

    @Test
    fun whoPlaysThemCanChange() {
        val story = story()
        val kate = Card("x", "People", "Kate", kind = CardKind.PERSON, personId = "pk", sex = Sex.FEMALE)
        val plan = StoryPlan.readScenes(story, listOf(scenes), emptyList(), { null }, newId)
        val film = Storyboard("b", "Film", plan.scenes).recast(story.cast[0].card(kate))
        val board = film.scenes[0].board
        assertEquals("Kate" to "pk", board.people[0].let { it.name to it.personId })
        assertEquals("From the mat, looking up at <Subject 1>.", BoardPrompt.words(board.cards.first { it.section == "Camera" }, board))
        assertEquals("pk", Storyboard.fromJson(film.toJson())!!.scenes[0].board.people[0].personId)
        assertEquals(board, Storyboard.fromJson(film.toJson())!!.scenes[0].board)
        val dressed = film.dress(story.cast[0].copy(clothes = "Wearing a red hat"), newId).scenes[0].board
        assertEquals(listOf("<Subject 1> wears a red hat."), dressed.cards.filter { it.section == "People" && !it.isPerson }.map { BoardPrompt.words(it, dressed) })
        assertEquals(0, film.dress(story.cast[0].copy(clothes = ""), newId).scenes[0].board.cards.count { it.section == "People" && !it.isPerson })
    }

    @Test
    fun somebodyLeftOutIsNotSeen() {
        val story = story().let { s -> s.with(s.cast[2].id) { it.copy(out = true) } }
        val plan = StoryPlan.readScenes(story, listOf(scenes), emptyList(), { null }, newId)
        assertTrue(plan.scenes.none { s -> s.board.people.any { it.name == "Biscuit" } })
        assertFalse("- Biscuit" in StoryPlan.scenesQuestion(story, "x", ""))
    }

    @Test
    fun nobodySaysWhatIsNotInTheStory() {
        val answer = "SCENE | x\nSAYS | Dave | We'll see, Ellie\nSAYS | Biscuit | Woof\nSAYS | Ellie | He's soaking my bacon!\nSAYS | Dave | Nobody."
        fun said(text: String) = StoryPlan.readScenes(story(), listOf(answer), listOf(text), { null }, newId).scenes.flatMap { s -> s.board.cards.filter { it.isSpeech }.map { it.text } }
        assertEquals(listOf("We'll see, Ellie", "Nobody."), said("\"We’ll see Ellie\" he said. He's eating my bacon. \"Nobody\" I said."))
        assertEquals(listOf("We'll see, Ellie", "Nobody."), said("'We’ll see Ellie,' he said. He's eating my bacon. 'Nobody,' I said."))
        // A story without talk leaves it to the model
        assertEquals(4, said("Dave and Ellie find a dog.").size)
    }

    @Test
    fun somebodyWhoWasMissed() {
        val missed = StoryPlan.withCast(Story("s", text = "\"Hello,\" said Mrs Pike. \"Oh,\" he said. Tom's dog saw Uncle Bob. \"No!\" Ellie shouted. \"Never.\" Then shouted."), listOf(found(castAnswer)), emptyList())
        assertEquals(listOf("Mrs Pike", "Uncle Bob"), missed.cast.drop(4).map { it.name })
        assertEquals(listOf(Sex.FEMALE, Sex.MALE), missed.cast.drop(4).map { it.sex })
        val plan = StoryPlan.readScenes(story(), listOf("SCENE | x\nWHO | Dave, Joe Bloggs, crowd\nACTION | Joe Bloggs | waves at the Dave\nSAYS | the postman | Morning!\nSAYS | Narrator voice | Once"), emptyList(), { null }, newId)
        val board = plan.scenes.single().board
        assertEquals(listOf("Dave", "Joe Bloggs", "The postman"), board.people.map { it.name })
        assertEquals("<Subject 2> waves at <Subject 1>.", BoardPrompt.words(SceneTime.beats(board.cards)[0], board))
        assertEquals(listOf(board.people[2].id), SceneTime.beats(board.cards)[1].by)
        assertEquals(6, plan.story.cast.size)
    }

    @Test
    fun answersThatAreNone() {
        assertFalse(StoryPlan.hasScenes("I'm sorry, I can't help with that."))
        assertFalse(StoryPlan.hasScenes("SCENE | one"))
        assertTrue(StoryPlan.hasScenes(scenes))
        assertTrue(StoryPlan.readScenes(story(), listOf("", "ACTION | Dave | runs"), emptyList(), { null }, newId).scenes.isEmpty())
    }

    @Test
    fun theQuestionsSayWhatIsKnown() {
        val question = StoryPlan.scenesQuestion(story(), "He ran.", "It rained.")
        assertTrue("- Dave, a man, also called I, Dad\n" in question)
        assertTrue("- The House: front door and kitchen\n" in question)
        assertTrue("It rained." in question && "about 3 scenes" in question)
        assertTrue("part 2 of 3" in StoryPlan.castQuestion("x", 1, 3))
    }
}

package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardPromptTest {
    private fun ready(name: String, id: String = name) = Card.READY_MADE.first { it.name == name }.copy(id = id)
    private fun person(id: String, sex: Sex) = Card(id, "People", id, kind = CardKind.PERSON, personId = "p_$id", sex = sex)

    private val anna = person("Anna", Sex.FEMALE)
    private val ben = person("Ben", Sex.MALE)

    @Test
    fun peopleAndActionsNameSubjectsAndPictures() {
        val board = Board(listOf(anna, ready("Turns and smiles"), ready("Cosy kitchen")))
        val prompt = BoardPrompt.write(board, BoardPrompt.Media(personPictures = mapOf("Anna" to listOf(1, 2)), descriptions = mapOf("Anna" to "tall with red hair")))
        assertEquals(
            "People: <Subject 1> is the woman shown in <Picture 1> and <Picture 2>, the same person in each, with the same face, hair and build, tall with red hair.\n" +
                "Scene: The setting is a cosy kitchen in the morning, with wooden worktops, plants on the windowsill and steam rising from a kettle.\n" +
                "Actions: <Subject 1> turns her head towards the camera and breaks into a warm smile.",
            prompt
        )
    }

    @Test
    fun aPairTakesTheFirstTwoAndReadsAsPlural() {
        val board = Board(listOf(anna, ben, ready("Big hug")))
        assertEquals("<Subject 1> and <Subject 2> step towards each other and share a long, warm hug.", BoardPrompt.words(board.cards[2], board))
    }

    @Test
    fun droppingAFaceChoosesWhoDoesIt() {
        var board = Board(listOf(anna, ready("Laughs")))
        board = board.give(ben, "Laughs")
        assertEquals(listOf("Anna", "Laughs", "Ben"), board.cards.map { it.id })
        // Whoever does it already does it too, at the same time
        assertEquals("At the same moment, <Subject 1> and <Subject 2> laugh naturally together, then settle into smiles.", BoardPrompt.words(board.cards[1], board))
        board = board.takeOff("Laughs", "Anna")
        assertEquals("<Subject 2> laughs naturally, tilting his head back slightly, then settles into a smile.", BoardPrompt.words(board.cards[1], board))
        // A copy of someone already there is the same person
        board = board.give(anna.copy(id = "another"), "Laughs")
        assertEquals(3, board.cards.size)
        assertEquals(listOf("Ben", "Anna"), board.cards[1].by)
        // Taken off the board, the first person left does it
        board = board.remove("Anna")
        assertTrue(BoardPrompt.words(board.cards[0], board).startsWith("<Subject 1> laughs naturally, tilting his"))
    }

    @Test
    fun typedWordsAreDoneTogetherOrInTurn() {
        val card = ready("Sits down").withPlainText("juggles two oranges").copy(by = listOf("Anna", "Ben"))
        val board = Board(listOf(anna, ben, card))
        assertEquals("<Subject 1> juggles two oranges, while at the same moment <Subject 2> does exactly the same.", BoardPrompt.words(card, board))
        assertEquals("<Subject 1> juggles two oranges. <Subject 2> juggles two oranges.", BoardPrompt.words(card.copy(inTurn = true), board))
        // Opened and saved without a change, a card keeps its marks
        assertEquals(ready("Laughs"), ready("Laughs").withPlainText(ready("Laughs").plainText))
    }

    @Test
    fun speechIsWrittenAsH3ReadsIt() {
        val board = Board(listOf(anna, ben, ready("Says hello").copy(by = listOf("Ben"))))
        assertEquals("<Subject 2> (S1) says in a warm, natural voice: <d>[English] Hey, it's so good to see you.</d>", BoardPrompt.words(board.cards[2], board))
    }

    @Test
    fun editKeepsTheClipAndSwapsPeople() {
        val prompt = BoardPrompt.write(Board(listOf(anna, ben)), BoardPrompt.Media(edit = true, videos = 1, personPictures = mapOf("Anna" to listOf(1), "Ben" to listOf(2))))
        assertTrue(prompt.contains("Keep <Video 1> exactly as it is, with the same movement and timing, apart from these changes. Replace the woman in <Video 1> with <Subject 1>. Replace the man in <Video 1> with <Subject 2>."))
        assertTrue(prompt.contains("shown in <Picture 2>"))
    }

    @Test
    fun smoothingAGifFillsTheGaps() {
        val prompt = BoardPrompt.write(Board(editStyle = EditStyle.SMOOTH), BoardPrompt.Media(edit = true, videos = 1))
        assertEquals(
            "Actions: <Video 1> is broken-up pieces of one scene. Recreate it as one smooth, unbroken moment, in the same order, with natural movement filling the gaps.\n" +
                "Camera: One continuous shot with no hard cuts, jumps or flashes.",
            prompt
        )
        // A picture has no pieces to smooth
        val still = BoardPrompt.write(Board(editStyle = EditStyle.SMOOTH), BoardPrompt.Media(edit = true, editTag = "<Picture 1>"))
        assertEquals("Actions: Keep <Picture 1> exactly as it is, apart from these changes.", still)
    }

    @Test
    fun everyPictureClipAndSoundIsNamed() {
        val prompt = BoardPrompt.write(Board(), BoardPrompt.Media(pictures = listOf(1 to PictureRole.PLACE, 2 to PictureRole.START), videos = 2, audios = 1))
        listOf("<Picture 1>", "<Picture 2>", "<Video 1>", "<Video 2>", "<Audio 1>").forEach { assertTrue(it, it in prompt) }
        assertTrue(PromptSections.isSectioned(prompt))
        assertEquals("", BoardPrompt.write(Board(), BoardPrompt.Media()))
    }

    @Test
    fun aBoardComesBackFromItsJson() {
        val board = Board(listOf(anna.copy(photos = listOf("1.png")), ready("Big hug").copy(by = listOf("Anna"))), mapOf("x" to PictureRole.STYLE), EditStyle.CARRY_ON)
        assertEquals(board, Board.fromJson(board.toJson().toString()))
        assertEquals(Board(), Board.fromJson(null))
        assertEquals(Board(), Board.fromJson("not json"))
    }

    @Test
    fun cardsMoveBeforeAnother() {
        val board = Board(listOf(ready("Laughs"), ready("Dances"), ready("Sits down")))
        assertEquals(listOf("Sits down", "Laughs", "Dances"), board.put(board.cards[2], before = "Laughs").cards.map { it.id })
        assertEquals(board, board.put(board.cards[1], before = "Dances"))
    }

    @Test
    fun aFaceDroppedOnAnotherTakesTheirPlace() {
        val seen = Card("man", "People", "Man in coat", "in a long coat", kind = CardKind.PERSON, sex = Sex.MALE, seen = true)
        val runs = Card("runs", "Actions", "Runs", "{S} runs.", by = listOf("man"))
        val board = Board(listOf(seen, runs)).drop(ben, onto = "man")
        assertEquals(listOf("man", "runs"), board.cards.map { it.id })
        assertEquals("p_Ben", board.cards[0].personId)
        assertEquals("<Subject 1> runs.", BoardPrompt.words(board.cards[1], board))
        // Dropped anywhere else, someone already there stays as they are
        assertEquals(board, board.drop(ben.copy(id = "again")))
        // On something they can do, it's theirs
        assertEquals(listOf("man"), board.drop(ben.copy(id = "again"), onto = "runs").cards[1].by)
        val cat = Card("cat", "People", "Cat", kind = CardKind.PERSON, personId = "p_Cat")
        assertEquals(listOf("man", "cat"), board.drop(cat, onto = "runs").cards[1].by)
        // A place on an action goes to its own row
        assertEquals(3, board.drop(ready("Cosy kitchen"), onto = "runs").cards.size)
    }

    @Test
    fun clothesAndActionsDroppedOnSomeoneAreTheirs() {
        val board = Board(listOf(anna, ben))
            .drop(ready("Smart suit"), onto = "Ben").drop(ready("Laughs"), onto = "Ben").drop(ready("Laughs", "l2"), onto = "Anna")
            .drop(ready("Dances"), onto = "Anna")
        assertEquals(listOf("Anna", "Ben", "Smart suit", "Laughs", "Dances"), board.cards.map { it.id })
        assertEquals("<Subject 2> wears a tailored charcoal suit with an open-collared white shirt.", BoardPrompt.words(board.cards[2], board))
        // The same thing given to both is one thing they do together
        assertTrue(BoardPrompt.words(board.cards[3], board).startsWith("At the same moment, <Subject 1> and <Subject 2> laugh naturally"))
        assertTrue(BoardPrompt.words(board.cards[4], board).startsWith("<Subject 1> dances freely"))
        // Again for someone who does it already: a second time
        assertEquals(6, board.drop(ready("Laughs", "l3"), onto = "Ben").cards.size)
        // Moved to someone else
        assertEquals(listOf("Anna"), board.drop(board.cards[2], onto = "Anna").cards[2].by)
        // Two people share what takes two
        val hug = board.drop(ready("Big hug"), onto = "Ben").drop(ready("Big hug").copy(by = listOf("Ben")), onto = "Anna")
        assertEquals(listOf("Ben", "Anna"), hug.cards.last().by)
    }

    @Test
    fun differentActionsShareAMoment() {
        val waves = ready("Waves hello").copy(by = listOf("Ben"))
        val sips = ready("Sips a drink").copy(by = listOf("Anna"))
        val apart = BoardPrompt.write(Board(listOf(anna, ben, sips, waves)), BoardPrompt.Media())
        assertTrue(apart, apart.endsWith("Actions: <Subject 1> lifts a mug, takes a slow sip, then lowers it. <Subject 2> raises a hand and gives a friendly wave."))
        val together = BoardPrompt.write(Board(listOf(anna, ben, sips, waves.copy(alongside = true))), BoardPrompt.Media())
        assertTrue(together, together.endsWith("Actions: <Subject 1> lifts a mug, takes a slow sip, then lowers it, while at the same moment <Subject 2> raises a hand and gives a friendly wave."))
        // Nothing before it to go along with
        assertEquals("Actions: <Subject 1> raises a hand and gives a friendly wave.",
            BoardPrompt.write(Board(listOf(anna, waves.copy(by = emptyList(), alongside = true))), BoardPrompt.Media()).lines().last())
    }

    @Test
    fun anEditedPromptFollowsItsTags() {
        val own = OwnPrompt("<Subject 1> from <Picture 1> sits in <Picture 2> with <Picture 3>.", mapOf("a" to listOf("<Picture 1>"), "b" to listOf("<Picture 2>"), "c" to listOf("<Picture 3>")))
        assertEquals(own.text, own.with(own.tags + ("d" to listOf("<Picture 4>"))))
        assertEquals("<Subject 1> from <Picture 2> sits in <Picture 1> with.", own.with(mapOf("b" to listOf("<Picture 1>"), "a" to listOf("<Picture 2>"))))
        val board = Board(listOf(anna), own = own.copy(on = false))
        assertEquals(board, Board.fromJson(board.toJson().toString()))
    }

    @Test
    fun thingsAreTakenOffAPerson() {
        val board = Board(listOf(anna, ben, ready("Big hug"), ready("Laughs").copy(by = listOf("Ben"))))
        assertEquals(listOf("Big hug", "Laughs"), board.of(ben).map { it.id })
        assertEquals(listOf("Big hug"), board.of(anna).map { it.id })
        assertEquals(listOf("Anna", "Ben", "Big hug"), board.takeOff("Laughs", "Ben").cards.map { it.id })
        assertEquals(listOf("Anna"), board.takeOff("Big hug", "Ben").cards[2].by)
    }

    @Test
    fun savedPromptsStartingWithSheBecomeAnyones() {
        assertEquals("{S} spins round.", Card.fromSavedPrompt("a", "Actions", "Spin", "She spins round.").text)
        assertFalse(Card.fromSavedPrompt("b", "Camera", "Low", "Low angle.").hasDoers)
    }

    @Test
    fun readyMadeCardsAreSound() {
        assertEquals(Card.READY_MADE.size, Card.READY_MADE.map { it.id }.toSet().size)
        Card.READY_MADE.forEach { assertTrue(it.section in PromptSections.ALL) }
    }

    @Test
    fun clothesHaveARowOfTheirOwn() {
        val suit = ready("Smart suit").copy(by = listOf("Ben"))
        val board = Board(listOf(anna)).drop(ben).drop(suit)
        assertEquals(listOf("Anna", "Ben"), board.row(CardRow.WHO).map { it.id })
        assertEquals(listOf("Smart suit"), board.row(CardRow.WEAR).map { it.name })
        // Every section has a row, and what's worn is still said with the people
        PromptSections.ALL.forEach { section -> assertEquals(1, CardRow.entries.count { section in it.sections }) }
        assertTrue("<Subject 2> wears a tailored charcoal suit" in PromptSections.sections(BoardPrompt.write(board, BoardPrompt.Media()))["People"].orEmpty())
    }
}

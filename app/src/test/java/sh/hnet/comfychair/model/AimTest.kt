package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AimTest {
    private fun person(name: String, sex: Sex) = Card(name, "People", name, kind = CardKind.PERSON, personId = "p$name", sex = sex)
    private val bob = person("Bob", Sex.MALE)
    private val jim = person("Jim", Sex.MALE)
    private val anna = person("Anna Lee", Sex.FEMALE)
    private val all = listOf(jim, bob, anna)

    private fun card(words: String, by: Card? = bob, to: Card? = jim, section: String = "Actions") =
        Card("c", section, "x", if (section == "Dialogue") words else "{S} $words", by = listOfNotNull(by?.id), aimed = to != null, to = listOfNotNull(to?.id))
    private fun says(card: Card, people: List<Card> = all) = BoardPrompt.words(card, Board(people + card))

    @Test
    fun bobPatsJim() {
        val ready = Card.READY_MADE.first { it.name == "Pat on the back" }
        assertEquals("<Subject 2> gives <Subject 1> a friendly pat on the back.", says(ready.copy(by = listOf("Bob"), to = listOf("Jim"))))
        // However it was put
        val told = "<Subject 2> pats <Subject 1> on the back."
        listOf("pats someone on the back", "pats Jim on the back", "pats jim on the back", "pats him on the back", "pats on the back", "pats the other man on the back", "Bob pats Jim on the back")
            .forEach { assertEquals(it, told, says(card(it))) }
        // The name alone does, without a choice
        assertEquals(told, says(card("pats Jim on the back", to = null)))
        assertEquals("<Subject 2> puts an arm around <Subject 1>'s shoulders.", says(card("puts an arm around someone's shoulders")))
    }

    @Test
    fun othersAndLooseWords() {
        assertEquals("<Subject 2> kisses <Subject 3> on the cheek.", says(card("kisses her on the cheek", to = anna)))
        assertEquals("<Subject 2> strokes <Subject 3>'s hair.", says(card("strokes her hair", to = anna)))
        assertEquals("<Subject 2> hugs <Subject 3>.", says(card("hugs", to = anna)))
        assertEquals("<Subject 2> waves at <Subject 3>.", says(card("waves", to = anna)))
        assertEquals("<Subject 2> raises a hand and gives a wave, directed at <Subject 3>. Then stops.", says(card("raises a hand and gives a wave. Then stops.", to = anna)))
        assertEquals("<Subject 2> hugs <Subject 1> and <Subject 3>.", says(card("hugs someone").copy(to = listOf("Jim", "Anna Lee"))))
        assertEquals("<Subject 2> winks at <Subject 3>.", says(card("winks at Anna", to = null)))
    }

    @Test
    fun whatTakesTwo() {
        fun both(words: String) = says(Card("c", "Actions", "x", "{S} $words", by = listOf("Bob", "Anna Lee")))
        val told = mapOf(
            "hugs tightly" to "hugs <Subject 3> tightly.",
            "gives a big hug" to "gives <Subject 3> a big hug.",
            "opens {his} arms wide for a hug" to "opens his arms wide for a hug with <Subject 3>.",
            "leans in and kisses softly" to "leans in and kisses <Subject 3> softly.",
            "kisses her on the cheek" to "kisses <Subject 3> on the cheek.",
            "slow dances" to "slow dances with <Subject 3>.",
            "shakes hands" to "shakes hands with <Subject 3>."
        )
        told.forEach { (words, all) -> assertEquals("<Subject 2> $all", both(words)) }
        assertEquals("<Subject 2> and <Subject 3> hold hands with each other.", both("hold hands with each other"))
        // Each can do these alone
        listOf("waves", "hugs a pillow", "hugs {his} knees", "blows a kiss to the camera", "fights back tears", "hugs herself", "claps {his} hands").forEach { assertTrue(it, both(it).endsWith("does exactly the same.")) }
    }

    @Test
    fun namesThatAreWords() {
        val will = person("Will", Sex.MALE)
        assertEquals("<Subject 1> looks up, as it will rain.", says(card("looks up, as it will rain", by = will, to = null), listOf(will)))
        assertEquals("<Subject 1> looks at <Subject 2>.", says(card("looks at Will", by = bob, to = null), listOf(bob, will)))
        // A place, and what's said, keep theirs
        assertEquals("Jim's Diner at night.", says(Card("s", "Scene", "x", "Jim's Diner at night.")))
        assertTrue("Hello Jim" in says(card("Hello Jim", section = "Dialogue")))
    }

    @Test
    fun namedInTheWords() {
        // Nobody chosen: the words say who
        val told = Card("c", "Actions", "x", "{S} Bob pats Anna on the back", aimed = true)
        assertEquals("<Subject 2> pats <Subject 3> on the back.", says(told))
        assertEquals("<Subject 2> pats someone on the back.".replace("someone", "<Subject 1>"), says(told.copy(text = "{S} Bob pats someone on the back")))
        // Who somebody plays goes before their own name
        val cast = listOf(bob.copy(roles = listOf("Jim")), jim.copy(roles = listOf("Tom")))
        assertEquals("<Subject 2> hugs <Subject 1>.", says(card("hugs Jim", by = jim, to = null), cast))
    }

    @Test
    fun speechIsSaidToSomebody() {
        assertEquals("<Subject 2> (S1) says to <Subject 1> in a warm, natural voice: <d>[English] Hello.</d>", says(card("Hello.", section = "Dialogue")))
        assertEquals("<Subject 2> (S1) says in a warm, natural voice: <d>[English] Hello.</d>", says(card("Hello.", to = null, section = "Dialogue")))
    }

    @Test
    fun whoIsLeftToTheApp() {
        val pat = Card.READY_MADE.first { it.name == "Pat on the back" }
        val on = Board(listOf(bob, jim)).drop(pat, "Jim")
        assertEquals(listOf(bob), on.targetsOf(on.cards.last()))
        // Alone there's nobody to do it to
        val alone = Board(listOf(bob)).drop(pat)
        assertEquals("<Subject 1> gives someone a friendly pat on the back.", BoardPrompt.words(alone.cards.last(), alone))
        // Chosen only for who it's done to: somebody else does it
        val board = Board(listOf(jim, bob, pat.copy(to = listOf("Jim"))))
        assertEquals(listOf(bob), board.doersOf(board.cards.last()))
        // A face dropped on it once somebody does it
        val given = Board(all).drop(pat, "Bob").drop(anna, pat.id)
        assertEquals(listOf(bob) to listOf(anna), given.doersOf(given.cards.last()) to given.targetsOf(given.cards.last()))
        // Gone from the board
        val left = given.remove("Anna Lee")
        assertEquals(listOf(jim), left.targetsOf(left.cards.last()))
        assertEquals(emptyList<Card>(), Board(listOf(bob, jim)).let { it.targetsOf(Card.READY_MADE.first { c -> c.name == "Waves hello" }) })
    }

    @Test
    fun swappedAndSaved() {
        val kim = person("Kim", Sex.FEMALE)
        val pat = Card.READY_MADE.first { it.name == "Pat on the back" }.copy(by = listOf("Bob"), to = listOf("Jim"))
        assertEquals(pat, Card.fromJson(pat.toJson()))
        val board = Board(listOf(bob, jim, pat)).swapPerson("Jim", kim)
        assertEquals("Kim", board.targetsOf(board.cards.last()).single().name)
    }

    @Test
    fun surprisesAndLibraries() {
        val pat = Card.READY_MADE.first { it.name == "Pat on the back" }
        var n = 0
        val mix = Surprise(people = setOf("Bob", "Jim"), cards = setOf(pat.id), together = 2, count = 1).mixes(Board(), listOf(bob, jim), listOf(pat), kotlin.random.Random(1)) { "n${n++}" }.single().board
        val card = mix.cards.last()
        assertEquals(1, mix.doersOf(card).size)
        assertEquals(1, mix.targetsOf(card).size)
        // Given the styles already: only what came later
        val later = Card.withLater(emptyList(), 1)
        assertTrue(later.any { it.aimed } && later.none { it.section == "Style" })
        assertEquals(later, Card.withLater(later, 1))
        assertTrue("exactly that word" in Polish.question("Actions", "", "pats on the back", aimed = true))
        assertFalse("exactly that word" in Polish.question("Actions", "", "waves"))
    }

    @Test
    fun itReachesH3() {
        val media = BoardPrompt.Media(personPictures = mapOf("Jim" to listOf(1), "Bob" to listOf(2)))
        val prompt = BoardPrompt.write(Board(listOf(jim, bob, card("pats someone on the back"))), media)
        val sent = PromptSections.forModel(prompt)
        assertTrue(sent, "<Subject 2> pats <Subject 1> on the back." in sent)
        assertEquals(sent, PromptSections.forModel(PromptSections.fromModel(sent)!!))
        val filled = Details.merge(prompt, "SCENE | A room.\nACTION 1 | <Subject 2> steps in and pats <Subject 1> firmly on the back.")!!
        assertTrue(filled, "firmly on the back" in filled)
    }
}

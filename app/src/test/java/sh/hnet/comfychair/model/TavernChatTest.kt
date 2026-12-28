package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Test

class TavernChatTest {
    private fun told(text: String, mine: Boolean = false) =
        TavernChat.story(listOf(TavernChat.Message(if (mine) "Jon" else "Maya", mine, TavernChat.clean(text)), TavernChat.Message(if (mine) "Maya" else "Jon", !mine, "Ok")), "").substringBeforeLast("\n\n")

    @Test
    fun whatIsDoneAndWhatIsSaid() {
        assertEquals("Maya smiles at Jon. \"Hello there!\"", told("*smiles at you* Hello there!"))
        assertEquals("Maya: \"Hello there!\" Maya smiles at Jon.", told("Hello there! *smiles at you*"))
        assertEquals("Maya takes Jon's hand. \"Come with me.\" The door opens.", told("*She takes your hand.* \"Come with me.\" The door opens."))
        assertEquals("Maya: \"I really want this.\"", told("I *really* want this."))
        assertEquals("Maya: \"Just texting you.\"", told("Just texting you."))
        assertEquals("Maya smiles softly. \"Hi.\"", told("*Smiles softly* Hi."))
        assertEquals("The Orc grunts. \"Food?\"", TavernChat.story(listOf(TavernChat.Message("The Orc", false, "*grunts* Food?")), ""))
        assertEquals("Maya lächelt. \"Hallo du.\"", told("*lächelt* Hallo du."))
    }

    @Test
    fun theUserIsNamedToo() {
        assertEquals("Jon looks at Maya and Jon is cold. \"Hi\"", told("*I look at you and I'm cold* Hi", mine = true))
        assertEquals("Jon slowly pushes the door with their hand. \"Hi\"", told("*I slowly push the door with my hand* Hi", mine = true))
        assertEquals("Jon took Maya's hand, then Jon tries to run. \"Hi\"", told("*I took your hand, then I try to run* Hi", mine = true))
        val chat = listOf(TavernChat.Message("Maya", false, "*Jon waves at {{user}}* Hi Jon!"), TavernChat.Message("Jon", true, "Hey"))
        assertEquals("Bob waves at Bob. Maya: \"Hi Bob!\"\n\nBob: \"Hey\"", TavernChat.story(chat, "Bob"))
    }

    @Test
    fun whatIsNoPartOfItIsLeftOut() {
        assertEquals("Hello", TavernChat.clean("<think>She should\nsay hello</think>\n\nHello ((brb)) (OOC: wait)\n***\n```\nHP: 3\n```\n![x](http://a/b.png)"))
        assertEquals("Hello", TavernChat.clean("plan plan</think>Hello"))
        val json = """[{"user_name":"Jon","character_name":"Maya","chat_metadata":{}},{"name":"Maya","is_user":false,"mes":"Hi"},{"name":"Sys","is_system":true,"mes":"note"},{"name":"Jon","is_user":true,"mes":""},{"name":"Jon","is_user":true,"mes":"Yo"}]"""
        assertEquals(listOf(TavernChat.Message("Maya", false, "Hi"), TavernChat.Message("Jon", true, "Yo")), TavernChat.read(json))
        assertEquals("Jon", TavernChat.me(TavernChat.read(json)))
        assertEquals(emptyList<TavernChat.Message>(), TavernChat.read("{}"))
    }
}

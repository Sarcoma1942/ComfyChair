package sh.hnet.comfychair.model

import org.junit.Assert.assertEquals
import org.junit.Test

class NameOrderTest {
    @Test
    fun namesAreInTheOrderOfAnAlphabeticalList() {
        val names = listOf("Look 10", "zebra", "Élan", "Look 2", "apron", "Look", "Fur", "Big hug", " Coat")
        assertEquals(listOf("apron", "Big hug", " Coat", "Élan", "Fur", "Look", "Look 2", "Look 10", "zebra"), names.sortedWith(NameOrder()))
    }

    @Test
    fun theSameNamesKeepTheirOrder() {
        assertEquals(listOf("coat" to 1, "Coat" to 2, "coat" to 3), listOf("coat" to 1, "Coat" to 2, "coat" to 3).sortedWith(compareBy(NameOrder()) { it.first }))
        assertEquals(listOf("", "1", "007", "a"), listOf("a", "007", "", "1").sortedWith(NameOrder()))
    }
}

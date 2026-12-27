package sh.hnet.comfychair.model

import java.text.Collator

/** Names as in an alphabetical list: capitals and accents make no difference, and "Look 2" comes before "Look 10". */
class NameOrder : Comparator<String> {
    private val letters = Collator.getInstance().apply { strength = Collator.SECONDARY }
    private val pieces = Regex("\\d+|\\D+")

    override fun compare(a: String, b: String): Int {
        val one = pieces.findAll(a.trim()).map { it.value }.toList()
        val two = pieces.findAll(b.trim()).map { it.value }.toList()
        one.zip(two).forEach { (x, y) ->
            val order = if (x[0].isDigit() && y[0].isDigit()) compareNumbers(x, y) else letters.compare(x, y)
            if (order != 0) return order
        }
        return one.size.compareTo(two.size)
    }

    private fun compareNumbers(x: String, y: String): Int {
        val a = x.trimStart('0')
        val b = y.trimStart('0')
        return if (a.length != b.length) a.length.compareTo(b.length) else a.compareTo(b)
    }
}

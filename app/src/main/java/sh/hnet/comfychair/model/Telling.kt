package sh.hnet.comfychair.model

/**
 * How much the vision model writes about what it sees.
 *
 * @param thin Fewer words than this isn't what was asked for
 */
enum class Telling(val thin: Int) {
    SHORT(0),
    FULL(35),
    LONG(90),

    /** One thing from very near, in three paragraphs that each have their own job. Only for a picture. */
    CLOSE_UP(110);

    companion object {
        /** What was made before there was a choice gets the full one: a sentence or two was too little to be of use. */
        fun of(name: String?): Telling = entries.firstOrNull { it.name == name } ?: FULL

        private val measure = Regex(
            "\\b(?:paragraphs?|sentences?|bullet(?: point)?s?|\\d+ ?(?:words?|lines?)|abs[äa]tze?n?|s[äa]tze?n?|párrafos?|frases?|paragraphes?|phrases?|akapit\\w*|zda[nń]\\w*)\\b|段|句",
            RegexOption.IGNORE_CASE
        )

        /** Whether the user's own [words] say how much to write. The app then says nothing else about it. */
        fun saidIn(words: String): Boolean = measure.containsMatchIn(words)

        /** The number of words in [text]. */
        fun count(text: String): Int = text.split(Regex("\\s+")).count { word -> word.any(Char::isLetter) }

        /** [text] without the start of a sentence there was no more room for. */
        fun whole(text: String): String {
            val clean = text.trim()
            if (clean.isEmpty() || clean.last() in ".!?\")”") return clean
            val end = Regex("[.!?](?=\\s)").findAll(clean).lastOrNull()?.range?.last ?: return clean
            return clean.take(end + 1)
        }
    }
}

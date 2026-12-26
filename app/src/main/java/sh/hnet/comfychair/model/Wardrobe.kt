package sh.hnet.comfychair.model

import org.json.JSONObject

/**
 * What a person of the library has beside their photos: outfits and hairstyles, each a card that says what it looks
 * like, and how they sound.
 *
 * @param wearing The outfit they have on when they're put on a board, by its card's id; null: as in their photos
 * @param hairNow The same for their hair
 * @param voice How they sound, in words: "a deep, gravelly voice"
 * @param recording A recording of their voice, by its file name in the person's folder
 */
data class Wardrobe(
    val outfits: List<Card> = emptyList(),
    val hair: List<Card> = emptyList(),
    val wearing: String? = null,
    val hairNow: String? = null,
    val voice: String = "",
    val recording: String? = null
) {
    fun outfit(id: String?): Card? = outfits.firstOrNull { it.id == id }

    fun hairstyle(id: String?): Card? = hair.firstOrNull { it.id == id }

    /** [card] in the wardrobe, in the place of the one with its id or as a new one, and worn from now on if new. */
    fun with(card: Card, isHair: Boolean): Wardrobe {
        // "a red coat" is as good as "wears a red coat"
        val words = card.text.trim().removePrefix(Card.SUBJECT).trim()
        val said = if (Regex("^(?:wears?|has|have|is|are)\\b", RegexOption.IGNORE_CASE).containsMatchIn(words)) words else (if (isHair) "has " else "wears ") + words
        val clean = card.copy(
            text = if (Card.SUBJECT in words || words.isEmpty()) card.text else "${Card.SUBJECT} $said",
            by = emptyList(), seen = false, alongside = false, auto = false, inTurn = false
        )
        fun put(list: List<Card>) = if (list.any { it.id == clean.id }) list.map { if (it.id == clean.id) clean else it } else list + clean
        return if (isHair) copy(hair = put(hair), hairNow = if (hair.any { it.id == clean.id }) hairNow else clean.id)
        else copy(outfits = put(outfits), wearing = if (outfits.any { it.id == clean.id }) wearing else clean.id)
    }

    fun without(id: String): Wardrobe = copy(
        outfits = outfits.filterNot { it.id == id }, hair = hair.filterNot { it.id == id },
        wearing = wearing.takeUnless { it == id }, hairNow = hairNow.takeUnless { it == id }
    )

    fun toJson(): JSONObject = JSONObject().apply {
        if (outfits.isNotEmpty()) put("outfits", Card.listToJson(outfits))
        if (hair.isNotEmpty()) put("hair", Card.listToJson(hair))
        wearing?.let { put("wearing", it) }
        hairNow?.let { put("hairNow", it) }
        if (voice.isNotEmpty()) put("voice", voice)
        recording?.let { put("recording", it) }
    }

    companion object {
        /** Voices to start from; written in English, the language H3 follows best. */
        val VOICES = listOf(
            "a deep, gravelly voice", "a soft, gentle voice", "a bright, cheerful voice", "a low, husky voice",
            "a calm, clear voice", "a light, youthful voice", "a rough, booming voice", "a polished British accent"
        )

        fun fromJson(o: JSONObject?): Wardrobe = if (o == null) Wardrobe() else Wardrobe(
            outfits = Card.listFromJson(o.optJSONArray("outfits")),
            hair = Card.listFromJson(o.optJSONArray("hair")),
            wearing = o.optString("wearing").ifEmpty { null },
            hairNow = o.optString("hairNow").ifEmpty { null },
            voice = o.optString("voice"),
            recording = o.optString("recording").ifEmpty { null }
        )

        /** [voice] so that it can follow "says in": "gravelly" is "a gravelly voice". */
        fun spoken(voice: String): String {
            val words = voice.trim().trimEnd('.', ',', ' ').replace(Regex("\\s+"), " ").replaceFirst(Regex("^(?:in|with) ", RegexOption.IGNORE_CASE), "")
            if (words.isEmpty()) return ""
            val named = if (Regex("\\b(?:voice|accent|tone|whisper|drawl|growl)s?\\b", RegexOption.IGNORE_CASE).containsMatchIn(words)) words else "$words voice"
            val first = named.substringBefore(' ').lowercase()
            if (first in setOf("a", "an", "the", "his", "her", "their")) return named.replaceFirstChar { it.lowercase() }
            return (if (named.first().lowercase() in "aeiou") "an " else "a ") + named
        }
    }
}

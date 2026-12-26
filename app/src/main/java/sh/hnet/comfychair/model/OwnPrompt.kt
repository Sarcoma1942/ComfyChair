package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * A board's prompt as the user has edited it. The pictures, clips and people of the board still go with it.
 *
 * @param tags The tags each of them had when the [text] was last changed, by its id: the text follows them when they're
 * renumbered
 * @param on It's used instead of what the cards come to; off, it's only kept, to go on with later
 * @param before What it was before the details were filled in, to go back to; null when it was the cards' own
 * @param version Goes up when the text is changed by something other than typing
 */
data class OwnPrompt(
    val text: String,
    val tags: Map<String, List<String>> = emptyMap(),
    val on: Boolean = true,
    val before: String? = null,
    val version: Int = 0
) {
    /** The text with its tags as they are [now]. */
    fun with(now: Map<String, List<String>>): String = retag(text, tags, now)

    /** [typed] in its place, with its tags as they are [now]. */
    fun typed(typed: String, now: Map<String, List<String>>): OwnPrompt =
        OwnPrompt(typed, now, before = before?.let { retag(it, tags, now) }, version = version)

    fun toJson(): JSONObject = JSONObject().put("text", text).put("on", on).put("tags", JSONObject().apply {
        tags.forEach { (id, list) -> put(id, JSONArray(list)) }
    }).apply {
        before?.let { put("before", it) }
        if (version != 0) put("version", version)
    }

    companion object {
        fun fromJson(o: JSONObject?): OwnPrompt? {
            if (o == null) return null
            val tags = o.optJSONObject("tags")
            return OwnPrompt(
                text = o.optString("text"),
                tags = tags?.keys()?.asSequence()?.associateWith { id ->
                    tags.optJSONArray(id)?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
                }.orEmpty(),
                on = o.optBoolean("on", true),
                before = o.optString("before").ifEmpty { null },
                version = o.optInt("version")
            )
        }

        /**
         * [prompt] with each tag of [before] as it is in [after] for the same reference. The tags of a reference that is
         * gone, or of a kind it no longer has (a muted soundtrack), are taken out.
         */
        fun retag(prompt: String, before: Map<String, List<String>>, after: Map<String, List<String>>): String {
            val mapping = mutableMapOf<String, String>()
            before.forEach { (id, tags) ->
                tags.forEach { tag ->
                    val kind = tag.substringBefore(' ')
                    mapping[tag] = after[id]?.firstOrNull { it.substringBefore(' ') == kind }.orEmpty()
                }
            }
            if (mapping.all { (old, new) -> old == new }) return prompt
            var result = prompt
            // Through placeholders, so <Picture 3> -> <Picture 2> and <Picture 2> -> <Picture 1> don't run into each other
            val keys = mapping.keys.toList()
            keys.forEachIndexed { i, tag -> result = result.replace(tag, "\u0000$i\u0000") }
            keys.forEachIndexed { i, tag -> result = result.replace("\u0000$i\u0000", mapping.getValue(tag)) }
            return result.replace(Regex("[ \t]{2,}"), " ").replace(Regex("\\(\\s*\\)"), "").replace(Regex(" +([,.)])"), "$1")
        }
    }
}

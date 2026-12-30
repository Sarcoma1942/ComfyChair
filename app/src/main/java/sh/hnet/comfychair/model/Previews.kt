package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject

/** The whole clip made from a preview; [plain] once it's made without the server's upscaler, as that failed. */
data class FullClip(val id: String, val promptId: String? = null, val ready: Boolean = false, val error: String? = null, val plain: Boolean = false) {
    val making: Boolean get() = !ready && error == null
}

/** A tiny clip: the workflow number [source] of its set, with a seed of its own. */
data class Preview(
    val id: String,
    val source: Int,
    val seed: Long,
    val promptId: String? = null,
    val ready: Boolean = false,
    val error: String? = null,
    val full: FullClip? = null
) {
    val making: Boolean get() = !ready && error == null

    fun toJson(): JSONObject = JSONObject().put("id", id).put("source", source).put("seed", seed).put("job", promptId.orEmpty()).put("ready", ready).put("error", error.orEmpty()).apply {
        full?.let { put("full", JSONObject().put("id", it.id).put("job", it.promptId.orEmpty()).put("ready", it.ready).put("error", it.error.orEmpty()).put("plain", it.plain)) }
    }

    companion object {
        fun fromJson(o: JSONObject) = Preview(
            o.getString("id"), o.optInt("source"), o.optLong("seed"), o.optString("job").ifEmpty { null }, o.optBoolean("ready"), o.optString("error").ifEmpty { null },
            o.optJSONObject("full")?.let { f -> FullClip(f.getString("id"), f.optString("job").ifEmpty { null }, f.optBoolean("ready"), f.optString("error").ifEmpty { null }, f.optBoolean("plain")) }
        )
    }
}

/** Previews made of the same cards, or of the same mixes: [names] says what each of its workflows is. */
data class PreviewSet(
    val id: String, val title: String, val names: List<String>, val previews: List<Preview> = emptyList(),
    /** They're the same but for one thing, so each round of them has one seed */
    val compared: Boolean = false,
    /** The LoRA each of its workflows is there to try; null for the one without */
    val loras: List<LoraSelection?> = emptyList()
) {
    val busy: Boolean get() = previews.any { it.making }

    /** What the next [count] previews are of: the workflows in turn. */
    fun next(count: Int): List<Int> = List(count) { (previews.size + it) % names.size.coerceAtLeast(1) }

    /** How many come next when [count] at a time are wanted. */
    fun round(count: Int): Int = if (compared) names.size else count

    /** What the next previews are of, with their seeds: a whole round of those compared, else [count] with seeds of their own. */
    fun nextSeeded(count: Int, seed: () -> Long): List<Pair<Int, Long>> =
        if (!compared) next(count).map { it to seed() } else seed().let { one -> names.indices.map { it to one } }

    fun with(id: String, change: (Preview) -> Preview) = copy(previews = previews.map { if (it.id == id) change(it) else it })

    fun toJson(): JSONObject = JSONObject().put("id", id).put("title", title).put("names", JSONArray(names)).put("compared", compared)
        .put("loras", JSONArray().apply { loras.forEach { put(JSONObject().apply { it?.let { put("name", it.name).put("strength", it.strength.toDouble()) } }) } })
        .put("previews", JSONArray().apply { previews.forEach { put(it.toJson()) } })

    companion object {
        fun fromJson(o: JSONObject): PreviewSet {
            val names = o.getJSONArray("names")
            val previews = o.getJSONArray("previews")
            val loras = o.optJSONArray("loras") ?: JSONArray()
            return PreviewSet(
                o.getString("id"), o.optString("title"), (0 until names.length()).map(names::getString),
                (0 until previews.length()).map { Preview.fromJson(previews.getJSONObject(it)) }, o.optBoolean("compared"),
                (0 until loras.length()).map(loras::getJSONObject).map { l -> l.optString("name").ifEmpty { null }?.let { LoraSelection(it, l.optDouble("strength", 1.0).toFloat()) } }
            )
        }
    }
}

/**
 * How previews are made.
 *
 * @param megapixels No larger than this
 * @param redraw How much of H3's way a whole clip goes again
 * @param count How many at a time
 * @param goOn More are made when the last one is reached
 * @param across How many beside each other on the page
 */
data class PreviewChoice(val megapixels: Double = 0.1, val redraw: Double = 0.2, val count: Int = 6, val goOn: Boolean = true, val across: Int = 3) {
    fun toJson(): JSONObject = JSONObject().put("size", megapixels).put("redraw", redraw).put("count", count).put("goOn", goOn).put("across", across)

    companion object {
        val SIZES = listOf(0.05, 0.1, 0.2, 0.4)
        val REDRAWS = listOf(0.1, 0.2, 0.35)
        val ACROSS = listOf(2, 3, 4)
        val COUNTS = listOf(4, 6, 12)

        fun fromJson(o: JSONObject?): PreviewChoice = PreviewChoice().let { usual ->
            if (o == null) usual
            // "megapixels" is from before previews became smaller, and is left behind
            else PreviewChoice(
                o.optDouble("size", usual.megapixels), o.optDouble("redraw", usual.redraw), o.optInt("count", usual.count).coerceIn(1, 50),
                o.optBoolean("goOn", usual.goOn), o.optInt("across", usual.across).coerceIn(ACROSS.first(), ACROSS.last())
            )
        }
    }
}

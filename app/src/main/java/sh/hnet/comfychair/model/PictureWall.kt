package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * A picture of a wall: made in full straight away, by a job of its own. It's on its way until it has a [file].
 *
 * @param part The [WallPart] it's of
 * @param promptId Its job; null until that's sent
 * @param kept It's in the Gallery too
 * @param time When it was done
 */
data class WallPicture(
    val id: String,
    val part: String,
    val promptId: String? = null,
    val file: String? = null,
    val folder: String = "",
    val type: String = "output",
    val kept: Boolean = false,
    val time: Long = 0
) {
    val making: Boolean get() = file == null

    fun toJson(): JSONObject = JSONObject().put("id", id).put("part", part).put("job", promptId.orEmpty()).put("file", file.orEmpty())
        .put("folder", folder).put("type", type).put("kept", kept).put("time", time)

    companion object {
        fun fromJson(o: JSONObject, wall: String) = WallPicture(
            o.getString("id"), o.optString("part").ifEmpty { wall }, o.optString("job").ifEmpty { null }, o.optString("file").ifEmpty { null },
            o.optString("folder"), o.optString("type", "output"), o.optBoolean("kept"), o.optLong("time")
        )
    }
}

/** Where a prompt begins on a wall: the pictures from there on are of [prompt], until the next part. */
data class WallPart(val id: String, val prompt: String, val negative: String = "")

/** What a wall shows, from top to bottom. */
sealed interface WallRow {
    val id: String
    data class Head(val part: WallPart) : WallRow { override val id get() = "part-" + part.id }
    data class One(val picture: WallPicture) : WallRow { override val id get() = picture.id }
}

/**
 * Pictures that go on for as long as one scrolls, each with a seed of its own. A changed prompt goes on under the
 * pictures of the one before it, as another of the [parts]; there's always one, and what's made is of the last.
 */
data class PictureWall(val id: String, val parts: List<WallPart>, val pictures: List<WallPicture> = emptyList()) {
    val making: Int get() = pictures.count { it.making }
    /** The prompt that's being made */
    val prompt: String get() = parts.last().prompt

    /** Goes on with [part]. What was still on its way of the last one won't come any more, and parts without a picture go. */
    fun with(part: WallPart): PictureWall = copy(parts = parts + part, pictures = pictures.filter { !it.making }).tidy()

    /** Without the parts that have no pictures, but for the last. */
    fun tidy(): PictureWall {
        val used = pictures.mapTo(HashSet()) { it.part }
        return copy(parts = parts.filterIndexed { i, part -> i == parts.lastIndex || part.id in used })
    }

    fun rows(): List<WallRow> {
        val of = pictures.groupBy { it.part }
        return parts.flatMap { part -> listOf(WallRow.Head(part)) + of[part.id].orEmpty().map { WallRow.One(it) } }
    }

    fun toJson(): JSONObject = JSONObject().put("id", id)
        .put("parts", JSONArray(parts.map { JSONObject().put("id", it.id).put("prompt", it.prompt).put("negative", it.negative) }))
        .put("pictures", JSONArray(pictures.map { it.toJson() }))

    companion object {
        fun fromJson(o: JSONObject): PictureWall {
            val id = o.getString("id")
            // Up to build 314 a wall had one prompt
            val parts = o.optJSONArray("parts")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { WallPart(it.getString("id"), it.optString("prompt"), it.optString("negative")) } }
                ?.ifEmpty { null } ?: listOf(WallPart(id, o.optString("prompt")))
            val pictures = o.getJSONArray("pictures")
            return PictureWall(id, parts, (0 until pictures.length()).map { WallPicture.fromJson(pictures.getJSONObject(it), id) })
        }
    }
}

/** The jobs of a wall, made out of an image workflow that's ready to send. */
object WallGraph {
    /** The folder of the server's output the pictures go in; the Gallery leaves it out, but for those kept */
    const val FOLDER = "comfychair_wall"
    private val SEEDS = listOf("seed", "noise_seed")

    /**
     * [workflow] for the picture [id], with [seed] wherever it has one of its own. Null when it has none: every
     * picture would be the same.
     */
    fun job(workflow: String, id: String, seed: Long): String? {
        val root = JSONObject(workflow)
        val nodes = root.optJSONObject("nodes") ?: root
        val inputs = nodes.keys().asSequence().toList().mapNotNull { nodes.optJSONObject(it) }.mapNotNull { node -> node.optJSONObject("inputs")?.let { node to it } }
        var seeded = false
        for ((_, values) in inputs) for (name in SEEDS) {
            // A link takes its seed from another node, which has it here too
            val own = values.opt(name)
            if (own is Number || own is String && own.toLongOrNull() != null) {
                values.put(name, seed)
                seeded = true
            }
        }
        if (!seeded) return null
        // Pictures that are only shown would be gone once the server starts again
        if (inputs.none { (_, values) -> values.has("filename_prefix") }) {
            inputs.filter { (node, _) -> node.optString("class_type") == "PreviewImage" }.forEach { (node, values) ->
                node.put("class_type", "SaveImage")
                values.put("filename_prefix", "")
            }
        }
        for ((_, values) in inputs) if (values.opt("filename_prefix") is String) values.put("filename_prefix", "$FOLDER/$id")
        return root.toString()
    }
}

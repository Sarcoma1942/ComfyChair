package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * A picture of a wall: made in full straight away, by a job of its own. It's on its way until it has a [file].
 *
 * @param promptId Its job; null until that's sent
 * @param kept It's in the Gallery too
 * @param time When it was done
 */
data class WallPicture(
    val id: String,
    val promptId: String? = null,
    val file: String? = null,
    val folder: String = "",
    val type: String = "output",
    val kept: Boolean = false,
    val time: Long = 0
) {
    val making: Boolean get() = file == null

    fun toJson(): JSONObject = JSONObject().put("id", id).put("job", promptId.orEmpty()).put("file", file.orEmpty())
        .put("folder", folder).put("type", type).put("kept", kept).put("time", time)

    companion object {
        fun fromJson(o: JSONObject) = WallPicture(
            o.getString("id"), o.optString("job").ifEmpty { null }, o.optString("file").ifEmpty { null },
            o.optString("folder"), o.optString("type", "output"), o.optBoolean("kept"), o.optLong("time")
        )
    }
}

/** Pictures of one [prompt], each with a seed of its own, for as long as one goes on scrolling. */
data class PictureWall(val id: String, val prompt: String, val pictures: List<WallPicture> = emptyList()) {
    val making: Int get() = pictures.count { it.making }

    fun toJson(): JSONObject = JSONObject().put("id", id).put("prompt", prompt).put("pictures", JSONArray(pictures.map { it.toJson() }))

    companion object {
        fun fromJson(o: JSONObject): PictureWall {
            val pictures = o.getJSONArray("pictures")
            return PictureWall(o.getString("id"), o.optString("prompt"), (0 until pictures.length()).map { WallPicture.fromJson(pictures.getJSONObject(it)) })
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

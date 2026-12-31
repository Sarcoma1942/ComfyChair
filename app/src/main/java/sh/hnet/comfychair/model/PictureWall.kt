package sh.hnet.comfychair.model

import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt
import org.json.JSONArray
import org.json.JSONObject

/**
 * A picture of a wall, by a job of its own. It's on its way until it has a [file].
 *
 * @param part The [WallPart] it's of
 * @param promptId Its job; null until that's sent
 * @param kept It's in the Gallery too, once it's there in full
 * @param small Made small to be quick: the one in full is made from it, and takes its place
 * @param fullJob The job that does so; empty until it's sent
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
    val time: Long = 0,
    val small: Boolean = false,
    val seed: Long = 0,
    val fullJob: String? = null
) {
    val making: Boolean get() = file == null
    /** It's being made in full */
    val growing: Boolean get() = fullJob != null
    /** The job it waits for, once that's sent */
    val waitsFor: String? get() = (if (making) promptId else fullJob)?.ifEmpty { null }

    fun toJson(): JSONObject = JSONObject().put("id", id).put("part", part).put("job", promptId.orEmpty()).put("file", file.orEmpty())
        .put("folder", folder).put("type", type).put("kept", kept).put("time", time).apply { if (small) put("small", true).put("seed", seed).put("full", fullJob.orEmpty()) }

    companion object {
        fun fromJson(o: JSONObject, wall: String) = WallPicture(
            o.getString("id"), o.optString("part").ifEmpty { wall }, o.optString("job").ifEmpty { null }, o.optString("file").ifEmpty { null },
            o.optString("folder"), o.optString("type", "output"), o.optBoolean("kept"), o.optLong("time"),
            o.optBoolean("small"), o.optLong("seed"), o.optString("full").ifEmpty { null }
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
    /** Smaller by less than this, a picture isn't worth making twice */
    private const val WORTH = 1.25
    /** How much of the sampler's way is gone again for the one in full: more draws more anew and strays further */
    private const val REDRAW = 0.45
    /** Fewer steps than this leave the detail unfinished */
    private const val MIN_STEPS = 4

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

    /** The sampler that begins with an empty picture, that picture's node, and what turns the latents of it into one. */
    private class Start(val sampler: String, val empty: String, val vae: JSONArray)

    private fun start(nodes: JSONObject): Start? {
        val ids = nodes.keys().asSequence().toList().filter { nodes.optJSONObject(it)?.optJSONObject("inputs") != null }
        fun inputs(id: String) = nodes.getJSONObject(id).getJSONObject("inputs")
        for (sampler in ids) {
            val values = inputs(sampler)
            val empty = values.optJSONArray("latent_image")?.optString(0)?.takeIf { it in ids } ?: continue
            if (inputs(empty).number("width") == null || inputs(empty).number("height") == null) continue
            val decoders = ids.filter { nodes.getJSONObject(it).optString("class_type").startsWith("VAEDecode") && inputs(it).optJSONArray("vae") != null }
            val vae = decoders.firstOrNull { inputs(it).optJSONArray("samples")?.optString(0) == sampler } ?: decoders.firstOrNull() ?: return null
            return Start(sampler, empty, inputs(vae).getJSONArray("vae"))
        }
        return null
    }

    /**
     * As [job], but a picture of no more than [megapixels], straight from the first sampler: whatever makes it larger or
     * better after that is for the one in [full]. Null when the workflow isn't one this works with, or makes small ones anyway.
     */
    fun small(workflow: String, id: String, seed: Long, megapixels: Double): String? {
        val root = JSONObject(job(workflow, id, seed) ?: return null)
        val nodes = root.optJSONObject("nodes") ?: root
        val start = start(nodes) ?: return null
        val size = nodes.getJSONObject(start.empty).getJSONObject("inputs")
        val width = size.number("width") ?: return null
        val height = size.number("height") ?: return null
        val by = sqrt(megapixels * 1048576 / (width * height))
        if (by * by * WORTH > 1) return null
        fun side(of: Double) = (of * by / 16).roundToInt().coerceAtLeast(4) * 16
        size.put("width", side(width)).put("height", side(height))
        nodes.put("wall_picture", node("VAEDecode", JSONObject().put("samples", link(start.sampler)).put("vae", start.vae)))
        nodes.put("wall_save", node("SaveImage", JSONObject().put("images", link("wall_picture")).put("filename_prefix", "$FOLDER/$id")))
        prune(nodes, "wall_save")
        return root.toString()
    }

    /**
     * The job that makes the small picture [file] (in the wall's folder) in full, as [id]. The same seed at another size
     * would be another picture, so [workflow] goes on from this one made larger: only the last part of its first sampler's
     * way is gone again, and all that comes after is as ever.
     */
    fun full(workflow: String, file: String, id: String, seed: Long): String? {
        val root = JSONObject(job(workflow, id, seed) ?: return null)
        val nodes = root.optJSONObject("nodes") ?: root
        val start = start(nodes) ?: return null
        val size = nodes.getJSONObject(start.empty).getJSONObject("inputs")
        nodes.put("wall_small", node("LoadImage", JSONObject().put("image", "$FOLDER/$file [output]")))
        nodes.put("wall_large", node("ImageScale", JSONObject().put("image", link("wall_small")).put("upscale_method", "lanczos")
            .put("width", size.number("width")?.toInt()).put("height", size.number("height")?.toInt()).put("crop", "center")))
        nodes.put("wall_start", node("VAEEncode", JSONObject().put("pixels", link("wall_large")).put("vae", start.vae)))
        val sampler = nodes.getJSONObject(start.sampler).getJSONObject("inputs").put("latent_image", link("wall_start"))
        fun redone(steps: Double) = (steps * REDRAW).roundToInt().coerceAtLeast(MIN_STEPS)
        val steps = sampler.number("steps")
        val sigmas = sampler.optJSONArray("sigmas")
        when {
            // Its steps are those of the whole way, of which it does a part
            steps != null && sampler.has("start_at_step") -> {
                if ((sampler.number("end_at_step") ?: return null) < steps) return null
                val whole = maxOf(steps.toInt(), ceil(MIN_STEPS / REDRAW).toInt())
                sampler.put("steps", whole).put("start_at_step", whole - redone(whole.toDouble()))
            }
            steps != null && sampler.has("denoise") -> sampler.put("steps", redone(steps)).put("denoise", REDRAW)
            sigmas != null -> {
                val schedule = nodes.optJSONObject(sigmas.optString(0))
                val own = schedule?.optJSONObject("inputs")?.number("steps")
                if (schedule?.optString("class_type") == "BasicScheduler" && own != null) {
                    // In its own steps: a turbo workflow has too few to take a part of
                    nodes.put("wall_steps", node("BasicScheduler", JSONObject(schedule.getJSONObject("inputs").toString()).put("steps", redone(own)).put("denoise", REDRAW)))
                    sampler.put("sigmas", link("wall_steps"))
                } else {
                    nodes.put("wall_steps", node("SplitSigmasDenoise", JSONObject().put("sigmas", sigmas).put("denoise", REDRAW)))
                    sampler.put("sigmas", JSONArray().put("wall_steps").put(1))
                }
            }
            else -> return null
        }
        return root.toString()
    }

    /** Only what [end] needs is left. */
    private fun prune(nodes: JSONObject, end: String) {
        val needed = hashSetOf(end)
        val left = ArrayDeque(needed)
        while (left.isNotEmpty()) {
            val inputs = nodes.optJSONObject(left.removeLast())?.optJSONObject("inputs") ?: continue
            for (key in inputs.keys()) {
                val from = (inputs.opt(key) as? JSONArray)?.takeIf { it.length() == 2 }?.optString(0) ?: continue
                if (nodes.has(from) && needed.add(from)) left += from
            }
        }
        nodes.keys().asSequence().toList().filter { it !in needed }.forEach(nodes::remove)
    }

    private fun link(id: String): JSONArray = JSONArray().put(id).put(0)
    private fun node(type: String, inputs: JSONObject): JSONObject = JSONObject().put("class_type", type).put("inputs", inputs)
    /** A number, which a workflow may have as text */
    private fun JSONObject.number(name: String): Double? = when (val it = opt(name)) {
        is Number -> it.toDouble()
        is String -> it.toDoubleOrNull()
        else -> null
    }
}

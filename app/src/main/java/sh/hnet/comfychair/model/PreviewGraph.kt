package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * Tiny previews of an H3 clip, and the whole clip made from one of them. Both are shaped out of the same workflow, the
 * one that would have made the clip straight away.
 *
 * The same seed at another size is another clip, as the noise a clip starts from has its size. So a preview's latents are
 * kept on the server, and the whole clip is those made bigger, with only the last part of H3's steps done again: what
 * happens is there already and the detail is drawn anew. The sound is the preview's own.
 */
object PreviewGraph {
    private const val SCENE_NODE = "MiniMaxH3ReferenceToVideo"
    const val UPSCALE_NODE = "MiniMaxH3LatentUpscaleWithModel"
    const val UPSCALE_LOADER = "LatentUpscaleModelLoader"

    /** The folder of the server's output for the previews and their latents; the Gallery leaves it out */
    const val FOLDER = "comfychair_previews"
    /** What the whole clips are called in the Gallery, followed by their id */
    const val FULL_PREFIX = "ComfyChair_video_"
    /** Fewer steps than this leave the detail unfinished */
    private const val MIN_STEPS = 4

    fun previewName(id: String): String = "${id}_00001_.mp4"
    fun fullName(id: String): String = "$FULL_PREFIX${id}_00001_.mp4"

    /** The upscaler for H3's latents among the server's [files]: ComfyUI's own node takes the 3D one only. */
    fun upscaler(files: List<String>): String? = files.filter { name -> name.lowercase().let { "h3" in it && "3d" in it } }
        .minByOrNull { if (it.endsWith(".safetensors", ignoreCase = true)) 0 else 1 }

    /** [workflow] with [seed] for its noise. */
    fun withSeed(workflow: String, seed: Long): String {
        val root = JSONObject(workflow)
        val nodes = root.nodes()
        nodes.ids().filter { nodes.type(it) == "RandomNoise" }.forEach { nodes.inputs(it).put("noise_seed", seed) }
        return root.toString()
    }

    /** The seed of [workflow]'s noise. */
    fun seedOf(workflow: String): Long? = JSONObject(workflow).nodes().let { nodes ->
        nodes.ids().firstOrNull { nodes.type(it) == "RandomNoise" }?.let { (nodes.inputs(it).opt("noise_seed") as? Number ?: nodes.inputs(it).optString("noise_seed").toLongOrNull())?.toLong() }
    }

    /** The node of the job [workflow] that takes the time, to tell how far it is by. */
    fun samplerOf(workflow: String): String? = runCatching { parts(JSONObject(workflow).nodes())?.sampler }.getOrNull()

    /** The files a loader offers for [input], from what the server says about the node [type]. */
    fun files(info: String, type: String, input: String): List<String> = runCatching {
        val asked = JSONObject(info).getJSONObject(type).getJSONObject("input").getJSONObject("required").getJSONArray(input)
        // Either the names themselves, or a kind of input with its options
        val names = asked.optJSONArray(0) ?: asked.getJSONObject(1).getJSONArray("options")
        (0 until names.length()).map(names::getString)
    }.getOrDefault(emptyList())

    /** The nodes of a workflow that everything here hangs on */
    internal class Parts(val scene: String, val pictures: String, val sound: String, val sampler: String, val save: String)

    internal fun parts(nodes: JSONObject): Parts? {
        fun only(what: (String) -> Boolean) = nodes.ids().firstOrNull { what(nodes.type(it)) }
        // A whole clip's job may read the preview's own pictures too: those that were just made count
        fun madeBy(id: String) = nodes.inputs(id).optJSONArray("samples")?.optString(0)?.takeIf { nodes.type(it) == "SamplerCustomAdvanced" }
        val pictures = nodes.ids().firstOrNull { id -> nodes.type(id).let { it.startsWith("VAEDecode") && "Audio" !in it } && madeBy(id) != null } ?: return null
        val sampler = madeBy(pictures) ?: return null
        return Parts(
            only { it == SCENE_NODE } ?: return null, pictures, only { it.startsWith("VAEDecodeAudio") } ?: return null, sampler,
            only { it == "SaveVideo" } ?: return null
        )
    }

    /** Whether previews can be made with [workflow]. */
    fun works(workflow: String): Boolean = runCatching { parts(JSONObject(workflow).nodes()) != null }.getOrDefault(false)

    /**
     * The job for the preview [id]: the clip [workflow] makes, just as long but no larger than [megapixels], as H3 makes
     * it: not upscaled and not smoothed. Null when the workflow isn't one this works with.
     */
    fun preview(workflow: String, id: String, megapixels: Double): String? {
        val root = JSONObject(workflow)
        val nodes = root.nodes()
        val parts = parts(nodes) ?: return null
        val inputs = nodes.inputs(parts.scene)
        val width = inputs.opt("width") ?: return null
        val height = inputs.opt("height") ?: return null
        fun side(of: String) = node("ComfyMathExpression", JSONObject()
            .put("expression", "max(64, round($of * min(1, sqrt(c * 1048576 / (a * b))) / 32) * 32)")
            .put("values.a", width).put("values.b", height).put("values.c", megapixels))
        nodes.put("preview_width", side("a"))
        nodes.put("preview_height", side("b"))
        inputs.put("width", link("preview_width", 1)).put("height", link("preview_height", 1))

        nodes.put("preview_parts", node("LTXVSeparateAVLatent", JSONObject().put("av_latent", link(parts.sampler, 0))))
        listOf("v", "a").forEachIndexed { i, stream ->
            nodes.put("preview_keep_$stream", node("SaveLatent", JSONObject()
                .put("samples", link("preview_parts", i)).put("filename_prefix", "$FOLDER/${id}_$stream")))
        }
        nodes.put("preview_video", node("CreateVideo", JSONObject()
            .put("images", link(parts.pictures, 0)).put("audio", link(parts.sound, 0)).put("fps", FilmGraph.FPS)))
        nodes.inputs(parts.save).put("video", link("preview_video", 0)).put("filename_prefix", "$FOLDER/$id")
        prune(nodes, listOf(parts.save, "preview_keep_v", "preview_keep_a"))
        return root.toString()
    }

    /**
     * The job for the whole clip [id] from the preview [preview]: [workflow]'s own size, upscaling and frame rate.
     *
     * @param redraw How much of H3's way is gone again, 0 to 1: more draws more detail and strays further
     * @param upscaler The server's model that makes latents bigger; without one the preview's pictures are made bigger
     *   and read again, which takes longer
     */
    fun full(workflow: String, preview: String, id: String, redraw: Double, upscaler: String?): String? {
        val root = JSONObject(workflow)
        val nodes = root.nodes()
        val parts = parts(nodes) ?: return null
        val scene = nodes.inputs(parts.scene)
        val width = scene.opt("width") ?: return null
        val height = scene.opt("height") ?: return null
        val vae = nodes.inputs(parts.pictures).opt("vae") ?: return null
        listOf("v", "a").forEach { stream ->
            nodes.put("full_kept_$stream", node("LoadLatent", JSONObject().put("latent", "$FOLDER/${preview}_${stream}_00001_.latent [output]")))
        }
        val large = if (upscaler != null) {
            nodes.put("full_upscaler", node(UPSCALE_LOADER, JSONObject().put("model_name", upscaler)))
            nodes.put("full_larger", node(UPSCALE_NODE, JSONObject()
                .put("model", link("full_upscaler", 0)).put("samples", link("full_kept_v", 0)).put("width", width).put("height", height)))
            "full_larger"
        } else {
            nodes.put("full_pictures", node("VAEDecode", JSONObject().put("samples", link("full_kept_v", 0)).put("vae", vae)))
            nodes.put("full_larger", node("ImageScale", JSONObject()
                .put("image", link("full_pictures", 0)).put("upscale_method", "lanczos").put("width", width).put("height", height).put("crop", "disabled")))
            nodes.put("full_read", node("VAEEncode", JSONObject().put("pixels", link("full_larger", 0)).put("vae", vae)))
            "full_read"
        }
        nodes.put("full_start", node("LTXVConcatAVLatent", JSONObject().put("video_latent", link(large, 0)).put("audio_latent", link("full_kept_a", 0))))

        val sampler = nodes.inputs(parts.sampler).put("latent_image", link("full_start", 0))
        val sigmas = sampler.optJSONArray("sigmas") ?: return null
        val schedule = sigmas.optString(0)
        val steps = nodes.optJSONObject(schedule)?.takeIf { nodes.type(schedule) == "BasicScheduler" }?.optJSONObject("inputs")?.opt("steps") as? Number
        if (steps != null) {
            // Asked for in its own steps: a turbo workflow has too few to take a part of
            val redone = Math.round(steps.toInt() * redraw).toInt().coerceAtLeast(MIN_STEPS)
            nodes.put("full_steps", node("BasicScheduler", JSONObject(nodes.inputs(schedule).toString()).put("steps", redone).put("denoise", redraw)))
            sampler.put("sigmas", link("full_steps", 0))
        } else {
            nodes.put("full_steps", node("SplitSigmasDenoise", JSONObject().put("sigmas", sigmas).put("denoise", redraw)))
            sampler.put("sigmas", link("full_steps", 1))
        }
        nodes.inputs(parts.sound).put("samples", link("full_kept_a", 0))
        nodes.inputs(parts.save).put("filename_prefix", FULL_PREFIX + id)
        prune(nodes, listOf(parts.save))
        return root.toString()
    }

    /** Only what [ends] need is left. */
    internal fun prune(nodes: JSONObject, ends: List<String>) {
        val needed = HashSet(ends)
        val left = ArrayDeque(ends)
        while (left.isNotEmpty()) {
            val inputs = nodes.optJSONObject(left.removeLast())?.optJSONObject("inputs") ?: continue
            for (key in inputs.ids()) {
                val from = (inputs.opt(key) as? JSONArray)?.takeIf { it.length() == 2 }?.optString(0) ?: continue
                if (nodes.has(from) && needed.add(from)) left += from
            }
        }
        nodes.ids().filter { it !in needed }.forEach(nodes::remove)
    }

    internal fun link(id: String, out: Int): JSONArray = JSONArray().put(id).put(out)
    internal fun node(type: String, inputs: JSONObject): JSONObject = JSONObject().put("class_type", type).put("inputs", inputs)
    internal fun JSONObject.nodes(): JSONObject = optJSONObject("nodes") ?: this
    internal fun JSONObject.ids(): List<String> = keys().asSequence().toList()
    internal fun JSONObject.type(id: String): String = optJSONObject(id)?.optString("class_type").orEmpty()
    internal fun JSONObject.inputs(id: String): JSONObject = getJSONObject(id).getJSONObject("inputs")
}

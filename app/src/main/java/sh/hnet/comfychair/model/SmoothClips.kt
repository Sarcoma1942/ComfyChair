package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * The clips a job makes, smoothed in the job itself: twice the frames at twice the frame rate it would have had, so a
 * clip keeps its length and its sound. Done where the video is put together, last of all, so whatever else the job takes
 * from the clip's pictures (the end the next scene carries on from, the look at how it came out) stays as it was made.
 */
object SmoothClips {
    const val LOADER = "FrameInterpolationModelLoader"
    const val MODEL_INPUT = "model_name"
    private const val MODEL_ID = "smooth_model"
    /** The app's own files on the way to something (previews, the ends of scenes) are in folders named like this */
    private const val WORK_FOLDERS = "comfychair_"
    private const val STILLS = "ComfyChair-still"

    /** Whether [workflow] makes a clip to smooth. */
    fun any(workflow: String): Boolean = runCatching { clips(nodesOf(JSONObject(workflow))).isNotEmpty() }.getOrDefault(false)

    /** [workflow] with its clips smoothed by [model], a file of the server's; as it was when it makes none. */
    fun smooth(workflow: String, model: String): String {
        val root = JSONObject(workflow)
        val nodes = nodesOf(root)
        val clips = clips(nodes)
        if (clips.isEmpty()) return workflow
        nodes.put(MODEL_ID, node(LOADER, JSONObject().put(MODEL_INPUT, model)))
        for (id in clips) {
            val inputs = nodes.getJSONObject(id).getJSONObject("inputs")
            // Named after the clip's own node, by which a film knows whose scene it is
            nodes.put("${id}_smooth", node("FrameInterpolate", JSONObject()
                .put("interp_model", link(MODEL_ID)).put("images", inputs.get("images")).put("multiplier", 2)))
            inputs.put("images", link("${id}_smooth"))
            val fps = inputs.get("fps")
            if (fps is JSONArray) {
                nodes.put("${id}_smooth_fps", node("ComfyMathExpression", JSONObject().put("expression", "a * 2").put("values.a", fps)))
                inputs.put("fps", link("${id}_smooth_fps"))
            } else inputs.put("fps", number(fps)!! * 2)
        }
        return root.toString()
    }

    /** The nodes that put together a new clip which is saved. */
    private fun clips(nodes: JSONObject): List<String> = nodes.keys().asSequence().toList().mapNotNull { id ->
        val save = nodes.optJSONObject(id)?.takeIf { it.optString("class_type") == "SaveVideo" }?.optJSONObject("inputs") ?: return@mapNotNull null
        val name = save.optString("filename_prefix")
        if (name.startsWith(WORK_FOLDERS) || name.startsWith(STILLS)) return@mapNotNull null
        val clip = save.optJSONArray("video")?.optString(0) ?: return@mapNotNull null
        val made = nodes.optJSONObject(clip)?.takeIf { it.optString("class_type") == "CreateVideo" }?.optJSONObject("inputs") ?: return@mapNotNull null
        val fps = made.opt("fps")
        clip.takeIf { made.optJSONArray("images") != null && if (fps is JSONArray) !fromAVideo(nodes, fps) else number(fps) != null }
    }.distinct()

    /** Whether the frame rate [fps] is a finished video's own: that one is only worked on (upscaled, or smoothed already). */
    private fun fromAVideo(nodes: JSONObject, fps: JSONArray): Boolean {
        val seen = HashSet<String>()
        val left = ArrayDeque(listOf(fps.optString(0)))
        while (left.isNotEmpty()) {
            val id = left.removeLast()
            if (!seen.add(id)) continue
            val node = nodes.optJSONObject(id) ?: continue
            if (node.optString("class_type") == "GetVideoComponents") return true
            val inputs = node.optJSONObject("inputs") ?: continue
            inputs.keys().forEach { key -> (inputs.opt(key) as? JSONArray)?.takeIf { it.length() == 2 }?.let { left += it.optString(0) } }
        }
        return false
    }

    private fun number(value: Any?): Double? = (value as? Number)?.toDouble() ?: (value as? String)?.toDoubleOrNull()
    private fun nodesOf(root: JSONObject): JSONObject = root.optJSONObject("nodes") ?: root
    private fun link(id: String): JSONArray = JSONArray().put(id).put(0)
    private fun node(type: String, inputs: JSONObject): JSONObject = JSONObject().put("class_type", type).put("inputs", inputs)
}

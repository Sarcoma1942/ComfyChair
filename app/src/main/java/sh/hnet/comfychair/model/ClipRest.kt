package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * A rest for the graphics card before each full size MiniMax clip. It's part of the job, so the server takes it by
 * itself: between the clips in its queue, between the scenes of a film, and with the phone asleep.
 *
 * ComfyUI has no node of its own that waits, but the usual node packs do; see [NODES].
 */
object ClipRest {
    /** The nodes that wait and then hand on whatever they were given, the likeliest to be there first */
    val NODES = listOf("Sleep", "ImpactSleep")
    /** Seconds to choose from; 0 is no rest */
    val CHOICES = listOf(0, 5, 10, 15, 20, 30, 45, 60)
    const val DEFAULT = 10
    private const val SAMPLER = "SamplerCustomAdvanced"
    private const val GUIDER = "guider"
    /** The stills are made the same way, but are one picture */
    private const val STILLS = "ComfyChair-still"

    /** How a server's waiting node is used. [minutes] is set when its seconds end at a minute. */
    data class Waiter(val type: String, val input: String, val seconds: String, val minutes: String?)

    /** The waiting node [type] by what the server says of it; null when it isn't there, or works in another way. */
    fun waiter(info: String, type: String): Waiter? = runCatching {
        val asked = JSONObject(info).optJSONObject(type)?.optJSONObject("input")?.optJSONObject("required") ?: return null
        fun kind(name: String) = asked.optJSONArray(name)?.opt(0) as? String
        val names = asked.keys().asSequence().toList()
        val seconds = listOf("seconds", "delay").firstOrNull { kind(it) == "FLOAT" } ?: return null
        val minutes = "minutes".takeIf { kind(it) == "INT" }
        // Anything else it must have would be missing
        val input = (names - seconds - listOfNotNull(minutes).toSet()).singleOrNull()?.takeIf { kind(it) == "*" } ?: return null
        Waiter(type, input, seconds, minutes)
    }.getOrNull()

    /** Whether [workflow] makes a clip to rest before. */
    fun any(workflow: String): Boolean = runCatching { samplers(nodesOf(JSONObject(workflow))).isNotEmpty() }.getOrDefault(false)

    /** [workflow] with a rest of [seconds] before each of its clips. */
    fun add(workflow: String, waiter: Waiter, seconds: Int): String {
        val root = JSONObject(workflow)
        val nodes = nodesOf(root)
        val samplers = samplers(nodes)
        if (samplers.isEmpty() || seconds <= 0) return workflow
        val told = samplers.associateWith { told(nodes, it) }
        for (id in samplers) {
            val inputs = nodes.getJSONObject(id).getJSONObject("inputs")
            // ComfyUI skips a node it has run with the same inputs before, and with it the rest. So the time has a tiny
            // part that goes by all that makes the clip: another clip, another rest; the same again is skipped as a whole.
            val part = (told.getValue(id).hashCode().toLong() and 0xffffffffL) % 900_000 / 1_000_000.0
            val wait = JSONObject().put(waiter.input, inputs.get(GUIDER))
            if (waiter.minutes != null) wait.put(waiter.minutes, seconds / 60).put(waiter.seconds, seconds % 60 + part)
            else wait.put(waiter.seconds, seconds + part)
            // Named after the clip's own node, by which a film knows whose scene it is
            nodes.put("${id}_rest", JSONObject().put("class_type", waiter.type).put("inputs", wait))
            inputs.put(GUIDER, JSONArray().put("${id}_rest").put(0))
        }
        return root.toString()
    }

    /** The nodes that do the work of each clip that's saved, other than the tiny previews and the stills. */
    private fun samplers(nodes: JSONObject): List<String> {
        val ids = nodes.keys().asSequence().toList()
        if (ids.none { type(nodes, it).startsWith("MiniMaxH3") }) return emptyList()
        val needed = HashSet<String>()
        val left = ArrayDeque(ids.filter { id ->
            val name = nodes.optJSONObject(id)?.optJSONObject("inputs")?.optString("filename_prefix").orEmpty()
            type(nodes, id) == "SaveVideo" && !name.startsWith(PreviewGraph.FOLDER) && !name.startsWith(STILLS)
        })
        while (left.isNotEmpty()) {
            val id = left.removeLast()
            if (needed.add(id)) nodes.optJSONObject(id)?.optJSONObject("inputs")?.let { inputs -> left += inputs.keys().asSequence().mapNotNull { from(inputs.opt(it)) } }
        }
        return ids.filter { it in needed && type(nodes, it) == SAMPLER && from(nodes.getJSONObject(it).optJSONObject("inputs")?.opt(GUIDER)) != null }
    }

    /** All that the node [id] comes from, whatever the nodes are called. */
    private fun told(nodes: JSONObject, id: String, known: MutableMap<String, String> = HashMap()): String = known.getOrPut(id) {
        val inputs = nodes.optJSONObject(id)?.optJSONObject("inputs") ?: JSONObject()
        val all = inputs.keys().asSequence().toList().sorted().joinToString(",") { key ->
            val value = inputs.opt(key)
            key + "=" + (from(value)?.let { told(nodes, it, known).hashCode().toString() + ":" + (value as JSONArray).opt(1) } ?: value.toString())
        }
        type(nodes, id) + "(" + all + ")"
    }

    private fun from(value: Any?): String? = (value as? JSONArray)?.takeIf { it.length() == 2 }?.optString(0)
    private fun type(nodes: JSONObject, id: String): String = nodes.optJSONObject(id)?.optString("class_type").orEmpty()
    private fun nodesOf(root: JSONObject): JSONObject = root.optJSONObject("nodes") ?: root
}

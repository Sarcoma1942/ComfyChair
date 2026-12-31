package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * How far a storyboard's job on the server is, from what the server says about its nodes, and how long the rest of it
 * takes, going by how long each node took before ([times]).
 *
 * @param seconds How long each clip is to be, by its take: a longer one takes longer to make
 * @param times How long nodes take for each second of a clip, by [key]; kept up to date here
 * @param single The job makes a single clip, which goes by this name; [seconds] then has how much there's to make of it
 */
class JobClock(graph: JSONObject, private val seconds: Map<String, Number>, private val times: MutableMap<String, Double>, private val single: String? = null) {
    private class Node(val type: String, val from: List<String>, val scene: String)

    private val nodes: Map<String, Node> = graph.keys().asSequence().mapNotNull { id ->
        val node = graph.optJSONObject(id) ?: return@mapNotNull null
        val inputs = node.optJSONObject("inputs") ?: JSONObject()
        val from = inputs.keys().asSequence().mapNotNull { (inputs.opt(it) as? JSONArray)?.takeIf { link -> link.length() == 2 }?.optString(0) }.filter(graph::has).toList()
        id to Node(node.optString("class_type"), from, prefix.find(id)?.value.orEmpty())
    }.toMap()

    /** The nodes' prefix of each take's scene, in the order they're made */
    private val scenes: Map<String, String> = if (single != null) mapOf(single to "") else nodes.entries.filter { it.value.type == "SaveVideo" }.mapNotNull { (id, node) ->
        graph.getJSONObject(id).optJSONObject("inputs")?.optString("filename_prefix").orEmpty().takeIf { it.startsWith(FilmGraph.CLIP_PREFIX) }?.let { it.removePrefix(FilmGraph.CLIP_PREFIX) to node.scene }
    }.sortedBy { (_, scene) -> scene.filter(Char::isDigit).toIntOrNull() ?: 0 }.toMap()

    val takes: Set<String> get() = scenes.keys

    /** Whether anything has been heard of it yet */
    val heard: Boolean get() = current != null || done.isNotEmpty()

    private val done = HashSet<String>()
    /** There before the job began: no part of how far it is */
    private val before = HashSet<String>()
    private var current: String? = null
    private var began = 0L
    /** It was seen to begin, and nothing was missed since */
    private var whole = false
    private var steps = 0
    /** The first and the last step that was heard of, and when */
    private var first: Pair<Int, Long>? = null
    private var last: Pair<Int, Long>? = null

    /** These are there already, from before. */
    fun cached(ids: Collection<String>) {
        done += ids.filter(nodes::containsKey)
        if (single != null) before += ids
    }

    /** The server is at the node [id] now, and has just begun it if that was [seen]; null when it's through with all of them. */
    fun at(id: String?, now: Long, seen: Boolean = true) {
        // What's made while it runs is named after the node it's from
        val node = id?.let { if (it in nodes) it else it.substringBefore('.') }
        if (node == current || (node != null && node !in nodes)) return
        current?.let { before ->
            if (whole) times[key(before)] = (now - began) / 1000.0 / length(before)
            done += before
        }
        whole = seen
        current = node
        began = now
        steps = 0
        first = null
        last = null
        if (node != null) finish(node)
    }

    /** All that [id] needs is there, and so are the scenes before its own once that is being made. */
    private fun finish(id: String) {
        val scene = nodes.getValue(id).scene
        val needed = HashSet<String>()
        val left = ArrayDeque(listOf(id))
        while (left.isNotEmpty()) nodes.getValue(left.removeLast()).from.forEach { if (needed.add(it)) left += it }
        done += needed
        // The small things of a later scene may well come first
        val begun = scene.isEmpty() || (needed + id).any { nodes.getValue(it).scene == scene && weight(it) >= 100 }
        if (begun) scenes.values.takeWhile { it != scene }.toSet().let { before -> nodes.filterTo(HashMap()) { it.value.scene in before }.keys.let(done::addAll) }
        done -= id
    }

    /** The node [id] is at [value] of [max] steps. */
    fun step(id: String?, value: Int, max: Int, now: Long) {
        if (max <= 0) return
        if (id != null) at(id, now, seen = false)
        if (current == null || (id != null && id.substringBefore('.') != current && id != current)) return
        // It counts from the start again: another round
        if (last?.let { value < it.first } == true) first = null
        steps = max
        if (first == null) first = value to now
        last = value to now
    }

    /** Something may have been missed: how long the node takes that it's at can't be told any more. */
    fun lost() {
        whole = false
    }

    private fun length(id: String): Double = if (single != null) {
        // What's loaded and read first is the same for every clip
        if (weight(id) >= 8) seconds[single]?.toDouble() ?: 1.0 else 1.0
    } else nodes.getValue(id).scene.let { scene -> scenes.entries.firstOrNull { it.value == scene }?.let { seconds[it.key] } }?.toDouble() ?: 1.0

    private fun key(id: String): String = if (single != null) nodes.getValue(id).type + "@" + id else nodes.getValue(id).let { it.type + if (it.scene.isEmpty()) "" else ":" + id.removePrefix(it.scene) }

    /** How long a step takes at the moment, in seconds; null until two were heard of */
    private fun pace(): Double? {
        val a = first ?: return null
        val b = last ?: return null
        return if (b.first > a.first && b.second > a.second) (b.second - a.second) / 1000.0 / (b.first - a.first) else null
    }

    /** How long the node [id] takes in all; null when that isn't known. */
    private fun takes(id: String, now: Long): Double? {
        if (id == current) pace()?.let { pace ->
            val (step, at) = first!!
            return (if (whole) (at - began) / 1000.0 + (steps - step) * pace else steps * pace).coerceAtLeast((now - began) / 1000.0)
        }
        // The same node of a scene that's being made tells as well, before it's through
        val at = current
        if (at != null && at != id && key(at) == key(id)) pace()?.let { return it * steps / length(at) * length(id) }
        return times[key(id)]?.let { it * length(id) }
    }

    /** What the node [id] counts for beside the others while nobody knows how long it takes */
    private fun weight(id: String): Double = nodes.getValue(id).type.let { type ->
        when {
            type.startsWith("KSampler") && "Select" !in type || type.startsWith("SamplerCustom") -> 100.0
            "Decode" in type || "Upscale" in type && "Loader" !in type || "RIFE" in type || "VFI" in type || "Interpol" in type && "Loader" !in type -> 8.0
            "Loader" in type || "Encode" in type || type.startsWith("MiniMaxH3") -> 2.0
            else -> 0.1
        }
    }

    /** How much of the node the server is at is done, 0 to 1. */
    private fun part(id: String, now: Long): Double {
        val gone = (now - began) / 1000.0
        val (step, at) = last ?: return takes(id, now)?.let { if (it > 0) (gone / it).coerceIn(0.0, 0.95) else 0.0 } ?: 0.0
        val pace = pace() ?: return step.toDouble() / steps
        // Between two steps it goes on too
        return ((step + ((now - at) / 1000.0 / pace).coerceIn(0.0, 0.95)) / steps).coerceAtMost(1.0)
    }

    /** Each node of [ids] with how long it takes; what isn't known is guessed from what is. Null when nothing is. */
    private fun lengths(ids: List<String>, now: Long): Map<String, Double>? {
        val known = ids.associateWith { takes(it, now) }
        val heavy = known.entries.filter { weight(it.key) >= 100 }
        // Without the one that takes nearly all of the time there's nothing to go by
        if (heavy.any { it.value == null } || known.values.all { it == null }) return null
        val each = heavy.sumOf { it.value!! } / heavy.sumOf { weight(it.key) }.coerceAtLeast(100.0)
        return known.mapValues { (id, value) -> value ?: (weight(id) * each) }
    }

    private fun of(take: String): List<String> = scenes[take]?.let { scene -> nodes.filter { it.value.scene == scene }.keys.toList() }.orEmpty()

    /** How much of the clip [take] is done, 0 to 1; null while nothing is known. */
    fun done(take: String, now: Long): Float? {
        if (!heard) return null
        val ids = of(take).filter { it !in before }.ifEmpty { return null }
        val lengths = lengths(ids, now) ?: ids.associateWith(::weight)
        val all = lengths.values.sum()
        val there = ids.sumOf { id -> if (id == current) lengths.getValue(id) * part(id, now) else if (id in done) lengths.getValue(id) else 0.0 }
        return if (all > 0) (there / all).toFloat().coerceIn(0f, 0.99f) else null
    }

    private fun left(ids: List<String>, now: Long): Double? = lengths(ids, now)?.entries?.sumOf { (id, length) ->
        if (id == current) length * (1 - part(id, now)) else if (id in done) 0.0 else length
    }

    /** How many seconds it takes until the clips [wanted] of it are made and the job is over; null while that isn't known. */
    fun left(wanted: Collection<String>, now: Long): Double? {
        val clips = wanted.filter { it in scenes }.map { left(of(it), now) ?: return null }
        if (single != null) return clips.sum()
        // The looks at the clips, after all of them
        val after = nodes.filter { it.value.scene.isEmpty() }.keys.filter { it !in done }.sumOf { id -> (times[key(id)] ?: 0.0) * if (id == current) 1 - part(id, now) else 1.0 }
        return clips.sum() + after
    }

    private companion object {
        val prefix = Regex("^s\\d+_")
    }
}

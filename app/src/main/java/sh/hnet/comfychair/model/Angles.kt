package sh.hnet.comfychair.model

import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import org.json.JSONArray
import org.json.JSONObject

/** What sort of angle it is, for finding one among so many. */
enum class AngleGroup { DISTANCE, AROUND, HEIGHT, SPECIAL }

/**
 * Where the same moment is seen from; [seen] is how H3 is told, with %s for who or what it's of. The first ones are what
 * one gets by asking for a number of angles. Naming a thing puts it there: "hands and clothes" gave everyone gloves.
 *
 * @param shown Whether who it's of is in the picture
 */
enum class Angle(val group: AngleGroup, val seen: String, val shown: Boolean = true) {
    WIDE(AngleGroup.DISTANCE, "a wide shot from the front, showing %s from head to toe with the whole place around"),
    CLOSE(AngleGroup.DISTANCE, "a close-up from the front, the face and shoulders of %s filling the frame"),
    SIDE(AngleGroup.AROUND, "a medium shot from directly beside %s, seen in full profile"),
    LOW(AngleGroup.HEIGHT, "a low-angle shot from close to the ground, looking up at %s"),
    BEHIND(AngleGroup.AROUND, "a medium shot from directly behind %s, showing the back and the place ahead"),
    HIGH(AngleGroup.HEIGHT, "a high-angle shot from well above, looking down at %s"),
    CORNER(AngleGroup.AROUND, "a medium shot from the front corner, %s turned three-quarters to the camera"),
    FAR(AngleGroup.DISTANCE, "an extreme wide shot from far away, %s small in the whole place"),
    OVERHEAD(AngleGroup.HEIGHT, "a top-down shot from straight overhead, looking directly down on %s"),
    DETAIL(AngleGroup.DISTANCE, "an extreme close-up of the hands of %s, showing fine detail"),
    HALF(AngleGroup.DISTANCE, "a medium shot from the front, showing %s from the waist up"),
    SHOULDER(AngleGroup.AROUND, "an over-the-shoulder shot from close behind %s, one shoulder large at the edge of the frame and the place ahead beyond it"),
    TILT(AngleGroup.SPECIAL, "a Dutch angle from the front, the camera tilted to one side so that the horizon slants behind %s"),
    THROUGH(AngleGroup.SPECIAL, "a medium shot of %s seen past something close to the camera that is part of the place, large and blurred at the edges of the frame"),
    DRONE(AngleGroup.HEIGHT, "an aerial shot from high in the air at a slant, %s small below with the surroundings spread out"),
    FACE(AngleGroup.DISTANCE, "an extreme close-up from the front, the eyes, nose and mouth of %s filling the whole frame"),
    OTHER_SIDE(AngleGroup.AROUND, "a medium shot from the opposite side of %s, seen in full profile facing the other way"),
    BACK_CORNER(AngleGroup.AROUND, "a medium shot from the back corner, %s turned three-quarters away from the camera"),
    GROUND(AngleGroup.HEIGHT, "a worm's-eye view with the camera lying on the ground and pointing steeply up, %s towering over it"),
    HIP(AngleGroup.HEIGHT, "a medium shot from the front with the camera at hip height, level with the ground, %s standing tall in the frame"),
    FEET(AngleGroup.DISTANCE, "a close-up at ground level of the feet of %s and the ground around them"),
    EYES(AngleGroup.SPECIAL, "a point-of-view shot through the eyes of %s, showing only the place ahead as it is seen from there", shown = false),
    REFLECTION(AngleGroup.SPECIAL, "a shot of %s as a reflection in a mirror, window or water that is part of the place"),
    FISHEYE(AngleGroup.SPECIAL, "a close shot from the front through a fisheye lens, %s large in the middle and the place curving around"),
    LONG_LENS(AngleGroup.SPECIAL, "a telephoto shot from a long way off through a long lens, %s sharp and the place behind soft and pressed close");

    companion object {
        fun of(name: String): Angle? = entries.firstOrNull { it.name == name }
    }
}

/** Which angles a clip is to go through, how long it stays at each, and whether one is to hear it too. */
data class AngleChoice(val angles: List<Angle> = Angle.entries.take(6), val seconds: Double = 1.5, val sound: Boolean = false) {
    /** What there's room for: H3 was trained on clips of up to 15 seconds */
    val each: Double get() = longest(angles.size).let { most -> if (seconds <= most) seconds else most }

    /** The clip's length, one H3 can make. */
    val frames: Int get() {
        val wanted = ceil(angles.size * each * ClipLength.H3_FPS).toInt().coerceIn(SHORTEST, LONGEST)
        return SHORTEST + ceil((wanted - SHORTEST) / STEP.toDouble()).toInt() * STEP
    }

    /** There's no room in a clip for more. */
    val full: Boolean get() = angles.size >= MOST

    /** In the order they have here, whichever was chosen first. */
    fun toggled(angle: Angle): AngleChoice = if (full && angle !in angles) this else copy(angles = Angle.entries.filter { (it in angles) != (it == angle) })

    fun toJson(): JSONObject = JSONObject().put("angles", JSONArray(angles.map { it.name })).put("seconds", seconds).put("sound", sound)

    companion object {
        private const val SHORTEST = 124
        private const val LONGEST = 362
        private const val STEP = 17
        /** More would have to go by too quickly */
        const val MOST = 10
        val COUNTS = listOf(4, 6, 8, MOST)
        val SECONDS = listOf(1.0, 1.5, 2.0, 3.0)

        fun fits(seconds: Double, angles: Int): Boolean = seconds * angles * ClipLength.H3_FPS <= LONGEST
        /** The longest that so many angles can have each */
        fun longest(angles: Int): Double = SECONDS.lastOrNull { fits(it, angles) } ?: SECONDS.first()

        fun fromJson(o: JSONObject?): AngleChoice {
            val usual = AngleChoice()
            val names = o?.optJSONArray("angles") ?: return usual
            return AngleChoice((0 until names.length()).mapNotNull { Angle.of(names.optString(it)) }, o.optDouble("seconds", usual.seconds).takeIf { it in SECONDS } ?: usual.seconds, o.optBoolean("sound"))
        }
    }
}

/** A picture out of the clip: its frame number [frame]. It's on the server once it has a [file]. */
data class AnglePicture(
    val id: String, val angle: Angle, val frame: Int, val file: String? = null, val folder: String = "", val type: String = "output", val kept: Boolean = false, val time: Long = 0
) {
    val ready: Boolean get() = file != null

    fun toJson(): JSONObject = JSONObject().put("id", id).put("angle", angle.name).put("frame", frame).put("file", file.orEmpty()).put("folder", folder).put("type", type).put("kept", kept).put("time", time)

    companion object {
        fun fromJson(o: JSONObject) = AnglePicture(
            o.getString("id"), Angle.of(o.optString("angle")) ?: Angle.WIDE, o.optInt("frame"), o.optString("file").ifEmpty { null }, o.optString("folder"), o.optString("type", "output"),
            o.optBoolean("kept"), o.optLong("time")
        )
    }
}

/**
 * One clip that goes from angle to angle, and the pictures taken out of it. First the clip is made, then the phone looks
 * for the sharpest moment of each angle, and then the server saves those as they were before they became a video.
 *
 * @param job What's on the server now: the clip, or its pictures once there's a [clip]
 * @param clip The clip is here
 * @param looked The pictures were looked for in it
 * @param found How many angles there were
 * @param scene What all takes of the same scene have in common
 */
data class AngleSet(
    val id: String, val title: String, val choice: AngleChoice, val seed: Long, val job: String? = null, val clip: Boolean = false, val looked: Boolean = false,
    val pictures: List<AnglePicture> = emptyList(), val error: String? = null, val found: Int = 0, val scene: String = id
) {
    val done: Boolean get() = looked && pictures.all { it.ready }
    val busy: Boolean get() = !done && error == null

    fun toJson(): JSONObject = JSONObject().put("id", id).put("title", title).put("choice", choice.toJson()).put("seed", seed).put("job", job.orEmpty())
        .put("clip", clip).put("looked", looked).put("pictures", JSONArray(pictures.map { it.toJson() })).put("error", error.orEmpty()).put("found", found).put("scene", scene)

    companion object {
        fun fromJson(o: JSONObject): AngleSet {
            val pictures = o.optJSONArray("pictures") ?: JSONArray()
            return AngleSet(
                o.getString("id"), o.optString("title"), AngleChoice.fromJson(o.optJSONObject("choice")), o.optLong("seed"), o.optString("job").ifEmpty { null },
                o.optBoolean("clip"), o.optBoolean("looked"), (0 until pictures.length()).map { AnglePicture.fromJson(pictures.getJSONObject(it)) }, o.optString("error").ifEmpty { null }, o.optInt("found"),
                // Older ones only have their name in common
                o.optString("scene").ifEmpty { "old:" + o.optString("title") }
            )
        }
    }
}

/** The prompt of a clip that goes from angle to angle, by MiniMax's own guide: numbered shots, each but the first with the time it's cut to. */
object AnglePrompt {
    private const val FIRST = "[Shot 1]"
    private const val HOLD = "The camera holds a static shot. It is one single moment, held almost still as for a photograph, everything in sharp focus."
    private val later = Regex("\\s*\\[Shot (?!1\\])\\d+\\]")
    /** The sections that may come after the shots */
    private val after = Regex("\\n\\s*(?:overall_soundscape|non_diegetic_music)\\s*:")
    private val subject = Regex("(?m)^(<Subject \\d+>) is (?!the place shown|the object shown|the visual style)")

    /** [prompt], as written in sections, without camera moves of its own: they'd go against the angles. */
    fun still(prompt: String): String = PromptSections.without(prompt, "Camera")

    /** When the angle number [i] is cut to, as H3 reads a time. */
    fun time(i: Int, each: Double): String {
        val ms = Math.round(i * each * 1000)
        return String.format(Locale.ROOT, "%02d:%02d.%03d", ms / 60000, ms / 1000 % 60, ms % 1000)
    }

    /** [prompt], laid out for H3, seen from each angle of [choice] in turn. */
    fun write(prompt: String, choice: AngleChoice): String {
        val angles = choice.angles
        if (angles.isEmpty()) return prompt
        val at = prompt.indexOf(FIRST, Regex("(?m)^\\s*(?:detailed_description|integrated_multimodal_description)\\s*:").find(prompt)?.range?.last ?: 0)
        val start = if (at < 0) 0 else at + FIRST.length
        val end = after.find(prompt, start)?.range?.first ?: prompt.length
        // Shots of its own have times that would clash
        val scene = prompt.substring(start, end).let { it.substring(0, later.find(it)?.range?.first ?: it.length) }.replace(Periods.ONE_TAKE, "").replace(Regex(" {2,}"), " ").trim()
        val who = subject.findAll(prompt.substring(0, start)).map { it.groupValues[1] }.distinct().toList()
        val whom = if (who.isEmpty()) "the main subject" else if (who.size == 1) who[0] else who.dropLast(1).joinToString(", ") + " and " + who.last()
        val shots = angles.mapIndexed { i, angle ->
            val seen = angle.seen.format(whom)
            if (i == 0) "$FIRST This is $seen. $HOLD $scene".trim()
            else "[Shot ${i + 1}] At ${time(i, choice.each)}, the shot cuts to $seen. It is the very same moment as in $FIRST: the same ${if (angle.shown) "face, hair, clothes, pose, place and light" else "place and light"}. The camera holds a static shot, everything in sharp focus."
        }
        val seenIn = angles.indices.joinToString(", ") { "[Shot ${it + 1}]" }
        val head = prompt.substring(0, start).removeSuffix(FIRST).replace("(appears in $FIRST)", "(appears in $seenIn)")
        val tail = prompt.substring(end).let { if (it.startsWith("\n\n") || it.isEmpty()) it else "\n" + it }
        return head + shots.joinToString("\n") + tail
    }
}

/** The jobs of an [AngleSet], out of the workflow that would have made a clip of the scene. */
object AngleGraph {
    /** The folder of the server's output for these; the Gallery leaves it out, but for pictures that are kept */
    const val FOLDER = "comfychair_angles"

    fun clipName(id: String): String = "${id}_00001_.mp4"

    /** The clip, as H3 makes it, not enlarged or smoothed, and its latents to take the pictures from; null when [workflow] isn't one this works with. */
    fun clip(workflow: String, set: AngleSet): String? = with(PreviewGraph) {
        val root = JSONObject(withSeed(workflow, set.seed))
        val nodes = root.nodes()
        val parts = parts(nodes) ?: return null
        val scene = nodes.inputs(parts.scene)
        val prompt = scene.opt("prompt") as? String ?: return null
        scene.put("prompt", AnglePrompt.write(prompt, set.choice)).put("length", set.choice.frames)
        nodes.put("angle_parts", node("LTXVSeparateAVLatent", JSONObject().put("av_latent", link(parts.sampler, 0))))
        nodes.put("angle_keep", node("SaveLatent", JSONObject().put("samples", link("angle_parts", 0)).put("filename_prefix", "${AngleGraph.FOLDER}/${set.id}_v")))
        nodes.put("angle_video", node("CreateVideo", JSONObject().put("images", link(parts.pictures, 0)).put("fps", FilmGraph.FPS)
            // H3 makes it along with the pictures anyway
            .apply { if (set.choice.sound) put("audio", link(parts.sound, 0)) }))
        nodes.inputs(parts.save).put("video", link("angle_video", 0)).put("filename_prefix", "${AngleGraph.FOLDER}/${set.id}")
        prune(nodes, listOf(parts.save, "angle_keep"))
        root.toString()
    }

    /**
     * The pictures of [set], in their order, enlarged if [workflow] does that. What made the clip stays in the job
     * though it isn't run: the pictures tell their prompt and seed by it.
     */
    fun pictures(workflow: String, set: AngleSet): String? = with(PreviewGraph) {
        val root = JSONObject(withSeed(workflow, set.seed))
        val nodes = root.nodes()
        val parts = parts(nodes) ?: return null
        if (set.pictures.isEmpty()) return null
        val scene = nodes.inputs(parts.scene)
        (scene.opt("prompt") as? String)?.let { scene.put("prompt", AnglePrompt.write(it, set.choice)).put("length", set.choice.frames) }
        val video = nodes.inputs(parts.save).optJSONArray("video")?.optString(0) ?: return null
        if (nodes.type(video) != "CreateVideo") return null

        // Single pictures have nothing between them to fill in
        for (id in nodes.ids().filter { nodes.type(it) == "FrameInterpolate" }) {
            nodes.inputs(id).optJSONArray("images")?.let { nodes.relink(id, it) }
        }
        var batch = "angle_0"
        nodes.relink(parts.pictures, link("angle_batch", 0))
        set.pictures.forEachIndexed { i, picture ->
            nodes.put("angle_$i", node("ImageFromBatch", JSONObject().put("image", link(parts.pictures, 0)).put("batch_index", picture.frame).put("length", 1)))
            if (i > 0) {
                nodes.put("angle_to_$i", node("ImageBatch", JSONObject().put("image1", link(batch, 0)).put("image2", link("angle_$i", 0))))
                batch = "angle_to_$i"
            }
        }
        nodes.relink("angle_batch", link(batch, 0))
        nodes.put("angle_kept", node("LoadLatent", JSONObject().put("latent", "${AngleGraph.FOLDER}/${set.id}_v_00001_.latent [output]")))
        nodes.inputs(parts.pictures).put("samples", link("angle_kept", 0))
        nodes.put("angle_save", node("SaveImage", JSONObject().put("images", nodes.inputs(video).getJSONArray("images")).put("filename_prefix", "${AngleGraph.FOLDER}/${set.id}_p")))
        nodes.ids().filter { it != "angle_save" && nodes.type(it).let { type -> type.startsWith("Save") || type.startsWith("Preview") } }.forEach(nodes::remove)
        root.toString()
    }

    /** The nodes of a job as the server knows them, by [job] as it's sent. */
    fun sent(job: String): JSONObject? = runCatching { with(PreviewGraph) { JSONObject(job).nodes() } }.getOrNull()

    /** How much there is to make of the clip in [nodes]: its seconds, times its megapixels where they can be told. */
    fun size(nodes: JSONObject): Double = with(PreviewGraph) {
        val scene = nodes.ids().firstOrNull { nodes.optJSONObject(it)?.optJSONObject("inputs")?.has("length") == true && nodes.type(it).startsWith("MiniMaxH3") }?.let { nodes.inputs(it) }
        val seconds = (scene?.opt("length") as? Number)?.toDouble()?.div(ClipLength.H3_FPS) ?: 1.0
        val width = (scene?.opt("width") as? Number)?.toDouble()
        val height = (scene?.opt("height") as? Number)?.toDouble()
        val pixels = nodes.ids().firstNotNullOfOrNull { (nodes.optJSONObject(it)?.optJSONObject("inputs")?.opt("megapixels") as? Number)?.toDouble()?.takeIf { mp -> mp > 0 } }
        seconds * (if (width != null && height != null) width * height / 1_000_000 else pixels ?: 1.0)
    }

    /** Whoever took the first thing [from] gives takes [to] instead. */
    private fun JSONObject.relink(from: String, to: JSONArray) = with(PreviewGraph) {
        for (id in ids()) {
            val inputs = optJSONObject(id)?.optJSONObject("inputs") ?: continue
            for (key in inputs.ids()) {
                val link = inputs.opt(key) as? JSONArray ?: continue
                if (link.length() == 2 && link.optString(0) == from && link.optInt(1) == 0) inputs.put(key, JSONArray(to.toString()))
            }
        }
    }
}

/** A frame of the clip as the search sees it: how sharp it is, and roughly what's where on it. */
class FrameLook(val sharpness: Double, val rough: FloatArray) {
    /** How different [other] is, 0 to 255. */
    fun from(other: FrameLook): Float {
        var sum = 0f
        for (i in rough.indices) sum += abs(rough[i] - other.rough[i])
        return sum / rough.size
    }

    companion object {
        private const val GRID = 24

        /** Of a picture's brightness, 0 to 255, row by row. */
        fun of(light: IntArray, width: Int, height: Int): FrameLook {
            val sums = FloatArray(GRID * GRID)
            val counts = IntArray(GRID * GRID)
            // The edges in it: their spread is large in a sharp picture and small in a blurred one
            var sum = 0.0
            var squares = 0.0
            var n = 0
            for (y in 0 until height) for (x in 0 until width) {
                val i = y * width + x
                val cell = y * GRID / height * GRID + x * GRID / width
                sums[cell] += light[i].toFloat()
                counts[cell]++
                if (x == 0 || y == 0 || x == width - 1 || y == height - 1) continue
                val edge = (4 * light[i] - light[i - 1] - light[i + 1] - light[i - width] - light[i + width]).toDouble()
                sum += edge
                squares += edge * edge
                n++
            }
            for (i in sums.indices) if (counts[i] > 0) sums[i] /= counts[i].toFloat()
            return FrameLook(if (n == 0) 0.0 else squares / n - (sum / n) * (sum / n), sums)
        }
    }
}

/** Finds the angles in a clip. H3 may cut a little early or late, or not at all, so it's the pictures that are gone by, not the times asked for. */
object AngleFinder {
    /** Less than this between two frames is never a cut */
    private const val CUT = 6f
    /** A cut stands out this much from the movement around it */
    private const val STANDS_OUT = 4f
    /** Two cuts are at least this far apart */
    private const val SHORTEST = 6
    /** A frame right beside a cut may still have something of the other side */
    private const val EDGE = 2
    /** Two pictures without a cut between them are the same angle when they differ by less than this */
    private const val SAME = 10f

    /** Where another shot begins. */
    fun cuts(frames: List<FrameLook>): List<Int> {
        val steps = FloatArray(frames.size) { if (it == 0) 0f else frames[it].from(frames[it - 1]) }
        val found = mutableListOf<Int>()
        for (i in 1 until frames.size) {
            if (steps[i] < CUT) continue
            val around = (maxOf(1, i - 6)..minOf(frames.lastIndex, i + 6)).filter { it != i }.map { steps[it] }.sorted()
            if (steps[i] < STANDS_OUT * (around.getOrNull(around.size / 2) ?: 0f)) continue
            val last = found.lastOrNull()
            if (last != null && i - last < SHORTEST) {
                if (steps[i] > steps[last]) found[found.lastIndex] = i
            } else found += i
        }
        return found.filter { it >= SHORTEST && frames.size - it >= SHORTEST }
    }

    /** The sharpest frame of each angle there is in [frames], by the angles that were asked for. */
    fun find(frames: List<FrameLook>, choice: AngleChoice): List<Pair<Angle, Int>> {
        val angles = choice.angles
        if (frames.isEmpty() || angles.isEmpty()) return emptyList()
        val borders = listOf(0) + cuts(frames) + frames.size
        val shots = borders.zipWithNext()
        fun sharpest(from: Int, to: Int): Int {
            val edge = if (to - from > EDGE * 4) EDGE else 0
            return (from + edge until to - edge).maxBy { frames[it].sharpness }
        }
        if (shots.size == angles.size) return angles.zip(shots) { angle, (from, to) -> angle to sharpest(from, to) }

        val each = choice.each * ClipLength.H3_FPS
        // The last one stays until the end
        val asked = angles.indices.map { i -> (i * each).toInt() to if (i == angles.lastIndex) maxOf(frames.size, (i * each).toInt() + 1) else ((i + 1) * each).toInt() }
        fun shared(shot: Pair<Int, Int>, time: Pair<Int, Int>) = minOf(shot.second, time.second) - maxOf(shot.first, time.first)
        return shots.flatMap { shot ->
            val here = asked.indices.filter { shared(shot, asked[it]) * 2 >= asked[it].second - asked[it].first }
            if (here.size < 2) {
                val which = here.firstOrNull() ?: asked.indices.maxBy { shared(shot, asked[it]) }
                return@flatMap listOf(angles[which] to sharpest(shot.first, shot.second))
            }
            // A cut is missing: the camera may have moved there instead, and if it didn't it's one angle
            val taken = mutableListOf<Pair<Angle, Int>>()
            here.forEachIndexed { n, i ->
                val from = if (n == 0) shot.first else asked[i].first
                val to = if (n == here.lastIndex) shot.second else asked[i].second
                val frame = sharpest(from, to)
                if (taken.none { frames[it.second].from(frames[frame]) < SAME }) taken += angles[i] to frame
            }
            taken
        }
    }
}

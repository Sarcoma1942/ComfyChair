package sh.hnet.comfychair.model

import java.security.MessageDigest
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

/** How a scene follows the one before it. */
enum class SceneLink {
    /** Carries on while it's in the same place, else a new shot */
    AUTO,
    CARRY_ON,
    NEW_SHOT
}

/**
 * A scene made into a clip, or being made into one.
 *
 * @param id Names its files, here and on the server
 * @param made What the scene was like then ([Scene.look]): the clip is out of date once that has changed
 * @param from The take of the scene before that it carries on from; null for a new shot
 * @param at When it was asked for
 */
data class SceneTake(val id: String, val made: String, val from: String? = null, val at: Long = 0) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("made", made).put("at", at).apply { from?.let { put("from", it) } }

    companion object {
        fun fromJson(o: JSONObject?): SceneTake? {
            val id = o?.optString("id").orEmpty().ifEmpty { return null }
            return SceneTake(id, o!!.optString("made"), o.optString("from").ifEmpty { null }, o.optLong("at"))
        }
    }
}

/** One more take of a scene, on its way beside the others in a job of its own ([promptId], once sent). */
data class SceneTry(val take: SceneTake, val promptId: String? = null, val running: Boolean = false)

/**
 * One scene of a storyboard: a board of cards of its own.
 *
 * @param references The pictures, clips and sounds beside the cards, as the list they're saved as
 * @param take Its clip in the film, once made
 * @param spares The other takes there are of it, to choose from
 * @param tries More takes being made
 * @param making The clip on its way; [promptId] is its job on the server, shared by the scenes made in one go
 * @param running The server is at work on that job
 * @param error Why it couldn't be made
 */
data class Scene(
    val id: String,
    val board: Board = Board(),
    val references: JSONArray = JSONArray(),
    val seconds: Int = DEFAULT_SECONDS,
    val link: SceneLink = SceneLink.AUTO,
    val take: SceneTake? = null,
    val making: SceneTake? = null,
    val promptId: String? = null,
    val running: Boolean = false,
    val error: String? = null,
    val spares: List<SceneTake> = emptyList(),
    val tries: List<SceneTry> = emptyList(),
    /** What it's about, from the story it's of */
    val title: String = ""
) {
    /** All the takes there are, in the order they were made. */
    val takes: List<SceneTake> get() = (spares + listOfNotNull(take)).distinctBy { it.id }.sortedBy { it.at }

    /** With [new] as its clip; the one it had is kept beside it. */
    fun withTake(new: SceneTake): Scene = copy(take = new, spares = takes.filter { it.id != new.id })

    /**
     * With [new], just made, among its takes: it's the clip in the film if it was made for that or if none there fits.
     * Takes of what the scene was before are let go.
     */
    fun received(new: SceneTake, chosen: Boolean): Scene {
        val rest = copy(tries = tries.filter { it.take.id != new.id })
        val taken = if (chosen || take == null || take.made != new.made || take.from != new.from) rest.withTake(new) else rest.copy(spares = (rest.spares + new).distinctBy { it.id })
        return taken.copy(spares = taken.spares.filter { it.made == new.made })
    }

    private val ownPrompt: OwnPrompt? get() = board.own?.takeIf { it.on }

    val isEmpty: Boolean get() = board.cards.isEmpty() && ownPrompt?.text.isNullOrBlank()

    private fun images(): List<String> = (0 until references.length()).mapNotNull { references.optJSONObject(it) }
        .filter { it.optString("kind") == "IMAGE" }.map { it.optString("id") }

    /** Where it plays, by its cards and pictures; empty when nothing says so */
    internal val place: Set<String>
        get() = board.cards.filter { it.section == "Scene" }.map { it.text }.toSet() +
            images().filter { board.roleOf(it) == PictureRole.PLACE }

    /** It has a picture of its own to start from */
    internal val hasStart: Boolean get() = images().any { board.roleOf(it) == PictureRole.START }

    /** What it's made from, in short: the same as long as nothing about it has changed. */
    val look: String
        get() {
            // A version of the prompt that's only kept changes nothing
            val shown = board.copy(own = ownPrompt?.copy(before = null, version = 0)).toJson().toString() + references + seconds
            return MessageDigest.getInstance("SHA-256").digest(shown.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
        }

    /** The scene to go on with after this one: the same people, clothes, place and look, with nothing happening yet. */
    fun next(id: String): Scene {
        val kept = JSONArray()
        for (i in 0 until references.length()) {
            val item = references.optJSONObject(i) ?: continue
            if (item.optString("kind") == "IMAGE" && board.roleOf(item.optString("id")) != PictureRole.START) kept.put(JSONObject(item.toString()))
        }
        return Scene(
            id = id,
            board = Board(
                cards = board.cards.filter { it.section != "Actions" && it.section != "Dialogue" },
                pictureRoles = board.pictureRoles.filterValues { it != PictureRole.START }
            ),
            references = kept,
            seconds = seconds
        )
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("board", board.toJson())
        put("references", references)
        put("seconds", seconds)
        put("link", link.name)
        take?.let { put("take", it.toJson()) }
        making?.let { put("making", it.toJson()) }
        promptId?.let { put("promptId", it) }
        if (spares.isNotEmpty()) put("spares", JSONArray().apply { spares.forEach { put(it.toJson()) } })
        if (tries.isNotEmpty()) put("tries", JSONArray().apply { tries.forEach { t -> t.promptId?.let { put(t.take.toJson().put("promptId", it)) } } })
        error?.let { put("error", it) }
        if (title.isNotEmpty()) put("title", title)
    }

    companion object {
        const val DEFAULT_SECONDS = 5

        /** The lengths to choose from: H3 makes up to 15 seconds in one go */
        val SECONDS = listOf(5, 6, 8, 10, 12, 14)

        fun fromJson(o: JSONObject): Scene? {
            val promptId = o.optString("promptId").ifEmpty { null }
            return Scene(
                id = o.optString("id").ifEmpty { return null },
                board = Board.fromJson(o.optJSONObject("board")?.toString()),
                references = o.optJSONArray("references") ?: JSONArray(),
                seconds = o.optInt("seconds", DEFAULT_SECONDS),
                link = SceneLink.entries.firstOrNull { it.name == o.optString("link") } ?: SceneLink.AUTO,
                take = SceneTake.fromJson(o.optJSONObject("take")),
                // Without a job it was still being sent, which ended with the app
                making = SceneTake.fromJson(o.optJSONObject("making")).takeIf { promptId != null },
                promptId = promptId,
                error = o.optString("error").ifEmpty { null },
                spares = list(o, "spares").mapNotNull { SceneTake.fromJson(it) },
                tries = list(o, "tries").mapNotNull { t -> SceneTake.fromJson(t)?.let { SceneTry(it, t.optString("promptId")) } },
                title = o.optString("title")
            )
        }

        private fun list(o: JSONObject, key: String): List<JSONObject> =
            o.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
    }
}

/**
 * Scenes in a row that make one film.
 *
 * @param joined The takes the film was last put together from
 */
data class Storyboard(val id: String, val name: String, val scenes: List<Scene>, val joined: List<String> = emptyList()) {

    /** Whether the scene at [index] starts where the one before it ends. */
    fun carriesOn(index: Int): Boolean {
        val scene = scenes.getOrNull(index) ?: return false
        val before = scenes.getOrNull(index - 1) ?: return false
        return when (scene.link) {
            SceneLink.CARRY_ON -> true
            SceneLink.NEW_SHOT -> false
            SceneLink.AUTO -> !scene.hasStart && (scene.place.isEmpty() || scene.place == before.place)
        }
    }

    /** Whether [take] is of the scene at [index] as it is now, and goes on from the clip before it if the scene does. */
    fun fits(index: Int, take: SceneTake): Boolean = take.made == scenes[index].look && when {
        carriesOn(index) -> take.from == scenes[index - 1].take?.id
        // Whatever it carried on from is gone, and it can as well be the start
        index == 0 -> true
        else -> take.from == null
    }

    /** The scenes without a clip that still fits: new or changed ones, and those that carry on from one of them. */
    fun toMake(): List<Int> {
        val make = mutableListOf<Int>()
        scenes.forEachIndexed { i, scene ->
            val fits = scene.take?.let { fits(i, it) } == true && !(carriesOn(i) && (i - 1) in make)
            if (!fits) make += i
        }
        return make
    }

    /** The takes to choose from for the scene at [index]: those that fit, and the one in the film. */
    fun choices(index: Int): List<SceneTake> = scenes[index].takes.filter { it.id == scenes[index].take?.id || fits(index, it) }

    /**
     * The film with the take [takeId] for the scene [sceneId]. The scenes that carry on from it go back to a take they
     * have that fits this one, if there is any.
     */
    fun choose(sceneId: String, takeId: String): Storyboard {
        val at = scenes.indexOfFirst { it.id == sceneId }
        val take = scenes.getOrNull(at)?.takes?.firstOrNull { it.id == takeId } ?: return this
        var film = with(sceneId) { it.withTake(take) }
        for (i in at + 1..scenes.lastIndex) {
            if (!film.carriesOn(i)) break
            if (film.scenes[i].take?.let { film.fits(i, it) } == true) continue
            val other = film.scenes[i].takes.lastOrNull { film.fits(i, it) } ?: break
            film = film.with(film.scenes[i].id) { it.withTake(other) }
        }
        return film
    }

    /** Whether more takes can be made of the scene at [index]: one that carries on needs the clip before it. */
    fun canTry(index: Int): Boolean = !scenes[index].isEmpty && scenes[index].making == null && !(carriesOn(index) && (index - 1) in toMake())

    /** [indices] in the groups that are made in one go: each scene of a group carries on from the one before it there. */
    fun groups(indices: List<Int>): List<List<Int>> {
        val groups = mutableListOf<MutableList<Int>>()
        for (i in indices) {
            val group = groups.lastOrNull()
            if (group != null && group.last() == i - 1 && carriesOn(i)) group += i else groups += mutableListOf(i)
        }
        return groups
    }

    val takes: List<String> get() = scenes.mapNotNull { it.take?.id }

    val making: Boolean get() = scenes.any { it.making != null }

    /** More takes are on their way */
    val trying: Boolean get() = scenes.any { it.tries.isNotEmpty() }

    /** Every scene has its clip */
    val complete: Boolean get() = scenes.isNotEmpty() && toMake().isEmpty()

    fun with(sceneId: String, change: (Scene) -> Scene): Storyboard = copy(scenes = scenes.map { if (it.id == sceneId) change(it) else it })

    /** The scene [sceneId] moved to [index]. */
    fun move(sceneId: String, index: Int): Storyboard {
        val scene = scenes.firstOrNull { it.id == sceneId } ?: return this
        val rest = scenes - scene
        val at = index.coerceIn(0, rest.size)
        return copy(scenes = rest.take(at) + scene + rest.drop(at))
    }

    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("joined", JSONArray(joined))
        .put("scenes", JSONArray().apply { scenes.forEach { put(it.toJson()) } })

    companion object {
        fun fromJson(o: JSONObject): Storyboard? {
            val scenes = o.optJSONArray("scenes") ?: JSONArray()
            val joined = o.optJSONArray("joined") ?: JSONArray()
            return Storyboard(
                id = o.optString("id").ifEmpty { return null },
                name = o.optString("name"),
                scenes = (0 until scenes.length()).mapNotNull { i -> scenes.optJSONObject(i)?.let(Scene::fromJson) },
                joined = (0 until joined.length()).map { joined.optString(it) }
            )
        }
    }
}

/**
 * The job that makes scenes in one go. A scene that carries on is given the last moment of the one before it, picture
 * and sound, as its own first moment (MiniMax H3's Add Guide), so the movement and the voices go on through the cut; that
 * moment is then cut from its clip, as the scene before has it already. Being one job, it needs nothing from the phone
 * in between.
 */
object FilmGraph {
    /** The frames handed on from scene to scene: one of the clip lengths H3 takes (17k + 5), just under a second */
    const val LEAD = 22
    private const val FPS = 24
    /** H3's longest clip, about 15 seconds */
    private const val MAX_FRAMES = 362

    const val GUIDE_NODE = "MiniMaxH3AddGuide"
    private const val SCENE_NODE = "MiniMaxH3ReferenceToVideo"

    /** What the clips are called on the server, followed by the take's id */
    const val CLIP_PREFIX = "ComfyChair_scene_"
    /** The folder of the server's output for each scene's last moment, to carry on from later */
    const val TAIL_FOLDER = "comfychair_scene_ends"

    /** The frames to ask H3 for, so that the scene is [seconds] long once what it carries on from is cut off. */
    fun frames(seconds: Int, carriesOn: Boolean): Int {
        val wanted = seconds * FPS + if (carriesOn) LEAD else 0
        return (((wanted - 5) / 17.0).roundToInt() * 17 + 5).coerceIn(LEAD * 2 + 12, MAX_FRAMES)
    }

    /** The file SaveVideo makes of [prefix]. */
    fun savedName(prefix: String): String = "${prefix}_00001_.mp4"

    /** Whether [bytes] are an MP4 file to its end, and not one the server is still writing. */
    fun isWhole(bytes: ByteArray): Boolean {
        var at = 0L
        var index = false
        while (at + 8 <= bytes.size) {
            fun number(from: Long, length: Int) = (0 until length).fold(0L) { n, i -> (n shl 8) or (bytes[(from + i).toInt()].toLong() and 0xff) }
            var size = number(at, 4)
            if (String(bytes, at.toInt() + 4, 4, Charsets.ISO_8859_1) == "moov") index = true
            if (size == 1L) size = if (at + 16 <= bytes.size) number(at + 8, 8) else 0
            // To the end of the file, which isn't known yet
            if (size < 8) return false
            at += size
        }
        return index && at == bytes.size.toLong()
    }

    /**
     * [prompt] (in H3's layout) told that its shot goes on from the one before, whose picture it has as <Picture
     * [picture]>, if there was a place for it.
     */
    fun carryOnPrompt(prompt: String, picture: Int?): String = H3Layout.carryOn(prompt, picture)

    /**
     * A scene as it goes into the job.
     *
     * @param workflow Its own workflow, ready to run
     * @param frames The length asked for in it
     * @param carriesOn It goes on from the scene before it in the job, or from [clip]
     * @param clip The last moment of a scene made earlier, as a video in the server's input folder
     * @param images How many pictures it has
     * @param showStart Whether the first picture it goes on from takes the place after them
     */
    class Part(
        val take: String,
        val workflow: String,
        val frames: Int,
        val carriesOn: Boolean = false,
        val clip: String? = null,
        val images: Int = 0,
        val showStart: Boolean = false
    )

    /** One job for [parts], in their order; null when the workflow isn't one this works with. */
    fun build(parts: List<Part>): String? {
        val all = JSONObject()
        // The same node with the same inputs, by what it is: the scenes share the models
        val known = HashMap<String, String>()
        var before: Pair<JSONArray, JSONArray>? = null
        parts.forEachIndexed { index, part ->
            val root = JSONObject(part.workflow)
            val nodes = root.optJSONObject("nodes") ?: root
            val end = shape(nodes, part, before.takeIf { part.clip == null }) ?: return null
            val names = merge(nodes, "s${index + 1}_", all, known, keep = before?.let { listOf(it.first.getString(0), it.second.getString(0)) }.orEmpty().toSet())
            before = link(names.getValue(end.first), 0) to link(names.getValue(end.second), 0)
        }
        return JSONObject().put("nodes", all).toString()
    }

    /**
     * [workflow] with its picture number [picture] (from 1) held as the very first frame of the video by Add Guide, and
     * not only shown to H3 as something to go by. The picture is cut to the video's shape. Null when the workflow has
     * no such picture or isn't one this works with.
     */
    fun startFrom(workflow: String, picture: Int): String? {
        val root = JSONObject(workflow)
        val nodes = root.optJSONObject("nodes") ?: root
        val scene = nodes.ids().firstOrNull { nodes.type(it) == SCENE_NODE } ?: return null
        val inputs = nodes.getJSONObject(scene).optJSONObject("inputs") ?: return null
        val image = inputs.optJSONArray("ref_images.ref_image_${picture - 1}") ?: return null
        val vae = inputs.opt("vae") ?: return null
        val width = inputs.opt("width") ?: return null
        val height = inputs.opt("height") ?: return null
        relink(nodes, scene, 0, link("start_guide", 0))
        nodes.put("start_frame", node("ImageScale", JSONObject()
            .put("image", image).put("upscale_method", "lanczos").put("width", width).put("height", height).put("crop", "center")))
        nodes.put("start_guide", node(GUIDE_NODE, JSONObject()
            .put("positive", link(scene, 0)).put("latent", link(scene, 1)).put("vae", vae)
            .put("image", link("start_frame", 0)).put("frame_idx", 0)))
        return root.toString()
    }

    private const val TAIL_IMAGES = "scene_end_images"
    private const val TAIL_SOUND = "scene_end_sound"

    private fun link(id: String, out: Int): JSONArray = JSONArray().put(id).put(out)

    private fun node(type: String, inputs: JSONObject): JSONObject = JSONObject().put("class_type", type).put("inputs", inputs)

    private fun JSONObject.ids(): List<String> = keys().asSequence().toList()

    private fun JSONObject.type(id: String): String = optJSONObject(id)?.optString("class_type").orEmpty()

    /** Every link to [from]'s output [out] leads to [to] instead. */
    private fun relink(nodes: JSONObject, from: String, out: Int, to: JSONArray) {
        for (id in nodes.ids()) {
            val inputs = nodes.optJSONObject(id)?.optJSONObject("inputs") ?: continue
            for (key in inputs.ids()) {
                val value = inputs.opt(key) as? JSONArray ?: continue
                if (value.length() == 2 && value.optString(0) == from && value.optInt(1) == out) inputs.put(key, JSONArray(to.toString()))
            }
        }
    }

    /**
     * One scene's [nodes] with what carries it on, and its end put aside. [before] are the last frames and sound of the
     * scene before in the job. Returns the nodes that hold this one's.
     */
    private fun shape(nodes: JSONObject, part: Part, before: Pair<JSONArray, JSONArray>?): Pair<String, String>? {
        val scene = nodes.ids().firstOrNull { nodes.type(it) == SCENE_NODE } ?: return null
        val pictures = nodes.ids().firstOrNull { nodes.type(it).startsWith("VAEDecode") && "Audio" !in nodes.type(it) } ?: return null
        val sound = nodes.ids().firstOrNull { nodes.type(it).startsWith("VAEDecodeAudio") } ?: return null
        val save = nodes.ids().firstOrNull { nodes.type(it) == "SaveVideo" } ?: return null
        nodes.getJSONObject(save).getJSONObject("inputs").put("filename_prefix", CLIP_PREFIX + part.take)

        val lead = LEAD / FPS.toDouble()
        if (part.carriesOn) {
            val inputs = nodes.getJSONObject(scene).getJSONObject("inputs")
            // Without the lead in the film; before anything else hangs on the decoders
            relink(nodes, pictures, 0, link("scene_images", 0))
            relink(nodes, sound, 0, link("scene_sound", 0))
            nodes.put("scene_images", node("ImageFromBatch", JSONObject().put("image", link(pictures, 0)).put("batch_index", LEAD).put("length", part.frames - LEAD)))
            nodes.put("scene_sound", node("TrimAudioDuration", JSONObject().put("audio", link(sound, 0)).put("start_index", lead).put("duration", (part.frames - LEAD) / FPS.toDouble())))

            val (images, audio) = if (part.clip != null) {
                nodes.put("scene_before", node("LoadVideo", JSONObject().put("file", part.clip)))
                nodes.put("scene_before_parts", node("GetVideoComponents", JSONObject().put("video", link("scene_before", 0))))
                link("scene_before_parts", 0) to link("scene_before_parts", 1)
            } else {
                before ?: return null
            }
            relink(nodes, scene, 0, link("scene_guide", 0))
            nodes.put("scene_guide", node(GUIDE_NODE, JSONObject()
                .put("positive", link(scene, 0)).put("latent", link(scene, 1))
                .put("vae", inputs.get("vae")).put("audio_vae", inputs.get("audio_vae"))
                .put("image", images).put("audio", audio).put("frame_idx", 0)))
            if (part.showStart) {
                nodes.put("scene_start", node("ImageFromBatch", JSONObject().put("image", images).put("batch_index", 0).put("length", 1)))
                inputs.put("ref_images.ref_image_${part.images}", link("scene_start", 0))
            }
        }

        // Its own end, for the next scene in this job and for any made later
        nodes.put(TAIL_IMAGES, node("ImageFromBatch", JSONObject().put("image", link(pictures, 0)).put("batch_index", part.frames - LEAD).put("length", LEAD)))
        nodes.put(TAIL_SOUND, node("TrimAudioDuration", JSONObject().put("audio", link(sound, 0)).put("start_index", (part.frames - LEAD) / FPS.toDouble()).put("duration", lead)))
        nodes.put("scene_end", node("CreateVideo", JSONObject().put("images", link(TAIL_IMAGES, 0)).put("audio", link(TAIL_SOUND, 0)).put("fps", FPS.toDouble())))
        nodes.put("scene_end_save", node("SaveVideo", JSONObject().put("filename_prefix", "$TAIL_FOLDER/${part.take}").put("format", "auto").put("codec", "auto").put("video", link("scene_end", 0))))
        return TAIL_IMAGES to TAIL_SOUND
    }

    /**
     * Puts [nodes] into [all] under ids that start with [prefix], but for those [all] has the same of already ([known]).
     * Links to [keep] are to nodes of [all]. Returns the new ids by the old.
     */
    private fun merge(nodes: JSONObject, prefix: String, all: JSONObject, known: HashMap<String, String>, keep: Set<String>): Map<String, String> {
        val names = HashMap<String, String>()
        fun take(id: String): String {
            names[id]?.let { return it }
            // A link in a circle, which no workflow that runs has
            names[id] = prefix + id
            val old = nodes.getJSONObject(id)
            val inputs = JSONObject()
            val source = old.optJSONObject("inputs") ?: JSONObject()
            for (key in source.ids().sorted()) {
                val value = source.get(key)
                val from = (value as? JSONArray)?.takeIf { it.length() == 2 }?.optString(0)
                inputs.put(key, when {
                    from == null || from in keep -> value
                    nodes.has(from) -> link(take(from), value.optInt(1))
                    else -> value
                })
            }
            val type = old.optString("class_type")
            val same = type + inputs.ids().sorted().joinToString { "$it=${inputs.get(it)}" }
            return known.getOrPut(same) { (prefix + id).also { all.put(it, JSONObject(old.toString()).put("inputs", inputs)) } }.also { names[id] = it }
        }
        nodes.ids().sorted().forEach(::take)
        return names
    }
}

package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** How closely a video is watched: how long a piece the model gets four frames of. */
enum class Closeness(val pieceSeconds: Double, val looksPerSecond: Int) {
    QUICK(2.0, 2),
    CLOSE(1.0, 4),
    EVERY(0.5, 8);

    companion object {
        fun of(name: String?): Closeness = entries.firstOrNull { it.name == name } ?: CLOSE
    }
}

/**
 * A button for videos, the user's own or a ready-made one: one thing the model is asked to look at and write about, by
 * itself, like a [PhotoButton] does for a picture.
 *
 * @param words What the model is told to look for; the [name] says it when they're left empty
 * @param section Where its cards go, one of [PhotoButton.SECTIONS]
 * @param telling How much is written, unless [words] say so themselves
 */
data class WatchLook(val id: String, val name: String, val words: String, val section: String = "Actions", val telling: Telling = Telling.FULL) {
    val button: PhotoButton get() = PhotoButton(id, name, words, section, telling)

    fun toJson(): JSONObject = button.toJson().put("words", words)

    companion object {
        /** Stands among the ticked ones for the whole clip, written down as cards of every kind */
        const val WHOLE = "WHOLE"
        /** The ready-made ones and the words they start with. The first five ids are what the Watch list of build 67 saved. */
        const val PEOPLE = "PEOPLE"
        const val CLOTHES = "CLOTHES"
        const val MOVEMENT = "MOVEMENT"
        const val CAMERA = "CAMERA"
        const val BACKGROUND = "BACKGROUND"
        const val HANDS = "HANDS"
        const val FACE = "FACE"
        val READY_MADE = listOf(
            WatchLook(PEOPLE, "", "Each main person's looks: face, skin, eyes, hair and build, and what sets them apart. Leave the clothes out.", "People"),
            WatchLook(CLOTHES, "", "Everything each person wears: every garment with its cut, colour, pattern and material, then shoes and jewellery, and how the clothes move.", "People"),
            WatchLook(MOVEMENT, "", "Every movement in the order it happens: who moves, which part of the body, from where to where, how fast, and how it ends.", "Actions"),
            WatchLook(HANDS, "", "The hands: what each hand does from start to end, what it holds or touches, and how the fingers are placed.", "Actions"),
            WatchLook(FACE, "", "The face: the expression and how it changes, where the eyes look, blinks, smiles, and whether the lips move as if talking.", "Actions"),
            WatchLook(CAMERA, "", "The camera: how near it is, its height and angle, every move it makes with its direction and speed, and any cuts.", "Camera"),
            WatchLook(BACKGROUND, "", "The place and everything in it, from the front to the back, and what moves there. Leave the main people out.", "Scene")
        )

        /** What the ready-made ones said while they were only hints for one big question. */
        private val OLD_WORDS = setOf(
            "who the people are, their faces, hair and build", "what each person wears, with colours and materials",
            "every movement and gesture, in the order they happen", "the camera's angle, framing and movement, and any cuts",
            "the place, the background and the objects in it"
        )

        fun fromJson(o: JSONObject): WatchLook? {
            val id = o.optString("id").ifEmpty { return null }
            val ready = READY_MADE.firstOrNull { it.id == id }
            val words = o.optString("words")
            return WatchLook(
                id, o.optString("name"), if (ready != null && words in OLD_WORDS) ready.words else words,
                o.optString("section").takeIf { it in PhotoButton.SECTIONS } ?: ready?.section ?: "Actions", Telling.of(o.optString("telling"))
            )
        }

        /** [named] gives a ready-made one its name. A list from before they were buttons gets the ready-made ones that are new since. */
        fun listFromJson(array: JSONArray, named: (WatchLook) -> WatchLook = { it }): List<WatchLook> {
            val objects = (0 until array.length()).mapNotNull { array.optJSONObject(it) }
            val saved = objects.mapNotNull(::fromJson)
            if (objects.isEmpty() || objects.all { it.has("section") }) return saved
            return saved + READY_MADE.filter { new -> (new.id == HANDS || new.id == FACE) && saved.none { it.id == new.id } }.map(named)
        }
    }
}

/**
 * One question asked about a clip. A watch asks each by itself, as the model says far more about one thing than about
 * everything at once.
 *
 * @param look The button it's for; without one it's a [part] of the whole clip
 */
data class WatchAsk(val part: Part, val look: WatchLook? = null) {
    enum class Part {
        /** Who is there and what they do */
        DOING,
        /** Place, camera, light, look and sounds */
        AROUND,
        LOOK
    }

    fun toJson(): JSONObject = JSONObject().put("part", part.name).also { o -> look?.let { o.put("look", it.toJson()) } }

    companion object {
        fun fromJson(o: JSONObject): WatchAsk? {
            val part = Part.entries.firstOrNull { it.name == o.optString("part") } ?: return null
            val look = o.optJSONObject("look")?.let(WatchLook::fromJson)
            return if (part == Part.LOOK && look == null) null else WatchAsk(part, look)
        }

        /** What is asked when [focus] is ticked among [looks]: the whole clip, when nothing is. */
        fun of(focus: Set<String>, looks: List<WatchLook>): List<WatchAsk> {
            val ticked = looks.filter { it.id in focus }
            return (if (WatchLook.WHOLE in focus || ticked.isEmpty()) listOf(WatchAsk(Part.DOING), WatchAsk(Part.AROUND)) else emptyList()) +
                ticked.map { WatchAsk(Part.LOOK, it) }
        }
    }
}

/**
 * Having a video watched by the vision model Qwen 3.5 in ComfyUI: the job's workflow, what the model is asked, and its
 * answer read as cards.
 *
 * ComfyUI shows this model a video at 2 frames a second, at least 4 frames, all of them sharing one fixed number of
 * pixels. So the clip is cut into short pieces, each its own video input: a piece of a second gets 4 frames, sharp
 * ones, whatever the clip's length.
 */
object WatchPlan {
    /** Each piece costs up to 384 tokens: this many still fit beside the model on a 24 GB card */
    const val MAX_PIECES = 60
    /** The folder of ComfyUI's output the notes are saved in: its history is gone when it restarts, files aren't */
    const val FOLDER = "comfychair_watch"
    const val NODE = "TextGenerateV2"
    const val MODEL_FILE = "qwen3.5_9b_w4a8_gptq.safetensors"
    const val MODEL_URL = "https://huggingface.co/Comfy-Org/MOSS-Image/resolve/main/text_encoders/qwen3.5_9b_w4a8_gptq.safetensors"

    /** What the answer to question [index] of a watch is saved as. */
    fun answerPrefix(prefix: String, index: Int): String = "${prefix}_q$index"

    /** The name of the file SaveText writes for a job's own [prefix]. */
    fun notesFile(prefix: String): String = "${prefix}_00001.txt"

    /** First frame and length of each piece of a clip of [frames] frames at [fps]. */
    fun pieces(frames: Int, fps: Double, closeness: Closeness): List<Pair<Int, Int>> {
        val total = max(1, frames)
        var length = max(4, (fps * closeness.pieceSeconds).roundToInt())
        if (ceil(total / length.toDouble()) > MAX_PIECES) length = ceil(total / MAX_PIECES.toDouble()).toInt()
        if (total <= length) return listOf(0 to length)
        // The last piece is as long as the others, reaching back into the one before
        return (0 until total step length).map { start -> minOf(start, total - length) to length }
    }

    /** The model of [names] (the server's text encoders) that can watch: Qwen 3.5, the small 9B file first. */
    fun chooseModel(names: List<String>): String? {
        val able = names.filter { name ->
            val n = name.lowercase()
            ("qwen3.5" in n || "qwen3_5" in n || "qwen_3.5" in n) && "upsampler" !in n && "_pe_" !in n
        }
        return able.firstOrNull { it.substringAfterLast('/').substringAfterLast('\\') == MODEL_FILE }
            ?: able.firstOrNull { "9b" in it.lowercase() } ?: able.firstOrNull()
    }

    /** How long the answer to [ask] gets at most */
    private fun room(ask: WatchAsk, telling: Telling): Int = if (ask.look != null) PhotoPlan.MAX_LENGTH else when (telling) {
        Telling.SHORT -> 1500
        Telling.FULL -> 2500
        Telling.LONG, Telling.CLOSE_UP -> 4000
    }

    /** How the clip is shown: as [pieces] of one, without the model speaking of them. */
    internal fun shown(pieces: Int): String =
        if (pieces > 1) "These $pieces videos are consecutive pieces of ONE short clip, in order. Watch them as one clip: the end of each piece is the start of the next. Never mention the pieces.\n"
        else "Watch this short clip.\n"

    /** What keeps the model from filling lines with nothing. */
    internal const val PLAINLY =
        "Name the thing itself. \"Lifts a phone to arm's length with the right hand and smiles at it\" is useful; \"interacts with an object\", \"makes a gesture\", \"is engaged in an activity\" and \"appears to\" are useless, so never write such words. " +
            "What can't be seen is left out without a word about it."

    /** How to follow somebody through a clip. */
    internal const val FOLLOW =
        "Follow one person at a time from the first moment to the last, and compare the moments with each other: what has moved, from where to where? " +
            "Look at the hands first: which hand, what it holds or touches, where it goes. Then the arms, the head and where the eyes look, the mouth and the face, the body and the legs."

    fun question(pieces: Int, ask: WatchAsk, telling: Telling = Telling.FULL): String = when (ask.part) {
        WatchAsk.Part.DOING -> doing(pieces, telling)
        WatchAsk.Part.AROUND -> around(pieces, telling)
        WatchAsk.Part.LOOK -> PhotoPlan.question(ask.look!!.button, pieces = pieces)
    }

    private fun doing(pieces: Int, telling: Telling): String {
        val (looks, does) = when (telling) {
            Telling.SHORT -> "one full sentence" to "one full sentence"
            Telling.FULL -> "three or four full sentences" to "two or three full sentences"
            Telling.LONG, Telling.CLOSE_UP -> "six to eight full sentences" to "four to six full sentences"
        }
        return shown(pieces) + """
            |Say what each person in it does, so exactly that an actor who hasn't seen the clip could copy it.
            |
            |$FOLLOW
            |$PLAINLY Someone who hardly moves gets one short line on how they hold still.
            |
            |Answer only with lines in these two forms, the parts separated by |, nothing else. First all PERSON lines, then the ACTION lines in the order things happen:
            |PERSON | man or woman | a short name such as Man in coat | what they look like, in $looks, starting with the word with: face, hair, build, and every garment with its colour and material
            |ACTION | the short names of who does it, separated by commas | short name of the action | what they do, in $does, starting with a verb such as lifts, turns or walks
            |One PERSON line for each main person, at most 4, and each only once. At most 8 ACTION lines: a new one only when somebody starts to do something else, never the same thing twice. Short names have at most four words.
        """.trimMargin()
    }

    private fun around(pieces: Int, telling: Telling): String {
        val one = when (telling) {
            Telling.SHORT -> "one full sentence"
            Telling.FULL -> "three or four full sentences"
            Telling.LONG, Telling.CLOSE_UP -> "six to eight full sentences"
        }
        return shown(pieces) + """
            |Describe everything about it except the people, so that it could be filmed again in the same place, with the same camera and light.
            |Be exact: name colours by their shade, materials, shapes, and where each thing is. $PLAINLY
            |
            |Answer only with these five lines, the parts separated by |, nothing else:
            |PLACE | short name | $one on where it is: what is in front, in the middle and at the back, the weather or time of day, and what moves there
            |CAMERA | short name | $one on how near it is, its height and angle, how it moves from the first moment to the last or that it stays still, what is sharp, and any cut to another view
            |LIGHT | short name | $one on where the light comes from, its colour, how hard it is, and where the shadows fall
            |STYLE | short name | $one on what kind of picture it is, its main colours, contrast and grain
            |SOUND | short name | one sentence on the sounds this would make
            |Short names have at most four words.
        """.trimMargin()
    }

    internal fun node(type: String, inputs: JSONObject): JSONObject = JSONObject().put("class_type", type).put("inputs", inputs)

    internal fun link(id: String, out: Int): JSONArray = JSONArray().put(id).put(out)

    internal fun loader(model: String): JSONObject =
        node("CLIPLoader", JSONObject().put("clip_name", model).put("type", "stable_diffusion").put("device", "default"))

    /** The inputs of the node that answers [question]; what it's shown is still to be added. */
    internal fun ask(question: String, seed: Long, maxLength: Int): JSONObject = JSONObject()
        .put("clip", link("3", 0))
        .put("prompt", question)
        .put("max_length", maxLength)
        // Little chance, as it's asked for facts; the seed makes another watch look anew
        .put("sampling_mode", "on")
        .put("sampling_mode.temperature", 0.4)
        .put("sampling_mode.top_k", 40)
        .put("sampling_mode.top_p", 0.9)
        .put("sampling_mode.min_p", 0.05)
        .put("sampling_mode.repetition_penalty", 1.05)
        .put("sampling_mode.presence_penalty", 0.0)
        .put("sampling_mode.seed", seed)
        .put("thinking", false)
        .put("use_default_template", true)

    /** Saves what the node [from] wrote as a file in [folder] of ComfyUI's output. */
    internal fun saveText(folder: String, prefix: String, from: String = "4"): JSONObject =
        node("SaveText", JSONObject().put("text", link(from, 0)).put("filename_prefix", "$folder/$prefix").put("format", "txt"))

    /** The job: the uploaded [video] cut into [pieces], and [model] asked each of [asks] about them. Each answer is saved by itself ([answerPrefix]). */
    fun workflow(video: String, model: String, pieces: List<Pair<Int, Int>>, asks: List<WatchAsk>, prefix: String, seed: Long, telling: Telling = Telling.FULL): String {
        val nodes = JSONObject()
        nodes.put("1", node("LoadVideo", JSONObject().put("file", video)))
        nodes.put("2", node("GetVideoComponents", JSONObject().put("video", link("1", 0))))
        nodes.put("3", loader(model))
        pieces.forEachIndexed { i, (start, length) ->
            nodes.put("${100 + i}", node("ImageFromBatch", JSONObject().put("image", link("2", 0)).put("batch_index", start).put("length", length)))
        }
        asks.forEachIndexed { n, asked ->
            val ask = ask(question(pieces.size, asked, telling), seed, room(asked, telling))
            pieces.indices.forEach { i -> ask.put("videos.video${i + 1}", link("${100 + i}", 0)) }
            nodes.put("${1000 + n}", node(NODE, ask))
            nodes.put("${2000 + n}", saveText(FOLDER, answerPrefix(prefix, n), "${1000 + n}"))
        }
        return JSONObject().put("nodes", nodes).toString()
    }

    private fun joined(before: String, more: String) = before.trimEnd().let { if (it.isEmpty() || it.last() in ".!?") it else "$it." } + " " + more

    private val sectionOf = mapOf("PLACE" to "Scene", "CAMERA" to "Camera", "LIGHT" to "Lighting", "LIGHTING" to "Lighting", "STYLE" to "Style", "SOUND" to "Sound")

    /** The [answer] to [ask] as cards. */
    fun read(answer: String, ask: WatchAsk, telling: Telling, newId: () -> String): List<Card> {
        val look = ask.look ?: return read(answer, telling, newId)
        return PhotoPlan.readClip(answer, look.button, newId)
    }

    /** The model's [answer] as cards, their ids from [newId]. An answer in no form it was asked for is one action card. */
    fun read(answer: String, telling: Telling = Telling.SHORT, newId: () -> String): List<Card> {
        val cards = mutableListOf<Card>()
        val people = mutableListOf<Card>()
        for (line in answer.lines()) {
            val parts = line.replace("*", "").trim().trimStart('-', '•', ' ').trim('|').split('|').map { it.trim() }
            if (parts.size < 2) {
                // A long description that went on under its line
                val more = parts[0]
                val last = cards.lastOrNull()
                if (telling != Telling.SHORT && last != null && more.isNotEmpty()) {
                    val longer = last.copy(text = joined(last.text, more), plural = if (last.plural.isEmpty()) "" else joined(last.plural, more))
                    cards[cards.lastIndex] = longer
                    if (last.isPerson) people[people.lastIndex] = longer
                }
                continue
            }
            val label = parts[0].uppercase().trimEnd(':').replace(Regex("\\s*\\d+$"), "")
            when (label) {
                "PERSON" -> if (parts.size >= 3) {
                    val sex = when {
                        Regex("\\b(woman|girl|female|lady)\\b", RegexOption.IGNORE_CASE).containsMatchIn(parts[1]) -> Sex.FEMALE
                        Regex("\\b(man|boy|male)\\b", RegexOption.IGNORE_CASE).containsMatchIn(parts[1]) -> Sex.MALE
                        else -> Sex.UNSET
                    }
                    val card = Card(newId(), "People", parts[2].trimEnd('.'), parts.getOrElse(3) { "" }.trimEnd('.'), kind = CardKind.PERSON, sex = sex, seen = true)
                    people += card
                    cards += card
                }
                "ACTION" -> {
                    val text = parts.last().removePrefix("They ").removePrefix("they ")
                    if (text.isEmpty()) continue
                    val names = parts[1].lowercase()
                    val by = if (parts.size < 3) emptyList() else people.filter { it.name.isNotEmpty() && it.name.lowercase() in names }
                    val words = "${Card.SUBJECT} " + if (text.first().isUpperCase() && !text.startsWith("I ")) text.replaceFirstChar { it.lowercase() } else text
                    cards += Card(
                        newId(), "Actions", if (parts.size >= 4) parts[2].trimEnd('.') else Card.nameFor(text), words,
                        plural = if (by.size > 1) words else "", pair = by.size > 1, by = by.map { it.id }, seen = true
                    )
                }
                else -> {
                    val section = sectionOf[label] ?: continue
                    val text = parts.last()
                    if (text.isEmpty()) continue
                    cards += Card(newId(), section, if (parts.size >= 3) parts[1].trimEnd('.') else Card.nameFor(text), text, seen = true)
                }
            }
        }
        if (cards.isEmpty() && answer.isNotBlank()) {
            val text = answer.trim().replace(Regex("\\s+"), " ")
            cards += Card(newId(), "Actions", Card.nameFor(text), text, seen = true)
        }
        return cards
    }
}

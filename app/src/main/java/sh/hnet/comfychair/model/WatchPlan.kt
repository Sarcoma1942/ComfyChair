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
 * Something the watcher can be asked to look at hardest, the user's own or a ready-made one.
 *
 * @param words What the model is told to look for; the [name] says it when they're left empty
 */
data class WatchLook(val id: String, val name: String, val words: String) {
    /** What the model is told, fit for a list on one line. */
    val asked: String get() = words.ifBlank { name }.trim().replace(Regex("\\s+"), " ").trimEnd('.', ';', ' ')

    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("words", words)

    companion object {
        /** The ready-made ones and the words they start with. Their ids are what the Watch list of build 67 saved. */
        const val PEOPLE = "PEOPLE"
        const val CLOTHES = "CLOTHES"
        const val MOVEMENT = "MOVEMENT"
        const val CAMERA = "CAMERA"
        const val BACKGROUND = "BACKGROUND"
        val READY_MADE = linkedMapOf(
            PEOPLE to "who the people are, their faces, hair and build",
            CLOTHES to "what each person wears, with colours and materials",
            MOVEMENT to "every movement and gesture, in the order they happen",
            CAMERA to "the camera's angle, framing and movement, and any cuts",
            BACKGROUND to "the place, the background and the objects in it"
        )

        fun fromJson(o: JSONObject): WatchLook? =
            WatchLook(o.optString("id").ifEmpty { return null }, o.optString("name"), o.optString("words"))

        fun listFromJson(array: JSONArray): List<WatchLook> =
            (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(::fromJson) }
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

    /** How long the answers get at most */
    private fun room(telling: Telling): Int = when (telling) {
        Telling.SHORT -> 2048
        Telling.FULL -> 3072
        Telling.LONG, Telling.CLOSE_UP -> 5000
    }

    fun question(pieces: Int, looks: List<WatchLook>, telling: Telling = Telling.SHORT): String = buildString {
        val one = when (telling) {
            Telling.SHORT -> "one sentence"
            Telling.FULL -> "three or four full sentences"
            Telling.LONG, Telling.CLOSE_UP -> "a full paragraph of six to eight sentences"
        }
        if (pieces > 1) {
            append("These $pieces videos are consecutive pieces of ONE short clip, in order. ")
            append("Watch them as one clip: the end of each piece is the start of the next. Never mention the pieces.\n")
        } else {
            append("Watch this short clip.\n")
        }
        append("Describe it so that it could be filmed again. Write only what can be seen, in plain English.\n")
        val asked = looks.map { it.asked }.filter { it.isNotEmpty() }
        if (asked.isNotEmpty()) {
            append("Look hardest at: ${asked.joinToString("; ")}. ")
            append("Write what you see of it in whichever of the lines below it belongs to.\n")
            if (asked.any(Telling::saidIn)) append("Where that says how much to write, write that much, still on the one line, whatever is said below.\n")
        }
        if (telling != Telling.SHORT) {
            append("Be very specific: name exact shades, shapes, sizes, materials and textures, and where each thing is. For movements say which hand, leg or side, how fast, and how they begin and end. ")
            append("Every sentence adds something new that can be seen. Never guess, and never write \"appears to be\".\n")
        }
        append(
            """
            |Answer only with lines in these forms, the parts separated by |, nothing else:
            |PERSON | man or woman | a short name such as Man in coat | what they look like${if (telling == Telling.SHORT) "" else ", in $one"}, starting with the word with
            |PLACE | short name | $one on where it is${if (telling == Telling.SHORT) "" else " and everything in it"}
            |ACTION | the short names of who does it, separated by commas | short name of the action | what they do${if (telling == Telling.SHORT) "" else if (telling == Telling.FULL) ", in one or two sentences" else ", in three or four sentences"}
            |CAMERA | short name | $one on the angle, framing and movement
            |LIGHT | short name | $one
            |STYLE | short name | $one on the look
            |SOUND | short name | the sounds this would make
            |One PERSON line for each main person, at most 4. One ACTION line for each thing that happens, in order, at most 12.
            |In an ACTION line, start with the verb: "runs along the platform" for one person, "hug each other" for several.
            |Short names have at most four words. One line each for PLACE, CAMERA, LIGHT, STYLE and SOUND.
            """.trimMargin()
        )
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

    /** Saves what node 4 wrote as a file in [folder] of ComfyUI's output. */
    internal fun saveText(folder: String, prefix: String): JSONObject =
        node("SaveText", JSONObject().put("text", link("4", 0)).put("filename_prefix", "$folder/$prefix").put("format", "txt"))

    /** The job: the uploaded [video] cut into [pieces], watched by [model], its notes saved as [prefix]. */
    fun workflow(video: String, model: String, pieces: List<Pair<Int, Int>>, question: String, prefix: String, seed: Long, telling: Telling = Telling.SHORT): String {
        val nodes = JSONObject()
        nodes.put("1", node("LoadVideo", JSONObject().put("file", video)))
        nodes.put("2", node("GetVideoComponents", JSONObject().put("video", link("1", 0))))
        nodes.put("3", loader(model))
        val ask = ask(question, seed, room(telling))
        pieces.forEachIndexed { i, (start, length) ->
            val id = (100 + i).toString()
            nodes.put(id, node("ImageFromBatch", JSONObject().put("image", link("2", 0)).put("batch_index", start).put("length", length)))
            ask.put("videos.video${i + 1}", link(id, 0))
        }
        nodes.put("4", node(NODE, ask))
        nodes.put("5", saveText(FOLDER, prefix))
        return JSONObject().put("nodes", nodes).toString()
    }

    private fun joined(before: String, more: String) = before.trimEnd().let { if (it.isEmpty() || it.last() in ".!?") it else "$it." } + " " + more

    private val sectionOf = mapOf("PLACE" to "Scene", "CAMERA" to "Camera", "LIGHT" to "Lighting", "LIGHTING" to "Lighting", "STYLE" to "Style", "SOUND" to "Sound")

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

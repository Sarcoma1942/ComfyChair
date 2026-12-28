package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject

/** What a point of a clip's check is about. */
enum class CheckKind { PERSON, CLOTHES, ACTION, PLACE, PERIOD, STYLE, BODIES, CUTS }

/**
 * One thing a clip should have, or shouldn't.
 *
 * @param name Whose it is or what it's called, for the user: a person's name, or a card's
 * @param plan What the model is told should be so
 * @param good Whether it is so; null while that isn't known
 * @param seen What the model saw instead, in its words
 */
data class CheckPoint(val kind: CheckKind, val name: String, val plan: String, val good: Boolean? = null, val seen: String = "") {
    fun toJson(): JSONObject = JSONObject().put("kind", kind.name).put("name", name).put("plan", plan).put("seen", seen).apply { good?.let { put("good", it) } }

    companion object {
        fun fromJson(o: JSONObject): CheckPoint? = CheckPoint(
            CheckKind.entries.firstOrNull { it.name == o.optString("kind") } ?: return null, o.optString("name"), o.optString("plan"),
            if (o.has("good")) o.optBoolean("good") else null, o.optString("seen")
        )
    }
}

/**
 * The check of one clip.
 *
 * @param promptId The job that answers, while it's on its way
 * @param file What the answer is called on the server
 * @param done It has been answered
 * @param fine The user has looked and finds nothing wrong with it
 * @param failed It couldn't be answered
 */
data class ClipCheck(
    val points: List<CheckPoint>, val promptId: String? = null, val file: String = "", val done: Boolean = false, val fine: Boolean = false, val failed: Boolean = false
) {
    val busy: Boolean get() = !done && !failed

    /** What seems to have gone wrong. Somebody who isn't there can't wear or do anything either. */
    val wrong: List<CheckPoint>
        get() {
            val missing = points.filter { it.kind == CheckKind.PERSON && it.good == false }.map { it.name }
            return points.filter { it.good == false && !(it.kind == CheckKind.CLOTHES && it.name in missing) }
        }

    /** It's worth the user's while to look at the clip. */
    val flagged: Boolean get() = done && !fine && wrong.isNotEmpty()

    fun toJson(): JSONObject = JSONObject().put("points", JSONArray().apply { points.forEach { put(it.toJson()) } })
        .put("promptId", promptId.orEmpty()).put("file", file).put("done", done).put("fine", fine).put("failed", failed)

    companion object {
        fun fromJson(o: JSONObject): ClipCheck {
            val points = o.optJSONArray("points") ?: JSONArray()
            val promptId = o.optString("promptId").ifEmpty { null }
            val done = o.optBoolean("done")
            return ClipCheck(
                (0 until points.length()).mapNotNull { i -> points.optJSONObject(i)?.let(CheckPoint::fromJson) }, promptId, o.optString("file"), done, o.optBoolean("fine"),
                // Sending it ended with the app
                o.optBoolean("failed") || (!done && promptId == null)
            )
        }
    }
}

/**
 * Having a finished clip looked at by the model that watches videos: what it's asked, from the cards the clip was made
 * with, and its answer.
 */
object CheckPlan {
    /** The folder of the server's output the answers are saved in */
    const val FOLDER = "comfychair_checks"
    private const val MAX_LENGTH = 1500
    /** Enough of a long description to tell by */
    private const val MAX_WORDS = 45
    /** Pictures of people are only to know them by */
    private const val MAX_EDGE = 640

    /**
     * What to look for in a clip made with [board].
     *
     * @param descriptions What the library says each person looks like, by their card's id
     * @param wardrobes What each person has to wear, by their card's id
     */
    fun points(board: Board, descriptions: Map<String, String> = emptyMap(), wardrobes: Map<String, Wardrobe> = emptyMap()): List<CheckPoint> {
        val points = mutableListOf<CheckPoint>()
        val names = names(board)
        // By their names, which the model is told, instead of H3's numbers
        fun said(text: String) = Regex("<Subject (\\d+)>").replace(text) { m -> names.getOrNull(m.groupValues[1].toInt() - 1) ?: m.value }
        board.people.forEachIndexed { i, person ->
            val looks = short((descriptions[person.id] ?: person.text).trim().trimEnd('.'), 25)
            points += CheckPoint(CheckKind.PERSON, names[i], "${names[i]} can be seen: a ${person.sex.noun}" + if (looks.isEmpty()) "." else ", $looks.")
        }
        // A prompt of the user's own may say anything
        if (board.own?.on != true) {
            board.people.forEachIndexed { i, person ->
                (BoardPrompt.worn(person, board, wardrobes[person.id]).map { it.text.replace(Card.SUBJECT, names[i]).replace(Card.HIS, person.sex.his) } +
                    board.of(person).filter { it.section == "People" }.map { said(BoardPrompt.words(it.copy(by = listOf(person.id), inTurn = true), board)) })
                    .filter { it.isNotBlank() }.forEach { points += CheckPoint(CheckKind.CLOTHES, names[i], sentence(short(it))) }
            }
            board.cards.filter { it.kind == CardKind.WORDS && it.section == "Actions" }.forEach { card ->
                val words = said(BoardPrompt.words(card, board)).removePrefix("At the same moment, ")
                if (words.isNotBlank()) points += CheckPoint(CheckKind.ACTION, card.name, sentence(short(words)))
            }
            board.cards.filter { it.kind == CardKind.WORDS && it.section == "Scene" }.forEach { card ->
                if (card.text.isNotBlank()) points += CheckPoint(CheckKind.PLACE, card.name, sentence(short(said(BoardPrompt.words(card, board)))))
            }
            Periods.of(board)?.let { points += CheckPoint(CheckKind.PERIOD, it.name, Periods.short(it.text) + " Nothing in view is clearly from a later time.") }
            board.cards.filter { it.kind == CardKind.WORDS && it.section == "Style" && Looks.redraws(it.text) }.forEach { card ->
                points += CheckPoint(CheckKind.STYLE, card.name, sentence(short(card.text)))
            }
        }
        points += CheckPoint(CheckKind.BODIES, "", "Every body, face and hand is formed as it should be the whole time: no extra or missing arms, legs or heads, nobody there twice, nobody melting, merging or turning into somebody else.")
        points += CheckPoint(CheckKind.CUTS, "", "It is one steady shot: no sudden jump to another picture, no broken or garbled frames, nobody popping in or out of thin air.")
        return points
    }

    /** What each person of [board] is called, each differently. */
    fun names(board: Board): List<String> {
        val used = HashMap<String, Int>()
        return board.people.map { person ->
            val name = person.name.trim().replace('|', ' ').ifEmpty { "The ${person.sex.noun}" }
            val n = used.merge(name, 1, Int::plus)!!
            if (n == 1) name else "$name $n"
        }
    }

    private fun sentence(text: String): String = text.trim().let { if (it.isEmpty() || it.last() in ".!?…") it else "$it." }

    /** The start of [text], as far as whole sentences go if there's one. */
    private fun short(text: String, most: Int = MAX_WORDS): String {
        val words = text.trim().replace('|', ' ').split(Regex("\\s+"))
        if (words.size <= most) return words.joinToString(" ")
        val start = words.take(most).joinToString(" ")
        val end = Regex("[.!?](?=\\s)").findAll(start).lastOrNull()?.range?.last
        return if (end != null) start.take(end + 1) else start.trimEnd(',', ';', ':') + "…"
    }

    /**
     * What the model is asked.
     *
     * @param pictured Who the pictures show that go along, in their order
     */
    fun question(points: List<CheckPoint>, pieces: Int, pictured: List<String> = emptyList()): String = buildString {
        if (pictured.isNotEmpty()) {
            append(if (pictured.size == 1) "The picture shows what ${pictured[0]} looks like. " else "The ${pictured.size} pictures show, in this order, what ${pictured.joinToString(", ")} look like. ")
            append("They are only there to know people by: their clothes and surroundings in a picture don't count.\n")
        }
        if (pieces > 1) append("The $pieces videos are consecutive pieces of ONE short clip, in order. Watch them as one clip and never mention the pieces.\n")
        else append("Watch this short clip.\n")
        append("It was made by a computer from a plan, and it may have gone wrong. Compare what can really be seen with each point of the plan:\n\n")
        points.forEachIndexed { i, point -> append("${i + 1}. ${point.plan}\n") }
        append(
            """
            |
            |Answer with one line for each point, ${points.size} in all, and nothing else, in this form:
            |number | what the clip really shows of it, in 4 to 15 words | YES, NO or UNSURE
            |Look first, then judge: the second part says only what you see yourself, without repeating the plan.
            |YES: it is as planned. Small differences, such as a slightly other shade, pose or order, are still YES, and so is something that is only partly in view.
            |NO: it is clearly different, missing or broken, so that anyone would notice.
            |UNSURE: it can't be told from the clip.
            """.trimMargin()
        )
    }

    private val line = Regex("^\\W*(\\d{1,2})\\s*[|.):]+\\s*(.*)$")
    private val verdict = Regex("\\b(YES|NO|UNSURE)\\b")
    /** It may well judge first: "NO - she isn't there" */
    private val judged = Regex("^(YES|NO|UNSURE)\\s*(?:[-–—:;,.]+\\s*|$)")

    private fun CheckPoint.judged(word: String?, seen: String): CheckPoint {
        val good = when (word) { "YES" -> true; "NO" -> false; else -> null }
        return copy(good = good, seen = if (good == false && repeats(seen)) "" else seen)
    }

    /** What was "seen" is only the plan over again, which would say the opposite of the verdict. */
    private fun CheckPoint.repeats(seen: String): Boolean {
        fun words(text: String) = text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.toSet()
        // The other plans say what else it might be, such as other clothes, in much the same words
        if (kind != CheckKind.BODIES && kind != CheckKind.CUTS) return false
        val said = words(seen)
        return said.isNotEmpty() && said.count(words(plan)::contains) >= said.size * 0.6
    }

    /** [points] with what the [answer] says of them; null when it says nothing of any. */
    fun read(answer: String, points: List<CheckPoint>): List<CheckPoint>? {
        val found = HashMap<Int, CheckPoint>()
        for (text in answer.lines()) {
            val m = line.find(text.replace("*", "").trim()) ?: continue
            val i = m.groupValues[1].toInt() - 1
            val point = points.getOrNull(i) ?: continue
            if (i in found) continue
            val parts = m.groupValues[2].split('|').map { it.trim() }.filter { it.isNotEmpty() }
            val at = parts.indexOfLast { part -> verdict.containsMatchIn(part) && Telling.count(part) <= 3 }
            val first = parts.withIndex().firstNotNullOfOrNull { (k, part) -> judged.find(part)?.let { k to it } }
            if (first != null) {
                val (k, start) = first
                val rest = parts.mapIndexed { n, part -> if (n == k) part.drop(start.value.length) else part }.filter { it.isNotEmpty() }
                found[i] = point.judged(start.groupValues[1], rest.joinToString(" "))
                continue
            }
            // Without its sign it's the last word
            val said = if (at >= 0) verdict.find(parts[at]) else parts.lastOrNull()?.let { verdict.findAll(it).lastOrNull()?.takeIf { v -> it.length - v.range.last <= 2 } }
            val seen = (if (at >= 0) parts.filterIndexed { k, _ -> k != at }.joinToString(" ") else parts.joinToString(" ").let { all -> said?.let { all.removeSuffix(".").removeSuffix(it.value) } ?: all })
                .trim(' ', ',', ';', '-')
            found[i] = point.judged(said?.value, seen)
        }
        if (found.values.none { it.good != null || it.seen.isNotEmpty() }) return null
        return points.mapIndexed { i, point -> found[i] ?: point }
    }

    /** How a clip of [frames] frames at [fps] is cut up for the model. */
    fun pieces(frames: Int, fps: Double): List<Pair<Int, Int>> = WatchPlan.pieces(frames, fps, Closeness.CLOSE)

    /** The job that looks at a clip there is already: the uploaded [video], with [pictures] of the people in it. */
    fun workflow(video: String, model: String, pieces: List<Pair<Int, Int>>, pictures: List<String>, question: String, file: String, seed: Long): String {
        val nodes = JSONObject()
        nodes.put("1", WatchPlan.node("LoadVideo", JSONObject().put("file", video)))
        nodes.put("2", WatchPlan.node("GetVideoComponents", JSONObject().put("video", WatchPlan.link("1", 0))))
        nodes.put("3", WatchPlan.loader(model))
        val shown = pictures.mapIndexed { i, name ->
            nodes.put("${50 + i}", WatchPlan.node("LoadImage", JSONObject().put("image", name)))
            WatchPlan.link("${50 + i}", 0)
        }
        look(nodes, "4", "3", WatchPlan.link("2", 0), pieces, shown, question, file, seed)
        return JSONObject().put("nodes", nodes).toString()
    }

    /** Adds to [nodes] what looks at [images] with the model loaded by [loader], under ids that start with [id]. [seed] may be a link. */
    internal fun look(
        nodes: JSONObject, id: String, loader: String, images: JSONArray, pieces: List<Pair<Int, Int>>, pictures: List<JSONArray>, question: String, file: String, seed: Any
    ) {
        val ask = WatchPlan.ask(question, 0, MAX_LENGTH).put("clip", WatchPlan.link(loader, 0)).put("sampling_mode.temperature", 0.2).put("sampling_mode.seed", seed)
        pictures.forEachIndexed { i, picture ->
            nodes.put("${id}_who$i", WatchPlan.node("ImageScaleToMaxDimension", JSONObject().put("image", picture).put("upscale_method", "area").put("largest_size", MAX_EDGE)))
            ask.put("images.image${i + 1}", WatchPlan.link("${id}_who$i", 0))
        }
        pieces.forEachIndexed { i, (start, length) ->
            nodes.put("${id}_piece$i", WatchPlan.node("ImageFromBatch", JSONObject().put("image", images).put("batch_index", start).put("length", length)))
            ask.put("videos.video${i + 1}", WatchPlan.link("${id}_piece$i", 0))
        }
        nodes.put(id, WatchPlan.node(WatchPlan.NODE, ask))
        nodes.put("${id}_save", WatchPlan.node("SaveText", JSONObject().put("text", WatchPlan.link(id, 0)).put("filename_prefix", "$FOLDER/$file").put("format", "txt")))
    }
}

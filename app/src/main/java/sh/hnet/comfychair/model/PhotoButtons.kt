package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * A button that takes one thing from a picture and makes a card of it: a picture is dropped on it, the vision model
 * describes what it's for, and the words become a card.
 *
 * @param look What the model is to look at, in the user's own words
 * @param telling How much is written, unless [look] says so itself
 * @param section Where the card goes (PromptSections.ALL); one of People or Actions is said of a person
 */
data class PhotoButton(val id: String, val name: String, val look: String, val section: String, val telling: Telling = Telling.FULL) {
    val ofPerson: Boolean get() = section == "People" || section == "Actions"

    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("look", look).put("section", section).put("telling", telling.name)

    companion object {
        /** The rows a button's card can go to: a picture says nothing about sounds. */
        val SECTIONS = listOf("People", "Scene", "Actions", "Camera", "Lighting", "Style")

        fun fromJson(o: JSONObject): PhotoButton? = PhotoButton(
            id = o.optString("id").ifEmpty { return null },
            name = o.optString("name"),
            look = o.optString("look"),
            section = o.optString("section").takeIf { it in SECTIONS } ?: return null,
            telling = Telling.of(o.optString("telling"))
        )

        fun listFromJson(array: JSONArray?): List<PhotoButton> =
            if (array == null) emptyList() else (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(::fromJson) }

        /** The buttons to start with, to change or remove like any other. */
        val READY_MADE = listOf(
            PhotoButton("ready_clothes", "Clothes", "Everything the person wears: each garment with its cut, colour, pattern and material, then shoes, bag and jewellery.", "People"),
            PhotoButton("ready_hair", "Hair", "The person's hairstyle: length, colour, texture, parting or fringe, and how it is worn, such as loose, tied back or braided.", "People"),
            PhotoButton("ready_place", "Place", "The place and the background: where it is, the main objects, the weather or time of day. Leave the people out.", "Scene"),
            PhotoButton("ready_pose", "Pose", "How the person holds their body: standing, sitting or lying, the arms, hands and legs, the tilt of the head and where they look.", "Actions"),
            PhotoButton("ready_style", "Light and style", "The light and the look: where the light comes from and its colour, the colours of the picture, contrast, grain, and what kind of picture it is.", "Style")
        )
    }
}

/** Having a picture described by the vision model for a [PhotoButton]: what it's asked, and its answer as a card. */
object PhotoPlan {
    /** The folder of ComfyUI's output the words are saved in */
    const val FOLDER = "comfychair_photo"

    /** Room for three long paragraphs; a short answer ends by itself */
    internal const val MAX_LENGTH = 2000

    /** What to look closely at for a card of each section, so the user needn't spell it out. */
    private val CLOSELY = mapOf(
        "People" to "Work from the top down. For every part of it: the exact shade, the shape and length, the pattern, the material or texture, how it sits on the body, and the small details that set it apart, such as fastenings, edges, folds or wear.",
        "Scene" to "Go through the foreground, the middle and the background. For every main thing: what it is, where it stands, its exact colour, material and condition. Then the floor, walls or sky, the weather or time of day, and where the light falls.",
        "Actions" to "Go through the whole body: how the weight is carried, each leg, the back and shoulders, each arm, what each hand does and touches, the tilt of the head, and where the eyes look.",
        "Camera" to "Say how much of the subject is in the picture, how high the camera is and at what angle, how near it seems, what is sharp and what is blurred, and where in the picture the subject is.",
        "Lighting" to "Say where each light comes from, whether it is hard or soft, its exact colour, where the brightest parts are, how dark the shadows are and where they fall, and any reflections or haze.",
        "Style" to "Say what kind of picture it is, where the light comes from and its colour, the main colours by their exact shade, how strong the contrast is, how deep the shadows are, how sharp or grainy it is, and what is blurred."
    )

    /** The same for a clip, where what changes matters most. */
    private val CLOSELY_CLIP = CLOSELY + mapOf(
        "Actions" to "Say which body part moves, from where to where, how fast, the name of the thing it touches, and how it ends, in the order it happens.",
        "Camera" to "Compare the first moment with the last: how near the camera is, how high and at what angle, whether it pans, tilts, follows, moves in or out or stays still, how fast, what is sharp, and every cut to another view."
    )

    /**
     * What each paragraph of a close-up is for. Asked for one by one, the model keeps finding more to say about a single
     * thing, where "be detailed" makes it wander off to the rest of the picture.
     */
    private const val CLOSE_UP =
        "Paragraph 1, shape and position: exactly where it is and which way it faces, its size next to what is around it, its proportions, how symmetrical it is and where it isn't, and the line of every edge, curve and contour that can be seen.\n" +
        "Paragraph 2, surface and fine detail: the exact shades and where one turns into another, the texture, and every small mark, line, crease, fold, seam or flaw, saying where each one is and what it looks like. On skin that means redness, pores, veins, freckles and fine hairs; on cloth or an object the weave, grain, stitching, scratches and wear.\n" +
        "Paragraph 3, light and surroundings: where the light falls on it, its highlights and shadows, whether it looks dry, damp, matt or shiny, and what touches or surrounds it, such as skin, clothing or background, and how the two meet."

    /** What a card of a person mustn't say, unless the button is about just that. */
    private fun leftOut(button: PhotoButton): String {
        val asked = "${button.name} ${button.look}".lowercase()
        fun wanted(vararg words: String) = words.any { Regex("\\b$it").containsMatchIn(asked) }
        // From very near, what surrounds it belongs to the description
        val near = button.telling == Telling.CLOSE_UP
        val left = listOfNotNull(
            "clothes".takeIf { !near && button.section == "Actions" && !wanted("cloth", "wear", "outfit", "dress") },
            "face".takeIf { !near && !wanted("face", "facial", "make-?up", "eye", "lip", "mouth", "nose", "beard", "expression", "skin", "smil", "look like", "looks like") },
            "age".takeIf { !wanted("age\\b", "old\\b", "young") },
            "name"
        )
        return "Don't mention their " + (if (left.size == 1) left[0] else left.dropLast(1).joinToString(", ") + " or " + left.last()) + "."
    }

    /** Whether the button's own words say how long the description is to be. */
    private fun ownLength(button: PhotoButton) = Telling.saidIn(button.look)

    private fun length(button: PhotoButton): String = when {
        ownLength(button) -> "exactly as long as it says above under what to describe"
        button.telling == Telling.SHORT -> if (button.section == "Actions") "one sentence" else "one or two full sentences"
        button.telling == Telling.FULL -> "one full paragraph of five to seven sentences"
        button.telling == Telling.CLOSE_UP -> "three full paragraphs of at least four sentences each, in the order above and without headings"
        else -> "two or three full paragraphs of at least five sentences each"
    }

    /**
     * @param again An answer before this one was too thin
     * @param pieces For a clip instead of a picture: how many pieces of it are shown
     */
    fun question(button: PhotoButton, again: Boolean = false, pieces: Int? = null): String = buildString {
        if (pieces != null) append(WatchPlan.shown(pieces)).append("Describe ONE thing in it, for someone who can't see it but has to film it again exactly.\n")
        else append("Look at this picture and describe ONE thing in it, for someone who can't see it but has to recreate it exactly.\n")
        append("What to describe: ${button.name}. ${button.look.trim()}\n")
        append("Follow those words closely and describe nothing else.\n")
        if (button.telling == Telling.CLOSE_UP && !ownLength(button)) {
            append("Describe it as if through a magnifying glass, and stay with that one thing from the first sentence to the last. Every sentence adds something new that can be seen.\n$CLOSE_UP\n")
        } else if (button.telling != Telling.SHORT || ownLength(button)) (if (pieces != null) CLOSELY_CLIP else CLOSELY)[button.section]?.let {
            append("Be very specific, as far as it belongs to what you describe. $it Every sentence adds something new that can be seen.\n")
        }
        if (pieces != null) append("In plain English, exact about colours, shapes and materials. ${WatchPlan.PLAINLY}\n")
        else append("Write only what can be seen, in plain English, exact about colours, shapes and materials. Leave out what can't be seen; never guess, and never write \"appears to be\".\n")
        append("\n")
        if (pieces != null) {
            if (button.section == "Actions") append("First write down what you see of it, moment by moment, in lines of this form, one for each second or so, at most 8:\n${WatchPlan.MOMENTS}\nThose are only notes. Then write the real answer from them, longer and in full sentences, in this form:\n")
            else append("Answer in this form and nothing else:\n")
            append("CARD | a short name of at most four words | the description\n")
            if (button.ofPerson) append("If it goes for more than one person, write a CARD line for each, at most 4, its short name saying who it is, such as Man in coat. Never the same person twice.\n")
        } else append("Answer in this form and nothing else: a short name of at most four words, then the sign |, then the description.\n")
        append("The description is ${length(button)}")
        when (button.section) {
            "People" -> append(". It is about the person: its first word is wears or has, and it says They where the person is named again. ${leftOut(button)}")
            "Actions" -> append(". It is about the person and starts with a verb such as stands, sits or holds, and it says They where the person is named again. ${leftOut(button)}")
            else -> append(", in full sentences.")
        }
        if (again) append("\nA description before this one was far too short. Take your time and write at least ${enough(button) + 25} words.")
    }

    /** How many words the description needs at least. */
    private fun enough(button: PhotoButton): Int =
        if (!ownLength(button)) button.telling.thin else if (Regex("paragraph", RegexOption.IGNORE_CASE).containsMatchIn(button.look)) Telling.FULL.thin else 0

    /** Whether [card] says much less than [button] asks for, so that it's worth asking once more. */
    fun isThin(card: Card, button: PhotoButton): Boolean = Telling.count(card.plainText) < enough(button)

    /** The answer as a card for the library, or null when there is nothing in it. */
    fun read(answer: String, button: PhotoButton, id: String): Card? {
        val lines = answer.lines().map { it.replace("*", "").trim().trimStart('|', '-', '•', ' ').trimEnd() }.filter { it.trim('|', ' ').isNotEmpty() }
        if (lines.isEmpty()) return null
        val at = lines.indexOfFirst { '|' in it }.takeIf { it >= 0 }
        // A name on a line of its own, with the description under it, has lost its sign
        val short = button.telling == Telling.SHORT && !ownLength(button)
        val nameFirst = at == null && !short && lines.size > 1 && Telling.count(lines[0]) <= 5 && lines[0].last() !in ".!?" &&
            (lines[1].first().isUpperCase() || Regex("^(?:wears|has|stands|sits|lies|holds|leans|kneels)\\b").containsMatchIn(lines[1]))
        val name = (at?.let { lines[it].substringBefore('|') } ?: if (nameFirst) lines[0] else "").trim().trimEnd('.', ':')
        val told = when {
            at != null -> listOf(lines[at].substringAfter('|')) + if (short && lines[at].substringAfter('|').isNotBlank()) emptyList() else lines.drop(at + 1)
            nameFirst -> lines.drop(1)
            else -> lines
        }
        var words = told.joinToString(" ").replace('|', ' ').replace(Regex("\\s+"), " ").trim()
        if (!short) words = Telling.whole(words)
        if (words.isEmpty()) return null
        if (button.ofPerson) {
            words = words.replaceFirst(Regex("^(the |a )?(person|woman|man|girl|boy|she|he|they) (is )?(?=[a-z])", RegexOption.IGNORE_CASE), "")
            // "They wear" and "They have" once the start is gone
            words = words.replaceFirst(Regex("^wear (?=\\w)", RegexOption.IGNORE_CASE), "wears ").replaceFirst(Regex("^have (?=\\w)", RegexOption.IGNORE_CASE), "has ")
            if (button.section == "People" && !Regex("^(wears|wearing|has|is)\\b", RegexOption.IGNORE_CASE).containsMatchIn(words)) words = "has " + words.replaceFirstChar { it.lowercase() }
            words = "${Card.SUBJECT} " + words.replaceFirst(Regex("^wearing\\b", RegexOption.IGNORE_CASE), "wears").replaceFirstChar { it.lowercase() }
        }
        return Card(id, button.section, name.ifEmpty { button.name }.let { if (it.length > 40) Card.nameFor(it) else it }, words)
    }

    /** The [answer] about a clip: a card, or one for each person it's about. */
    fun readClip(answer: String, button: PhotoButton, newId: () -> String): List<Card> {
        val card = Regex("^CARD(?: \\d+)?\\s*[|:]\\s*", RegexOption.IGNORE_CASE)
        val named = Regex("^[^|]{1,60}\\|\\s*\\S")
        // "Man in coat: holds a phone" has lost its sign
        val colon = Regex("^([^|:.,]{2,30}):\\s+(?=\\S)")
        val parts = mutableListOf<String>()
        answer.lines().map { it.replace("*", "").trim().trimStart('|', '-', '•', ' ') }.filter { it.isNotBlank() && !WatchPlan.isMoment(it) }.forEach { written ->
            var line = written.replaceFirst(card, "")
            if (button.ofPerson && '|' !in line) line = line.replaceFirst(colon, "$1 | ")
            if (parts.isEmpty() || card.containsMatchIn(written) || (button.ofPerson && named.containsMatchIn(line) && '|' in parts.last())) parts += line
            else parts[parts.lastIndex] += "\n" + line
        }
        return parts.mapNotNull { read(it, button, newId()) }.map { it.copy(seen = true) }
    }

    /** The job: the uploaded picture shown to [model], its words saved as [prefix]. */
    fun workflow(picture: String, model: String, question: String, prefix: String, seed: Long): String {
        val nodes = JSONObject()
        nodes.put("1", WatchPlan.node("LoadImage", JSONObject().put("image", picture)))
        nodes.put("3", WatchPlan.loader(model))
        nodes.put("4", WatchPlan.node(WatchPlan.NODE, WatchPlan.ask(question, seed, MAX_LENGTH).put("images.image1", WatchPlan.link("1", 0))))
        nodes.put("5", WatchPlan.saveText(FOLDER, prefix))
        return JSONObject().put("nodes", nodes).toString()
    }
}

package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * A button that takes one thing from a picture and makes a card of it: a picture is dropped on it, the vision model
 * describes what it's for, and the words become a card.
 *
 * @param look What the model is to look at, in the user's own words
 * @param section Where the card goes (PromptSections.ALL); one of People or Actions is said of a person
 */
data class PhotoButton(val id: String, val name: String, val look: String, val section: String) {
    val ofPerson: Boolean get() = section == "People" || section == "Actions"

    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("look", look).put("section", section)

    companion object {
        /** The rows a button's card can go to: a picture says nothing about sounds. */
        val SECTIONS = listOf("People", "Scene", "Actions", "Camera", "Lighting", "Style")

        fun fromJson(o: JSONObject): PhotoButton? = PhotoButton(
            id = o.optString("id").ifEmpty { return null },
            name = o.optString("name"),
            look = o.optString("look"),
            section = o.optString("section").takeIf { it in SECTIONS } ?: return null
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

    fun question(button: PhotoButton): String = buildString {
        append("Look at this picture and describe ONE thing in it, for someone who can't see it.\n")
        append("What to describe: ${button.name}. ${button.look}\n")
        append("Describe nothing else. Write only what can be seen, in plain English, exact about colours, shapes and materials.\n")
        append("Answer with exactly one line, two parts separated by |, nothing else:\n")
        append("a short name of at most four words | ")
        when (button.section) {
            "People" -> append("one or two sentences about the person, the first word being wears or has, and saying They where the person is named again. Don't mention their face, age or name.")
            "Actions" -> append("one sentence about the person, starting with a verb such as stands, sits or holds. Don't mention their clothes, face or name.")
            else -> append("one or two full sentences.")
        }
    }

    /** The answer as a card for the library, or null when there is nothing in it. */
    fun read(answer: String, button: PhotoButton, id: String): Card? {
        val lines = answer.lines().map { it.replace("*", "").trim().trim('|', '-', '•', ' ') }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null
        val marked = lines.firstOrNull { '|' in it }
        val name = marked?.substringBefore('|')?.trim()?.trimEnd('.', ':').orEmpty()
        var words = (marked?.substringAfter('|') ?: lines.joinToString(" ")).replace('|', ' ').replace(Regex("\\s+"), " ").trim()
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

    /** The job: the uploaded picture shown to [model], its words saved as [prefix]. */
    fun workflow(picture: String, model: String, question: String, prefix: String, seed: Long): String {
        val nodes = JSONObject()
        nodes.put("1", WatchPlan.node("LoadImage", JSONObject().put("image", picture)))
        nodes.put("3", WatchPlan.loader(model))
        nodes.put("4", WatchPlan.node(WatchPlan.NODE, WatchPlan.ask(question, seed, 400).put("images.image1", WatchPlan.link("1", 0))))
        nodes.put("5", WatchPlan.saveText(FOLDER, prefix))
        return JSONObject().put("nodes", nodes).toString()
    }
}

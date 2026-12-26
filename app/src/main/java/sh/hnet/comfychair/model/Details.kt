package sh.hnet.comfychair.model

import org.json.JSONObject

/**
 * A short prompt in sections filled in to a full scene by the server's language model (the one that watches videos):
 * what it's asked, and its answer put together with what was there. Who the people are, what is said, the music and
 * everything about a picture, clip or sound stay word for word; the model only writes the scene around them.
 */
object Details {
    /** The folder of ComfyUI's output the words are saved in */
    const val FOLDER = "comfychair_details"

    /** Enough for the 350 to 500 words H3's guide asks for, with room to spare */
    const val MAX_LENGTH = 1400

    /** The lines asked for, and the section each is for */
    private val LINES = linkedMapOf(
        "SCENE" to "Scene", "ACTION" to "Actions", "CAMERA" to "Camera", "LIGHT" to "Lighting", "STYLE" to "Style", "SOUND" to "Sound"
    )
    private val line = Regex("^(SCENE|PLACE|ACTIONS?|CAMERA|LIGHT(?:ING)?|STYLE|SOUNDS?)\\s*[|:]\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val subject = Regex("<Subject \\d+>")
    private val reference = Regex("<(?:Picture|Video|Audio) \\d+>")

    private fun sentences(text: String): List<String> = text.trim().split(Regex("(?<=[.!?])\\s+")).filter { it.isNotBlank() }

    /** What of [text] is said of a picture, clip or sound, to be kept as it is. */
    private fun fixed(text: String): String = sentences(text).filter { reference.containsMatchIn(it) }.joinToString(" ")

    /**
     * What the model is asked.
     *
     * @param prompt The prompt in sections
     * @param pictures The tags of the pictures it's shown, in their order
     * @param seconds How long the video is; null for a still picture
     */
    fun question(prompt: String, pictures: List<String>, seconds: Int?): String = buildString {
        append("You write detailed prompts for ${if (seconds == null) "an image" else "a video"} model. Below is a short plan for one ")
        append(if (seconds == null) "picture.\n" else "shot of about $seconds seconds.\n")
        append("Write the same shot out in full, so that somebody could film it without asking anything.\n\nTHE PLAN\n")
        append(prompt.trim())
        append("\n\n")
        if (pictures.isNotEmpty()) {
            append("You are shown ${pictures.size} ${if (pictures.size == 1) "picture: it is" else "pictures. In order they are"} ${pictures.joinToString(", ")}. ")
            append("Where you describe a person, place or object from them, describe it as it looks there, unless the plan changes it.\n\n")
        }
        append(
            """
            |RULES
            |- Keep everything in the plan. Never contradict it, and add no other people, no spoken words and no story of your own.
            |- Call the people only by their tags, exactly as in the plan, such as <Subject 1>. Don't use any other tag.
            |- Describe only what can be seen and heard, in plain, exact English: colours, materials, positions, small movements. No feelings, no comparisons.
            |- Things that happen at the same moment in the plan happen at the same moment here.
            |
            """.trimMargin()
        )
        append(
            if (seconds == null) "- It is one frozen moment: describe poses, not movements.\n"
            else "- Everything has to fit into $seconds seconds: describe the planned actions more closely instead of adding new ones.\n"
        )
        append(
            """
            |
            |Answer with exactly these six lines and nothing else, about 300 to 400 words in all:
            |SCENE | three or four sentences: the place, what is in the foreground and background, the objects and their materials, the weather or time of day
            |ACTION | six to nine sentences: where each person is in the picture and how they stand, what they wear, then what they do step by step, with hands, face, eyes and how clothes and hair move
            |CAMERA | two sentences: the framing and angle, and the camera's movement
            |LIGHT | two sentences: where the light comes from, its colour, the shadows
            |STYLE | one sentence: the kind of picture, its colours and grain
            |SOUND | two sentences: the sounds of the place and of the movements, no speech and no music
            """.trimMargin()
        )
    }

    /** [prompt] with the model's [answer] worked in; null when there is nothing in it to use. */
    fun merge(prompt: String, answer: String): String? {
        val written = LinkedHashMap<String, String>()
        var at: String? = null
        for (raw in answer.lines()) {
            val clean = raw.replace("*", "").replace("#", "").trim().trimStart('-', '•', '|', ' ')
            if (clean.isEmpty()) continue
            val found = line.find(clean)
            if (found != null) {
                val name = found.groupValues[1].uppercase()
                at = LINES.entries.first { (key, _) -> name.startsWith(key) || (key == "SCENE" && name == "PLACE") }.value
                written[at] = (written[at].orEmpty() + " " + found.groupValues[2]).trim()
            } else if (at != null) {
                written[at] = (written[at].orEmpty() + " " + clean).trim()
            }
        }
        if (written["Scene"].isNullOrBlank() && written["Actions"].isNullOrBlank()) return null

        val before = PromptSections.sections(prompt)
        val known = subject.findAll(prompt).map { it.value }.toSet()
        val result = PromptSections.ALL.mapNotNull { section ->
            val had = before[section].orEmpty()
            // Made-up people, and pictures it was told to leave alone, go with their sentence; a line of speech is never its to write
            val new = sentences(written[section].orEmpty().replace(Regex("<d>.*?</d>"), "").replace('|', ' '))
                .filter { s -> !reference.containsMatchIn(s) && subject.findAll(s).all { it.value in known } }
                .joinToString(" ").replace(Regex("\\s+"), " ").trim()
            val text = when {
                section !in LINES.values || new.isEmpty() -> had
                // Someone it forgot still does what they were to do
                section == "Actions" && !subject.findAll(had).all { it.value in new } -> "$had $new"
                else -> "${fixed(had)} $new"
            }.trim()
            if (text.isEmpty()) null else "$section: $text"
        }
        return result.joinToString("\n")
    }

    /** The job: the uploaded [pictures] shown to [model], its words saved in [folder] as [prefix]. */
    fun workflow(pictures: List<String>, model: String, question: String, folder: String, prefix: String, maxLength: Int, seed: Long): String {
        val nodes = JSONObject()
        nodes.put("3", WatchPlan.loader(model))
        val ask = WatchPlan.ask(question, seed, maxLength).put("sampling_mode.temperature", 0.7)
        pictures.forEachIndexed { i, name ->
            val id = (100 + i).toString()
            nodes.put(id, WatchPlan.node("LoadImage", JSONObject().put("image", name)))
            ask.put("images.image${i + 1}", WatchPlan.link(id, 0))
        }
        nodes.put("4", WatchPlan.node(WatchPlan.NODE, ask))
        nodes.put("5", WatchPlan.saveText(folder, prefix))
        return JSONObject().put("nodes", nodes).toString()
    }
}

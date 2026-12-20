package sh.hnet.comfychair.model

/**
 * MiniMax H3 prompts written in labelled sections, one per line ("People: ...", "Scene: ...", "Actions: ..."), so a
 * prompt is easy to build up a piece at a time. A saved prompt tagged with a section's name goes into that section when
 * it's used; a saved prompt that is itself written in sections adds each of its sections to the prompt's. These labels
 * are only for writing: H3 doesn't know them, so [forModel] lays the sections out the way it was trained to read a
 * reference prompt (subject_definitions, summary, retention_analysis, detailed_description with [Shot 1],
 * overall_soundscape, non_diegetic_music). Written in English, the language it follows best.
 */
object PromptSections {
    /** The sections, in the order they're written in a prompt. */
    val ALL = listOf("People", "Scene", "Actions", "Dialogue", "Camera", "Lighting", "Style", "Sound", "Music")

    /** The sections a new prompt starts with. */
    val MAIN = listOf("People", "Scene", "Actions")

    /** A new prompt: the main sections, empty. */
    val SKELETON: String = MAIN.joinToString("\n") { "$it: " }

    private val header = Regex("^\\s*(" + ALL.joinToString("|") + ")\\s*:\\s?(.*)$", RegexOption.IGNORE_CASE)

    /** The section [line] starts, as written in [ALL]; null for any other line. */
    private fun sectionOf(line: String): String? =
        header.find(line)?.groupValues?.get(1)?.let { found -> ALL.first { it.equals(found, ignoreCase = true) } }

    /** The section a saved prompt belongs to: the first of its tags that names one. */
    fun sectionOfTags(tags: List<String>): String? =
        tags.firstNotNullOfOrNull { tag -> ALL.firstOrNull { it.equals(tag.trim(), ignoreCase = true) } }

    /** Whether [prompt] is written in sections. */
    fun isSectioned(prompt: String): Boolean = prompt.lines().any { sectionOf(it) != null }

    /**
     * The text of each section of [prompt] that has some, in the prompt's order. Text before the first section (a prompt
     * written before it had sections) counts as Actions.
     */
    private fun parts(prompt: String): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, StringBuilder>>()
        if (prompt.lines().firstOrNull { it.isNotBlank() }?.let { sectionOf(it) == null } == true) {
            result += "Actions" to StringBuilder()
        }
        for (line in prompt.lines()) {
            val section = sectionOf(line)
            if (section != null) {
                result += section to StringBuilder(header.find(line)!!.groupValues[2].trim())
            } else if (result.isNotEmpty() && line.isNotBlank()) {
                val text = result.last().second
                if (text.isNotEmpty()) text.append(' ')
                text.append(line.trim())
            }
        }
        return result.map { it.first to it.second.toString() }.filter { it.second.isNotEmpty() }
    }

    /** [text] after [existing], as one more sentence or phrase. */
    private fun joined(existing: String, text: String): String {
        val before = existing.trimEnd()
        if (before.isEmpty()) return text.trim()
        val separator = if (before.last() in ".!?,;:)\">]") " " else ". "
        return before + separator + text.trim()
    }

    /**
     * [text] added to [prompt]: into [section] when it's one (the section's line is added, in its place among the
     * others, if the prompt lacks it), each of its sections into the prompt's when [text] is itself written in
     * sections, else at the end. Nothing is replaced.
     */
    fun add(prompt: String, text: String, section: String?): String {
        val clean = text.trim()
        if (clean.isEmpty()) return prompt
        if (section == null && isSectioned(clean)) {
            return parts(clean).fold(if (prompt.isBlank()) SKELETON else prompt) { acc, (s, t) -> add(acc, t, s) }
        }
        if (section == null) {
            if (prompt.isBlank()) return clean
            if (isSectioned(prompt)) return prompt.trimEnd() + "\n" + clean
            // A plain prompt: as one more phrase
            val before = prompt.trimEnd()
            return before + (if (before.last() in ",;:.!?") " " else ", ") + clean
        }
        val base = if (prompt.isBlank()) SKELETON else prompt
        val lines = base.lines().toMutableList()
        val start = lines.indexOfFirst { sectionOf(it) == section }
        if (start >= 0) {
            // The section runs to the next section's line; the text goes on its last line with words
            var end = start
            for (i in start + 1 until lines.size) {
                if (sectionOf(lines[i]) != null) break
                if (lines[i].isNotBlank()) end = i
            }
            lines[end] = if (end == start) {
                val label = lines[start].substringBefore(':')
                "$label: " + joined(lines[start].substringAfter(':').trim(), clean)
            } else {
                joined(lines[end], clean)
            }
            return lines.joinToString("\n")
        }
        // A new line for the section, after the last section that comes before it (or before the first after it)
        val order = ALL.indexOf(section)
        var insertAt = -1
        lines.forEachIndexed { i, line ->
            val s = sectionOf(line) ?: return@forEachIndexed
            if (ALL.indexOf(s) < order) {
                // After that section's own lines
                var j = i + 1
                while (j < lines.size && sectionOf(lines[j]) == null) j++
                insertAt = j
            }
        }
        if (insertAt < 0) insertAt = lines.indexOfFirst { sectionOf(it) != null }.takeIf { it >= 0 } ?: lines.size
        // Blank lines at the end of the section before stay after the new one
        while (insertAt > 0 && lines[insertAt - 1].isBlank()) insertAt--
        lines.add(insertAt, "$section: $clean")
        return lines.joinToString("\n")
    }

    /**
     * [prompt] as sent to the model: written in sections, it's laid out as H3's reference prompt, the way the H3 prompt
     * builder writes it. People and Scene define the subjects, Actions (with Dialogue, Camera, Lighting and Style) is
     * the shot, Sound the soundscape and Music the score ("N/A" without, so none is added). [extraSubject] (Edit's tag)
     * goes first among the subjects. Any other prompt is sent as it is.
     */
    fun forModel(prompt: String, extraSubject: String? = null): String {
        if (!isSectioned(prompt)) return prompt
        val parts = parts(prompt).groupBy({ it.first }, { it.second }).mapValues { (_, v) -> v.joinToString(" ") }
        fun text(vararg sections: String) = sections.mapNotNull { parts[it] }.fold("") { acc, t -> joined(acc, t) }
        val subjects = listOfNotNull(
            extraSubject?.takeIf { !prompt.contains(it) }?.let { "$it is the one being changed." },
            text("People", "Scene").ifEmpty { null }
        )
            .joinToString(" ")
        val action = text("Actions", "Dialogue", "Camera", "Lighting", "Style")
        val shot = when {
            action.isEmpty() -> ""
            action.trimStart().startsWith("[Shot") -> action
            else -> "[Shot 1] $action"
        }
        // One or two sentences on what happens: the first of the action
        val summary = Regex("^.*?[.!?](\\s|$)").find(text("Actions"))?.value?.trim() ?: text("Actions")
        return listOf(
            "subject_definitions" to subjects,
            "summary" to summary,
            "retention_analysis" to "",
            "detailed_description" to shot,
            "overall_soundscape" to text("Sound"),
            "non_diegetic_music" to text("Music").ifEmpty { "N/A" }
        ).joinToString("\n\n") { (heading, value) -> "$heading:\n$value" }
    }

    private val modelHeading = Regex(
        "(?m)^(subject_definitions|summary|retention_analysis|detailed_description|overall_soundscape|non_diegetic_music):[ \\t]*"
    )

    /**
     * A prompt [forModel] laid out (as read back from a result) in sections again, to reuse; null for any other prompt,
     * or when its retention_analysis was written by hand (the sections have no place for it).
     */
    fun fromModel(prompt: String): String? {
        val matches = modelHeading.findAll(prompt).toList()
        if (matches.size < 4) return null
        val fields = matches.mapIndexed { i, m ->
            val end = if (i + 1 < matches.size) matches[i + 1].range.first else prompt.length
            m.groupValues[1] to prompt.substring(m.range.last + 1, end).trim()
        }.toMap()
        if (fields["retention_analysis"].orEmpty().isNotEmpty()) return null
        val action = fields["detailed_description"].orEmpty().removePrefix("[Shot 1]").trim()
        val music = fields["non_diegetic_music"].orEmpty().takeUnless { it.equals("N/A", ignoreCase = true) }.orEmpty()
        val lines = mutableListOf(
            "People: " + fields["subject_definitions"].orEmpty(),
            "Scene: ",
            "Actions: $action"
        )
        fields["overall_soundscape"]?.takeIf { it.isNotEmpty() }?.let { lines += "Sound: $it" }
        if (music.isNotEmpty()) lines += "Music: $music"
        return lines.joinToString("\n")
    }

    /**
     * Examples for the library's sections: name, section, text. Written as H3 reads best: whole sentences that say
     * what is seen, camera moves as an action with amplitude and speed, spoken words in <d> tags after a speaker.
     */
    val EXAMPLES: List<Triple<String, String, String>> = listOf(
        // People
        Triple("Same person in two pictures", "People", "<Subject 1> is the woman shown in <Picture 1> and <Picture 2>, the same person in both, with her face, hair and build exactly as in the pictures."),
        Triple("Two people from pictures", "People", "<Subject 1> is the man in <Picture 1>. <Subject 2> is the woman in <Picture 2>. Both keep their faces and outfits from the pictures."),
        Triple("Casual outfit", "People", "She wears a loose cream knit jumper, faded blue jeans and white trainers."),
        Triple("Smart outfit", "People", "He wears a tailored charcoal suit with an open-collared white shirt."),
        Triple("Rain jacket", "People", "She wears a dark green rain jacket with the hood down, her hair damp from the rain."),
        Triple("Warm expression", "People", "Relaxed and friendly, with a soft natural smile."),
        // Scene
        Triple("Cosy kitchen", "Scene", "The setting is a cosy kitchen in the morning, with wooden worktops, plants on the windowsill and steam rising from a kettle."),
        Triple("City street at night", "Scene", "The setting is a busy city street at night, the wet pavement reflecting neon shop signs, people passing in the background."),
        Triple("Beach at sunset", "Scene", "The setting is an empty sandy beach at sunset, gentle waves rolling in under an orange and pink sky."),
        Triple("Forest path", "Scene", "The setting is a quiet forest path in autumn, golden leaves on the ground and light mist between the trees."),
        Triple("Coffee shop", "Scene", "The setting is a small coffee shop with brick walls, warm pendant lights and a few customers chatting at tables."),
        Triple("Living room", "Scene", "The setting is a modern living room with a large grey sofa, a soft rug and big windows looking out over a garden."),
        Triple("Scene from a picture", "Scene", "The setting is the place shown in <Picture 3>, kept as it looks there."),
        // Actions
        Triple("Walks towards camera", "Actions", "She walks slowly towards the camera, then stops and looks straight into the lens."),
        Triple("Turns and smiles", "Actions", "She turns her head towards the camera and breaks into a warm smile."),
        Triple("Laughs naturally", "Actions", "He laughs naturally, tilting his head back slightly, then settles into a smile."),
        Triple("Sips a drink", "Actions", "She lifts a mug, takes a slow sip, and lowers it while looking out of the window."),
        Triple("Waves hello", "Actions", "He raises a hand and gives a friendly wave."),
        Triple("Hair in the wind", "Actions", "She stands still as the wind blows through her hair, eyes half closed."),
        Triple("Hug", "Actions", "<Subject 1> and <Subject 2> step towards each other and share a long, warm hug."),
        Triple("Dances", "Actions", "She dances freely to the music and spins once with her arms out."),
        Triple("Sits down", "Actions", "He sits down on the sofa, leans back and relaxes."),
        Triple("Two shots", "Actions", "[Shot 1] She looks up from her book and smiles. [Shot 2] At 00:03.000, the camera cuts to a close-up of her hands closing the book."),
        // Dialogue
        Triple("Says hello", "Dialogue", "(S1) She says in a warm, bright voice: <d>[English] Hey, it's so good to see you.</d>"),
        Triple("Whispers", "Dialogue", "(S1) He leans in and whispers in a low, husky voice: <d>[English] Don't tell anyone.</d>"),
        Triple("Talks to camera", "Dialogue", "(S1) She speaks clearly to the camera in a friendly, calm voice: <d>[English] Welcome back, let's get started.</d>"),
        Triple("Two people talk", "Dialogue", "(S1) He asks in a deep voice: <d>[English] Are you ready?</d> (S2) She answers softly: <d>[English] I think so.</d>"),
        // Camera
        Triple("Side profile view", "Camera", "Side profile shot at eye level from her left, the camera stays level with her as she moves."),
        Triple("Slow push in", "Camera", "The camera pushes in with small amplitude at slow speed toward her face."),
        Triple("Orbit", "Camera", "The camera orbits around her with medium amplitude at slow speed."),
        Triple("Tracking alongside", "Camera", "The camera tracks alongside him at walking pace, keeping him in a medium shot."),
        Triple("Locked-off close-up", "Camera", "Close-up on her face, the camera stays completely still."),
        Triple("Handheld", "Camera", "Handheld camera with a slight natural shake, following the action."),
        Triple("Pull back reveal", "Camera", "The camera pulls back with large amplitude at slow speed, revealing the whole scene."),
        Triple("Low angle", "Camera", "Low angle shot from below, looking up at him."),
        Triple("Over the shoulder", "Camera", "Over-the-shoulder shot from behind <Subject 1>, looking at <Subject 2>."),
        // Lighting
        Triple("Golden hour", "Lighting", "Warm golden hour sunlight with soft, long shadows."),
        Triple("Soft window light", "Lighting", "Soft natural light falls on her face from a nearby window."),
        Triple("Neon glow", "Lighting", "Pink and blue neon light reflects on their faces."),
        Triple("Moody low key", "Lighting", "Moody low-key lighting with deep shadows."),
        Triple("Candlelight", "Lighting", "Flickering warm candlelight."),
        // Style
        Triple("Cinematic", "Style", "Cinematic look with a shallow depth of field and fine film grain."),
        Triple("Phone video", "Style", "Realistic, like a casual handheld phone video."),
        Triple("Slow motion", "Style", "Shown in smooth slow motion."),
        Triple("Anime", "Style", "Anime style with clean lines and vibrant colours, not realistic."),
        Triple("Vintage film", "Style", "1970s film look with warm, faded colours."),
        // Sound
        Triple("City ambience", "Sound", "Distant traffic, footsteps on wet pavement and muffled chatter."),
        Triple("Rain", "Sound", "Steady rain pattering on the ground and the windows."),
        Triple("Ocean waves", "Sound", "Waves washing onto the shore and seagulls calling in the distance."),
        Triple("Crackling fire", "Sound", "A fire crackling and popping quietly."),
        Triple("Café sounds", "Sound", "Clinking cups, an espresso machine hissing and quiet café chatter."),
        Triple("Soft breathing", "Sound", "Near silence, only soft breathing and the rustle of clothes."),
        // Music
        Triple("Soft piano", "Music", "Soft, gentle piano melody."),
        Triple("Upbeat pop", "Music", "Upbeat modern pop with a light beat."),
        Triple("Cinematic strings", "Music", "Slow, emotional cinematic strings."),
        Triple("Lo-fi beats", "Music", "Relaxed lo-fi hip hop beat.")
    )
}

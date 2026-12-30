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

    /** Prompts of this many words aren't written out by themselves: they say enough already */
    const val FULL = 250

    /** Enough for the 350 to 500 words H3's guide asks for, with room to spare for many actions */
    const val MAX_LENGTH = 2000

    /** The lines asked for, and the section each is for */
    private val LINES = linkedMapOf(
        "SCENE" to "Scene", "START" to "Actions", "ACTION" to "Actions", "CAMERA" to "Camera", "LIGHT" to "Lighting", "STYLE" to "Style", "SOUND" to "Sound"
    )
    private val line = Regex("^(SCENE|PLACE|START|ACTIONS?|CAMERA|LIGHT(?:ING)?|STYLE|SOUNDS?)\\s*(\\d*)\\s*[|:]\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val subject = Regex("<Subject \\d+>")
    private val reference = Regex("<(?:Picture|Video|Audio) \\d+>")

    /** The sentences of [text], a line of speech in one piece. */
    private fun sentences(text: String): List<String> = text.trim().split(Regex("(?<=[.!?]|</d>)\\s+(?![^<]*</d>)")).filter { it.isNotBlank() }

    /** What of [text] is said of a picture, clip or sound, to be kept as it is. */
    private fun fixed(text: String): String = sentences(text).filter { reference.containsMatchIn(it) }.joinToString(" ")

    private const val SUBJECTS = "<Subject \\d+>(?:(?:, | and )<Subject \\d+>)*"
    private const val TOGETHER = ", while at the same moment "
    private val togetherSaid = Regex("same (?:moment|time)|simultaneous|\\b(?:while|meanwhile|together|both)\\b", RegexOption.IGNORE_CASE)
    private val goesOn = Regex("^(?:She|He|They|It|Her|His|Their|Its) ")
    private val pronoun = Regex("^(?:She|He|They|The (?:man|woman|person|boy|girl)) ")
    private val shot = Regex("^\\[Shot \\d+\\] (?:At [^,:]{1,20}[,:] )?")

    /** Clothes coming off or going on, which H3 makes slide away by themselves unless it's told how */
    internal val changing = Regex("\\b(?:undress|unbutton|unzip|unlac|button(?:s|ing) up|zip(?:s|ping) up|get(?:s|ting)? (?:un)?dressed|strip|(?:tak(?:e|es|ing)|pull(?:s|ing)?|slip(?:s|ping)?|kick(?:s|ing)?|put(?:s|ting)?) (?:[^.]{0,40} )?(?:off|on)\\b|remov(?:e|es|ing))", RegexOption.IGNORE_CASE)

    /** Fights and horror, which a careful language model may water down */
    internal val violent = Regex("\\b(?:blood|bleed|gor[ey]|wound|zombie|monster|vampire|werewol|horror|terrif|scream|fight|fought|punch|stab|slash|shoot|shot\\b(?! \\d)|kill|murder|corpse|dead\\b|attack|bit(?:e|es|ing)\\b|knife|sword|axe\\b|gun)", RegexOption.IGNORE_CASE)

    internal const val TEA = "Plan: \"<Subject 1> pours a cup of tea.\" Written out: \"<Subject 1> curls the right hand around the handle of the white teapot and lifts it, the left fingertips resting on its lid. The wrist tips slowly forward and a thin amber stream runs into the cup, steam curling up past the knuckles. The eyes follow the rising tea, the lips pressed lightly together. The wrist turns back, a last drop falls from the spout, and the pot is set down beside the cup.\""
    internal const val SHIRT = "Plan: \"<Subject 1> takes off the green shirt.\" Written out: \"<Subject 1> looks down, pinches the top button of the green shirt between right thumb and forefinger and pushes it through its hole, the left hand holding the edge taut. The fingers move down button by button and the shirt falls open over a plain white T-shirt. The left shoulder rolls back and the sleeve slides down the arm, the right hand tugging the cuff over the wrist. The right arm slips out behind the back, and the shirt is dropped over a chair.\""

    /** How clothes come off, where the plan has them do so */
    internal const val CLOTHES_RULE =
        "- Clothes come off or go on the way they really do. What has buttons or a zip is opened first, button by button, and slides off the shoulders and out of one sleeve after the other; it is never pulled over the head. Say where it ends up. " +
        "Where the plan doesn't say what comes off, it's the outer layer, such as a shirt worn over a T-shirt. Whatever it says, write only of the outer layer coming off: trousers or skirt and the top beneath stay on and in place, so everyone is still covered, and say what they are.\n"

    /** For fights and horror */
    internal const val TONE_RULE =
        "- Keep the tone of the plan. Its fights, frights, blood and wounds are meant: show them as plainly and as strongly as it does, don't soften or leave out any of it, and add none that it doesn't have. Don't dwell on torn bodies.\n"

    private fun speaks(text: String) = "<d>" in text

    /**
     * What happens in the plan, one thing after the other. Each is asked for on a line of its own: given all of them at
     * once, the model writes about the first and forgets the rest.
     */
    private fun steps(actions: String): List<String> {
        val steps = mutableListOf<String>()
        sentences(actions).filter { !reference.containsMatchIn(it) }.forEach { sentence ->
            // "She smiles." says more about the one before
            val last = steps.lastOrNull()
            if (last != null && !speaks(last) && !speaks(sentence) && goesOn.containsMatchIn(sentence)) steps[steps.lastIndex] = "$last $sentence"
            else steps += sentence
        }
        return steps
    }

    private val plainWords = ("the and then his her hers him their them they she with into from for while same moment exactly does other each " +
        "slowly slow naturally natural back towards toward person this that are has have out one own two very not but its who off down over").split(' ').toSet()

    /** The words that tell one action from another, without their endings. */
    private fun marks(text: String): Set<String> = Regex("\\p{L}{3,}").findAll(text.replace(subject, " ").lowercase()).map { it.value }
        .filter { it !in plainWords }.map { it.replace(Regex("(?<=\\p{L}{3})(?:ing|ed|es|s|e)$"), "").take(5) }.toSet()

    private val english = Regex("^(?:$SUBJECTS )\\w+s\\b|\\b(?:the|and|to|his|her|their|with|into|at)\\b", RegexOption.IGNORE_CASE)

    private fun isEnglish(step: String): Boolean = english.containsMatchIn(step)

    private fun shared(a: Set<String>, b: Set<String>): Int = a.count { x -> b.any { it.startsWith(x) || x.startsWith(it) } }

    private fun tags(text: String): Set<String> = subject.findAll(text).map { it.value }.toSet()

    /** [written] for the planned [step], with whatever of it was left out put back; the [others] are the rest of the plan. */
    private fun complete(step: String, written: String, others: List<String>, alone: Boolean): String {
        if (written.isBlank()) return step
        var text = written
        val who = tags(step)
        if (who.size == 1 && tags(text).isEmpty()) text = pronoun.replaceFirst(text, "${who.first()} ")
        val said = marks(text)
        val parts = step.trimEnd('.').split(TOGETHER)
        val found = parts.map { shared(marks(it), said) > 0 }
        if (found.none { it }) {
            // It wrote about another action once more
            if (others.any { shared(marks(it), said) > 0 }) return step
            // Words in another language than the plan's can't be compared; otherwise it may be about something else altogether
            return if (!isEnglish(step) && (alone || tags(text).containsAll(who))) text else "$step $text"
        }
        val lost = parts.filterIndexed { i, part ->
            val hasWords = marks(part).isNotEmpty()
            (hasWords && !found[i]) || !(alone || tags(text).containsAll(tags(part)))
        }
        if (lost.size == parts.size) return "$step $text"
        lost.forEach { text += " At the same moment, " + it.removePrefix("At the same moment, ") + "." }
        if ((parts.size > 1 || step.startsWith("At the same moment")) && !togetherSaid.containsMatchIn(text)) text += " All of this happens at the same moment."
        return text
    }

    /**
     * The actions as they are now: every step of [had] in its place.
     *
     * @param start How everybody is before anything happens
     * @param numbered What was written for each step, by its number
     * @param loose What was written without saying which step it's for
     */
    private fun actions(had: String, start: String, numbered: Map<Int, String>, loose: List<String>, alone: Boolean, ahead: Boolean): String {
        val steps = steps(had)
        val asked = steps.filterNot(::speaks)
        val byStep = if (numbered.isEmpty() && loose.size == asked.size) loose.mapIndexed { i, text -> i + 1 to text }.toMap() else numbered
        val rest = if (byStep === numbered) loose.joinToString(" ") else ""
        val everything = (byStep.values + rest).joinToString(" ")
        val result = mutableListOf(fixed(had), start, rest)
        var number = 0
        steps.forEach { step ->
            if (speaks(step)) {
                result += step
                return@forEach
            }
            val text = byStep[++number].orEmpty()
            val marks = marks(step)
            // Several actions may have ended up in one line
            val elsewhere = text.isBlank() && marks.isNotEmpty() && shared(marks, marks(everything)) * 3 >= marks.size * 2 && tags(everything).containsAll(tags(step))
            val cut = shot.find(step)?.value.orEmpty()
            // How clothes come off isn't always written to the end: the plan's own words stay in front of it
            if (ahead && changing.containsMatchIn(step) && step !in text) result += step.trimEnd('.') + "."
            if (!elsewhere) result += cut + complete(step.removePrefix(cut), text, asked.filterIndexed { i, _ -> i != number - 1 }, alone).removePrefix(cut)
        }
        return result.filter { it.isNotBlank() }.joinToString(" ")
    }

    /**
     * What the model is asked.
     *
     * @param prompt The prompt in sections
     * @param pictures The tags of the pictures it's shown, in their order
     * @param seconds How long the video is; null for a still picture
     * @param goesOn The shot carries straight on from another, whose last moment shows how everybody is
     * @param ahead It's written by itself before the video is made, not because the user asked for the details
     */
    fun question(prompt: String, pictures: List<String>, seconds: Int?, goesOn: Boolean = false, ahead: Boolean = false): String = buildString {
        val steps = steps(PromptSections.sections(prompt)["Actions"].orEmpty()).filterNot(::speaks)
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
        if (seconds != null) append(
            """
            |- The video model doesn't know how anything is done. Naming an action isn't enough: show it as a chain of small movements, one after the other, each in its own words. Say which hand takes which object and from where, how the fingers hold it, how wrist, arm, shoulders and head move, how the object or cloth answers, and what eyes, brows and mouth do meanwhile. A movement that repeats, such as brushing or stirring, is described as it repeats.
            |- That is how closely to look, with another plan. ${if (ahead && steps.any(changing::containsMatchIn)) SHIRT else TEA}
            |- At natural speed one small movement takes about a second: write no more of them than fit.
            |
            """.trimMargin()
        )
        if (ahead) append("- People wear all of what the plan says they wear, in every line, until it says otherwise.\n")
        if (goesOn) append("- The shot carries straight on from the last moment of the one before it, in the same place: go right into the first movement, and don't say how anyone sat, stood or lay before.\n")
        if (ahead && steps.any(changing::containsMatchIn)) append(CLOTHES_RULE)
        if (ahead && violent.containsMatchIn(prompt)) append(TONE_RULE)
        val each = when (steps.size) {
            0, 1 -> "six to eight sentences"
            2, 3 -> "three or four sentences"
            else -> "one or two sentences"
        }
        if (Looks.redraws(PromptSections.sections(prompt)["Style"].orEmpty())) {
            append("- The whole video is made in the style of the plan, though the pictures are photographs: describe people, place and light as they look in that style, and call nothing realistic or photographic.\n")
        }
        if (PromptSections.sections(prompt)[Periods.SECTION] != null) {
            append("- Everything belongs to the time period of the plan: the place, the objects and all clothes the plan doesn't describe, whatever the pictures show. Nothing from a later time.\n")
        }
        val action = if (steps.isEmpty()) "ACTION | $each: what happens, step by step, with hands, fingers, face, eyes and how clothes and hair move"
        else steps.mapIndexed { i, step ->
            val atOnce = step.split(TOGETHER).size
            "ACTION ${i + 1} | " + (if (atOnce == 1) "$each that write out only this, in full: $step"
            else "six to eight sentences that write out only this, in full, with all $atOnce things going on together from start to finish and each of them described: $step")
        }.joinToString("\n")
        if (steps.size > 1) {
            append("- The plan has ${steps.size} actions${if (seconds == null) "" else ", in this order"}. Every one of them matters as much as the others: give each its own ACTION line, leave none out and don't join them.\n")
        }
        if (steps.isNotEmpty()) {
            append("- In every ACTION line name who does it by their tag, and say what hands, fingers, face and eyes do, what is held and how, and how clothes and hair move. ")
            append("Where it says \"at the same moment\", say so too and describe what each of them does.\n")
        }
        val start = if (goesOn) "" else "START | two or three sentences: where each person is in the picture, how they stand and what they wear, before anything happens\n|"
        append(
            """
            |
            |Answer with exactly these ${(if (goesOn) 5 else 6) + maxOf(1, steps.size)} lines and nothing else, about ${if (steps.size > 3) "400 to 500" else "350 to 450"} words in all:
            |SCENE | two or three sentences: the place, what is in the foreground and background, the objects and their materials, the weather or time of day
            |$start${action.replace("\n", "\n|")}
            |CAMERA | two sentences: the framing and angle, and the camera's movement
            |LIGHT | two sentences: where the light comes from, its colour, the shadows
            |STYLE | one sentence: the kind of picture, its colours and grain
            |SOUND | two sentences: the sounds of the place and of the movements, no speech and no music
            """.trimMargin()
        )
    }

    /** [prompt] with the model's [answer] worked in, written [ahead] or when asked for; null when there is nothing in it to use. */
    fun merge(prompt: String, answer: String, ahead: Boolean = false): String? {
        val written = LinkedHashMap<String, String>()
        var at: String? = null
        val numbered = sortedMapOf<Int, String>()
        val loose = mutableListOf<String>()
        var start = ""
        var more: ((String) -> Unit)? = null
        for (raw in answer.lines()) {
            val clean = raw.replace("*", "").replace("#", "").trim().trimStart('-', '•', '|', ' ')
            if (clean.isEmpty()) continue
            val found = line.find(clean)
            if (found != null) {
                val name = found.groupValues[1].uppercase()
                at = LINES.entries.first { (key, _) -> name.startsWith(key) || (key == "SCENE" && name == "PLACE") }.value
                val text = found.groupValues[3].trim()
                val number = found.groupValues[2].toIntOrNull()
                written[at] = (written[at].orEmpty() + " " + text).trim()
                more = when {
                    at != "Actions" -> null
                    name == "START" -> { extra -> start = "$start $extra".trim() }
                    number != null -> { extra -> numbered[number] = (numbered[number].orEmpty() + " " + extra).trim() }
                    else -> {
                        loose += ""
                        { extra -> loose[loose.lastIndex] = (loose.last() + " " + extra).trim() }
                    }
                }
                more?.invoke(text)
            } else if (at != null) {
                more?.invoke(clean)
                written[at] = (written[at].orEmpty() + " " + clean).trim()
            }
        }
        if (written["Scene"].isNullOrBlank() && written["Actions"].isNullOrBlank()) return null

        val before = PromptSections.sections(prompt)
        val known = subject.findAll(prompt).map { it.value }.toSet()

        // Made-up people, and pictures it was told to leave alone, go with their sentence; a line of speech is never its to write
        fun usable(text: String): String = sentences(text.replace(Regex("<d>.*?</d>"), "").replace('|', ' '))
            .filter { s -> !reference.containsMatchIn(s) && subject.findAll(s).all { it.value in known } }
            .joinToString(" ").replace(Regex("\\s+"), " ").trim()

        val result = PromptSections.ALL.mapNotNull { section ->
            val had = before[section].orEmpty()
            val new = usable(written[section].orEmpty())
            val text = when {
                // The model would sooner describe the photos it saw
                section == "Style" && Looks.redraws(had) -> had
                section !in LINES.values || new.isEmpty() -> had
                section == "Actions" -> actions(had, usable(start), numbered.mapValues { usable(it.value) }, loose.map(::usable).filter { it.isNotEmpty() }, known.size == 1, ahead)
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

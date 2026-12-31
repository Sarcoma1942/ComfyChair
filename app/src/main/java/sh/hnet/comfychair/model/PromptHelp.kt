package sh.hnet.comfychair.model

/** How a model wants to be told what to make. Each reads a prompt in its own way, so a rough idea is written out differently for each. */
enum class PromptKind {
    /** SDXL and most of what's been made from it: short phrases, the important ones first */
    SDXL,
    /** SDXL models that were taught with tags and scores, such as Pony */
    PONY,
    /** SDXL models that were taught with the tags of picture boards: Illustrious, NoobAI */
    ILLUSTRIOUS,
    /** Newer picture models, which read whole sentences: Flux, Qwen Image and others */
    SENTENCES,
    /** Clips with MiniMax H3: the whole scene, written out */
    H3;

    /** How many words a prompt for it should have */
    val best: IntRange
        get() = when (this) {
            SDXL -> 20..60
            PONY, ILLUSTRIOUS -> 15..60
            SENTENCES -> 40..150
            H3 -> 300..550
        }

    /** More words than these are hardly read; 0 when that's not known */
    val most: Int
        get() = when (this) {
            SDXL, PONY, ILLUSTRIOUS -> 100
            SENTENCES, H3 -> 0
        }

    /** It's one of the family that reads 75 tokens at a time */
    val isSdxl: Boolean get() = this == SDXL || this == PONY || this == ILLUSTRIOUS

    companion object {
        /** Those a picture can be written for */
        val PICTURES = listOf(SDXL, PONY, ILLUSTRIOUS, SENTENCES)

        fun of(name: String?): PromptKind? = entries.firstOrNull { it.name == name }

        private val h3 = Regex("minimax|hailuo|\\bh3\\b|(?<![a-z0-9])h3(?![a-z0-9])")
        private val pony = Regex("pony|(?<![a-z])pdxl")
        private val illustrious = Regex("illustrious|(?<![a-z])ilxl|(?<![a-z])noob|(?<![a-z])wai(?![a-z])|animagine")
        private val sentences = Regex("flux|qwen|hidream|z[-_ ]?image|chroma|krea|sd[-_ ]?3|lumina|kontext|omnigen|cosmos|wan(?![a-z])|ltx|hunyuan")

        /** The kind [names] (the model's file, then the workflow) speak of; null when they say nothing. */
        fun guess(vararg names: String): PromptKind? {
            // The file knows best: a workflow called SDXL may have a Pony model in it
            for (name in names) {
                val words = name.replace('\\', '/').lowercase()
                return when {
                    h3.containsMatchIn(words) -> H3
                    pony.containsMatchIn(words) -> PONY
                    illustrious.containsMatchIn(words) -> ILLUSTRIOUS
                    sentences.containsMatchIn(words) -> SENTENCES
                    Regex("sdxl|(?<![a-z])xl(?![a-z])|xl(?=[-_v.0-9 ]|$)|sd[-_ ]?1|sd[-_ ]?2").containsMatchIn(words) -> SDXL
                    else -> continue
                }
            }
            return null
        }
    }
}

/**
 * A rough idea made into a prompt by the server's language model, in the way the model that's to make it wants to be
 * told: what it's asked, and its answer read. What the user said stays; the model fills in what's left open.
 */
object PromptHelp {
    /** The folder of ComfyUI's output the words are saved in */
    const val FOLDER = "comfychair_ideas"

    /** Room for the answer about a picture; it ends by itself */
    const val PICTURE_LENGTH = 700

    /** What was made of an idea. */
    data class Answer(val prompt: String, val negative: String = "")

    /** How many words [text] has; the marks of pictures and people, and the names of its sections, aren't any. */
    fun count(text: String): Int {
        val plain = text.replace(Regex("</?d>|<[A-Z][a-z]+ \\d+>"), " ").lines().joinToString("\n") { line ->
            if (PromptSections.ALL.any { line.trimStart().startsWith("$it:") }) line.substringAfter(':') else line
        }
        // Written without spaces, each character counts
        val signs = Regex("[\\u3040-\\u30ff\\u3400-\\u9fff]")
        return signs.findAll(plain).count() + Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}\\p{M}_'’-]*").findAll(plain.replace(signs, " ")).count()
    }

    private fun shape(width: Int, height: Int): String = when {
        width <= 0 || height <= 0 -> ""
        height >= width * 1.7 -> "- The picture is tall and narrow, like a phone's screen: unless the idea says how it's framed, choose what fills it, such as a whole standing figure. Never write down the shape itself.\n"
        height > width * 1.1 -> "- The picture is upright: choose a framing that fits.\n"
        width > height * 1.1 -> "- The picture is wide: choose a framing that fits.\n"
        else -> ""
    }

    private const val PLAIN = "Name only things that can be seen, with their colours and materials. No feelings, no story, and never words such as beautiful, stunning, perfect, 8k or masterpiece."
    private const val WAVE = "a red fishing boat climbs a big wave, two men in it"

    /**
     * What the model is asked, to write [idea] out for a picture.
     *
     * @param negative The workflow has a negative prompt, too
     */
    fun picture(kind: PromptKind, idea: String, negative: Boolean, width: Int = 0, height: Int = 0): String = buildString {
        append("You write prompts for ")
        append(
            when (kind) {
                PromptKind.PONY -> "Pony Diffusion, an image model that was taught with tags"
                PromptKind.ILLUSTRIOUS -> "Illustrious XL, an image model that was taught with the tags of Danbooru"
                PromptKind.SENTENCES -> "an image model that reads whole sentences"
                else -> "SDXL, an image model"
            }
        )
        append(". Someone jotted down a rough idea. Turn it into a prompt for one picture.\n\nTHE IDEA\n${idea.trim()}\n\nRULES\n")
        append("- Keep everything the idea says, as plainly as it says it, and never contradict it. Fill in only what it leaves open, with things that naturally go with it. Add no other people. Mend spelling mistakes.\n")
        when (kind) {
            PromptKind.PONY, PromptKind.ILLUSTRIOUS -> {
                append("- Write only tags, separated by commas, in lower case, each of one to four words. No sentences.\n")
                append("- In this order: how many people there are (1girl, 1boy, 2girls, or no humans); who they are, hair, eyes; what they wear, piece by piece; what they do, their pose and look; the place and what's in it; the light; the framing, such as full body or close-up; the kind of picture.\n")
                append("- 20 to 35 tags. Don't write any tags about quality or scores: those are added later.\n")
            }
            PromptKind.SENTENCES -> {
                append("- Write one paragraph of 60 to 120 words in full, flowing sentences: first the kind of picture, who or what it shows and what they do, then what they look like and wear, the place, the light and colours, and how it is framed.\n")
                append("- $PLAIN\n")
            }
            else -> {
                append("- SDXL reads the first words hardest and takes in only about 60. So write short phrases separated by commas, no full sentences, 35 to 55 words in all, and say each thing once.\n")
                append("- In this order: the kind of picture (a photo, unless the idea asks for something else); who or what it shows and what they do; what they look like and wear; the place; the light and colours; how it is framed.\n")
                append("- $PLAIN\n")
            }
        }
        append("- If the idea says how near or from where it's seen, such as a close-up, that stays.\n")
        append("- It is one frozen moment. When the idea tells of several things one after the other, choose the most telling one.\n")
        append(shape(width, height))
        if (negative) {
            append("- Then the negative prompt: 8 to 20 words, separated by commas, for what goes wrong most easily in this very picture or would spoil it. Only things that can be seen, without \"no\" or \"not\". Never anything the idea asks for.\n")
        }
        append("\nExample of the form, for another idea (\"$WAVE\"):\n")
        append(
            "PROMPT | " + when (kind) {
                PromptKind.PONY, PromptKind.ILLUSTRIOUS -> "2boys, beard, yellow raincoat, rubber boots, holding rope, leaning back, red fishing boat, peeling paint, huge wave, ocean, sea spray, storm, dark clouds, grey sky, backlighting, from side, wide shot, photo (medium)"
                PromptKind.SENTENCES -> "A photograph of a small red wooden fishing boat climbing the steep face of a huge grey-green wave. Two bearded men in yellow raincoats lean back in it and hold on to a rope. White spray blows off the crest and dark storm clouds hang low over the sea. Pale light breaks through behind the wave and shines through its top. The boat is seen from the side, small against the water."
                else -> "photo of a red wooden fishing boat climbing a huge wave, two bearded men in yellow raincoats holding a rope, grey-green water, white spray blowing off the crest, dark storm clouds, pale light behind the wave, wide shot from the side"
            } + "\n"
        )
        if (negative) append("NEGATIVE | calm water, extra people, deformed hands, floating boat, tilted horizon, blurry, text, watermark\n")
        append("\nAnswer with ${if (negative) "these two lines, the first starting with PROMPT |, the second with NEGATIVE |," else "one line starting with PROMPT |"} and nothing else, in English whatever language the idea is in. Don't take anything from the example.")
    }

    private fun parts(text: String): List<String> = text.split(',').map { it.trim().trimEnd('.') }.filter { it.isNotEmpty() }

    private val label = Regex("^(NEGATIVE|PROMPT|POSITIVE)(?: PROMPT)?\\s*[|:]\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val quality = Regex("^(?:\\(?masterpiece\\)?|(?:best|high|amazing|worst|low|bad|normal) quality|absurdres|highres|newest|score_\\d+(?:_up)?|source_\\w+)$", RegexOption.IGNORE_CASE)

    private fun stems(text: String): Set<String> = Regex("\\p{L}{4,}").findAll(text.lowercase()).map { it.value.take(5) }.toSet()

    /** The model's [answer] for a picture, or null when there's no prompt in it. [negative]: what the user leaves out already. */
    fun readPicture(kind: PromptKind, answer: String, idea: String, negative: String = ""): Answer? {
        val found = LinkedHashMap<String, String>()
        var at: String? = null
        val lines = answer.lines().map { it.replace("*", "").replace("`", "").trim().trimStart('-', '•', '#', ' ') }.filter { it.isNotEmpty() }
        // The two lines without their names: lists all the same
        if (lines.none { label.containsMatchIn(it) } && lines.size <= 2 && lines.all { parts(it).size > 4 }) {
            lines.getOrNull(0)?.let { found["p"] = it }
            lines.getOrNull(1)?.let { found["n"] = it }
        }
        for (clean in lines) {
            val m = label.find(clean)
            if (m != null) at = if (m.groupValues[1].equals("negative", ignoreCase = true)) "n" else "p"
            val key = at ?: continue
            found[key] = (found[key].orEmpty() + " " + (m?.groupValues?.get(2) ?: clean)).trim()
        }
        val written = found["p"].orEmpty().replace('|', ' ').replace(Regex("\\s+"), " ").trim().trim('"', '“', '”').trim()
        if (written.none(Char::isLetter)) return null
        val prompt = when (kind) {
            PromptKind.SENTENCES, PromptKind.H3 -> written
            else -> {
                val asked = stems(idea)
                val all = parts(written).filterNot { quality.matches(it) }.distinctBy { it.lowercase() }.toMutableList()
                if (all.isEmpty()) return null
                // More than it reads: what the idea doesn't speak of goes, from the end
                val room = maxOf(kind.best.last, count(idea) + 10)
                while (all.sumOf { count(it) } > room) {
                    val i = all.indexOfLast { part -> stems(part).none { it in asked } }
                    if (i <= 0) break
                    all.removeAt(i)
                }
                when (kind) {
                    PromptKind.PONY -> listOf("score_9", "score_8_up", "score_7_up") + all
                    PromptKind.ILLUSTRIOUS -> all + listOf("masterpiece", "best quality")
                    else -> all
                }.joinToString(", ")
            }
        }
        val left = parts(negative)
        val more = parts(found["n"].orEmpty().replace('|', ' ').replace(Regex("\\s+"), " ")).map { it.replace(Regex("^(?:no|not|without) ", RegexOption.IGNORE_CASE), "") }
            .filterNot { quality.matches(it) || it.equals("none", ignoreCase = true) }
        // What was left out already stays first
        val own = if (kind == PromptKind.ILLUSTRIOUS && more.isNotEmpty()) listOf("worst quality", "bad quality") else emptyList()
        val out = (left + own + more).distinctBy { it.lowercase() }
        return Answer(prompt, out.joinToString(", "))
    }

    /** Somebody who can be in a clip: what the prompt calls them ("<Subject 1>") and what the user may. */
    data class Who(val tag: String, val names: List<String>) {
        constructor(tag: String, name: String) : this(tag, listOf(name))
    }

    private val wantsMusic = Regex("\\b(?:music|song|soundtrack|score|band|orchestra)\\b", RegexOption.IGNORE_CASE)

    /**
     * What the model is asked, to write [idea] out for a clip.
     *
     * @param people What the prompt says of those who are in it, in sections; empty when the idea brings its own
     * @param who Their names
     * @param pictures The tags of the pictures it's shown, in their order
     */
    fun clip(idea: String, people: String, who: List<Who>, pictures: List<String>, seconds: Int): String = buildString {
        append("You write prompts for MiniMax H3, a model that makes video with sound. It wants the whole scene written out, so that somebody could film it without asking anything. ")
        append("Someone jotted down a rough idea for one clip of about $seconds seconds. Write it out in full.\n\nTHE IDEA\n${idea.trim()}\n\n")
        if (who.isNotEmpty()) {
            append("WHO IS IN IT\n${people.trim()}\n")
            who.filter { it.names.isNotEmpty() }.forEach { append("The idea may call ${it.tag} \"${it.names.joinToString("\" or \"")}\".\n") }
            append("Everyone listed here is in the clip. Call them only by their tags, exactly as written, such as ${who[0].tag}, never by name. If the idea speaks of someone who can be one of them, it is them.\n\n")
        }
        if (pictures.isNotEmpty()) {
            append("You are shown ${pictures.size} ${if (pictures.size == 1) "picture: it is" else "pictures. In order they are"} ${pictures.joinToString(", ")}. They show what these people look like; the place and everything else come from the idea.\n\n")
        }
        val next = who.size + 1
        append("RULES\n")
        append("- Keep everything the idea says, and never contradict it. Fill in only what it leaves open, with things that naturally go with it. Mend spelling mistakes.\n")
        append(
            if (who.isEmpty()) "- Give each person or animal the idea has a PERSON line, the first being <Subject 1>, the next <Subject 2>, and from then on call them only by these tags. When the idea has nobody in it, leave the PERSON lines out and put nobody in.\n"
            else "- Only if the idea clearly has somebody else in it, give them a PERSON line, starting with <Subject $next>, and call them only by that tag.\n"
        )
        append("- Describe only what can be seen and heard, in plain, exact English: colours, materials, positions, small movements. No feelings, no comparisons.\n")
        append("- Everything has to fit into $seconds seconds at natural speed; one small movement takes about a second. Describe closely what the idea has instead of adding more to it.\n")
        append("- The video model doesn't know how anything is done. Show each action as a chain of small movements: which hand takes what, how the fingers hold it, how arms, shoulders and head move, how objects and cloth answer, and what eyes, brows and mouth do meanwhile.\n")
        append("- That is how closely to look, with another plan. ${if (Details.changing.containsMatchIn(idea)) Details.SHIRT else Details.TEA}\n")
        if (Details.changing.containsMatchIn(idea)) append(Details.CLOTHES_RULE)
        if (Details.violent.containsMatchIn(idea)) append(Details.TONE_RULE)
        append("- Write a SAY line only for words the idea has somebody say, or asks for. Otherwise nobody speaks, and there is no SAY line.\n")
        append("\nAnswer with lines in these forms and nothing else, about 350 to 450 words in all:\n")
        append("PERSON <Subject $next> | man, woman, boy, girl, or else what the idea calls them, such as dog, robot or zombie | one sentence: build, face, hair and clothes, each with its colour; for anything but people, what covers the body\n")
        append("SCENE | two or three sentences: the place, what is in the foreground and background, the materials, the weather or time of day\n")
        append("START | one or two sentences: where everyone is and how they hold themselves before anything happens\n")
        append("ACTION | six to ten sentences: what happens, one thing after the other, step by step, to the end of the clip\n")
        append("SAY <Subject 1> | how the voice sounds, in a few words | the exact words they say (no such line when nobody talks)\n")
        append("CAMERA | two sentences: the framing and angle, and the camera's movement\n")
        append("LIGHT | two sentences: where the light comes from, its colour, the shadows\n")
        append("STYLE | one sentence: the kind of picture (real film footage, unless the idea asks for something else), its colours and grain\n")
        append("SOUND | two sentences: the sounds of the place and of the movements, no speech and no music")
        if (wantsMusic.containsMatchIn(idea)) append("\nMUSIC | one or two sentences: the music the idea asks for: the kind, the instruments, the tempo")
    }

    private val line = Regex("^(PERSON|SCENE|PLACE|START|ACTIONS?|SAYS?|CAMERA|LIGHT(?:ING)?|STYLE|SOUNDS?|MUSIC)\\b\\s*(<Subject \\d+>|\\d+)?\\s*\\d*\\s*[|:]\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val subject = Regex("<Subject (\\d+)>")
    private val silent = Regex("\\bno (?:words?|voice|speech|dialogue|spoken|one (?:speaks|talks))\\b|\\bwordless|\\b(?:does|do)(?:n't| not) (?:speak|talk|say)\\b|\\b(?:silence|silent)\\b|^[(\\[*][^)\\]]*[)\\]*]?$", RegexOption.IGNORE_CASE)
    private val otherTag = Regex("<(?:Picture|Video|Audio) \\d+>")

    /**
     * The model's [answer] for a clip as a prompt in sections, or null when there's nothing in it to use.
     *
     * @param people What's said of those who were there before, kept word for word
     */
    fun readClip(answer: String, idea: String, people: String, who: List<Who>): String? {
        val lines = mutableListOf<Triple<String, String, String>>()
        for (raw in answer.lines()) {
            val clean = raw.replace("*", "").replace("#", "").replace(Regex("^\\s*(?:[-•|]\\s*)+"), "").trim()
            if (clean.isEmpty()) continue
            val m = line.find(clean)
            if (m == null) {
                val last = lines.removeLastOrNull() ?: continue
                lines += last.copy(third = "${last.third} $clean")
                continue
            }
            val name = m.groupValues[1].uppercase()
            val key = when {
                name.startsWith("SAY") -> "SAY"
                name == "PLACE" -> "SCENE"
                name.startsWith("ACTION") -> "ACTION"
                name.startsWith("LIGHT") -> "LIGHT"
                name.startsWith("SOUND") -> "SOUND"
                else -> name
            }
            lines += Triple(key, m.groupValues[2], m.groupValues[3].trim().trim('|').trim())
        }

        // Those the idea brought, numbered after those who were there
        val new = mutableListOf<String>()
        lines.filter { it.first == "PERSON" }.forEach { (_, tag, text) ->
            val number = who.size + new.size + 1
            val said = Regex("\\d+").find(tag)?.value?.toIntOrNull()
            // Often enough it's all in one: "man, middle-aged, wearing a leather apron"
            val cut = if ('|' in text) '|' else ','
            val noun = text.substringBefore(cut).replace(subject, "").trim().replace(Regex("^(?:is )?(?:an?|the) ", RegexOption.IGNORE_CASE), "").replaceFirstChar { it.lowercase() }.trimEnd('.')
            val looks = text.substringAfter(cut, "").replace('|', ',').trim().trimEnd('.').replace(subject, "").trim()
            // One who is there already, described once more, or out of turn
            if (noun.isEmpty() || (said != null && said != number)) return@forEach
            new += "<Subject $number> is ${if (noun[0] in "aeiou") "an" else "a"} $noun" + (if (looks.isEmpty()) "." else ", ${looks.replace(Regex("^(?:is|who is) ", RegexOption.IGNORE_CASE), "").replaceFirstChar { it.lowercase() }}.")
        }
        val known = (1..who.size + new.size).map { "<Subject $it>" }.toSet()
        fun usable(text: String): String = Regex("(?<=[.!?])\\s+").split(Aim.named(text.replace('|', ' ').replace(Regex("</?d>"), ""), who.flatMap { w -> w.names.map { it to w.tag } }.toMap()))
            .filter { s -> !otherTag.containsMatchIn(s) && subject.findAll(s).all { it.value in known } }.joinToString(" ").replace(Regex("\\s+"), " ").trim()
        fun all(vararg keys: String): String = lines.filter { it.first in keys }.map { usable(it.third) }.filter { it.isNotEmpty() }
            .joinToString(" ") { if (it.last() in ".!?") it else "$it." }

        val happens = all("START", "ACTION")
        // Without what happens it isn't the idea any more
        if (all("ACTION").isEmpty()) return null
        val speakers = mutableListOf<String>()
        val dialogue = lines.filter { it.first == "SAY" }.mapNotNull { (_, tag, text) ->
            val words = text.substringAfterLast('|').trim().trim('"', '“', '”').replace(Regex("</?d>|\\[English\\]"), "").trim()
            if (words.none(Char::isLetter) || Regex("^(?:none|n/a|nothing|no one speaks)\\b", RegexOption.IGNORE_CASE).containsMatchIn(words)) return@mapNotNull null
            // A line that says there's no line would be read out loud
            if (silent.containsMatchIn(words) && words.lowercase().trimEnd('.', '!', '?') !in idea.lowercase() || silent.containsMatchIn(text.substringBefore('|'))) return@mapNotNull null
            val voice = (if ('|' in text) text.substringBefore('|') else "").trim().trimEnd('.').replaceFirstChar { it.lowercase() }
                .removePrefix("in ").ifEmpty { "a warm, natural voice" }.let { if (Regex("\\bvoice\\b").containsMatchIn(it)) it else "$it voice" }
                .let { if (Regex("^(?:an?|the|his|her|their) ").containsMatchIn(it)) it else if (it[0] in "aeiou") "an $it" else "a $it" }
            val by = tag.takeIf { it in known } ?: known.singleOrNull() ?: "The person"
            if (by !in speakers) speakers += by
            "$by (S${speakers.indexOf(by) + 1}) says in $voice: <d>[English] ${if (words.last() in ".!?") words else "$words."}</d>"
        }.joinToString(" ")

        val before = PromptSections.sections(people)["People"].orEmpty()
        return listOf(
            "People" to (listOf(before) + new).filter { it.isNotEmpty() }.joinToString(" "), "Scene" to all("SCENE"), "Actions" to happens, "Dialogue" to dialogue,
            "Camera" to all("CAMERA"), "Lighting" to all("LIGHT"), "Style" to all("STYLE"), "Sound" to all("SOUND"),
            "Music" to if (wantsMusic.containsMatchIn(idea)) all("MUSIC") else ""
        ).filter { it.second.isNotEmpty() }.joinToString("\n") { "${it.first}: ${it.second}" }
    }
}

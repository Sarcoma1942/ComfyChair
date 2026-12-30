package sh.hnet.comfychair.model

/**
 * The layout MiniMax H3 was trained to read a reference prompt in, as its own guide sets it out (MiniMax-H3's
 * h3-prompt-writing, full-reference mode): what each thing taken from a picture, clip or sound is
 * (subject_definitions), the kind of job and what it shows (summary), what is kept of each (retention_analysis), the
 * style and then the shots (detailed_description), the sounds (overall_soundscape) and the score (non_diegetic_music).
 *
 * [write] makes it from a prompt in sections, whether cards or a person wrote them. [read] is the way back, so every
 * sentence that is only added for H3 is a fixed one here and can be told from what the user asked for.
 */
internal object H3Layout {
    private const val DEFINITIONS = "subject_definitions"
    private const val SUMMARY = "summary"
    private const val RETENTION = "retention_analysis"
    private const val DETAIL = "detailed_description"
    private const val SOUNDSCAPE = "overall_soundscape"
    private const val MUSIC = "non_diegetic_music"
    private const val FIRST_SHOT = "[Shot 1]"

    private const val TAG = "<(?:Subject|Picture|Video|Audio) \\d+>"
    private const val SUBJECTS = "<Subject \\d+>(?:(?:, | and )<Subject \\d+>)*"
    private val heading = Regex("(?m)^($DEFINITIONS|$SUMMARY|$RETENTION|$DETAIL|$SOUNDSCAPE|$MUSIC):[ \\t]*")

    /** How things from photos appear in a drawn, painted or modelled video. Told to stay as they are, they'd fight its style. */
    private const val IN_STYLE = "redrawn in the style of the video"
    private const val ALL_IN_STYLE = "Everyone and everything in it is made in this style, the people from photographs too; nothing looks photographic."

    /** A place from a photo, in a video set in a time of its own */
    private const val IN_TIME = "as it was in this time"

    /** Something a picture is for, as the sections say it, and as H3 is told once it's a subject of its own. */
    private class Part(
        val said: Regex, val definition: String, val told: String, val back: Regex, val original: String, val kept: String,
        /** [told] and [kept] when the video is drawn or made by hand */
        val redrawn: String = told, val keptRedrawn: String = kept,
        /** The same when it's set in a time of its own */
        val dated: String = told, val keptDated: String = kept
    )

    private val PLACE = Part(
        Regex("The setting is the place shown in (<Picture \\d+>)(?:, kept as it looks there)?\\."),
        "is the place shown in %s.", "The setting is %s, looking exactly as it does in %s.",
        Regex("The setting is <Subject \\d+>, (?:looking exactly as it does in|the place of) (<Picture \\d+>)(?:, (?:$IN_STYLE|$IN_TIME))?\\."),
        "The setting is the place shown in %s, kept as it looks there.", "the place and everything in it are retained.",
        "The setting is %s, the place of %s, $IN_STYLE.", "the place and what is in it stay recognisable, $IN_STYLE.",
        "The setting is %s, the place of %s, $IN_TIME.", "the place stays recognisable, $IN_TIME."
    )
    private val THING = Part(
        Regex("The object shown in (<Picture \\d+>) appears, looking exactly as it does there\\."),
        "is the object shown in %s.", "%s, the object shown in %s, appears, looking exactly as it does there.",
        Regex("<Subject \\d+>, the object shown in (<Picture \\d+>), appears, (?:looking exactly as it does there|$IN_STYLE)\\."),
        "The object shown in %s appears, looking exactly as it does there.", "its shape, colours and details are retained.",
        "%s, the object shown in %s, appears, $IN_STYLE.", "its shape and colours stay recognisable, $IN_STYLE."
    )
    private val LOOK = Part(
        Regex("The colours, light and style follow (<Picture \\d+>)\\."),
        "is the visual style of %s: its colours, light and look.", "The colours, light and style follow %s, the look of %s.",
        Regex("The colours, light and style follow <Subject \\d+>, the look of (<Picture \\d+>)\\."),
        "The colours, light and style follow %s.", "its colours, light and look are retained."
    )
    private val PARTS = listOf(PLACE, THING, LOOK)

    private val startSaid = Regex("It starts from (<Picture \\d+>), exactly as shown\\.\\s*")
    private val startTold = Regex("The shot begins from (<Picture \\d+>), exactly as shown\\.\\s*")
    private val followed = Regex("Follow the movement and the scene of (<Video \\d+>)\\.")

    private val arriving = Regex("(<Subject \\d+>) is not in the shot when it starts")

    /** [person] comes into a shot that has begun without them, where [others] are. */
    fun arrives(person: String, others: List<String>): String =
        "$person is not in the shot when it starts, then comes into view" + (if (others.isEmpty()) "." else " and joins ${list(others)}.")

    private const val KEPT_PERSON = "the same identity, face, hair and build are retained."
    private const val KEPT_DRESSED = "the same identity, face, hair and build are retained, in clothes of the time the video is set in."
    private const val KEPT_DATED = "only the identity, face, hair colour and build are retained; the clothes, background and time of the photograph are not used."
    private const val KEPT_DATED_FACE = "the same identity, face and build are retained, with the new look described; the background and time of the photograph are not used."
    private const val KEPT_FACE = "the same identity, face and build are retained, with the new look described."
    private const val KEPT_OTHER = "the referenced appearance is retained."
    private const val KEPT_CHANGED = "the referenced appearance is retained, with the new look described."
    private const val KEPT_EDIT = "everything is retained apart from the changes described."
    private const val KEPT_SMOOTH = "the scene, its people and the order of events are retained, with the gaps between the pieces filled in."
    private const val KEPT_CONTINUED = "its people, place and look carry on from its last moment."
    private const val KEPT_DRAWN = "recognisable by the same face, hair and build, $IN_STYLE."
    private const val KEPT_DRAWN_FACE = "recognisable by the same face and build, with the new look described, $IN_STYLE."
    private const val KEPT_DRAWN_OTHER = "the referenced appearance stays recognisable, $IN_STYLE."
    private const val KEPT_REMADE = "its people, composition and what happens are retained, everything $IN_STYLE."
    private const val KEPT_CONTINUED_DRAWN = "its people and place carry on from its last moment, $IN_STYLE."
    private const val KEPT_FRAME = "its composition, people and place are retained."
    private const val KEPT_MOVEMENT = "its movement and scene are followed."
    private const val KEPT_SOUND = "the new sound follows it without copying the original signal."
    private const val KEPT_VOICE = "its vocal timbre guides the dialogue without copying the original signal."
    private val KEPT = listOf(
        KEPT_PERSON, KEPT_FACE, KEPT_OTHER, KEPT_CHANGED, KEPT_EDIT, KEPT_SMOOTH, KEPT_CONTINUED, KEPT_FRAME, KEPT_MOVEMENT, KEPT_SOUND, KEPT_VOICE,
        KEPT_DRAWN, KEPT_DRAWN_FACE, KEPT_DRAWN_OTHER, KEPT_REMADE, KEPT_CONTINUED_DRAWN, KEPT_DRESSED, KEPT_DATED, KEPT_DATED_FACE
    ) + PARTS.flatMap { listOf(it.kept, it.keptRedrawn, it.keptDated) }

    private const val EDITED = "is the source video for the target video edit."
    private const val CONTINUED = "is the source video that the target video continues from."
    private const val EDITED_PICTURE = "is the picture being edited, the keyframe of $FIRST_SHOT."
    private const val FIRST_FRAME = "is the first frame of $FIRST_SHOT."
    private const val MOVEMENT = "is the reference for the movement and the scene."
    private const val SOUND = "is the sound reference for the target video."
    private val sourceDefinition =
        Regex("(<(?:Video|Picture) \\d+>) (?:" + listOf(EDITED, CONTINUED, EDITED_PICTURE).joinToString("|") { Regex.escape(it) } + ")")

    /**
     * Without a sound asked for: an empty soundscape says nothing, and "N/A" would be silence. It names sounds that can
     * be heard, as H3 fills one it can't picture with a voice, which reads out the prompt.
     */
    private const val PLAIN_SOUND = "Soft footsteps, the rustle of clothes and the light touch of objects follow each movement, over a steady, gentle background ambience of the place."
    private const val OLD_PLAIN_SOUND = "The natural sounds of the scene and its movement."

    /**
     * When nobody is given words, or not yet: said as what is seen, since H3 has no negative prompt and "nobody talks"
     * would only bring talking up.
     */
    private const val SILENT = "Everyone moves silently, with relaxed, closed lips."
    private const val SILENT_UNTIL = "Everyone moves silently, with relaxed, closed lips, until the first spoken line."

    /** A line and who says it, which only the shots tell in full */
    private val spokenLine = Regex("[^.!?]*<d>.*?</d>")

    /** For laughter and the like, which close lips would spoil */
    private const val WORDLESS = "Everyone makes only natural, wordless sounds."

    /** Things done with words, and with an open mouth but none */
    private val inWords = Regex(
        "\\b(?:say|says|saying|speak|talk|chat|tell|ask|answer|repl(?:y|ies)|whisper|shout|yell|scream|call(?:s|ing)? out|sing(?:s|ing)?\\b|announc|argu|convers|mumbl|mutter|narrat|voice|speech|words)",
        RegexOption.IGNORE_CASE
    )
    private val openMouthed = Regex(
        "\\b(?:hum(?:s|ming)?\\b|cheers?\\b|laugh|giggl|chuckl|gasp|sighs?\\b|yawn|cough|sneez|sob|cr(?:y|ies|ying)\\b|moan|groan|pant(?:s|ing)\\b|breath|kiss|eat(?:s|ing)?\\b|drink|sip|bit(?:es?|ing)\\b|chew|lick|blow|mouth|lips)",
        RegexOption.IGNORE_CASE
    )

    /** What is said of voices in a shot where [happens] is all that goes on; empty when there are words to be heard first. */
    private fun quiet(happens: String): String {
        if (happens.isBlank()) return SILENT
        val spoken = "<d>" in happens
        // Up to the sentence that brings in the first line
        val before = if (spoken) happens.substringBefore("<d>").split(Regex("(?<=[.!?])\\s+")).dropLast(1).joinToString(" ") else happens
        return when {
            before.isBlank() || inWords.containsMatchIn(before) -> ""
            openMouthed.containsMatchIn(before) -> if (spoken) "" else WORDLESS
            else -> if (spoken) SILENT_UNTIL else SILENT
        }
    }

    /** The picture or clip the cards of Edit speak of. */
    private val editSaid = Regex("(?:Keep|Continue|Remake) (<(?:Video|Picture) \\d+>) (?:exactly as it is|smoothly from its last moment|entirely in the new style)|(<Video \\d+>) is broken-up pieces of one scene")

    private val personDefinition = Regex(
        "^(<Subject \\d+>) is (?:the|an?) (man\\b|woman\\b|person\\b|(?<!the )[a-z][a-z' -]*?(?= with | of | in |[,.]|$))(?: (?:shown )?in $TAG(?:(?:, | and )$TAG)*)?" +
            "(?:, the same person in (?:each|both))?(?:, with the same (?:face, hair and build|face and build))?(.*)$"
    )

    /** What somebody looks like, rather than something they do. */
    private val worn = Regex("^$SUBJECTS (?:wears?|is wearing|are wearing|has|have) ")

    private fun list(items: List<String>): String =
        if (items.size < 2) items.joinToString() else items.dropLast(1).joinToString(", ") + " and " + items.last()

    /** What is said about people: what each tag is ("<Subject 1> is ..."), and the rest (clothes, expressions). */
    private fun definitions(people: String): Pair<List<String>, List<String>> =
        people.split(Regex("(?<=[.!?>])\\s+(?=$TAG)")).filter { it.isNotBlank() }.partition { Regex("^$TAG is (?:the|a|an) ").containsMatchIn(it) }

    /** Who is there, for the shot to introduce them: H3 wants each described where they first appear. */
    private fun cast(definitions: List<String>, said: String): String {
        // Those still to come in aren't there yet
        val outside = arriving.findAll(said).map { it.groupValues[1] }.toSet()
        val people = definitions.filter { it.substringBefore('>') + ">" !in outside }.mapNotNull { personDefinition.find(it) }.map { m ->
            val (tag, noun, rest) = m.destructured
            "$tag, the $noun" + rest.trimEnd().substringBefore(". ").trimEnd('.')
        }
        return when (people.size) {
            0 -> ""
            1 -> "The person in this shot is ${people[0]}."
            else -> "The people in this shot are ${people.dropLast(1).joinToString("; ")}; and ${people.last()}."
        }
    }

    /** A speaker's number after who it is, as H3 reads it: "<Subject 1> (S1) says". */
    private fun speakers(text: String): String =
        text.replace(Regex("\\((S\\d+(?:,S\\d+)*)\\) ($SUBJECTS|She|He|They|The person)(?= )"), "$2 ($1)")

    /**
     * @param parts The text of each section that has some, by its name
     * @param edited The tag of what Edit changes
     */
    fun write(parts: Map<String, String>, edited: String?): String {
        val texts = parts.mapValues { (_, text) -> speakers(text) }.toMutableMap()
        fun text(section: String) = texts[section].orEmpty()
        val everything = parts.values.joinToString(" ")
        val (written, looks) = definitions(text("People"))
        val definitions = written.toMutableList()
        val retention = mutableListOf<Pair<String, String>>()
        val kinds = linkedSetOf<String>()
        val redrawn = Looks.redraws(text("Style"))
        // The time comes before the place; clothes chosen for somebody win over it
        val time = text(Periods.SECTION)
        val dressed = (text("People") + " " + text("Actions")).contains(Regex("\\b(?:wears?|wearing)\\b"))
        val period = Periods.forModel(time, dressed)
        texts.remove(Periods.SECTION)
        val dated = period.isNotEmpty()

        // The picture or clip that is changed or carried on
        val source = edited ?: editSaid.find(everything)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } } ?: sourceDefinition.find(everything)?.groupValues?.get(1)
        val ofPicture = source?.startsWith("<Picture") == true
        val goesOn = source != null && !ofPicture && ("Continue $source" in everything || "$source $CONTINUED" in everything)
        if (source != null) {
            if (definitions.none { it.startsWith("$source is ") }) {
                definitions.add(0, "$source " + (if (ofPicture) EDITED_PICTURE else if (goesOn) CONTINUED else EDITED))
            }
            kinds += if (ofPicture) "keyframe completion" else if (goesOn) "video continuation" else "video editing"
            retention += source to when {
                ofPicture -> "($FIRST_SHOT keyframe): partially_preserved - " + if (redrawn) KEPT_REMADE else KEPT_EDIT
                goesOn && redrawn -> "(source video): partially_preserved - $KEPT_CONTINUED_DRAWN"
                goesOn -> "(source video): fully_preserved - $KEPT_CONTINUED"
                "$source is broken-up pieces" in everything -> "(source video): partially_preserved - $KEPT_SMOOTH"
                else -> "(source video): partially_preserved - " + if (redrawn) KEPT_REMADE else KEPT_EDIT
            }
        }

        // Places, things and looks taken from a picture are subjects too, numbered after the others
        val partOf = mutableMapOf<String, Part>()
        var next = (Regex("<Subject (\\d+)>").findAll(everything).maxOfOrNull { it.groupValues[1].toIntOrNull() ?: 0 } ?: 0) + 1
        texts.keys.toList().forEach { section ->
            PARTS.forEach { part ->
                texts[section] = part.said.replace(text(section)) { match ->
                    val subject = "<Subject ${next++}>"
                    partOf[subject] = part
                    definitions += "$subject " + part.definition.format(match.groupValues[1])
                    (if (redrawn) part.redrawn else if (dated) part.dated else part.told).format(subject, match.groupValues[1])
                }
            }
        }
        val start = startSaid.find(everything)?.groupValues?.get(1)
        if (start != null) {
            texts.keys.toList().forEach { texts[it] = startSaid.replace(text(it), "").trim() }
            definitions += "$start $FIRST_FRAME"
            kinds += "keyframe completion"
        }

        // The shots: where it is, who is there and what they look like, then what happens
        val changes = text("Actions")
        val rest = listOf(text("Dialogue"), text("Camera"), text("Lighting"))
        val somebody = "<Subject " in everything || text("People").isNotEmpty() || changes.isNotEmpty()
        // What is edited keeps the voices it has
        val quiet = if (!somebody || source != null && !goesOn) "" else quiet((listOf(looks.joinToString(" "), changes) + rest).fold("", ::joined))
        val intro = listOf(
            start?.let { "The shot begins from $it, exactly as shown." }.orEmpty(), period, if (dated) Periods.placed(text("Scene"), time) else text("Scene"),
            if (source == null) cast(definitions, changes) else "",
            if (dated && !dressed && source == null && definitions.any { personDefinition.containsMatchIn(it) }) Periods.dressed(time) else "", if (source == null) quiet else "", looks.joinToString(" ")
        )
        val opening = changes.startsWith(FIRST_SHOT)
        val action = changes.removePrefix(FIRST_SHOT).trim()
        val oneTake = !Regex("\\b(?:cuts?|cutting|montage|transitions?)\\b", RegexOption.IGNORE_CASE).containsMatchIn(action + " " + rest.joinToString(" "))
        // What Edit is to do comes before the changes themselves
        val body = (if (source == null) intro + (if (dated && action.isNotEmpty()) Periods.staying(action, time, oneTake) else action) + rest else listOf(quiet, action) + intro + rest).fold("") { all, one -> joined(all, one) }
        val shots = if (body.isEmpty() && !opening) "" else "$FIRST_SHOT $body".trim().replace(Regex("\\s+(?=\\[Shot \\d+\\] At )"), "\n")
        val style = text("Style").ifEmpty { if (source == null) "" else keptStyle(source) }.let {
            // Without anything from a photo or clip there's nothing to argue with
            if (redrawn && Regex("<(?:Picture|Video) \\d+>").containsMatchIn(everything)) joined(it, ALL_IN_STYLE) else it
        }.let { if (dated) joined(it, Periods.always(time)) else it }

        // What is kept of everything that comes from a picture, a clip or a sound
        val byShot = shots.split(Regex("(?=\\[Shot \\d+\\] )")).filter { it.startsWith("[Shot") }
        definitions.forEach { definition ->
            val tag = Regex("^<Subject \\d+>").find(definition)?.value ?: return@forEach
            if (!Regex("<(?:Picture|Video) \\d+>").containsMatchIn(definition)) return@forEach
            val seen = byShot.filter { tag in it }.map { it.substringBefore(']') + "]" }.ifEmpty { listOf(FIRST_SHOT) }
            val part = partOf[tag]
            val isPerson = personDefinition.containsMatchIn(definition)
            val changed = "with the same face and build" in definition ||
                Regex("(?:^|[.!?>\\]] |, | and )$tag(?:(?:, | and )<Subject \\d+>)* (?:wears?|is wearing|are wearing|has|have) ").containsMatchIn(shots)
            retention += tag to "(appears in ${seen.joinToString(", ")}): " + when {
                part != null && redrawn && part.keptRedrawn != part.kept -> "partially_preserved - ${part.keptRedrawn}"
                part != null && dated && part.keptDated != part.kept -> "partially_preserved - ${part.keptDated}"
                part != null -> "fully_preserved - ${part.kept}"
                redrawn -> "partially_preserved - " + if (!isPerson) KEPT_DRAWN_OTHER else if (changed) KEPT_DRAWN_FACE else KEPT_DRAWN
                dated && isPerson && !changed && source == null -> "partially_preserved - $KEPT_DATED"
                dated && isPerson && source == null -> "partially_preserved - $KEPT_DATED_FACE"
                changed -> "partially_preserved - " + if (isPerson) KEPT_FACE else KEPT_CHANGED
                else -> "fully_preserved - " + if (isPerson) KEPT_PERSON else KEPT_OTHER
            }
            if (Regex("<(?:Picture|Video) \\d+>").findAll(definition).any { it.value != source }) kinds += "reference generation"
        }
        start?.let { retention += it to "($FIRST_SHOT first frame): fully_preserved - $KEPT_FRAME" }
        followed.findAll(everything).map { it.groupValues[1] }.distinct().forEach { video ->
            if (definitions.none { it.startsWith("$video is ") }) definitions += "$video $MOVEMENT"
            retention += video to "(movement and scene): partially_preserved - $KEPT_MOVEMENT"
            kinds += "reference generation"
        }
        Regex("<Audio \\d+>").findAll(everything).map { it.value }.distinct().forEach { audio ->
            if (definitions.none { it.startsWith("$audio is ") }) definitions += "$audio $SOUND"
            val isVoice = definitions.any { it.startsWith("$audio is the voice-timbre reference") }
            retention += audio to ": reference - " + if (isVoice) KEPT_VOICE else KEPT_SOUND
            kinds += "audio reference"
        }

        // The kind of job, who and where, and the first of what happens
        val people = definitions.filter { personDefinition.containsMatchIn(it) }.map { it.substringBefore('>') + ">" }
        val place = partOf.entries.firstOrNull { it.value === PLACE }?.key
        val sentences = Regex(".*?[.!?](?=\\s|$)|.+$").findAll(action.substringBefore("[Shot ").replace(spokenLine, "")).map { it.value.trim() }
            .filter { it.isNotEmpty() && !worn.containsMatchIn(it) }
        val shows = when {
            goesOn -> "The target video continues $source."
            source != null -> "The target video is an edited version of $source."
            people.isNotEmpty() -> "The target video shows ${list(people)}" + (place?.let { " in $it" } ?: "") + "."
            place != null -> "The target video is set in $place."
            else -> ""
        }
        val summary = listOf(
            if (kinds.isEmpty()) "" else "[${kinds.joinToString(" + ")}]", shows, Periods.short(parts[Periods.SECTION].orEmpty()), sentences.take(if (source == null) 1 else 2).joinToString(" ")
        ).filter { it.isNotEmpty() }.joinToString(" ")

        return listOf(
            DEFINITIONS to definitions.joinToString("\n"),
            SUMMARY to summary,
            RETENTION to retention.joinToString("\n") { (tag, kept) -> if (kept.startsWith(":")) tag + kept else "$tag $kept" },
            DETAIL to listOf(style, shots).filter { it.isNotEmpty() }.joinToString("\n"),
            SOUNDSCAPE to text("Sound").ifEmpty { PLAIN_SOUND },
            MUSIC to text("Music").ifEmpty { "N/A" }
        ).joinToString("\n\n") { (name, value) -> "$name:\n$value" }
    }

    private fun keptStyle(source: String) = "The target video keeps the visual style of $source."

    private fun joined(before: String, text: String): String = when {
        before.isEmpty() -> text.trim()
        text.isBlank() -> before
        else -> before + (if (before.last() in ".!?,;:)>]") " " else ". ") + text.trim()
    }

    /**
     * A prompt [write] laid out, in sections again; null for any other prompt, or when somebody wrote what to keep
     * themselves (the sections have no place for it).
     */
    fun read(prompt: String): String? {
        val matches = heading.findAll(prompt).toList()
        if (matches.size < 4) return null
        val fields = matches.mapIndexed { i, m ->
            val end = if (i + 1 < matches.size) matches[i + 1].range.first else prompt.length
            m.groupValues[1] to prompt.substring(m.range.last + 1, end).trim()
        }.toMap()
        if (fields[RETENTION].orEmpty().lines().any { line -> line.isNotBlank() && KEPT.none { line.trim().endsWith(" - $it") } }) return null

        val detail = fields[DETAIL].orEmpty()
        val style = if (FIRST_SHOT in detail) detail.substringBefore(FIRST_SHOT).replace(ALL_IN_STYLE, "").let(Periods::once) else ""
        var body = (if (FIRST_SHOT in detail) detail.substringAfter(FIRST_SHOT) else detail).replace(Regex("\\s*\\n\\s*"), " ").let(Periods::once)
        listOf(SILENT_UNTIL, SILENT, WORDLESS).forEach { body = body.replaceFirst(it, "").replace(Regex(" {2,}"), " ").trim() }
        val saysSource = editSaid.containsMatchIn(body)
        val added = PARTS.map { Regex("<Subject \\d+> " + it.definition.split("%s").joinToString("<Picture \\d+>") { t -> Regex.escape(t) }) } +
            Regex("<Picture \\d+> " + Regex.escape(FIRST_FRAME)) + Regex("<Video \\d+> " + Regex.escape(MOVEMENT)) + Regex("<Audio \\d+> " + Regex.escape(SOUND))
        val definitions = fields[DEFINITIONS].orEmpty().lines().map { it.trim() }.filter { line ->
            line.isNotEmpty() && added.none { it.matches(line) } && !(saysSource && sourceDefinition.matches(line))
        }
        cast(definitions, body).takeIf { it.isNotEmpty() }?.let { body = body.replaceFirst(it, "").replace(Regex(" {2,}"), " ").trim() }
        val (period, untimed) = Periods.read(body)
        body = untimed
        fun back(text: String) = PARTS.fold(text) { all, part -> part.back.replace(all) { part.original.format(it.groupValues[1]) } }
        body = back(body)
        val start = startTold.find(body)?.groupValues?.get(1)
        body = startTold.replace(body, "").trim()
        val scene = mutableListOf<String>()
        val setting = Regex("^(?:The setting is [^.]*|The object shown in <Picture \\d+> appears, looking exactly as it does there)\\.\\s*")
        while (true) {
            val found = setting.find(body) ?: break
            scene += found.value.trim()
            body = body.removeRange(found.range).trim()
        }
        if (start != null) body = "It starts from $start, exactly as shown. $body".trim()

        val sound = fields[SOUNDSCAPE].orEmpty().takeUnless { it == PLAIN_SOUND || it == OLD_PLAIN_SOUND }.orEmpty()
        val music = fields[MUSIC].orEmpty().takeUnless { it.equals("N/A", ignoreCase = true) }.orEmpty()
        val lines = listOfNotNull("People: " + definitions.joinToString(" "), "Period: $period".takeIf { period.isNotEmpty() }, "Scene: " + scene.joinToString(" "), "Actions: $body").toMutableList()
        if (style.isNotEmpty() && !Regex("The target video keeps the visual style of $TAG\\.").matches(style)) {
            lines += "Style: " + back(style.replace(Regex("\\s*\\n\\s*"), " "))
        }
        if (sound.isNotEmpty()) lines += "Sound: $sound"
        if (music.isNotEmpty()) lines += "Music: $music"
        return lines.joinToString("\n")
    }

    /**
     * [prompt] told that its shot goes on from the one before; <Picture [picture]>, if there was a place for it, is
     * where that one ended. A prompt that isn't laid out for H3 just starts with it.
     */
    fun carryOn(prompt: String, picture: Int?): String {
        val kept = "carries straight on without a cut, with the same people, clothes, place and light."
        val words = if (picture == null) "This shot goes on from the moment before and $kept"
        else "<Picture $picture> is the first frame of this shot, which $kept"
        val at = Regex("(?m)^$DETAIL:").find(prompt)?.range?.last?.plus(1)
        if (at == null) return if (FIRST_SHOT in prompt) prompt.replaceFirst(FIRST_SHOT, "$FIRST_SHOT $words") else "$words $prompt".trim()
        var head = prompt.substring(0, at)
        val rest = prompt.substring(at)
        if (picture != null) {
            val tag = "<Picture $picture>"
            fun add(section: String, line: String) {
                val m = Regex("(?m)^$section:\\n([\\s\\S]*?)(?=\\n\\n|\\n?$DETAIL:|\\z)").find(head) ?: return
                val before = m.groupValues[1].trimEnd()
                head = head.replaceRange(m.range, "$section:\n" + (if (before.isEmpty()) line else "$before\n$line"))
            }
            add(DEFINITIONS, "$tag $FIRST_FRAME")
            add(RETENTION, "$tag ($FIRST_SHOT first frame): fully_preserved - $KEPT_FRAME")
            head = Regex("(?m)^$SUMMARY:\\n(\\[([^\\]]*)\\] ?)?").replace(head) { m ->
                val kinds = m.groupValues[2].split(" + ").filter { it.isNotBlank() } + "keyframe completion"
                "$SUMMARY:\n[${kinds.distinct().joinToString(" + ")}] "
            }
        }
        return head + if (FIRST_SHOT in rest) rest.replaceFirst(FIRST_SHOT, "$FIRST_SHOT $words") else rest.replaceFirst("\n", "\n$FIRST_SHOT $words ").replace("$words \n", "$words\n")
    }

    /** [prompt], laid out for H3, with [words] said of the look of the whole. */
    fun withStyle(prompt: String, words: String): String {
        val at = Regex("(?m)^\\s*(?:$DETAIL|integrated_multimodal_description)\\s*:[ \\t]*\\n?").find(prompt)?.range?.last?.plus(1) ?: return "$words $prompt"
        return prompt.substring(0, at) + words + (if (prompt.startsWith("$FIRST_SHOT", at)) "\n" else " ") + prompt.substring(at)
    }

    /** What says that the shot starts from <Picture [picture]>, in a prompt in sections or any other. */
    fun startsFrom(picture: Int): String = "It starts from <Picture $picture>, exactly as shown."

    /** [prompt] without the picture it starts from, for another to be named. */
    fun withoutStart(prompt: String): String = startSaid.replace(prompt, "").trimEnd()

    /**
     * [prompt], as the user has it, made to start from <Picture [picture]>: said in it if it isn't yet, and the picture
     * no longer named as the place, a thing or the look.
     */
    fun startingFrom(prompt: String, picture: Int): String {
        if (firstFrame(prompt) == picture) return prompt
        val rest = PARTS.fold(withoutStart(prompt)) { all, part ->
            part.said.replace(all) { if (it.groupValues[1] == "<Picture $picture>") "" else it.value }
        }
        return PromptSections.add(rest, startsFrom(picture), "Actions".takeIf { rest.isBlank() || PromptSections.isSectioned(rest) })
    }

    /** The number of the picture [prompt] starts from, as it's sent; null when it starts from none. */
    fun firstFrame(prompt: String): Int? =
        (Regex("<Picture (\\d+)> " + Regex.escape(FIRST_FRAME)).find(prompt) ?: Regex("It starts from <Picture (\\d+)>, exactly as shown\\.").find(prompt))
            ?.groupValues?.get(1)?.toIntOrNull()

    /** Whether [prompt] has H3's own layout already, this one or the one without references. */
    fun isLaidOut(prompt: String): Boolean = Regex("(?m)^\\s*(?:$DETAIL|$SUMMARY|$DEFINITIONS|integrated_multimodal_description)\\s*:").containsMatchIn(prompt)

    /** How many words describe the shots, which H3's guide wants 350 to 500 of for something new. */
    fun detailWords(laidOut: String): Int =
        laidOut.substringAfter("$DETAIL:", "").substringBefore("\n\n$SOUNDSCAPE").split(Regex("\\s+")).count { word -> word.any(Char::isLetter) }
}

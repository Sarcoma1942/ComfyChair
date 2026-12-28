package sh.hnet.comfychair.model

/**
 * A card's rough description made into a good one by the server's language model: what it's asked, and its answer as
 * the card's words. Everything the user said stays; the model says it better and fills in what goes with it.
 */
object Polish {
    /** The folder of ComfyUI's output the words are saved in */
    const val FOLDER = "comfychair_polish"

    /** Room for a full paragraph; the answer ends by itself */
    const val MAX_LENGTH = 700

    /** [section] of [question] for somebody rather than something */
    const val PERSON = "Person"

    /** What was made of the words, and a name for the card where one was given. */
    data class Answer(val name: String, val words: String)

    private val tag = Regex("<[A-Z][a-z]+ \\d+>")

    /** What a good description of each kind says, how long it is, and how it starts. */
    private fun form(section: String, rough: String): String = when (section) {
        PERSON -> "It is what a person looks like. Say their build, face, skin, eyes and hair, each with its exact colour and shape, and one small thing that sets them apart. " +
            "Write one flowing sentence of 30 to 60 words, its parts set apart by commas. " +
            if (Regex("^an? ", RegexOption.IGNORE_CASE).containsMatchIn(rough)) "It starts the way the rough one does, with who it is, such as: a tall man in his fifties with short grey hair."
            else "Its first word is with, such as: with long red hair and green eyes. Don't say whether it is a man or a woman unless the rough one does."
        "People" -> "It is what a person has on, or their hair. Say the exact shade, cut and length, the material and how it hangs or sits, and small details such as buttons, seams or wear. " +
            "Write two to four full sentences. Its first word is wears or has, and it says They where the person is named again."
        "Actions" -> "It is something a person does in a video clip of a few seconds. Say how it looks while it happens: how the body moves, what the hands do, the face and the eyes, how fast and with how much force, and how it ends. " +
            "Keep to this one action; don't add another. Write one to three full sentences. It starts with a verb such as walks, turns or lifts, and it says They where the person is named again."
        "Dialogue" -> "It is what a person says out loud in a short video clip. If the rough one tells what they should say, write the line itself; if it is already a line, make it sound the way people really talk, with the same meaning. " +
            "Write only the spoken words, at most two short sentences, in the language the line is in, without quotation marks and without saying who speaks or how."
        "Scene" -> "It is the place where a video happens. Say what is in the foreground, the middle and the background, with exact colours, materials and condition, then the time of day, the weather or air, and the mood. " +
            "Write three to five full sentences. Put no people in it unless the rough one does."
        Periods.SECTION -> "It is the time period a video is set in. Say which years, and what people of that time wear, how their hair looks, and the buildings, vehicles, objects and light seen around them; true to history, or for a made-up time, fitting it. " +
            "Write two or three full sentences. The first starts with: The time period is."
        "Camera" -> "It is how the camera films a video clip. Say how near it is, how high and at what angle, one clear movement with its direction and speed, or that it stays still, and what is sharp. Write one to three full sentences."
        "Lighting" -> "It is the light in a video. Say where it comes from, whether it is hard or soft, its colour, what it falls on, and how deep the shadows are. Write one to three full sentences."
        "Style" -> "It is the look of a video. Say what kind of picture it is, its colours, contrast and grain, and what is sharp or blurred. Write one to three full sentences."
        "Sound" -> "It is what is heard in a video, without music. Say each sound, what makes it, how near and loud it is, and how it changes. Write one or two full sentences."
        "Music" -> "It is the music of a video. Say the kind, the instruments, the tempo and the mood, and how it grows or fades. Write one or two full sentences."
        else -> "It is part of what happens in a video. Say exactly what is seen or heard. Write two to four full sentences."
    }

    /**
     * What the model is asked.
     *
     * @param section The prompt section the words are for, or [PERSON]
     * @param seen Whether pictures of the person go along
     * @param aimed Whether it's something done to somebody else
     */
    fun question(section: String, name: String, rough: String, seen: Boolean = false, aimed: Boolean = false): String = buildString {
        append("Someone jotted down a rough description for a video generator. Turn it into an excellent one: vivid, precise and easy to picture.\n")
        if (name.isNotBlank()) append("Called: ${name.trim()}\n")
        append("Rough description: ${rough.trim()}\n\n")
        append("${form(section, rough.trim())}\n")
        if (section == "Actions" && (aimed || Regex("\\bsome(?:one|body)\\b", RegexOption.IGNORE_CASE).containsMatchIn(rough))) {
            append("It is done to a second person. Speak of them as someone, exactly that word, the first time; if the rough one calls them by a name, keep the name.\n")
        }
        if (seen) append("The pictures show this person. Where the rough description says nothing, say only what can be seen in them.\n")
        append("Keep everything the rough description says, and never contradict it. Add only details that naturally go with it. Mend spelling mistakes. ")
        append("Name things that can be seen or heard, not feelings or opinions, and never use words such as beautiful, stunning or perfect.")
        if (section != "Dialogue") append(" Write in plain English, whatever language the rough description is in.")
        if (tag.containsMatchIn(rough)) append(" Keep every mark such as <Picture 1> exactly as it is.")
        append("\n\nAnswer in this form and nothing else: a short name of at most four words, then the sign |, then the description.")
    }

    /** The model's [answer] to the [rough] words, or null when there is nothing in it. */
    fun read(answer: String, section: String, rough: String): Answer? {
        val lines = answer.lines().map { it.replace("*", "").trim() }.filter { it.trim('|', ' ', '-').isNotEmpty() }
        val text = lines.joinToString(" ").replace(Regex("\\s+"), " ")
        val named = '|' in text
        val name = if (named) text.substringBefore('|').trim().trimEnd('.', ':') else ""
        var words = (if (named) text.substringAfter('|') else text).replace('|', ' ')
            .replace(Regex("^\\s*(?:description|improved description|rewritten)\\s*:\\s*", RegexOption.IGNORE_CASE), "").trim()
        words = unquoted(words)
        if (section != "Dialogue") words = Telling.whole(words)
        if (words.none(Char::isLetter)) return null
        when (section) {
            PERSON -> words = words.replaceFirstChar { it.lowercase() }.trimEnd('.')
            "People", "Actions" -> {
                // "They dance" said of one person is "dances"
                words = Regex("^They (\\w+)", RegexOption.IGNORE_CASE).replace(words) { it.value.dropLast(it.groupValues[1].length) + ofOne(it.groupValues[1]) }
                words = words.replaceFirst(Regex("^(?:the |a )?(?:person|woman|man|girl|boy|she|he|they) (?:(?:is|are) )?(?=[a-z])", RegexOption.IGNORE_CASE), "")
                    .replaceFirst(Regex("^wear(?:ing)? ", RegexOption.IGNORE_CASE), "wears ").replaceFirst(Regex("^have ", RegexOption.IGNORE_CASE), "has ")
                    .replaceFirstChar { it.lowercase() }
                if (section == "People" && !Regex("^(?:wears|has|is)\\b").containsMatchIn(words)) words = "wears $words"
            }
            else -> words = words.replaceFirstChar { it.uppercase() }
        }
        // A picture, clip or person it forgot about would be lost to the prompt
        if (tag.findAll(rough).any { it.value !in words }) words = "${rough.trim()} $words"
        return Answer(if (name.length in 1..40) name else "", words)
    }

    private fun ofOne(verb: String): String = when {
        verb == "have" -> "has"
        verb in setOf("are", "is", "has") || (verb.endsWith("s") && !verb.endsWith("ss")) -> verb
        Regex("(?:s|sh|ch|x|z|o)$").containsMatchIn(verb) -> verb + "es"
        Regex("[^aeiou]y$").containsMatchIn(verb) -> verb.dropLast(1) + "ies"
        else -> verb + "s"
    }

    private fun unquoted(text: String): String =
        if (text.length > 1 && text.first() in "\"“" && text.last() in "\"”" && text.drop(1).dropLast(1).none { it in "\"“”" }) text.drop(1).dropLast(1).trim() else text
}

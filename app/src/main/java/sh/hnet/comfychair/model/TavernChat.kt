package sh.hnet.comfychair.model

import org.json.JSONArray

/** A SillyTavern chat as a story: told from outside, with everybody by name, and what's said in quotes. */
object TavernChat {
    /** One message; [mine] is one of the user's own. */
    data class Message(val name: String, val mine: Boolean, val text: String)

    /** The messages of the chat file [json], without its header, hidden ones and empty ones. */
    fun read(json: String): List<Message> {
        val array = try { JSONArray(json) } catch (_: Exception) { return emptyList() }
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            if (!o.has("mes") || o.optBoolean("is_system")) return@mapNotNull null
            val text = clean(o.optString("mes"))
            if (text.isEmpty()) null else Message(o.optString("name").trim(), o.optBoolean("is_user"), text)
        }
    }

    /** What the user goes by in [messages]. */
    fun me(messages: List<Message>): String = messages.firstOrNull { it.mine }?.name.orEmpty()

    /** [text] without what isn't part of the roleplay: thinking, code, pictures, markup and asides. */
    internal fun clean(text: String): String = text.replace("\r", "")
        .replace(Regex("(?is)<(think|thinking|reasoning)>.*?</\\1>"), "").replace(Regex("(?is)^.*?</(?:think|thinking|reasoning)>"), "")
        .replace(Regex("(?s)```.*?```"), "").replace(Regex("(?is)<(style|script|details)\\b.*?</\\1>"), "").replace(Regex("(?s)<!--.*?-->"), "")
        .replace(Regex("!\\[[^\\]]*\\]\\([^)]*\\)"), "").replace(Regex("\\[([^\\]]*)\\]\\([^)]*\\)"), "$1")
        .replace(Regex("(?i)<br\\s*/?>|</p>"), "\n").replace(Regex("</?[A-Za-z][^<>]*>"), "")
        .replace(Regex("(?s)\\(\\(.*?\\)\\)"), "").replace(Regex("(?i)[(\\[]\\s*OOC\\b[^)\\]]*[)\\]]"), "").replace(Regex("(?im)^\\s*OOC\\s*:.*$"), "")
        .replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").replace("&amp;", "&")
        .lines().map { it.replace(Regex("^\\s*(?:#{1,6}|>)\\s+"), "").replace(Regex("[ \\t]+"), " ").trim() }
        .filterNot { line -> line.isNotEmpty() && line.all { it in "-=*_~ " } }.joinToString("\n").replace(Regex("\\n{2,}"), "\n").trim()

    /** The story [messages] tell, with the user called [me]. */
    fun story(messages: List<Message>, me: String): String {
        val own = messages.filter { it.mine }.map { it.name }.toSet()
        val others = messages.filterNot { it.mine }.map { it.name }.distinct()
        val hero = me.trim().ifEmpty { own.firstOrNull().orEmpty() }.ifEmpty { "User" }
        fun macros(text: String, who: String) = text.replace(Regex("\\{\\{user\\}\\}|<USER>", RegexOption.IGNORE_CASE)) { hero }.replace(Regex("\\{\\{char\\}\\}|<BOT>", RegexOption.IGNORE_CASE)) { who }
        return messages.joinToString("\n\n") { m ->
            val who = if (m.mine) hero else m.name
            // Whoever is spoken to: nobody can tell among several
            val to = if (m.mine) others.singleOrNull() else hero
            told(macros(m.text, if (m.mine) to ?: who else who), who, to)
        }.let { text ->
            // Another name for the user is theirs in what the others tell as well
            own.filter { it.length > 2 && it != hero && it.lowercase() != "you" }.fold(text) { all, old -> all.replace(Regex("(?<![\\p{L}\\p{N}])${Regex.escape(old)}(?![\\p{L}\\p{N}])")) { hero } }
        }
    }

    private class Piece(val text: String, val spoken: Boolean)

    private val quote = Regex("\"([^\"]+)\"|“([^”]+)”|„([^“”]+)[“”]|«([^»]+)»")
    private val starred = Regex("\\*{1,3}([^*]+)\\*{1,3}|(?<![\\p{L}\\p{N}])_([^_]+)_(?![\\p{L}\\p{N}])")

    private fun cut(text: String, by: Regex, matchIsSpoken: Boolean): List<Piece> {
        val out = mutableListOf<Piece>()
        var at = 0
        fun add(piece: String, spoken: Boolean) {
            val plain = piece.replace("*", "").trim()
            if (plain.any { it.isLetterOrDigit() }) out += Piece(plain, spoken)
        }
        for (m in by.findAll(text)) {
            add(text.substring(at, m.range.first), !matchIsSpoken)
            add(m.groupValues.drop(1).first { it.isNotEmpty() }, matchIsSpoken)
            at = m.range.last + 1
        }
        add(text.substring(at), !matchIsSpoken)
        return out
    }

    private fun told(text: String, who: String, to: String?): String {
        val quotes = quote.containsMatchIn(text)
        val stars = starred.containsMatchIn(text)
        return text.lines().filter { it.isNotBlank() }.joinToString("\n\n") { line ->
            val pieces = when {
                quotes -> cut(line, quote, true)
                stars -> cut(stressed(line), starred, false)
                // Neither: someone just talking, unless they're spoken of
                else -> listOf(Piece(line, !Regex("^(?:${Regex.escape(who)}|He|She|They)\\b").containsMatchIn(line)))
            }
            var named = false
            pieces.joinToString(" ") { piece ->
                if (piece.spoken) (if (named) "" else "$who: ").also { named = true } + "\"" + piece.text.replace('"', '\'') + "\""
                else outside(piece.text, who, to, !named || piece.text.first().isLowerCase()).also { named = named || who in it }
            }
        }
    }

    /** A word in stars only to stress it, within what's said, isn't something done. */
    private fun stressed(line: String): String =
        line.replace(Regex("(?<=[\\p{L},] )\\*{1,3}([\\p{L}']+)\\*{1,3}(?=[ .,!?][^*]*|$)")) { m -> if (m.groupValues[1].endsWith("s")) m.value else m.groupValues[1] }

    private val notNow = ("can could will would shall should may might must had did was were went took saw said told gave got made came ran sat stood held felt found left lay " +
        "kept knew let put set hit cut shut read spoke broke woke chose drew threw grew blew flew fell led met paid sent spent slept swung hung caught brought thought bought sought fought " +
        "taught heard began drank sang rose rode wrote drove wore tore bent built lost won shot slid stuck struck swore understood and or but then also just never always still now only " +
        "to in on at with from for of the a an who that").split(' ').toSet()

    /** "I slowly push" with [who] for the "I": "Jon slowly pushes". */
    private fun third(text: String, pronoun: String, who: String): String =
        Regex("(?<![\\p{L}\\p{N}'’])$pronoun(?= )((?: [a-z]+ly)?) ([a-z]+)(?![\\p{L}'’])").replace(text) { m ->
            val verb = m.groupValues[2]
            val now = when {
                verb in notNow || verb.length < 2 || Regex("(?:ed|ing|ly|[^s]s)$").containsMatchIn(verb) && verb !in listOf("bring", "need", "feed", "speed", "rely", "fly") -> verb
                Regex("(?:s|sh|ch|x|z|o)$").containsMatchIn(verb) -> verb + "es"
                Regex("[^aeiou]y$").containsMatchIn(verb) -> verb.dropLast(1) + "ies"
                else -> verb + "s"
            }
            "$who${m.groupValues[1]} $now"
        }.replace(Regex("(?<![\\p{L}\\p{N}'’])$pronoun(?![\\p{L}\\p{N}'’])")) { who }

    /** What [who] does, told from outside: "smiles at you" is "Maya smiles at Jon". */
    private fun outside(text: String, who: String, to: String?, first: Boolean): String {
        var out = text
        fun swap(pattern: String, with: String) { out = out.replace(Regex("(?<![\\p{L}\\p{N}'’])(?:$pattern)(?![\\p{L}\\p{N}'’])")) { with } }
        val english = Regex("\\b(?:the|and|you|your|my|is|at|to|her|his|with|of|I|[a-z]+ly)\\b").containsMatchIn(text)
        if (english) {
            swap("I am|I['’]m", "$who is"); swap("I have|I['’]ve", "$who has"); out = third(out, "I", who)
            swap("[Mm]yself", "themselves"); swap("[Mm]e", who); swap("[Mm]y|[Mm]ine", if (who in out) "their" else "$who's")
            if (to != null) {
                swap("[Yy]ou are|[Yy]ou['’]re", "$to is"); swap("[Yy]ou have|[Yy]ou['’]ve", "$to has")
                out = third(out, "You", to); swap("[Yy]ourself|[Yy]ou", to); swap("[Yy]ours?", "$to's")
            }
        }
        if (first) {
            val start = out.substringBefore(' ')
            val rest = out.drop(start.length)
            out = when {
                english && start in listOf("He", "She") -> who + rest
                // "smiles", "Smiles softly"
                start.first().isLowerCase() && start !in listOf("the", "a", "an", "as", "with", "and", "but", "then", "when", "while") -> "$who $out"
                english && Regex("[A-Z][a-z]+[^s\\W]s").matches(start) && start !in listOf("This", "His", "Its", "Always", "Perhaps", "Sometimes", "Hers", "Yes", "Thus", "Besides") && who !in out -> "$who ${start.lowercase()}$rest"
                else -> out
            }
        }
        out = out.trim().replaceFirstChar { it.uppercase() }
        return if (out.last().isLetterOrDigit()) "$out." else out
    }
}

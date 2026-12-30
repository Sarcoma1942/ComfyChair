package sh.hnet.comfychair.model

/** What a LoRA was made for: it does nothing, or harm, on any other model. */
enum class LoraFor {
    /** MiniMax H3, which makes the clips */
    H3,
    /** SDXL and its kin, which make the pictures */
    PICTURES,
    /** Some other model */
    OTHER,
    /** Nothing says so */
    UNCLEAR;

    companion object {
        fun of(name: String?): LoraFor? = entries.firstOrNull { it.name == name }
    }
}

/** What there is to know about LoRAs, by their names as the server lists them ("folder/file.safetensors"). */
object Loras {
    private val H3 = Regex("(?:^|[^a-z0-9])h3(?:[^a-z0-9]|$)|mini-?_? ?max|hailuo")
    private val OTHER = Regex(
        "(?:^|[^a-z])(?:wan|flux|ltx|ltxv|ltx2|qwen|hunyuan|hyvideo|zimage|chroma|sd3|sd35|krea|mochi|hidream|kontext|anima|sd15|lightx2v)(?:[^a-z]|$)|" +
            "z-image|z_image|(?:^|[^0-9a-z])(?:sd|sd_?v?)?1[._]5(?:[^0-9]|$)|stable-diffusion-(?:v1|3)|sd_v[12]"
    )
    private val PICTURES = Regex("sd_?-?xl|stable-diffusion-xl|(?:^|[^a-z])(?:xl|pony|pdxl|ponyxl|illustrious|ilxl|illu|noob|noobai|noobxl|il)(?:[^a-z]|$)|[a-z]xl(?:[^a-z]|$)")

    /** The file's name alone: what a LoRA is known by, whichever folder or server it's in. */
    fun key(name: String): String = name.replace('\\', '/').substringAfterLast('/')

    /** [name] as it's shown. */
    fun label(name: String): String = key(name).removeSuffix(".safetensors").replace('_', ' ').trim().ifEmpty { name }

    /** The folder [name] is in, "" at the top. A server on Windows writes them with backslashes. */
    fun folderOf(name: String): String = name.replace('\\', '/').substringBeforeLast('/', "").trim('/')

    /** Whether [name] is in the folder [path] or in one inside it. */
    fun isIn(name: String, path: String): Boolean = path.isEmpty() || (folderOf(name) + "/").startsWith("$path/")

    /** A folder of LoRAs, with the [names] of all that's in it and in the folders inside it. */
    class Folder(val path: String, val names: List<String>) {
        val name: String get() = path.substringAfterLast('/')
    }

    /** What one sees in a folder. */
    class Inside(val folders: List<Folder>, val files: List<String>)

    /** The folder [path] of the LoRAs [names], in the order of their names. */
    fun folder(names: List<String>, path: String): Inside {
        val (files, deeper) = names.filter { isIn(it, path) }.partition { folderOf(it) == path }
        val below = if (path.isEmpty()) "" else "$path/"
        return Inside(
            deeper.groupBy { below + folderOf(it).removePrefix(below).substringBefore('/') }.map { (at, those) -> Folder(at, those) }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }),
            files.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { label(it) })
        )
    }

    /**
     * The LoRAs for one model.
     *
     * @param model The model's name, or that of the folder they're in when nothing else says what they're for; "" when there's none
     */
    data class Shelf(val made: LoraFor, val model: String, val names: List<String>)

    private fun word(vararg names: String) = Regex("(?:^|[^a-z])(?:${names.joinToString("|")})(?:[^a-z]|$)")
    private const val H3_NAME = "MiniMax H3"
    private const val SDXL_NAME = "SDXL"
    private val PICTURE_MODELS = listOf("Pony" to word("pony", "pdxl", "ponyxl"), "Illustrious" to word("illustrious", "ilxl", "illu", "il", "noob", "noobai", "noobxl"))
    private val OTHER_MODELS = listOf(
        "Wan" to word("wan", "lightx2v"), "LTX" to word("ltx", "ltxv"), "Qwen" to word("qwen"), "Krea" to word("krea"), "Flux" to word("flux", "kontext"),
        "Hunyuan" to word("hunyuan", "hyvideo"), "Z-Image" to word("zimage", "z-image", "z_image"), "Chroma" to word("chroma"), "Mochi" to word("mochi"),
        "HiDream" to word("hidream"), "Anima" to word("anima"), "SD 3" to Regex("sd3|stable-diffusion-3"), "SD 1.5" to Regex("sd_?v?1|(?:^|[^0-9])1[._]5(?:[^0-9]|$)|stable-diffusion-v1")
    )

    /** The model [name] is for, as far as that's known, given what it's [made] for. */
    fun modelOf(name: String, made: LoraFor): String {
        // Its own name says more than its folder's
        fun among(models: List<Pair<String, Regex>>) = listOf(key(name), name).map { it.lowercase() }.firstNotNullOfOrNull { text -> models.firstOrNull { it.second.containsMatchIn(text) } }?.first
        val folder = folderOf(name).substringBefore('/')
        return when (made) {
            LoraFor.H3 -> H3_NAME
            LoraFor.PICTURES -> among(PICTURE_MODELS) ?: SDXL_NAME
            LoraFor.OTHER -> among(OTHER_MODELS) ?: folder
            LoraFor.UNCLEAR -> folder
        }
    }

    /** [names], in the order they're in, by the model they're for: those the app makes things with first, then the others by name, and last those nothing is known of. */
    fun byModel(names: List<String>, madeFor: (String) -> LoraFor): List<Shelf> =
        names.groupBy { name -> madeFor(name).let { it to modelOf(name, it) } }.map { (key, those) -> Shelf(key.first, key.second, those) }.sortedWith(
            compareBy<Shelf>({ it.model.isEmpty() }, { it.made }, { it.model != SDXL_NAME }).thenBy(String.CASE_INSENSITIVE_ORDER) { it.model }
        )

    /** What [text], a file's name or what it says about itself, says it's made for. */
    fun guess(text: String): LoraFor {
        val words = text.lowercase()
        return when {
            H3.containsMatchIn(words) -> LoraFor.H3
            // Before the pictures: "wan_xl" is a Wan one
            OTHER.containsMatchIn(words) -> LoraFor.OTHER
            PICTURES.containsMatchIn(words) -> LoraFor.PICTURES
            else -> LoraFor.UNCLEAR
        }
    }

    /** What a file says it's made for, by what's written at its start. */
    fun guess(metadata: Map<String, String>): LoraFor {
        for (field in listOf("modelspec.architecture", "ss_base_model_version", "base_model", "ss_sd_model_name", "ss_network_module")) {
            metadata[field]?.let(::guess)?.takeIf { it != LoraFor.UNCLEAR }?.let { return it }
        }
        return LoraFor.UNCLEAR
    }

    /** [chain], what's set for everything in Options, with the board's [own]: the board has the last word on one that's in both. */
    fun merge(chain: List<LoraSelection>, own: List<LoraSelection>): List<LoraSelection> {
        val mine = own.map { key(it.name) }.toSet()
        return chain.filterNot { key(it.name) in mine } + own
    }

    /** [lora] by the name [available], the server's LoRAs, have for it, also from another folder; null when it isn't there. */
    fun find(lora: LoraSelection, available: List<String>): LoraSelection? = when {
        // The server hasn't said what it has
        available.isEmpty() || lora.name in available -> lora
        else -> available.firstOrNull { key(it).equals(key(lora.name), ignoreCase = true) }?.let { lora.copy(name = it) }
    }

    /** [list] with [lora], in the place of the same one if it's there; as it was when there's no room for more. */
    fun put(list: List<LoraSelection>, lora: LoraSelection): List<LoraSelection> {
        val at = list.indexOfFirst { key(it.name) == key(lora.name) }
        return when {
            at >= 0 -> list.toMutableList().also { it[at] = lora }
            list.size >= LoraSelection.MAX_CHAIN_LENGTH -> list
            else -> list + lora
        }
    }

    fun remove(list: List<LoraSelection>, name: String): List<LoraSelection> = list.filterNot { key(it.name) == key(name) }

    fun has(list: List<LoraSelection>, name: String): Boolean = list.any { key(it.name) == key(name) }

    /** The LoRAs [names] in the order of their names, those made for [wanted] first; the ones for other models last. */
    fun sorted(names: List<String>, wanted: LoraFor, madeFor: (String) -> LoraFor): List<String> =
        names.sortedWith(compareBy<String> { name ->
            when (madeFor(name)) {
                wanted -> 0
                LoraFor.UNCLEAR -> 1
                else -> 2
            }
        }.thenBy(String.CASE_INSENSITIVE_ORDER) { label(it) })

    /** Whether a LoRA made for [made] may be of use where [wanted] is. */
    fun suits(made: LoraFor, wanted: LoraFor): Boolean = made == wanted || made == LoraFor.UNCLEAR

    /**
     * [prompt] with the words [wake] that LoRAs listen for, where the look of the whole is said; those it has already
     * aren't said twice.
     */
    fun withWords(prompt: String, wake: List<String>): String {
        if (prompt.isBlank()) return prompt
        return wake.map { it.trim().trimEnd('.', ',') }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.fold(prompt) { said, words ->
            if (said.contains(words, ignoreCase = true)) said
            else if (H3Layout.isLaidOut(said)) H3Layout.withStyle(said, "$words.")
            else PromptSections.add(said, "$words.", "Style".takeIf { PromptSections.isSectioned(said) })
        }
    }

    /** The user's own tags for a LoRA, as they're typed: one after the other, with commas between. */
    fun tags(text: String): List<String> = text.split(',', ';', '\n', '\uFF0C', '\u3001').map { it.trim().trimStart('#').trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

    /** All the tags in [texts], one text for each LoRA, those on most of them first. */
    fun tagsInUse(texts: Collection<String>): List<String> =
        texts.flatMap(::tags).groupBy { it.lowercase() }.values.sortedWith(compareBy<List<String>> { -it.size }.thenBy { it[0].lowercase() }).map { it[0] }

    /**
     * Finds [tag] in a prompt: as words of their own, whatever is between them, also when there's more than one of it.
     * Chinese and the like have nothing between their words.
     */
    fun finder(tag: String): Regex {
        val words = tag.split(' ', '-', '_').filter { it.isNotEmpty() }.ifEmpty { listOf(tag) }.joinToString("[\\s_-]+") { Regex.escape(it) }
        val together = tag.any { it in '\u3040'..'\u9FFF' }
        return Regex(if (together) words else "(?<![\\p{L}\\p{N}])$words(?:e?s)?(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
    }

    /** How strong one LoRA may be tried beside itself, and how strong it is at first: with one without it, two rows of three. */
    val STRENGTHS = listOf(0.2f, 0.4f, 0.6f, 0.8f, 1f, 1.2f, 1.4f, 1.6f)
    val FIRST_STRENGTHS = listOf(0.4f, 0.6f, 0.8f, 1f, 1.2f)

    /** The one LoRA all of [tried] are, at different strengths; null when they're different ones. */
    fun single(tried: List<LoraSelection>): String? = tried.map { it.name }.distinct().singleOrNull()

    /** One way to make the same thing: with the LoRAs [chain], of which [lora] is the one that's tested. */
    class Try(val name: String, val chain: List<LoraSelection>, val lora: LoraSelection? = null)

    /** What stays on while [tried] are compared: those of [chain] that aren't among them. */
    fun always(chain: List<LoraSelection>, tried: List<LoraSelection>): List<LoraSelection> = tried.fold(chain) { all, lora -> remove(all, lora.name) }

    /**
     * [chain] without any of [tried], which goes by [plain], and with each of them besides. One LoRA at several strengths
     * goes by those, as [strength] writes them; several at several strengths go by both.
     */
    fun tries(chain: List<LoraSelection>, tried: List<LoraSelection>, plain: String, strength: (Float) -> String): List<Try> {
        val byStrength = tried.size > 1 && single(tried) != null
        val byBoth = isGrouped(tried)
        val rest = always(chain, tried)
        // Files of the same name in two folders go by those too
        val twice = tried.map { it.name }.distinct().groupBy(::label).filterValues { it.size > 1 }.keys
        fun called(lora: LoraSelection) = label(lora.name).let { if (it in twice) "${folderOf(lora.name)}/$it".trimStart('/') else it }
        return listOf(Try(plain, rest)) + tried.map { Try(if (byStrength) strength(it.strength) else if (byBoth) "${called(it)} ${strength(it.strength)}" else called(it), rest + it, it) }
    }

    /** Each LoRA of [names] at each of the [strengths], one LoRA after the other. */
    fun atEach(names: List<String>, strengths: List<Float>): List<LoraSelection> = names.flatMap { name -> strengths.map { LoraSelection(name, it) } }

    /** Whether [loras] are several, with one or more of them at several strengths: they're shown LoRA by LoRA. */
    fun isGrouped(loras: List<LoraSelection?>): Boolean = loras.filterNotNull().groupBy { it.name }.let { by -> by.size > 1 && by.any { it.value.size > 1 } }

    /**
     * What's written above each of those shown in the order of their [sources], where another LoRA begins; null where
     * none does. [names] and [loras] are those of the test. Empty when they aren't shown LoRA by LoRA.
     */
    fun headings(names: List<String>, loras: List<LoraSelection?>, sources: List<Int>): List<String?> {
        if (!isGrouped(loras)) return emptyList()
        return sources.mapIndexed { i, source ->
            val name = names.getOrNull(source).orEmpty()
            val lora = loras.getOrNull(source)
            // The very first says so itself
            if (if (i == 0) lora == null else loras.getOrNull(sources[i - 1])?.name == lora?.name) null else if (lora == null) name else name.substringBeforeLast(' ')
        }
    }

    /** What [name], one of a test's, is called under such a heading: how strong it is. */
    fun underHeading(name: String, lora: LoraSelection?): String = if (lora == null) name else name.substringAfterLast(' ')

    /** Boards to compare LoRAs by: [board] with each of the [tries]. */
    fun compare(board: Board, tried: List<LoraSelection>, plain: String, strength: (Float) -> String): List<Surprise.Mix> =
        tries(board.loras, tried, plain, strength).map { Surprise.Mix(board.copy(loras = it.chain), listOf(it.name), it.lora) }
}

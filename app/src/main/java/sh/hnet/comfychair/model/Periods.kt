package sh.hnet.comfychair.model

/** The time a video is set in: a year is enough, and there are ready-made ones. */
object Periods {
    const val SECTION = "Period"

    /** How it's always said to H3, so it can be told apart again */
    private const val SAID = "The time period is "
    private val opening = Regex("^(?:the (?:time(?: period)?|period|year|era) is|it is|it's|(?:the (?:video|film|scene|story) is )?set in)\\s+", RegexOption.IGNORE_CASE)

    /** What belongs to the time, when nobody has clothes chosen for them, and when somebody does: theirs win. */
    private const val ALL_OF_IT = "Everyone's clothes, the buildings, vehicles, technology and everyday objects all belong to this time, with nothing from a later one in view."
    private const val APART_FROM_CLOTHES = "The clothes described for people stay as described; all other clothes, the buildings, vehicles, technology and everyday objects belong to this time, " +
        "with nothing from a later one in view."
    private val told = Regex("$SAID(.*?) (?:${Regex.escape(ALL_OF_IT)}|${Regex.escape(APART_FROM_CLOTHES)})\\s*")

    /** [words] ("1923", "the roaring twenties. Women wear …") as a sentence that says it's the time. */
    fun said(words: String): String {
        val rest = opening.replace(words.trim(), "").let { if (it.startsWith("The ")) it.replaceFirst("The ", "the ") else it }.trim()
            .replace(Regex("^(?=\\d{3,4}s\\b)"), "the ")
        return if (rest.isEmpty()) "" else SAID + rest + if (rest.last() in ".!?") "" else "."
    }

    /** The same with what belongs to it, for H3. */
    internal fun forModel(words: String, dressed: Boolean): String = said(words).let { if (it.isEmpty()) "" else it + " " + if (dressed) APART_FROM_CLOTHES else ALL_OF_IT }

    /** The time alone, in short. */
    internal fun short(words: String): String = said(words).let { text -> Regex("[.!?](?=\\s|$)").find(text)?.let { text.substring(0, it.range.first) + "." } ?: text }

    /** "Victorian London in the 1880s": the time in [words] as part of another sentence. */
    private fun name(words: String): String =
        short(words).removePrefix(SAID).trimEnd('.', '!', '?').let { if (it.length > NAME_LENGTH) it.substringBefore(',') else it }

    /*
     * Said once at the start, a time only holds for the first moments: as soon as somebody moves, H3 goes back to what
     * it knows best, today. So it's part of what holds for the whole video, of how people look, and of what they do.
     */
    private const val NAME_LENGTH = 50
    private const val ALWAYS = "The whole video is set in %s, from its first frame to its last."
    private const val PLACE = "The whole place looks as it did in %s: the walls, furniture, lamps and objects are all from then."
    private const val DRESSED = "Everyone in the shot has the clothes and hairstyle of %s."
    private const val STAYS = "The clothes, surroundings and objects of %s stay in view until the end."
    internal const val ONE_TAKE = "The camera stays with them in one continuous take."
    /** As build 219 said them, for videos made with it */
    private val before = listOf(
        "All of this happens in %s, with the same clothes, surroundings and objects of that time in view until the end.", "It is one continuous take in the same place, without a cut.",
        "The whole place looks as it did in %s: the walls, furniture, lamps and objects are all from then, and whatever didn't exist yet appears as what people had instead."
    )
    private val repeated = Regex(
        "\\s*(?:" + ((listOf(ALWAYS, PLACE, DRESSED, STAYS) + before).map { it.split("%s").joinToString("[^\\n]{1,200}?") { t -> Regex.escape(t) } } + Regex.escape(ONE_TAKE)).joinToString("|") + ")"
    )

    /** For the opening, which holds for every shot. */
    internal fun always(words: String): String = ALWAYS.format(name(words))

    private val setting = Regex("^The setting is (?!<Subject)")
    private val timedSetting = Regex("The setting, in [^\\n]{1,200}?, is ")
    private val ofToday = Regex("\\b(?:modern|contemporary|present)(?:[- ]day)?\\b", RegexOption.IGNORE_CASE)

    /** Where it happens ([scene]), told as it was at the time: a place is mostly described as it is today. */
    internal fun placed(scene: String, words: String): String {
        if (scene.isBlank()) return scene
        val then = setting.replace(ofToday.replace(scene.trim(), "period")) { "The setting, in ${name(words)}, is " }
        return (if (then.last() in ".!?") then else "$then.") + " " + PLACE.format(name(words))
    }

    /** For the people nobody chose clothes for. */
    internal fun dressed(words: String): String = DRESSED.format(name(words))

    /** What happens ([action], in one or more shots), each shot kept in its time; [oneTake] when nothing asks for a cut. */
    internal fun staying(action: String, words: String, oneTake: Boolean): String {
        val shots = action.split(Regex("\\s+(?=\\[Shot \\d+\\] At )")).filter { it.isNotBlank() }
        val stays = STAYS.format(name(words)) + if (oneTake && shots.size == 1) " $ONE_TAKE" else ""
        return shots.joinToString(" ") { shot -> shot.trim().let { if (it.last() in ".!?>") it else "$it." } + " " + stays }
    }

    /** [text] without what the four above add. */
    internal fun once(text: String): String = timedSetting.replace(repeated.replace(text, ""), "The setting is ").trim()

    /** What [forModel] made in [text], and [text] without it. */
    internal fun read(text: String): Pair<String, String> = told.find(text)?.let { said(it.groupValues[1]) to text.removeRange(it.range).trim() } ?: ("" to text)

    /** The one [board] has. */
    fun of(board: Board): Card? = board.cards.firstOrNull { it.section == SECTION }

    private val nowadays = Regex("\\b(?:present|modern|today|nowadays|contemporary|current|now|timeless|unspecified)\\b", RegexOption.IGNORE_CASE)

    /** The time a story was found to play in, called [name] and told in [words]; null when that's just any day. */
    fun found(id: String, name: String, words: String): Card? {
        val short = name.trim().trimEnd('.')
        if (short.isEmpty() || nowadays.containsMatchIn(short)) return null
        val told = words.trim().takeUnless { it.trimEnd('.').equals(short, ignoreCase = true) }.orEmpty()
        return Card(id, SECTION, Card.nameFor(short), if (told.startsWith(SAID)) told else (said(short) + " " + told.replaceFirstChar { it.uppercase() }).trim())
    }

    /** [board] with [period] instead of the one it has; without any for null. */
    fun set(board: Board, period: Card?): Board = if (period == null) board.copy(cards = board.cards.filterNot { it.section == SECTION }) else board.put(period)

    /** Name and words of those the library has ready: what people wear, where they live, how they get about. */
    val READY_MADE: List<Pair<String, String>> = listOf(
        "Stone Age" to "The time period is the Stone Age. People wear animal hides and furs, live in caves and simple shelters, and use tools of flint, bone and wood around open fires.",
        "Ancient Egypt" to "The time period is ancient Egypt. People wear pleated white linen, broad beaded collars and dark eye paint, among painted stone temples, mud-brick houses and wooden boats.",
        "Ancient Rome" to "The time period is ancient Rome. People wear tunics, togas and leather sandals, among marble columns, terracotta roofs, market stalls and horse-drawn carts.",
        "Viking Age" to "The time period is the Viking Age. People wear wool tunics, fur cloaks and leather belts, with braided hair, among timber longhouses, wooden shields and longships.",
        "Medieval" to "The time period is medieval Europe. People wear rough wool tunics, linen caps, hooded cloaks and long laced gowns, among stone castles, timber-framed houses, torches and horse-drawn carts.",
        "Tudor" to "The time period is Tudor England in the 1530s. People wear doublets, hose, square-necked gowns and velvet caps, among half-timbered houses, oak panelling, candles and open fireplaces.",
        "Age of pirates" to "The time period is the early 1700s, the age of pirates. People wear loose linen shirts, waistcoats, long coats and tricorn hats, among wooden sailing ships, harbour taverns, lanterns and barrels.",
        "Regency" to "The time period is the 1810s, Regency England. Women wear high-waisted muslin gowns and bonnets, men tailcoats, breeches and cravats, among elegant pale stone houses, candlelight and carriages.",
        "Wild West" to "The time period is the American Wild West of the 1880s. People wear wide-brimmed hats, waistcoats, neckerchiefs, boots and long cotton dresses, among dusty streets, wooden saloons, horses and wagons.",
        "Victorian London" to "The time period is Victorian London in the 1880s. Men wear frock coats and top hats, women bustled dresses and bonnets, among gas lamps, cobbled streets, sooty brick houses and horse-drawn cabs.",
        "Edwardian" to "The time period is Edwardian England in the 1900s. Women wear high-necked lace blouses, long sweeping skirts and wide feathered hats, men stiff collars, waistcoats and straw boaters, among tiled hallways, tea gardens, steam trains and the first open-topped motor cars.",
        "1920s" to "The time period is the 1920s. Women wear drop-waisted dresses, cloche hats and bobbed hair, men three-piece suits and flat caps or fedoras, among Art Deco rooms, gramophones and early motor cars.",
        "1940s" to "The time period is the 1940s, in wartime. Women wear square-shouldered dresses, victory rolls and headscarves, men wide-legged suits or uniforms, among valve radios, taped windows and rounded black cars.",
        "1950s" to "The time period is the 1950s. Women wear full skirts and neat waved hair, men high-waisted trousers and slicked-back hair, among chrome diners, pastel kitchens, jukeboxes and big cars with tail fins.",
        "1960s" to "The time period is the 1960s. Women wear mini dresses, bold prints and beehive hair, men slim suits and mop-top hair, among moulded plastic furniture, small black and white televisions and scooters.",
        "1970s" to "The time period is the 1970s. People wear flared trousers, wide collars, suede and platform shoes, with long feathered hair, among brown and orange patterned wallpaper, wood panelling and boxy cars.",
        "1980s" to "The time period is the 1980s. People wear padded shoulders, bright windbreakers, stonewashed jeans and big permed hair, among boxy televisions, cassette players, arcade machines and angular cars.",
        "1990s" to "The time period is the 1990s. People wear baggy jeans, plaid flannel shirts, bomber jackets and chunky trainers, among box-shaped computers, video tapes, corded phones and pagers.",
        "2000s" to "The time period is the early 2000s. People wear low-rise jeans, velour tracksuits, layered tops and frosted hair, among flip phones, silver gadgets, DVDs and bulky flat screens.",
        "Near future" to "The time period is the 2070s. People wear sleek seamless clothes in smart fabrics, among glass towers covered in greenery, silent self-driving vehicles, drones and see-through screens.",
        "Far future" to "The time period is the distant future, in the year 3000. People wear fitted metallic suits, among vast gleaming cities, flying vehicles, glowing holograms, robots and spaceships."
    )
}

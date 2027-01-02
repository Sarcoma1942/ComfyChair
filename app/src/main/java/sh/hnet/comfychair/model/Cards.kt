package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject

/** The rows of the card board; each takes the prompt sections whose words belong to it. */
enum class CardRow(val sections: List<String>) {
    /** The people themselves: faces, no words */
    WHO(emptyList()),
    /** What they have on, and their hair: said in the prompt's section on people */
    WEAR(listOf("People")),
    WHERE(listOf("Scene", Periods.SECTION)),
    WHAT(listOf("Actions")),
    HOW(listOf("Camera", "Lighting", "Style")),
    SOUNDS(listOf("Sound", "Music", "Dialogue"));

    /** The section a card written for this row goes to unless another is chosen. */
    val mainSection: String get() = sections.firstOrNull() ?: "People"

    companion object {
        /** The row of words said in [section]; a person's own card is in [WHO] ([Card.row]). */
        fun of(section: String): CardRow = entries.firstOrNull { section in it.sections } ?: WHAT
    }
}

/** Whether a person is a man or a woman, for the prompt's words and the person's colour and symbol. */
enum class Sex(val noun: String, val his: String) {
    MALE("man", "his"),
    FEMALE("woman", "her"),
    UNSET("person", "their");

    companion object {
        fun of(name: String?): Sex = entries.firstOrNull { it.name == name } ?: UNSET
    }
}

/** What a card does beyond its words. */
enum class CardKind {
    /** Its words go in the prompt */
    WORDS,
    /** A person: of the People library ([Card.personId]), or one seen in the video */
    PERSON
}

/** What Edit does with the video it's given. */
enum class EditStyle {
    /** Kept as it is, apart from the cards */
    CHANGE,
    /** A choppy GIF or clip, pieces of one scene, made into one smooth moment */
    SMOOTH,
    /** Carried on from its last moment */
    CARRY_ON
}

/**
 * A card: one thing to put in a prompt. In the library [id] names the card; on a board it names this copy of it. The
 * words may hold {S}, the people who do it, and {his} (his, her or their), filled in when the prompt is written.
 */
data class Card(
    val id: String,
    /** The prompt section the words go to (PromptSections.ALL) */
    val section: String,
    val name: String,
    /** The words; for a person, what they look like */
    val text: String = "",
    /** The words for several people doing it together; empty: each is said to do it */
    val plural: String = "",
    /** Something two people do together: the first two do it unless others are chosen */
    val pair: Boolean = false,
    val kind: CardKind = CardKind.WORDS,
    val personId: String? = null,
    val sex: Sex = Sex.UNSET,
    /** The people who do it, by their cards' ids; empty: the first person on the board */
    val by: List<String> = emptyList(),
    /** From the notes on a watched video */
    val seen: Boolean = false,
    /** A person's photos chosen for this use, by file name; empty: their first ones */
    val photos: List<String> = emptyList(),
    /** The small picture the words were taken from, by its file name beside the library's cards */
    val picture: String? = null,
    /** An action that happens at the same moment as the one before it, instead of after it */
    val alongside: Boolean = false,
    /** [alongside] is the app's to choose ([Moments]), until the user does */
    val auto: Boolean = false,
    /** Several people do it one after another, instead of all at once */
    val inTurn: Boolean = false,
    /** For a person who plays somebody of a story: what they're called there, as the other cards may name them */
    val roles: List<String> = emptyList(),
    /** What a person has on from their wardrobe ([Wardrobe.outfits]), by its id; null: as in their photos */
    val outfit: String? = null,
    /** The same for their hair ([Wardrobe.hair]) */
    val hair: String? = null,
    /** It's done (or said) to somebody else: "someone" in the words, if they're spoken of there */
    val aimed: Boolean = false,
    /** Those it's done to, by their cards' ids; empty with [aimed]: the first other person on the board */
    val to: List<String> = emptyList(),
    /** Whether a person comes into a scene that carries on, instead of being there already; null: told by the scene before */
    val enters: Boolean? = null
) {
    val row: CardRow get() = if (isPerson) CardRow.WHO else CardRow.of(section)
    val isPerson: Boolean get() = kind == CardKind.PERSON

    /** Words someone says: written as H3 reads speech. A line already written that way goes as it is. */
    val isSpeech: Boolean get() = kind == CardKind.WORDS && section == "Dialogue" && "<d>" !in text

    /** A card people do (or wear, or say), so a face can be dropped on it. */
    val hasDoers: Boolean get() = kind == CardKind.WORDS && (SUBJECT in text || isSpeech)

    /** Whether there can be somebody it's done to; what two do together already names them both. */
    val canAim: Boolean get() = hasDoers && !pair && (section == "Actions" || isSpeech)

    /** Something that changes how somebody's hair looks. */
    val isHair: Boolean get() = section == "People" && hasDoers && Regex("\\bhair", RegexOption.IGNORE_CASE).containsMatchIn(
        // Long words on clothes may speak of hair in passing
        if (text.startsWith("$SUBJECT wears")) text.substringBefore(". ") else text
    )

    /** The words as shown for editing: without the marks. */
    val plainText: String get() = text.removePrefix("$SUBJECT ").replace("$SUBJECT's ", "their ").replace(SUBJECT, "they").replace(HIS, "their")

    /** This card with [words] typed for it; unchanged words keep their marks. */
    fun withPlainText(words: String): Card {
        val clean = words.trim()
        if (clean == plainText) return this
        return if (hasDoers && !isSpeech) copy(text = "$SUBJECT $clean", plural = "") else copy(text = clean, plural = "")
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("section", section)
        put("name", name)
        if (text.isNotEmpty()) put("text", text)
        if (plural.isNotEmpty()) put("plural", plural)
        if (pair) put("pair", true)
        if (kind != CardKind.WORDS) put("kind", kind.name)
        personId?.let { put("personId", it) }
        if (sex != Sex.UNSET) put("sex", sex.name)
        if (by.isNotEmpty()) put("by", JSONArray(by))
        if (seen) put("seen", true)
        if (photos.isNotEmpty()) put("photos", JSONArray(photos))
        picture?.let { put("picture", it) }
        if (alongside) put("alongside", true)
        if (auto) put("auto", true)
        if (inTurn) put("inTurn", true)
        if (roles.isNotEmpty()) put("roles", JSONArray(roles))
        outfit?.let { put("outfit", it) }
        hair?.let { put("hair", it) }
        if (aimed) put("aimed", true)
        if (to.isNotEmpty()) put("to", JSONArray(to))
        enters?.let { put("enters", it) }
    }

    companion object {
        const val SUBJECT = "{S}"
        const val HIS = "{his}"

        fun fromJson(o: JSONObject): Card? {
            val id = o.optString("id").ifEmpty { return null }
            val section = o.optString("section").takeIf { it in PromptSections.ALL } ?: return null
            return Card(
                id = id,
                section = section,
                name = o.optString("name"),
                text = o.optString("text"),
                plural = o.optString("plural"),
                pair = o.optBoolean("pair"),
                kind = CardKind.entries.firstOrNull { it.name == o.optString("kind") } ?: CardKind.WORDS,
                personId = o.optString("personId").ifEmpty { null },
                sex = Sex.of(o.optString("sex")),
                by = o.optJSONArray("by")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(),
                seen = o.optBoolean("seen"),
                photos = o.optJSONArray("photos")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(),
                picture = o.optString("picture").ifEmpty { null },
                alongside = o.optBoolean("alongside"),
                auto = o.optBoolean("auto"),
                inTurn = o.optBoolean("inTurn"),
                roles = o.optJSONArray("roles")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(),
                outfit = o.optString("outfit").ifEmpty { null },
                hair = o.optString("hair").ifEmpty { null },
                aimed = o.optBoolean("aimed"),
                to = o.optJSONArray("to")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(),
                enters = if (o.has("enters")) o.optBoolean("enters") else null
            )
        }

        fun listFromJson(array: JSONArray?): List<Card> =
            if (array == null) emptyList() else (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(::fromJson) }

        fun listToJson(cards: List<Card>): JSONArray = JSONArray().apply { cards.forEach { put(it.toJson()) } }

        /** A name for a card from its words, when none was given. */
        fun nameFor(words: String): String {
            val clean = words.trim().replace(Regex("\\s+"), " ").trimEnd('.')
            return if (clean.length <= NAME_MAX) clean else clean.take(NAME_MAX - 1).trimEnd() + "…"
        }

        private const val NAME_MAX = 26

        /**
         * A saved prompt of the prompt library as a card: a sentence that starts with She or He becomes something
         * whoever is on the board does.
         */
        fun fromSavedPrompt(id: String, section: String, name: String, prompt: String): Card {
            val words = prompt.trim()
            val pronoun = Regex("^(She|He) (?=[a-z])")
            val doable = section == "Actions" || section == "People"
            val text = if (doable && pronoun.containsMatchIn(words)) words.replaceFirst(pronoun, "$SUBJECT ") else words
            return Card(id, section, name, text)
        }

        private const val OLD_ANIME = "Anime style with clean lines and vibrant colours, not realistic."
        private const val ANIME = "The video is 2D-animated anime, with clean fine lines, cel shading, large expressive eyes, vibrant colours and detailed painted backgrounds."

        private fun words(section: String, name: String, text: String, plural: String = "", pair: Boolean = false, aimed: Boolean = false) =
            Card("ready_" + name.lowercase().replace(Regex("[^a-z0-9]+"), "_"), section, name, text, plural, pair, aimed = aimed)

        /** Things one person does to another. */
        private val TO_SOMEONE: List<Card> = listOf(
            words("Actions", "Pat on the back", "{S} gives someone a friendly pat on the back.", "{S} give someone a friendly pat on the back.", aimed = true),
            words("Actions", "Kiss on the cheek", "{S} leans in and kisses someone softly on the cheek.", "{S} lean in and kiss someone softly on the cheek.", aimed = true),
            words("Actions", "Whispers in an ear", "{S} leans close to someone and whispers in their ear.", "{S} lean close to someone and whisper in their ear.", aimed = true),
            words("Actions", "Arm around shoulders", "{S} puts an arm around someone's shoulders and pulls them close.", "{S} put their arms around someone's shoulders and pull them close.", aimed = true),
            words("Actions", "Takes their hand", "{S} reaches out and gently takes someone by the hand.", "{S} reach out and gently take someone by the hands.", aimed = true),
            words("Actions", "Gives a present", "{S} holds out a small wrapped present and hands it to someone.", "{S} hold out a small wrapped present and hand it to someone.", aimed = true),
            words("Actions", "Points at someone", "{S} raises an arm and points straight at someone.", "{S} raise an arm and point straight at someone.", aimed = true)
        )

        private val PERIODS: List<Card> = Periods.READY_MADE.map { (name, text) -> words(Periods.SECTION, name, text) }

        /** The cards the library starts with. Written in English, the language H3 follows best. */
        val READY_MADE: List<Card> = listOf(
            words("People", "Smart suit", "{S} wears a tailored charcoal suit with an open-collared white shirt.", "{S} wear tailored charcoal suits with open-collared white shirts."),
            words("People", "Rain jacket", "{S} wears a dark green rain jacket with the hood down.", "{S} wear dark green rain jackets with the hoods down."),
            words("People", "Casual", "{S} wears a loose cream knit jumper, faded blue jeans and white trainers.", "{S} wear loose knit jumpers, faded blue jeans and white trainers."),
            words("Scene", "Cosy kitchen", "The setting is a cosy kitchen in the morning, with wooden worktops, plants on the windowsill and steam rising from a kettle."),
            words("Scene", "City at night", "The setting is a busy city street at night, the wet pavement reflecting neon shop signs, people passing in the background."),
            words("Scene", "Beach at sunset", "The setting is an empty sandy beach at sunset, gentle waves rolling in under an orange and pink sky."),
            words("Scene", "Forest path", "The setting is a quiet forest path in autumn, golden leaves on the ground and light mist between the trees."),
            words("Scene", "Coffee shop", "The setting is a small coffee shop with brick walls, warm pendant lights and a few customers chatting at tables."),
            words("Scene", "Living room", "The setting is a modern living room with a large grey sofa, a soft rug and big windows looking out over a garden."),
            words("Actions", "Walks closer", "{S} walks slowly towards the camera, then stops and looks straight into the lens.", "{S} walk slowly towards the camera, then stop and look straight into the lens."),
            words("Actions", "Turns and smiles", "{S} turns {his} head towards the camera and breaks into a warm smile.", "{S} turn their heads towards the camera and break into warm smiles."),
            words("Actions", "Big hug", "{S} opens {his} arms wide for a hug.", "{S} step towards each other and share a long, warm hug.", pair = true),
            words("Actions", "Laughs", "{S} laughs naturally, tilting {his} head back slightly, then settles into a smile.", "{S} laugh naturally together, then settle into smiles."),
            words("Actions", "Sits down", "{S} sits down, leans back and relaxes.", "{S} sit down, lean back and relax."),
            words("Actions", "Sips a drink", "{S} lifts a mug, takes a slow sip, then lowers it.", "{S} lift their mugs, take a slow sip, then lower them."),
            words("Actions", "Waves hello", "{S} raises a hand and gives a friendly wave.", "{S} raise a hand and give a friendly wave."),
            words("Actions", "Dances", "{S} dances freely to the music and spins once with {his} arms out.", "{S} dance together to the music and spin round once."),
            words("Camera", "Slow push in", "The camera pushes in with small amplitude at slow speed."),
            words("Camera", "Orbit", "The camera orbits with medium amplitude at slow speed."),
            words("Camera", "Side view", "Side profile shot at eye level, the camera staying level with the movement."),
            words("Camera", "Still close-up", "Close-up on the face, the camera stays completely still."),
            words("Camera", "Handheld", "Handheld camera with a slight natural shake, following the action."),
            words("Camera", "Pull back", "The camera pulls back with large amplitude at slow speed, revealing the whole scene."),
            words("Lighting", "Golden hour", "Warm golden hour sunlight with soft, long shadows."),
            words("Lighting", "Window light", "Soft natural light falls from a nearby window."),
            words("Lighting", "Neon glow", "Pink and blue neon light glows on everything."),
            words("Style", "Cinematic", "Cinematic look with a shallow depth of field and fine film grain."),
            words("Style", "Phone video", "Realistic, like a casual handheld phone video."),
            words("Style", "Slow motion", "Shown in smooth slow motion."),
            words("Style", "Anime", ANIME),
            words("Sound", "Rain", "Steady rain pattering on the ground and the windows."),
            words("Sound", "City noise", "Distant traffic, footsteps on wet pavement and muffled chatter."),
            words("Sound", "Ocean waves", "Waves washing onto the shore and seagulls calling in the distance."),
            words("Sound", "Café sounds", "Clinking cups, an espresso machine hissing and quiet chatter."),
            words("Music", "Soft piano", "Soft, gentle piano melody."),
            words("Music", "Upbeat pop", "Upbeat modern pop with a light beat."),
            words("Dialogue", "Says hello", "Hey, it's so good to see you.")
        ) + TO_SOMEONE + Looks.READY_MADE.map { (name, text) -> words("Style", name, text) } + PERIODS

        /** How many times ready-made cards were added; a library remembers which of them it has been given. */
        const val READY = 4

        /** [cards] of a library given the first [given] lots of ready-made cards, with the later ones; what the user made of it stays. */
        fun withLater(cards: List<Card>, given: Int): List<Card> {
            val had = cards.mapTo(HashSet()) { it.section to it.name.trim().lowercase() }
            val ids = cards.mapTo(HashSet()) { it.id }
            val later = (if (given < 1) Looks.READY_MADE.map { (name, text) -> words("Style", name, text) } else emptyList()) + (if (given < 2) TO_SOMEONE else emptyList()) + PERIODS.filter { given < 3 || (given < 4 && it.name == "Edwardian") }
            return cards.map { if (given < 1 && it.text == OLD_ANIME) it.copy(text = ANIME) else it } +
                later.filter { (it.section to it.name.lowercase()) !in had && it.id !in ids }
        }
    }
}

/** How a picture added to a board is used. */
enum class PictureRole { PLACE, STYLE, THING, START }

/**
 * The cards put together for one prompt, in their order, how the pictures beside them are used (by reference id), and
 * what Edit does with its video.
 */
data class Board(
    val cards: List<Card> = emptyList(),
    val pictureRoles: Map<String, PictureRole> = emptyMap(),
    val editStyle: EditStyle = EditStyle.CHANGE,
    /** The prompt as the user has edited it, if they have */
    val own: OwnPrompt? = null,
    /** The LoRAs it's made with, besides those set in Options */
    val loras: List<LoraSelection> = emptyList()
) {

    val people: List<Card> get() = cards.filter { it.isPerson }

    fun row(row: CardRow): List<Card> = cards.filter { it.row == row }

    fun roleOf(referenceId: String): PictureRole = pictureRoles[referenceId] ?: PictureRole.PLACE

    /** The people who do [card]: those chosen for it that are still here, else the first (the first two for a pair). */
    fun doersOf(card: Card): List<Card> {
        if (!card.hasDoers) return emptyList()
        val chosen = people.filter { it.id in card.by }
        // The words may name them ("Bob waves"); whoever it's done to doesn't do it themselves, unless there's nobody else
        return chosen.ifEmpty { listOfNotNull(Aim.doer(this, card)) }.ifEmpty { people.filter { it.id !in card.to }.ifEmpty { people }.take(if (card.pair) 2 else 1) }
    }

    /** Those [card] is done to: the ones chosen that are still here, else the first who doesn't do it. */
    fun targetsOf(card: Card): List<Card> {
        if (!card.aimed || !card.canAim) return emptyList()
        val others = people - doersOf(card).toSet()
        return others.filter { it.id in card.to }.ifEmpty { Aim.spokenOf(this, card).filter { it in others }.take(1) }.ifEmpty { others.take(1) }
    }

    /** [card] put on the board, or moved there: before the card [before], or last. */
    fun put(card: Card, before: String? = null): Board {
        if (before == card.id) return this
        // It's only one time at once
        val rest = cards.filterNot { it.id == card.id || (card.section == Periods.SECTION && it.section == Periods.SECTION) }
        val at = before?.let { id -> rest.indexOfFirst { it.id == id } }?.takeIf { it >= 0 } ?: rest.size
        return copy(cards = rest.take(at) + card + rest.drop(at))
    }

    fun remove(id: String): Board = copy(cards = cards.filterNot { it.id == id })

    fun replace(card: Card): Board = copy(cards = cards.map { if (it.id == card.id) card else it })

    /** What [person] does, wears and says. */
    fun of(person: Card): List<Card> = cards.filter { card -> card.hasDoers && doersOf(card).any { it.id == person.id } }

    /** The card [cardId] taken off the person [personId]: the others still do it, and without any others it goes. */
    fun takeOff(cardId: String, personId: String): Board {
        val card = cards.firstOrNull { it.id == cardId } ?: return this
        val rest = doersOf(card).map { it.id } - personId
        return if (rest.isEmpty()) remove(cardId) else replace(card.copy(by = rest))
    }

    /**
     * [person] (put on the board if need be) does the card [cardId]: together with whoever does or says it already;
     * something worn changes hands.
     */
    fun give(person: Card, cardId: String): Board {
        val target = cards.firstOrNull { it.id == cardId && it.hasDoers } ?: return this
        val here = person.personId?.let { id -> people.firstOrNull { it.personId == id } } ?: people.firstOrNull { it.id == person.id }
        val board = if (here == null) put(person) else this
        val id = (here ?: person).id
        // With somebody doing it, the next is who it's done to
        if (target.aimed && target.canAim && target.by.any { by -> people.any { it.id == by } }) {
            return if (id in target.by) board else board.replace(target.copy(to = listOf(id)))
        }
        val by = when {
            target.pair -> (target.by - id + id).takeLast(2)
            target.section == "People" -> listOf(id)
            else -> doersOf(target).map { it.id } - id + id
        }
        return board.replace(target.copy(by = by))
    }

    /** [person] in the place of the person card [cardId], doing what that one did. */
    fun swapPerson(cardId: String, person: Card): Board {
        val target = cards.firstOrNull { it.id == cardId && it.isPerson } ?: return this
        if (person.id == cardId || (person.personId != null && person.personId == target.personId)) return this
        // Already here in another place: that one goes, and what they did is theirs still
        val other = people.firstOrNull { it.id != cardId && (it.id == person.id || (person.personId != null && it.personId == person.personId)) }
        val board = if (other == null) this else copy(
            cards = cards.filterNot { it.id == other.id }.map { c ->
                if (other.id !in c.by && other.id !in c.to) c
                else c.copy(by = c.by.map { if (it == other.id) cardId else it }.distinct(), to = c.to.map { if (it == other.id) cardId else it }.distinct())
            }
        )
        return board.copy(cards = board.cards.map { if (it.id == cardId) person.copy(id = cardId, roles = target.roles) else it })
    }

    /**
     * [dropped] on the board: a face on something people do gives it to them, as does something people do, wear or
     * say dropped on a face (the same thing someone else does already is then done together); a face from the library on another face takes their place,
     * anything else goes to its own row, before the card it was dropped on ([onto]) if that's of the same row.
     */
    fun drop(dropped: Card, onto: String? = null): Board {
        val target = onto?.let { id -> cards.firstOrNull { it.id == id } }
        val here = cards.any { it.id == dropped.id }
        // What was seen in a video keeps the order it happened in
        val card = if (!here && dropped.section == "Actions" && !dropped.seen) dropped.copy(auto = true) else dropped
        return when {
            card.isPerson && target != null && target.hasDoers -> give(card, target.id)
            card.hasDoers && target != null && target.isPerson -> {
                val same = if (here || card.section == "People") null
                else cards.firstOrNull { it.hasDoers && it.section == card.section && it.text == card.text && !it.inTurn && !it.aimed && target !in doersOf(it) }
                when {
                    here -> give(target, card.id)
                    same != null -> give(target, same.id)
                    // New on the board: only theirs, besides who it came with
                    else -> put(card.copy(by = if (card.pair) (card.by - target.id + target.id).takeLast(2) else listOf(target.id)))
                }
            }
            card.isPerson && !here && target != null && target.isPerson -> swapPerson(target.id, card)
            // Someone is on the board once
            card.isPerson && !here && card.personId != null && people.any { it.personId == card.personId } -> this
            else -> put(card, before = target?.takeIf { it.row == card.row }?.id)
        }
    }

    /**
     * The sections a scene still says nothing in, of those that help H3 picture it, the most telling first.
     *
     * @param roles What the pictures beside the cards are for
     * @param clip A clip beside them shows the place and what happens
     */
    fun missing(roles: List<PictureRole>, clip: Boolean, sound: Boolean): List<String> {
        val given = buildSet {
            cards.forEach { if (it.kind == CardKind.WORDS) add(if (it.row == CardRow.SOUNDS) "Sound" else it.section) }
            if (clip) addAll(listOf("Scene", "Actions"))
            if (sound) add("Sound")
            roles.forEach { role ->
                when (role) {
                    PictureRole.PLACE, PictureRole.START -> add("Scene")
                    PictureRole.STYLE -> addAll(listOf("Lighting", "Style"))
                    PictureRole.THING -> Unit
                }
            }
        }
        return listOf("Scene", "Actions", "Camera", "Lighting", "Style", "Sound").filterNot { it in given }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("cards", Card.listToJson(cards))
        put("editStyle", editStyle.name)
        own?.let { put("own", it.toJson()) }
        // Only when there are some: what was made before there were any hasn't changed
        if (loras.isNotEmpty()) put("loras", LoraSelection.toJsonString(loras))
        put("roles", JSONObject().apply { pictureRoles.forEach { (id, role) -> put(id, role.name) } })
    }

    companion object {
        fun fromJson(text: String?): Board = try {
            val o = JSONObject(text.orEmpty())
            val roles = o.optJSONObject("roles")
            Board(
                cards = Card.listFromJson(o.optJSONArray("cards")),
                pictureRoles = roles?.keys()?.asSequence()?.mapNotNull { key ->
                    PictureRole.entries.firstOrNull { it.name == roles.optString(key) }?.let { key to it }
                }?.toMap().orEmpty(),
                editStyle = EditStyle.entries.firstOrNull { it.name == o.optString("editStyle") } ?: EditStyle.CHANGE,
                own = OwnPrompt.fromJson(o.optJSONObject("own")),
                loras = LoraSelection.fromJsonString(o.optString("loras"))
            )
        } catch (_: Exception) {
            Board()
        }
    }
}

/** Writes a [Board] as a prompt in sections ([PromptSections]), which goes to H3 in the layout it was trained on. */
object BoardPrompt {
    /**
     * What goes with the prompt, by the numbers of the tags that name it.
     *
     * @param edit One picture or video is changed ([editTag]) instead of something new made
     * @param personPictures The <Picture N> numbers of each person's photos, by their card's id
     * @param descriptions The library's description of each person, by their card's id
     * @param pictures The other pictures' numbers and what they're for
     */
    class Media(
        val edit: Boolean = false,
        val editTag: String = "<Video 1>",
        val personPictures: Map<String, List<Int>> = emptyMap(),
        val descriptions: Map<String, String> = emptyMap(),
        val pictures: List<Pair<Int, PictureRole>> = emptyList(),
        val videos: Int = 0,
        /** The sounds that aren't somebody's voice; those come after them */
        val audios: Int = 0,
        /** What each person has from their wardrobe, by their card's id */
        val wardrobes: Map<String, Wardrobe> = emptyMap(),
        /** The <Audio N> numbers of the recordings of voices, by their person's card's id */
        val recordings: Map<String, Int> = emptyMap(),
        /** The people who come in during a shot that carries on, by their cards' ids */
        val arriving: Set<String> = emptySet()
    )

    /** Those who say something, in the order they first do: S1, S2. */
    private fun speakers(board: Board): List<Card> = board.cards.filter { it.isSpeech }.flatMap(board::doersOf).distinct()

    /** What [person] has on from their wardrobe, as far as no card on the board says otherwise. */
    internal fun worn(person: Card, board: Board, wardrobe: Wardrobe?): List<Card> {
        if (wardrobe == null) return emptyList()
        val given = board.of(person).filter { it.section == "People" }
        return listOfNotNull(
            wardrobe.outfit(person.outfit)?.takeIf { given.all { card -> card.isHair } },
            wardrobe.hairstyle(person.hair)?.takeIf { given.none { card -> card.isHair } }
        )
    }

    private fun list(items: List<String>): String =
        if (items.size < 2) items.joinToString() else items.dropLast(1).joinToString(", ") + " and " + items.last()

    private fun sentence(text: String): String {
        val t = text.trim()
        return if (t.isEmpty() || t.last() in ".!?" || t.endsWith("</d>")) t else "$t."
    }

    /** The words of [card], with the people who do it named, and those of a story by who they are here. */
    fun words(card: Card, board: Board, media: Media = Media()): String {
        // Names people say stay as they are
        if (card.isSpeech) return said(card, board, media)
        val names = Aim.names(board, card.section)
        // Whoever does it may be named in the words as well: "Bob waves"
        fun named(text: String) = Aim.named(text, names).replace(Aim.doerTwice, "${Card.SUBJECT} ")
        val by = board.doersOf(card).map { it.id }
        return said(card.copy(text = named(card.text), plural = named(card.plural), by = by, to = board.targetsOf(card).map { it.id }), board, media)
    }

    private fun said(card: Card, board: Board, media: Media): String {
        if (!card.hasDoers) return sentence(card.text)
        val people = board.people
        val doers = board.doersOf(card)
        fun name(p: Card) = "<Subject ${people.indexOf(p) + 1}>"
        if (card.isSpeech) {
            val speakers = speakers(board)
            fun voice(p: Card) = media.wardrobes[p.id]?.voice.orEmpty().let(Wardrobe::spoken)
            fun number(p: Card) = "S${speakers.indexOf(p) + 1}"
            val to = board.targetsOf(card).takeIf { it.isNotEmpty() }?.let { " to " + list(it.map(::name)) }.orEmpty()
            // A line without its full stop is run on with whatever comes next
            val line = "<d>[English] ${card.text.trim().let { if (it.isEmpty() || it.last() in ".!?\"'”’") it else "$it." }}</d>"
            return when (doers.size) {
                0 -> "The person (S${speakers.size + 1}) says in a warm, natural voice: $line"
                1 -> "${name(doers[0])} (${number(doers[0])}) says$to in ${voice(doers[0]).ifEmpty { if (doers[0].id in media.recordings) "their own voice" else "a warm, natural voice" }}: $line"
                else -> if (doers.any { voice(it).isNotEmpty() || it.id in media.recordings }) {
                    "${list(doers.map(::name))} (${doers.joinToString(",") { number(it) }}) say together$to, " +
                        list(doers.map { "${name(it)} in " + voice(it).ifEmpty { if (it.id in media.recordings) "their own voice" else "a warm, natural voice" } }) + ": $line"
                } else "${list(doers.map(::name))} (${doers.joinToString(",") { number(it) }}) say together$to in warm, natural voices: $line"
            }
        }
        val targets = board.targetsOf(card)
        fun aim(text: String) = if (targets.isEmpty()) text else Aim.put(text, list(targets.map(::name)), targets.singleOrNull()?.sex ?: Sex.UNSET, doers.singleOrNull()?.sex ?: Sex.UNSET)
        fun fill(text: String, who: String, his: String) = sentence(aim(text).replace(Card.SUBJECT, who).replace(Card.HIS, his))
        return when {
            doers.isEmpty() -> fill(card.text, "The person", Sex.UNSET.his)
            doers.size == 1 -> fill(card.text, name(doers[0]), doers[0].sex.his)
            card.section == "Actions" && !card.inTurn -> {
                val several = card.plural.isNotEmpty()
                if (several && card.pair) fill(card.plural, list(doers.map(::name)), "their")
                else if (several) "At the same moment, " + fill(card.plural, list(doers.map(::name)), "their")
                // A hug is one hug, not one each with somebody made up
                else Aim.together(card, doers.map(::name), list(doers.drop(1).map(::name)), doers.drop(1).singleOrNull()?.sex ?: Sex.UNSET, doers[0].sex)?.takeIf { targets.isEmpty() }?.let(::sentence)
                // Words for one person can't be said of several, so the others join in
                ?: clause(fill(card.text, name(doers[0]), doers[0].sex.his)).let { it + ", while at the same moment " +
                    list(doers.drop(1).map(::name)) + (if (doers.size > 2) " do" else " does") + " exactly the same." }
            }
            card.plural.isNotEmpty() && !card.inTurn -> fill(card.plural, list(doers.map(::name)), "their")
            else -> doers.joinToString(" ") { fill(card.text, name(it), it.sex.his) }
        }
    }

    /** A sentence as part of a longer one. */
    private fun clause(text: String): String = text.trim().trimEnd('.')

    /** The words of the board's actions in order, those that happen at the same moment in one sentence. */
    private fun actions(board: Board, arriving: Set<String> = emptySet()): List<String> {
        val moments = mutableListOf<String>()
        val outside = board.people.filter { it.id in arriving }.toMutableList()
        fun name(p: Card) = "<Subject ${board.people.indexOf(p) + 1}>"
        fun arrive(people: List<Card>) = people.forEach { person ->
            outside -= person
            moments += H3Layout.arrives(name(person), board.people.filter { it !in outside && it != person }.map(::name))
        }
        board.cards.filter { it.kind == CardKind.WORDS && it.section == "Actions" }.forEach { card ->
            val text = words(card, board)
            // Nobody does anything before they're there
            val coming = outside.filter { it in board.doersOf(card) || it in board.targetsOf(card) }
            arrive(coming)
            if (card.alongside && coming.isEmpty() && moments.isNotEmpty() && text.isNotBlank()) {
                val before = clause(moments.removeAt(moments.lastIndex)).removePrefix("At the same moment, ")
                moments += "$before, while at the same moment " + text.removePrefix("At the same moment, ")
            } else {
                moments += text
            }
        }
        arrive(outside.toList())
        return moments
    }

    private fun person(card: Card, number: Int, media: Media, board: Board): String {
        val pictures = media.personPictures[card.id].orEmpty()
        val description = (media.descriptions[card.id] ?: card.text).trim().trimEnd('.')
        val noun = card.sex.noun
        val hasClip = media.edit || media.videos > 0
        return when {
            card.seen && card.personId == null -> {
                val place = if (hasClip) "the $noun in ${if (media.edit) media.editTag else "<Video 1>"}" else "a $noun"
                sentence("<Subject $number> is $place" + (if (description.isEmpty()) "" else " $description"))
            }
            // A boy, or a sheepdog
            pictures.isEmpty() && Regex("^an? ", RegexOption.IGNORE_CASE).containsMatchIn(description) -> sentence("<Subject $number> is ${description.replaceFirstChar { it.lowercase() }}")
            pictures.isEmpty() -> sentence("<Subject $number> is a $noun" + (if (description.isEmpty()) "" else ", $description"))
            else -> {
                val shown = list(pictures.map { "<Picture $it>" })
                val same = if (pictures.size > 1) ", the same person in each" else ""
                // Other hair, from a card or their wardrobe, isn't argued with
                val newHair = (board.of(card) + worn(card, board, media.wardrobes[card.id])).any { it.isHair || it.id == card.hair }
                val kept = if (newHair) "face and build" else "face, hair and build"
                sentence("<Subject $number> is the $noun shown in $shown$same, with the same $kept" +
                    (if (description.isEmpty()) "" else ", $description"))
            }
        }
    }

    /** The prompt in sections; empty when there is nothing to say. */
    fun write(board: Board, media: Media): String {
        val sections = LinkedHashMap<String, MutableList<String>>()
        fun add(section: String, text: String) {
            if (text.isNotBlank()) sections.getOrPut(section) { mutableListOf() } += text
        }
        val clip = if (media.edit) media.editTag else "<Video 1>"
        val editsVideo = media.edit && media.editTag.startsWith("<Video")
        val smooth = editsVideo && board.editStyle == EditStyle.SMOOTH
        val carryOn = editsVideo && board.editStyle == EditStyle.CARRY_ON
        val people = board.people

        people.forEachIndexed { i, card -> add("People", person(card, i + 1, media, board)) }
        val speakers = speakers(board)
        people.forEachIndexed { i, card ->
            val number = media.recordings[card.id] ?: return@forEachIndexed
            add("People", "<Audio $number> is the voice-timbre reference for <Subject ${i + 1}>" + (speakers.indexOf(card).takeIf { it >= 0 }?.let { " (S${it + 1})" } ?: "") + ".")
        }
        people.forEachIndexed { i, card ->
            worn(card, board, media.wardrobes[card.id]).forEach { add("People", sentence(it.text.replace(Card.SUBJECT, "<Subject ${i + 1}>").replace(Card.HIS, card.sex.his))) }
        }

        // A whole new look can't go with keeping everything as it is
        val styles = board.cards.filter { it.kind == CardKind.WORDS && it.section == "Style" }
        val redrawn = Looks.redraws(styles.joinToString(" ") { it.text })
        val period = Periods.of(board)
        val news = listOfNotNull("its new look".takeIf { styles.isNotEmpty() }, "its new time period".takeIf { period != null })
        when {
            smooth -> add("Actions", "$clip is broken-up pieces of one scene. Recreate it as one smooth, unbroken moment, in the same order, with natural movement filling the gaps.")
            carryOn -> add("Actions", "Continue $clip smoothly from its last moment, " +
                (if (redrawn) "with the same people and place, now in the new style" else "with the same people, place and look") + (if (period == null) "" else ", now in the new time period") + ", apart from these changes.")
            media.edit && redrawn -> add("Actions", "Remake $clip entirely in the new style, with the same people, " +
                (if (editsVideo) "movement and timing" else "poses and composition") + ", apart from these changes.")
            media.edit -> add("Actions", "Keep $clip exactly as it is, " +
                (if (editsVideo) "with the same movement and timing, " else "") + "apart from " + list(news + "these changes") + ".")
        }
        if (media.edit) {
            // People of the library take the places of those in it; two of a kind are told apart by their order
            val met = HashMap<Sex, Int>()
            people.forEachIndexed { i, card ->
                if (card.personId == null) return@forEachIndexed
                val subject = "<Subject ${i + 1}>"
                val before = met.merge(card.sex, 1, Int::plus)!! - 1
                val several = people.count { it.personId != null && it.sex == card.sex } > 1
                add("Actions", when {
                    carryOn -> "$subject comes into the scene."
                    !several -> "Replace the ${card.sex.noun} in $clip with $subject."
                    before == 0 -> "Replace one ${card.sex.noun} in $clip with $subject."
                    else -> "Replace another ${card.sex.noun} in $clip with $subject."
                })
            }
        }

        actions(board, media.arriving).forEach { add("Actions", it) }
        board.cards.forEach { card ->
            if (card.kind == CardKind.WORDS && card.section != "Actions") add(card.section, if (card.section == Periods.SECTION) Periods.said(card.text) else words(card, board, media))
        }

        media.pictures.forEach { (number, role) ->
            val tag = "<Picture $number>"
            when (role) {
                PictureRole.PLACE -> add("Scene", "The setting is the place shown in $tag, kept as it looks there.")
                PictureRole.STYLE -> add("Style", "The colours, light and style follow $tag.")
                PictureRole.THING -> add("Scene", "The object shown in $tag appears, looking exactly as it does there.")
                PictureRole.START -> add("Actions", "It starts from $tag, exactly as shown.")
            }
        }
        // Clips nothing else speaks of, so H3 is told what they're for
        if (!media.edit) {
            for (n in 1..media.videos) {
                if (sections.values.none { lines -> lines.any { "<Video $n>" in it } }) add("Actions", "Follow the movement and the scene of <Video $n>.")
            }
        }
        if (smooth) add("Camera", "One continuous shot with no hard cuts, jumps or flashes.")
        for (n in 1..media.audios) add("Sound", "The sound follows <Audio $n>.")

        return PromptSections.ALL.mapNotNull { section -> sections[section]?.let { "$section: " + it.joinToString(" ") } }.joinToString("\n")
    }
}

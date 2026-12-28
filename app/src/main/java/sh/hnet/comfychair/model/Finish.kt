package sh.hnet.comfychair.model

import org.json.JSONObject

/**
 * What a film gets when its clips are joined, besides the clips themselves.
 *
 * @param title Shown before the film; its first line is the big one. Empty for none
 * @param credits Shown after it, a page for each paragraph. Empty for none
 * @param fades Scenes go to black and come from it
 * @param music The file of the music under the whole film; null for none
 * @param musicName What that file was called where it was chosen
 * @param musicLoud How loud the music is, 0 to 1
 * @param clipsLoud How loud the clips' own sound is, 0 to 1
 * @param voice The narrator's voice, one of Voice Bridge's; empty for no narrator
 * @param voiceName What that voice is called
 * @param voiceLoud How loud the narrator is, 0 to 1
 * @param lines What the narrator says, by the scene's id or the clip's name
 */
data class Finish(
    val title: String = "",
    val credits: String = "",
    val fades: Boolean = false,
    val music: String? = null,
    val musicName: String = "",
    val musicLoud: Float = MUSIC_LOUD,
    val clipsLoud: Float = 1f,
    val voice: String = "",
    val voiceName: String = "",
    val voiceLoud: Float = 1f,
    val lines: Map<String, String> = emptyMap()
) {
    /** There's a narrator, who has something to say */
    val isNarrated: Boolean get() = voice.isNotEmpty() && lines.values.any { it.isNotBlank() }

    /** The clips can go into the film as they are */
    val isPlain: Boolean get() = title.isBlank() && credits.isBlank() && !fades && music == null && clipsLoud >= 1f && !isNarrated

    /** The credits a page at a time: a paragraph each, and long ones split. */
    val pages: List<String>
        get() = credits.split(Regex("\\n[ \\t]*\\n")).flatMap { page ->
            page.lines().map { it.trim() }.filter { it.isNotEmpty() }.chunked(LINES_A_PAGE).map { it.joinToString("\n") }
        }

    fun toJson(): JSONObject = JSONObject().put("title", title).put("credits", credits).put("fades", fades)
        .put("musicName", musicName).put("musicLoud", musicLoud.toDouble()).put("clipsLoud", clipsLoud.toDouble())
        .put("voice", voice).put("voiceName", voiceName).put("voiceLoud", voiceLoud.toDouble()).put("lines", JSONObject(lines))
        .apply { music?.let { put("music", it) } }

    /** A stretch of the music: from [startMs] in the film, for [lengthMs], from the beginning of its file. */
    data class Stretch(val startMs: Long, val lengthMs: Long)

    companion object {
        /** Under what people say */
        const val MUSIC_LOUD = 0.35f
        const val TITLE_MS = 3500L
        /** The title and the credits come and go in this */
        const val CARD_FADE_MS = 600L
        private const val FADE_MS = 500L
        private const val MUSIC_FADE_MS = 2500L
        private const val LINES_A_PAGE = 8

        fun fromJson(o: JSONObject) = Finish(
            title = o.optString("title"),
            credits = o.optString("credits"),
            fades = o.optBoolean("fades"),
            music = o.optString("music").ifEmpty { null },
            musicName = o.optString("musicName"),
            musicLoud = o.optDouble("musicLoud", MUSIC_LOUD.toDouble()).toFloat().coerceIn(0f, 1f),
            clipsLoud = o.optDouble("clipsLoud", 1.0).toFloat().coerceIn(0f, 1f),
            voice = o.optString("voice"),
            voiceName = o.optString("voiceName"),
            voiceLoud = o.optDouble("voiceLoud", 1.0).toFloat().coerceIn(0f, 1f),
            lines = o.optJSONObject("lines")?.let { l -> l.keys().asSequence().associateWith { l.optString(it) } }.orEmpty()
        )

        /** How long a page of credits stays: long enough to read it. */
        fun pageMs(page: String): Long = (2000L + 700L * page.lines().size).coerceAtMost(7000L)

        /** How long a clip of [lengthMs] fades: a very short one isn't all fade. */
        fun fadeMs(lengthMs: Long): Long = minOf(FADE_MS, lengthMs / 4)

        /** How much there is of a clip [lengthMs] long at [atMs], 0 to 1, when it fades [inMs] at its start and [outMs] at its end. */
        fun level(atMs: Float, lengthMs: Long, inMs: Long, outMs: Long): Float {
            val coming = if (inMs > 0) atMs / inMs else 1f
            val going = if (outMs > 0) (lengthMs - atMs) / outMs else 1f
            return minOf(coming, going).coerceIn(0f, 1f)
        }

        /** The music, [musicMs] long, over and over until the film of [filmMs] is over. */
        fun stretches(musicMs: Long, filmMs: Long): List<Stretch> {
            if (musicMs <= 0) return emptyList()
            return (0 until filmMs step musicMs).map { Stretch(it, minOf(musicMs, filmMs - it)) }
                // Too short to be heard, and for a decoder to make anything of
                .filter { it.lengthMs >= 100 }
        }

        /** How much there is of the music at [atMs] of the film of [filmMs], 0 to 1: it goes away at the end. */
        fun musicLevel(atMs: Float, filmMs: Long): Float = level(atMs, filmMs, 0, minOf(MUSIC_FADE_MS, filmMs / 4))

        /** Which clips go straight on from the one before them, so that nothing should be seen in between. */
        fun straightOn(board: Storyboard): Set<Int> = board.scenes.indices.filter(board::carriesOn).toSet()

        /**
         * The same for a film's clips, as far as it's known what they were made from ([scenes]). What follows a clip that
         * was [cut] was most likely made from the picture it was cut at.
         */
        fun straightOn(scenes: List<Scene?>, cut: Set<Int>): Set<Int> = scenes.indices.drop(1).filter { i ->
            val scene = scenes[i] ?: return@filter i - 1 in cut
            scene.link != SceneLink.NEW_SHOT && (i - 1 in cut || Storyboard("", "", listOf(scenes[i - 1] ?: Scene(""), scene), film = FilmPlace("")).carriesOn(1))
        }.toSet()

        /** Who plays in [boards], in the order they turn up, and whom they play if that's somebody else. */
        fun cast(boards: List<Board>): List<Pair<String, String?>> = boards.flatMap { it.people }.filter { it.name.isNotBlank() }
            .map { it.name to it.roles.firstOrNull()?.takeIf { role -> !role.equals(it.name, ignoreCase = true) } }.distinct()
    }
}

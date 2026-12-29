package sh.hnet.comfychair.model

import kotlin.math.ceil
import kotlin.math.roundToInt

/** A story's film made as long as it's asked to be: how many clips of 8 or 9 seconds that takes, and what goes in them. */
object FilmLength {
    /** The lengths of its clips */
    const val SHORT = 8
    const val LONG = 9
    /** The film's length goes up and down by this, a film of less than [CLIP_BY_CLIP] by a clip */
    private const val STEP = 30
    private const val CLIP_BY_CLIP = 60
    /** Any story can be told in as much as this, however little there is to it */
    private const val ALWAYS = 120
    /** What's suggested, when it suits the story */
    const val USUAL = 120
    private const val MOST = 3600

    /** A clip can't stand for more of the story than this */
    private const val MOST_WORDS_A_CLIP = 1200
    /** With less there's nothing left to show */
    private const val LEAST_WORDS_A_CLIP = 10
    /** The clips asked for at once */
    private const val CLIPS_AT_ONCE = 6

    /** What fits in a clip: people do things while they talk, so a little more than there is time for one after another */
    const val CROWDED = 11f
    /** The same for two scenes made one, which have less to do with one another */
    private const val FULL = 10f
    private const val MOST_ACTIONS = 3
    private const val MOST_JOINED = 6

    /** The clips a film of [seconds] is made of. */
    fun clips(seconds: Int): Int = (seconds / ((SHORT + LONG) / 2f)).roundToInt().coerceAtLeast(1)

    /** How long [clips] are together, as near to [seconds] as they get. */
    fun total(seconds: Int, clips: Int = clips(seconds)): Int = seconds.coerceIn(clips * SHORT, clips * LONG)

    /** The lengths there are to choose from, in seconds. */
    private val LENGTHS: List<Int> =
        generateSequence(1) { it + 1 }.map { (it * (SHORT + LONG) / 2f).roundToInt() }.takeWhile { it < CLIP_BY_CLIP }.toList() + (CLIP_BY_CLIP..MOST step STEP)

    /** The lengths, in seconds, that a story of [words] words can be told in. */
    fun range(words: Int): IntRange {
        val least = LENGTHS.firstOrNull { clips(it) * MOST_WORDS_A_CLIP >= words } ?: MOST
        return least..maxOf(suits(words), ALWAYS, least)
    }

    /** The longest, in seconds, that there's enough in a story of [words] words for. */
    fun suits(words: Int): Int = LENGTHS.lastOrNull { clips(it) * LEAST_WORDS_A_CLIP <= words } ?: LENGTHS.first()

    /** The next length after [seconds]; the same if there's none. */
    fun longer(seconds: Int): Int = LENGTHS.firstOrNull { it > seconds } ?: seconds

    /** The one before it. */
    fun shorter(seconds: Int): Int = LENGTHS.lastOrNull { it < seconds } ?: seconds

    /** Each clip's length, for a film of [seconds]: those in which the most happens ([needs]) are the longer ones. */
    fun each(seconds: Int, needs: List<Float>): List<Int> {
        val longer = total(seconds, needs.size) - needs.size * SHORT
        val long = needs.indices.sortedByDescending { needs[it] }.take(longer).toSet()
        return needs.indices.map { if (it in long) LONG else SHORT }
    }

    /** [text] in the pieces it's laid out in, with the clips each is told in: [clips] in all, more for a longer piece. */
    fun parts(text: String, clips: Int): List<StoryPart> {
        val words = StoryText.words(text)
        val count = maxOf(ceil(words / MOST_WORDS_A_CLIP.toFloat()), ceil(clips / CLIPS_AT_ONCE.toFloat())).toInt().coerceIn(1, clips)
        val pieces = StoryText.pieces(text, ceil(words / count.toFloat()).toInt().coerceAtLeast(1)).toMutableList()
        while (pieces.size > clips) {
            val i = (0 until pieces.lastIndex).minBy { StoryText.words(pieces[it]) + StoryText.words(pieces[it + 1]) }
            pieces[i] += "\n\n" + pieces.removeAt(i + 1)
        }
        val shares = pieces.map { StoryText.words(it) * clips / words.coerceAtLeast(1).toFloat() }
        val each = shares.map { it.toInt().coerceAtLeast(1) }.toMutableList()
        while (each.sum() < clips) each[each.indices.maxBy { shares[it] - each[it] }]++
        while (each.sum() > clips) each[each.indices.filter { each[it] > 1 }.minBy { shares[it] - each[it] }]--
        return pieces.mapIndexed { i, piece -> StoryPart(piece, clips = each[i]) }
    }

    /** What happens in one clip, and the scenes of the plan it's from. */
    class Piece<T>(val of: List<T>, val beats: List<Card>)

    /**
     * [pieces] as [count] clips, as near as they come to it: neighbours that go together ([together]) are made one, so
     * that there's about as much in each, or those with the most in them are cut in two. If there are still too many,
     * what's only more of a scene that's there already is left out, and the second thing done in scenes that are made one.
     * Something that's said goes last of all, and only where the scene is still there without it.
     */
    fun <T> fit(pieces: List<Piece<T>>, count: Int, together: (T, T) -> Boolean): List<Piece<T>> {
        val all = join(pieces, count, together).toMutableList()
        fun need(beats: List<Card>) = SceneTime.needed(beats)
        /** Every scene that's in the clip at [i] is in the one before it or after it too */
        fun isMore(i: Int) = (all.getOrNull(i - 1)?.of.orEmpty() + all.getOrNull(i + 1)?.of.orEmpty()).containsAll(all[i].of)
        while (all.size > count) {
            val i = all.indices.filter { i -> all[i].beats.isEmpty() || all[i].beats.none { it.section == "Dialogue" } && isMore(i) }
                .minByOrNull { need(all[it].beats) } ?: break
            all.removeAt(i)
        }
        // Two scenes in one place become one with the first thing done in each
        while (all.size > count) {
            fun short(piece: Piece<T>) = piece.beats.filterIndexed { i, beat -> beat.section == "Dialogue" || piece.beats.take(i).none { it.section == "Actions" } }
            val i = (0 until all.lastIndex).filter { i -> together(all[i].of.last(), all[i + 1].of.first()) && need(short(all[i]) + short(all[i + 1])) <= CROWDED }
                .minByOrNull { need(all[it].beats + all[it + 1].beats) } ?: break
            val next = all.removeAt(i + 1)
            all[i] = Piece((all[i].of + next.of).distinct(), short(all[i]) + short(next))
        }
        while (all.size > count) {
            val more = all.indices.filter(::isMore)
            // How a scene goes on, before how it begins
            val i = more.filter { it > 0 && all[it - 1].of.containsAll(all[it].of) }.ifEmpty { more }.minByOrNull { need(all[it].beats) } ?: break
            all.removeAt(i)
        }
        while (all.size < count) {
            val i = all.indices.filter { all[it].beats.size > 1 }.maxByOrNull { need(all[it].beats) } ?: break
            val (first, second) = SceneTime.halves(all[i].beats)
            val of = all[i].of
            all[i] = Piece(of, first)
            all.add(i + 1, Piece(of, second))
        }
        return all
    }

    /** [pieces] with neighbours made one until there are [count], or as few as there can be; no more than fits in any. */
    private fun <T> join(pieces: List<Piece<T>>, count: Int, together: (T, T) -> Boolean): List<Piece<T>> {
        if (pieces.size <= count) return pieces
        /** What's wrong with [some] in one clip: the less even, and the more crowded, the worse; null when it can't be */
        fun cost(some: List<Piece<T>>): Float? {
            val beats = some.flatMap { it.beats }
            val need = SceneTime.needed(beats)
            if (some.size > 1) {
                if (!some.zipWithNext().all { (a, b) -> together(a.of.last(), b.of.first()) }) return null
                if (need > if (some.flatMap { it.of }.distinct().size == 1) CROWDED else FULL) return null
                if (beats.count { it.section == "Actions" && !it.alongside } > MOST_ACTIONS) return null
            }
            return need * need + maxOf(0f, need - LONG) * 100
        }
        val costs = pieces.indices.map { from -> (1..minOf(MOST_JOINED, pieces.size - from)).map { cost(pieces.subList(from, from + it)) } }
        // The best way to make the first so many of them into each number of clips, and how many went in the last one
        val best = Array(pieces.size + 1) { FloatArray(pieces.size + 1) { Float.MAX_VALUE } }
        val last = Array(pieces.size + 1) { IntArray(pieces.size + 1) }
        best[0][0] = 0f
        for (clips in 1..pieces.size) for (end in clips..pieces.size) for (size in 1..minOf(MOST_JOINED, end)) {
            val cost = costs[end - size][size - 1] ?: continue
            val before = best[clips - 1][end - size]
            if (before != Float.MAX_VALUE && before + cost < best[clips][end]) {
                best[clips][end] = before + cost
                last[clips][end] = size
            }
        }
        val joined = ArrayDeque<Piece<T>>()
        var end = pieces.size
        for (clips in (count..pieces.size).first { best[it][pieces.size] != Float.MAX_VALUE } downTo 1) {
            val some = pieces.subList(end - last[clips][end], end)
            joined.addFirst(Piece(some.flatMap { it.of }.distinct(), some.flatMap { it.beats }))
            end -= some.size
        }
        return joined
    }
}

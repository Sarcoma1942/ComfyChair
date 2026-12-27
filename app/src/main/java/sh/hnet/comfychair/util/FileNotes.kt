package sh.hnet.comfychair.util

/**
 * The texts ComfyUI writes into its files (the workflow as "prompt", the app's own note on the cards), read from a few
 * small parts of a file, as whole videos would take long to fetch for a gallery full of them.
 */
object FileNotes {
    private const val PART = 256 * 1024
    private const val MAX_TEXT = 16 * 1024 * 1024
    private const val MAX_STEPS = 12

    /**
     * The texts of the file [name] by their keys; empty when it has none, null when it couldn't be fetched.
     *
     * @param fetch Gets the bytes from a place on, at most so many: fewer at the end of the file, null when it failed
     */
    suspend fun read(name: String, fetch: suspend (from: Long, length: Int) -> ByteArray?): Map<String, String>? =
        when (name.substringAfterLast('.').lowercase()) {
            "png" -> png(fetch)
            "mp4", "m4v", "mov" -> mp4(fetch)
            else -> emptyMap()
        }

    private suspend fun png(fetch: suspend (Long, Int) -> ByteArray?): Map<String, String>? {
        var bytes = fetch(0, PART) ?: return null
        // The texts come before the picture; long ones may go on past the first part
        if (bytes.size == PART && !PngMetadataExtractor.reachesPicture(bytes)) bytes = fetch(0, MAX_TEXT) ?: return null
        return PngMetadataExtractor.extractTexts(bytes)
    }

    private suspend fun mp4(fetch: suspend (Long, Int) -> ByteArray?): Map<String, String>? {
        var at = 0L
        var part = fetch(0, PART) ?: return null
        var partAt = 0L
        repeat(MAX_STEPS) {
            // Box after box, until the one that says what's in the file
            if (at + 16 > partAt + part.size) {
                part = fetch(at, PART) ?: return null
                partAt = at
                if (part.size < 8) return emptyMap()
            }
            val offset = (at - partAt).toInt()
            var size = number(part, offset, 4)
            if (size == 1L && offset + 16 <= part.size) size = number(part, offset + 8, 8)
            if (type(part, offset + 4) == "moov") {
                if (size !in 8..MAX_TEXT) return emptyMap()
                val whole = if (offset + size <= part.size) part.copyOfRange(offset, offset + size.toInt()) else fetch(at, size.toInt()) ?: return null
                return if (whole.size < size) emptyMap() else texts(whole)
            }
            if (size < 8) return emptyMap()
            at += size
        }
        return emptyMap()
    }

    /** The texts of a moov box: moov › udta › meta (or moov › meta) with its list of keys and their values. */
    private fun texts(moov: ByteArray): Map<String, String> {
        val all = 8 to moov.size
        val meta = find(moov, find(moov, all, "udta") ?: all, "meta") ?: find(moov, all, "meta") ?: return emptyMap()
        // QuickTime's meta has no version before its boxes, MP4's has
        val inside = if (type(moov, meta.first + 4) == "hdlr") meta else meta.first + 4 to meta.second
        val keys = find(moov, inside, "keys") ?: return emptyMap()
        val values = find(moov, inside, "ilst") ?: return emptyMap()
        val names = mutableListOf<String>()
        var at = keys.first + 8
        while (at + 8 <= keys.second) {
            val size = number(moov, at, 4).toInt()
            if (size < 8 || at + size > keys.second) break
            names += String(moov, at + 8, size - 8, Charsets.UTF_8)
            at += size
        }
        val texts = LinkedHashMap<String, String>()
        at = values.first
        while (at + 8 <= values.second) {
            val size = number(moov, at, 4).toInt()
            if (size < 8 || at + size > values.second) break
            val name = names.getOrNull(number(moov, at + 4, 4).toInt() - 1)
            val data = find(moov, at + 8 to at + size, "data")
            if (name != null && data != null && data.second - data.first >= 8) {
                texts[name] = String(moov, data.first + 8, data.second - data.first - 8, Charsets.UTF_8)
            }
            at += size
        }
        return texts
    }

    /** What's inside the first box of [type] in [range]. */
    private fun find(bytes: ByteArray, range: Pair<Int, Int>, type: String): Pair<Int, Int>? {
        var at = range.first
        while (at + 8 <= range.second) {
            val size = number(bytes, at, 4)
            if (size < 8 || at + size > range.second) return null
            if (type(bytes, at + 4) == type) return at + 8 to at + size.toInt()
            at += size.toInt()
        }
        return null
    }

    private fun type(bytes: ByteArray, at: Int): String = if (at + 4 > bytes.size) "" else String(bytes, at, 4, Charsets.ISO_8859_1)

    private fun number(bytes: ByteArray, at: Int, length: Int): Long =
        if (at + length > bytes.size) 0 else (0 until length).fold(0L) { n, i -> (n shl 8) or (bytes[at + i].toLong() and 0xff) }
}

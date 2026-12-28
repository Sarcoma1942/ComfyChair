package sh.hnet.comfychair.model

import sh.hnet.comfychair.viewmodel.GalleryItem

/** The order of the Gallery's files. */
enum class GallerySort {
    NEWEST, OLDEST, NAME;

    /** [items] in this order; they come newest first. */
    fun of(items: List<GalleryItem>): List<GalleryItem> = when (this) {
        NEWEST -> items
        OLDEST -> items.asReversed()
        // The server numbers its files with leading zeros, so letter by letter will do, for thousands at once
        NAME -> items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.filename })
    }
}

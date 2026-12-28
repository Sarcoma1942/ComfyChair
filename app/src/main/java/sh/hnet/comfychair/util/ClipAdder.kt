package sh.hnet.comfychair.util

import android.content.Context
import android.net.Uri
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.R
import sh.hnet.comfychair.cache.MediaCache
import sh.hnet.comfychair.storage.FilmStorage
import sh.hnet.comfychair.viewmodel.GalleryItem

/**
 * Brings videos chosen inside a film into it, one after another in the order they were chosen. It runs for the app's
 * lifetime, not a screen's, so closing the Films sheet doesn't leave some of them out.
 */
object ClipAdder {
    /** How many clips are still on their way to each film. */
    private val _waiting = MutableStateFlow<Map<String, Int>>(emptyMap())
    val waiting: StateFlow<Map<String, Int>> = _waiting

    private val _done = MutableStateFlow(0)
    /** Goes up with every clip dealt with: [waiting] can be back where it was before anyone saw it change. */
    val done: StateFlow<Int> = _done

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Videos of the Gallery: from the app's cache, else the server. */
    fun addFromGallery(context: Context, filmId: String, items: List<GalleryItem>) = add(context, filmId, items) { storage, item ->
        MediaCache.fetchVideoBytes(item.toCacheKey(), item.subfolder, item.type)?.let { storage.addClip(filmId, it) } ?: false
    }

    /** Videos of the phone, copied as they are. */
    fun addFromPhone(context: Context, filmId: String, uris: List<Uri>) {
        val resolver = context.applicationContext.contentResolver
        add(context, filmId, uris) { storage, uri -> resolver.openInputStream(uri)?.use { storage.addClip(filmId, it) } ?: false }
    }

    private fun <T> add(context: Context, filmId: String, sources: List<T>, addOne: suspend (FilmStorage, T) -> Boolean) {
        if (sources.isEmpty()) return
        val app = context.applicationContext
        change(filmId, sources.size)
        scope.launch {
            var failed = false
            val storage = withContext(Dispatchers.IO) { FilmStorage(app) }
            for (source in sources) {
                val added = withContext(Dispatchers.IO) {
                    try {
                        // The film deleted meanwhile takes no more clips
                        storage.film(filmId) == null || addOne(storage, source)
                    } catch (e: Exception) {
                        DebugLogger.w("ClipAdder", "Clip not added: ${e.javaClass.simpleName}")
                        false
                    }
                }
                if (!added) failed = true
                _done.update { it + 1 }
                change(filmId, -1)
            }
            if (failed) Toast.makeText(app, R.string.films_clip_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun change(filmId: String, by: Int) = _waiting.update { all ->
        val left = (all[filmId] ?: 0) + by
        if (left > 0) all + (filmId to left) else all - filmId
    }
}

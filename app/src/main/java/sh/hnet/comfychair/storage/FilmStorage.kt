package sh.hnet.comfychair.storage

import android.content.Context
import java.io.File
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * Film projects: an ordered list of clips (generated videos) per film, to be joined into one video. The list is a
 * JSON file and the clips MP4 files, in the app's own storage, so a film can be reopened and added to later.
 */
class FilmStorage(context: Context) {
    private val root = File(context.applicationContext.filesDir, DIR).apply { mkdirs() }
    private val index = File(root, INDEX)

    /** A film: [clips] are file names in the film's folder, in playing order. */
    data class Film(val id: String, val name: String, val clips: List<String>, val updated: Long)

    companion object {
        private const val DIR = "films"
        private const val INDEX = "films.json"
    }

    /** The films, last changed first. */
    @Synchronized
    fun films(): List<Film> {
        if (!index.exists()) return emptyList()
        return try {
            val array = JSONArray(index.readText())
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").ifEmpty { return@mapNotNull null }
                val clips = o.optJSONArray("clips")
                Film(
                    id = id,
                    name = o.optString("name"),
                    clips = if (clips == null) emptyList() else (0 until clips.length()).map { clips.optString(it) }
                        .filter { it.isNotEmpty() && File(folder(id), it).exists() },
                    updated = o.optLong("updated")
                )
            }.sortedByDescending { it.updated }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun film(id: String): Film? = films().firstOrNull { it.id == id }

    fun clipFile(film: Film, clip: String): File = File(folder(film.id), clip)

    fun create(name: String): Film {
        val film = Film(UUID.randomUUID().toString(), name.trim(), emptyList(), System.currentTimeMillis())
        save(films() + film)
        return film
    }

    fun rename(id: String, name: String) = change(id) { it.copy(name = name.trim()) }

    fun delete(id: String) {
        save(films().filterNot { it.id == id })
        folder(id).deleteRecursively()
    }

    /** Add a video at the end of the film. */
    fun addClip(id: String, bytes: ByteArray): Boolean {
        val name = "${UUID.randomUUID()}.mp4"
        return try {
            File(folder(id).apply { mkdirs() }, name).writeBytes(bytes)
            change(id) { it.copy(clips = it.clips + name) }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun removeClip(id: String, clip: String) {
        change(id) { it.copy(clips = it.clips - clip) }
        File(folder(id), clip).delete()
    }

    /** Move a clip one place earlier ([by] = -1) or later ([by] = 1). */
    fun moveClip(id: String, clip: String, by: Int) = change(id) { film ->
        val list = film.clips.toMutableList()
        val from = list.indexOf(clip)
        val to = from + by
        if (from < 0 || to !in list.indices) return@change film
        list.removeAt(from)
        list.add(to, clip)
        film.copy(clips = list)
    }

    @Synchronized
    private fun change(id: String, transform: (Film) -> Film) {
        save(films().map { if (it.id == id) transform(it).copy(updated = System.currentTimeMillis()) else it })
    }

    private fun folder(id: String) = File(root, id)

    @Synchronized
    private fun save(films: List<Film>) {
        val array = JSONArray()
        films.forEach { film ->
            array.put(JSONObject().apply {
                put("id", film.id)
                put("name", film.name)
                put("clips", JSONArray(film.clips))
                put("updated", film.updated)
            })
        }
        val temp = File(root, "$INDEX.tmp")
        temp.writeText(array.toString())
        temp.renameTo(index)
    }
}

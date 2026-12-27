package sh.hnet.comfychair.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import sh.hnet.comfychair.model.NameOrder
import sh.hnet.comfychair.model.Sex
import sh.hnet.comfychair.model.Wardrobe

/**
 * The People library: named people, each with reference photos (different angles, outfits, expressions) to add to
 * Reference to Video in one go. The list is a JSON file and the photos PNG files, all in the app's own storage, so
 * they're kept across restarts.
 */
class PeopleStorage(context: Context) {
    private val root = File(context.applicationContext.filesDir, DIR).apply { mkdirs() }
    private val index = File(root, INDEX)

    /** A person: [photos] are file names in the person's folder, in the order they were added. */
    data class Person(val id: String, val name: String, val photos: List<String>, val description: String = "", val sex: Sex = Sex.UNSET,
        val wardrobe: Wardrobe = Wardrobe())

    companion object {
        private const val DIR = "people"
        private const val INDEX = "people.json"

        /** MiniMax H3 reads reference images at a 2048 px short edge at most: nothing above it is kept */
        private const val MAX_SHORT_EDGE = 2048

        private val _changes = MutableStateFlow(0)

        /** Bumped on every write, so everything showing people reads them again. */
        val changes: StateFlow<Int> = _changes.asStateFlow()
    }

    @Synchronized
    fun people(): List<Person> {
        if (!index.exists()) return emptyList()
        return try {
            val array = JSONArray(index.readText())
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val photos = o.optJSONArray("photos")
                Person(
                    id = o.optString("id").ifEmpty { return@mapNotNull null },
                    name = o.optString("name"),
                    description = o.optString("description"),
                    sex = Sex.of(o.optString("sex")),
                    wardrobe = Wardrobe.fromJson(o.optJSONObject("wardrobe")),
                    photos = if (photos == null) emptyList() else (0 until photos.length()).map { photos.optString(it) }
                        .filter { it.isNotEmpty() && File(folder(o.optString("id")), it).exists() }
                )
            }.sortedWith(compareBy(NameOrder()) { it.name })
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun person(id: String): Person? = people().firstOrNull { it.id == id }

    /** A photo's file. */
    fun photoFile(person: Person, photo: String): File = File(folder(person.id), photo)

    /** A new person with no photos yet. */
    fun create(name: String): Person {
        val person = Person(UUID.randomUUID().toString(), name.trim(), emptyList())
        save(people() + person)
        return person
    }

    fun rename(id: String, name: String) {
        save(people().map { if (it.id == id) it.copy(name = name.trim()) else it })
    }

    /** A short description of the person, written into the prompt with their tags. */
    fun setDescription(id: String, description: String) {
        save(people().map { if (it.id == id) it.copy(description = description.trim()) else it })
    }

    /** Man or woman, for the prompt's words and the person's colour and symbol. */
    fun setSex(id: String, sex: Sex) {
        save(people().map { if (it.id == id) it.copy(sex = sex) else it })
    }

    /** Their outfits, hair and voice. */
    @Synchronized
    fun changeWardrobe(id: String, change: (Wardrobe) -> Wardrobe) {
        save(people().map { if (it.id == id) it.copy(wardrobe = change(it.wardrobe)) else it })
    }

    /** The recording of a person's voice; null without one. */
    fun recordingFile(person: Person): File? = person.wardrobe.recording?.let { File(folder(person.id), it) }?.takeIf { it.exists() }

    /** A recording of the person's voice picked on the device, in the place of the one before; [uri] null takes it away. */
    fun setRecording(context: Context, id: String, uri: Uri?): Boolean {
        val old = person(id)?.wardrobe?.recording
        val name = if (uri == null) null else try {
            val type = context.contentResolver.getType(uri).orEmpty()
            val extension = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: "mp3"
            val file = File(folder(id).apply { mkdirs() }, "voice_${UUID.randomUUID()}.$extension")
            context.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
            file.name
        } catch (_: Exception) {
            return false
        }
        changeWardrobe(id) { it.copy(recording = name) }
        old?.let { File(folder(id), it).delete() }
        return true
    }

    fun delete(id: String) {
        save(people().filterNot { it.id == id })
        folder(id).deleteRecursively()
    }

    /** Copy a photo picked on the device into the person's folder, scaled down to what the model reads. */
    fun addPhoto(context: Context, id: String, uri: Uri): Boolean {
        val decoded = try {
            // Upright: ImageDecoder applies a camera photo's EXIF orientation
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } catch (_: Exception) {
            null
        } ?: return false
        return addPhoto(id, decoded)
    }

    /** Store [bitmap] as a photo of the person. */
    fun addPhoto(id: String, bitmap: Bitmap): Boolean {
        val shortEdge = minOf(bitmap.width, bitmap.height)
        val scaled = if (shortEdge > MAX_SHORT_EDGE) {
            val factor = MAX_SHORT_EDGE.toFloat() / shortEdge
            Bitmap.createScaledBitmap(bitmap, (bitmap.width * factor).toInt().coerceAtLeast(1),
                (bitmap.height * factor).toInt().coerceAtLeast(1), true)
        } else {
            bitmap
        }
        // JPEG at high quality: a fraction of a PNG's size, no difference the model sees
        val name = "${UUID.randomUUID()}.jpg"
        return try {
            File(folder(id).apply { mkdirs() }, name).outputStream().use {
                scaled.compress(Bitmap.CompressFormat.JPEG, 95, it)
            }
            synchronized(this) {
                save(people().map { if (it.id == id) it.copy(photos = it.photos + name) else it })
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Replace a photo with an edited version (cropped or erased), in the same place in the list. */
    fun replacePhoto(id: String, photo: String, bitmap: Bitmap): Boolean {
        val name = "${UUID.randomUUID()}.jpg"
        return try {
            File(folder(id).apply { mkdirs() }, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            synchronized(this) {
                save(people().map { person ->
                    if (person.id == id) person.copy(photos = person.photos.map { if (it == photo) name else it }) else person
                })
            }
            File(folder(id), photo).delete()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun removePhoto(id: String, photo: String) {
        save(people().map { if (it.id == id) it.copy(photos = it.photos - photo) else it })
        File(folder(id), photo).delete()
    }

    private fun folder(id: String) = File(root, id)

    @Synchronized
    private fun save(people: List<Person>) {
        val array = JSONArray()
        people.forEach { person ->
            array.put(JSONObject().apply {
                put("id", person.id)
                put("name", person.name)
                put("description", person.description)
                if (person.sex != Sex.UNSET) put("sex", person.sex.name)
                if (person.wardrobe != Wardrobe()) put("wardrobe", person.wardrobe.toJson())
                put("photos", JSONArray(person.photos))
            })
        }
        val temp = File(root, "$INDEX.tmp")
        temp.writeText(array.toString())
        temp.renameTo(index)
        _changes.update { it + 1 }
    }
}

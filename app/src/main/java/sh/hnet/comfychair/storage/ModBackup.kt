package sh.hnet.comfychair.storage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import sh.hnet.comfychair.util.DebugLogger
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * The mod's own data in a backup: People (with their photos), films (with their clips), the H3 references and saved
 * sets of Still and Video, the gallery's prompts and favourites and its remembered items, and the mod's settings. A
 * backup is a .zip holding the usual backup JSON as [JSON_ENTRY] and these files beside it; a plain .json backup (from
 * before, or from the original app) still restores, without them.
 */
object ModBackup {
    private const val TAG = "ModBackup"

    /** The backup JSON, as a .json backup holds it. */
    const val JSON_ENTRY = "backup.json"
    private const val PREFS_ENTRY = "mod/prefs.json"
    private const val FILES_PREFIX = "mod/files/"

    /** Folders of the app's files kept whole. */
    private val DIRS = listOf(
        "people", "films", "gallery_index", "kept_gallery",
        "r2v_references", "r2v_references_sets", "h3_still_references", "h3_still_references_sets"
    )

    /** Preferences kept whole: the H3 screens' (references in use, modes) and llama-swap's addresses. */
    private val PREFS = listOf("ReferenceToVideoFragmentPrefs", "H3StillPrefs", "ServerStatusPrefs")

    /** Writes a backup to [out]: [json] and the mod's files and settings. */
    fun write(context: Context, out: OutputStream, json: String) {
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(JSON_ENTRY))
            zip.write(json.toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry(PREFS_ENTRY))
            zip.write(readPrefs(context).toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            val root = context.filesDir
            for (dir in DIRS) {
                val folder = File(root, dir)
                if (!folder.isDirectory) continue
                folder.walkTopDown().filter { it.isFile }.forEach { file ->
                    val path = file.relativeTo(root).invariantSeparatorsPath
                    zip.putNextEntry(ZipEntry(FILES_PREFIX + path).apply { time = file.lastModified() })
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }

    /** Whether [file] is a zip (a backup with the mod's data) rather than a plain .json backup. */
    fun isZip(file: File): Boolean = try {
        file.inputStream().use { val b = ByteArray(2); it.read(b) == 2 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte() }
    } catch (_: Exception) {
        false
    }

    /** The backup JSON in a zip backup; null when it has none. */
    fun readJson(file: File): String? = try {
        ZipFile(file).use { zip ->
            zip.getEntry(JSON_ENTRY)?.let { entry -> zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) } }
        }
    } catch (e: Exception) {
        DebugLogger.w(TAG, "Not a readable zip: ${e.javaClass.simpleName}")
        null
    }

    /**
     * Restores the mod's data from a zip backup: each folder it holds replaces the app's, its settings are written
     * over the app's. Server ids in names and keys become this device's ([serverIds]: backup id to id here, for
     * servers that were already here under another id). True when anything was restored.
     */
    fun restore(context: Context, file: File, serverIds: Map<String, String>): Boolean {
        val renames = serverIds.filter { (from, to) -> from != to && from.isNotEmpty() }
        fun remap(text: String) = renames.entries.fold(text) { acc, (from, to) -> acc.replace(from, to) }
        var restored = false
        try {
            ZipFile(file).use { zip ->
                val entries = zip.entries().toList().filter { !it.isDirectory && it.name.startsWith(FILES_PREFIX) }
                val root = context.filesDir
                val rootPath = root.canonicalPath + File.separator
                // The folders the backup holds are replaced whole
                val dirs = entries.map { it.name.removePrefix(FILES_PREFIX).substringBefore('/') }.toSet().filter { it in DIRS }
                for (dir in dirs) File(root, dir).deleteRecursively()
                for (entry in entries) {
                    val path = remap(entry.name.removePrefix(FILES_PREFIX))
                    if (path.substringBefore('/') !in DIRS) continue
                    val target = File(root, path)
                    // Nothing written outside the app's folders, whatever the zip says
                    if (!target.canonicalPath.startsWith(rootPath)) continue
                    target.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input -> target.outputStream().use { input.copyTo(it) } }
                    if (entry.time > 0) target.setLastModified(entry.time)
                    restored = true
                }
                zip.getEntry(PREFS_ENTRY)?.let { entry ->
                    val json = JSONObject(zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) })
                    if (writePrefs(context, json, ::remap)) restored = true
                }
            }
        } catch (e: Exception) {
            DebugLogger.e(TAG, "Mod data not restored: ${e.javaClass.simpleName}")
        }
        return restored
    }

    private fun readPrefs(context: Context): JSONObject = JSONObject().apply {
        for (name in PREFS) {
            val values = JSONObject()
            context.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (key, value) ->
                val typed = when (value) {
                    is String -> JSONObject().put("t", "s").put("v", value)
                    is Boolean -> JSONObject().put("t", "b").put("v", value)
                    is Int -> JSONObject().put("t", "i").put("v", value)
                    is Long -> JSONObject().put("t", "l").put("v", value)
                    is Float -> JSONObject().put("t", "f").put("v", value.toDouble())
                    is Set<*> -> JSONObject().put("t", "ss").put("v", JSONArray(value.filterIsInstance<String>()))
                    else -> null
                }
                typed?.let { values.put(key, it) }
            }
            if (values.length() > 0) put(name, values)
        }
    }

    private fun writePrefs(context: Context, json: JSONObject, remap: (String) -> String): Boolean {
        var any = false
        for (name in PREFS) {
            val values = json.optJSONObject(name) ?: continue
            val editor = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
            values.keys().forEach { key ->
                val o = values.optJSONObject(key) ?: return@forEach
                val k = remap(key)
                when (o.optString("t")) {
                    "s" -> editor.putString(k, o.optString("v"))
                    "b" -> editor.putBoolean(k, o.optBoolean("v"))
                    "i" -> editor.putInt(k, o.optInt("v"))
                    "l" -> editor.putLong(k, o.optLong("v"))
                    "f" -> editor.putFloat(k, o.optDouble("v").toFloat())
                    "ss" -> o.optJSONArray("v")?.let { a -> editor.putStringSet(k, (0 until a.length()).map { a.optString(it) }.toSet()) }
                    else -> return@forEach
                }
                any = true
            }
            editor.commit()
        }
        return any
    }
}

package sh.hnet.comfychair.storage

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import sh.hnet.comfychair.ComfyUIClient
import sh.hnet.comfychair.util.Narrator
import sh.hnet.comfychair.util.ClipChecker
import sh.hnet.comfychair.util.PhotoReader
import sh.hnet.comfychair.util.PreviewMaker
import sh.hnet.comfychair.util.AngleMaker
import sh.hnet.comfychair.util.PictureTester
import sh.hnet.comfychair.util.WallMaker
import sh.hnet.comfychair.util.PromptHelper
import sh.hnet.comfychair.util.SceneWriter
import org.json.JSONObject
import sh.hnet.comfychair.util.DebugLogger
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import sh.hnet.comfychair.util.FilmClock
import sh.hnet.comfychair.util.SillyTavern
import sh.hnet.comfychair.util.Tonight

/**
 * The mod's own data in a backup: People (with their photos), films (with their clips), the H3 references and saved
 * sets of Still and Video (with the cards on their boards), the library's cards, the watched videos and the notes on
 * them, the gallery's prompts and favourites and its remembered items, and the mod's settings. A
 * backup is a .zip holding the usual backup JSON as [JSON_ENTRY] and these files beside it; a plain .json backup (from
 * before, or from the original app) still restores, without them.
 *
 * A small backup keeps the pictures and clips on the ComfyUI server instead: each is uploaded once to the input
 * folder's [SUBFOLDER], named by its content (cb_<hash>), and the backup only lists them. Restoring fetches them back
 * from the server and checks each against its name; what the server no longer has is reported. A file that couldn't
 * be uploaded goes into the backup itself.
 */
object ModBackup {
    private const val TAG = "ModBackup"

    /** The backup JSON, as a .json backup holds it. */
    const val JSON_ENTRY = "backup.json"
    private const val PREFS_ENTRY = "mod/prefs.json"
    private const val FILES_PREFIX = "mod/files/"
    private const val REMOTE_ENTRY = "mod/remote.json"
    private const val SUBFOLDER = "comfychair_backup"
    private const val PREFIX = "cb"
    // Files of a restored small backup still to fetch from the server (path, name)
    private const val PENDING = "backup_pending.json"
    // Paths the server no longer had, to report once the app has started again
    private const val MISSING = "backup_missing.json"

    /** Folders of the app's files kept whole. */
    private val DIRS = listOf(
        "people", "films", "gallery_index", "kept_gallery",
        "r2v_references", "r2v_references_sets", "h3_still_references", "h3_still_references_sets",
        // The library's cards, and the watched videos with their notes
        CardLibrary.DIR, WatchStorage.DIR,
        // The scenes written out in full, and whether they are
        SceneWriter.DIR,
        // The photo buttons and the pictures beside them
        PhotoReader.DIR,
        // The storyboards with their clips, and the pictures beside their cards
        StoryboardStorage.DIR, StoryboardStorage.REFERENCES_DIR,
        // The stories, who plays in them and the films of them
        StoryStorage.DIR,
        // The adventures, every way taken through them
        AdventureStorage.DIR,
        // Those to be made at night
        Tonight.DIR,
        // What was found in the clips
        ClipChecker.DIR,
        // The tiny previews, and the clips made from them
        PreviewMaker.DIR,
        // The walls of pictures
        WallMaker.DIR,
        // The LoRAs tested with pictures
        PictureTester.DIR,
        // The clips that go from angle to angle, and which pictures came out of them
        AngleMaker.DIR,
        // The films' titles, credits and music
        FinishStorage.DIR
    )

    /** Preferences kept whole: the H3 screens' (references in use, modes), llama-swap's addresses, LoRA notes and more. */
    private val PREFS = listOf(
        "ReferenceToVideoFragmentPrefs", "H3StillPrefs", "StoryboardPrefs", "ServerStatusPrefs",
        // LoRA notes, the prompt history and compositions, and every app setting (some only the mod has)
        // (and where the narrator's voices are)
        Narrator.PREFS, LoraNotes.PREFS, "PromptHistoryPrefs", "PromptCompositionPrefs", "AppSettings", "OptionsSheetSections",
        SillyTavern.PREFS,
        // How long clips take, to say how long a film still will
        FilmClock.PREFS,
        // The words LoRAs listen for, and what they're made for
        LoraDetails.PREFS,
        // The idea for clips, and what each model is said to be
        PromptHelper.PREFS
    )

    /**
     * Writes a backup to [out]: [json] and the mod's files and settings. With [client] (a small backup), pictures and
     * clips are kept on its server and only listed.
     */
    suspend fun write(context: Context, out: OutputStream, json: String, client: ComfyUIClient? = null) {
        val remote = JSONArray()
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
                for (file in folder.walkTopDown().filter { it.isFile }.toList()) {
                    val path = file.relativeTo(root).invariantSeparatorsPath
                    // The lists (JSON) always go in the file: they're small, and say what the media are
                    val name = if (client != null && file.extension.lowercase() != "json") keepOnServer(client, file) else null
                    if (name != null) {
                        remote.put(JSONObject().put("path", path).put("name", name))
                        continue
                    }
                    zip.putNextEntry(ZipEntry(FILES_PREFIX + path).apply { time = file.lastModified() })
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            if (remote.length() > 0) {
                zip.putNextEntry(ZipEntry(REMOTE_ENTRY))
                zip.write(remote.toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
    }

    /** [file] in the server's input folder, named by its content (not sent again if it's there); null when it failed. */
    private suspend fun keepOnServer(client: ComfyUIClient, file: File): String? {
        val bytes = try { file.readBytes() } catch (_: Exception) { return null } catch (_: OutOfMemoryError) { return null }
        val name = sh.hnet.comfychair.util.UuidUtils.contentUploadFilename(PREFIX, bytes, file.extension.lowercase().ifEmpty { "bin" })
        return withContext(Dispatchers.IO) {
            suspendCoroutine { continuation ->
                client.uploadImage(bytes, name, subfolder = SUBFOLDER, mimeType = "application/octet-stream", reuseExisting = true) { ok, _, _, _ ->
                    continuation.resume(if (ok) name else null)
                }
            }
        }
    }

    /** Whether a restored small backup still has files to fetch from the server. */
    fun hasPending(context: Context): Boolean = File(context.filesDir, PENDING).exists()

    /**
     * Fetches the files of a restored small backup from [client]'s server, each checked against its content name.
     * Returns how many came back and the paths of those that didn't; nothing is tried again after this.
     */
    suspend fun fetchPending(context: Context, client: ComfyUIClient): Pair<Int, List<String>> = withContext(Dispatchers.IO) {
        val pending = File(context.filesDir, PENDING)
        val list = try { JSONArray(pending.readText()) } catch (_: Exception) { JSONArray() }
        pending.delete()
        val root = context.filesDir
        val rootPath = root.canonicalPath + File.separator
        var fetched = 0
        val missing = mutableListOf<String>()
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            val path = o.optString("path")
            val name = o.optString("name")
            val target = File(root, path)
            if (path.isEmpty() || name.isEmpty() || !target.canonicalPath.startsWith(rootPath)) continue
            val bytes = suspendCoroutine { continuation ->
                client.fetchRawBytes(name, SUBFOLDER, "input") { data, _ -> continuation.resume(data) }
            }
            val extension = name.substringAfterLast('.', "bin")
            if (bytes != null && sh.hnet.comfychair.util.UuidUtils.contentUploadFilename(PREFIX, bytes, extension) == name) {
                target.parentFile?.mkdirs()
                target.writeBytes(bytes)
                fetched++
            } else {
                missing += path
            }
        }
        if (missing.isNotEmpty()) File(root, MISSING).writeText(JSONArray(missing).toString())
        fetched to missing
    }

    /** The paths a fetch couldn't bring back, once: the list is gone after this. */
    fun takeMissing(context: Context): List<String> {
        val file = File(context.filesDir, MISSING)
        if (!file.exists()) return emptyList()
        val list = try { JSONArray(file.readText()).let { a -> (0 until a.length()).map { a.optString(it) } } } catch (_: Exception) { emptyList() }
        file.delete()
        return list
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
                val remoteDirs = zip.getEntry(REMOTE_ENTRY)?.let { entry ->
                    val list = JSONArray(zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) })
                    (0 until list.length()).mapNotNull { list.optJSONObject(it)?.optString("path")?.substringBefore('/') }
                }.orEmpty()
                val dirs = (entries.map { it.name.removePrefix(FILES_PREFIX).substringBefore('/') } + remoteDirs).toSet().filter { it in DIRS }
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
                // A small backup's pictures and clips: fetched from the server once connected
                zip.getEntry(REMOTE_ENTRY)?.let { entry ->
                    val list = JSONArray(zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) })
                    val pending = JSONArray()
                    for (i in 0 until list.length()) {
                        val o = list.optJSONObject(i) ?: continue
                        val path = remap(o.optString("path"))
                        if (path.substringBefore('/') !in DIRS) continue
                        pending.put(JSONObject().put("path", path).put("name", o.optString("name")))
                    }
                    if (pending.length() > 0) {
                        File(root, PENDING).writeText(pending.toString())
                        restored = true
                    }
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

package sh.hnet.comfychair.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import sh.hnet.comfychair.R
import sh.hnet.comfychair.util.DebugLogger

/**
 * Updates of the modded build from its GitHub releases: the newest release's build number (its tag, build-N) is
 * compared with this build's, and its APK is downloaded and handed to the system installer, which asks the user.
 */
object AppUpdater {
    private const val TAG = "AppUpdater"
    private const val PREFS = "AppUpdaterPrefs"
    private const val KEY_SKIPPED = "skipped_build"

    /** A newer build: its number, the APK's address and the release notes. */
    data class Update(val build: Int, val apkUrl: String, val notes: String)

    fun currentBuild(context: Context): Int = context.resources.getInteger(R.integer.mod_build_number)

    /** The newest release when it's newer than this build and not skipped; null otherwise or on any failure. */
    suspend fun check(context: Context, ignoreSkipped: Boolean = false): Update? = withContext(Dispatchers.IO) {
        val current = currentBuild(context)
        if (current <= 0) return@withContext null
        try {
            val repo = context.getString(R.string.mod_update_repo)
            val connection = (URL("https://api.github.com/repos/$repo/releases/latest").openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
            }
            val body = try {
                if (connection.responseCode != 200) return@withContext null
                connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
            val release = JSONObject(body)
            val build = Regex("\\d+").find(release.optString("tag_name"))?.value?.toIntOrNull() ?: return@withContext null
            if (build <= current) return@withContext null
            if (!ignoreSkipped && skipped(context) == build) return@withContext null
            val assets = release.optJSONArray("assets") ?: return@withContext null
            val apk = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }
                // The build under a borrowed app id (for the phone's video enhancer) updates from its own APK
                .map { it.optString("name") to it }
                .let { named ->
                    val apks = named.filter { (name, _) -> name.endsWith(".apk") }
                    // Each install updates from the APK with its own app id
                    val label = when (context.packageName) {
                        MOD_PACKAGE -> null
                        "com.amazon.avod.thirdpartyclient" -> "-PrimeVideo-id-"
                        "com.netflix.mediaclient" -> "-Netflix-id-"
                        else -> "-enhanced"
                    }
                    if (label == null) apks.firstOrNull { (name, _) -> !name.endsWith("-enhanced.apk") }
                    else apks.firstOrNull { (name, _) -> name.contains(label) && name.endsWith("-enhanced.apk") }
                }
                ?.second
                ?.optString("browser_download_url")
                ?.takeIf { it.isNotEmpty() }
                ?: return@withContext null
            Update(build, apk, release.optString("body"))
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Update check failed: ${e.javaClass.simpleName}")
            null
        }
    }

    private const val MOD_PACKAGE = "sh.hnet.comfychair.mod"

    fun skip(context: Context, build: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_SKIPPED, build).apply()
    }

    private fun skipped(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_SKIPPED, 0)

    /** Download the APK to the cache, reporting progress (0..1, or -1 when the size is unknown); null on failure. */
    suspend fun download(context: Context, update: Update, onProgress: (Float) -> Unit): File? = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "ComfyChair-build-${update.build}.apk")
        try {
            var url = URL(update.apkUrl)
            var opened: HttpURLConnection? = null
            // GitHub sends release assets from another host: redirects are followed by hand, so none is missed
            for (attempt in 0..5) {
                val candidate = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    instanceFollowRedirects = false
                }
                val code = candidate.responseCode
                if (code in 300..399) {
                    val location = candidate.getHeaderField("Location")
                    candidate.disconnect()
                    if (location == null) break
                    url = URL(url, location)
                    continue
                }
                if (code == 200) opened = candidate else candidate.disconnect()
                break
            }
            val connection = opened ?: return@withContext null
            val total = connection.contentLengthLong
            connection.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        onProgress(if (total > 0) done.toFloat() / total else -1f)
                    }
                }
            }
            connection.disconnect()
            file
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Update download failed: ${e.javaClass.simpleName}")
            file.delete()
            null
        }
    }

    /** Whether the user has let this app install apps (asked once, in the system settings). */
    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    /** The system settings page where the user lets this app install apps. */
    fun openInstallPermission(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** Hand the APK to the system installer, which asks the user to confirm. */
    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

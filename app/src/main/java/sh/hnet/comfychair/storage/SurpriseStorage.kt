package sh.hnet.comfychair.storage

import android.content.Context
import java.io.File
import sh.hnet.comfychair.model.Surprise
import sh.hnet.comfychair.util.DebugLogger

/** What was last ticked in Surprise me, kept beside the library's cards (and so in the backups with them). */
object SurpriseStorage {
    private const val FILE = "surprise.json"

    private fun file(context: Context) = File(File(context.filesDir, CardLibrary.DIR).apply { mkdirs() }, FILE)

    fun load(context: Context): Surprise = Surprise.fromJson(file(context).takeIf { it.exists() }?.let { runCatching { it.readText() }.getOrNull() })

    fun save(context: Context, choice: Surprise) {
        try {
            file(context).writeText(choice.toJson().toString())
        } catch (e: Exception) {
            DebugLogger.w("SurpriseStorage", "Choices not saved: ${e.javaClass.simpleName}")
        }
    }
}

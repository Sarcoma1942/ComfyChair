package sh.hnet.comfychair.storage

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import sh.hnet.comfychair.model.Loras

/**
 * The owner's own notes on LoRAs (what one really does, its trigger words), as their file names often don't say.
 * Kept by file name without its folder, so a note stays with a LoRA moved to another folder or seen on another server.
 */
object LoraNotes {
    const val PREFS = "LoraNotes"
    private val notes = MutableStateFlow<Map<String, String>?>(null)

    fun key(loraName: String): String = Loras.key(loraName)

    private fun load(context: Context): Map<String, String> = notes.value ?: context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE).all
        .mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()
        .also { loaded -> notes.compareAndSet(null, loaded) }

    fun set(context: Context, loraName: String, note: String) {
        load(context)
        val k = key(loraName)
        val text = note.trim()
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (text.isEmpty()) remove(k) else putString(k, text)
        }.apply()
        notes.update { current -> (current ?: emptyMap()).let { if (text.isEmpty()) it - k else it + (k to text) } }
    }

    /** Every note, by [key]; updated as notes are changed. */
    @Composable
    fun remember(): Map<String, String> {
        val context = LocalContext.current
        load(context)
        val current by notes.collectAsState()
        return current.orEmpty()
    }
}

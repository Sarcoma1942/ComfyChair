package sh.hnet.comfychair.storage

import android.content.Context
import android.net.Uri
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import sh.hnet.comfychair.ComfyUIClient
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.LoraFor
import sh.hnet.comfychair.model.LoraSelection
import sh.hnet.comfychair.model.Loras

/**
 * What's known about each LoRA besides its note ([LoraNotes]), by its file's name too.
 *
 * @param words What it listens for: they go into the prompt with it
 * @param chosen What the user says it's made for
 * @param found What its file says it's made for; null until it's been looked at
 * @param strength What it was last used at
 * @param tags When a prompt has one of these it's offered, see [Loras.tags]
 */
data class LoraDetail(val words: String = "", val chosen: LoraFor? = null, val found: LoraFor? = null, val strength: Float = LoraSelection.DEFAULT_STRENGTH, val tags: String = "") {
    fun toJson(): JSONObject = JSONObject().put("words", words).put("strength", strength.toDouble()).put("tags", tags).apply {
        chosen?.let { put("for", it.name) }
        found?.let { put("found", it.name) }
    }

    companion object {
        fun fromJson(text: String): LoraDetail? = runCatching {
            val o = JSONObject(text)
            LoraDetail(o.optString("words"), LoraFor.of(o.optString("for")), LoraFor.of(o.optString("found")), o.optDouble("strength", 1.0).toFloat(), o.optString("tags"))
        }.getOrNull()
    }
}

object LoraDetails {
    const val PREFS = "LoraDetails"
    private lateinit var app: Context
    private val _all = MutableStateFlow<Map<String, LoraDetail>>(emptyMap())
    /** By [Loras.key] */
    val all: StateFlow<Map<String, LoraDetail>> = _all.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Asked about since the app started */
    private val asked = Collections.synchronizedSet(HashSet<String>())

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        _all.value = prefs().all.mapNotNull { (key, text) -> (text as? String)?.let(LoraDetail::fromJson)?.let { key to it } }.toMap()
    }

    private fun prefs() = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun of(name: String): LoraDetail = _all.value[Loras.key(name)] ?: LoraDetail()

    @Synchronized
    fun change(name: String, edit: (LoraDetail) -> LoraDetail) {
        val key = Loras.key(name)
        val new = edit(of(name))
        if (new == of(name)) return
        prefs().edit().putString(key, new.toJson().toString()).apply()
        _all.update { it + (key to new) }
    }

    /** Where LoRAs for [wanted] were last picked from. No LoRA has a name like the one this is kept by. */
    fun folder(wanted: LoraFor): String = prefs().getString("folder/${wanted.name}", null).orEmpty()

    fun setFolder(wanted: LoraFor, path: String) = prefs().edit().putString("folder/${wanted.name}", path).apply()

    /** Whether different LoRAs are each tested at several strengths. Kept like the folders. */
    var testsEach: Boolean
        get() = prefs().getBoolean("test/each", false)
        set(value) = prefs().edit().putBoolean("test/each", value).apply()

    /** The strengths LoRAs were last tested at. */
    var testStrengths: List<Float>
        get() = prefs().getString("test/strengths", null).orEmpty().split(' ').mapNotNull { it.toFloatOrNull() }.filter { it in Loras.STRENGTHS }.ifEmpty { Loras.FIRST_STRENGTHS }
        set(value) = prefs().edit().putString("test/strengths", value.joinToString(" ")).apply()

    /** What [name] is made for: as the user says, else by its name, else by what its file says. */
    fun madeFor(name: String, all: Map<String, LoraDetail> = _all.value): LoraFor {
        val detail = all[Loras.key(name)]
        // The folder may say it too
        return detail?.chosen ?: Loras.guess(name).takeIf { it != LoraFor.UNCLEAR } ?: detail?.found ?: LoraFor.UNCLEAR
    }

    /** Has a look at the files of those [names] that don't say what they're for, once each. A server that can't tell is no matter. */
    fun look(names: List<String>) {
        val client = ConnectionManager.clientOrNull ?: return
        val unclear = names.filter { madeFor(it) == LoraFor.UNCLEAR && of(it).found == null && asked.add(it) }
        if (unclear.isEmpty()) return
        scope.launch {
            for (name in unclear) {
                when (val answer = client.getText("/view_metadata/loras?filename=" + Uri.encode(name), 1024L * 1024)) {
                    is ComfyUIClient.TextResult.Ok -> {
                        val found = runCatching {
                            val o = JSONObject(answer.text)
                            Loras.guess(o.keys().asSequence().associateWith { o.optString(it) })
                        }.getOrDefault(LoraFor.UNCLEAR)
                        change(name) { it.copy(found = found) }
                    }
                    // Nothing's written in it
                    is ComfyUIClient.TextResult.HttpError -> Unit
                    // Too much is written in it to read
                    is ComfyUIClient.TextResult.TooLarge -> Unit
                    is ComfyUIClient.TextResult.Failed -> {
                        // Another time
                        asked.removeAll(unclear.toSet())
                        return@launch
                    }
                }
            }
        }
    }
}

package sh.hnet.comfychair.util

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import sh.hnet.comfychair.model.PromptHelp
import sh.hnet.comfychair.model.PromptKind
import sh.hnet.comfychair.model.PromptSections
import sh.hnet.comfychair.ui.components.config.CommonGenerationState

/**
 * An idea for tiny clips, made in place of the cards on Create.
 *
 * @param on It's used, not the cards
 * @param people The people on Create are in it
 * @param basis What was said of those people when it was last written out
 * @param tags The tags their pictures had then, by their ids
 */
data class ClipIdea(
    val on: Boolean = false,
    val text: String = "",
    val people: Boolean = true,
    val basis: String? = null,
    val tags: Map<String, List<String>> = emptyMap()
) {
    /** It's a whole prompt, in sections, no longer a rough idea */
    val isWritten: Boolean get() = PromptSections.isSectioned(text)

    fun toJson(): JSONObject = JSONObject().put("on", on).put("text", text).put("people", people).put("tags", tagsJson(tags)).apply { basis?.let { put("basis", it) } }

    companion object {
        fun fromJson(o: JSONObject) = ClipIdea(o.optBoolean("on"), o.optString("text"), o.optBoolean("people", true), if (o.has("basis")) o.optString("basis") else null, tagsOf(o.optJSONObject("tags")))

        fun tagsJson(tags: Map<String, List<String>>): JSONObject = JSONObject().apply { tags.forEach { (id, list) -> put(id, JSONArray(list)) } }

        fun tagsOf(o: JSONObject?): Map<String, List<String>> = o?.keys()?.asSequence()?.associateWith { id ->
            o.optJSONArray(id)?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        }.orEmpty()
    }
}

/** The user's own words and what was made of them, to go from one to the other. */
data class Versions(val mine: PromptHelp.Answer, val written: PromptHelp.Answer)

/** Helps with prompts wherever pictures and tiny clips are tried out: rough ideas are written out the way the model that makes them wants it. */
object PromptHelper {
    const val PREFS = "PromptHelper"
    /** What the jobs in [TextWriter] are called */
    const val PICTURE = "idea:picture"
    const val CLIP = "idea:clip"

    private lateinit var app: Context
    private val _kinds = MutableStateFlow<Map<String, PromptKind>>(emptyMap())
    /** What the user says a model is, by its file */
    val kinds: StateFlow<Map<String, PromptKind>> = _kinds.asStateFlow()
    private val _versions = MutableStateFlow<Map<String, Versions>>(emptyMap())
    /** By [PICTURE] and [CLIP] */
    val versions: StateFlow<Map<String, Versions>> = _versions.asStateFlow()
    private val _idea = MutableStateFlow(ClipIdea())
    val idea: StateFlow<ClipIdea> = _idea.asStateFlow()

    private fun prefs() = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        TextWriter.ensureLoaded(app)
        val all = prefs().all
        _kinds.value = all.mapNotNull { (key, value) -> if (key.startsWith("kind/")) PromptKind.of(value as? String)?.let { key.removePrefix("kind/") to it } else null }.toMap()
        _versions.value = listOf(PICTURE, CLIP).mapNotNull { key ->
            runCatching {
                val o = JSONObject(prefs().getString("versions/$key", null) ?: return@mapNotNull null)
                key to Versions(PromptHelp.Answer(o.optString("mine"), o.optString("mineNot")), PromptHelp.Answer(o.optString("written"), o.optString("writtenNot")))
            }.getOrNull()
        }.toMap()
        runCatching { prefs().getString("idea", null)?.let { _idea.value = ClipIdea.fromJson(JSONObject(it)) } }
    }

    private fun fileOf(state: CommonGenerationState): String = state.selectedCheckpoint.ifBlank { state.selectedUnet }.ifBlank { state.selectedWorkflow }

    /** How the model of [state] wants to be told; null when that isn't known. */
    fun kindOf(state: CommonGenerationState): PromptKind? = _kinds.value[fileOf(state)] ?: PromptKind.guess(state.selectedCheckpoint, state.selectedUnet, state.selectedWorkflow)

    fun setKind(state: CommonGenerationState, kind: PromptKind) {
        _kinds.value += fileOf(state) to kind
        prefs().edit().putString("kind/${fileOf(state)}", kind.name).apply()
    }

    fun changeIdea(edit: (ClipIdea) -> ClipIdea) {
        val new = edit(_idea.value)
        if (new == _idea.value) return
        _idea.value = new
        prefs().edit().putString("idea", new.toJson().toString()).apply()
    }

    fun keep(key: String, versions: Versions) {
        _versions.value += key to versions
        val o = JSONObject().put("mine", versions.mine.prompt).put("mineNot", versions.mine.negative).put("written", versions.written.prompt).put("writtenNot", versions.written.negative)
        prefs().edit().putString("versions/$key", o.toString()).apply()
    }
}

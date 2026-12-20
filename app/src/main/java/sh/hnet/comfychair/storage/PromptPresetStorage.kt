package sh.hnet.comfychair.storage

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import sh.hnet.comfychair.model.PromptBrick
import sh.hnet.comfychair.model.PromptComposition
import sh.hnet.comfychair.model.PromptPreset
import sh.hnet.comfychair.model.ScreenType

/**
 * Storage for prompt presets using SharedPreferences.
 * Each screen type has its own separate preset library.
 */
class PromptPresetStorage(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // Written as the prompt is typed: apart from the library, so a keystroke doesn't rewrite it
    private val compositionPrefs = context.getSharedPreferences(COMPOSITIONS_PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        const val PREFS_NAME = "PromptPresetPrefs"
        private const val COMPOSITIONS_PREFS_NAME = "PromptCompositionPrefs"
        private const val KEY_PRESETS_JSON = "presets_json"
        private const val KEY_COMPOSITIONS_PREFIX = "compositions_"
        const val MAX_FAVORITES_PER_SCREEN = 8
        private const val LIBRARY_FORMAT = "comfychair-prompt-library"

        private val _changes = MutableStateFlow(0)

        /** Bumped on every write, wherever it comes from (e.g. saving a prompt from a result's details), so open screens refresh. */
        val changes: StateFlow<Int> = _changes.asStateFlow()

        /** For writes that bypass this class (a backup restore writes the preferences directly). */
        fun notifyChanged() = _changes.update { it + 1 }
    }

    /**
     * Get all presets across all screen types.
     */
    fun getPresets(): List<PromptPreset> {
        val json = prefs.getString(KEY_PRESETS_JSON, null) ?: return emptyList()
        return try {
            val array = JSONArray(json)
            (0 until array.length()).mapNotNull { i ->
                PromptPreset.fromJson(array.getJSONObject(i))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Get presets for a specific screen type.
     */
    fun getPresetsForScreen(screenType: ScreenType): List<PromptPreset> {
        return getPresets()
            .filter { it.screenType == screenType }
            .sortedByDescending { it.createdAt }
    }

    /**
     * Get favorite presets for a specific screen type.
     * Returns at most MAX_FAVORITES_PER_SCREEN presets, sorted by creation date (newest first).
     */
    fun getFavoritesForScreen(screenType: ScreenType): List<PromptPreset> {
        return getPresetsForScreen(screenType)
            .filter { it.isFavorite }
            .take(MAX_FAVORITES_PER_SCREEN)
    }

    /**
     * Get all unique tags used by presets for a specific screen type.
     * Tags are derived dynamically from existing presets.
     */
    fun getTagsForScreen(screenType: ScreenType): Set<String> {
        return getPresetsForScreen(screenType)
            .flatMap { it.tags }
            .toSet()
    }

    /**
     * Save all presets to storage.
     */
    private fun savePresets(presets: List<PromptPreset>) {
        val array = JSONArray()
        presets.forEach { array.put(it.toJson()) }
        prefs.edit().putString(KEY_PRESETS_JSON, array.toString()).apply()
        _changes.update { it + 1 }
    }

    /**
     * The example prompts of each MiniMax H3 section (PromptSections.EXAMPLES), tagged with their section, added once to
     * [screenType]'s library (names it already has are skipped). Listed in their order, after the user's own.
     */
    fun addExamplesOnce(screenType: ScreenType) {
        val key = "examples_added_${screenType.name}"
        if (prefs.getBoolean(key, false)) return
        val presets = getPresets().toMutableList()
        val taken = presets.filter { it.screenType == screenType }.mapTo(HashSet()) { it.name.lowercase() }
        // Older than anything saved since, in the examples' order (the library lists newest first)
        val base = System.currentTimeMillis() - 1000L * 60 * 60 * 24 * 365
        sh.hnet.comfychair.model.PromptSections.EXAMPLES.forEachIndexed { i, (name, section, text) ->
            if (name.lowercase() in taken) return@forEachIndexed
            presets += PromptPreset(
                id = sh.hnet.comfychair.util.UuidUtils.generateRandomId(),
                screenType = screenType,
                name = name,
                prompt = text,
                tags = listOf(section),
                isFavorite = false,
                createdAt = base - i
            )
        }
        prefs.edit().putBoolean(key, true).apply()
        savePresets(presets)
    }

    /**
     * Add a new preset.
     */
    fun addPreset(preset: PromptPreset) {
        val presets = getPresets().toMutableList()
        presets.add(preset)
        savePresets(presets)
    }

    /**
     * Update an existing preset.
     */
    fun updatePreset(preset: PromptPreset) {
        val presets = getPresets().map {
            if (it.id == preset.id) preset else it
        }
        savePresets(presets)
    }

    /**
     * Delete a preset by ID.
     */
    fun deletePreset(presetId: String) {
        val presets = getPresets().filter { it.id != presetId }
        savePresets(presets)
    }

    /**
     * Clear all presets from storage.
     * Called when user resets all prompts and library from App Settings.
     */
    fun clearAll() {
        prefs.edit().remove(KEY_PRESETS_JSON).apply()
        compositionPrefs.edit { clear() }
        _changes.update { it + 1 }
    }

    /**
     * Get a preset by ID.
     */
    fun getPreset(presetId: String): PromptPreset? {
        return getPresets().find { it.id == presetId }
    }

    /**
     * Toggle the favorite status of a preset.
     * Returns true if successful, false if max favorites reached when trying to favorite.
     */
    fun toggleFavorite(presetId: String): Boolean {
        val preset = getPreset(presetId) ?: return false

        // If unfavoriting, always allow
        if (preset.isFavorite) {
            updatePreset(preset.copy(isFavorite = false))
            return true
        }

        // If favoriting, check max limit
        val currentFavorites = getFavoritesForScreen(preset.screenType)
        if (currentFavorites.size >= MAX_FAVORITES_PER_SCREEN) {
            return false // Max favorites reached
        }

        updatePreset(preset.copy(isFavorite = true))
        return true
    }

    /**
     * Check if a preset name is already taken for a screen type.
     * Optionally exclude a specific preset ID (for editing).
     */
    fun isNameTaken(name: String, screenType: ScreenType, excludeId: String? = null): Boolean {
        return getPresetsForScreen(screenType).any {
            it.name.equals(name, ignoreCase = true) &&
                (excludeId == null || it.id != excludeId)
        }
    }

    /** The whole library (every screen's prompts) as a file's text, to move it to another device or keep it. */
    fun exportJson(): String {
        val presets = JSONArray()
        getPresets().forEach { presets.put(it.toJson()) }
        return JSONObject()
            .put("format", LIBRARY_FORMAT)
            .put("version", 1)
            .put("presets", presets)
            .toString(2)
    }

    /**
     * Prompts from [exportJson]'s text added to the library; one with an ID already there replaces it. Returns how many
     * were read, or -1 when the text isn't a prompt library.
     */
    fun importJson(text: String): Int {
        val presets = try {
            JSONObject(text).optJSONArray("presets")
        } catch (_: Exception) {
            null
        } ?: return -1
        val read = (0 until presets.length()).mapNotNull { i -> presets.optJSONObject(i)?.let { PromptPreset.fromJson(it) } }
        if (read.isEmpty()) return 0
        val ids = read.map { it.id }.toSet()
        savePresets(getPresets().filterNot { it.id in ids } + read)
        return read.size
    }

    /**
     * Count favorites for a screen type.
     */
    fun getFavoriteCount(screenType: ScreenType): Int {
        return getPresetsForScreen(screenType).count { it.isFavorite }
    }

    /**
     * The prompts of [screenType] with templates applied ([PromptComposition]), the most recent first: a prompt restored
     * after a restart gets its templates back while its text is theirs. Not in the backup, and no [changes]: they only
     * explain prompts, which are stored plain.
     */
    fun getCompositions(screenType: ScreenType): List<PromptComposition> {
        val json = compositionPrefs.getString(KEY_COMPOSITIONS_PREFIX + screenType.name, null) ?: return emptyList()
        return try {
            val array = JSONArray(json)
            (0 until array.length()).mapNotNull { i ->
                val item = array.getJSONObject(i)
                val bricks = item.optJSONArray("bricks") ?: return@mapNotNull null
                PromptComposition(
                    original = item.optString("original", ""),
                    bricks = (0 until bricks.length()).map { b ->
                        val brick = bricks.getJSONObject(b)
                        PromptBrick(brick.optString("presetId"), brick.optString("text"))
                    }
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveCompositions(screenType: ScreenType, compositions: List<PromptComposition>) {
        val array = JSONArray()
        compositions.forEach { composition ->
            array.put(JSONObject().apply {
                put("original", composition.original)
                put("bricks", JSONArray().apply {
                    composition.bricks.forEach { put(JSONObject().put("presetId", it.presetId).put("text", it.text)) }
                })
            })
        }
        compositionPrefs.edit { putString(KEY_COMPOSITIONS_PREFIX + screenType.name, array.toString()) }
    }
}

package sh.hnet.comfychair.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * A picture of a test, by a job of its own. It's on its way until it has a [file] or an [error].
 *
 * @param source Which of the test's ways to make one it's made in
 * @param promptId Its job; null until that's sent
 * @param kept It's in the Gallery too
 * @param time When it was done
 */
data class TestPicture(
    val id: String,
    val source: Int,
    val seed: Long,
    val promptId: String? = null,
    val file: String? = null,
    val folder: String = "",
    val type: String = "output",
    val error: String? = null,
    val kept: Boolean = false,
    val time: Long = 0
) {
    val ready: Boolean get() = file != null
    val making: Boolean get() = file == null && error == null

    fun toJson(): JSONObject = JSONObject().put("id", id).put("source", source).put("seed", seed).put("job", promptId.orEmpty()).put("file", file.orEmpty())
        .put("folder", folder).put("type", type).put("error", error.orEmpty()).put("kept", kept).put("time", time)

    companion object {
        fun fromJson(o: JSONObject) = TestPicture(
            o.getString("id"), o.optInt("source"), o.optLong("seed"), o.optString("job").ifEmpty { null }, o.optString("file").ifEmpty { null },
            o.optString("folder"), o.optString("type", "output"), o.optString("error").ifEmpty { null }, o.optBoolean("kept"), o.optLong("time")
        )
    }
}

/**
 * Pictures of one [prompt] that differ in their LoRAs only: a round has one of each of the [names], all with one seed.
 *
 * @param loras What's tested in each; null in the one without
 * @param always The LoRAs every one of them has
 */
data class PictureTest(
    val id: String,
    val title: String,
    val prompt: String,
    val names: List<String>,
    val loras: List<LoraSelection?>,
    val always: List<LoraSelection> = emptyList(),
    val pictures: List<TestPicture> = emptyList()
) {
    /** Another round, with [seed]. */
    fun round(seed: Long, newId: () -> String): List<TestPicture> = names.indices.map { TestPicture(newId(), it, seed) }

    fun nameOf(picture: TestPicture): String = names.getOrNull(picture.source).orEmpty()

    fun toJson(): JSONObject = JSONObject().put("id", id).put("title", title).put("prompt", prompt).put("names", JSONArray(names))
        .put("loras", JSONArray(loras.map { it?.let(::write) ?: JSONObject() })).put("always", JSONArray(always.map(::write)))
        .put("pictures", JSONArray(pictures.map { it.toJson() }))

    companion object {
        private fun write(lora: LoraSelection) = JSONObject().put("name", lora.name).put("strength", lora.strength.toDouble())
        private fun read(o: JSONObject): LoraSelection? = o.optString("name").ifEmpty { null }?.let { LoraSelection(it, o.optDouble("strength", 1.0).toFloat()) }
        private fun JSONArray?.objects(): List<JSONObject> = this?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty()

        fun fromJson(o: JSONObject): PictureTest {
            val names = o.getJSONArray("names")
            return PictureTest(
                o.getString("id"), o.optString("title"), o.optString("prompt"), (0 until names.length()).map { names.getString(it) },
                o.optJSONArray("loras").objects().map(::read), o.optJSONArray("always").objects().mapNotNull(::read),
                o.optJSONArray("pictures").objects().map(TestPicture::fromJson)
            )
        }
    }
}

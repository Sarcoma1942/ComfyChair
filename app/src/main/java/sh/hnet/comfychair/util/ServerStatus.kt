package sh.hnet.comfychair.util

import android.content.Context
import java.net.URLEncoder
import org.json.JSONObject
import sh.hnet.comfychair.ComfyUIClient
import sh.hnet.comfychair.connection.ConnectionManager

/**
 * What the server machine is doing: the models llama-swap has loaded (which can be unloaded one by one or all at
 * once) and the GPU memory ComfyUI reports. llama-swap answers on its own port of the same machine (5800 unless set
 * otherwise); asking ComfyUI for its memory wakes it when llama-swap has it asleep, so that is only done on request
 * or when ComfyUI is already loaded.
 */
object ServerStatus {
    private const val PREFS = "ServerStatusPrefs"
    private const val DEFAULT_PORT = 5800

    /** A model llama-swap is running. */
    data class LoadedModel(val id: String, val name: String, val state: String)

    /** The GPU as ComfyUI sees it. */
    data class Gpu(val name: String, val usedBytes: Long, val totalBytes: Long)

    data class Snapshot(
        /** Null: llama-swap didn't answer at [swapAddress]. */
        val models: List<LoadedModel>?,
        val swapAddress: String,
        /** Null: not asked (ComfyUI asleep) or no answer. */
        val gpu: Gpu?,
        val comfyAwake: Boolean
    )

    private fun key(): String = "swap_" + (ConnectionManager.currentServerId ?: "default")

    /** llama-swap's address for the current server: set by the user, else the server's host on port 5800. */
    fun swapAddress(context: Context, client: ComfyUIClient): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(), null)
            ?: "${client.protocol ?: "http"}://${client.host}:$DEFAULT_PORT"

    fun setSwapAddress(context: Context, address: String) {
        val clean = address.trim().trimEnd('/')
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (clean.isEmpty()) remove(key()) else putString(key(), if ("://" in clean) clean else "http://$clean")
        }.apply()
    }

    /** True when the model is ComfyUI's entry in llama-swap. */
    fun isComfy(model: LoadedModel): Boolean = model.id.contains("comfy", ignoreCase = true)

    suspend fun snapshot(context: Context, client: ComfyUIClient, wake: Boolean = false): Snapshot {
        val address = swapAddress(context, client)
        val models = when (val r = client.requestText("$address/running")) {
            is ComfyUIClient.TextResult.Ok -> try {
                val array = JSONObject(r.text).optJSONArray("running")
                (0 until (array?.length() ?: 0)).mapNotNull { i ->
                    val o = array!!.optJSONObject(i) ?: return@mapNotNull null
                    val id = o.optString("model").ifEmpty { return@mapNotNull null }
                    LoadedModel(id, o.optString("name").ifEmpty { id }, o.optString("state"))
                }
            } catch (_: Exception) {
                null
            }
            else -> null
        }
        // Without llama-swap's list, ComfyUI is taken as awake (it answers the app already)
        val comfyLoaded = models == null || models.any { isComfy(it) && it.state.equals("ready", ignoreCase = true) }
        val gpu = if (wake || comfyLoaded) gpu(client) else null
        return Snapshot(models, address, gpu, comfyAwake = gpu != null || (models != null && comfyLoaded))
    }

    private suspend fun gpu(client: ComfyUIClient): Gpu? {
        val r = client.getText("/system_stats", 256 * 1024) as? ComfyUIClient.TextResult.Ok ?: return null
        return try {
            val device = JSONObject(r.text).optJSONArray("devices")?.optJSONObject(0) ?: return null
            val total = device.optLong("vram_total")
            val free = device.optLong("vram_free")
            if (total <= 0) null else Gpu(device.optString("name").substringBefore(" : "), total - free, total)
        } catch (_: Exception) {
            null
        }
    }

    /** Unload one model ([modelId]) or, when null, everything llama-swap has loaded. */
    suspend fun unload(context: Context, client: ComfyUIClient, modelId: String?): Boolean {
        val address = swapAddress(context, client)
        return if (modelId == null) {
            client.requestText("$address/api/models/unload", postBody = "{}") is ComfyUIClient.TextResult.Ok ||
                client.requestText("$address/unload") is ComfyUIClient.TextResult.Ok
        } else {
            val id = URLEncoder.encode(modelId, "UTF-8").replace("+", "%20")
            client.requestText("$address/api/models/unload/$id", postBody = "{}") is ComfyUIClient.TextResult.Ok
        }
    }
}

package sh.hnet.comfychair.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import sh.hnet.comfychair.ComfyUIClient
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.SmoothClips
import sh.hnet.comfychair.storage.AppSettings

/** "Smooth every new clip": what's done to a job on its way to the server while that's on. */
object SmoothEveryClip {
    private const val TAG = "SmoothEveryClip"
    private const val MAX_BYTES = 2L * 1024 * 1024

    fun wanted(context: Context?, workflow: String): Boolean =
        context != null && AppSettings.isSmoothEveryClip(context) && SmoothClips.any(workflow)

    /** [workflow] with its clips smoothed; as it is, after saying so, when the server has nothing to do that with. */
    suspend fun apply(context: Context, client: ComfyUIClient, workflow: String): String {
        val model = model(client)
        if (model == null) {
            DebugLogger.w(TAG, "No frame interpolation model")
            Handler(Looper.getMainLooper()).post { Toast.makeText(context, R.string.msg_smooth_missing, Toast.LENGTH_LONG).show() }
            return workflow
        }
        return try {
            SmoothClips.smooth(workflow, model)
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Not smoothed: ${e.javaClass.simpleName}")
            workflow
        }
    }

    private suspend fun model(client: ComfyUIClient): String? {
        val info = client.getText("/object_info/${SmoothClips.LOADER}", MAX_BYTES) as? ComfyUIClient.TextResult.Ok ?: return null
        val names = runCatching { ServerInputs.parseOptions(info.text, SmoothClips.LOADER, SmoothClips.MODEL_INPUT) }.getOrNull().orEmpty()
        return names.firstOrNull { it.contains("rife", ignoreCase = true) } ?: names.firstOrNull()
    }
}

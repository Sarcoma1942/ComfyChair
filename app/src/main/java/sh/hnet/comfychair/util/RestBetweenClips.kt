package sh.hnet.comfychair.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import sh.hnet.comfychair.ComfyUIClient
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.ClipRest
import sh.hnet.comfychair.storage.AppSettings

/** "Rest before big clips": what's done to a job on its way to the server. */
object RestBetweenClips {
    private const val TAG = "RestBetweenClips"
    private const val MAX_BYTES = 2L * 1024 * 1024
    /** It's said once, not for every clip of a film */
    @Volatile private var told = false
    /** What a server had last, for when it doesn't answer */
    @Volatile private var last: ClipRest.Waiter? = null

    /** What a server has to wait with: [waiter], nothing at all, or it didn't [answered]. */
    class Found(val waiter: ClipRest.Waiter?, val answered: Boolean)

    fun wanted(context: Context?, workflow: String): Boolean =
        context != null && AppSettings.getClipRest(context) > 0 && ClipRest.any(workflow)

    /** [workflow] with a rest before its clips; as it is, after saying so, when the server has nothing to wait with. */
    suspend fun apply(context: Context, client: ComfyUIClient, workflow: String): String {
        val found = look(client)
        if (found.waiter == null) {
            DebugLogger.w(TAG, if (found.answered) "No node that waits" else "No answer")
            if (found.answered && !told) {
                told = true
                Handler(Looper.getMainLooper()).post { Toast.makeText(context, R.string.msg_clip_rest_missing, Toast.LENGTH_LONG).show() }
            }
            return workflow
        }
        return try {
            ClipRest.add(workflow, found.waiter, AppSettings.getClipRest(context))
        } catch (e: Exception) {
            DebugLogger.w(TAG, "No rest: ${e.javaClass.simpleName}")
            workflow
        }
    }

    suspend fun look(client: ComfyUIClient): Found {
        var answered = true
        for (type in ClipRest.NODES) {
            val info = client.getText("/object_info/$type", MAX_BYTES)
            if (info is ComfyUIClient.TextResult.Ok) ClipRest.waiter(info.text, type)?.let {
                last = it
                return Found(it, true)
            }
            else answered = false
        }
        return Found(if (answered) null else last, answered)
    }
}

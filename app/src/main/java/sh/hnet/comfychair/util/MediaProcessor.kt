package sh.hnet.comfychair.util

import android.content.Context
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import sh.hnet.comfychair.ComfyUIClient
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.MadeWith
import sh.hnet.comfychair.model.Tagged
import sh.hnet.comfychair.queue.JobDescription
import sh.hnet.comfychair.queue.JobRegistry
import sh.hnet.comfychair.viewmodel.GenerationViewModel
import sh.hnet.comfychair.viewmodel.SourceUploads
import sh.hnet.comfychair.viewmodel.ContentType

/**
 * Upscale or smooth a finished picture or clip afterwards, as a job of its own on the server: 4x-UltraSharp (scaled
 * back to 2x unless 4x is asked for) and RIFE frame interpolation (twice the frames at twice the frame rate, so the
 * clip keeps its length). The result lands in the Gallery; a clip can go on to a film when it's done.
 */
object MediaProcessor {
    const val OWNER_ID = "PROCESS"

    enum class Op(val upscale: Int, val smooth: Boolean) {
        UPSCALE_2X(2, false), UPSCALE_4X(4, false), SMOOTH(0, true), UPSCALE_2X_SMOOTH(2, true)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _readyForFilm = MutableSharedFlow<ByteArray>(extraBufferCapacity = 2)
    /** Processed clips asked to go on to a film, once they are done */
    val readyForFilm: SharedFlow<ByteArray> = _readyForFilm

    /** The model files on the server for [loader]'s input: the one whose name has [prefer] in it, else the first. */
    private suspend fun model(client: ComfyUIClient, loader: String, input: String, prefer: String, fallback: String): String {
        val r = client.getText("/object_info/$loader", 2L * 1024 * 1024) as? ComfyUIClient.TextResult.Ok ?: return fallback
        val names = sh.hnet.comfychair.util.ServerInputs.parseOptions(r.text, loader, input).orEmpty()
        return names.firstOrNull { it.contains(prefer, ignoreCase = true) } ?: names.firstOrNull() ?: fallback
    }

    private fun node(type: String, inputs: JSONObject) = JSONObject().put("class_type", type).put("inputs", inputs)
    private fun link(id: String, out: Int) = JSONArray().put(id).put(out)

    private suspend fun imageWorkflow(client: ComfyUIClient, name: String, op: Op): String {
        val w = JSONObject()
        w.put("1", node("LoadImage", JSONObject().put("image", name)))
        w.put("2", node("UpscaleModelLoader", JSONObject().put("model_name", model(client, "UpscaleModelLoader", "model_name", "UltraSharp", "4x-UltraSharp.pth"))))
        w.put("3", node("ImageUpscaleWithModel", JSONObject().put("upscale_model", link("2", 0)).put("image", link("1", 0))))
        var last = "3"
        if (op.upscale == 2) {
            w.put("4", node("ImageScaleBy", JSONObject().put("image", link("3", 0)).put("upscale_method", "lanczos").put("scale_by", 0.5)))
            last = "4"
        }
        w.put("9", node("SaveImage", JSONObject().put("images", link(last, 0)).put("filename_prefix", "ComfyChair_upscaled")))
        return w.toString()
    }

    private suspend fun videoWorkflow(client: ComfyUIClient, name: String, op: Op): String {
        val w = JSONObject()
        w.put("1", node("LoadVideo", JSONObject().put("file", name)))
        w.put("2", node("GetVideoComponents", JSONObject().put("video", link("1", 0))))
        var images = link("2", 0)
        if (op.upscale > 0) {
            w.put("3", node("UpscaleModelLoader", JSONObject().put("model_name", model(client, "UpscaleModelLoader", "model_name", "UltraSharp", "4x-UltraSharp.pth"))))
            w.put("4", node("ImageUpscaleWithModel", JSONObject().put("upscale_model", link("3", 0)).put("image", images)))
            images = link("4", 0)
            if (op.upscale == 2) {
                w.put("5", node("ImageScaleBy", JSONObject().put("image", images).put("upscale_method", "lanczos").put("scale_by", 0.5)))
                images = link("5", 0)
            }
        }
        var fps = link("2", 2)
        if (op.smooth) {
            w.put("6", node("FrameInterpolationModelLoader", JSONObject().put("model_name", model(client, "FrameInterpolationModelLoader", "model_name", "rife", "rife_v4.26.safetensors"))))
            w.put("7", node("FrameInterpolate", JSONObject().put("interp_model", link("6", 0)).put("images", images).put("multiplier", 2)))
            images = link("7", 0)
            w.put("8", node("ComfyMathExpression", JSONObject().put("expression", "a * 2").put("values.a", link("2", 2))))
            fps = link("8", 0)
        }
        w.put("9", node("CreateVideo", JSONObject().put("images", images).put("audio", link("2", 1)).put("fps", fps)))
        val prefix = if (op.smooth && op.upscale > 0) "ComfyChair_video_upscaled_smooth" else if (op.smooth) "ComfyChair_video_smooth" else "ComfyChair_video_upscaled"
        w.put("10", node("SaveVideo", JSONObject().put("video", link("9", 0)).put("filename_prefix", prefix).put("format", "auto").put("codec", "auto")))
        return w.toString()
    }

    /**
     * Uploads the [image] or [video], queues the job and returns whether it was queued; [toFilm]: a clip's result is
     * handed to [readyForFilm] when the job is done. [made]: the cards the picture or clip was made with.
     */
    suspend fun submit(
        context: Context,
        generationViewModel: GenerationViewModel,
        image: Bitmap?,
        video: ByteArray?,
        op: Op,
        toFilm: Boolean,
        made: MadeWith? = null
    ): Boolean {
        val client = ConnectionManager.clientOrNull ?: return false
        val uploaded = if (video != null) {
            SourceUploads.bytes(client, "process", video, "mp4", "video/mp4")
        } else {
            val bytes = ByteArrayOutputStream().also { image!!.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            SourceUploads.bytes(client, "process", bytes, "png", "image/png")
        }
        val name = uploaded.filename ?: return false
        val nodes = if (video != null) videoWorkflow(client, name, op) else imageWorkflow(client, name, op)
        // The Gallery finds it by the same cards as what it's made of
        val workflow = Tagged.attach(JSONObject().put("nodes", JSONObject(nodes)).toString(), Tagged(made ?: MadeWith()))
        val promptId = suspendCancellableCoroutine<String?> { c ->
            generationViewModel.startGeneration(workflow, OWNER_ID, if (video != null) ContentType.VIDEO else ContentType.IMAGE) { ok, id, _ ->
                if (c.isActive) c.resume(if (ok) id else null)
            }
        } ?: return false
        JobRegistry.describeJob(promptId, JobDescription(context.getString(sh.hnet.comfychair.R.string.notify_job_process), op.name))
        if (toFilm && video != null) scope.launch { awaitForFilm(client, promptId) }
        return true
    }

    /** Waits for the job's clip (up to two hours) and hands it on to a film. */
    private suspend fun awaitForFilm(client: ComfyUIClient, promptId: String) {
        val deadline = System.currentTimeMillis() + 2 * 60 * 60 * 1000L
        while (System.currentTimeMillis() < deadline) {
            delay(5000)
            val history = suspendCancellableCoroutine<JSONObject?> { c -> client.fetchHistory(promptId) { if (c.isActive) c.resume(it) } }
            if (history?.optJSONObject(promptId)?.optJSONObject("status")?.optString("status_str") == "error") return
            val clip = GenerationOutputs.fromHistory(history, promptId).firstOrNull { it.isVideo } ?: continue
            val bytes = suspendCancellableCoroutine<ByteArray?> { c ->
                client.fetchVideo(clip.filename, clip.subfolder, clip.type) { b, _ -> if (c.isActive) c.resume(b) }
            } ?: return
            _readyForFilm.emit(bytes)
            return
        }
    }
}

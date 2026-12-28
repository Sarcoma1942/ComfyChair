package sh.hnet.comfychair.util

import android.content.Context
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Finish
import sh.hnet.comfychair.model.NarratedScene
import sh.hnet.comfychair.model.Narration
import sh.hnet.comfychair.model.StoryPlan
import sh.hnet.comfychair.storage.FinishStorage

/**
 * The narrator of a film: the server's language model writes what they say, and Voice Bridge, which gives the characters
 * their voices on calls, says it. The lines are kept with the film's finishing touches.
 */
object Narrator {
    const val PREFS = "NarratorPrefs"
    private const val ADDRESS = "address"
    private const val KEY = "NARRATOR/"
    private const val TAG = "Narrator"
    private const val ACTED = "acted:"
    /** How somebody whose voice can act reads a story */
    private const val DIRECTION = "Reading a story aloud: warm, clear and unhurried."

    class Voice(val id: String, val name: String)

    /** Why there's no voice; [text] is a string for the user. */
    class NoVoice(val text: Int) : Exception()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val speaking = Mutex()
    private var app: Context? = null

    private val http by lazy {
        // An acted voice may have to wait for another to make room
        OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(150, TimeUnit.SECONDS).build()
    }

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (app != null) return
        app = context.applicationContext
        TextWriter.ensureLoaded(context)
        scope.launch {
            TextWriter.jobs.collect { jobs -> jobs.filter { it.key.startsWith(KEY) && it.answer != null }.forEach { take(context.applicationContext, it.key) } }
        }
    }

    // What they say

    /** The start of the keys of what's being written for the film [id] */
    fun key(id: String): String = "$KEY$id/"

    /** Has the lines for [scenes] of the film [id] written from its [story]; what's there is replaced as they come in. */
    fun write(context: Context, id: String, title: String, stories: List<Pair<String, List<NarratedScene>>>) {
        ensureLoaded(context)
        stop(id)
        val questions = stories.flatMap { (story, scenes) -> Narration.questions(title, story, scenes) }
        questions.forEachIndexed { i, question ->
            TextWriter.start(context, key(id) + i, question.text, emptyList(), JSONObject().put("keys", JSONArray(question.keys)).put("rooms", JSONArray(question.rooms)).toString(), Narration.LENGTH, StoryPlan.FOLDER)
        }
    }

    fun stop(id: String) = TextWriter.jobs.value.filter { it.key.startsWith(key(id)) }.forEach { TextWriter.cancel(it.id) }

    private fun take(context: Context, key: String) {
        val job = TextWriter.take(key) ?: return
        val data = JSONObject(job.data)
        val rooms = data.optJSONArray("rooms")?.let { a -> (0 until a.length()).map { a.optInt(it) } }.orEmpty()
        val keys = data.optJSONArray("keys")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        val lines = Narration.read(job.answer.orEmpty(), keys, rooms) ?: return TextWriter.failed(context, key)
        val id = key.removePrefix(KEY).substringBefore('/')
        val finish = FinishStorage(context).of(id)
        save(context, id, finish.copy(lines = finish.lines + lines))
    }

    /** Keeps [finish] for the film [id], whichever kind it is; the film has to be joined again. */
    fun save(context: Context, id: String, finish: Finish) {
        StoryMaker.ensureLoaded(context)
        when {
            FilmMaker.boards.value.any { it.id == id } -> FilmMaker.finish(id, finish)
            StoryMaker.story(id) != null -> StoryMaker.finish(id, finish)
            else -> FinishStorage(context).save(id, finish)
        }
    }

    // How they say it

    /** Where Voice Bridge is, as in Tavern Phone; empty until it's been said. */
    fun address(context: Context): String = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ADDRESS, "").orEmpty()

    fun setAddress(context: Context, address: String) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(ADDRESS, clean(address)).apply()

    private fun clean(address: String): String {
        val plain = address.trim().trimEnd('/')
        if (plain.isEmpty()) return ""
        return (if ("://" in plain) plain else "https://$plain").removeSuffix("/v1") + "/v1"
    }

    /** The voices there are, acted ones first. */
    suspend fun voices(context: Context): List<Voice> = withContext(Dispatchers.IO) {
        val (_, bytes) = ask(context, "/tts/voices", null)
        val list = try {
            JSONObject(String(bytes)).optJSONArray("voices")
        } catch (_: Exception) {
            null
        } ?: throw NoVoice(R.string.narrator_no_answer)
        (0 until list.length()).mapNotNull { i -> list.optJSONObject(i)?.let { Voice(it.optString("voice_id"), it.optString("name").ifEmpty { it.optString("voice_id") }) } }.filter { it.id.isNotEmpty() }
    }

    private fun ask(context: Context, path: String, body: JSONObject?): Pair<String, ByteArray> {
        val address = address(context).ifEmpty { throw NoVoice(R.string.narrator_no_address) }
        try {
            val request = Request.Builder().url(address + path)
            if (body != null) request.post(body.toString().toRequestBody("application/json".toMediaType()))
            http.newCall(request.build()).execute().use { response ->
                if (!response.isSuccessful) throw NoVoice(R.string.narrator_no_answer)
                return response.header("Content-Type").orEmpty() to response.body.bytes()
            }
        } catch (e: IOException) {
            DebugLogger.w(TAG, "Voice Bridge not reached: ${e.javaClass.simpleName}")
            throw NoVoice(R.string.narrator_no_answer)
        } catch (_: IllegalArgumentException) {
            throw NoVoice(R.string.narrator_no_answer)
        }
    }

    /** [text] said by [voice], as a sound file; one that was made before is still there. */
    suspend fun say(context: Context, text: String, voice: String): File = speaking.withLock {
        withContext(Dispatchers.IO) {
            val folder = File(context.cacheDir, "narrator").apply { mkdirs() }
            val name = MessageDigest.getInstance("SHA-256").digest("$voice\n$text".toByteArray()).take(12).joinToString("") { "%02x".format(it) }
            val file = File(folder, "$name.audio")
            if (file.exists()) return@withContext file
            val body = JSONObject().put("text", text).put("voice_id", voice).put("direction", DIRECTION)
            // Somebody else steps in for an acted voice that isn't ready, which is no good for a film
            fun ask(): ByteArray? = ask(context, "/tts", body).let { (kind, bytes) -> bytes.takeUnless { voice.startsWith(ACTED) && "wav" !in kind } }
            val sound = ask() ?: run {
                runCatching { ask(context, "/acted/prepare", JSONObject().put("voice_id", voice)) }
                ask()
            } ?: throw NoVoice(R.string.narrator_not_ready)
            val temp = File(folder, "$name.tmp")
            temp.writeBytes(sound)
            if (!FilmFinisher.isSound(temp)) {
                temp.delete()
                throw NoVoice(R.string.narrator_no_answer)
            }
            temp.renameTo(file)
            file
        }
    }

    /** Has the lines of [finish] said already, so the film doesn't have to wait for them. Whatever goes wrong comes up then. */
    fun rehearse(context: Context, finish: Finish) {
        if (!finish.isNarrated) return
        scope.launch {
            try {
                finish.lines.values.filter { it.isNotBlank() }.forEach { say(context, it, finish.voice) }
            } catch (_: NoVoice) {
            }
        }
    }
}

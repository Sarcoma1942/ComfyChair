package sh.hnet.comfychair.util

import android.content.Context
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.TavernChat

/** Reads the roleplays kept in SillyTavern, by way of its own web address. Nothing there is ever changed. */
object SillyTavern {
    const val PREFS = "SillyTavernPrefs"
    /** Not in backups, as the password is in it */
    private const val LOGIN = "SillyTavernLogin"
    private const val PORT = 8000
    /** The latest chats that are listed */
    private const val MOST = 300

    /** One chat. [who] are the names of the characters in it, [avatar] the first one's picture, [group] a group chat's. */
    data class Chat(val file: String, val who: String, val title: String, val count: Int, val last: String, val avatar: String?, val group: String?)

    enum class Trouble { NO_ANSWER, REFUSED, SIGN_IN, WRONG_SIGN_IN, NOT_TAVERN }
    class Failed(val trouble: Trouble) : Exception(trouble.name)

    private class Jar : CookieJar {
        private val kept = mutableMapOf<String, Cookie>()
        @Synchronized override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = cookies.forEach { kept[it.name] = it }
        @Synchronized override fun loadForRequest(url: HttpUrl): List<Cookie> = kept.values.filter { it.matches(url) }
    }

    private class Session(val base: String, val token: String, val client: OkHttpClient, val basic: String?)
    private var session: Session? = null

    private val http by lazy { OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build() }
    private val json = "application/json".toMediaType()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Where it is: as it was set, or else ComfyUI's machine on SillyTavern's usual port. */
    fun address(context: Context): String = prefs(context).getString("address", null)
        ?: ConnectionManager.clientOrNull?.host?.let { "http://$it:$PORT" }.orEmpty()

    fun setAddress(context: Context, address: String) {
        val clean = address.trim().trimEnd('/')
        prefs(context).edit().apply { if (clean.isEmpty()) remove("address") else putString("address", if ("://" in clean) clean else "http://$clean") }.apply()
        session = null
    }

    fun user(context: Context): String = context.getSharedPreferences(LOGIN, Context.MODE_PRIVATE).getString("user", null).orEmpty()

    fun setLogin(context: Context, user: String, password: String) {
        context.getSharedPreferences(LOGIN, Context.MODE_PRIVATE).edit().putString("user", user.trim()).putString("password", password).apply()
        session = null
    }

    /** The latest chats with one character or a group, newest first. */
    suspend fun chats(context: Context): List<Chat> = asking(context) { s ->
        val names = array(post(s, "/api/characters/all", "{}")).associate { it.optString("avatar") to it.optString("name") }
        val groups = array(post(s, "/api/groups/all", "{}")).associateBy { it.optString("id") }
        array(post(s, "/api/chats/recent", JSONObject().put("max", MOST).toString())).mapNotNull { o ->
            val file = o.optString("file_name").removeSuffix(".jsonl")
            if (file.isEmpty() || o.optInt("chat_items") <= 0) return@mapNotNull null
            val group = o.optString("group").ifEmpty { null }
            val members = groups[group]?.optJSONArray("members")
            val avatar = o.optString("avatar").ifEmpty { members?.optString(0) }?.ifEmpty { null }
            val who = if (group != null) groups[group]?.optString("name") ?: return@mapNotNull null else names[avatar] ?: avatar?.removeSuffix(".png") ?: return@mapNotNull null
            // SillyTavern's own names for chats say who it's with and when it began, or a number
            val title = if (group != null || file.startsWith("$who - ")) "" else file
            Chat(file, who, title, o.optInt("chat_items"), TavernChat.clean(o.optString("mes")).replace("*", "").replace('\n', ' ').take(160), avatar, group)
        }
    }

    suspend fun messages(context: Context, chat: Chat): List<TavernChat.Message> = asking(context) { s ->
        TavernChat.read(
            if (chat.group != null) post(s, "/api/chats/group/get", JSONObject().put("id", chat.file).toString())
            else post(s, "/api/chats/get", JSONObject().put("avatar_url", chat.avatar).put("file_name", chat.file).toString())
        )
    }

    /** A character's picture, small; null when there's none to be had. */
    suspend fun picture(avatar: String): ByteArray? = withContext(Dispatchers.IO) {
        val s = session ?: return@withContext null
        val url = "${s.base}/thumbnail".toHttpUrlOrNull()?.newBuilder()?.addQueryParameter("type", "avatar")?.addQueryParameter("file", avatar)?.build() ?: return@withContext null
        try {
            s.client.newCall(request(url.toString(), s.basic).build()).execute().use { if (it.isSuccessful) it.body.bytes() else null }
        } catch (_: IOException) {
            null
        }
    }

    private fun array(text: String): List<JSONObject> = JSONArray(text).let { a -> (0 until a.length()).mapNotNull(a::optJSONObject) }

    private suspend fun <T> asking(context: Context, block: (Session) -> T): T = withContext(Dispatchers.IO) {
        try {
            val kept = session
            if (kept != null) try {
                return@withContext block(kept)
            } catch (_: Failed) {
                // It may have been started again since
                session = null
            }
            block(open(context).also { session = it })
        } catch (_: IOException) {
            throw Failed(Trouble.NO_ANSWER)
        } catch (_: JSONException) {
            throw Failed(Trouble.NOT_TAVERN)
        }
    }

    private fun request(url: String, basic: String?): Request.Builder =
        try { Request.Builder().url(url) } catch (_: IllegalArgumentException) { throw Failed(Trouble.NO_ANSWER) }.apply { if (basic != null) header("Authorization", basic) }

    private fun open(context: Context): Session {
        val base = address(context)
        val login = context.getSharedPreferences(LOGIN, Context.MODE_PRIVATE)
        val user = login.getString("user", null).orEmpty()
        val password = login.getString("password", null).orEmpty()
        val client = http.newBuilder().cookieJar(Jar()).build()
        var basic: String? = null
        fun token(): Pair<Int, String> = client.newCall(request("$base/csrf-token", basic).build()).execute().use { it.code to it.body.string() }
        var (code, text) = token()
        if (code == 401) {
            if (user.isEmpty()) throw Failed(Trouble.SIGN_IN)
            basic = Credentials.basic(user, password, Charsets.UTF_8)
            token().let { code = it.first; text = it.second }
            if (code == 401) throw Failed(Trouble.WRONG_SIGN_IN)
        }
        if (code == 403) throw Failed(Trouble.REFUSED)
        if (code !in 200..299) throw Failed(Trouble.NOT_TAVERN)
        val s = Session(base, JSONObject(text).optString("token"), client, basic)
        // With accounts, everything but this is closed until one is signed in to
        val open = client.newCall(posting(s, "/api/groups/all", "{}")).execute().use { it.code }
        if (open != 403) return s
        if (user.isEmpty()) throw Failed(Trouble.SIGN_IN)
        val signedIn = client.newCall(posting(s, "/api/users/login", JSONObject().put("handle", user.lowercase()).put("password", password).toString())).execute().use { it.isSuccessful }
        if (!signedIn) throw Failed(Trouble.WRONG_SIGN_IN)
        return s
    }

    private fun posting(s: Session, path: String, body: String): Request =
        request(s.base + path, s.basic).header("X-CSRF-Token", s.token).post(body.toRequestBody(json)).build()

    private fun post(s: Session, path: String, body: String): String = s.client.newCall(posting(s, path, body)).execute().use {
        if (!it.isSuccessful) throw Failed(if (it.code == 401 || it.code == 403) Trouble.SIGN_IN else Trouble.NOT_TAVERN)
        it.body.string()
    }
}

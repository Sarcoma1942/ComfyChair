package sh.hnet.comfychair.util

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import sh.hnet.comfychair.ComfyUIClient
import sh.hnet.comfychair.MainContainerActivity
import sh.hnet.comfychair.R
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.Night
import sh.hnet.comfychair.model.Story
import sh.hnet.comfychair.model.Storyboard
import sh.hnet.comfychair.repository.GalleryRepository
import sh.hnet.comfychair.storage.CredentialStorage
import sh.hnet.comfychair.storage.ServerStorage
import sh.hnet.comfychair.viewmodel.StoryboardViewModel

/**
 * The films of several stories, made at night. At its time an alarm wakes the phone, everything is sent to the server at
 * once, and the phone may sleep again: the server makes them one after another. Every now and then the phone looks how it's
 * getting on, brings back the clips, has what went wrong made once more, and joins the films. Each of these steps begins
 * from what's saved, so it doesn't matter if the phone ends the app between them.
 */
object Tonight {
    const val DIR = "tonight"
    private const val FILE = "tonight.json"
    private const val TAG = "Tonight"
    private const val CHANNEL = "tonight"
    private const val NOTE_ID = 7303
    /** How long one step waits for a server that's still starting; the next goes on from there */
    private const val SERVER_MS = 10 * 60_000L
    private const val MODELS_MS = 5 * 60_000L
    private const val AGAIN_MS = 20_000L
    private const val JOIN_MS = 30 * 60_000L
    private const val NUDGE_MS = 60_000L

    private val _night = MutableStateFlow(Night())
    val night: StateFlow<Night> = _night.asStateFlow()

    private lateinit var app: Context
    private val stepping = Mutex()
    private var nudged = 0L

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        try {
            file().takeIf { it.exists() }?.let { _night.value = Night.fromJson(JSONObject(it.readText())) }
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Not read: ${e.javaClass.simpleName}")
        }
        // Whatever took the alarm away: an update, a restart, a restored backup
        arm()
    }

    private fun file() = File(File(app.filesDir, DIR).apply { mkdirs() }, FILE)

    @Synchronized
    private fun change(edit: (Night) -> Night) {
        _night.value = edit(_night.value)
        try {
            val temp = File(file().parentFile, "$FILE.tmp")
            temp.writeText(_night.value.toJson().toString())
            temp.renameTo(file())
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Not saved: ${e.javaClass.simpleName}")
        }
    }

    // What's lined up

    /** The stories lined up that are still there. */
    fun stories(night: Night = _night.value): List<Story> = night.stories.mapNotNull(StoryMaker::story)

    fun boards(night: Night = _night.value): List<Storyboard> = stories(night).flatMap(StoryMaker::boards)

    /** All of [story] is laid out, so it can be made. */
    fun canMake(story: Story): Boolean = story.chapters.isNotEmpty() && story.chapters.all { StoryMaker.board(it) != null }

    fun add(story: String) = change { night -> if (night.phase == Night.Phase.OVER) Night(listOf(story), night.hour, night.minute) else night.with(story) }

    fun remove(story: String) {
        change { it.without(story) }
        // Nothing is left to begin
        if (_night.value.phase == Night.Phase.SET && _night.value.stories.isEmpty()) cancel()
    }

    fun move(story: String, by: Int) = change { it.moved(story, by) }

    fun setTime(hour: Int, minute: Int) {
        change { night -> night.copy(hour = hour, minute = minute).let { if (night.phase == Night.Phase.SET) it.set(System.currentTimeMillis()) else it } }
        arm()
    }

    /** They're made at the time chosen. */
    fun set() {
        change { it.set(System.currentTimeMillis()) }
        arm()
    }

    /** They're made now. */
    fun startNow() {
        change { it.copy(phase = Night.Phase.SET, at = System.currentTimeMillis(), retried = false, trouble = null) }
        NightService.start(app)
    }

    /** Not tonight; what's being made is stopped, the clips that are there stay. */
    fun cancel() {
        val going = _night.value.going
        val boards = boards()
        change { it.copy(phase = Night.Phase.PLANNED, at = 0) }
        arm()
        if (going) boards.forEach { FilmMaker.stop(it.id) }
    }

    /** The night has been seen: the next one begins with nothing in it. */
    fun clear() = change { Night(hour = it.hour, minute = it.minute) }

    // The alarm

    /** The phone looks again when it's needed next, even if this app is gone by then. */
    fun arm() {
        val alarms = app.getSystemService(AlarmManager::class.java)
        val wake = PendingIntent.getBroadcast(app, 0, Intent(app, NightReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val night = _night.value
        val at = night.next(System.currentTimeMillis())
        try {
            when {
                at == null -> alarms.cancel(wake)
                // As an alarm clock: phones that put apps to sleep leave these alone
                night.phase == Night.Phase.SET -> alarms.setAlarmClock(AlarmManager.AlarmClockInfo(at, opening()), wake)
                else -> alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, wake)
            }
        } catch (e: SecurityException) {
            DebugLogger.w(TAG, "No exact alarm")
            at?.let { alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it, wake) }
        }
    }

    private fun opening(): PendingIntent = PendingIntent.getActivity(
        app, 0, Intent(app, MainContainerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    // The night

    /** The app is open, and what the server had is made: no need to wait for the phone to look. */
    fun nudge() {
        val now = System.currentTimeMillis()
        if (_night.value.phase != Night.Phase.MAKING || now - nudged < NUDGE_MS || stepping.isLocked || boards().any { it.making }) return
        nudged = now
        NightService.start(app)
    }

    /** Does what's to be done now; returns when the phone may sleep again. */
    suspend fun step() {
        // Whatever becomes of this step, there's another
        if (_night.value.let { it.phase == Night.Phase.SET && it.at - System.currentTimeMillis() > AGAIN_MS } || _night.value.next(0) == null) return arm()
        if (!stepping.tryLock()) return arm()
        try {
            withContext(Dispatchers.Main) {
                loadAll()
                if (_night.value.phase == Night.Phase.SET) change { it.copy(phase = Night.Phase.SENDING) }
                arm()
                val client = server()
                val night = _night.value
                when {
                    !night.going -> {}
                    client == null -> if (night.isLost(System.currentTimeMillis())) over(Night.Trouble.NO_SERVER)
                    night.phase == Night.Phase.SENDING -> send(client)
                    else -> look(client)
                }
                arm()
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            DebugLogger.w(TAG, "Step not done: ${e.javaClass.simpleName}")
        } finally {
            stepping.unlock()
            // The app may not be on screen: no reason to keep the server awake
            ConnectionManager.quietSoon()
        }
    }

    /** All the main screen loads, should the app only just have been woken. */
    private fun loadAll() {
        VideoWatcher.ensureLoaded(app)
        FilmMaker.ensureLoaded(app)
        ClipChecker.ensureLoaded(app)
        SceneWriter.ensureLoaded(app)
        StoryMaker.ensureLoaded(app)
        Narrator.ensureLoaded(app)
        JobNotifier.init(app)
        GalleryRepository.getInstance().initialize(app)
    }

    private suspend fun answers(client: ComfyUIClient): Boolean = suspendCancellableCoroutine { c ->
        client.testConnection { ok, _, _, _ -> if (c.isActive) c.resume(ok) }
    }

    /** The server used last, once it answers and has said which models it has; null if it doesn't for a while. */
    private suspend fun server(): ComfyUIClient? {
        withTimeoutOrNull(SERVER_MS) {
            while (_night.value.going && !connect()) delay(AGAIN_MS)
        }
        val client = ConnectionManager.clientOrNull ?: return null
        if (!_night.value.going || !answers(client)) return null
        if (!ConnectionManager.modelCache.value.isLoaded) {
            if (!ConnectionManager.modelCache.value.isLoading) ConnectionManager.refreshServerData()
            withTimeoutOrNull(MODELS_MS) { ConnectionManager.modelCache.first { it.isLoaded } } ?: return null
        }
        return client
    }

    private suspend fun connect(): Boolean {
        ConnectionManager.clientOrNull?.let { return answers(it) }
        val servers = ServerStorage(app)
        val server = servers.getSelectedServerId()?.let(servers::getServer) ?: servers.getServers().firstOrNull() ?: return false
        val credentials = CredentialStorage(app).getCredentials(server.id, server.authType)
        val probe = ComfyUIClient(app, server.hostname, server.port, credentials)
        val ok = answers(probe)
        val protocol = probe.getWorkingProtocol() ?: "http"
        probe.shutdown()
        if (ok && ConnectionManager.clientOrNull == null) ConnectionManager.connect(app, server.id, server.hostname, server.port, protocol, credentials)
        return ok
    }

    /** Sends everything that isn't made yet. */
    private suspend fun send(client: ComfyUIClient) {
        val store = ViewModelStore()
        try {
            val maker = ViewModelProvider(store, ViewModelProvider.NewInstanceFactory())[StoryboardViewModel::class.java]
            maker.workAlone(app, client)
            maker.makeAndWait(boards().filter { !it.complete }.map { it.id })
        } finally {
            store.clear()
        }
        if (!_night.value.going) return
        change { it.copy(phase = Night.Phase.MAKING) }
        // Nothing was left to make. (If it's that nothing could be sent, it's tried again in a while)
        if (boards().none { it.making } && (_night.value.retried || boards().all { it.complete })) look(client)
    }

    /** Brings back what's made; once all is, whatever is missing is made once more, and then the films are joined. */
    private suspend fun look(client: ComfyUIClient) {
        FilmMaker.refresh()
        if (boards().any { it.making }) return
        if (!_night.value.retried && boards().any { !it.complete }) {
            change { it.copy(retried = true, phase = Night.Phase.SENDING) }
            return send(client)
        }
        FilmMaker.watchUnseen()
        for (story in stories()) {
            if (!canMake(story) || StoryMaker.boards(story).any { !it.complete }) continue
            withTimeoutOrNull(JOIN_MS) { join(story) }
        }
        if (_night.value.going) over(null)
    }

    private suspend fun join(story: Story) {
        fun ready() = StoryMaker.made().firstOrNull { it.story.id == story.id }?.film != null
        // One film at a time
        FilmJoiner.current.first { it == null }
        if (ready()) return
        val single = StoryMaker.boards(story).singleOrNull()?.takeIf { story.chapters.size == 1 }
        if (single != null) FilmMaker.join(single.id) else StoryMaker.join(story)
        // (it's begun a moment later)
        withTimeoutOrNull(AGAIN_MS) { FilmJoiner.current.first { it != null } }
        FilmJoiner.current.first { it == null }
        delay(500)
    }

    private fun over(trouble: Night.Trouble?) {
        change { it.copy(phase = Night.Phase.OVER, trouble = trouble) }
        tell()
    }

    /** How many of the films are there to watch. */
    fun ready(night: Night = _night.value): Int = StoryMaker.made().count { it.story.id in night.stories && it.film != null }

    /** What the night came to, in a sentence. */
    fun summary(context: Context, night: Night = _night.value): String {
        val all = stories(night).size
        val ready = ready(night)
        return when {
            night.trouble == Night.Trouble.NO_SERVER -> context.getString(R.string.night_no_server)
            ready == all -> context.resources.getQuantityString(R.plurals.night_ready, all, all)
            else -> context.getString(R.string.night_some_ready, ready, all)
        }
    }

    private fun tell() {
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        try {
            app.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, app.getString(R.string.night_title), NotificationManager.IMPORTANCE_LOW))
            NotificationManagerCompat.from(app).notify(
                NOTE_ID, NotificationCompat.Builder(app, CHANNEL)
                    .setSmallIcon(R.drawable.ic_auto_awesome)
                    .setContentTitle(app.getString(R.string.night_title))
                    .setContentText(summary(app))
                    .setContentIntent(opening())
                    .setAutoCancel(true)
                    .build()
            )
        } catch (e: SecurityException) {
            DebugLogger.w(TAG, "Not told: ${e.javaClass.simpleName}")
        }
    }
}

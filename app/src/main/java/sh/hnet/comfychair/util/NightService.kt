package sh.hnet.comfychair.util

import android.app.ForegroundServiceStartNotAllowedException
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import sh.hnet.comfychair.MainContainerActivity
import sh.hnet.comfychair.R

/** It's time for [Tonight]'s next step; or the phone has started again, or this app was updated, and the alarm is gone. */
class NightReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Tonight.ensureLoaded(context)
        if (intent.action == null) NightService.start(context) else Tonight.arm()
    }
}

/** Keeps the phone awake for a step of [Tonight]. */
class NightService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var lock: PowerManager.WakeLock? = null
    private var work: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.notify_channel_night), NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(
                this, 0,
                Intent(this, MainContainerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notification = NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_auto_awesome)
                .setContentTitle(getString(R.string.night_title))
                .setContentText(getString(R.string.night_working))
                .setContentIntent(open)
                .setOngoing(true)
                .build()
            ServiceCompat.startForeground(this, ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } catch (e: Exception) {
            // Not allowed just now: it goes on for as long as the phone lets it
            DebugLogger.w(TAG, "Not kept going: ${e.javaClass.simpleName}")
        }
        if (lock == null) lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "comfychair:night").apply { acquire(MOST_MS) }
        if (work?.isActive != true) work = scope.launch {
            Tonight.ensureLoaded(this@NightService)
            Tonight.step()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    /** The phone wants it to end; the next alarm goes on from here. */
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        scope.cancel()
        lock?.takeIf { it.isHeld }?.release()
        lock = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "night"
        private const val TAG = "NightService"
        private const val ID = 7302
        private const val MOST_MS = 3 * 3600_000L

        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, NightService::class.java))
            } catch (e: ForegroundServiceStartNotAllowedException) {
                DebugLogger.w(TAG, "Not started: ${e.javaClass.simpleName}")
                Tonight.arm()
            }
        }
    }
}

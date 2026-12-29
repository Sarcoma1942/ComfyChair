package sh.hnet.comfychair.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import sh.hnet.comfychair.MainContainerActivity
import sh.hnet.comfychair.R

/** Keeps the app going while scenes are written out, which are then sent to be made: the phone can be put away meanwhile. */
class WritingService : Service() {
    private var lock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL) == null) {
                manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.notify_channel_writing), NotificationManager.IMPORTANCE_LOW))
            }
            val open = PendingIntent.getActivity(
                this, 0,
                Intent(this, MainContainerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notification = NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_auto_awesome)
                .setContentTitle(getString(R.string.notify_writing))
                .setContentText(getString(R.string.notify_writing_text))
                .setContentIntent(open)
                .setOngoing(true)
                .build()
            ServiceCompat.startForeground(this, ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            if (lock == null) lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "comfychair:writing").apply { acquire(MOST_MS) }
        } catch (e: Exception) {
            // Not allowed just now: it goes on for as long as the phone lets it
            DebugLogger.w(TAG, "Not kept going: ${e.javaClass.simpleName}")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    /** The phone wants it to end. */
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        lock?.takeIf { it.isHeld }?.release()
        lock = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "writing"
        private const val TAG = "WritingService"
        private const val ID = 7301
        private const val MOST_MS = 60 * 60_000L
        private var users = 0

        @Synchronized
        fun begin(context: Context) {
            if (users++ > 0) return
            try {
                context.startService(Intent(context, WritingService::class.java))
            } catch (e: IllegalStateException) {
                DebugLogger.w(TAG, "Not started: ${e.javaClass.simpleName}")
            }
        }

        @Synchronized
        fun end(context: Context) {
            if (--users == 0) context.stopService(Intent(context, WritingService::class.java))
        }
    }
}

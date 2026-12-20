package sh.hnet.comfychair.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import sh.hnet.comfychair.MainContainerActivity
import sh.hnet.comfychair.R

/**
 * A notification when one of your jobs finishes while the app isn't on screen (the app still connected in the
 * background). Nothing is shown while the app is open: the screen shows the result itself.
 */
object JobNotifier {
    private const val CHANNEL = "job_finished"

    @Volatile
    private var appContext: Context? = null

    /** The app is on screen (between the main screen's onStart and onStop). */
    @Volatile
    var appVisible = false

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private fun screenName(ownerId: String?): Int = when (ownerId) {
        "TEXT_TO_IMAGE" -> R.string.nav_text_to_image
        "IMAGE_TO_IMAGE" -> R.string.nav_image_to_image
        "TEXT_TO_VIDEO" -> R.string.nav_text_to_video
        "IMAGE_TO_VIDEO" -> R.string.nav_image_to_video
        "VIDEO_TO_VIDEO" -> R.string.nav_video_to_video
        "REFERENCE_TO_VIDEO" -> R.string.nav_reference_to_video
        "H3_STILL" -> R.string.nav_h3_still
        "PROCESS" -> R.string.notify_job_process
        else -> R.string.app_name
    }

    fun jobFinished(ownerId: String?, failed: Boolean = false) {
        if (appVisible) return
        val context = appContext ?: return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        try {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL, context.getString(R.string.notify_channel_jobs), NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
            val open = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainContainerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val screen = context.getString(screenName(ownerId))
            val notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_auto_awesome)
                .setContentTitle(context.getString(if (failed) R.string.notify_job_failed else R.string.notify_job_done))
                .setContentText(screen)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), notification)
        } catch (e: SecurityException) {
            DebugLogger.w("JobNotifier", "Notification not shown: ${e.javaClass.simpleName}")
        }
    }
}

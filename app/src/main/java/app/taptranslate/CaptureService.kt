package app.taptranslate

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager

/**
 * The fallback for phones that don't let the assistant read the screen. Android only allows
 * screen capture while a service like this one runs, so it runs until the permission ends.
 */
class CaptureService : Service() {
    private var capture: ScreenCapture? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val data = intent?.let {
            @Suppress("DEPRECATION") // The replacement needs API 33.
            it.getParcelableExtra<Intent>(DATA)
        }
        try {
            // This order is required: first the foreground service, then the projection.
            goForeground()
            val projection = getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(intent!!.getIntExtra(RESULT, 0), data!!)
            capture = ScreenCapture(projection!!, metrics(), ::stopSelf)
            instance = this
        } catch (e: Exception) {
            Log.w("TapTranslate", "Couldn't start screen capture", e)
            stopSelf()
        }
        AssistantService.instance?.onCaptureStarted(instance != null)
        return START_NOT_STICKY
    }

    fun take(onDone: (Bitmap?) -> Unit) = capture?.take(metrics(), onDone) ?: onDone(null)

    override fun onDestroy() {
        instance = null
        capture?.stop()
        super.onDestroy()
    }

    @Suppress("DEPRECATION") // The whole screen, bars included. Its replacement needs API 30.
    private fun metrics() = DisplayMetrics()
        .also(getSystemService(WindowManager::class.java).defaultDisplay::getRealMetrics)

    private fun goForeground() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.capture_title), NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.capture_title))
            .setContentIntent(open)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, notification)
        }
    }

    companion object {
        private const val CHANNEL = "capture"
        private const val RESULT = "result"
        private const val DATA = "data"

        /** Set while the user's permission lasts. Main thread only. */
        var instance: CaptureService? = null
            private set

        fun start(context: Context, resultCode: Int, data: Intent) {
            context.startForegroundService(
                Intent(context, CaptureService::class.java).putExtra(RESULT, resultCode).putExtra(DATA, data)
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CaptureService::class.java))
        }
    }
}

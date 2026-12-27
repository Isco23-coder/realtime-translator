package app.taptranslate

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Rect
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.Toast
import kotlin.concurrent.thread
import android.provider.Settings as SystemSettings

/**
 * Owns the floating button and does the work when it's tapped.
 *
 * Between taps it's one small static view: no timers, wake locks, threads or screen drawing.
 */
class BubbleService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var windowManager: WindowManager
    private lateinit var bubbleParams: LayoutParams
    private var bubble: BubbleView? = null
    private var overlay: TranslationOverlay? = null
    private var panel: BubblePanel? = null
    private var state = BubbleView.State.IDLE
    private var capture: ScreenCapture? = null
    private var gemini: Gemini? = null

    /** Changes when a request is cancelled, so that its late result is dropped. */
    private var request = 0

    /** Home and Recents: the screen under the cards is going away. */
    private val systemDialogs = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (state == BubbleView.State.SHOWING) close() else closePanel()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WindowManager::class.java)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_TURN_OFF) {
            turnOff()
            return START_NOT_STICKY
        }
        try {
            goForeground(capturing = capture != null)
            addViews()
        } catch (e: Exception) {
            // The permission was taken away, or Android won't allow a start right now.
            Log.w(TAG, "Couldn't start the button", e)
            stopSelf()
            return START_NOT_STICKY
        }
        instance = this
        return START_STICKY
    }

    override fun onDestroy() {
        instance = null
        removeViews()
        capture?.stop()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val bubble = bubble ?: return
        close()
        // The display size setting may have changed too.
        bubbleParams.width = bubbleSize()
        bubbleParams.height = bubbleSize()
        snapToEdge()
        windowManager.updateViewLayout(bubble, bubbleParams)
    }

    private fun onTap() {
        if (panel != null) return closePanel()
        if (state != BubbleView.State.IDLE) return close()
        if (SecretStore.key(this) == null) {
            toast(R.string.need_key)
            return openApp()
        }
        if (capture != null) {
            takePicture(HIDE_BUBBLE_MS)
        } else {
            startActivity(
                Intent(this, CaptureActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
            )
        }
    }

    fun onCaptureAnswer(resultCode: Int, data: Intent?) {
        if (resultCode != Activity.RESULT_OK || data == null) return
        try {
            // This order is required: first the foreground type, then the projection.
            goForeground(capturing = true)
            val projection = getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(resultCode, data)
                ?: throw IllegalStateException("No projection")
            capture = ScreenCapture(projection, metrics(), ::onCaptureEnded)
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't start screen capture", e)
            toast(R.string.capture_failed)
            return
        }
        // Gives Android's question time to leave the screen.
        takePicture(HIDE_DIALOG_MS)
    }

    /** Android ends it when the user stops it, and on Android 15 when the phone locks. */
    private fun onCaptureEnded() {
        capture = null
        if (instance != null) runCatching { goForeground(capturing = false) }
    }

    private fun takePicture(delay: Long) {
        val id = ++request
        bubble?.visibility = View.INVISIBLE
        main.postDelayed({
            val capture = capture
            if (id != request || capture == null) {
                bubble?.visibility = View.VISIBLE
                return@postDelayed
            }
            capture.take(metrics()) { picture ->
                bubble?.visibility = View.VISIBLE
                when {
                    id != request -> picture?.recycle()
                    picture == null -> fail(R.string.capture_failed)
                    else -> translate(id, picture)
                }
            }
        }, delay)
    }

    private fun translate(id: Int, picture: Bitmap) {
        val key = SecretStore.key(this) ?: return fail(R.string.need_key)
        setState(BubbleView.State.BUSY)
        val screen = Rect(0, 0, picture.width, picture.height)
        val gemini = Gemini(key).also { this.gemini = it }
        thread(name = "translate") {
            var message = 0
            val result = try {
                gemini.translate(picture)
            } catch (e: Exception) {
                // The type only: a message could contain what was on the screen.
                Log.w(TAG, "Translation failed: ${(e as? Gemini.Failure)?.message ?: e.javaClass.name}")
                message = message(e)
                emptyList()
            }
            picture.recycle()
            if (message == 0 && result.isEmpty()) message = R.string.no_thai
            main.post {
                if (id != request) return@post
                if (message != 0) return@post fail(message)
                overlay?.show(result, screen)
                setState(BubbleView.State.SHOWING)
                Updater.checkDaily(this)
            }
        }
    }

    private fun message(e: Exception) = when ((e as? Gemini.Failure)?.problem) {
        Gemini.Problem.BAD_KEY -> R.string.bad_key
        Gemini.Problem.LIMIT -> R.string.limit_reached
        Gemini.Problem.BUSY -> R.string.gemini_busy
        Gemini.Problem.OTHER -> R.string.translate_failed
        null -> if (e is java.io.IOException) R.string.no_internet else R.string.translate_failed
    }

    private fun fail(message: Int) {
        close()
        toast(message)
    }

    private fun close() {
        closePanel()
        request++
        gemini?.let { thread(name = "cancel") { it.cancel() } }
        gemini = null
        overlay?.clear()
        bubble?.visibility = View.VISIBLE
        setState(BubbleView.State.IDLE)
    }

    private fun setState(new: BubbleView.State) {
        state = new
        bubble?.setState(new)
        showUpdateDot()
    }

    fun showUpdateDot() {
        bubble?.showsDot = Updater.available(this) != null
    }

    private fun addViews() {
        if (bubble != null) return
        // The overlay goes in first so that the button stays above it. While GONE it has no surface.
        val overlay = TranslationOverlay(this, ::close)
        overlay.visibility = View.GONE
        windowManager.addView(overlay, params(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        this.overlay = overlay

        val size = bubbleSize()
        val (right, y) = Settings.bubblePosition(this)
        bubbleParams = params(size, size).apply {
            this.x = if (right) Int.MAX_VALUE / 2 else 0
            this.y = (y * metrics().heightPixels).toInt()
        }
        snapToEdge()
        val bubble = BubbleView(this, ::drag, ::drop)
        bubble.setOnClickListener { onTap() }
        bubble.setOnLongClickListener { showPanel(); true }
        windowManager.addView(bubble, bubbleParams)
        this.bubble = bubble
        showUpdateDot()
        listenForHome()
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag") // The flag doesn't exist before Android 13.
    private fun listenForHome() {
        @Suppress("DEPRECATION") // Apps may no longer send it, but the system still does.
        val filter = IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(systemDialogs, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(systemDialogs, filter)
        }
    }

    private fun removeViews() {
        close()
        if (bubble != null) unregisterReceiver(systemDialogs)
        bubble?.let(windowManager::removeView)
        overlay?.let(windowManager::removeView)
        bubble = null
        overlay = null
    }

    private fun showPanel() {
        close()
        val panel = BubblePanel(this, onTurnOff = ::turnOff, onSettings = ::openApp, onOutside = ::closePanel)
        panel.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val gap = bubbleSize() / 8
        val onRight = bubbleParams.x > metrics().widthPixels / 2
        val params = params(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        params.flags = params.flags or LayoutParams.FLAG_NOT_TOUCH_MODAL or
            LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        params.x = if (onRight) bubbleParams.x - gap - panel.measuredWidth
        else bubbleParams.x + bubbleSize() + gap
        params.y = bubbleParams.y + (bubbleSize() - panel.measuredHeight) / 2
        windowManager.addView(panel, params)
        this.panel = panel
    }

    private fun closePanel() {
        panel?.let(windowManager::removeView)
        panel = null
    }

    private fun turnOff() {
        Settings.setShowBubble(this, false)
        toast(R.string.turned_off)
        stopSelf()
    }

    private fun drag(dx: Int, dy: Int) {
        closePanel()
        bubbleParams.x += dx
        bubbleParams.y += dy
        windowManager.updateViewLayout(bubble, bubbleParams)
    }

    private fun drop() {
        snapToEdge()
        windowManager.updateViewLayout(bubble, bubbleParams)
        val screen = metrics()
        Settings.setBubblePosition(
            this, bubbleParams.x > screen.widthPixels / 2,
            bubbleParams.y.toFloat() / screen.heightPixels
        )
    }

    private fun snapToEdge() {
        val screen = metrics()
        val size = bubbleSize()
        val margin = size / 10
        val onRight = bubbleParams.x + size / 2 > screen.widthPixels / 2
        bubbleParams.x = if (onRight) screen.widthPixels - size - margin else margin
        bubbleParams.y = bubbleParams.y.coerceIn(size, screen.heightPixels - 2 * size)
    }

    private fun openApp() {
        close()
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun toast(message: Int) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun bubbleSize() = (56 * resources.displayMetrics.density).toInt()

    @Suppress("DEPRECATION") // The whole screen, bars included. Its replacement needs API 30.
    private fun metrics() = DisplayMetrics().also(windowManager.defaultDisplay::getRealMetrics)

    private fun params(width: Int, height: Int) = LayoutParams(
        width, height,
        LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        @Suppress("RtlHardcoded")
        gravity = Gravity.TOP or Gravity.LEFT
        if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun createChannel() = getSystemService(NotificationManager::class.java)
        .createNotificationChannel(
            NotificationChannel(
                CHANNEL, getString(R.string.bubble_title), NotificationManager.IMPORTANCE_LOW
            ).apply { setShowBadge(false) }
        )

    private fun goForeground(capturing: Boolean) {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val off = PendingIntent.getService(
            this, 1, Intent(this, BubbleService::class.java).setAction(ACTION_TURN_OFF),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_body))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, getString(R.string.turn_off), off).build())
            .build()
        when {
            Build.VERSION.SDK_INT >= 34 -> startForeground(
                1, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
                    if (capturing) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0
            )
            Build.VERSION.SDK_INT >= 29 -> startForeground(
                1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
            else -> startForeground(1, notification)
        }
    }

    companion object {
        private const val TAG = "TapTranslate"
        private const val CHANNEL = "button"
        private const val ACTION_TURN_OFF = "app.taptranslate.TURN_OFF"
        private const val HIDE_BUBBLE_MS = 120L
        private const val HIDE_DIALOG_MS = 600L

        /** The running service, or null when it's off. Main thread only. */
        var instance: BubbleService? = null
            private set(value) {
                field = value
                onChange?.invoke()
            }

        /** Lets the setup screen follow [instance] while it's visible. */
        var onChange: (() -> Unit)? = null

        /** Shows or removes the button to match the setting and permission. */
        fun sync(context: Context) {
            val service = Intent(context, BubbleService::class.java)
            if (Settings.showBubble(context) && SystemSettings.canDrawOverlays(context)) {
                try {
                    context.startForegroundService(service)
                } catch (e: IllegalStateException) {
                    Log.w(TAG, "Android won't start the button now", e)
                }
            } else {
                context.stopService(service)
            }
        }
    }
}

/** Brings the button back after an update or a restart. */
class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            intent.action == Intent.ACTION_BOOT_COMPLETED
        ) BubbleService.sync(context)
    }
}

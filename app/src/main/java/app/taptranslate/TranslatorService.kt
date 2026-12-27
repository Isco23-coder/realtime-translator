package app.taptranslate

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Owns the floating button and does the work when it's tapped.
 *
 * Idle cost is one small static view: no events, timers, wake locks or worker threads. The model is
 * loaded on tap and released after [RELEASE_AFTER_MS] without use.
 */
class TranslatorService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private val worker = ThreadPoolExecutor(1, 1, 5, TimeUnit.SECONDS, LinkedBlockingQueue())
        .apply { allowCoreThreadTimeOut(true) }
    private val translator = Translator()
    private val release = Runnable { worker.execute(translator::release) }

    private lateinit var windowManager: WindowManager
    private lateinit var bubbleParams: LayoutParams
    private var bubble: BubbleView? = null
    private var overlay: TranslationOverlay? = null
    private var state = BubbleView.State.IDLE

    /** Changes when a request is cancelled, so that its late result is dropped. */
    private var request = 0

    override fun onServiceConnected() {
        instance = this
        windowManager = getSystemService(WindowManager::class.java)
        applyBubbleSetting()
    }

    fun applyBubbleSetting() {
        if (Settings.showBubble(this)) addViews() else removeViews()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        // Only delivered while a translation is loading or showing. The screen under it has changed.
        val from = event.packageName ?: return
        if (from != packageName) close()
    }

    override fun onInterrupt() = close()

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        close()
        if (bubble != null) {
            snapToEdge()
            windowManager.updateViewLayout(bubble, bubbleParams)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (state != BubbleView.State.BUSY) release.run()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        removeViews()
        main.removeCallbacks(release)
        release.run()
        worker.shutdown()
        return false
    }

    private fun onTap() {
        when (state) {
            BubbleView.State.IDLE -> translateScreen()
            BubbleView.State.BUSY, BubbleView.State.SHOWING -> close()
        }
    }

    private fun translateScreen() {
        val id = ++request
        setState(BubbleView.State.BUSY)
        main.removeCallbacks(release)
        val screen = screenRect()
        worker.execute {
            var message = 0
            var result = emptyList<Translated>()
            try {
                val texts = ScreenReader(screen).read(windows)
                if (texts.isEmpty()) {
                    message = R.string.no_thai
                } else if (!Tasks.await(ThaiModel.isReady(), 5, TimeUnit.SECONDS)) {
                    message = R.string.need_model
                } else {
                    val english = translator.translate(texts.map { it.text })
                    result = texts.zip(english) { t, e -> Translated(t.text, e, t.bounds) }
                }
            } catch (e: Exception) {
                // The type only: a message could contain what was on the screen.
                Log.w(TAG, "Translation failed: ${e.javaClass.name}")
                message = R.string.translate_failed
            }
            main.post { finish(id, result, message, screen) }
        }
    }

    private fun finish(id: Int, result: List<Translated>, message: Int, screen: Rect) {
        main.removeCallbacks(release)
        main.postDelayed(release, RELEASE_AFTER_MS)
        if (id != request) return
        if (message != 0) {
            close()
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            if (message == R.string.need_model) openApp()
            return
        }
        overlay?.show(result, screen)
        Updater.checkDaily(this)
        setState(BubbleView.State.SHOWING)
    }

    private fun close() {
        request++
        overlay?.clear()
        setState(BubbleView.State.IDLE)
    }

    private fun setState(new: BubbleView.State) {
        if (state == new) return
        val wasIdle = state == BubbleView.State.IDLE
        state = new
        bubble?.setState(new)
        val isIdle = new == BubbleView.State.IDLE
        if (isIdle) showUpdateDot()
        if (wasIdle != isIdle) listenForScreenChanges(!isIdle)
    }

    private fun listenForScreenChanges(on: Boolean) {
        serviceInfo = serviceInfo?.apply {
            eventTypes = if (on) AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED else 0
        } ?: return
    }

    private fun addViews() {
        if (bubble != null) return
        // The overlay goes in first so that the button stays above it. While GONE it has no surface.
        overlay = TranslationOverlay(this, ::close).also {
            it.visibility = View.GONE
            windowManager.addView(it, params(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        val size = bubbleSize()
        val (right, y) = Settings.bubblePosition(this)
        bubbleParams = params(size, size).apply {
            this.x = if (right) Int.MAX_VALUE / 2 else 0
            this.y = (y * screenRect().height()).toInt()
        }
        snapToEdge()
        bubble = BubbleView(this, ::drag, ::drop).also {
            it.setOnClickListener { onTap() }
            it.setOnLongClickListener { openApp(); true }
            windowManager.addView(it, bubbleParams)
        }
        showUpdateDot()
    }

    fun showUpdateDot() {
        bubble?.showsDot = Updater.available(this) != null
    }

    private fun removeViews() {
        close()
        bubble?.let(windowManager::removeView)
        overlay?.let(windowManager::removeView)
        bubble = null
        overlay = null
    }

    private fun drag(dx: Int, dy: Int) {
        bubbleParams.x += dx
        bubbleParams.y += dy
        windowManager.updateViewLayout(bubble, bubbleParams)
    }

    private fun drop() {
        snapToEdge()
        windowManager.updateViewLayout(bubble, bubbleParams)
        val screen = screenRect()
        Settings.setBubblePosition(
            this, bubbleParams.x > screen.width() / 2, bubbleParams.y.toFloat() / screen.height()
        )
    }

    private fun snapToEdge() {
        val screen = screenRect()
        val size = bubbleSize()
        val margin = size / 10
        val onRight = bubbleParams.x + size / 2 > screen.width() / 2
        bubbleParams.x = if (onRight) screen.width() - size - margin else margin
        bubbleParams.y = bubbleParams.y.coerceIn(size, screen.height() - 2 * size)
    }

    private fun openApp() {
        close()
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun bubbleSize() = (56 * resources.displayMetrics.density).toInt()

    @Suppress("DEPRECATION") // currentWindowMetrics needs API 30 and a window context.
    private fun screenRect(): Rect {
        val metrics = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(metrics)
        return Rect(0, 0, metrics.widthPixels, metrics.heightPixels)
    }

    private fun params(width: Int, height: Int) = LayoutParams(
        width, height,
        LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    companion object {
        private const val TAG = "TapTranslate"
        private const val RELEASE_AFTER_MS = 60_000L

        /** The running service, or null when it's off. Main thread only. */
        var instance: TranslatorService? = null
            private set(value) {
                field = value
                onChange?.invoke()
            }

        /** Lets the setup screen follow [instance] while it's visible. */
        var onChange: (() -> Unit)? = null
    }
}

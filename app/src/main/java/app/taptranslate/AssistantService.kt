package app.taptranslate

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.util.DisplayMetrics
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.TextView
import kotlin.concurrent.thread
import android.provider.Settings as SystemSettings

/**
 * Owns the floating button and does the work when it's tapped.
 *
 * It's the phone's digital assistant, which is what lets it take a picture of the screen without
 * screen sharing. Android keeps the assistant running, so there's no notification either.
 * Between taps it's one small static view: no timers, wake locks, threads or screen drawing.
 */
class AssistantService : VoiceInteractionService() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var windowManager: WindowManager
    private lateinit var bubbleParams: LayoutParams
    private var bubble: BubbleView? = null
    private var overlay: TranslationOverlay? = null
    private var panel: BubblePanel? = null
    private var message: TextView? = null
    private val hideMessage = Runnable { hideMessage() }
    private var state = BubbleView.State.IDLE
    private var gemini: Gemini? = null

    /** True from asking Android for a picture until it arrives. */
    private var waiting = false

    /** Changes when a request is cancelled, so that its late result is dropped. */
    private var request = 0

    /** Home and Recents: the screen under the cards is going away. */
    private val systemDialogs = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (state == BubbleView.State.SHOWING) close() else closePanel()
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WindowManager::class.java)
    }

    /** Android calls this when it's safe to ask for pictures. */
    override fun onReady() {
        super.onReady()
        instance = this
        sync()
    }

    /** The user chose another assistant. */
    override fun onShutdown() {
        stop()
        super.onShutdown()
    }

    override fun onDestroy() {
        stop()
        super.onDestroy()
    }

    private fun stop() {
        if (instance === this) instance = null
        removeViews()
        hideMessage()
    }

    /** Shows or removes the button to match the setting and permission. */
    fun sync() {
        if (Settings.showBubble(this)) addViews() else removeViews()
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
            say(R.string.need_key)
            return openApp()
        }
        takePicture()
    }

    private fun takePicture() {
        val id = ++request
        waiting = true
        hideMessage()
        bubble?.visibility = View.INVISIBLE
        main.postDelayed({
            if (id != request) return@postDelayed
            CaptureService.instance?.let { return@postDelayed capture(it) }
            // Android gives no picture unless the assistant also asks for the screen's content.
            showSession(
                Bundle(),
                VoiceInteractionSession.SHOW_WITH_SCREENSHOT or VoiceInteractionSession.SHOW_WITH_ASSIST
            )
            main.postDelayed({ if (id == request && waiting) askToCapture("N") }, TIMEOUT_MS)
        }, HIDE_BUBBLE_MS)
    }

    private fun capture(service: CaptureService) {
        val id = request
        waiting = false
        bubble?.visibility = View.INVISIBLE
        service.take { picture ->
            when {
                id != request -> picture?.recycle()
                picture == null -> fail(R.string.capture_failed)
                else -> {
                    bubble?.visibility = View.VISIBLE
                    translate(id, ScreenContent(picture, emptyList(), ""))
                }
            }
        }
    }

    /** The phone doesn't let the assistant read the screen. Android's own question comes next. */
    private fun askToCapture(why: String) {
        Log.w(TAG, "The assistant couldn't read the screen: $why")
        waiting = false
        startActivity(
            Intent(this, CaptureActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        )
    }

    fun onCaptureRefused() = close()

    fun onCaptureStarted(started: Boolean) {
        if (!started) return fail(R.string.capture_failed)
        if (!addViews()) return
        val id = ++request
        bubble?.visibility = View.INVISIBLE
        // Gives Android's question time to leave the screen.
        main.postDelayed({
            if (id == request) CaptureService.instance?.let(::capture) ?: close()
        }, HIDE_QUESTION_MS)
    }

    /** Also comes from the phone's assistant shortcut, even while the button is off. */
    fun onScreen(content: ScreenContent) {
        if (!waiting) {
            if (state != BubbleView.State.IDLE) return close()
            if (!addViews()) return openApp()
            closePanel()
            request++
        }
        waiting = false
        bubble?.visibility = View.VISIBLE
        when {
            content.picture != null -> translate(request, content)
            content.texts.isNotEmpty() -> translate(request, content)
            else -> askToCapture(content.problem)
        }
    }

    private fun translate(id: Int, content: ScreenContent) {
        val key = SecretStore.key(this)
        if (key == null) {
            fail(R.string.need_key)
            return openApp()
        }
        setState(BubbleView.State.BUSY)
        val picture = content.picture
        val screen = if (picture != null) Rect(0, 0, picture.width, picture.height)
        else metrics().let { Rect(0, 0, it.widthPixels, it.heightPixels) }
        val gemini = Gemini(key).also { this.gemini = it }
        thread(name = "translate") {
            var message = 0
            val result = try {
                if (picture != null) gemini.translate(picture) else gemini.translate(content.texts, screen)
            } catch (e: Exception) {
                // The type only: a message could contain what was on the screen.
                Log.w(TAG, "Translation failed: ${(e as? Gemini.Failure)?.message ?: e.javaClass.name}")
                message = message(e)
                emptyList()
            }
            picture?.recycle()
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
        say(message)
    }

    private fun close() {
        closePanel()
        request++
        waiting = false
        gemini?.let { thread(name = "cancel") { it.cancel() } }
        gemini = null
        overlay?.clear()
        bubble?.visibility = View.VISIBLE
        setState(BubbleView.State.IDLE)
        if (!Settings.showBubble(this)) removeViews()
    }

    private fun setState(new: BubbleView.State) {
        state = new
        bubble?.setState(new)
        showUpdateDot()
    }

    fun showUpdateDot() {
        bubble?.showsDot = Updater.available(this) != null
    }

    /** False if the app isn't allowed to show over other apps. */
    private fun addViews(): Boolean {
        if (bubble != null) return true
        if (!SystemSettings.canDrawOverlays(this)) return false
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
        return true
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
        val bubble = bubble ?: return
        this.bubble = null
        close()
        unregisterReceiver(systemDialogs)
        windowManager.removeView(bubble)
        overlay?.let(windowManager::removeView)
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
        CaptureService.stop(this)
        say(R.string.turned_off)
        removeViews()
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

    /** Android hides toasts from apps without the notification permission, so this draws its own. */
    private fun say(message: Int) = say(getString(message))

    private fun say(message: String) {
        hideMessage()
        if (!SystemSettings.canDrawOverlays(this)) return
        val density = resources.displayMetrics.density
        val view = TextView(this)
        view.text = message
        view.setTextColor(getColor(android.R.color.white))
        view.textSize = 16f
        view.setBackgroundResource(R.drawable.message)
        view.setPadding((18 * density).toInt(), (12 * density).toInt(), (18 * density).toInt(), (12 * density).toInt())
        view.maxWidth = metrics().widthPixels - (48 * density).toInt()
        val params = params(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        params.flags = params.flags or LayoutParams.FLAG_NOT_TOUCHABLE
        params.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        params.y = (96 * density).toInt()
        windowManager.addView(view, params)
        this.message = view
        main.postDelayed(hideMessage, MESSAGE_MS)
    }

    private fun hideMessage() {
        main.removeCallbacks(hideMessage)
        message?.let(windowManager::removeView)
        message = null
    }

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

    companion object {
        private const val TAG = "TapTranslate"
        private const val HIDE_BUBBLE_MS = 120L
        private const val TIMEOUT_MS = 5000L
        private const val HIDE_QUESTION_MS = 700L
        private const val MESSAGE_MS = 4500L

        /** The running service, or null when it's off. Main thread only. */
        var instance: AssistantService? = null
            private set(value) {
                field = value
                onChange?.invoke()
            }

        /** Lets the setup screen follow [instance] while it's visible. */
        var onChange: (() -> Unit)? = null

        fun isChosen(context: Context) =
            isActiveService(context, ComponentName(context, AssistantService::class.java))
    }
}

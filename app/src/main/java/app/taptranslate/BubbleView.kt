package app.taptranslate

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.TextView
import kotlin.math.abs

@SuppressLint("ViewConstructor", "AppCompatCustomView", "SetTextI18n")
class BubbleView(
    context: Context,
    private val onDrag: (dx: Int, dy: Int) -> Unit,
    private val onDrop: () -> Unit,
) : TextView(context) {
    enum class State { IDLE, BUSY, SHOWING }

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false

    init {
        gravity = Gravity.CENTER
        textSize = 19f
        typeface = Typeface.DEFAULT_BOLD
        setState(State.IDLE)
    }

    /** A dot in the corner that says an update is waiting. */
    var showsDot = false
        set(value) {
            if (field != value) invalidate()
            field = value
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!showsDot) return
        val r = width / 8f
        dot.color = context.getColor(android.R.color.white)
        canvas.drawCircle(width - r, r, r, dot)
        dot.color = context.getColor(R.color.alert)
        canvas.drawCircle(width - r, r, r * 0.75f, dot)
    }

    fun setState(state: State) {
        val showing = state == State.SHOWING
        text = when (state) {
            State.IDLE -> "กA"
            State.BUSY -> "…"
            State.SHOWING -> "✕"
        }
        setTextColor(context.getColor(if (showing) R.color.ink else R.color.marker))
        setBackgroundResource(if (showing) R.drawable.bubble_active else R.drawable.bubble_idle)
        contentDescription =
            context.getString(if (showing) R.string.bubble_hide else R.string.bubble_translate)
    }

    @SuppressLint("ClickableViewAccessibility") // super handles click and long-click.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.rawX
                lastY = event.rawY
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - lastX
                val dy = event.rawY - lastY
                if (!dragging && (abs(dx) > slop || abs(dy) > slop)) {
                    dragging = true
                    val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                    super.onTouchEvent(cancel)
                    cancel.recycle()
                }
                if (dragging) {
                    onDrag(dx.toInt(), dy.toInt())
                    lastX = event.rawX
                    lastY = event.rawY
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) onDrop()
        }
        return if (dragging) true else super.onTouchEvent(event)
    }
}

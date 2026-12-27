package app.taptranslate

import android.annotation.SuppressLint
import android.content.Context
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.widget.Button
import android.widget.LinearLayout

/** The small panel beside the button when it's held. */
@SuppressLint("ViewConstructor")
class BubblePanel(
    context: Context,
    onTurnOff: () -> Unit,
    onSettings: () -> Unit,
    private val onOutside: () -> Unit,
) : LinearLayout(ContextThemeWrapper(context, R.style.AppTheme)) {
    init {
        orientation = VERTICAL
        setBackgroundResource(R.drawable.panel)
        val padding = dp(12)
        setPadding(padding, padding, padding, padding)
        add(R.string.turn_off, R.style.PillButton, onTurnOff)
        add(R.string.settings, R.style.PillOutline, onSettings)
    }

    private fun add(text: Int, style: Int, onClick: () -> Unit) {
        val button = Button(context, null, 0, style)
        button.setText(text)
        button.gravity = Gravity.CENTER
        button.setOnClickListener { onClick() }
        val params = LayoutParams(dp(132), dp(48))
        if (childCount > 0) params.topMargin = dp(8)
        addView(button, params)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    @SuppressLint("ClickableViewAccessibility") // Only watches for taps elsewhere.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) onOutside()
        return true
    }
}

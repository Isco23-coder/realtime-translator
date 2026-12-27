package app.taptranslate

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View

data class Translated(val thai: String, val english: String, val bounds: Rect)

/** Draws the English over the Thai. Tap a card to see its Thai, tap anywhere else to close. */
@SuppressLint("ViewConstructor")
class TranslationOverlay(context: Context, private val onClose: () -> Unit) : View(context) {
    private class Item(val source: Translated, val card: Card, var showThai: Boolean = false)

    private var items = emptyList<Item>()
    private val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.marker) }
    private val offset = IntArray(2)

    fun show(texts: List<Translated>, screen: Rect) {
        val metrics = resources.displayMetrics
        val sp = metrics.density * resources.configuration.fontScale
        val cards = CardLayout(screen, metrics.density, sp)
        val all = texts.map { it.bounds }
        items = texts.map { Item(it, cards.place(it.english, it.bounds, all)) }
        contentDescription = texts.joinToString("\n") { it.english }
        visibility = VISIBLE
        invalidate()
    }

    fun clear() {
        items = emptyList()
        contentDescription = null
        visibility = GONE
    }

    override fun onDraw(canvas: Canvas) {
        getLocationOnScreen(offset)
        canvas.translate(-offset[0].toFloat(), -offset[1].toFloat())
        val density = resources.displayMetrics.density
        for (item in items) {
            if (item.showThai) continue
            val r = item.card.rect
            val layout = item.card.layout
            canvas.drawRoundRect(
                r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat(),
                6 * density, 6 * density, marker
            )
            canvas.save()
            canvas.translate(r.left + 6 * density, r.top + (r.height() - layout.height) / 2f)
            layout.draw(canvas)
            canvas.restore()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            val hit = items.lastOrNull {
                it.card.rect.contains(event.rawX.toInt(), event.rawY.toInt())
            }
            if (hit == null) onClose() else {
                hit.showThai = !hit.showThai
                invalidate()
            }
        }
        return true
    }
}

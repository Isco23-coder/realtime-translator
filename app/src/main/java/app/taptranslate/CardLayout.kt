package app.taptranslate

import android.graphics.Rect
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

class Card(val rect: Rect, val layout: StaticLayout)

/**
 * Fits English into the space the Thai took up. English is usually longer, so a card first grows
 * into free space to its right and below, then uses smaller text, and only then cuts the text off.
 */
class CardLayout(private val screen: Rect, private val dp: Float, private val sp: Float) {
    val padX = (6 * dp).toInt()
    val padY = (2 * dp).toInt()

    fun place(text: String, from: Rect, others: List<Rect>): Card {
        val gap = (3 * dp).toInt()
        val maxRight = others
            .filter { it.left >= from.right && it.top < from.bottom && it.bottom > from.top }
            .minOfOrNull { it.left - gap } ?: (screen.right - gap)
        val left = max(screen.left, from.left - padX)
        val maxWidth = max(from.right, maxRight) - left

        var size = (from.height() * 0.62f).coerceIn(MIN_SP * sp, MAX_SP * sp)
        while (true) {
            val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { textSize = size; color = INK }
            val wanted = ceil(text.lines().maxOf { paint.measureText(it) }).toInt() + 2 * padX
            val width = wanted.coerceIn(min(from.right + padX - left, maxWidth), maxWidth)
            val maxBottom = others
                .filter { it.top >= from.bottom && it.left < left + width && it.right > left }
                .minOfOrNull { it.top - gap } ?: (screen.bottom - gap)
            val maxHeight = max(from.bottom, maxBottom) - from.top
            val layout = build(text, paint, width - 2 * padX, Int.MAX_VALUE)
            val height = layout.height + 2 * padY
            if (height <= maxHeight) return card(from, left, width, height, layout)
            if (size <= MIN_SP * sp) {
                val lineHeight = layout.getLineBottom(0) - layout.getLineTop(0)
                val lines = max(1, (maxHeight - 2 * padY) / lineHeight)
                val cut = build(text, paint, width - 2 * padX, lines)
                return card(from, left, width, cut.height + 2 * padY, cut)
            }
            size = max(MIN_SP * sp, size - sp)
        }
    }

    private fun card(from: Rect, left: Int, width: Int, height: Int, layout: StaticLayout): Card {
        // A label on something large, such as a banner, shouldn't cover all of it.
        val isLargeArea = from.height() > 120 * dp && height * 4 < from.height()
        val h = if (isLargeArea) height else max(height, from.height())
        return Card(Rect(left, from.top, left + width, from.top + h), layout)
    }

    private fun build(text: String, paint: TextPaint, width: Int, lines: Int) =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, max(1, width))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .setMaxLines(lines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()

    private companion object {
        const val MIN_SP = 10f
        const val MAX_SP = 16f
        const val INK = 0xFF1B1B1B.toInt()
    }
}

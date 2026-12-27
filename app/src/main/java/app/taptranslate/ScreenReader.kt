package app.taptranslate

import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

data class ScreenText(val text: String, val bounds: Rect)

/** Collects the visible Thai text, and where it is, from the windows on screen. */
class ScreenReader(private val screen: Rect) {
    private val found = ArrayList<ScreenText>()
    private val covered = ArrayList<Rect>()
    private var nodesLeft = MAX_NODES
    private val deadline = SystemClock.uptimeMillis() + MAX_MILLIS

    /** [windows] must be front to back, as AccessibilityService.getWindows() returns them. */
    fun read(windows: List<AccessibilityWindowInfo>): List<ScreenText> {
        for (window in windows) {
            val bounds = Rect().also(window::getBoundsInScreen)
            when (window.type) {
                AccessibilityWindowInfo.TYPE_APPLICATION -> {
                    window.root?.let(::read)
                    covered += bounds
                }
                // Text behind the keyboard isn't visible, so don't draw a translation over the keys.
                AccessibilityWindowInfo.TYPE_INPUT_METHOD -> covered += bounds
            }
        }
        return found
    }

    fun read(root: AccessibilityNodeInfo): List<ScreenText> {
        visit(root, 0)
        return found
    }

    private fun visit(node: AccessibilityNodeInfo, depth: Int) {
        if (nodesLeft-- <= 0 || depth > MAX_DEPTH || SystemClock.uptimeMillis() > deadline) return
        if (!node.isVisibleToUser || node.isPassword) return

        val before = found.size
        for (i in 0 until node.childCount) node.getChild(i)?.let { visit(it, depth + 1) }

        val text = (node.text?.takeIf(ThaiText::isIn) ?: node.contentDescription)
            ?.takeIf(ThaiText::isIn)?.toString()?.trim() ?: return
        // Containers often repeat their children's text for screen readers. Keep the precise one.
        if (found.subList(before, found.size).any { it.text in text }) return

        val bounds = Rect().also(node::getBoundsInScreen)
        if (!bounds.intersect(screen) || bounds.width() < 4 || bounds.height() < 4) return
        if (covered.any { it.contains(bounds.centerX(), bounds.centerY()) }) return
        // Before its children, so that theirs are drawn on top.
        found.add(before, ScreenText(text, bounds))
    }

    private companion object {
        const val MAX_NODES = 3000
        const val MAX_DEPTH = 80
        const val MAX_MILLIS = 2500L
    }
}

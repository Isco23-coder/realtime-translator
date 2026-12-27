package app.taptranslate

import android.app.assist.AssistStructure
import android.graphics.Bitmap
import android.graphics.Rect
import android.view.View

class ScreenText(val thai: String, val bounds: Rect)

/**
 * What Android gave the assistant. Some phones hold back the picture but still give the text.
 *
 * [problem] is a short code for error messages: S for the screenshot and T for the text, then
 * 0 for "never came", E for "came empty" or, for text, the number of Thai pieces.
 */
class ScreenContent(val picture: Bitmap?, val texts: List<ScreenText>, val problem: String)

object StructureReader {
    private val thai = Regex("[\\u0E01-\\u0E5B]{2}")

    /** The Thai text in the app on screen, with its place on the screen. */
    fun read(structure: AssistStructure): List<ScreenText> {
        val found = mutableListOf<ScreenText>()
        for (i in 0 until structure.windowNodeCount) {
            val window = structure.getWindowNodeAt(i)
            read(window.rootViewNode ?: continue, window.left, window.top, found)
        }
        return found
    }

    private fun read(node: AssistStructure.ViewNode, parentX: Int, parentY: Int, found: MutableList<ScreenText>) {
        if (node.visibility != View.VISIBLE) return
        val x = parentX + node.left
        val y = parentY + node.top
        val text = (node.text?.takeIf { it.isNotBlank() } ?: node.contentDescription)?.toString()?.trim()
        if (text != null && thai.containsMatchIn(text) && node.width > 0 && node.height > 0) {
            found += ScreenText(text, Rect(x, y, x + node.width, y + node.height))
        }
        for (i in 0 until node.childCount) read(node.getChildAt(i), x - node.scrollX, y - node.scrollY, found)
    }
}

package app.taptranslate

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class ScreensTest {
    private val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()

    @Test fun overlayDrawsCardsAndClosesOnOutsideTap() {
        var closed = false
        val overlay = TranslationOverlay(activity) { closed = true }
        overlay.show(
            listOf(
                Translated("The shop says orange juice is sold out. Is lime juice OK instead?", Rect(60, 260, 560, 340)),
                Translated("I've arrived.", Rect(60, 420, 260, 470)),
            ),
            Rect(0, 0, 780, 1688)
        )
        overlay.layout(0, 0, 780, 1688)
        val bitmap = draw(overlay, "overlay")
        assertEquals(activity.getColor(R.color.marker), bitmap.getPixel(53, 445))

        fun tap(x: Float, y: Float) =
            overlay.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, x, y, 0))
        tap(100f, 440f)
        assertFalse("a card tap hides that card only", closed)
        tap(400f, 1500f)
        assertTrue(closed)
    }

    @Test fun draggingIsNotATap() {
        var moved = 0
        var dropped = false
        var tapped = false
        val bubble = BubbleView(activity, { dx, _ -> moved += dx }, { dropped = true })
        bubble.setOnClickListener { tapped = true }
        fun touch(action: Int, x: Float) = bubble.onTouchEvent(MotionEvent.obtain(0, 0, action, x, 900f, 0))
        touch(MotionEvent.ACTION_DOWN, 700f)
        touch(MotionEvent.ACTION_MOVE, 100f)
        touch(MotionEvent.ACTION_UP, 100f)
        assertEquals(-600, moved)
        assertTrue(dropped)
        assertFalse(tapped)
    }

    @Test fun panelButtonsWork() {
        val taps = mutableListOf<String>()
        val panel = BubblePanel(activity, { taps += "off" }, { taps += "settings" }, { taps += "outside" })
        panel.measure(0, 0)
        panel.layout(0, 0, panel.measuredWidth, panel.measuredHeight)
        draw(panel, "panel")
        panel.getChildAt(0).performClick()
        panel.getChildAt(1).performClick()
        panel.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_OUTSIDE, 0f, 0f, 0))
        assertEquals(listOf("off", "settings", "outside"), taps)
    }

    @Test fun setupScreenRenders() {
        draw(activity.findViewById(R.id.root), "setup")
    }

    private fun draw(view: View, name: String): Bitmap {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }
}

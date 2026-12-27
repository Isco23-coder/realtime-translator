package app.taptranslate

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.google.mlkit.common.MlKit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowWindowManagerImpl
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class ServiceTest {
    // Its content provider does this in the real app. It stays initialized between tests, then throws.
    @Before fun initMlKit() {
        runCatching { MlKit.initialize(RuntimeEnvironment.getApplication()) }
    }

    private fun start(): TranslatorService {
        val service = Robolectric.buildService(TranslatorService::class.java).create().get()
        TranslatorService::class.java.getDeclaredMethod("onServiceConnected")
            .apply { isAccessible = true }.invoke(service)
        return service
    }

    private fun views(service: TranslatorService): List<View> {
        val manager = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return Shadow.extract<ShadowWindowManagerImpl>(manager).views
    }

    @Test fun buttonFollowsTheSetting() {
        val service = start()
        assertEquals(1, views(service).filterIsInstance<BubbleView>().size)
        assertEquals(View.GONE, views(service).filterIsInstance<TranslationOverlay>().single().visibility)
        Settings.setShowBubble(service, false)
        service.applyBubbleSetting()
        assertTrue(views(service).isEmpty())
    }

    @Test fun draggingSnapsToTheOtherEdgeWithoutTapping() {
        val service = start()
        val bubble = views(service).filterIsInstance<BubbleView>().single()
        fun touch(action: Int, x: Float) = MotionEvent.obtain(0, 0, action, x, 900f, 0)
            .also { bubble.onTouchEvent(it) }
        touch(MotionEvent.ACTION_DOWN, 700f)
        touch(MotionEvent.ACTION_MOVE, 100f)
        touch(MotionEvent.ACTION_UP, 100f)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(false, Settings.bubblePosition(service).first)
        assertEquals("กA", bubble.text.toString())
    }

    @Test fun overlayDrawsCardsAndClosesOnOutsideTap() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        var closed = false
        val overlay = TranslationOverlay(activity) { closed = true }
        val rows = listOf(
            Triple("ร้านแจ้งว่าน้ำส้มหมด เปลี่ยนเป็นน้ำมะนาวได้ไหมครับ", "The shop says orange juice is sold out. Is lime juice OK instead?", Rect(60, 260, 560, 340)),
            Triple("ถึงแล้วครับ", "I've arrived.", Rect(60, 420, 260, 470)),
            Triple("เพิ่ม", "Add to basket", Rect(600, 560, 700, 610)),
        )
        overlay.show(rows.map { Translated(it.first, it.second, it.third) }, Rect(0, 0, 780, 1688))
        overlay.layout(0, 0, 780, 1688)
        val bitmap = Bitmap.createBitmap(780, 1688, Bitmap.Config.ARGB_8888)
        overlay.draw(Canvas(bitmap))
        save(bitmap, "overlay")
        assertEquals(activity.getColor(R.color.marker), bitmap.getPixel(53, 445))

        fun tap(x: Float, y: Float) =
            overlay.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, x, y, 0))
        tap(100f, 440f)
        assertEquals("a card tap flips it, not closes", false, closed)
        tap(400f, 1500f)
        assertTrue(closed)
    }

    @Test fun setupScreenRenders() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val root = activity.findViewById<View>(R.id.root)
        assertNotNull(root)
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        save(bitmap, "setup")
    }

    private fun save(bitmap: Bitmap, name: String) {
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

package app.taptranslate

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
@Suppress("DEPRECATION")
class ScreenReaderTest {
    private val screen = Rect(0, 0, 1080, 2400)

    private fun node(
        text: String? = null, bounds: Rect = Rect(0, 100, 500, 200), desc: String? = null,
        children: List<AccessibilityNodeInfo> = emptyList(), change: AccessibilityNodeInfo.() -> Unit = {},
    ) = AccessibilityNodeInfo.obtain().apply {
        this.text = text
        contentDescription = desc
        isVisibleToUser = true
        setBoundsInScreen(bounds)
        change()
        children.forEach { shadowOf(this).addChild(it) }
    }

    private fun read(vararg children: AccessibilityNodeInfo) =
        ScreenReader(screen).read(node(bounds = screen, children = children.toList())).map { it.text }

    @Test fun detectsThai() {
        assertTrue(ThaiText.isIn("OK ครับ"))
        assertFalse(ThaiText.isIn("฿185 total"))
        assertFalse(ThaiText.isIn("กA"))
        assertFalse(ThaiText.isIn(null))
    }

    @Test fun keepsOnlyThai() = assertEquals(listOf("ถึงแล้วครับ"), read(node("ถึงแล้วครับ"), node("Hello"), node("฿65")))

    @Test fun skipsHiddenAndPasswords() = assertEquals(
        emptyList<String>(),
        read(node("ลับ") { isVisibleToUser = false }, node("ลับ") { isPassword = true })
    )

    @Test fun usesDescriptionWhenTextIsNotThai() = assertEquals(listOf("ส่ง"), read(node("x", desc = "ส่ง")))

    @Test fun prefersChildOverContainerThatRepeatsIt() =
        assertEquals(listOf("ผัดไทย"), read(node(desc = "ผัดไทย, 60 บาท", children = listOf(node("ผัดไทย")))))

    @Test fun keepsContainerWithItsOwnText() =
        assertEquals(listOf("ผัดไทย", "เพิ่ม"), read(node(desc = "ผัดไทย", children = listOf(node("เพิ่ม")))))

    @Test fun clipsToScreenAndDropsOffscreen() {
        val result = ScreenReader(screen).read(
            node(bounds = screen, children = listOf(
                node("หนึ่ง", Rect(900, 100, 1300, 200)), node("สอง", Rect(1200, 100, 1500, 200))
            ))
        )
        assertEquals(listOf(ScreenText("หนึ่ง", Rect(900, 100, 1080, 200))), result)
    }
}

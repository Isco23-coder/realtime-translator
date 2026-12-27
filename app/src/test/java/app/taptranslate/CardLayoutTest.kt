package app.taptranslate

import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CardLayoutTest {
    private val screen = Rect(0, 0, 1080, 2400)
    private val cards = CardLayout(screen, 2.75f, 2.75f)
    private val long = "Could you come down to the lobby to pick it up, please? Security will not let me go up."

    @Test fun coversTheThai() {
        val from = Rect(100, 500, 600, 560)
        assertTrue(cards.place("Hi", from, listOf(from)).rect.contains(from))
    }

    @Test fun staysOnScreenAndOffNeighbours() {
        val from = Rect(40, 500, 300, 560)
        val right = Rect(700, 500, 900, 560)
        val below = Rect(40, 760, 300, 820)
        val card = cards.place(long, from, listOf(from, right, below))
        assertFalse(Rect.intersects(card.rect, right))
        assertFalse(Rect.intersects(card.rect, below))
        assertTrue(screen.contains(card.rect))
        assertEquals("nothing cut off", 0, card.layout.getEllipsisCount(card.layout.lineCount - 1))
    }

    @Test fun cutsOffWhenThereIsNoRoom() {
        val from = Rect(40, 500, 200, 540)
        val card = cards.place(long, from, listOf(from, Rect(210, 500, 400, 540), Rect(40, 545, 200, 590)))
        assertTrue(card.layout.getEllipsisCount(card.layout.lineCount - 1) > 0)
    }

    @Test fun doesNotCoverAWholeBanner() {
        val from = Rect(0, 200, 1080, 1000)
        assertTrue(cards.place("Sale", from, listOf(from)).rect.height() < 200)
    }
}

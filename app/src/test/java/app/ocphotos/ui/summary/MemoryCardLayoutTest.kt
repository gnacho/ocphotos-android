package app.ocphotos.ui.summary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryCardLayoutTest {
    @Test
    fun `a narrow phone keeps a large card with the next one peeking`() {
        // 411dp phone minus the 24dp of grid padding.
        val size = memoryCardSize(387f, count = 3)
        assertEquals(339f, size.widthDp, 0.01f)
        assertEquals(271.2f, size.heightDp, 0.01f)
        assertTrue(size.scrollable)
    }

    @Test
    fun `a single card on a phone takes the whole row`() {
        val size = memoryCardSize(336f, count = 1)
        assertEquals(336f, size.widthDp, 0.01f)
        assertFalse(size.scrollable)
    }

    @Test
    fun `an unfolded foldable shows near square cards side by side`() {
        // ~840dp Fold inner screen minus padding: capped cards, two in a row.
        val size = memoryCardSize(816f, count = 3)
        assertEquals(MEMORY_CARD_MAX_WIDTH_DP, size.widthDp, 0.01f)
        assertEquals(320f, size.heightDp, 0.01f)
        assertTrue(size.scrollable)
    }

    @Test
    fun `no indicator when every card already fits`() {
        assertFalse(memoryCardSize(816f, count = 2).scrollable)
        assertFalse(memoryCardSize(1256f, count = 3).scrollable)
    }

    @Test
    fun `a phone shows one card and one dot per card`() {
        val size = memoryCardSize(387f, count = 5)
        assertEquals(1, size.visible)
        assertEquals(5, size.dots)
    }

    @Test
    fun `a foldable with two cards visible has one dot per reachable position`() {
        val three = memoryCardSize(816f, count = 3)
        assertEquals(2, three.visible)
        assertEquals(2, three.dots)
        val five = memoryCardSize(816f, count = 5)
        assertEquals(2, five.visible)
        assertEquals(4, five.dots)
    }

    @Test
    fun `no dots when every card is visible`() {
        val size = memoryCardSize(816f, count = 2)
        assertEquals(2, size.visible)
        assertEquals(1, size.dots)
        assertFalse(size.scrollable)
        assertEquals(1, memoryCardSize(336f, count = 1).dots)
    }

    @Test
    fun `the last dot lights up at the end of the row`() {
        // Fold with 5 years: 4 dots, the pager may stop on page 3 with pages 3 and 4 shown.
        assertEquals(3, memoryDotIndex(firstVisible = 3, dots = 4, atEnd = true))
        assertEquals(3, memoryDotIndex(firstVisible = 2, dots = 4, atEnd = true))
        assertEquals(3, memoryDotIndex(firstVisible = 4, dots = 4, atEnd = false))
        assertEquals(1, memoryDotIndex(firstVisible = 1, dots = 4, atEnd = false))
        assertEquals(0, memoryDotIndex(firstVisible = 0, dots = 4, atEnd = false))
    }

    @Test
    fun `never goes below zero on a tiny width`() {
        assertEquals(0f, memoryCardSize(20f, count = 2).widthDp, 0.01f)
    }
}

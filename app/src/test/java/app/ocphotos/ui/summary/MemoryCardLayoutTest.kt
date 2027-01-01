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
    fun `never goes below zero on a tiny width`() {
        assertEquals(0f, memoryCardSize(20f, count = 2).widthDp, 0.01f)
    }
}

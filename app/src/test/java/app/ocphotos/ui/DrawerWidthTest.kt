package app.ocphotos.ui

import app.ocphotos.drawerWidthDp
import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerWidthTest {
    @Test
    fun `caps the drawer at 80 percent of narrow screens`() {
        // A 344dp cover screen: the old fixed 360dp drawer was 100% of it.
        assertEquals(275.2f, drawerWidthDp(344f), 0.01f)
        // A 411dp phone: 80% leaves a strip of the gallery visible.
        assertEquals(328.8f, drawerWidthDp(411f), 0.01f)
    }

    @Test
    fun `does not grow beyond the material maximum on wide screens`() {
        // Unfolded or tablet: 80% of 700dp would be wider than the 360dp cap.
        assertEquals(360f, drawerWidthDp(700f), 0.01f)
        assertEquals(360f, drawerWidthDp(1200f), 0.01f)
    }
}

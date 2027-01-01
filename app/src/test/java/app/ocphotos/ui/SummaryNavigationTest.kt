package app.ocphotos.ui

import app.ocphotos.HOME_ROUTE
import app.ocphotos.R
import app.ocphotos.drawerRoutes
import app.ocphotos.summaryTiles
import app.ocphotos.titleFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SummaryNavigationTest {
    @Test
    fun `the summary is the home and has its own title`() {
        assertEquals("summary", HOME_ROUTE)
        assertEquals(R.string.nav_summary, titleFor(HOME_ROUTE))
    }

    @Test
    fun `photos is the first tile`() {
        assertEquals("timeline", summaryTiles.first().route)
        assertEquals(R.string.nav_photos, summaryTiles.first().labelRes)
    }

    @Test
    fun `every drawer section and settings has a tile, once`() {
        val routes = summaryTiles.map { it.route }
        assertTrue(routes.containsAll(drawerRoutes))
        assertTrue("settings" in routes)
        assertEquals(routes.size, routes.toSet().size)
        assertFalse(HOME_ROUTE in routes)
    }
}

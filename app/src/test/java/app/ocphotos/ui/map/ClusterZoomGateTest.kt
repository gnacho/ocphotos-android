package app.ocphotos.ui.map

import app.ocphotos.ui.map.ClusterZoomGate.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClusterZoomGateTest {

    @Test
    fun groupsAtOnceTheFirstTime() {
        val gate = ClusterZoomGate(200)
        assertEquals(Decision.Now(5.0), gate.onZoom(5.0, 0))
        assertEquals(5.0, gate.groupedZoom, 0.0)
    }

    @Test
    fun panningNeverRegroups() {
        val gate = ClusterZoomGate(200)
        gate.onZoom(5.0, 0)
        repeat(50) { assertEquals(Decision.Keep, gate.onZoom(5.0, it * 16L)) }
        assertFalse(gate.isPending())
    }

    @Test
    fun aPinchKeepsTheGroupsUntilTheZoomSettles() {
        val gate = ClusterZoomGate(200)
        gate.onZoom(5.0, 0)
        // 60 fps pinch from 5 to 7: every frame moves the zoom, none may regroup.
        var now = 0L
        var zoom = 5.0
        repeat(30) {
            now += 16
            zoom += 2.0 / 30
            assertEquals(Decision.Later(200), gate.onZoom(zoom, now))
            assertNull(gate.settled(now))
            assertEquals(5.0, gate.groupedZoom, 0.0)
        }
        // Finger still: draws at the same zoom only wait for the rest of the delay.
        assertEquals(Decision.Later(150), gate.onZoom(zoom, now + 50))
        assertNull(gate.settled(now + 199))
        assertEquals(zoom, gate.settled(now + 200)!!, 1e-9)
        assertEquals(zoom, gate.groupedZoom, 1e-9)
        assertEquals(Decision.Keep, gate.onZoom(zoom, now + 300))
    }

    @Test
    fun zoomingBackCancelsThePendingRegroup() {
        val gate = ClusterZoomGate(200)
        gate.onZoom(5.0, 0)
        gate.onZoom(5.5, 16)
        assertTrue(gate.isPending())
        assertEquals(Decision.Keep, gate.onZoom(5.0, 32))
        assertFalse(gate.isPending())
        assertNull(gate.settled(1000))
    }

    @Test
    fun tinyZoomJitterIsIgnored() {
        val gate = ClusterZoomGate(200)
        gate.onZoom(5.0, 0)
        assertEquals(Decision.Keep, gate.onZoom(5.005, 16))
    }
}

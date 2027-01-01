package app.ocphotos.ui.viewer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerTransformTest {
    private val viewport = Size(1000f, 800f)
    private val centre = Offset(500f, 400f)

    /** Where a point of the untransformed page ends up on screen, as graphicsLayer draws it. */
    private fun ViewerTransform.onScreen(point: Offset): Offset = Offset(
        viewport.width / 2 + (point.x - viewport.width / 2) * scale + offsetX,
        viewport.height / 2 + (point.y - viewport.height / 2) * scale + offsetY,
    )

    @Test
    fun zoomKeepsFocusPointFixed() {
        val focus = Offset(700f, 300f)
        val zoomed = ViewerTransform().zoomBy(2f, focus, viewport, viewport)
        assertEquals(2f, zoomed.scale, 0f)
        assertEquals(focus.x, zoomed.onScreen(focus).x, 0.01f)
        assertEquals(focus.y, zoomed.onScreen(focus).y, 0.01f)
    }

    @Test
    fun zoomStaysBetweenOneAndFive() {
        val maximum = ViewerTransform().zoomBy(50f, Offset(900f, 700f), viewport, viewport)
        assertEquals(5f, maximum.scale, 0f)
        assertTrue(maximum.isZoomed)
        val minimum = maximum.zoomBy(0.001f, Offset(100f, 100f), viewport, viewport)
        assertEquals(ViewerTransform(), minimum)
        assertFalse(minimum.isZoomed)
    }

    @Test
    fun panMovesVerticallyAndStopsAtImageEdge() {
        val zoomed = ViewerTransform().zoomBy(3f, centre, viewport, viewport)
        assertEquals(ViewerTransform(3f, 0f, -150f), zoomed.panBy(Offset(0f, -150f), viewport, viewport))
        assertEquals(ViewerTransform(3f, 1000f, 800f), zoomed.panBy(Offset(9000f, 9000f), viewport, viewport))
        assertEquals(ViewerTransform(3f, -1000f, -800f), zoomed.panBy(Offset(-9000f, -9000f), viewport, viewport))
    }

    @Test
    fun letterboxedAxisStaysCentredUntilItFillsViewport() {
        // A landscape photo: 1000x200 on screen at 1x, with bands above and below.
        val content = Size(1000f, 200f)
        val far = Offset(9000f, 9000f)
        val short = ViewerTransform().zoomBy(3f, centre, viewport, content).panBy(far, viewport, content)
        assertEquals(ViewerTransform(3f, 1000f, 0f), short)
        val tall = ViewerTransform().zoomBy(5f, centre, viewport, content).panBy(far, viewport, content)
        assertEquals(ViewerTransform(5f, 2000f, 100f), tall)
    }

    @Test
    fun fittedSizeKeepsAspectRatio() {
        assertEquals(Size(1000f, 500f), fittedSize(Size(4000f, 2000f), viewport))
        assertEquals(Size(400f, 800f), fittedSize(Size(1000f, 2000f), viewport))
        assertEquals(viewport, fittedSize(Size(0f, 0f), viewport))
    }

    @Test
    fun oneFingerDragAtOneXSwipesThePager() {
        assertEquals(DragOwner.PAGER, oneFingerDragOwner(Offset(40f, 0f), ViewerTransform(), viewport, viewport))
        assertEquals(DragOwner.PAGER, oneFingerDragOwner(Offset(0f, 40f), ViewerTransform(), viewport, viewport))
    }

    @Test
    fun oneFingerDragWhenZoomedPansTheImage() {
        val zoomed = ViewerTransform().zoomBy(3f, centre, viewport, viewport)
        assertEquals(DragOwner.IMAGE, oneFingerDragOwner(Offset(0f, 40f), zoomed, viewport, viewport))
        assertEquals(DragOwner.IMAGE, oneFingerDragOwner(Offset(40f, 5f), zoomed, viewport, viewport))
        assertEquals(DragOwner.IMAGE, oneFingerDragOwner(Offset(-40f, 5f), zoomed, viewport, viewport))
    }

    @Test
    fun horizontalDragAtZoomedEdgeSwipesThePager() {
        val atLeftEdge = ViewerTransform(3f, 1000f, 0f)
        // Dragging right shows more of the left side, which is already fully shown.
        assertEquals(DragOwner.PAGER, oneFingerDragOwner(Offset(40f, 0f), atLeftEdge, viewport, viewport))
        assertEquals(DragOwner.IMAGE, oneFingerDragOwner(Offset(-40f, 0f), atLeftEdge, viewport, viewport))
        // A vertical drag still pans at the horizontal edge.
        assertEquals(DragOwner.IMAGE, oneFingerDragOwner(Offset(10f, 40f), atLeftEdge, viewport, viewport))
    }

    // #96: double tap zooms to 2.5x on the tapped point, a second one goes back to 1x.
    @Test
    fun doubleTapZoomsOnTheTappedPointAndBack() {
        val focus = Offset(600f, 450f)
        val zoomed = ViewerTransform().toggleZoom(focus, viewport, viewport)
        assertEquals(DOUBLE_TAP_SCALE, zoomed.scale, 0f)
        assertEquals(focus.x, zoomed.onScreen(focus).x, 0.01f)
        assertEquals(focus.y, zoomed.onScreen(focus).y, 0.01f)
        assertEquals(ViewerTransform(), zoomed.toggleZoom(focus, viewport, viewport))
    }

    @Test
    fun doubleTapNearAnEdgeDoesNotExposeEmptySpace() {
        val zoomed = ViewerTransform().toggleZoom(Offset(0f, 0f), viewport, viewport)
        assertEquals(zoomed, zoomed.clampedTo(viewport, viewport))
        assertEquals(0f, zoomed.onScreen(Offset(0f, 0f)).x, 0.01f)
    }

    @Test
    fun doubleTapOnAPinchZoomedPhotoGoesBackToOne() {
        val pinched = ViewerTransform().zoomBy(4f, centre, viewport, viewport)
        assertEquals(ViewerTransform(), pinched.toggleZoom(centre, viewport, viewport))
    }
}

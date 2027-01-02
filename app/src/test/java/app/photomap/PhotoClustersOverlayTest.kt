package app.photomap

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import androidx.core.graphics.createBitmap
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.osmdroid.util.GeoPoint
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PhotoClustersOverlayTest {
    private val map = photoMapView(RuntimeEnvironment.getApplication()).apply {
        layout(0, 0, 400, 400)
        controller.setZoom(12.0)
        controller.setCenter(GeoPoint(40.0, -3.0))
    }
    private val asked = mutableSetOf<String>()
    private var tapped: MapCluster<String>? = null
    private val overlay = PhotoClustersOverlay(
        points = listOf(MapPoint(40.0, -3.0, 5, "here"), MapPoint(48.0, 2.0, 9, "far")),
        density = 1f,
        fontScale = 1f,
        colors = PhotoMapColors(0, 0, 0, 0),
        picture = { cluster ->
            asked += cluster.points.map { it.value }
            null
        },
        isSelected = { it === tapped },
        onSelect = { tapped = it },
    )

    private fun tap(x: Float, y: Float): Boolean {
        val event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, x, y, 0)
        return overlay.onSingleTapConfirmed(event, map).also { event.recycle() }
    }

    @Test
    fun onlyAsksForThePicturesOnScreenAndKnowsWhichOneIsTapped() {
        overlay.draw(Canvas(createBitmap(400, 400)), map, false)
        assertEquals(setOf("here"), asked)

        assertFalse(tap(20f, 20f))
        assertTrue(tap(215f, 185f))
        assertEquals(listOf("here"), tapped?.points?.map { it.value })

        overlay.selectionChanged()
        tapped = null
        assertTrue(tap(200f, 200f))
        assertEquals(null, tapped, "The selected one is not selected again, it zooms in")
    }

    @Test
    fun picturesAreSquare() {
        val picture = mapPicture(createBitmap(300, 200, Bitmap.Config.ARGB_8888), 52, 10f)
        assertEquals(52 to 52, picture.width to picture.height)
    }
}

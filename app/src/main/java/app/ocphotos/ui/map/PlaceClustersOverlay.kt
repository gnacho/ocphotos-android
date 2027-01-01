package app.ocphotos.ui.map

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import android.os.SystemClock
import android.view.MotionEvent
import app.ocphotos.data.remote.dto.PlaceDto
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.min

// One overlay that draws the places grouped by zoom (#105): every bubble carries the
// sum of the photos it stands for. Tapping a group zooms into it, tapping a single
// place opens it. A single Overlay keeps the map as light as the point overlay it
// replaces (hundreds of Markers were what made it crawl, #103).
class PlaceClustersOverlay(
    private val places: List<PlaceDto>,
    private val density: Float,
    pointColor: Int,
    selectedColor: Int,
    textColor: Int,
    private val onSelect: (PlaceDto) -> Unit,
) : Overlay() {

    var selected: PlaceDto? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = pointColor; alpha = 220 }
    private val selectedFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = selectedColor }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = android.graphics.Color.WHITE
        strokeWidth = 1.5f * density
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = textColor
        textSize = 11 * density
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    // Bubbles closer than this merge: about a bubble and a half of a mid-size group.
    private val mergePx = 40.0 * density
    private val sortedPlaces = places.sortedByDescending { it.count }
    private val gate = ClusterZoomGate(SETTLE_MS)
    private var clusters: List<PlaceCluster> = emptyList()
    private val screen = Point()
    private var host: MapView? = null
    private var regroupPosted = false

    // Regroups once the zoom has stood still. Until then draw() keeps painting the
    // groups of the previous zoom, which follow the map as it scales.
    private val regroup = Runnable {
        regroupPosted = false
        val map = host ?: return@Runnable
        val now = SystemClock.uptimeMillis()
        val zoom = gate.settled(now)
        if (zoom != null) {
            clusters = clusterPlaces(sortedPlaces, zoom, mergePx)
            map.invalidate()
        } else if (gate.isPending()) {
            postRegroup(map, gate.delayLeft(now))
        }
    }

    private fun postRegroup(mapView: MapView, delayMs: Long) {
        if (regroupPosted) return
        regroupPosted = true
        mapView.postDelayed(regroup, delayMs)
    }

    private fun updateClusters(mapView: MapView) {
        host = mapView
        when (val decision = gate.onZoom(mapView.zoomLevelDouble, SystemClock.uptimeMillis())) {
            is ClusterZoomGate.Decision.Now -> clusters = clusterPlaces(sortedPlaces, decision.zoom, mergePx)
            is ClusterZoomGate.Decision.Later -> postRegroup(mapView, decision.delayMs)
            ClusterZoomGate.Decision.Keep -> Unit
        }
    }

    // Radius grows with the log of the count: 1 photo = 9 dp, 10k photos = ~23 dp.
    private fun radius(count: Int): Float =
        (9 + 1.5 * ln(count.coerceAtLeast(1).toDouble())).toFloat() * density

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow || places.isEmpty()) return
        val projection = mapView.projection
        val sel = selected
        val textOffset = (text.descent() + text.ascent()) / 2
        updateClusters(mapView)
        for (cluster in clusters) {
            projection.toPixels(GeoPoint(cluster.lat, cluster.lon), screen)
            val r = radius(cluster.count)
            val isSelected = sel != null && cluster.places.any { it.lat == sel.lat && it.lon == sel.lon }
            canvas.drawCircle(screen.x.toFloat(), screen.y.toFloat(), r, if (isSelected) selectedFill else fill)
            canvas.drawCircle(screen.x.toFloat(), screen.y.toFloat(), r, ring)
            canvas.drawText(clusterLabel(cluster.count), screen.x.toFloat(), screen.y - textOffset, text)
        }
    }

    override fun onSingleTapConfirmed(e: MotionEvent, mapView: MapView): Boolean {
        val projection = mapView.projection
        var best: PlaceCluster? = null
        var bestDist = Double.MAX_VALUE
        // Hit-test what is on screen, even while a regroup is pending.
        for (cluster in clusters) {
            projection.toPixels(GeoPoint(cluster.lat, cluster.lon), screen)
            val d = hypot((screen.x - e.x).toDouble(), (screen.y - e.y).toDouble())
            // A little slack around the bubble: fingers are wider than 9 dp.
            if (d <= radius(cluster.count) + 8 * density && d < bestDist) {
                best = cluster
                bestDist = d
            }
        }
        val hit = best ?: return false
        if (hit.places.size == 1 || mapView.zoomLevelDouble >= mapView.maxZoomLevel) {
            onSelect(hit.places.maxBy { it.count })
        } else {
            val box = BoundingBox.fromGeoPoints(hit.places.map { GeoPoint(it.drawLat, it.drawLon) })
            if (box.latitudeSpan < 1e-4 && box.longitudeSpanWithDateLine < 1e-4) {
                mapView.controller.animateTo(box.centerWithDateLine, min(mapView.zoomLevelDouble + 3, mapView.maxZoomLevel), null)
            } else {
                mapView.zoomToBoundingBox(box.increaseByScale(1.6f), true)
            }
        }
        return true
    }

    override fun onDetach(mapView: MapView) {
        mapView.removeCallbacks(regroup)
        regroupPosted = false
        host = null
        super.onDetach(mapView)
    }

    private companion object {
        // Long enough to span the gaps between pinch frames, short enough to feel instant.
        const val SETTLE_MS = 200L
    }
}

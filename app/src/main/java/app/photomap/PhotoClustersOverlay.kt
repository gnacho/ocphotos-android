package app.photomap

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Point
import android.os.SystemClock
import android.view.MotionEvent
import kotlin.math.abs
import kotlin.math.roundToInt
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay

class PhotoMapColors(val empty: Int, val selected: Int, val label: Int, val labelText: Int)

/**
 * Draws [points] grouped by zoom, each group as one of its photos with how many it has. It is a single overlay because
 * hundreds of osmdroid markers make the map crawl.
 *
 * [picture] is asked on each frame for what is on screen, so it has to answer at once: null while it is loading, and
 * then the map has to be invalidated. It comes from [mapPicture], with a side of [pictureSide].
 *
 * A tap selects a group, and another one on it zooms in.
 */
class PhotoClustersOverlay<T>(
    points: List<MapPoint<T>>,
    private val density: Float,
    fontScale: Float,
    colors: PhotoMapColors,
    private val picture: (MapCluster<T>) -> Bitmap?,
    private val isSelected: (MapCluster<T>) -> Boolean,
    private val onSelect: (MapCluster<T>) -> Unit,
    /** The selected group has other photos, because the zoom has split it or joined it with others. */
    private val onRegrouped: (MapCluster<T>) -> Unit = {},
) : Overlay() {
    private val sortedPoints = points.sortedByDescending { it.count }
    private val gate = ClusterZoomGate(SETTLE_MILLIS)
    private var clusters: List<MapCluster<T>> = emptyList()
    private var selected: MapCluster<T>? = null
    private val screen = Point()
    private var host: MapView? = null
    private var regroupPosted = false

    private val half = pictureSide(density) / 2f
    private val corner = pictureCorner(density)
    private val emptyFill = fill(colors.empty)
    private val border = fill(Color.WHITE)
    private val selectedBorder = fill(colors.selected)
    private val label = fill(colors.label)
    private val text = fill(colors.labelText).apply {
        textSize = 12 * density * fontScale
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private fun fill(value: Int) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = value }

    // Until the zoom has stood still, the groups of the previous one are drawn, and they follow the map as it scales.
    private val regroup = Runnable {
        regroupPosted = false
        val map = host ?: return@Runnable
        val now = SystemClock.uptimeMillis()
        val zoom = gate.settled(now)
        if (zoom != null) {
            group(zoom)
            map.invalidate()
        } else if (gate.isPending()) {
            postRegroup(map, gate.delayLeft(now))
        }
    }

    private fun postRegroup(map: MapView, delayMillis: Long) {
        if (regroupPosted) return
        regroupPosted = true
        map.postDelayed(regroup, delayMillis)
    }

    private fun group(zoom: Double) {
        clusters = clusterPoints(sortedPoints, zoom, MERGED_DP * density)
        selectionChanged()
        selected?.let { group -> host?.post { onRegrouped(group) } }
    }

    /** To be called when [isSelected] answers something else. */
    fun selectionChanged() {
        selected = clusters.firstOrNull(isSelected)
    }

    private fun updateClusters(map: MapView) {
        host = map
        when (val decision = gate.onZoom(map.zoomLevelDouble, SystemClock.uptimeMillis())) {
            is ClusterZoomGate.Decision.Now -> group(decision.zoom)
            is ClusterZoomGate.Decision.Later -> postRegroup(map, decision.delayMs)
            ClusterZoomGate.Decision.Keep -> Unit
        }
    }

    override fun draw(canvas: Canvas, map: MapView, shadow: Boolean) {
        if (shadow || sortedPoints.isEmpty()) return
        updateClusters(map)
        // The biggest ones over the others, and the selected one over all.
        for (index in clusters.indices.reversed()) clusters[index].let { if (it !== selected) draw(canvas, map, it) }
        selected?.let { draw(canvas, map, it) }
    }

    private fun draw(canvas: Canvas, map: MapView, cluster: MapCluster<T>) {
        map.projection.toPixels(GeoPoint(cluster.latitude, cluster.longitude), screen)
        val x = screen.x.toFloat()
        val y = screen.y.toFloat()
        val edge = (if (cluster === selected) 4 else 2) * density
        val reach = half + edge + text.textSize
        if (x < -reach || y < -reach || x > map.width + reach || y > map.height + reach) return
        canvas.drawRoundRect(
            x - half - edge, y - half - edge, x + half + edge, y + half + edge,
            corner + edge, corner + edge, if (cluster === selected) selectedBorder else border,
        )
        val photo = picture(cluster)
        if (photo != null) {
            canvas.drawBitmap(photo, x - half, y - half, emptyFill)
        } else {
            canvas.drawRoundRect(x - half, y - half, x + half, y + half, corner, corner, emptyFill)
        }
        if (cluster.count < 2) return
        val count = clusterLabel(cluster.count)
        val height = text.textSize * 1.5f
        val width = maxOf(height, text.measureText(count) + text.textSize)
        // On the top right corner, going a little out of the photo.
        val right = x + half + 6 * density
        val top = y - half - 6 * density
        canvas.drawRoundRect(right - width, top, right, top + height, height / 2, height / 2, label)
        canvas.drawText(count, right - width / 2, top + (height - text.ascent() - text.descent()) / 2, text)
    }

    override fun onSingleTapConfirmed(event: MotionEvent, map: MapView): Boolean {
        val reach = half + 6 * density
        // In the order they are seen: the one drawn last is the one on top.
        val hit = (listOfNotNull(selected) + clusters).firstOrNull { cluster ->
            map.projection.toPixels(GeoPoint(cluster.latitude, cluster.longitude), screen)
            abs(screen.x - event.x) <= reach && abs(screen.y - event.y) <= reach
        } ?: return false
        if (hit === selected) map.zoomInto(hit.points) else onSelect(hit)
        return true
    }

    override fun onDetach(map: MapView) {
        map.removeCallbacks(regroup)
        regroupPosted = false
        host = null
        super.onDetach(map)
    }

    companion object {
        /** Spans the gaps between the frames of a pinch, and still feels instant. */
        private const val SETTLE_MILLIS = 200L
        private const val PICTURE_DP = 52
        private const val CORNER_DP = 10

        /** Closer than this they would cover each other. */
        private const val MERGED_DP = 68.0

        fun pictureSide(density: Float): Int = (PICTURE_DP * density).roundToInt()

        fun pictureCorner(density: Float): Float = CORNER_DP * density

        /** The groups that a map with this zoom shows, the one that starts with the biggest place first. */
        fun <T> groups(points: List<MapPoint<T>>, zoom: Double, density: Float) =
            clusterPoints(points, zoom, MERGED_DP * density)
    }
}

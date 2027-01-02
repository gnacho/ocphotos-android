package app.photomap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.core.graphics.createBitmap
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView

// The zooms with OpenStreetMap tiles: beyond them osmdroid only stretches the last ones. 2 fits the whole world.
private const val MIN_ZOOM = 2.0
private const val MAX_ZOOM = 19.0
private const val FIRST_ZOOM = 4.0

/** For when all the photos are in the same place. */
private const val STREETS_ZOOM = 15.0
private const val SAME_PLACE_DEGREES = 1e-4

/** A map without buttons, moved with the fingers. OpenStreetMap requires saying which app asks for the tiles. */
fun photoMapView(context: Context): MapView {
    Configuration.getInstance().apply {
        load(context, context.getSharedPreferences("osmdroid", 0))
        userAgentValue = context.packageName
    }
    return MapView(context).apply {
        setTileSource(TileSourceFactory.MAPNIK)
        setMultiTouchControls(true)
        minZoomLevel = MIN_ZOOM
        maxZoomLevel = MAX_ZOOM
        isVerticalMapRepetitionEnabled = false
        // What is seen until there are photos.
        controller.setZoom(FIRST_ZOOM)
        controller.setCenter(GeoPoint(40.0, 0.0))
        zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
    }
}

/** Keeps what the map shows when its screen goes away for a while, or is created again. */
fun photoMapSaver(context: Context): Saver<MapView, Any> = listSaver(
    save = { listOf(it.zoomLevelDouble, it.mapCenter.latitude, it.mapCenter.longitude) },
    restore = { (zoom, latitude, longitude) ->
        photoMapView(context).apply {
            controller.setZoom(zoom)
            controller.setCenter(GeoPoint(latitude, longitude))
        }
    },
)

/** Until then, the map does not know what fits in it. */
suspend fun MapView.awaitSize() {
    if (isLayoutOccurred) return
    suspendCancellableCoroutine { waiting ->
        addOnFirstLayoutListener { _, _, _, _, _ -> if (waiting.isActive) waiting.resume(Unit) }
    }
}

/** Moves the map so that all of [points] are seen. It needs to have a size. */
fun MapView.frame(points: List<MapPoint<*>>) {
    if (points.isEmpty()) return
    val box = BoundingBox.fromGeoPoints(points.map { GeoPoint(it.latitude, it.longitude) })
    if (box.latitudeSpan < SAME_PLACE_DEGREES && box.longitudeSpanWithDateLine < SAME_PLACE_DEGREES) {
        controller.setZoom(STREETS_ZOOM)
        controller.setCenter(box.centerWithDateLine)
    } else {
        zoomToBoundingBox(box.increaseByScale(1.3f), false)
    }
}

/** Moves the map to where [points] are apart. Those in the same place only get closer. */
fun MapView.zoomInto(points: List<MapPoint<*>>) {
    val box = BoundingBox.fromGeoPoints(points.map { GeoPoint(it.latitude, it.longitude) })
    if (box.latitudeSpan < SAME_PLACE_DEGREES && box.longitudeSpanWithDateLine < SAME_PLACE_DEGREES) {
        controller.animateTo(box.centerWithDateLine, minOf(zoomLevelDouble + 3, maxZoomLevel), null)
    } else {
        zoomToBoundingBox(box.increaseByScale(1.6f), true)
    }
}

/** The center of [photo] in a square of [side] pixels with round corners. Slow: not for the main thread. */
fun mapPicture(photo: Bitmap, side: Int, corner: Float): Bitmap = createBitmap(side, side).also { square ->
    val scale = side / minOf(photo.width, photo.height).toFloat()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    paint.shader = BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
        setLocalMatrix(
            Matrix().apply {
                setScale(scale, scale)
                postTranslate((side - photo.width * scale) / 2, (side - photo.height * scale) / 2)
            },
        )
    }
    Canvas(square).drawRoundRect(0f, 0f, side.toFloat(), side.toFloat(), corner, corner, paint)
}

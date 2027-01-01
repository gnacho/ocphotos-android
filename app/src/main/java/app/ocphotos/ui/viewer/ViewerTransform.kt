package app.ocphotos.ui.viewer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.abs

private const val MIN_SCALE = 1f
private const val MAX_SCALE = 5f
const val DOUBLE_TAP_SCALE = 2.5f

/**
 * Zoom and pan of a viewer page, drawn by a graphicsLayer that scales about the viewport centre.
 *
 * `viewport` is the size of the page and `content` the size the image covers in it at 1x, without
 * the letterbox bands (see [fittedSize]). Points are in viewport coordinates.
 */
data class ViewerTransform(
    val scale: Float = MIN_SCALE,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
) {
    val isZoomed: Boolean get() = scale > MIN_SCALE

    /** Scales keeping the image point under [focus] in place, except where that would expose empty space. */
    fun zoomBy(factor: Float, focus: Offset, viewport: Size, content: Size): ViewerTransform {
        val target = (scale * factor).coerceIn(MIN_SCALE, MAX_SCALE)
        val ratio = target / scale
        val focusX = focus.x - viewport.width / 2
        val focusY = focus.y - viewport.height / 2
        return ViewerTransform(
            scale = target,
            offsetX = focusX - (focusX - offsetX) * ratio,
            offsetY = focusY - (focusY - offsetY) * ratio,
        ).clampedTo(viewport, content)
    }

    /** Double tap: zooms to [DOUBLE_TAP_SCALE] on the tapped point, or back to 1x when zoomed. */
    fun toggleZoom(focus: Offset, viewport: Size, content: Size): ViewerTransform =
        if (isZoomed) ViewerTransform() else zoomBy(DOUBLE_TAP_SCALE / scale, focus, viewport, content)

    fun panBy(delta: Offset, viewport: Size, content: Size): ViewerTransform =
        copy(offsetX = offsetX + delta.x, offsetY = offsetY + delta.y).clampedTo(viewport, content)

    fun clampedTo(viewport: Size, content: Size): ViewerTransform = copy(
        offsetX = clampOffset(offsetX, content.width * scale - viewport.width),
        offsetY = clampOffset(offsetY, content.height * scale - viewport.height),
    )
}

// An axis that does not overflow the viewport has no room to pan and stays centred.
private fun clampOffset(offset: Float, overflow: Float): Float =
    if (overflow <= 0f) 0f else offset.coerceIn(-overflow / 2, overflow / 2)

/** Size that an image of [source] pixels covers when it is scaled to fit inside [viewport]. */
fun fittedSize(source: Size, viewport: Size): Size {
    if (source.width <= 0f || source.height <= 0f || viewport.width <= 0f || viewport.height <= 0f) {
        return viewport
    }
    return source * minOf(viewport.width / source.width, viewport.height / source.height)
}

/** Who handles a one-finger drag that has passed the touch slop. */
enum class DragOwner { IMAGE, PAGER }

/**
 * At 1x the pager swipes. Zoomed, the image pans, unless the drag is mostly horizontal and the
 * image is already at its edge in that direction: then the pager swipes to the neighbour photo.
 */
fun oneFingerDragOwner(drag: Offset, transform: ViewerTransform, viewport: Size, content: Size): DragOwner {
    if (!transform.isZoomed) return DragOwner.PAGER
    if (abs(drag.x) <= abs(drag.y)) return DragOwner.IMAGE
    val moved = transform.panBy(Offset(drag.x, 0f), viewport, content).offsetX != transform.offsetX
    return if (moved) DragOwner.IMAGE else DragOwner.PAGER
}

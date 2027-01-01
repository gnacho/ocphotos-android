package app.ocphotos.ui.map

import kotlin.math.abs

// Decides at which zoom the places are grouped. osmdroid moves the zoom on every frame
// of a pinch or a zoom animation, and regrouping on each of those frames made the
// bubbles merge, split and jump under the finger, which read as blinking (#105). The
// gate keeps the groups of the last settled zoom while the zoom moves, and lets them be
// regrouped once it has stood still for `settleMs`. Panning leaves the zoom alone, so
// it never regroups.
class ClusterZoomGate(
    private val settleMs: Long,
    private val epsilon: Double = 0.01,
) {
    sealed interface Decision {
        // Nothing grouped yet: group now at this zoom.
        data class Now(val zoom: Double) : Decision
        // The zoom is moving: keep the current groups and check again after `delayMs`.
        data class Later(val delayMs: Long) : Decision
        // The groups already match this zoom.
        data object Keep : Decision
    }

    var groupedZoom = Double.NaN
        private set
    private var pendingZoom = Double.NaN
    private var lastChangeMs = 0L

    fun onZoom(zoom: Double, nowMs: Long): Decision {
        if (groupedZoom.isNaN()) {
            groupedZoom = zoom
            pendingZoom = Double.NaN
            return Decision.Now(zoom)
        }
        val target = if (pendingZoom.isNaN()) groupedZoom else pendingZoom
        if (abs(zoom - target) < epsilon) {
            return if (pendingZoom.isNaN()) Decision.Keep else Decision.Later(delayLeft(nowMs))
        }
        if (abs(zoom - groupedZoom) < epsilon) {
            // Back where the groups already are: nothing to regroup.
            pendingZoom = Double.NaN
            return Decision.Keep
        }
        pendingZoom = zoom
        lastChangeMs = nowMs
        return Decision.Later(settleMs)
    }

    // The zoom to regroup at if it has stood still long enough, or null.
    fun settled(nowMs: Long): Double? {
        if (pendingZoom.isNaN() || nowMs - lastChangeMs < settleMs) return null
        groupedZoom = pendingZoom
        pendingZoom = Double.NaN
        return groupedZoom
    }

    fun isPending(): Boolean = !pendingZoom.isNaN()

    fun delayLeft(nowMs: Long): Long = (settleMs - (nowMs - lastChangeMs)).coerceAtLeast(0)
}

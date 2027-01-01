package app.ocphotos.ui.map

import app.ocphotos.data.remote.dto.PlaceDto
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

// A group of places drawn as one bubble: the sum of their photos at the mean of their
// positions weighted by photo count.
data class PlaceCluster(
    val lat: Double,
    val lon: Double,
    val count: Int,
    val places: List<PlaceDto>,
)

private const val TILE_PX = 256.0
private const val MAX_MERCATOR_LAT = 85.05112878

// Web Mercator position in pixels of the whole world at `zoom`, the space osmdroid
// draws in, so a distance here is a distance on screen.
internal fun worldPixel(lat: Double, lon: Double, zoom: Double): Pair<Double, Double> {
    val size = TILE_PX * 2.0.pow(zoom)
    val clamped = lat.coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT) * PI / 180
    val x = (lon + 180) / 360 * size
    val y = (1 - ln((1 + sin(clamped)) / cos(clamped)) / PI) / 2 * size
    return x to y
}

// Groups the places that would overlap on screen at `zoom`. Greedy: the biggest places
// seed the groups and every other place joins the first seed closer than `radiusPx` on
// both axes. Every place lands in exactly one group, so the counts always add up to the
// whole library, at any zoom (#105). Before, the point overlay kept one point per screen
// cell and silently dropped the others.
fun clusterPlaces(places: List<PlaceDto>, zoom: Double, radiusPx: Double): List<PlaceCluster> {
    if (places.isEmpty()) return emptyList()
    class Seed(val x: Double, val y: Double) {
        val members = ArrayList<PlaceDto>()
    }
    val seeds = ArrayList<Seed>()
    for (place in places.sortedByDescending { it.count }) {
        val (x, y) = worldPixel(place.drawLat, place.drawLon, zoom)
        val seed = seeds.firstOrNull { abs(it.x - x) < radiusPx && abs(it.y - y) < radiusPx }
            ?: Seed(x, y).also { seeds.add(it) }
        seed.members.add(place)
    }
    return seeds.map { seed ->
        val members = seed.members
        val total = members.sumOf { it.count }
        // A place with count 0 (should not happen) still pulls the centre a little.
        val weights = members.map { it.count.coerceAtLeast(1).toDouble() }
        val sum = weights.sum()
        PlaceCluster(
            lat = members.indices.sumOf { members[it].drawLat * weights[it] } / sum,
            lon = members.indices.sumOf { members[it].drawLon * weights[it] } / sum,
            count = total,
            places = members,
        )
    }
}

// Short label for a bubble: 1234 -> "1.2k", so it fits inside the circle.
fun clusterLabel(count: Int): String = when {
    count < 1000 -> count.toString()
    count < 10_000 -> "%.1fk".format(java.util.Locale.ROOT, count / 1000.0).replace(".0k", "k")
    else -> "${count / 1000}k"
}

package app.photomap

import java.text.NumberFormat
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

// This package draws photos on a map, and it is the same in Gallery and in ocphotos-android: it must not use anything
// of the app it is in. A change here has to be taken to the other one.

/** A place with [count] photos. [value] is whatever the app needs to know about it. */
class MapPoint<T>(val latitude: Double, val longitude: Double, val count: Int, val value: T)

/** The places drawn as one, those with more photos first, at the mean of their positions weighted by photo count. */
class MapCluster<T>(val latitude: Double, val longitude: Double, val count: Int, val points: List<MapPoint<T>>)

private const val TILE_PX = 256.0
private const val MAX_MERCATOR_LATITUDE = 85.05112878

/** Position in pixels of the whole world at [zoom], the space osmdroid draws in: a distance here is one on screen. */
internal fun worldPixel(latitude: Double, longitude: Double, zoom: Double): Pair<Double, Double> {
    val size = TILE_PX * 2.0.pow(zoom)
    val clamped = latitude.coerceIn(-MAX_MERCATOR_LATITUDE, MAX_MERCATOR_LATITUDE) * PI / 180
    val x = (longitude + 180) / 360 * size
    val y = (1 - ln((1 + sin(clamped)) / cos(clamped)) / PI) / 2 * size
    return x to y
}

/**
 * Groups the places that would overlap on screen at [zoom]. The biggest ones start the groups, those closer than
 * [radiusPx] on both axes to one that is already there do not, and then every place goes to the closest group: joining
 * the first one in reach splits a city that is on its edge. Each place is in exactly one group, so no photo is missing.
 */
fun <T> clusterPoints(points: List<MapPoint<T>>, zoom: Double, radiusPx: Double): List<MapCluster<T>> {
    class Seed(val x: Double, val y: Double) {
        val members = ArrayList<MapPoint<T>>()
    }
    val sorted = points.sortedByDescending { it.count }
    val pixels = sorted.map { worldPixel(it.latitude, it.longitude, zoom) }
    val seeds = ArrayList<Seed>()
    // By cell of the size of the radius, so that only the groups around have to be looked at.
    val cells = HashMap<Pair<Int, Int>, MutableList<Seed>>()
    fun cell(pixel: Double) = floor(pixel / radiusPx).toInt()
    fun closest(x: Double, y: Double): Seed? {
        var best: Seed? = null
        var bestDistance = Double.MAX_VALUE
        for (column in cell(x) - 1..cell(x) + 1) for (row in cell(y) - 1..cell(y) + 1) {
            cells[column to row]?.forEach { seed ->
                val distance = hypot(seed.x - x, seed.y - y)
                if (abs(seed.x - x) < radiusPx && abs(seed.y - y) < radiusPx && distance < bestDistance) {
                    best = seed
                    bestDistance = distance
                }
            }
        }
        return best
    }
    for ((x, y) in pixels) {
        if (closest(x, y) != null) continue
        val seed = Seed(x, y)
        seeds.add(seed)
        cells.getOrPut(cell(x) to cell(y)) { ArrayList(1) }.add(seed)
    }
    sorted.forEachIndexed { index, point -> closest(pixels[index].first, pixels[index].second)?.members?.add(point) }
    return seeds.map { seed ->
        val members = seed.members
        // A place with count 0 (should not happen) still pulls the center a little.
        fun weight(point: MapPoint<T>) = point.count.coerceAtLeast(1).toDouble()
        val sum = members.sumOf(::weight)
        MapCluster(
            latitude = members.sumOf { it.latitude * weight(it) } / sum,
            longitude = members.sumOf { it.longitude * weight(it) } / sum,
            count = members.sumOf { it.count },
            points = members,
        )
    }.sortedByDescending { it.count }
}

/** 1234 is "1.2k", so that it fits on the picture. */
fun clusterLabel(count: Int): String {
    if (count < 1_000) return count.toString()
    val format = NumberFormat.getNumberInstance().apply {
        maximumFractionDigits = if (count < 10_000) 1 else 0
        roundingMode = java.math.RoundingMode.DOWN
    }
    return format.format(count / 1_000.0) + "k"
}

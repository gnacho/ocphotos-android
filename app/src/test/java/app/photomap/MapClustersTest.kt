package app.photomap

import java.util.Locale
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MapClustersTest {
    private fun point(latitude: Double, longitude: Double, count: Int) = MapPoint(latitude, longitude, count, Unit)

    private val valencia = point(39.47, -0.38, 900)
    private val valenciaNorth = point(39.56, -0.51, 3500)
    private val milan = point(45.46, 9.19, 86)
    private val phuket = point(7.85, 98.34, 238)
    private val all = listOf(valencia, valenciaNorth, milan, phuket)

    @Test
    fun countsAddUpAtEveryZoom() {
        for (zoom in 2..19) {
            val clusters = clusterPoints(all, zoom.toDouble(), 40.0)
            assertEquals("zoom $zoom", all.sumOf { it.count }, clusters.sumOf { it.count })
            assertEquals("zoom $zoom", all.size, clusters.sumOf { it.points.size })
        }
    }

    @Test
    fun nearbyPlacesMergeWhenZoomedOutAndSplitWhenZoomedIn() {
        val spain = clusterPoints(all, 3.0, 40.0).single { valencia in it.points }
        assertEquals(listOf(valenciaNorth, valencia), spain.points)
        assertEquals(4400, spain.count)
        assertEquals(4, clusterPoints(all, 12.0, 40.0).size)
    }

    @Test
    fun clusterSitsAtTheCountWeightedMean() {
        val cluster = clusterPoints(listOf(point(40.0, 0.0, 3), point(40.1, 0.1, 1)), 4.0, 40.0).single()
        assertEquals(40.025, cluster.latitude, 1e-9)
        assertEquals(0.025, cluster.longitude, 1e-9)
    }

    @Test
    fun everyPlaceIsInOneGroupInReach() {
        val random = Random(3)
        val points = List(1_500) { point(random.nextDouble(-80.0, 80.0), random.nextDouble(-180.0, 180.0), random.nextInt(1, 50)) }
        for (zoom in listOf(2.0, 4.5, 7.0)) {
            val clusters = clusterPoints(points, zoom, 90.0)
            assertEquals("zoom $zoom", points.toSet(), clusters.flatMap { it.points }.toSet())
            assertEquals("zoom $zoom", points.size, clusters.sumOf { it.points.size })
            clusters.forEach { cluster ->
                val pixels = cluster.points.map { worldPixel(it.latitude, it.longitude, zoom) }
                assertTrue("zoom $zoom", pixels.maxOf { it.first } - pixels.minOf { it.first } < 180)
                assertTrue("zoom $zoom", pixels.maxOf { it.second } - pixels.minOf { it.second } < 180)
            }
        }
    }

    @Test
    fun aCityOnTheEdgeOfABiggerOneIsNotSplit() {
        val madrid = point(40.0, 0.0, 100)
        // One pixel is 0.088 degrees at this zoom, so the radius ends in the middle of these.
        val city = (0..9).map { point(40.0, 3.4 + it * 0.03, 10 - it) }
        val clusters = clusterPoints(listOf(madrid) + city, 4.0, 40.0)
        assertEquals(listOf(listOf(madrid), city.sortedByDescending { it.count }), clusters.map { it.points })
    }

    @Test
    fun labelsAreShort() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertEquals(listOf("999", "1.2k", "3k", "9.9k", "11k"), listOf(999, 1234, 3000, 9999, 11181).map(::clusterLabel))
            Locale.setDefault(Locale.forLanguageTag("es"))
            assertEquals("1,2k", clusterLabel(1234))
        } finally {
            Locale.setDefault(before)
        }
    }
}

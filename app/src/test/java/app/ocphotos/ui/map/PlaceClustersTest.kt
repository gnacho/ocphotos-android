package app.ocphotos.ui.map

import app.ocphotos.data.remote.dto.PlaceDto
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaceClustersTest {

    private val valencia = PlaceDto(lat = 39.47, lon = -0.38, count = 900)
    private val valenciaNorth = PlaceDto(lat = 39.56, lon = -0.51, count = 3500)
    private val milan = PlaceDto(lat = 45.46, lon = 9.19, count = 86)
    private val phuket = PlaceDto(lat = 7.85, lon = 98.34, count = 238)
    private val all = listOf(valencia, valenciaNorth, milan, phuket)

    @Test
    fun countsAddUpAtEveryZoom() {
        val total = all.sumOf { it.count }
        for (zoom in 2..19) {
            val clusters = clusterPlaces(all, zoom.toDouble(), 40.0)
            assertEquals("zoom $zoom", total, clusters.sumOf { it.count })
            assertEquals("zoom $zoom", all.size, clusters.sumOf { it.places.size })
        }
    }

    @Test
    fun nearbyPlacesMergeWhenZoomedOut() {
        // World view: the two Valencia places are ~15 km apart, a couple of pixels.
        val clusters = clusterPlaces(all, 3.0, 40.0)
        val spain = clusters.single { valencia in it.places }
        assertEquals(setOf(valencia, valenciaNorth), spain.places.toSet())
        assertEquals(4400, spain.count)
        // Thailand stays on its own.
        assertEquals(listOf(phuket), clusters.single { phuket in it.places }.places)
    }

    @Test
    fun placesSplitWhenZoomedIn() {
        assertEquals(4, clusterPlaces(all, 12.0, 40.0).size)
    }

    @Test
    fun clusterSitsAtTheCountWeightedMean() {
        val a = PlaceDto(lat = 40.0, lon = 0.0, count = 3)
        val b = PlaceDto(lat = 40.1, lon = 0.1, count = 1)
        val c = clusterPlaces(listOf(a, b), 4.0, 40.0).single()
        assertEquals(40.025, c.lat, 1e-9)
        assertEquals(0.025, c.lon, 1e-9)
    }

    @Test
    fun usesTheMeanPositionOfThePhotosWhenTheServerSendsIt() {
        val p = PlaceDto(lat = 39.56, lon = -0.51, count = 10, centerLat = 39.5588, centerLon = -0.5123)
        val c = clusterPlaces(listOf(p), 15.0, 40.0).single()
        assertEquals(39.5588, c.lat, 1e-9)
        assertEquals(-0.5123, c.lon, 1e-9)
    }

    @Test
    fun emptyListHasNoClusters() {
        assertEquals(emptyList<PlaceCluster>(), clusterPlaces(emptyList(), 5.0, 40.0))
    }

    @Test
    fun labelsFitInTheBubble() {
        assertEquals("999", clusterLabel(999))
        assertEquals("1.2k", clusterLabel(1234))
        assertEquals("3k", clusterLabel(3000))
        assertEquals("11k", clusterLabel(11181))
    }

    @Test
    fun groupingIsStableForTheSameZoom() {
        // Same places in any order, same zoom: same groups. The overlay passes them
        // presorted and relies on this to regroup without bubbles swapping places.
        for (zoom in listOf(2.0, 3.5, 7.25, 12.0)) {
            val a = clusterPlaces(all, zoom, 40.0)
            val b = clusterPlaces(all.reversed().sortedByDescending { it.count }, zoom, 40.0)
            assertEquals("zoom $zoom", a, b)
            assertEquals("zoom $zoom", a, clusterPlaces(all, zoom, 40.0))
        }
    }
}

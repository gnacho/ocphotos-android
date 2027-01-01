package app.ocphotos.ui.viewer

import app.ocphotos.data.toEntity
import app.ocphotos.testutil.assetDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// #107: a photo opened from a map place swipes through that place only.
class ViewerSetsTest {

    @Test
    fun `a set is found again by its key`() {
        val set = listOf(assetDto(1, 10).toEntity(), assetDto(2, 20).toEntity())
        val key = ViewerSets.put(set)
        assertEquals(set, ViewerSets.get(key))
        assertNull(ViewerSets.get(null))
        assertNull(ViewerSets.get("missing"))
    }

    @Test
    fun `old sets are dropped so the table does not grow`() {
        val first = ViewerSets.put(listOf(assetDto(1, 10).toEntity()))
        repeat(20) { ViewerSets.put(emptyList()) }
        assertNull(ViewerSets.get(first))
    }

    @Test
    fun `the set keeps its order and takes fresh copies from the timeline`() {
        val set = listOf(assetDto(3, 30).toEntity(), assetDto(1, 10).toEntity(), assetDto(9, 90, archived = true).toEntity())
        val timeline = listOf(
            assetDto(5, 50).toEntity(),
            assetDto(3, 30, favorite = true).toEntity(),
            assetDto(1, 10).toEntity(),
        )
        val scoped = scopedAssets(set, timeline)
        assertEquals(listOf(3L, 1L, 9L), scoped.map { it.id })
        assertTrue("favourite toggled in the viewer shows", scoped[0].favorite)
        assertTrue("a photo not in the timeline keeps its own copy", scoped[2].archived)
    }

    @Test
    fun `an empty timeline leaves the set as it came`() {
        val set = listOf(assetDto(1, 10).toEntity())
        assertEquals(set, scopedAssets(set, emptyList()))
    }

    @Test
    fun `the viewer route carries a set key only when opened from a list`() {
        assertEquals("viewer/7", viewerRoute(7))
        val set = listOf(assetDto(7, 70).toEntity())
        val route = viewerRoute(7, set)
        assertTrue(route.startsWith("viewer/7?set="))
        assertEquals(set, ViewerSets.get(route.substringAfter("set=")))
    }
}

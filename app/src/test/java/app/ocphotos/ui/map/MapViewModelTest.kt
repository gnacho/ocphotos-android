package app.ocphotos.ui.map

import app.ocphotos.data.local.AssetEntity
import app.ocphotos.data.remote.dto.PlaceDto
import app.ocphotos.data.toEntity
import app.ocphotos.testutil.assetDto
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

// #103: the map painted nothing until a 12 s GET /places answered, then downloaded
// 3 MB of /geo it only needed to open a place.
@OptIn(ExperimentalCoroutinesApi::class)
class MapViewModelTest {

    private val madrid = PlaceDto(40.42, -3.70, count = 2, coverId = 1, name = "Madrid")
    private val bcn = PlaceDto(41.39, 2.17, count = 1, coverId = 3)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.main() = Dispatchers.setMain(StandardTestDispatcher(testScheduler))

    @Test
    fun `cached places are on screen while the server is still answering`() = runTest {
        main()
        val server = CompletableDeferred<List<PlaceDto>>()
        val vm = MapViewModel(
            cachedPlaces = { listOf(madrid) },
            fetchPlaces = { server.await() },
            fetchPlaceAssets = { emptyList() },
        )
        runCurrent()
        assertEquals(listOf(madrid), vm.places.value)
        assertTrue("still refreshing", vm.loading.value)

        server.complete(listOf(madrid, bcn))
        advanceUntilIdle()
        assertEquals(listOf(madrid, bcn), vm.places.value)
        assertFalse(vm.loading.value)
        assertNull(vm.error.value)
    }

    @Test
    fun `a late cache read never replaces the fresh list`() = runTest {
        main()
        val cache = CompletableDeferred<List<PlaceDto>?>()
        val vm = MapViewModel(
            cachedPlaces = { cache.await() },
            fetchPlaces = { listOf(madrid, bcn) },
            fetchPlaceAssets = { emptyList() },
        )
        runCurrent()
        assertEquals(listOf(madrid, bcn), vm.places.value)
        cache.complete(listOf(madrid))
        advanceUntilIdle()
        assertEquals(listOf(madrid, bcn), vm.places.value)
    }

    @Test
    fun `a failing refresh keeps the cached places and reports the error`() = runTest {
        main()
        val vm = MapViewModel(
            cachedPlaces = { listOf(madrid) },
            fetchPlaces = { throw IOException("offline") },
            fetchPlaceAssets = { emptyList() },
        )
        advanceUntilIdle()
        assertEquals(listOf(madrid), vm.places.value)
        assertNotNull(vm.error.value)
        assertFalse(vm.loading.value)
    }

    @Test
    fun `a broken cache does not stop the map`() = runTest {
        main()
        val vm = MapViewModel(
            cachedPlaces = { throw IllegalStateException("corrupt") },
            fetchPlaces = { listOf(bcn) },
            fetchPlaceAssets = { emptyList() },
        )
        advanceUntilIdle()
        assertEquals(listOf(bcn), vm.places.value)
    }

    @Test
    fun `an identical fresh list does not emit a new value`() = runTest {
        main()
        val vm = MapViewModel(
            cachedPlaces = { listOf(madrid.copy(), bcn.copy()) },
            fetchPlaces = { listOf(madrid, bcn) },
            fetchPlaceAssets = { emptyList() },
        )
        val seen = mutableListOf<List<PlaceDto>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.places.collect { seen += it } }
        advanceUntilIdle()
        // empty start + one list: the markers are built once, not once per source
        assertEquals(listOf(emptyList(), listOf(madrid, bcn)), seen)
    }

    @Test
    fun `selecting a place asks the server for that place only`() = runTest {
        main()
        val asked = mutableListOf<PlaceDto>()
        val photos: List<AssetEntity> = listOf(assetDto(1, 10).toEntity(), assetDto(2, 20).toEntity())
        val vm = MapViewModel(
            cachedPlaces = { null },
            fetchPlaces = { listOf(madrid, bcn) },
            fetchPlaceAssets = { asked += it; photos },
        )
        advanceUntilIdle()
        vm.select(madrid)
        assertTrue(vm.selectedLoading.value)
        advanceUntilIdle()
        assertEquals(listOf(madrid), asked)
        assertEquals(madrid, vm.selected.value)
        assertEquals(listOf(1L, 2L), vm.selectedAssets.value.map { it.id })
        assertFalse(vm.selectedLoading.value)

        vm.clearSelection()
        assertNull(vm.selected.value)
        assertEquals(emptyList<AssetEntity>(), vm.selectedAssets.value)
    }

    @Test
    fun `a newer selection cancels the previous lookup`() = runTest {
        main()
        val slow = CompletableDeferred<List<AssetEntity>>()
        val vm = MapViewModel(
            cachedPlaces = { null },
            fetchPlaces = { listOf(madrid, bcn) },
            fetchPlaceAssets = { if (it == madrid) slow.await() else listOf(assetDto(3, 30).toEntity()) },
        )
        advanceUntilIdle()
        vm.select(madrid)
        runCurrent()
        vm.select(bcn)
        advanceUntilIdle()
        slow.complete(listOf(assetDto(1, 10).toEntity()))
        advanceUntilIdle()
        assertEquals(bcn, vm.selected.value)
        assertEquals(listOf(3L), vm.selectedAssets.value.map { it.id })
    }

    @Test
    fun `a failed place lookup is reported in the panel`() = runTest {
        main()
        val vm = MapViewModel(
            cachedPlaces = { null },
            fetchPlaces = { listOf(madrid) },
            fetchPlaceAssets = { throw IOException("boom") },
        )
        advanceUntilIdle()
        vm.select(madrid)
        advanceUntilIdle()
        assertNotNull(vm.selectedError.value)
        assertNull("the map error is for the list, not the panel", vm.error.value)
        assertFalse(vm.selectedLoading.value)
    }

    @Test
    fun `place label falls back to coordinates until the server names it`() {
        assertEquals("Madrid", placeLabel(madrid))
        assertEquals("41.390, 2.170", placeLabel(bcn))
        assertEquals("41.390, 2.170", placeLabel(bcn.copy(name = " ")))
    }
}


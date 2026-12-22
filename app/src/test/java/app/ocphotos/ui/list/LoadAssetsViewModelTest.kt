package app.ocphotos.ui.list

import app.ocphotos.data.toEntity
import app.ocphotos.testutil.assetDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

// #33 gave the stale-data banner a retry action, which needs a reload the view model
// can actually perform more than once.
@OptIn(ExperimentalCoroutinesApi::class)
class LoadAssetsViewModelTest {

    @Test
    fun `reload clears the previous error and refetches`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var attempt = 0
        val vm = LoadAssetsViewModel {
            attempt++
            if (attempt == 1) throw IOException("boom") else listOf(assetDto(1, 10).toEntity())
        }

        advanceUntilIdle()
        assertNotNull("the first load failed, so an error must be exposed", vm.error.value)
        assertEquals(emptyList<Any>(), vm.assets.value)
        assertEquals(false, vm.loading.value)

        vm.reload()
        advanceUntilIdle()

        assertNull("a successful retry must clear the error", vm.error.value)
        assertEquals(listOf(1L), vm.assets.value.map { it.id })
        assertEquals(false, vm.loading.value)
        assertEquals(2, attempt)
        Dispatchers.resetMain()
    }

    @Test
    fun `a failing reload keeps the items already on screen`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var attempt = 0
        val vm = LoadAssetsViewModel {
            attempt++
            if (attempt == 1) listOf(assetDto(1, 10).toEntity()) else throw IOException("boom")
        }

        advanceUntilIdle()
        assertEquals(listOf(1L), vm.assets.value.map { it.id })

        vm.reload()
        advanceUntilIdle()

        // The whole point of the banner: content stays, and the failure is reported
        // instead of being swallowed.
        assertEquals(listOf(1L), vm.assets.value.map { it.id })
        assertNotNull(vm.error.value)
        Dispatchers.resetMain()
    }
}

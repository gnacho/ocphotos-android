package app.ocphotos.ui.timeline

import app.ocphotos.testutil.FakePhotosApi
import app.ocphotos.testutil.buildRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Test
import app.ocphotos.R
import app.ocphotos.util.UiError

@OptIn(ExperimentalCoroutinesApi::class)
class TimelineViewModelTest {

    @Test
    fun `sync failure sets an error instead of crashing`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi().apply { failAssets = true }
        val vm = TimelineViewModel(buildRepository(api))

        advanceUntilIdle()

        assertEquals(UiError(R.string.error_generic), vm.syncError.value)
        assertEquals(false, vm.syncing.value)
        Dispatchers.resetMain()
    }

    // #33: the stale-data banner must not outlive the problem. A sync that succeeds
    // outside this view model (the periodic worker, a manual rebuild) has to clear it.
    @Test
    fun `a sync that succeeds elsewhere clears the stale warning`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi().apply { failAssets = true }
        val repo = buildRepository(api)
        val vm = TimelineViewModel(repo)

        advanceUntilIdle()
        assertEquals(UiError(R.string.error_generic), vm.syncError.value)

        // The background worker goes through the same repository entry point.
        api.failAssets = false
        repo.sync()
        advanceUntilIdle()

        assertEquals(null, vm.syncError.value)
        Dispatchers.resetMain()
    }

    @Test
    fun `the error survives until something actually succeeds`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi().apply { failAssets = true }
        val repo = buildRepository(api)
        val vm = TimelineViewModel(repo)

        advanceUntilIdle()
        vm.sync()
        advanceUntilIdle()

        // Still failing: hiding the warning here would be the original bug again.
        assertEquals(UiError(R.string.error_generic), vm.syncError.value)
        Dispatchers.resetMain()
    }
}

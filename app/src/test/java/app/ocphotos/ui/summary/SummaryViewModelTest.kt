package app.ocphotos.ui.summary

import app.ocphotos.R
import app.ocphotos.data.toEntity
import app.ocphotos.data.remote.dto.MemoriesResponse
import app.ocphotos.testutil.FakePhotosApi
import app.ocphotos.testutil.assetDto
import app.ocphotos.testutil.buildRepository
import app.ocphotos.util.UiError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

@OptIn(ExperimentalCoroutinesApi::class)
class SummaryViewModelTest {

    private val api = FakePhotosApi()

    /** Local noon of the given date, in Unix seconds (the grouping uses local years). */
    private fun at(year: Int, month: Int = 1, day: Int = 1): Long =
        Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day, 12, 0)
        }.timeInMillis / 1000

    private val now = at(2027, 1, 1)

    private fun TestScope.viewModel(): SummaryViewModel {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        return SummaryViewModel(buildRepository(api), nowSeconds = { now })
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `on this day memories become one page per year, most recent first`() = runTest {
        api.highlightsResult = MemoriesResponse(
            scope = "day",
            assets = listOf(
                assetDto(1, at(2026)),
                assetDto(2, at(2026, 1, 2)),
                assetDto(3, at(2020)),
                assetDto(4, at(2024)),
            ),
        )
        val vm = viewModel()

        advanceUntilIdle()

        val state = vm.state.value
        assertFalse(state.loading)
        assertEquals(MemoryScope.DAY, state.scope)
        assertEquals(listOf(2026, 2024, 2020), state.groups.map { it.year })
        assertEquals(listOf(1, 3, 7), state.groups.map { it.yearsAgo })
        assertEquals(2, state.groups.first().count)
        // The cover is the latest photo of the year.
        assertEquals(2L, state.groups.first().cover.id)
    }

    @Test
    fun `the oldest photos fallback reads from the first year`() = runTest {
        api.highlightsResult = MemoriesResponse(
            scope = "oldest",
            assets = listOf(assetDto(1, at(2005)), assetDto(2, at(2003))),
        )
        val vm = viewModel()

        advanceUntilIdle()

        assertEquals(MemoryScope.OLDEST, vm.state.value.scope)
        assertEquals(listOf(2003, 2005), vm.state.value.groups.map { it.year })
    }

    @Test
    fun `the month fallback is reported as such`() = runTest {
        api.highlightsResult = MemoriesResponse(scope = "month", assets = listOf(assetDto(1, at(2025, 1, 20))))
        val vm = viewModel()

        advanceUntilIdle()

        assertEquals(MemoryScope.MONTH, vm.state.value.scope)
        assertEquals(listOf(2), vm.state.value.groups.map { it.yearsAgo })
    }

    @Test
    fun `the carousel is capped`() {
        val assets = (0 until 30).map { assetDto(it.toLong(), at(1990 + it)).toEntity() }

        val groups = SummaryViewModel.groupByYear(assets, MemoryScope.DAY, now)

        assertEquals(SummaryViewModel.MAX_GROUPS, groups.size)
        assertEquals(2019, groups.first().year)
    }

    @Test
    fun `stays loading while the slow endpoint answers`() = runTest {
        api.highlightsResult = MemoriesResponse(scope = "day", assets = listOf(assetDto(1, at(2026))))
        api.onHighlights = { delay(5_000) }
        val vm = viewModel()

        runCurrent()
        assertTrue(vm.state.value.loading)
        assertTrue(vm.state.value.groups.isEmpty())

        advanceUntilIdle()
        assertFalse(vm.state.value.loading)
        assertEquals(1, vm.state.value.groups.size)
    }

    @Test
    fun `an empty library leaves no pages and no error`() = runTest {
        api.highlightsResult = MemoriesResponse(scope = "oldest", assets = emptyList())
        val vm = viewModel()

        advanceUntilIdle()

        assertTrue(vm.state.value.groups.isEmpty())
        assertNull(vm.state.value.error)
        assertFalse(vm.state.value.loading)
    }

    @Test
    fun `opening syncs once per process, silently`() = runTest {
        api.failAssets = true
        val repo = buildRepository(api)
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val vm = SummaryViewModel(repo, nowSeconds = { now })
        advanceUntilIdle()

        assertEquals(1, api.assetPages)
        assertNull(vm.state.value.error)

        // After a successful sync, a new Summary does not start another one.
        api.failAssets = false
        repo.sync()
        val afterSync = api.assetPages
        SummaryViewModel(repo, nowSeconds = { now })
        advanceUntilIdle()
        assertEquals(afterSync, api.assetPages)
    }

    @Test
    fun `a failure shows an error and retry recovers`() = runTest {
        api.failHighlights = true
        val vm = viewModel()
        advanceUntilIdle()

        assertEquals(UiError(R.string.error_generic), vm.state.value.error)
        assertFalse(vm.state.value.loading)

        api.failHighlights = false
        api.highlightsResult = MemoriesResponse(scope = "day", assets = listOf(assetDto(1, at(2026))))
        vm.load()
        advanceUntilIdle()

        assertNull(vm.state.value.error)
        assertEquals(1, vm.state.value.groups.size)
    }

    @Test
    fun `years ago counts elapsed time, not calendar years`() {
        val day = 24 * 3600L
        val now = java.time.ZonedDateTime.of(2027, 1, 1, 10, 0, 0, 0, java.time.ZoneOffset.UTC).toEpochSecond()
        assertEquals(0, SummaryViewModel.yearsAgo(now - 2 * day, now))
        assertEquals(1, SummaryViewModel.yearsAgo(now - 367 * day, now))
        assertEquals(1, SummaryViewModel.yearsAgo(now - 362 * day, now))
        assertEquals(3, SummaryViewModel.yearsAgo(now - (3 * 365 + 1) * day, now))
        assertEquals(0, SummaryViewModel.yearsAgo(now + day, now))
    }
}

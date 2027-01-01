package app.ocphotos.ui.summary

import app.ocphotos.R
import app.ocphotos.data.remote.dto.StatsResponse
import app.ocphotos.data.repo.PhotosRepository
import app.ocphotos.data.session.Session
import app.ocphotos.data.summary.InMemorySummaryStore
import app.ocphotos.testutil.FakeAlbumDao
import app.ocphotos.testutil.FakeAssetDao
import app.ocphotos.testutil.FakePhotosApi
import app.ocphotos.testutil.FakeSessionStore
import app.ocphotos.testutil.albumDto
import app.ocphotos.testutil.assetDto
import app.ocphotos.data.toEntity
import app.ocphotos.data.remote.dto.TagDto
import app.ocphotos.util.UiError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SummaryViewModelTest {

    private val now = 1_800_000_000L
    private val api = FakePhotosApi()
    private val albumDao = FakeAlbumDao()
    private val store = InMemorySummaryStore()

    private fun repo(): PhotosRepository = PhotosRepository(
        sessionStore = FakeSessionStore(),
        assetDao = FakeAssetDao(),
        albumDao = albumDao,
        apiFactory = { api },
        httpClient = OkHttpClient(),
        onCredentialsChange = {},
        summaryStore = store,
        nowSeconds = { now },
    ).also { it.bind(Session("https://test.example.com", "user", "token")) }

    private fun TestScope.viewModel(repository: PhotosRepository = repo()): SummaryViewModel {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        return SummaryViewModel(repository, nowSeconds = { now })
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `shows the server figures with videos split from photos`() = runTest {
        api.statsResult = StatsResponse(assets = 64086, videos = 2566, favorites = 12, geo = 11360)
        api.tagsResult = listOf(TagDto("beach", 3), TagDto("family", 5))
        albumDao.upsertAll(listOf(albumDto(1, "Trip").toEntity(), albumDto(2, "Home").toEntity()))
        val vm = viewModel()

        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(LibraryFigures(photos = 61520, videos = 2566, favorites = 12, geotagged = 11360), state.figures)
        assertEquals(2, state.albums)
        assertEquals(2, state.tags)
        assertEquals(now, state.figuresAt)
        assertFalse(state.loading)
        assertNull(state.error)
        assertFalse(state.showingCached)
    }

    @Test
    fun `offline keeps the last known figures and says so`() = runTest {
        store.saveStats(StatsResponse(assets = 100, videos = 10, favorites = 3, geo = 40), at = now - 3600)
        store.saveTagCount(7)
        api.failStats = true
        api.failTags = true
        api.failAssets = true
        val vm = viewModel()

        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(LibraryFigures(photos = 90, videos = 10, favorites = 3, geotagged = 40), state.figures)
        assertEquals(now - 3600, state.figuresAt)
        assertEquals(7, state.tags)
        assertEquals(UiError(R.string.error_generic), state.error)
        assertTrue(state.showingCached)
    }

    @Test
    fun `an error without cache leaves no figures and stops loading`() = runTest {
        api.failStats = true
        val vm = viewModel()

        advanceUntilIdle()

        val state = vm.state.value
        assertNull(state.figures)
        assertFalse(state.loading)
        assertEquals(UiError(R.string.error_generic), state.error)
        assertFalse(state.showingCached)
    }

    @Test
    fun `a slow memories answer does not hold the figures`() = runTest {
        api.statsResult = StatsResponse(assets = 5)
        api.onThisDayResult = listOf(assetDto(1, takenAt = 1))
        api.onOnThisDay = { delay(5_000) }
        val vm = viewModel()

        runCurrent()
        assertEquals(5L, vm.state.value.figures?.total)
        assertTrue(vm.state.value.onThisDay.isEmpty())

        advanceUntilIdle()
        assertEquals(listOf(1L), vm.state.value.onThisDay.map { it.id })
    }

    @Test
    fun `a failing memories call only hides the strip`() = runTest {
        api.statsResult = StatsResponse(assets = 5)
        api.failOnThisDay = true
        val vm = viewModel()

        advanceUntilIdle()

        assertTrue(vm.state.value.onThisDay.isEmpty())
        assertNull(vm.state.value.error)
    }

    @Test
    fun `opening syncs when never synced and records the time`() = runTest {
        val vm = viewModel()

        advanceUntilIdle()

        assertEquals(1, api.assetPages)
        assertEquals(now, vm.state.value.lastSyncAt)
        assertFalse(vm.state.value.syncing)
    }

    @Test
    fun `opening does not sync again right after a recent sync`() = runTest {
        store.markSynced(now - 60)
        viewModel()

        advanceUntilIdle()

        assertEquals(0, api.assetPages)
    }

    @Test
    fun `a failed manual sync reports the error and keeps the last sync time`() = runTest {
        store.markSynced(now - 60)
        api.failAssets = true
        val vm = viewModel()
        advanceUntilIdle()

        vm.sync()
        advanceUntilIdle()

        assertEquals(UiError(R.string.error_generic), vm.state.value.syncError)
        assertEquals(now - 60, vm.state.value.lastSyncAt)
    }

    @Test
    fun `signing out forgets the cached figures`() = runTest {
        val repository = repo()
        store.saveStats(StatsResponse(assets = 100), at = now)
        store.markSynced(now)

        repository.logout()

        val cache = store.summary.first()
        assertNull(cache.stats)
        assertNull(cache.lastSyncAt)
    }
}

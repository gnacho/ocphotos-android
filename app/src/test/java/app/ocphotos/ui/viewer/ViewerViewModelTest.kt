package app.ocphotos.ui.viewer

import app.ocphotos.data.toEntity
import app.ocphotos.testutil.FakePhotosApi
import app.ocphotos.testutil.FakeAssetDao
import app.ocphotos.testutil.assetDto
import app.ocphotos.testutil.buildRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import app.ocphotos.R
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class ViewerViewModelTest {

    @Test
    fun `ready stays false until the timeline emits`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val dao = FakeAssetDao()
        dao.items[1] = assetDto(1, 100).toEntity()
        val vm = ViewerViewModel(buildRepository(FakePhotosApi(), dao), 1)

        assertFalse(vm.ready.value)
        advanceUntilIdle()
        assertTrue(vm.ready.value)
        Dispatchers.resetMain()
    }

    @Test
    fun `toggle favorite calls api`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val dao = FakeAssetDao()
        dao.items[1] = assetDto(1, 100).toEntity()
        val api = FakePhotosApi()
        api.assetTagsResult = listOf("pets")
        val vm = ViewerViewModel(buildRepository(api, dao), 1)

        advanceUntilIdle()
        val asset = vm.assets.value.first { it.id == 1L }

        vm.loadTags(asset)
        advanceUntilIdle()
        assertEquals(listOf("pets"), vm.tags.value)

        vm.toggleFavorite(asset)
        advanceUntilIdle()

        assertEquals(listOf(1L to true), api.favoriteCalls)
        Dispatchers.resetMain()
    }

    @Test
    fun `add tag calls api and updates list`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val dao = FakeAssetDao()
        dao.items[1] = assetDto(1, 100).toEntity()
        val api = FakePhotosApi()
        val vm = ViewerViewModel(buildRepository(api, dao), 1)

        advanceUntilIdle()
        val asset = vm.assets.value.first()

        vm.addTag(asset, " beach ")
        advanceUntilIdle()

        assertEquals(listOf("beach"), vm.tags.value)
        assertEquals(listOf(1L to "beach"), api.addTagCalls)
        Dispatchers.resetMain()
    }

    @Test
    fun `remove tag calls api and updates list`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val dao = FakeAssetDao()
        dao.items[1] = assetDto(1, 100).toEntity()
        val api = FakePhotosApi()
        api.assetTagsResult = listOf("pets", "beach")
        val vm = ViewerViewModel(buildRepository(api, dao), 1)

        advanceUntilIdle()
        val asset = vm.assets.value.first()

        vm.loadTags(asset)
        advanceUntilIdle()
        vm.removeTag(asset, "pets")
        advanceUntilIdle()

        assertEquals(listOf("beach"), vm.tags.value)
        assertEquals(listOf(1L to "pets"), api.removeTagCalls)
        assertTrue(api.addTagCalls.isEmpty())
        Dispatchers.resetMain()
    }

    // #89: opened from the archive, the viewer pages over the archive and shows the
    // archived photo with its current state instead of "Photo not found".
    @Test
    fun `a set pages over its own photos, archived ones included`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val dao = FakeAssetDao()
        dao.items[1] = assetDto(1, 100).toEntity()
        dao.items[2] = assetDto(2, 200, archived = true, favorite = true).toEntity()
        dao.items[3] = assetDto(3, 300, archived = true).toEntity()
        val stale = listOf(assetDto(3, 300, archived = true).toEntity(), assetDto(2, 200, archived = true).toEntity())
        val vm = ViewerViewModel(buildRepository(FakePhotosApi(), dao), 2, stale)

        assertTrue(vm.ready.value)
        advanceUntilIdle()
        assertEquals(listOf(3L, 2L), vm.assets.value.map { it.id })
        assertTrue("fresh copy of an archived photo", vm.assets.value[1].favorite)
        Dispatchers.resetMain()
    }

    private fun TestScope.failingViewer(tags: List<String> = emptyList()): Triple<ViewerViewModel, FakePhotosApi, MutableList<ViewerMessage>> {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val dao = FakeAssetDao()
        dao.items[1] = assetDto(1, 100).toEntity()
        val api = FakePhotosApi()
        api.assetTagsResult = tags
        api.failActions = IOException("offline")
        val vm = ViewerViewModel(buildRepository(api, dao), 1)
        val messages = mutableListOf<ViewerMessage>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.messages.toList(messages) }
        return Triple(vm, api, messages)
    }

    // #90: a failed favourite shows a message and the heart goes back.
    @Test
    fun `a failed favorite is reported and reverted`() = runTest {
        val (vm, api, messages) = failingViewer()
        advanceUntilIdle()
        vm.toggleFavorite(vm.assets.value.first())
        advanceUntilIdle()

        assertEquals(listOf(1L to true), api.favoriteCalls)
        assertFalse(vm.assets.value.first().favorite)
        assertEquals(listOf(R.string.viewer_favorite_failed), messages.map { it.messageRes })
        Dispatchers.resetMain()
    }

    @Test
    fun `a failed archive is reported and reverted`() = runTest {
        val (vm, _, messages) = failingViewer()
        advanceUntilIdle()
        vm.toggleArchived(vm.assets.value.first())
        advanceUntilIdle()

        assertFalse(vm.assets.value.first().archived)
        assertEquals(listOf(R.string.viewer_archive_failed), messages.map { it.messageRes })
        Dispatchers.resetMain()
    }

    @Test
    fun `a successful favorite stays on even before the mirror emits`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val dao = FakeAssetDao()
        dao.items[1] = assetDto(1, 100).toEntity()
        val vm = ViewerViewModel(buildRepository(FakePhotosApi(), dao), 1)
        advanceUntilIdle()
        vm.toggleFavorite(vm.assets.value.first())
        advanceUntilIdle()

        assertTrue(vm.assets.value.first().favorite)
        Dispatchers.resetMain()
    }

    @Test
    fun `a failed tag change leaves the list as it was`() = runTest {
        val (vm, api, messages) = failingViewer(tags = listOf("pets", "beach"))
        advanceUntilIdle()
        val asset = vm.assets.value.first()
        vm.loadTags(asset)
        advanceUntilIdle()

        vm.addTag(asset, "sea")
        advanceUntilIdle()
        assertEquals(listOf("pets", "beach"), vm.tags.value)

        vm.removeTag(asset, "pets")
        advanceUntilIdle()
        assertEquals(listOf("pets", "beach"), vm.tags.value)

        assertEquals(listOf(1L to "sea"), api.addTagCalls)
        assertEquals(listOf(1L to "pets"), api.removeTagCalls)
        assertEquals(listOf(R.string.viewer_tag_failed, R.string.viewer_tag_failed), messages.map { it.messageRes })
        Dispatchers.resetMain()
    }

    @Test
    fun `a failed add to album is reported`() = runTest {
        val (vm, _, messages) = failingViewer()
        advanceUntilIdle()
        vm.addToAlbum(vm.assets.value.first(), 5)
        advanceUntilIdle()

        assertEquals(listOf(R.string.viewer_album_failed), messages.map { it.messageRes })
        assertEquals(R.string.error_network, messages.single().error.messageRes)
        Dispatchers.resetMain()
    }

    @Test
    fun `patches override the stored values and empty patches change nothing`() {
        val assets = listOf(assetDto(1, 10).toEntity(), assetDto(2, 20, favorite = true).toEntity())
        assertEquals(assets, applyPatches(assets, emptyMap()))
        val patched = applyPatches(assets, mapOf(1L to AssetPatch(archived = true), 2L to AssetPatch(favorite = false)))
        assertTrue(patched[0].archived)
        assertFalse(patched[0].favorite)
        assertFalse(patched[1].favorite)
    }
}

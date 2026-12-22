package app.ocphotos.data.repo

import app.ocphotos.data.local.AlbumEntity
import app.ocphotos.data.toEntity
import app.ocphotos.testutil.FakeAlbumDao
import app.ocphotos.testutil.FakeAssetDao
import app.ocphotos.testutil.FakePhotosApi
import app.ocphotos.testutil.assetDto
import app.ocphotos.testutil.buildRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// Regression cover for #33: when the server library is reindexed, the cached ids are gone
// and every thumbnail answers 404, which paints a grid of blank cells. Rebuilding the local
// mirror has to actually drop the stale rows, not merge on top of them.
@OptIn(ExperimentalCoroutinesApi::class)
class ResetLocalMirrorTest {

    @Test
    fun `reset drops stale rows and refetches the server list`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi()
        val assetDao = FakeAssetDao()
        val albumDao = FakeAlbumDao()

        // Mirror from before the reindex: ids that no longer exist upstream.
        listOf(assetDto(9001, 100), assetDto(9002, 90)).forEach {
            assetDao.items[it.id] = it.toEntity()
        }
        albumDao.items[777] = AlbumEntity(id = 777, name = "old", count = 0, createdAt = 777, coverId = null)

        // What the server actually serves now.
        api.all.addAll(listOf(assetDto(1, 50), assetDto(2, 40)))

        val synced = repoWith(api, assetDao, albumDao).resetLocalMirror()

        assertEquals(2, synced)
        assertEquals(listOf(1L, 2L), assetDao.items.keys.toList())
        assertTrue("the stale mirror must be cleared", assetDao.clearCalls >= 1)
        assertTrue("albums must be cleared too", albumDao.clearCalls >= 1)
        Dispatchers.resetMain()
    }

    @Test
    fun `reset on an empty server leaves nothing behind`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi()
        val assetDao = FakeAssetDao()
        assetDao.items[9001] = assetDto(9001, 100).toEntity()

        val synced = repoWith(api, assetDao, FakeAlbumDao()).resetLocalMirror()

        // Server has no assets: the mirror must end up empty instead of keeping ghosts
        // whose thumbnails can only 404.
        assertEquals(0, synced)
        assertEquals(emptyList<Long>(), assetDao.items.keys.toList())
        Dispatchers.resetMain()
    }

    private fun repoWith(api: FakePhotosApi, assetDao: FakeAssetDao, albumDao: FakeAlbumDao) =
        buildRepository(api = api, assetDao = assetDao, albumDao = albumDao)
}

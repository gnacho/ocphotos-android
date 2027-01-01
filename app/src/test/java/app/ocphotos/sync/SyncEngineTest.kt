package app.ocphotos.sync

import app.ocphotos.data.toEntity
import app.ocphotos.testutil.FakeAlbumDao
import app.ocphotos.testutil.FakeAssetDao
import app.ocphotos.testutil.FakePhotosApi
import app.ocphotos.testutil.assetDto
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncEngineTest {

    private fun engine(api: FakePhotosApi, dao: FakeAssetDao): SyncEngine =
        SyncEngine(api, dao, FakeAlbumDao())

    @Test
    fun `paginates keyset until exhausted and reconciles`() = runTest {
        val api = FakePhotosApi()
        // 1200 assets, takenAt descending, id descending (like the backend order).
        api.all.addAll((1..1200).map { assetDto(id = it.toLong(), takenAt = 1201L - it) })
        val dao = FakeAssetDao()

        val count = engine(api, dao).fullSync(limit = 500)

        assertEquals(1200, count)
        assertEquals(1200, dao.items.size)
        // The full list is upserted (not just the last page).
        assertEquals(1200, dao.lastUpsert.size)
        // Nothing is stale, so no delete statement is issued.
        assertTrue(dao.deleteByIdsCalls.isEmpty())
    }

    @Test
    fun `empty index clears instead of upserting`() = runTest {
        val api = FakePhotosApi()
        val dao = FakeAssetDao()

        val count = engine(api, dao).fullSync()

        assertEquals(0, count)
        assertEquals(1, dao.clearCalls)
        assertTrue(dao.deleteByIdsCalls.isEmpty())
    }

    @Test
    fun `stale assets are deleted by id`() = runTest {
        val api = FakePhotosApi()
        api.all.addAll(listOf(assetDto(1, 100), assetDto(2, 90)))
        val dao = FakeAssetDao()
        // Seed a stale asset that is not in the remote index.
        dao.items[999] = assetDto(999, 5).toEntity()

        engine(api, dao).fullSync()

        assertEquals(2, dao.items.size)
        assertTrue(999L !in dao.items)
        assertEquals(listOf(listOf(999L)), dao.deleteByIdsCalls)
    }

    @Test
    fun `deletes stale assets in bounded chunks so SQLite variables stay under its limit`() = runTest {
        // Regression #60: one DELETE ... WHERE id NOT IN (64263 ids) exceeded the
        // bound variables in a statement and failed every sync of a large library.
        val api = FakePhotosApi()
        api.all.addAll(listOf(assetDto(1, 100), assetDto(2, 90)))
        val dao = FakeAssetDao()
        (1000L..2199L).forEach { dao.items[it] = assetDto(it, 10).toEntity() }

        engine(api, dao).fullSync()

        assertEquals(setOf(1L, 2L), dao.items.keys)
        assertEquals(listOf(500, 500, 200), dao.deleteByIdsCalls.map { it.size })
        assertEquals(1200, dao.deleteByIdsCalls.flatten().toSet().size)
    }

    @Test
    fun `archived assets are mirrored too`() = runTest {
        val api = FakePhotosApi()
        api.all.addAll(listOf(assetDto(1, 100), assetDto(2, 90, archived = true), assetDto(3, 80, archived = true)))
        val dao = FakeAssetDao()
        dao.items[2] = assetDto(2, 90, archived = true).toEntity()
        dao.items[9] = assetDto(9, 5, archived = true).toEntity()

        engine(api, dao).fullSync(limit = 1)

        assertEquals(setOf(1L, 2L, 3L), dao.items.keys)
        assertEquals(listOf(2L, 3L), dao.archived().first().map { it.id })
    }
}

package app.ocphotos.sync

import app.ocphotos.data.toEntity
import app.ocphotos.data.local.AlbumDao
import app.ocphotos.data.local.AssetDao
import app.ocphotos.data.local.AssetEntity
import app.ocphotos.data.remote.PhotosApi

// Pure sync logic (testable with fakes). Walks the keyset-paginated /assets
// endpoint (before_taken/before_id, order takenAt DESC, id DESC) until exhausted,
// then reconciles the local Room mirror.
class SyncEngine(
    private val api: PhotosApi,
    private val assetDao: AssetDao,
    private val albumDao: AlbumDao,
) {
    companion object {
        // SQLite caps the bound variables in one statement (999 on Android), so
        // deleting stale ids one statement per id still has to be chunked. Passing
        // the whole remote index to a NOT IN (...) query broke sync past ~999 assets.
        const val DELETE_CHUNK = 500
    }

    suspend fun fullSync(limit: Int = 500): Int {
        // A page never mixes archived assets with the rest, so each kind is walked apart.
        // Without the archived ones, the reconciliation below deleted them from the mirror.
        val active = allPages(limit, archived = null)
        val all = active + allPages(limit, archived = 1)

        // Empty-index guard: deleting the difference against an empty remote index
        // would wipe the local mirror.
        if (all.isEmpty()) {
            assetDao.clear()
        } else {
            val existing = assetDao.allIds()
            assetDao.upsertAll(all)
            val keep = all.mapTo(HashSet()) { it.id }
            existing
                .filterNot { it in keep }
                .chunked(DELETE_CHUNK)
                .forEach { assetDao.deleteByIds(it) }
        }
        return active.size
    }

    private suspend fun allPages(limit: Int, archived: Int?): List<AssetEntity> {
        val all = mutableListOf<AssetEntity>()
        var beforeTaken: Long? = null
        var beforeId: Long? = null

        while (true) {
            val resp = api.assets(beforeTaken = beforeTaken, beforeId = beforeId, limit = limit, archived = archived)
            val batch = resp.assets.map { it.toEntity() }
            if (batch.isEmpty()) break
            all += batch
            val last = batch.last()
            beforeTaken = last.takenAt
            beforeId = last.id
            if (batch.size < limit) break
        }
        return all
    }

    suspend fun refreshAlbums() {
        albumDao.replaceAll(api.albums().albums.map { it.toEntity() })
    }
}

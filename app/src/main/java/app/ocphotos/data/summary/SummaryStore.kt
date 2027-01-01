package app.ocphotos.data.summary

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.ocphotos.data.remote.dto.StatsResponse
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * Last known library figures, kept so the Summary screen still has something to
 * show offline. Timestamps are Unix seconds, like the rest of the app.
 */
data class CachedSummary(
    val stats: StatsResponse? = null,
    val statsAt: Long? = null,
    val tagCount: Int? = null,
    val lastSyncAt: Long? = null,
)

interface SummaryStore {
    val summary: Flow<CachedSummary>
    suspend fun saveStats(stats: StatsResponse, at: Long)
    suspend fun saveTagCount(count: Int)
    suspend fun markSynced(at: Long)
    suspend fun clear()
}

class InMemorySummaryStore : SummaryStore {
    private val state = MutableStateFlow(CachedSummary())
    override val summary: Flow<CachedSummary> = state

    override suspend fun saveStats(stats: StatsResponse, at: Long) {
        state.value = state.value.copy(stats = stats, statsAt = at)
    }

    override suspend fun saveTagCount(count: Int) {
        state.value = state.value.copy(tagCount = count)
    }

    override suspend fun markSynced(at: Long) {
        state.value = state.value.copy(lastSyncAt = at)
    }

    override suspend fun clear() {
        state.value = CachedSummary()
    }
}

private val Context.summaryDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "summary")

class DataStoreSummaryStore(private val context: Context) : SummaryStore {
    private val keyAssets = longPreferencesKey("assets")
    private val keyVideos = longPreferencesKey("videos")
    private val keyFavorites = longPreferencesKey("favorites")
    private val keyGeo = longPreferencesKey("geo")
    private val keyExifPending = longPreferencesKey("exif_pending")
    private val keyStatsAt = longPreferencesKey("stats_at")
    private val keyTagCount = intPreferencesKey("tag_count")
    private val keyLastSync = longPreferencesKey("last_sync")

    override val summary: Flow<CachedSummary> = context.summaryDataStore.data.map { prefs ->
        val statsAt = prefs[keyStatsAt]
        CachedSummary(
            stats = statsAt?.let {
                StatsResponse(
                    assets = prefs[keyAssets] ?: 0,
                    favorites = prefs[keyFavorites] ?: 0,
                    geo = prefs[keyGeo] ?: 0,
                    exifPending = prefs[keyExifPending] ?: 0,
                    videos = prefs[keyVideos] ?: 0,
                )
            },
            statsAt = statsAt,
            tagCount = prefs[keyTagCount],
            lastSyncAt = prefs[keyLastSync],
        )
    }

    override suspend fun saveStats(stats: StatsResponse, at: Long) {
        context.summaryDataStore.edit {
            it[keyAssets] = stats.assets
            it[keyVideos] = stats.videos
            it[keyFavorites] = stats.favorites
            it[keyGeo] = stats.geo
            it[keyExifPending] = stats.exifPending
            it[keyStatsAt] = at
        }
    }

    override suspend fun saveTagCount(count: Int) {
        context.summaryDataStore.edit { it[keyTagCount] = count }
    }

    override suspend fun markSynced(at: Long) {
        context.summaryDataStore.edit { it[keyLastSync] = at }
    }

    override suspend fun clear() {
        context.summaryDataStore.edit { it.clear() }
    }
}

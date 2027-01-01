package app.ocphotos.ui.summary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.ocphotos.data.local.AssetEntity
import app.ocphotos.data.remote.dto.StatsResponse
import app.ocphotos.data.repo.PhotosRepository
import app.ocphotos.util.UiError
import app.ocphotos.util.friendlyError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Library figures as the Summary shows them. `photos` excludes videos. */
data class LibraryFigures(
    val photos: Long,
    val videos: Long,
    val favorites: Long,
    val geotagged: Long,
) {
    val total: Long get() = photos + videos

    companion object {
        // `assets` counts every item, videos included (ocapps store Stats).
        fun from(stats: StatsResponse) = LibraryFigures(
            photos = (stats.assets - stats.videos).coerceAtLeast(0),
            videos = stats.videos,
            favorites = stats.favorites,
            geotagged = stats.geo,
        )
    }
}

data class SummaryUiState(
    /** Last known figures (fresh or cached); null when they were never fetched. */
    val figures: LibraryFigures? = null,
    /** When `figures` were fetched from the server, Unix seconds. */
    val figuresAt: Long? = null,
    val albums: Int = 0,
    val tags: Int? = null,
    val lastSyncAt: Long? = null,
    /** Stats request in flight. */
    val loading: Boolean = true,
    /** Latest stats refresh failed. With cached figures this means "offline". */
    val error: UiError? = null,
    val syncing: Boolean = false,
    val syncError: UiError? = null,
    val onThisDay: List<AssetEntity> = emptyList(),
) {
    val showingCached: Boolean get() = error != null && figures != null
}

class SummaryViewModel(
    private val repository: PhotosRepository,
    private val nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 },
) : ViewModel() {

    private val loading = MutableStateFlow(true)
    private val error = MutableStateFlow<UiError?>(null)
    private val syncing = MutableStateFlow(false)
    private val syncError = MutableStateFlow<UiError?>(null)
    private val onThisDay = MutableStateFlow<List<AssetEntity>>(emptyList())

    private val local = combine(
        repository.summaryCache,
        repository.albumCount,
        onThisDay,
    ) { cache, albums, memories -> Triple(cache, albums, memories) }

    private data class Status(
        val loading: Boolean,
        val error: UiError?,
        val syncing: Boolean,
        val syncError: UiError?,
    )

    private val status = combine(loading, error, syncing, syncError, ::Status)

    val state: StateFlow<SummaryUiState> = combine(local, status) { (cache, albums, memories), st ->
        SummaryUiState(
            figures = cache.stats?.let(LibraryFigures::from),
            figuresAt = cache.statsAt,
            albums = albums,
            tags = cache.tagCount,
            lastSyncAt = cache.lastSyncAt,
            loading = st.loading,
            error = st.error,
            syncing = st.syncing,
            syncError = st.syncError,
            onThisDay = memories,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SummaryUiState())

    init {
        refresh()
        loadMemories()
        viewModelScope.launch {
            val last = repository.summaryCache.first().lastSyncAt
            if (last == null || nowSeconds() - last >= STALE_AFTER_SECONDS) sync()
        }
    }

    /** Figures and tag count. Each fails on its own; the cache stays on screen. */
    fun refresh() {
        viewModelScope.launch {
            loading.value = true
            try {
                repository.refreshStats()
                error.value = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error.value = friendlyError(e)
            } finally {
                loading.value = false
            }
        }
        // The full sync only mirrors assets: albums reach Room when their screen opens,
        // so the Summary refreshes them too. Failures keep the cached counts; the stats
        // error already tells the story.
        viewModelScope.launch {
            try {
                repository.refreshTagCount()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
        viewModelScope.launch {
            try {
                repository.refreshAlbums()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    // The memories endpoint takes seconds on a big library: it runs on its own and
    // the strip appears when it answers, without holding the rest of the screen.
    private fun loadMemories() {
        viewModelScope.launch {
            try {
                onThisDay.value = repository.onThisDay()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                onThisDay.value = emptyList()
            }
        }
    }

    fun sync() {
        if (syncing.value) return
        viewModelScope.launch {
            syncing.value = true
            syncError.value = null
            try {
                repository.sync()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                syncError.value = friendlyError(e)
            } finally {
                syncing.value = false
            }
        }
        if (error.value != null) refresh()
    }

    companion object {
        /** Opening the app syncs when the last successful sync is older than this. */
        const val STALE_AFTER_SECONDS = 15 * 60L

        fun factory(repository: PhotosRepository) = viewModelFactory {
            initializer { SummaryViewModel(repository) }
        }
    }
}

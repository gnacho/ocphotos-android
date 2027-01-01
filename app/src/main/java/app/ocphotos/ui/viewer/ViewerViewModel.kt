package app.ocphotos.ui.viewer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.ocphotos.data.local.AlbumEntity
import app.ocphotos.data.local.AssetEntity
import app.ocphotos.data.repo.PhotosRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import app.ocphotos.util.UiError

class ViewerViewModel(
    private val repository: PhotosRepository,
    val assetId: Long,
    private val set: List<AssetEntity>? = null,
) : ViewModel() {

    // Room loads the whole 64k-row mirror before emitting, and the screen used the
    // initial empty value as "photo not found". Track the first emission so it can
    // show a spinner meanwhile. A given set is on screen at once.
    private val _ready = MutableStateFlow(set != null)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    // The swipe surface: every timeline asset, in the same order as the timeline, or
    // the given set (the list the viewer was opened from). A set takes fresh copies
    // from every local asset, archived ones included, so a toggle on an archived photo
    // shows too. The initial page is derived from assetId in the screen.
    val assets: StateFlow<List<AssetEntity>> = (
        if (set == null) {
            repository.timeline
        } else {
            combine(repository.timeline, repository.archived) { timeline, archived ->
                scopedAssets(set, timeline + archived)
            }
        }
        )
        .onEach { _ready.value = true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, set ?: emptyList())

    private val _albums = MutableStateFlow<List<AlbumEntity>>(emptyList())
    val albums: StateFlow<List<AlbumEntity>> = _albums.asStateFlow()

    private val _tags = MutableStateFlow<List<String>>(emptyList())
    val tags: StateFlow<List<String>> = _tags.asStateFlow()

    private val _error = MutableStateFlow<UiError?>(null)
    val error: StateFlow<UiError?> = _error.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching { _albums.value = repository.refreshAlbums() }
        }
    }

    fun loadTags(asset: AssetEntity) {
        viewModelScope.launch {
            runCatching { _tags.value = repository.assetTags(asset.id) }
        }
    }

    fun toggleFavorite(asset: AssetEntity) {
        viewModelScope.launch { runCatching { repository.setFavorite(asset.id, !asset.favorite) } }
    }

    fun toggleArchived(asset: AssetEntity) {
        viewModelScope.launch { runCatching { repository.setArchived(asset.id, !asset.archived) } }
    }

    fun addTag(asset: AssetEntity, tag: String) {
        val trimmed = tag.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            runCatching { repository.addTag(asset.id, trimmed) }
            if (trimmed !in _tags.value) _tags.value = _tags.value + trimmed
        }
    }

    fun removeTag(asset: AssetEntity, tag: String) {
        viewModelScope.launch {
            runCatching { repository.removeTag(asset.id, tag) }
            _tags.value = _tags.value - tag
        }
    }

    fun addToAlbum(asset: AssetEntity, albumId: Long) {
        viewModelScope.launch { runCatching { repository.addToAlbum(albumId, listOf(asset.id)) } }
    }

    suspend fun videoUrl(asset: AssetEntity): String? = try {
        repository.videoUrl(asset.id)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        _error.value = app.ocphotos.util.friendlyError(e)
        null
    }

    companion object {
        fun factory(repository: PhotosRepository, assetId: Long, set: List<AssetEntity>? = null) = viewModelFactory {
            initializer { ViewerViewModel(repository, assetId, set) }
        }
    }
}

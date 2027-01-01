package app.ocphotos.ui.viewer

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.ocphotos.R
import app.ocphotos.data.local.AlbumEntity
import app.ocphotos.data.local.AssetEntity
import app.ocphotos.data.repo.PhotosRepository
import app.ocphotos.util.UiError
import app.ocphotos.util.friendlyError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A failed viewer action: [messageRes] takes the error text as its only argument. */
data class ViewerMessage(@StringRes val messageRes: Int, val error: UiError)

/** Favourite and archive values shown before the server confirms them. Null leaves the stored value. */
data class AssetPatch(val favorite: Boolean? = null, val archived: Boolean? = null)

fun applyPatches(assets: List<AssetEntity>, patches: Map<Long, AssetPatch>): List<AssetEntity> {
    if (patches.isEmpty()) return assets
    return assets.map { asset ->
        val patch = patches[asset.id] ?: return@map asset
        asset.copy(
            favorite = patch.favorite ?: asset.favorite,
            archived = patch.archived ?: asset.archived,
        )
    }
}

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

    // A toggle shows at once and is dropped again if the request fails (#90). A patch
    // that succeeded stays: it matches the stored value, and it also covers a photo of a
    // set that the local mirror does not hold.
    private val patches = MutableStateFlow<Map<Long, AssetPatch>>(emptyMap())

    // The swipe surface: every timeline asset, in the same order as the timeline, or
    // the given set (the list the viewer was opened from). A set takes fresh copies
    // from every local asset, archived ones included, so a toggle on an archived photo
    // shows too. The initial page is derived from assetId in the screen.
    private val source: Flow<List<AssetEntity>> =
        if (set == null) {
            repository.timeline
        } else {
            combine(repository.timeline, repository.archived) { timeline, archived ->
                scopedAssets(set, timeline + archived)
            }
        }

    val assets: StateFlow<List<AssetEntity>> = source
        .onEach { _ready.value = true }
        .combine(patches, ::applyPatches)
        .stateIn(viewModelScope, SharingStarted.Eagerly, set ?: emptyList())

    private val _albums = MutableStateFlow<List<AlbumEntity>>(emptyList())
    val albums: StateFlow<List<AlbumEntity>> = _albums.asStateFlow()

    private val _tags = MutableStateFlow<List<String>>(emptyList())
    val tags: StateFlow<List<String>> = _tags.asStateFlow()

    // The asset the tag list belongs to, so a late answer does not land on another photo.
    private var tagsAssetId: Long? = null

    private val _messages = Channel<ViewerMessage>(Channel.BUFFERED)
    val messages: Flow<ViewerMessage> = _messages.receiveAsFlow()

    init {
        viewModelScope.launch {
            runCatching { _albums.value = repository.refreshAlbums() }
        }
    }

    fun loadTags(asset: AssetEntity) {
        tagsAssetId = asset.id
        _tags.value = emptyList()
        viewModelScope.launch {
            runCatching { repository.assetTags(asset.id) }
                .onSuccess { if (tagsAssetId == asset.id) _tags.value = it }
        }
    }

    fun toggleFavorite(asset: AssetEntity) {
        val value = !asset.favorite
        patches.update { it + (asset.id to (it[asset.id] ?: AssetPatch()).copy(favorite = value)) }
        viewModelScope.launch {
            request(R.string.viewer_favorite_failed) { repository.setFavorite(asset.id, value) }
                .onFailure { revert(asset.id) { p -> if (p.favorite == value) p.copy(favorite = null) else p } }
        }
    }

    fun toggleArchived(asset: AssetEntity) {
        val value = !asset.archived
        patches.update { it + (asset.id to (it[asset.id] ?: AssetPatch()).copy(archived = value)) }
        viewModelScope.launch {
            request(R.string.viewer_archive_failed) { repository.setArchived(asset.id, value) }
                .onFailure { revert(asset.id) { p -> if (p.archived == value) p.copy(archived = null) else p } }
        }
    }

    fun addTag(asset: AssetEntity, tag: String) {
        val trimmed = tag.trim()
        if (trimmed.isEmpty() || trimmed in _tags.value) return
        _tags.value = _tags.value + trimmed
        viewModelScope.launch {
            request(R.string.viewer_tag_failed) { repository.addTag(asset.id, trimmed) }
                .onFailure { if (tagsAssetId == asset.id) _tags.value = _tags.value - trimmed }
        }
    }

    fun removeTag(asset: AssetEntity, tag: String) {
        val index = _tags.value.indexOf(tag)
        if (index < 0) return
        _tags.value = _tags.value - tag
        viewModelScope.launch {
            request(R.string.viewer_tag_failed) { repository.removeTag(asset.id, tag) }
                .onFailure {
                    if (tagsAssetId == asset.id && tag !in _tags.value) {
                        _tags.value = _tags.value.toMutableList().apply { add(index.coerceAtMost(size), tag) }
                    }
                }
        }
    }

    fun addToAlbum(asset: AssetEntity, albumId: Long) {
        viewModelScope.launch {
            request(R.string.viewer_album_failed) { repository.addToAlbum(albumId, listOf(asset.id)) }
        }
    }

    suspend fun videoUrl(asset: AssetEntity): String? =
        request(R.string.viewer_video_failed) { repository.videoUrl(asset.id) }.getOrNull()

    private fun revert(id: Long, undo: (AssetPatch) -> AssetPatch) {
        patches.update { current ->
            val patch = current[id] ?: return@update current
            val undone = undo(patch)
            if (undone == AssetPatch()) current - id else current + (id to undone)
        }
    }

    private suspend fun <T> request(@StringRes failure: Int, block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        _messages.trySend(ViewerMessage(failure, friendlyError(e)))
        Result.failure(e)
    }

    companion object {
        fun factory(repository: PhotosRepository, assetId: Long, set: List<AssetEntity>? = null) = viewModelFactory {
            initializer { ViewerViewModel(repository, assetId, set) }
        }
    }
}

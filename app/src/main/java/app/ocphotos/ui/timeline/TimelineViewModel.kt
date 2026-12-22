package app.ocphotos.ui.timeline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.ocphotos.data.local.AssetEntity
import app.ocphotos.data.repo.PhotosRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import app.ocphotos.util.UiError

class TimelineViewModel(private val repository: PhotosRepository) : ViewModel() {

    val assets: StateFlow<List<AssetEntity>> = repository.timeline
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    private val _syncError = MutableStateFlow<UiError?>(null)
    val syncError: StateFlow<UiError?> = _syncError.asStateFlow()

    // Drives the banner action: a rejected session needs a new sign-in, not a retry (#35).
    val sessionExpired: StateFlow<Boolean> = repository.unauthorized

    init {
        sync()
        // A sync that succeeds elsewhere (the periodic worker, a manual rebuild) must take
        // the stale-data warning down: otherwise the banner outlives the problem (#33).
        viewModelScope.launch {
            repository.syncGeneration.drop(1).collect { _syncError.value = null }
        }
    }

    fun sync() {
        viewModelScope.launch {
            _syncing.value = true
            _syncError.value = null
            try {
                repository.sync()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _syncError.value = app.ocphotos.util.friendlyError(e)
            } finally {
                _syncing.value = false
            }
        }
    }

    fun toggleFavorite(asset: AssetEntity) {
        viewModelScope.launch { runCatching { repository.setFavorite(asset.id, !asset.favorite) } }
    }

    fun rescan() {
        viewModelScope.launch {
            runCatching { repository.rescan() }
            sync()
        }
    }

    fun logout() {
        viewModelScope.launch { repository.logout() }
    }

    companion object {
        fun factory(repository: PhotosRepository) = viewModelFactory {
            initializer { TimelineViewModel(repository) }
        }
    }
}

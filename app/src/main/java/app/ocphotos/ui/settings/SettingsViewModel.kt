package app.ocphotos.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.ocphotos.backup.CameraBackupPaths
import app.ocphotos.backup.MediaFolder
import app.ocphotos.backup.MediaStoreSource
import app.ocphotos.data.repo.PhotosRepository
import app.ocphotos.data.settings.AppSettings
import app.ocphotos.data.settings.CameraBackupRule
import app.ocphotos.data.settings.SettingsStore
import app.ocphotos.data.settings.ThemeMode
import app.ocphotos.util.UiError
import app.ocphotos.util.friendlyError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import retrofit2.HttpException

/**
 * What editing the folder lists can go wrong with. The screen turns each one into a
 * string resource, so the ViewModel stays free of Context like the rest of the app.
 */
enum class FolderError { FORMAT, OUTSIDE_ROOTS, NOT_FOUND, CHECK_FAILED }

/** The folder picker: the current path inside the personal space and its subfolders. */
data class BrowseState(
    val path: String = "",
    val loading: Boolean = true,
    val folders: List<String> = emptyList(),
    val error: UiError? = null,
    /** True when the picker was opened for the ignore list. */
    val forIgnored: Boolean = false,
    /** Phone folder whose camera backup destination is being chosen, if any (#85). */
    val backupSource: String? = null,
)

data class FoldersUiState(
    val loading: Boolean = true,
    val loadError: UiError? = null,
    val saving: Boolean = false,
    val saved: Boolean = false,
    /** Concrete problem of the last attempt to add a folder (shown in the form). */
    val addError: FolderError? = null,
    /** Error of the last Save. */
    val saveError: FolderError? = null,
    val serverError: UiError? = null,
    /** Drafts being edited. */
    val roots: List<String> = emptyList(),
    val ignored: List<String> = emptyList(),
    /** What the server has stored, to know whether there is anything to save. */
    val savedRoots: List<String> = emptyList(),
    val savedIgnored: List<String> = emptyList(),
    val savedLegacyRoot: String = "",
    /** What the next scan walks right now (after what is stored). */
    val effectiveRoots: List<String> = emptyList(),
    val defaultRoot: String = "",
    val lastScanAt: Long? = null,
    /** True while the scan queued by a save has not finished yet. */
    val updating: Boolean = false,
    val browse: BrowseState? = null,
) {
    val changed: Boolean get() = roots != savedRoots || ignored != savedIgnored
    val hasOwnSettings: Boolean
        get() = savedRoots.isNotEmpty() || savedIgnored.isNotEmpty() || savedLegacyRoot != ""

    /** Roots to validate an ignored folder against while editing. */
    val validationRoots: List<String>
        get() = roots.ifEmpty { effectiveRoots.ifEmpty { listOf(defaultRoot) } }

    /** Where camera backup uploads go when a rule has no destination of its own. */
    val automaticBackupDestination: String
        get() = CameraBackupPaths.defaultDestination(effectiveRoots)

    /** False when uploads to [folder] would not show in the app (outside the scanned folders). */
    fun isIndexedBackupDestination(folder: String): Boolean =
        CameraBackupPaths.isIndexed(effectiveRoots, savedIgnored, folder)
}

/** Phone folders available to back up (the "Add folder" picker), with their counts. */
data class BackupFoldersState(
    val loading: Boolean = false,
    val available: List<MediaFolder> = emptyList(),
)

/** Same rules as store.NormaliseScanRoot in ocapps: "" stays "", "/" is the whole space. */
internal fun normaliseFolder(raw: String): String {
    val t = raw.trim()
    if (t.isEmpty()) return ""
    if (t.trim('/').isEmpty()) return "/"
    return t.trim('/')
}

/** Same rejection list as the backend: no ".", "..", empty segments, backslash or NUL. */
internal fun invalidRootFormat(folder: String): Boolean {
    if (folder.isEmpty() || folder == "/") return false
    if (folder.contains('\\') || folder.contains('\u0000')) return true
    return folder.split('/').any { seg -> seg.trim().isEmpty() || seg == "." || seg == ".." }
}

/** An ignored folder cannot be empty nor the whole space. */
internal fun invalidIgnoredFormat(folder: String): Boolean =
    folder.isEmpty() || folder == "/" || invalidRootFormat(folder)

/** Same rule as store.FolderUnderAnyRoot in ocapps. */
internal fun underAnyRoot(folder: String, roots: List<String>): Boolean =
    roots.any { root ->
        if (root == "" || root == "/") {
            folder != "" && folder != "/"
        } else {
            folder != root && folder.startsWith("$root/")
        }
    }

class SettingsViewModel(
    private val store: SettingsStore,
    private val repository: PhotosRepository? = null,
    private val mediaStore: MediaStoreSource? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = store.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    private val _folders = MutableStateFlow(FoldersUiState())
    val folders: StateFlow<FoldersUiState> = _folders.asStateFlow()

    private val _backupFolders = MutableStateFlow(BackupFoldersState())
    val backupFolders: StateFlow<BackupFoldersState> = _backupFolders.asStateFlow()

    init {
        // MainActivity creates this ViewModel before the session is bound (it also
        // reads the theme from here), so the first load can find no API client; and
        // after signing in the ViewModel is already there and nothing would reload it
        // (#70). Loading when a session appears fixes both without a Retry.
        loadFolders()
        viewModelScope.launch {
            repository?.session?.collect { session ->
                if (session != null) loadFolders()
            }
        }
    }

    fun setTheme(mode: ThemeMode) {
        viewModelScope.launch { store.setTheme(mode) }
    }

    fun setSyncInterval(minutes: Int) {
        viewModelScope.launch { store.setSyncInterval(minutes) }
    }

    // ---- Camera backup (#85) ----

    fun setCameraBackupEnabled(enabled: Boolean) {
        viewModelScope.launch { store.setCameraBackupEnabled(enabled) }
    }

    fun setCameraBackupWifiOnly(wifiOnly: Boolean) {
        viewModelScope.launch { store.setCameraBackupWifiOnly(wifiOnly) }
    }

    fun setCameraBackupChargingOnly(chargingOnly: Boolean) {
        viewModelScope.launch { store.setCameraBackupChargingOnly(chargingOnly) }
    }

    fun setCameraBackupIncludeExisting(includeExisting: Boolean) {
        viewModelScope.launch { store.setCameraBackupIncludeExisting(includeExisting) }
    }

    /** Lists the phone folders (with counts) available to back up, for the picker. */
    fun loadBackupFolders() {
        val source = mediaStore ?: return
        _backupFolders.update { it.copy(loading = true) }
        viewModelScope.launch {
            val result = withContext(ioDispatcher) { source.folders() }
            _backupFolders.update { it.copy(loading = false, available = result) }
        }
    }

    fun addBackupRule(sourcePath: String, destination: String = "") {
        viewModelScope.launch {
            val current = store.settings.first().cameraBackupRules
            if (current.any {
                    CameraBackupPaths.normaliseSource(it.sourcePath) ==
                        CameraBackupPaths.normaliseSource(sourcePath)
                }
            ) {
                return@launch
            }
            store.setCameraBackupRules(
                current + CameraBackupRule(
                    sourcePath = sourcePath,
                    destination = destination,
                    addedAt = System.currentTimeMillis(),
                )
            )
        }
    }

    fun removeBackupRule(sourcePath: String) {
        viewModelScope.launch {
            store.setCameraBackupRules(
                store.settings.first().cameraBackupRules.filter { it.sourcePath != sourcePath }
            )
        }
    }

    fun changeBackupRuleDestination(sourcePath: String, destination: String) {
        viewModelScope.launch {
            store.setCameraBackupRules(
                store.settings.first().cameraBackupRules.map {
                    if (it.sourcePath == sourcePath) it.copy(destination = destination) else it
                }
            )
        }
    }

    // ---- Photo folders (ocapps#187, ocphotos-android#64) ----

    fun loadFolders() {
        val repo = repository ?: return
        _folders.update { it.copy(loading = true, loadError = null) }
        viewModelScope.launch {
            try {
                val s = repo.photoSettings()
                val effective = s.effectiveScanRoots.ifEmpty { listOf(s.defaultScanRoot) }
                _folders.update {
                    it.copy(
                        loading = false,
                        loadError = null,
                        roots = s.scanRoots,
                        ignored = s.ignoredFolders,
                        savedRoots = s.scanRoots,
                        savedIgnored = s.ignoredFolders,
                        savedLegacyRoot = s.scanRoot,
                        effectiveRoots = effective,
                        defaultRoot = s.defaultScanRoot,
                        lastScanAt = s.lastScanAt,
                    )
                }
            } catch (e: Throwable) {
                _folders.update {
                    if (e is IllegalStateException) {
                        // Signed out: there is nothing to show and nothing has failed.
                        it.copy(loading = false, loadError = null)
                    } else {
                        it.copy(loading = false, loadError = friendlyError(e))
                    }
                }
            }
        }
    }

    fun addRoot(raw: String) {
        if (raw.trim().isEmpty()) return
        val clean = normaliseFolder(raw)
        if (invalidRootFormat(clean)) {
            _folders.update { it.copy(addError = FolderError.FORMAT) }
            return
        }
        _folders.update {
            it.copy(
                roots = if (clean in it.roots) it.roots else it.roots + clean,
                addError = null,
                saved = false,
                saveError = null,
            )
        }
    }

    fun removeRoot(path: String) {
        _folders.update {
            it.copy(roots = it.roots - path, addError = null, saved = false, saveError = null)
        }
    }

    fun addIgnored(raw: String) {
        if (raw.trim().isEmpty()) return
        val clean = normaliseFolder(raw)
        if (invalidIgnoredFormat(clean)) {
            _folders.update { it.copy(addError = FolderError.FORMAT) }
            return
        }
        _folders.update { state ->
            if (!underAnyRoot(clean, state.validationRoots)) {
                state.copy(addError = FolderError.OUTSIDE_ROOTS)
            } else {
                state.copy(
                    ignored = if (clean in state.ignored) state.ignored else state.ignored + clean,
                    addError = null,
                    saved = false,
                    saveError = null,
                )
            }
        }
    }

    fun removeIgnored(path: String) {
        _folders.update {
            it.copy(ignored = it.ignored - path, addError = null, saved = false, saveError = null)
        }
    }

    fun save() {
        val repo = repository ?: return
        val state = _folders.value
        if (state.saving || !state.changed) return
        _folders.update {
            it.copy(saving = true, saveError = null, serverError = null, saved = false)
        }
        viewModelScope.launch {
            try {
                val s = repo.savePhotoSettings(state.roots, state.ignored)
                val effective = s.effectiveScanRoots.ifEmpty { listOf(s.defaultScanRoot) }
                _folders.update {
                    it.copy(
                        saving = false,
                        saved = true,
                        roots = s.scanRoots,
                        ignored = s.ignoredFolders,
                        savedRoots = s.scanRoots,
                        savedIgnored = s.ignoredFolders,
                        savedLegacyRoot = s.scanRoot,
                        effectiveRoots = effective,
                        defaultRoot = s.defaultScanRoot,
                        lastScanAt = s.lastScanAt,
                    )
                }
                // The backend queues a scan after the save; until it finishes the gallery
                // keeps showing the photos of a folder that was just ignored (#82).
                awaitScan(repo, s.lastScanAt)
            } catch (e: Throwable) {
                val code = (e as? HttpException)?.code()
                _folders.update {
                    it.copy(
                        saving = false,
                        saved = false,
                        saveError = when (code) {
                            400 -> FolderError.NOT_FOUND
                            503 -> FolderError.CHECK_FAILED
                            else -> null
                        },
                        serverError = if (code == 400 || code == 503) null else friendlyError(e),
                    )
                }
            }
        }
    }

    /**
     * Waits for the scan queued by a save to finish (lastScanAt advances), showing the
     * updating state, and then syncs the local mirror so the gallery drops the photos
     * that are no longer scanned. Gives up quietly after SCAN_WAIT_MS: the background
     * sync will still pick the change up.
     */
    private fun awaitScan(repo: PhotosRepository, previous: Long?) {
        _folders.update { it.copy(updating = true) }
        viewModelScope.launch {
            // withTimeoutOrNull, not a wall-clock deadline: the timeout has to follow the
            // coroutine clock so tests do not wait three real minutes.
            val finished = withTimeoutOrNull(SCAN_WAIT_MS) {
                while (true) {
                    delay(SCAN_POLL_MS)
                    val s = try {
                        repo.photoSettings()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        continue
                    }
                    if (s.lastScanAt != null && s.lastScanAt != previous) {
                        // The scan finished: refresh Room before saying so, so the gallery
                        // already reflects the change when the user goes back to it.
                        try {
                            repo.sync()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            // The mirror catches up on the next sync; the setting is stored.
                        }
                        val effective = s.effectiveScanRoots.ifEmpty { listOf(s.defaultScanRoot) }
                        _folders.update {
                            it.copy(
                                updating = false,
                                lastScanAt = s.lastScanAt,
                                effectiveRoots = effective,
                            )
                        }
                        return@withTimeoutOrNull Unit
                    }
                }
            }
            if (finished == null) _folders.update { it.copy(updating = false) }
        }
    }

    /** Clears everything back to the folder configured on the server. */
    fun useServerDefault() {
        _folders.update { it.copy(roots = emptyList(), ignored = emptyList(), addError = null) }
        save()
    }

    // ---- Folder picker (GET /api/settings/folders) ----

    fun openBrowse(forIgnored: Boolean = false) {
        loadBrowse("", forIgnored)
    }

    /**
     * Opens the folder browser to choose where [sourcePath] is backed up (#85), at the
     * scanned folder holding [destination]. If the scanned folders never loaded (the
     * screen was built before the session was bound) they are fetched first, so the
     * browser and the automatic default do not start from an empty list.
     */
    fun openBackupDestinationBrowse(sourcePath: String, destination: String) {
        val repo = repository ?: return
        _folders.update {
            it.copy(browse = BrowseState(path = "", loading = true, backupSource = sourcePath))
        }
        viewModelScope.launch {
            if (_folders.value.effectiveRoots.isEmpty()) {
                try {
                    val s = repo.photoSettings()
                    val effective = s.effectiveScanRoots.ifEmpty { listOf(s.defaultScanRoot) }
                    _folders.update {
                        it.copy(
                            loading = false,
                            loadError = null,
                            roots = if (it.changed) it.roots else s.scanRoots,
                            ignored = if (it.changed) it.ignored else s.ignoredFolders,
                            savedRoots = s.scanRoots,
                            savedIgnored = s.ignoredFolders,
                            savedLegacyRoot = s.scanRoot,
                            effectiveRoots = effective,
                            defaultRoot = s.defaultScanRoot,
                            lastScanAt = s.lastScanAt,
                        )
                    }
                } catch (e: Throwable) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    // Browsing still works from the space root; the listing shows any error.
                }
            }
            if (_folders.value.browse?.backupSource != sourcePath) return@launch
            val start = CameraBackupPaths.browseStart(_folders.value.effectiveRoots, destination)
            loadBrowse(start, forIgnored = false, backupSource = sourcePath)
        }
    }

    fun browseInto(path: String) {
        val browse = _folders.value.browse
        loadBrowse(path, browse?.forIgnored ?: false, browse?.backupSource)
    }

    fun browseUp() {
        val browse = _folders.value.browse ?: return
        loadBrowse(browse.path.substringBeforeLast('/', ""), browse.forIgnored, browse.backupSource)
    }

    fun closeBrowse() {
        _folders.update { it.copy(browse = null) }
    }

    private fun loadBrowse(path: String, forIgnored: Boolean, backupSource: String? = null) {
        val repo = repository ?: return
        _folders.update {
            it.copy(
                browse = BrowseState(
                    path = path,
                    loading = true,
                    forIgnored = forIgnored,
                    backupSource = backupSource,
                )
            )
        }
        viewModelScope.launch {
            try {
                val folders = repo.browseFolders(path)
                _folders.update { state ->
                    // Ignore a late answer of a folder the user already left.
                    if (state.browse?.path != path) state
                    else state.copy(
                        browse = BrowseState(
                            path = path,
                            loading = false,
                            folders = folders,
                            forIgnored = forIgnored,
                            backupSource = backupSource,
                        )
                    )
                }
            } catch (e: Throwable) {
                _folders.update { state ->
                    if (state.browse?.path != path) state
                    else state.copy(
                        browse = BrowseState(
                            path = path,
                            loading = false,
                            error = friendlyError(e),
                            forIgnored = forIgnored,
                            backupSource = backupSource,
                        )
                    )
                }
            }
        }
    }

    companion object {
        private const val SCAN_POLL_MS = 2_000L
        private const val SCAN_WAIT_MS = 3 * 60_000L

        fun factory(
            store: SettingsStore,
            repository: PhotosRepository? = null,
            mediaStore: MediaStoreSource? = null,
        ) = viewModelFactory {
            initializer { SettingsViewModel(store, repository, mediaStore) }
        }
    }
}

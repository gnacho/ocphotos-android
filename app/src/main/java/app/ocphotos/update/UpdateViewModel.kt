package app.ocphotos.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the updater is doing, as the screens show it. */
data class UpdateUiState(
    /** The release to offer, or null when there is nothing to announce. */
    val update: AppUpdate? = null,
    /** The announcement was shown and put away; the row in the settings still offers it. */
    val announced: Boolean = false,
    val checking: Boolean = false,
    /** Bytes downloaded of the total, while a download is running. */
    val download: UpdateDownloadProgress.Progress? = null,
    /** The version whose APK is downloaded and ready to install. */
    val ready: String? = null,
    /** The system has not been allowed to let this app install apps. */
    val needsInstallPermission: Boolean = false,
    /** The APK was handed to the system installer and its answer has not arrived yet. */
    val installing: Boolean = false,
    /** The last install the system refused or the user cancelled (#118). */
    val installFailure: UpdateInstallFailure? = null,
    val message: UpdateMessage? = null,
    /** The update channel the user chose; null until it has been read. */
    val channel: UpdateChannel? = null,
)

/** Something the user is told once. */
sealed interface UpdateMessage {
    /** The installed version is the newest one. */
    data object UpToDate : UpdateMessage

    /** GitHub refused the check until [retryAtMillis] (0 when it did not say). */
    data class RateLimited(val retryAtMillis: Long) : UpdateMessage

    /** The check could not reach GitHub. */
    data object CheckFailed : UpdateMessage

    /** The download failed or the APK did not match its checksum. */
    data object DownloadFailed : UpdateMessage
}

/**
 * Announces new releases and installs them. Builds are compared by versionCode (#116):
 * [installedVersionCode] is the running build's `BuildConfig.VERSION_CODE`, a release's is
 * computed from its name by [AppVersion.code] (or published by the F-Droid index).
 */
class UpdateViewModel(
    private val repository: UpdateRepository,
    private val installer: UpdateInstaller,
    private val installedVersionCode: Long,
    private val channels: UpdateChannelStore,
) : ViewModel() {

    private val _state = MutableStateFlow(UpdateUiState())
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    private var downloadJob: Job? = null
    private var checkJob: Job? = null

    init {
        // An APK downloaded before the app was closed is still there, ready to install.
        installer.downloaded()?.let { downloaded ->
            val code = downloaded.versionCode ?: AppVersion.code(downloaded.version) ?: 0
            if (code > installedVersionCode) {
                _state.update { it.copy(ready = downloaded.version) }
            } else {
                installer.deleteDownloaded()
            }
        }
    }

    init {
        viewModelScope.launch {
            installer.installFailures.collect(::installFailed)
        }
    }

    init {
        viewModelScope.launch {
            val channel = channels.channel()
            _state.update { it.copy(channel = channel) }
        }
    }

    /**
     * Switches the update channel and checks it at once. What the old channel had found or
     * downloaded is dropped; going back to stable never installs an older build, it waits for
     * the next stable release.
     */
    fun setChannel(channel: UpdateChannel) {
        if (_state.value.channel == channel) return
        downloadJob?.cancel()
        downloadJob = null
        // A check of the old channel still running would announce one of its builds.
        checkJob?.cancel()
        _state.update { it.copy(channel = channel) }
        viewModelScope.launch {
            channels.setChannel(channel)
            installer.deleteDownloaded()
            _state.update { UpdateUiState(channel = channel) }
            checkNow()
        }
    }

    /** The check the app runs when it opens: asks at most once a day. */
    fun checkOnStart() {
        viewModelScope.launch {
            val update = repository.availableUpdate(installedVersionCode) ?: return@launch
            _state.update { if (it.update == null) it.copy(update = update) else it }
        }
    }

    /** The check behind "Check for updates": asks now and reports the outcome. */
    fun checkNow() {
        if (_state.value.checking) return
        _state.update { it.copy(checking = true, message = null) }
        checkJob = viewModelScope.launch {
            val result = repository.checkNow(installedVersionCode)
            _state.update { state ->
                val update = result.getOrNull()
                val failure = result.exceptionOrNull()
                state.copy(
                    checking = false,
                    update = update ?: state.update,
                    announced = if (update != null) false else state.announced,
                    message = when {
                        failure is GitHubRateLimitException ->
                            UpdateMessage.RateLimited(failure.retryAtMillis ?: 0)
                        failure != null -> UpdateMessage.CheckFailed
                        update == null -> UpdateMessage.UpToDate
                        else -> null
                    },
                )
            }
        }
    }

    /** Downloads the APK of the announced release, checking it against its checksum. */
    fun download() {
        val release = _state.value.update?.latest ?: return
        if (release.apk?.sha256 == null) return
        if (!installer.canInstall()) {
            _state.update { it.copy(needsInstallPermission = true) }
            return
        }
        if (downloadJob?.isActive == true) return
        _state.update {
            it.copy(
                download = UpdateDownloadProgress.Progress(0, release.apk.size),
                message = null,
                installFailure = null,
            )
        }
        downloadJob = viewModelScope.launch {
            try {
                installer.download(release).collect { progress ->
                    when (progress) {
                        is UpdateDownloadProgress.Progress ->
                            _state.update { it.copy(download = progress) }
                        UpdateDownloadProgress.Done ->
                            _state.update { it.copy(download = null, ready = release.version) }
                    }
                }
            } catch (e: Exception) {
                installer.deleteDownloaded()
                _state.update { it.copy(download = null, message = UpdateMessage.DownloadFailed) }
            }
        }
    }

    /** Cancels a running download and deletes what it had written. */
    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        installer.deleteDownloaded()
        _state.update { it.copy(download = null) }
    }

    /** Opens the system installer for the APK already downloaded. */
    fun install() {
        val version = _state.value.ready ?: return
        if (!installer.canInstall()) {
            _state.update { it.copy(needsInstallPermission = true) }
            return
        }
        _state.update { it.copy(installing = true, installFailure = null) }
        try {
            installer.install(version)
        } catch (e: Exception) {
            installFailed(UpdateInstallFailure(InstallFailureKind.OTHER, e.message))
        }
    }

    /**
     * Shows [failure] in the announcement, which comes back if it had been put away, and offers
     * Install again. An APK the system finds invalid is dropped so it is downloaded again.
     */
    private fun installFailed(failure: UpdateInstallFailure) {
        val invalid = failure.kind == InstallFailureKind.INVALID
        if (invalid) installer.deleteDownloaded()
        _state.update {
            it.copy(
                installing = false,
                installFailure = failure,
                announced = false,
                ready = if (invalid) null else it.ready,
            )
        }
    }

    /** Sends the user to the system setting that allows this app to install apps. */
    fun openInstallSettings() {
        _state.update { it.copy(needsInstallPermission = false) }
        installer.openInstallSettings()
    }

    fun installPermissionHandled() {
        _state.update { it.copy(needsInstallPermission = false) }
    }

    /** Puts the announcement away for this start, keeping the row in the settings. */
    fun dismissAnnouncement() {
        _state.update { it.copy(announced = true, installFailure = null) }
    }

    /** Shows the announcement again, for the row in the settings. */
    fun showAnnouncement() {
        // A prompt the system never answered must not leave Install disabled for good.
        _state.update { it.copy(announced = false, installing = false) }
    }

    /** Never announces this release (or an older one) again. */
    fun skip() {
        val release = _state.value.update?.latest ?: return
        viewModelScope.launch {
            repository.skip(release)
            installer.deleteDownloaded()
            _state.update { UpdateUiState(channel = it.channel) }
        }
    }

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }

    companion object {
        fun factory(
            repository: UpdateRepository,
            installer: UpdateInstaller,
            installedVersionCode: Long,
            channels: UpdateChannelStore,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                UpdateViewModel(repository, installer, installedVersionCode, channels) as T
        }
    }
}

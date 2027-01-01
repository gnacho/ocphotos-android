package app.ocphotos.update

import android.content.pm.PackageInstaller
import androidx.annotation.StringRes
import app.ocphotos.R
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Why the system installer refused an update (#118). */
enum class InstallFailureKind {
    /** The installed app is signed with another key (or another package owns the name). */
    CONFLICT,

    /** The update does not fit the installed app: on a signer mismatch Android reports this one. */
    INCOMPATIBLE,

    /** The APK is corrupt or not an APK. */
    INVALID,
    STORAGE,

    /** The system or a device policy blocked the install. */
    BLOCKED,

    /** The user cancelled the confirmation: not an error, the install can be tried again. */
    ABORTED,
    OTHER,
}

/** A refused install, with the system's own message ([PackageInstaller.EXTRA_STATUS_MESSAGE]). */
data class UpdateInstallFailure(val kind: InstallFailureKind, val detail: String? = null)

/**
 * The failure a PackageInstaller session [status] reports, or null when it is not one: success
 * (the process is restarted by the update) and the confirmation prompt.
 */
fun installFailureOf(status: Int, message: String?): UpdateInstallFailure? {
    val kind = when (status) {
        PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_PENDING_USER_ACTION -> return null
        PackageInstaller.STATUS_FAILURE_CONFLICT -> InstallFailureKind.CONFLICT
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> InstallFailureKind.INCOMPATIBLE
        PackageInstaller.STATUS_FAILURE_INVALID -> InstallFailureKind.INVALID
        PackageInstaller.STATUS_FAILURE_STORAGE -> InstallFailureKind.STORAGE
        PackageInstaller.STATUS_FAILURE_BLOCKED -> InstallFailureKind.BLOCKED
        PackageInstaller.STATUS_FAILURE_ABORTED -> InstallFailureKind.ABORTED
        else -> InstallFailureKind.OTHER
    }
    return UpdateInstallFailure(kind, message?.takeIf { it.isNotBlank() })
}

/** What the user is told about a failure of [this] kind. */
@StringRes
fun InstallFailureKind.messageRes(): Int = when (this) {
    InstallFailureKind.CONFLICT, InstallFailureKind.INCOMPATIBLE -> R.string.update_install_conflict
    InstallFailureKind.INVALID -> R.string.update_install_invalid
    InstallFailureKind.STORAGE -> R.string.update_install_storage
    InstallFailureKind.BLOCKED -> R.string.update_install_blocked
    InstallFailureKind.ABORTED -> R.string.update_install_aborted
    InstallFailureKind.OTHER -> R.string.update_install_failed
}

/**
 * Carries the failures [UpdateInstallReceiver] gets from the system to the installer: the receiver
 * is created by the system for each broadcast and cannot reach the installer instance.
 */
internal object UpdateInstallEvents {
    private val _failures = MutableSharedFlow<UpdateInstallFailure>(extraBufferCapacity = 8)
    val failures: SharedFlow<UpdateInstallFailure> = _failures.asSharedFlow()

    fun report(failure: UpdateInstallFailure) {
        _failures.tryEmit(failure)
    }
}

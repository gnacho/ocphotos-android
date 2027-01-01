package app.ocphotos.update

import android.content.pm.PackageInstaller
import app.ocphotos.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstallFailureTest {

    @Test
    fun `success and the confirmation prompt are not failures`() {
        assertNull(installFailureOf(PackageInstaller.STATUS_SUCCESS, null))
        assertNull(installFailureOf(PackageInstaller.STATUS_PENDING_USER_ACTION, null))
    }

    @Test
    fun `every rejection maps to its kind and keeps the system message`() {
        val cases = mapOf(
            PackageInstaller.STATUS_FAILURE_CONFLICT to InstallFailureKind.CONFLICT,
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE to InstallFailureKind.INCOMPATIBLE,
            PackageInstaller.STATUS_FAILURE_INVALID to InstallFailureKind.INVALID,
            PackageInstaller.STATUS_FAILURE_STORAGE to InstallFailureKind.STORAGE,
            PackageInstaller.STATUS_FAILURE_BLOCKED to InstallFailureKind.BLOCKED,
            PackageInstaller.STATUS_FAILURE_ABORTED to InstallFailureKind.ABORTED,
            PackageInstaller.STATUS_FAILURE to InstallFailureKind.OTHER,
            42 to InstallFailureKind.OTHER,
        )
        for ((status, kind) in cases) {
            assertEquals(
                UpdateInstallFailure(kind, "INSTALL_FAILED_UPDATE_INCOMPATIBLE"),
                installFailureOf(status, "INSTALL_FAILED_UPDATE_INCOMPATIBLE"),
            )
        }
    }

    @Test
    fun `a blank system message is dropped`() {
        assertNull(installFailureOf(PackageInstaller.STATUS_FAILURE_CONFLICT, "  ")?.detail)
    }

    @Test
    fun `each kind has its own message`() {
        assertEquals(R.string.update_install_conflict, InstallFailureKind.CONFLICT.messageRes())
        assertEquals(R.string.update_install_conflict, InstallFailureKind.INCOMPATIBLE.messageRes())
        assertEquals(R.string.update_install_invalid, InstallFailureKind.INVALID.messageRes())
        assertEquals(R.string.update_install_storage, InstallFailureKind.STORAGE.messageRes())
        assertEquals(R.string.update_install_blocked, InstallFailureKind.BLOCKED.messageRes())
        assertEquals(R.string.update_install_aborted, InstallFailureKind.ABORTED.messageRes())
        assertEquals(R.string.update_install_failed, InstallFailureKind.OTHER.messageRes())
    }
}

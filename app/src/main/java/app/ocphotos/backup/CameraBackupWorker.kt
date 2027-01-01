package app.ocphotos.backup

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.ocphotos.PhotosApplication
import app.ocphotos.R
import app.ocphotos.data.settings.AppSettings
import app.ocphotos.data.settings.CameraBackupStatus
import app.ocphotos.util.UiError
import app.ocphotos.util.friendlyError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Runs the camera backup: uploads new MediaStore items and, after a batch with at
 * least one upload, asks ocapps to rescan and then refreshes the local mirror.
 * 401/403 stop the loop (retrying cannot help); other errors are retried with backoff.
 */
class CameraBackupWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as PhotosApplication).container
        val settings = container.settingsStore.settings.first()
        if (!settings.cameraBackupEnabled) return Result.success()
        if (!container.repository.isBound) return Result.success()
        val session = container.repository.session.first() ?: return Result.success()

        val result: BackupResult
        try {
            result = container.cameraBackupEngine(session)
                .run(settings.cameraBackupIncludeExisting, settings.cameraBackupEnabledAt, settings.cameraBackupFolder)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Only 401/403 escape run(): stop looping and surface the rejection.
            container.settingsStore.setCameraBackupStatus(status(settings, e))
            rearm(settings)
            return Result.success()
        }

        container.settingsStore.setCameraBackupStatus(
            CameraBackupStatus(
                lastRunAt = System.currentTimeMillis(),
                pendingCount = result.pending,
                errorRes = result.error?.let { statusOf(it).first } ?: 0,
                errorArg = result.error?.let { statusOf(it).second },
            )
        )
        rearm(settings)
        return if (result.error != null) Result.retry() else Result.success()
    }

    private suspend fun rearm(settings: AppSettings) {
        CameraBackupScheduler.enqueueChange(
            applicationContext,
            settings.cameraBackupWifiOnly,
            settings.cameraBackupChargingOnly,
        )
    }

    private fun status(settings: AppSettings, e: Throwable): CameraBackupStatus {
        val (res, arg) = statusOf(e)
        return CameraBackupStatus(
            lastRunAt = System.currentTimeMillis(),
            pendingCount = settings.cameraBackupStatus.pendingCount,
            errorRes = res,
            errorArg = arg,
        )
    }

    private fun statusOf(e: Throwable): Pair<Int, String?> {
        val ui = if (isDavUnauthorized(e)) UiError(R.string.error_unauthorized) else friendlyError(e)
        return ui.messageRes to ui.arg
    }
}

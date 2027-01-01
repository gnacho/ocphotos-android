package app.ocphotos.backup

import android.content.Context
import android.provider.MediaStore
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Schedules the camera backup: a periodic run plus a one-time run armed with content
 * URI triggers so a new photo/video starts a backup without waiting for the period.
 * Both survive process death and reboot (WorkManager reschedules them).
 */
object CameraBackupScheduler {
    private const val PERIODIC_WORK = "camera-backup-periodic"
    private const val CHANGE_WORK = "camera-backup-change"
    private const val PERIOD_MINUTES = 15L

    fun apply(context: Context, enabled: Boolean, wifiOnly: Boolean, chargingOnly: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) {
            wm.cancelUniqueWork(PERIODIC_WORK)
            wm.cancelUniqueWork(CHANGE_WORK)
            return
        }
        val periodic = PeriodicWorkRequestBuilder<CameraBackupWorker>(PERIOD_MINUTES, TimeUnit.MINUTES)
            .setConstraints(constraints(wifiOnly, chargingOnly).build())
            .build()
        wm.enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,
            periodic,
        )
        enqueueChange(context, wifiOnly, chargingOnly)
    }

    /**
     * (Re-)arms the content-change one-time work. Called when enabling and at the end
     * of every worker run, so the trigger keeps observing after it fires once.
     */
    fun enqueueChange(context: Context, wifiOnly: Boolean, chargingOnly: Boolean) {
        val request = OneTimeWorkRequestBuilder<CameraBackupWorker>()
            .setConstraints(
                constraints(wifiOnly, chargingOnly)
                    .addContentUriTrigger(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true)
                    .addContentUriTrigger(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
                    .build(),
            )
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(CHANGE_WORK, ExistingWorkPolicy.REPLACE, request)
    }

    private fun constraints(wifiOnly: Boolean, chargingOnly: Boolean): Constraints.Builder =
        Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresCharging(chargingOnly)
}

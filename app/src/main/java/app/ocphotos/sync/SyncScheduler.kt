package app.ocphotos.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import app.ocphotos.data.settings.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

object SyncScheduler {
    private const val WORK_NAME = "ocphotos-sync"

    /** WorkManager clamps periodic work to 15 minutes, so only offer what it honours. */
    val INTERVAL_OPTIONS = listOf(15, 30, 60)
    private const val MIN_INTERVAL_MINUTES = 15L

    fun normalize(minutes: Int): Long = minutes.toLong().coerceAtLeast(MIN_INTERVAL_MINUTES)

    /** The interval to schedule at start and every time the stored setting changes (#91). */
    fun intervalsToSchedule(settings: Flow<AppSettings>): Flow<Long> =
        settings.map { normalize(it.syncIntervalMinutes) }.distinctUntilChanged()

    fun schedule(context: Context, intervalMinutes: Long) {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(intervalMinutes, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
            )
            .build()
        // UPDATE keeps the running period on a plain app start and applies a new
        // interval or constraint without cancelling a sync in progress.
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }
}

package app.ocphotos.sync

import app.ocphotos.data.settings.AppSettings
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncSchedulerTest {

    @Test
    fun `offered intervals are all honoured by WorkManager`() {
        assertEquals(listOf(15, 30, 60), SyncScheduler.INTERVAL_OPTIONS)
        assertTrue(SyncScheduler.INTERVAL_OPTIONS.all { it >= 15 })
    }

    @Test
    fun `stored intervals below the WorkManager minimum are raised to 15`() {
        assertEquals(15L, SyncScheduler.normalize(5))
        assertEquals(15L, SyncScheduler.normalize(0))
        assertEquals(30L, SyncScheduler.normalize(30))
        assertEquals(60L, SyncScheduler.normalize(60))
    }

    @Test
    fun `the stored interval is scheduled at start and again only when it changes`() = runTest {
        val settings = flowOf(15, 15, 30, 30, 60, 5, 15).map { AppSettings(syncIntervalMinutes = it) }

        val scheduled = SyncScheduler.intervalsToSchedule(settings).toList()

        assertEquals(listOf(15L, 30L, 60L, 15L), scheduled)
    }
}

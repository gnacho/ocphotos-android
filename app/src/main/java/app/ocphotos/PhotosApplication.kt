package app.ocphotos

import android.app.Application
import app.ocphotos.backup.CameraBackupScheduler
import app.ocphotos.di.AppContainer
import app.ocphotos.sync.SyncScheduler
import coil3.SingletonImageLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration

class PhotosApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)

        // osmdroid requires a user agent (OSM tile policy) and a cache dir under the
        // app storage (avoids WRITE_EXTERNAL_STORAGE on scoped storage).
        Configuration.getInstance().apply {
            userAgentValue = BuildConfig.APPLICATION_ID
            osmdroidBasePath = java.io.File(cacheDir, "osmdroid")
            osmdroidTileCache = java.io.File(cacheDir, "osmdroid/tiles")
        }

        // Coil singleton: AsyncImage picks up the authenticated OkHttp client.
        SingletonImageLoader.setSafe { container.imageLoader }

        // Rebind api + image credentials whenever the persisted session changes.
        appScope.launch {
            container.repository.session.collect { container.repository.bind(it) }
        }

        // Schedule with the stored interval at start and whenever it changes (#91).
        appScope.launch {
            SyncScheduler.intervalsToSchedule(container.settingsStore.settings).collect {
                SyncScheduler.schedule(this@PhotosApplication, it)
            }
        }

        // Keep the camera-backup work in step with its settings: enabling schedules the
        // periodic + content-change jobs, changing Wi-Fi/charging rebuilds the
        // constraints, disabling cancels everything (#85).
        appScope.launch {
            container.settingsStore.settings.collect { s ->
                CameraBackupScheduler.apply(
                    this@PhotosApplication,
                    s.cameraBackupEnabled,
                    s.cameraBackupWifiOnly,
                    s.cameraBackupChargingOnly,
                )
            }
        }
    }
}

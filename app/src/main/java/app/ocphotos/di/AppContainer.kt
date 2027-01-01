package app.ocphotos.di

import android.content.Context
import androidx.room.Room
import app.ocphotos.BuildConfig
import app.ocphotos.backup.AndroidMediaStoreSource
import app.ocphotos.backup.CameraBackupEngine
import app.ocphotos.backup.MediaStoreSource
import app.ocphotos.backup.OkHttpDavClient
import app.ocphotos.data.local.PhotosDatabase
import app.ocphotos.data.remote.ApiClient
import app.ocphotos.data.remote.Credentials
import app.ocphotos.data.repo.FilePlacesCache
import app.ocphotos.data.repo.PhotosRepository
import app.ocphotos.data.session.DataStoreSessionStore
import app.ocphotos.data.session.Session
import app.ocphotos.data.session.SessionStore
import app.ocphotos.data.settings.DataStoreSettingsStore
import app.ocphotos.data.settings.SettingsStore
import app.ocphotos.update.ApkUpdateInstaller
import app.ocphotos.update.ChannelUpdateRepository
import app.ocphotos.update.DataStoreUpdateChannelStore
import app.ocphotos.update.DataStoreUpdateStore
import app.ocphotos.update.FdroidIndex
import app.ocphotos.update.FdroidUpdateRepository
import app.ocphotos.update.GitHubReleases
import app.ocphotos.update.GitHubUpdateRepository
import app.ocphotos.update.UpdateChannel
import app.ocphotos.update.UpdateChannelStore
import app.ocphotos.update.UpdateInstaller
import app.ocphotos.update.UpdateRepository
import coil3.ImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

// Manual DI (no Hilt for the MVP): a single graph owned by the Application.
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val database: PhotosDatabase = Room.databaseBuilder(
        appContext,
        PhotosDatabase::class.java,
        "ocphotos.db",
    ).addMigrations(PhotosDatabase.MIGRATION_1_2).build()

    val sessionStore: SessionStore = DataStoreSessionStore(appContext)

    val settingsStore: SettingsStore = DataStoreSettingsStore(appContext)

    // MediaStore source shared by the backup engine and the settings screen (folder
    // picker). It is stateless beyond the ContentResolver, so a single instance is fine.
    val mediaStoreSource: MediaStoreSource = AndroidMediaStoreSource(appContext)

    // Current credentials, updated by the repository on bind(). Images (Coil) and
    // original downloads use the same OkHttp + AuthInterceptor so they carry auth.
    @Volatile private var credentials: Credentials? = null

    val httpClient: OkHttpClient = ApiClient.httpClient { credentials }

    // Images get their own dispatcher: a grid asks for a screenful of
    // thumbnails at once and each HEIC thumbnail costs the server about a
    // second of CPU and 100-200 MB to decode. Nine at once OOM-killed the
    // backend on a 2 GB container (ocapps#191), so the app walks the grid a
    // few images at a time. The connection pool is shared with the API client.
    private val imageClient: OkHttpClient = httpClient.newBuilder()
        .dispatcher(
            Dispatcher().apply {
                maxRequests = 4
                maxRequestsPerHost = 3
            },
        )
        .build()

    val imageLoader: ImageLoader by lazy {
        ImageLoader.Builder(appContext)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { imageClient }))
            }
            .build()
    }

    // WebDAV uploads stream large files, so they get their own write/read timeouts on
    // top of the shared client (which keeps the AuthInterceptor). Never buffered.
    private val davHttpClient: OkHttpClient = httpClient.newBuilder()
        .writeTimeout(10, TimeUnit.MINUTES)
        .readTimeout(10, TimeUnit.MINUTES)
        .build()

    val repository: PhotosRepository = PhotosRepository(
        sessionStore = sessionStore,
        assetDao = database.assetDao(),
        albumDao = database.albumDao(),
        apiFactory = { session ->
            ApiClient.create(session.baseUrl) { Credentials(session.username, session.token) }
        },
        httpClient = httpClient,
        onCredentialsChange = { credentials = it },
        onLogout = {
            imageLoader.memoryCache?.clear()
            imageLoader.diskCache?.clear()
        },
        placesCache = FilePlacesCache(File(appContext.cacheDir, "places.json")),
    )

    // The updater talks to GitHub and the project's F-Droid repository only: no
    // credentials, no interceptors of the photos API.
    private val updateHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    val updateInstaller: UpdateInstaller by lazy {
        ApkUpdateInstaller(appContext, updateHttpClient)
    }

    /** The update channel the user chose (#116); the build's default until one is picked. */
    val updateChannels: UpdateChannelStore by lazy {
        DataStoreUpdateChannelStore(
            appContext,
            UpdateChannel.of(BuildConfig.UPDATE_CHANNEL_DEFAULT) ?: UpdateChannel.STABLE,
        )
    }

    /**
     * GitHub releases for the stable channel, every build in the project's F-Droid repository for
     * the dev channel; both compared by versionCode.
     */
    val updateRepository: UpdateRepository by lazy {
        ChannelUpdateRepository(
            channels = updateChannels,
            stable = stableUpdateRepository,
            dev = FdroidUpdateRepository(
                fetchReleases = {
                    withContext(Dispatchers.IO) {
                        FdroidIndex.fetch(updateHttpClient, FDROID_REPO, appContext.packageName)
                    }
                },
                store = DataStoreUpdateStore(appContext, prefix = "dev_"),
            ),
        )
    }

    private val stableUpdateRepository: UpdateRepository by lazy {
        GitHubUpdateRepository(
            fetchReleases = {
                withContext(Dispatchers.IO) {
                    GitHubReleases.fetch(updateHttpClient, UPDATE_OWNER, UPDATE_REPO)
                }
            },
            store = DataStoreUpdateStore(appContext),
        )
    }

    // Builds the camera-backup engine for a bound session. The DAV base is the personal
    // space under `dav/spaces/<id>`, resolved through Graph (see OkHttpDavClient); the API
    // client is a fresh Retrofit instance for rescan + settings against the same credentials.
    fun cameraBackupEngine(session: Session): CameraBackupEngine =
        CameraBackupEngine(
            mediaStore = mediaStoreSource,
            uploadDao = database.uploadDao(),
            dav = OkHttpDavClient(davHttpClient, session.serverUrl),
            api = ApiClient.create(session.baseUrl) { Credentials(session.username, session.token) },
            onBatchUploaded = { repository.sync() },
        )

    private companion object {
        /** The repository the app's releases are published from. */
        const val UPDATE_OWNER = "gnacho"
        const val UPDATE_REPO = "ocphotos-android"

        /** The F-Droid repository the dev builds (and the stable releases) are published to. */
        const val FDROID_REPO = "https://fdroid.cloudless.club/repo"
    }
}

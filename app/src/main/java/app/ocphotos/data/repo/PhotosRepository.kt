package app.ocphotos.data.repo

import app.ocphotos.data.toEntity
import app.ocphotos.data.local.AlbumDao
import app.ocphotos.data.local.AlbumEntity
import app.ocphotos.data.local.AssetDao
import app.ocphotos.data.local.AssetEntity
import app.ocphotos.data.remote.Credentials
import app.ocphotos.data.remote.PhotosApi
import app.ocphotos.data.remote.dto.AddTagBody
import app.ocphotos.data.remote.dto.AddToAlbumBody
import app.ocphotos.data.remote.dto.ArchiveBody
import app.ocphotos.data.remote.dto.CalendarResponse
import app.ocphotos.data.remote.dto.DuplicatesResponse
import app.ocphotos.data.remote.dto.FavoriteBody
import app.ocphotos.data.remote.dto.FoldersResponse
import app.ocphotos.data.remote.dto.MemoriesResponse
import app.ocphotos.data.remote.dto.NameBody
import app.ocphotos.data.remote.dto.PhotoSettingsDto
import app.ocphotos.data.remote.dto.PlaceDto
import app.ocphotos.data.remote.dto.SettingsUpdateBody
import app.ocphotos.data.remote.dto.StatsResponse
import app.ocphotos.data.remote.dto.TagDto
import app.ocphotos.data.session.Session
import app.ocphotos.data.session.SessionStore
import app.ocphotos.sync.SyncEngine
import app.ocphotos.util.Geo
import app.ocphotos.util.isUnauthorized
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.HttpException
import java.io.File
import java.io.IOException

class PhotosRepository(
    private val sessionStore: SessionStore,
    private val assetDao: AssetDao,
    private val albumDao: AlbumDao,
    private val apiFactory: (Session) -> PhotosApi,
    private val httpClient: OkHttpClient,
    private val onCredentialsChange: (Credentials?) -> Unit,
    private val onLogout: () -> Unit = {},
    private val placesCache: PlacesCache = NoPlacesCache,
) {
    val session: Flow<Session?> = sessionStore.session

    @Volatile private var api: PhotosApi? = null

    // Account the places cache is keyed on: server + user of the bound session.
    @Volatile private var cacheAccount: String? = null

    // Observable on purpose: the timeline paints from Room before the persisted session
    // is restored, and image URLs are built from this origin. Without a StateFlow the
    // grid keeps empty URLs (and Coil never retries) until something else recomposes it.
    private val _serverOrigin = MutableStateFlow<String?>(null)
    val serverOrigin: StateFlow<String?> = _serverOrigin.asStateFlow()

    val isBound: Boolean get() = api != null

    // Bind the current session to a Retrofit client + image credentials. Called on
    // login, logout and app start (collected from the session flow).
    fun bind(session: Session?) {
        // New credentials deserve a clean verdict: the previous rejection says nothing
        // about whether these ones work.
        _unauthorized.value = false
        if (session == null) {
            api = null
            cacheAccount = null
            _serverOrigin.value = null
            onCredentialsChange(null)
        } else {
            api = apiFactory(session)
            cacheAccount = session.serverUrl.trimEnd('/') + "|" + session.username
            _serverOrigin.value = session.serverUrl.trimEnd('/')
            onCredentialsChange(Credentials(session.username, session.token))
        }
    }

    suspend fun login(session: Session) {
        sessionStore.save(session)
        bind(session)
    }

    suspend fun logout() {
        sessionStore.clear()
        bind(null)
        assetDao.clear()
        albumDao.clear()
        placesCache.clear()
        onLogout()
    }

    private fun requireApi(): PhotosApi =
        api ?: throw IllegalStateException("not logged in")

    // ---- Local reads (Room) ----
    val timeline: Flow<List<AssetEntity>> = assetDao.timeline()
    val favorites: Flow<List<AssetEntity>> = assetDao.favorites()
    val archived: Flow<List<AssetEntity>> = assetDao.archived()
    val count: Flow<Int> = assetDao.count()
    val albumsFlow: Flow<List<AlbumEntity>> = albumDao.all()
    fun search(q: String): Flow<List<AssetEntity>> = assetDao.search(q)

    suspend fun assetById(id: Long): AssetEntity? = assetDao.byId(id)

    // ---- Sync ----
    private val syncMutex = Mutex()

    // Counter bumped on every successful sync, whoever ran it. The background worker and
    // the timeline used to keep separate state, so a failure shown on screen survived a
    // later recovery in the background and claimed stale data that was no longer stale (#33).
    private val _syncGeneration = MutableStateFlow(0L)
    val syncGeneration: StateFlow<Long> = _syncGeneration.asStateFlow()

    // True once the server rejects the stored credentials. Retrying a 401 can only fail
    // again, so the worker must stop looping and the UI must offer a new sign-in (#35).
    private val _unauthorized = MutableStateFlow(false)
    val unauthorized: StateFlow<Boolean> = _unauthorized.asStateFlow()

    suspend fun sync(): Int = syncMutex.withLock { runSync() }

    private suspend fun runSync(clearFirst: Boolean = false): Int = try {
        if (clearFirst) {
            assetDao.clear()
            albumDao.clear()
        }
        SyncEngine(requireApi(), assetDao, albumDao).fullSync().also {
            _syncGeneration.value++
            _unauthorized.value = false
        }
    } catch (e: Throwable) {
        if (isUnauthorized(e)) _unauthorized.value = true
        throw e
    }

    // Drops the local mirror and rebuilds it from the server. Needed when the server
    // library was reindexed and the cached ids no longer exist (#33): without this the
    // timeline keeps showing rows whose thumbnails all answer 404, and the only way out
    // was signing out and back in.
    suspend fun resetLocalMirror(): Int = syncMutex.withLock { runSync(clearFirst = true) }

    // ---- Stats ----
    suspend fun stats(): StatsResponse = requireApi().stats()

    // ---- Mutations ----
    suspend fun setFavorite(id: Long, value: Boolean) {
        requireApi().favorite(id, FavoriteBody(value))
        assetDao.setFavorite(id, value)
    }

    suspend fun setArchived(id: Long, value: Boolean) {
        requireApi().archive(id, ArchiveBody(value))
        assetDao.setArchived(id, value)
    }

    // ---- Tags ----
    suspend fun tags(): List<TagDto> = requireApi().tags().tags

    suspend fun tagAssets(tag: String): List<AssetEntity> =
        requireApi().tagAssets(tag).assets.map { it.toEntity() }

    suspend fun assetTags(id: Long): List<String> = requireApi().assetTags(id).tags

    suspend fun addTag(id: Long, tag: String) = requireApi().addTag(id, AddTagBody(tag))

    suspend fun removeTag(id: Long, tag: String) = requireApi().removeTag(id, tag)

    // ---- Albums ----
    suspend fun refreshAlbums(): List<AlbumEntity> {
        val list = requireApi().albums().albums.map { it.toEntity() }
        albumDao.replaceAll(list)
        return list
    }

    suspend fun createAlbum(name: String): Long = requireApi().createAlbum(NameBody(name)).id

    suspend fun renameAlbum(id: Long, name: String) =
        requireApi().renameAlbum(id, NameBody(name))

    suspend fun deleteAlbum(id: Long) {
        requireApi().deleteAlbum(id)
        albumDao.clear()
    }

    suspend fun albumAssets(id: Long): List<AssetEntity> =
        requireApi().albumAssets(id).assets.map { it.toEntity() }

    suspend fun addToAlbum(id: Long, assetIds: List<Long>) =
        requireApi().addToAlbum(id, AddToAlbumBody(assetIds))

    suspend fun removeFromAlbum(id: Long, assetId: Long) =
        requireApi().removeFromAlbum(id, assetId)

    // ---- Folders ----
    suspend fun folders(path: String? = null): FoldersResponse = requireApi().folders(path)

    // ---- Memories ----
    suspend fun onThisDay(days: Int = 3): List<AssetEntity> =
        requireApi().onThisDay(days).assets.map { it.toEntity() }

    suspend fun highlights(): MemoriesResponse = requireApi().highlights()

    suspend fun calendar(): CalendarResponse = requireApi().calendar()

    // ---- Map ----
    // Places from the last successful places() call of this account, or null.
    suspend fun cachedPlaces(): List<PlaceDto>? = cacheAccount?.let { placesCache.read(it) }

    suspend fun places(): List<PlaceDto> {
        val account = cacheAccount
        val list = requireApi().places().places
        if (account != null && account == cacheAccount) placesCache.write(account, list)
        return list
    }

    // Photos of one place. The server resolves it in SQL; servers older than
    // ocapps v0.1.18 answer 404 and the 3 MB /geo list is filtered here instead,
    // which is what the map used to download on every visit.
    suspend fun placeAssets(place: PlaceDto): List<AssetEntity> = try {
        requireApi().placeAssets(place.lat, place.lon).assets.map { it.toEntity() }
    } catch (e: HttpException) {
        if (e.code() != 404) throw e
        geo().filter { a ->
            a.lat != null && a.lon != null &&
                Geo.round(a.lat) == Geo.round(place.lat) &&
                Geo.round(a.lon) == Geo.round(place.lon)
        }
    }

    suspend fun geo(): List<AssetEntity> = requireApi().geo().assets.map { it.toEntity() }

    // ---- Duplicates ----
    suspend fun duplicates(): DuplicatesResponse = requireApi().duplicates()

    // ---- Remote search (Explore) ----
    suspend fun searchRemote(q: String): List<AssetEntity> =
        requireApi().assets(q = q).assets.map { it.toEntity() }

    // ---- Rescan ----
    suspend fun rescan() = requireApi().rescan()

    // ---- Photo settings: folders to scan and folders to ignore (#64) ----
    suspend fun photoSettings(): PhotoSettingsDto = requireApi().settings()

    suspend fun savePhotoSettings(roots: List<String>, ignored: List<String>): PhotoSettingsDto =
        requireApi().putSettings(SettingsUpdateBody(roots, ignored))

    suspend fun browseFolders(path: String): List<String> =
        requireApi().settingsFolders(path.ifEmpty { null }).folders

    // ---- Image/stream URLs (resolved to the absolute server origin) ----
    fun thumbUrl(id: Long, width: Int = 400): String =
        _serverOrigin.value?.let { "$it/ocphotos-api/api/assets/$id/thumb?w=$width" } ?: ""

    fun originalUrl(id: Long): String =
        _serverOrigin.value?.let { "$it/ocphotos-api/api/assets/$id/original" } ?: ""

    suspend fun videoUrl(id: Long): String {
        val r = requireApi().videoUrl(id)
        return _serverOrigin.value?.let { "$it${r.url}" } ?: ""
    }

    // Downloads the original file (authenticated) to `dest`. Returns it or throws.
    suspend fun downloadOriginal(id: Long, dest: File): File {
        val url = originalUrl(id)
        if (url.isBlank()) throw IOException("not logged in")
        val request = Request.Builder().url(url).build()
        httpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            resp.body?.byteStream()?.use { input ->
                dest.outputStream().use { input.copyTo(it) }
            } ?: throw IOException("empty body")
        }
        return dest
    }
}

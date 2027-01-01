package app.ocphotos.testutil

import app.ocphotos.backup.DavClient
import app.ocphotos.backup.DavException
import app.ocphotos.backup.MediaFolder
import app.ocphotos.backup.MediaItem
import app.ocphotos.backup.MediaStoreSource
import app.ocphotos.data.local.AlbumDao
import app.ocphotos.data.local.AlbumEntity
import app.ocphotos.data.local.AssetDao
import app.ocphotos.data.local.AssetEntity
import app.ocphotos.data.local.UploadDao
import app.ocphotos.data.local.UploadEntity
import app.ocphotos.data.remote.PhotosApi
import app.ocphotos.data.remote.dto.AddTagBody
import app.ocphotos.data.remote.dto.AddToAlbumBody
import app.ocphotos.data.remote.dto.AlbumDto
import app.ocphotos.data.remote.dto.AlbumsResponse
import app.ocphotos.data.remote.dto.ArchiveBody
import app.ocphotos.data.remote.dto.AssetDto
import app.ocphotos.data.remote.dto.AssetTagsResponse
import app.ocphotos.data.remote.dto.AssetsResponse
import app.ocphotos.data.remote.dto.CalendarResponse
import app.ocphotos.data.remote.dto.CreateAlbumResponse
import app.ocphotos.data.remote.dto.DuplicatesResponse
import app.ocphotos.data.remote.dto.FavoriteBody
import app.ocphotos.data.remote.dto.FoldersResponse
import app.ocphotos.data.remote.dto.GeoResponse
import app.ocphotos.data.remote.dto.MemoriesResponse
import app.ocphotos.data.remote.dto.NameBody
import app.ocphotos.data.remote.dto.OnThisDayResponse
import app.ocphotos.data.remote.dto.PhotoSettingsDto
import app.ocphotos.data.remote.dto.PlaceDto
import app.ocphotos.data.remote.dto.PlacesResponse
import app.ocphotos.data.remote.dto.RescanResponse
import app.ocphotos.data.remote.dto.ResolveResponse
import app.ocphotos.data.remote.dto.SettingsFoldersResponse
import app.ocphotos.data.remote.dto.SettingsUpdateBody
import app.ocphotos.data.remote.dto.StatsResponse
import app.ocphotos.data.remote.dto.TagDto
import app.ocphotos.data.remote.dto.TagsResponse
import app.ocphotos.data.remote.dto.VideoUrlResponse
import app.ocphotos.data.repo.NoPlacesCache
import app.ocphotos.data.repo.PhotosRepository
import app.ocphotos.data.repo.PlacesCache
import app.ocphotos.data.session.Session
import app.ocphotos.data.session.SessionStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response
import java.io.ByteArrayInputStream
import java.io.InputStream

class FakeAssetDao : AssetDao {
    val items = LinkedHashMap<Long, AssetEntity>()
    var clearCalls = 0
    val deleteByIdsCalls = mutableListOf<List<Long>>()
    var lastUpsert: List<AssetEntity> = emptyList()
    val favoriteSetCalls = mutableListOf<Pair<Long, Boolean>>()
    val archivedSetCalls = mutableListOf<Pair<Long, Boolean>>()

    override suspend fun upsertAll(assets: List<AssetEntity>) {
        lastUpsert = assets
        assets.forEach { items[it.id] = it }
    }

    override fun timeline(): Flow<List<AssetEntity>> =
        MutableStateFlow(items.values.sortedWith(compareByDescending<AssetEntity> { it.takenAt }.thenByDescending { it.id }))

    override fun favorites(): Flow<List<AssetEntity>> = MutableStateFlow(items.values.filter { it.favorite })

    override fun archived(): Flow<List<AssetEntity>> = MutableStateFlow(items.values.filter { it.archived })

    override suspend fun withGeo(): List<AssetEntity> = items.values.filter { it.lat != null }

    override suspend fun byId(id: Long): AssetEntity? = items[id]

    override fun search(q: String): Flow<List<AssetEntity>> = MutableStateFlow(emptyList())

    override fun count(): Flow<Int> = MutableStateFlow(items.size)

    override fun favoriteCount(): Flow<Int> = MutableStateFlow(items.values.count { it.favorite })

    override suspend fun setFavorite(id: Long, value: Boolean) {
        favoriteSetCalls += id to value
        items[id]?.let { items[id] = it.copy(favorite = value) }
    }

    override suspend fun setArchived(id: Long, value: Boolean) {
        archivedSetCalls += id to value
        items[id]?.let { items[id] = it.copy(archived = value) }
    }

    override suspend fun allIds(): List<Long> = items.keys.toList()

    override suspend fun deleteByIds(ids: List<Long>) {
        deleteByIdsCalls += ids
        ids.forEach { items.remove(it) }
    }

    override suspend fun clear() {
        clearCalls++
        items.clear()
    }
}

class FakeAlbumDao : AlbumDao {
    val items = LinkedHashMap<Long, AlbumEntity>()
    var clearCalls = 0

    override suspend fun upsertAll(albums: List<AlbumEntity>) {
        albums.forEach { items[it.id] = it }
    }

    override fun all(): Flow<List<AlbumEntity>> =
        MutableStateFlow(items.values.sortedWith(compareByDescending<AlbumEntity> { it.createdAt }))

    override suspend fun byId(id: Long): AlbumEntity? = items[id]

    override suspend fun clear() {
        clearCalls++
        items.clear()
    }
}

class FakeSessionStore : SessionStore {
    private val _session = MutableStateFlow<Session?>(null)
    override val session: Flow<Session?> = _session
    var saved: Session? = null
        private set

    override suspend fun save(session: Session) {
        saved = session
        _session.value = session
    }

    override suspend fun clear() {
        _session.value = null
    }
}

class FakePhotosApi : PhotosApi {
    val all = mutableListOf<AssetDto>()
    var failStats = false
    var failAssets = false

    // When set, assets() fails with this HTTP status instead of a generic error. Used to
    // cover the 401 path, where the credentials are rejected rather than the server broken.
    var failAssetsWithStatus: Int? = null

    // Hook invoked at the start of assets() for instrumentation in tests.
    var onAssets: suspend () -> Unit = {}

    var tagsResult = listOf<TagDto>()
    var assetTagsResult = listOf<String>()
    var albumsResult = listOf<AlbumDto>()

    // When set, the viewer actions (favorite, archive, tags, add to album) throw it.
    var failActions: Throwable? = null
    val favoriteCalls = mutableListOf<Pair<Long, Boolean>>()
    val archiveCalls = mutableListOf<Pair<Long, Boolean>>()
    val addTagCalls = mutableListOf<Pair<Long, String>>()
    val removeTagCalls = mutableListOf<Pair<Long, String>>()

    override suspend fun stats(): StatsResponse {
        if (failStats) throw RuntimeException("unauthorized")
        return StatsResponse(assets = all.size.toLong())
    }

    override suspend fun assets(
        beforeTaken: Long?,
        beforeId: Long?,
        limit: Int?,
        favorites: Int?,
        archived: Int?,
        q: String?,
    ): AssetsResponse {
        assetPages++
        onAssets()
        failAssetsWithStatus?.let { throw httpError(it) }
        if (failAssets) throw RuntimeException("boom")
        // Like the server, a page holds either the archived assets or the rest, never both.
        var result = all.filter { it.archived == (archived == 1) }
        if (beforeTaken != null && beforeId != null) {
            result = result.filter {
                it.takenAt < beforeTaken || (it.takenAt == beforeTaken && it.id < beforeId)
            }
        }
        return AssetsResponse(result.take(limit ?: 500))
    }

    override suspend fun resolve(driveAliasAndItem: String): ResolveResponse = ResolveResponse(null)

    override suspend fun favorite(id: Long, body: FavoriteBody) {
        favoriteCalls += id to body.favorite
        failActions?.let { throw it }
    }

    override suspend fun archive(id: Long, body: ArchiveBody) {
        archiveCalls += id to body.archived
        failActions?.let { throw it }
    }

    override suspend fun duplicates(): DuplicatesResponse = DuplicatesResponse()

    override suspend fun videoUrl(id: Long): VideoUrlResponse = VideoUrlResponse("/ocphotos-api/api/video/$id")

    override suspend fun onThisDay(days: Int?): OnThisDayResponse = OnThisDayResponse()

    var highlightsResult = MemoriesResponse()
    var failHighlights = false
    // Hook invoked at the start of highlights(); lets a test make it slow.
    var onHighlights: suspend () -> Unit = {}

    override suspend fun highlights(): MemoriesResponse {
        onHighlights()
        if (failHighlights) throw RuntimeException("boom")
        return highlightsResult
    }

    override suspend fun calendar(): CalendarResponse = CalendarResponse()

    override suspend fun geo(): GeoResponse {
        geoCalls++
        return GeoResponse(geoResult)
    }

    var placesResult: List<PlaceDto> = emptyList()
    var placesError: Throwable? = null
    var geoResult: List<AssetDto> = emptyList()
    var geoCalls = 0
    var placeAssetsResult: List<AssetDto> = emptyList()
    var placeAssetsErrorStatus: Int? = null
    val placeAssetsCalls = mutableListOf<Pair<Double, Double>>()

    override suspend fun places(): PlacesResponse {
        placesError?.let { throw it }
        return PlacesResponse(placesResult)
    }

    override suspend fun placeAssets(lat: Double, lon: Double): AssetsResponse {
        placeAssetsCalls += lat to lon
        placeAssetsErrorStatus?.let { throw httpError(it) }
        return AssetsResponse(placeAssetsResult)
    }

    override suspend fun tags(): TagsResponse = TagsResponse(tagsResult)

    override suspend fun tagAssets(tag: String): AssetsResponse = AssetsResponse()

    override suspend fun assetTags(id: Long): AssetTagsResponse = AssetTagsResponse(assetTagsResult)

    override suspend fun addTag(id: Long, body: AddTagBody) {
        addTagCalls += id to body.tag
        failActions?.let { throw it }
    }

    override suspend fun removeTag(id: Long, tag: String) {
        removeTagCalls += id to tag
        failActions?.let { throw it }
    }

    override suspend fun folders(path: String?): FoldersResponse = FoldersResponse()

    override suspend fun albums(): AlbumsResponse = AlbumsResponse(albumsResult)

    override suspend fun createAlbum(body: NameBody): CreateAlbumResponse = CreateAlbumResponse(1)

    override suspend fun renameAlbum(id: Long, body: NameBody) {}

    override suspend fun deleteAlbum(id: Long) {}

    override suspend fun albumAssets(id: Long): AssetsResponse = AssetsResponse()

    override suspend fun addToAlbum(id: Long, body: AddToAlbumBody) {
        failActions?.let { throw it }
    }

    override suspend fun removeFromAlbum(id: Long, assetId: Long) {}

    override suspend fun rescan(): RescanResponse {
        rescanCalls++
        return RescanResponse("ok")
    }

    var photoSettingsResult = PhotoSettingsDto()
    /** Optional answers served one per settings() call before photoSettingsResult. */
    val settingsQueue = ArrayDeque<PhotoSettingsDto>()
    val savedSettingsCalls = mutableListOf<Pair<List<String>, List<String>>>()
    var putSettingsResult: PhotoSettingsDto? = null
    var putSettingsErrorStatus: Int? = null
    val folderListings = mutableMapOf<String, List<String>>()
    val browseCalls = mutableListOf<String>()
    var assetPages = 0
    var rescanCalls = 0

    override suspend fun settings(): PhotoSettingsDto =
        settingsQueue.removeFirstOrNull() ?: photoSettingsResult

    override suspend fun putSettings(body: SettingsUpdateBody): PhotoSettingsDto {
        savedSettingsCalls += body.scanRoots to body.ignoredFolders
        putSettingsErrorStatus?.let { throw httpError(it) }
        return putSettingsResult ?: PhotoSettingsDto(
            scanRoots = body.scanRoots,
            ignoredFolders = body.ignoredFolders,
            defaultScanRoot = "Fotos",
            effectiveScanRoot = body.scanRoots.firstOrNull() ?: "Fotos",
            effectiveScanRoots = body.scanRoots.ifEmpty { listOf("Fotos") },
        )
    }

    override suspend fun settingsFolders(path: String?): SettingsFoldersResponse {
        browseCalls += path ?: ""
        return SettingsFoldersResponse(
            path = path ?: "",
            folders = folderListings[path ?: ""] ?: emptyList(),
        )
    }
}

fun buildRepository(
    api: FakePhotosApi = FakePhotosApi(),
    assetDao: FakeAssetDao = FakeAssetDao(),
    albumDao: FakeAlbumDao = FakeAlbumDao(),
    sessionStore: FakeSessionStore = FakeSessionStore(),
    placesCache: PlacesCache = NoPlacesCache,
): PhotosRepository {
    val repo = PhotosRepository(
        sessionStore = sessionStore,
        assetDao = assetDao,
        albumDao = albumDao,
        apiFactory = { api },
        httpClient = OkHttpClient(),
        onCredentialsChange = {},
        placesCache = placesCache,
    )
    // Bind a session so requireApi() resolves to the fake (mirrors app startup).
    repo.bind(Session("https://test.example.com", "user", "token"))
    return repo
}

fun httpError(status: Int): HttpException = HttpException(
    Response.error<Any>(status, "".toResponseBody("application/json".toMediaType())),
)

fun assetDto(id: Long, takenAt: Long, favorite: Boolean = false, archived: Boolean = false): AssetDto =
    AssetDto(
        id = id,
        path = "/dav/spaces/p/x$id.jpg",
        filename = "x$id.jpg",
        mediaType = "image",
        takenAt = takenAt,
        width = 100,
        height = 100,
        size = 1000,
        favorite = favorite,
        archived = archived,
    )

fun albumDto(id: Long, name: String): AlbumDto = AlbumDto(id = id, name = name, count = 0, createdAt = id)

// ---- Camera backup fakes ----

class FakeUploadDao : UploadDao {
    val items = LinkedHashMap<Long, UploadEntity>()

    override suspend fun ids(): List<Long> = items.keys.toList()

    override suspend fun insert(upload: UploadEntity) {
        items[upload.mediaId] = upload
    }

    override suspend fun count(): Int = items.size
}

class FakeDavClient : DavClient {
    val mkdirCalls = mutableListOf<String>()
    val putCalls = mutableListOf<String>()
    /** Paths that already exist on the server (PUT answers 412). */
    val existing = mutableSetOf<String>()
    val written = mutableSetOf<String>()
    /** When set, PUT throws this error for every path. */
    var failWith: Throwable? = null
    /** When set, PUT to this path throws DavException(401). */
    var unauthorizedPath: String? = null

    override suspend fun mkdirs(path: String) {
        mkdirCalls += path
    }

    override suspend fun putIfAbsent(
        path: String,
        openStream: () -> InputStream,
        size: Long,
        contentType: String,
    ): Boolean {
        putCalls += path
        failWith?.let { throw it }
        unauthorizedPath?.let { if (path == it) throw DavException(401, "unauthorized") }
        if (path in existing) return false
        written += path
        return true
    }
}

class FakeMediaStoreSource(
    var items: List<MediaItem> = emptyList(),
    var folders: List<MediaFolder> = emptyList(),
) : MediaStoreSource {
    val opened = mutableListOf<Long>()

    override fun query(): List<MediaItem> = items

    override fun folders(): List<MediaFolder> = folders

    override fun open(item: MediaItem): InputStream {
        opened += item.id
        return ByteArrayInputStream(byteArrayOf(1, 2, 3))
    }
}

fun mediaItem(
    id: Long,
    displayName: String = "IMG_$id.jpg",
    size: Long = 1000,
    dateAdded: Long = 1000,
    dateModified: Long = 1000,
    dateTaken: Long = 0,
    mimeType: String = "image/jpeg",
    relativePath: String = "DCIM/Camera/",
): MediaItem = MediaItem(
    id = id,
    displayName = displayName,
    size = size,
    dateAdded = dateAdded,
    dateModified = dateModified,
    dateTaken = dateTaken,
    mimeType = mimeType,
    contentUri = "content://media/external/images/media/$id",
    relativePath = relativePath,
)

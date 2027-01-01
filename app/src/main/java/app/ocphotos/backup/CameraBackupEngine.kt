package app.ocphotos.backup

import app.ocphotos.data.local.UploadDao
import app.ocphotos.data.local.UploadEntity
import app.ocphotos.data.remote.PhotosApi
import app.ocphotos.util.isUnauthorized
import java.io.IOException

data class BackupResult(
    val uploaded: Int = 0,
    /** Items that still need uploading (failed or not yet attempted). */
    val pending: Int = 0,
    /** First non-fatal error of the batch; null when everything succeeded. */
    val error: Throwable? = null,
)

/**
 * Uploads new MediaStore photos/videos to the OpenCloud personal space over WebDAV.
 * It only ever uploads and records: nothing is deleted and no file is overwritten
 * (`If-None-Match: *`, collisions get a numeric suffix). 401/403 abort the run so the
 * worker can surface them; other errors are captured and returned for a retry.
 */
class CameraBackupEngine(
    private val mediaStore: MediaStoreSource,
    private val uploadDao: UploadDao,
    private val dav: DavClient,
    private val api: PhotosApi,
    private val onBatchUploaded: suspend () -> Unit = {},
) {
    suspend fun run(includeExisting: Boolean, enabledAtMillis: Long, cameraBackupFolder: String = ""): BackupResult {
        val settings = api.settings()
        val roots = settings.effectiveScanRoots.ifEmpty { listOf(settings.defaultScanRoot) }
        val destination = CameraBackupPaths.destinationFolder(roots, cameraBackupFolder)
        // DATE_ADDED is Unix seconds; only items added after enabling unless the user
        // asked to include what is already on the phone.
        val minDateAdded = if (includeExisting) null else enabledAtMillis / 1000
        val items = mediaStore.query().filter { minDateAdded == null || it.dateAdded >= minDateAdded }

        val uploadedIds = uploadDao.ids().toMutableSet()
        var uploaded = 0
        var firstError: Throwable? = null
        val madeDirs = mutableSetOf<String>()

        for (item in items) {
            if (item.id in uploadedIds) continue
            try {
                val path = uploadOne(destination, item, madeDirs)
                uploadDao.insert(UploadEntity(item.id, item.size, item.dateModified, path))
                uploadedIds += item.id
                uploaded++
            } catch (e: Throwable) {
                if (isUnauthorized(e) || isDavUnauthorized(e)) throw e
                firstError = e
                break
            }
        }

        if (uploaded > 0) {
            try {
                // Ask ocapps to index what just landed, then refresh the local mirror.
                api.rescan()
                onBatchUploaded()
            } catch (e: Throwable) {
                if (isUnauthorized(e)) throw e
                firstError = firstError ?: e
            }
        }

        val pending = items.count { it.id !in uploadedIds }
        return BackupResult(uploaded = uploaded, pending = pending, error = firstError)
    }

    private suspend fun uploadOne(
        destination: String,
        item: MediaItem,
        madeDirs: MutableSet<String>,
    ): String {
        // DATE_TAKEN is millis; fall back to DATE_ADDED (seconds) when absent.
        val taken = if (item.dateTaken > 0) item.dateTaken else item.dateAdded * 1000
        var suffix = 0
        while (true) {
            val path = CameraBackupPaths.remotePath(destination, taken, item.displayName, suffix)
            val dir = path.substringBeforeLast('/', "")
            if (dir.isNotEmpty() && madeDirs.add(dir)) dav.mkdirs(dir)
            val written = dav.putIfAbsent(
                path = path,
                openStream = { mediaStore.open(item) },
                size = item.size,
                contentType = item.mimeType,
            )
            if (written) return path
            suffix++
            if (suffix > MAX_COLLISIONS) throw IOException("too many name collisions at $path")
        }
    }

    companion object {
        const val MAX_COLLISIONS = 100
    }
}

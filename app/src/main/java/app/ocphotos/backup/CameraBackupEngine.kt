package app.ocphotos.backup

import app.ocphotos.data.local.UploadDao
import app.ocphotos.data.local.UploadEntity
import app.ocphotos.data.remote.PhotosApi
import app.ocphotos.data.settings.CameraBackupRule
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
 * Uploads new MediaStore photos/videos to the OpenCloud personal space over WebDAV,
 * one destination per configured folder rule. It only ever uploads and records:
 * nothing is deleted and no file is overwritten (`If-None-Match: *`, collisions get a
 * numeric suffix). 401/403 abort the run so the worker can surface them; other errors
 * are captured and returned for a retry.
 */
class CameraBackupEngine(
    private val mediaStore: MediaStoreSource,
    private val uploadDao: UploadDao,
    private val dav: DavClient,
    private val api: PhotosApi,
    private val onBatchUploaded: suspend () -> Unit = {},
) {
    suspend fun run(
        includeExisting: Boolean,
        enabledAtMillis: Long,
        rules: List<CameraBackupRule>,
    ): BackupResult {
        val settings = api.settings()
        val roots = settings.effectiveScanRoots.ifEmpty { listOf(settings.defaultScanRoot) }

        // Resolve each rule once: its destination and the "added after" cutoff. A new
        // rule only uploads items added after it was created (unless the user asked to
        // include what is already on the phone), so enabling e.g. WhatsApp later does
        // not silently upload years of history. The cutoff is never older than the last
        // enable, preserving the "from now on" window of the single-folder behaviour.
        val resolved = rules.associateBy(
            keySelector = { CameraBackupPaths.normaliseSource(it.sourcePath) },
            valueTransform = { rule ->
                ResolvedRule(
                    destination = CameraBackupPaths.destinationFolder(roots, rule.destination),
                    minDateAdded = if (includeExisting) null
                    else maxOf(enabledAtMillis, rule.addedAt) / 1000,
                )
            },
        )

        // Exact folder match only: an item is backed up when its RELATIVE_PATH equals a
        // rule's source path (normalised with a trailing slash). Subfolders are NOT
        // included unless MediaStore reports them as their own path.
        val items = mediaStore.query().filter { item ->
            val rule = resolved[CameraBackupPaths.normaliseSource(item.relativePath)] ?: return@filter false
            rule.minDateAdded == null || item.dateAdded >= rule.minDateAdded
        }

        val uploadedIds = uploadDao.ids().toMutableSet()
        var uploaded = 0
        var firstError: Throwable? = null
        val madeDirs = mutableSetOf<String>()

        for (item in items) {
            if (item.id in uploadedIds) continue
            val rule = resolved.getValue(CameraBackupPaths.normaliseSource(item.relativePath))
            try {
                val path = uploadOne(rule.destination, item, madeDirs)
                uploadDao.insert(UploadEntity(item.id, item.size, item.dateModified, path))
                uploadedIds += item.id
                uploaded++
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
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
                if (e is kotlinx.coroutines.CancellationException) throw e
                if (isUnauthorized(e)) throw e
                firstError = firstError ?: e
            }
        }

        val pending = items.count { it.id !in uploadedIds }
        return BackupResult(uploaded = uploaded, pending = pending, error = firstError)
    }

    private data class ResolvedRule(
        val destination: String,
        val minDateAdded: Long?,
    )

    private suspend fun uploadOne(
        destination: String,
        item: MediaItem,
        madeDirs: MutableSet<String>,
    ): String {
        var suffix = 0
        while (true) {
            val path = CameraBackupPaths.remotePath(destination, item.displayName, suffix)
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

package app.ocphotos.data.download

import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream

/**
 * Folder under shared storage where downloads land, visible to the gallery and kept on
 * uninstall. "Pictures" is the value of Environment.DIRECTORY_PICTURES, written out so the
 * entry can be unit tested without the framework.
 */
const val DOWNLOAD_RELATIVE_PATH = "Pictures/ocphotos"

enum class MediaKind { IMAGE, VIDEO }

/** What a download is inserted into MediaStore as. */
data class MediaStoreEntry(
    val kind: MediaKind,
    val displayName: String,
    val mimeType: String,
    val relativePath: String = DOWNLOAD_RELATIVE_PATH,
) {
    /**
     * Columns of the insert. The row stays pending, hidden from other apps, until the
     * bytes are written. MediaStore adds a suffix when the name is taken instead of
     * overwriting the earlier file.
     */
    fun columns(): Map<String, Any> = mapOf(
        MediaStore.MediaColumns.DISPLAY_NAME to displayName,
        MediaStore.MediaColumns.MIME_TYPE to mimeType,
        MediaStore.MediaColumns.RELATIVE_PATH to relativePath,
        MediaStore.MediaColumns.IS_PENDING to 1,
    )
}

/** A finished download: where MediaStore put it and the name it chose. */
data class SavedMedia(val uri: Uri, val relativePath: String, val displayName: String) {
    val location: String get() = "$relativePath/$displayName"
}

private val MIME_BY_EXTENSION = mapOf(
    "jpg" to "image/jpeg",
    "jpeg" to "image/jpeg",
    "png" to "image/png",
    "gif" to "image/gif",
    "webp" to "image/webp",
    "heic" to "image/heic",
    "heif" to "image/heif",
    "avif" to "image/avif",
    "bmp" to "image/bmp",
    "tif" to "image/tiff",
    "tiff" to "image/tiff",
    "dng" to "image/x-adobe-dng",
    "mp4" to "video/mp4",
    "m4v" to "video/mp4",
    "mov" to "video/quicktime",
    "3gp" to "video/3gpp",
    "mkv" to "video/x-matroska",
    "webm" to "video/webm",
    "avi" to "video/x-msvideo",
)

/** MIME type from the file extension. Anything unknown is saved as a JPEG image, the common case. */
fun mimeTypeFor(filename: String): String =
    MIME_BY_EXTENSION[filename.substringAfterLast('.', "").lowercase()] ?: "image/jpeg"

fun mediaStoreEntryFor(filename: String, mediaType: String? = null): MediaStoreEntry {
    val name = filename.substringAfterLast('/').ifBlank { "photo.jpg" }
    val mime = mimeTypeFor(name)
    val kind = if (mediaType == "video" || mime.startsWith("video/")) MediaKind.VIDEO else MediaKind.IMAGE
    val fixedMime = if (kind == MediaKind.VIDEO && !mime.startsWith("video/")) "video/mp4" else mime
    return MediaStoreEntry(kind, name, fixedMime)
}

/**
 * Saves downloads into shared storage through MediaStore (#95). Needs no storage
 * permission from API 29 (the app's minSdk) on. A failed write removes the pending row.
 */
class MediaStoreSaver(private val resolver: ContentResolver) {

    suspend fun save(
        filename: String,
        mediaType: String?,
        write: suspend (OutputStream) -> Unit,
    ): SavedMedia = withContext(Dispatchers.IO) {
        val entry = mediaStoreEntryFor(filename, mediaType)
        val collection = when (entry.kind) {
            MediaKind.IMAGE -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            MediaKind.VIDEO -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val values = ContentValues().apply {
            entry.columns().forEach { (key, value) ->
                when (value) {
                    is Int -> put(key, value)
                    else -> put(key, value.toString())
                }
            }
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("MediaStore refused the file")
        try {
            val out = resolver.openOutputStream(uri) ?: throw IOException("cannot open $uri")
            out.use { write(it) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        SavedMedia(uri, entry.relativePath, displayNameOf(uri) ?: entry.displayName)
    }

    private fun displayNameOf(uri: Uri): String? =
        resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
}

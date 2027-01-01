package app.ocphotos.backup

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.IOException
import java.io.InputStream

// One media item from MediaStore. Pure data (no Android types) so the backup engine
// stays JVM-testable; the content URI travels as a String and only the Android source
// resolves it.
data class MediaItem(
    val id: Long,
    val displayName: String,
    val size: Long,
    /** MediaStore DATE_ADDED, Unix SECONDS. */
    val dateAdded: Long,
    /** MediaStore DATE_MODIFIED, Unix SECONDS. */
    val dateModified: Long,
    /** MediaStore DATE_TAKEN, millis (0 when absent, e.g. some videos). */
    val dateTaken: Long,
    val mimeType: String,
    /** Content URI as a String (android.net.Uri.toString()). */
    val contentUri: String,
    /** MediaStore RELATIVE_PATH, e.g. "DCIM/Camera/". */
    val relativePath: String,
)

// One phone folder (a MediaStore bucket) with its label and item count, for the
// per-folder backup picker.
data class MediaFolder(
    val relativePath: String,
    val label: String,
    val count: Int,
)

// Source of the phone's images and videos. Abstract so the engine can be driven with
// an in-memory fake in unit tests.
interface MediaStoreSource {
    fun query(): List<MediaItem>
    fun folders(): List<MediaFolder>
    fun open(item: MediaItem): InputStream
}

// Real implementation over MediaStore. It reads images and videos from the primary
// external volume; filtering by "added after enable" is the engine's job, not the
// query's, so the engine stays the single testable source of truth for it.
class AndroidMediaStoreSource(context: Context) : MediaStoreSource {

    private val resolver: ContentResolver = context.contentResolver

    override fun query(): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        items += queryCollection(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        items += queryCollection(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        return items
    }

    override fun folders(): List<MediaFolder> {
        val counts = LinkedHashMap<String, MediaFolder>()
        accumulate(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, counts)
        accumulate(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, counts)
        return counts.values.toList()
    }

    override fun open(item: MediaItem): InputStream {
        val uri = Uri.parse(item.contentUri)
        return resolver.openInputStream(uri)
            ?: throw IOException("cannot open ${item.displayName}")
    }

    private fun queryCollection(collection: Uri): List<MediaItem> {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.RELATIVE_PATH,
        )
        val result = mutableListOf<MediaItem>()
        resolver.query(collection, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val addedCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val modifiedCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            val takenCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val relCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                result += MediaItem(
                    id = id,
                    displayName = cursor.getString(nameCol) ?: "",
                    size = cursor.getLong(sizeCol),
                    dateAdded = cursor.getLong(addedCol),
                    dateModified = cursor.getLong(modifiedCol),
                    dateTaken = cursor.getLong(takenCol),
                    mimeType = cursor.getString(mimeCol) ?: "application/octet-stream",
                    contentUri = ContentUris.withAppendedId(collection, id).toString(),
                    relativePath = cursor.getString(relCol) ?: "",
                )
            }
        }
        return result
    }

    private fun accumulate(collection: Uri, counts: MutableMap<String, MediaFolder>) {
        val projection = arrayOf(
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
        )
        resolver.query(collection, projection, null, null, null)?.use { cursor ->
            val pathCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            while (cursor.moveToNext()) {
                val path = cursor.getString(pathCol) ?: ""
                val label = cursor.getString(nameCol).orEmpty()
                val existing = counts[path]
                if (existing == null) {
                    counts[path] = MediaFolder(
                        relativePath = path,
                        label = label.ifBlank { path.trim('/').substringAfterLast('/') },
                        count = 1,
                    )
                } else {
                    counts[path] = existing.copy(count = existing.count + 1)
                }
            }
        }
    }
}

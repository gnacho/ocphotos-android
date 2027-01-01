package app.ocphotos.backup

import java.io.IOException
import java.io.InputStream

// Minimal WebDAV client surface for the camera backup. It only needs MKCOL and
// a never-overwrite PUT; everything else (listing, deletes) is deliberately out of
// scope: the backup only ever uploads, never reads back or removes.
interface DavClient {

    /**
     * Ensures every directory segment of [path] exists (MKCOL one at a time). A 405
     * ("already exists") is treated as success, matching OpenCloud/Nextcloud.
     */
    suspend fun mkdirs(path: String)

    /**
     * PUTs the stream opened by [openStream] to [path] with `If-None-Match: *`, so an
     * existing file is never overwritten. Returns true when the file was written and
     * false when one already exists there (HTTP 412). Any other failure throws.
     */
    suspend fun putIfAbsent(
        path: String,
        openStream: () -> InputStream,
        size: Long,
        contentType: String,
    ): Boolean
}

/** A DAV failure carrying the HTTP status, so 401/403 can stop the backup loop. */
class DavException(val code: Int, message: String) : IOException(message)

fun isDavUnauthorized(e: Throwable): Boolean =
    e is DavException && (e.code == 401 || e.code == 403)

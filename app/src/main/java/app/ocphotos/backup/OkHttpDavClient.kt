package app.ocphotos.backup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import java.io.InputStream

// OkHttp-backed DAV client. The upload PUT body streams straight from the
// ContentResolver InputStream (opened lazily inside writeTo), so files are never
// buffered in memory and never copied into app storage.
class OkHttpDavClient(
    private val httpClient: OkHttpClient,
    private val baseUrl: String,
) : DavClient {

    override suspend fun mkdirs(path: String) = withContext(Dispatchers.IO) {
        var current = ""
        path.trim('/').split('/').filter { it.isNotEmpty() }.forEach { part ->
            current += "/$part"
            val req = Request.Builder().url(url(current)).method("MKCOL", null).build()
            httpClient.newCall(req).execute().use { res ->
                // 201/2xx created, 405 already exists. Anything else fails.
                if (!res.isSuccessful && res.code != 405) {
                    throw DavException(res.code, "MKCOL $current -> HTTP ${res.code}")
                }
            }
        }
    }

    override suspend fun putIfAbsent(
        path: String,
        openStream: () -> InputStream,
        size: Long,
        contentType: String,
    ): Boolean = withContext(Dispatchers.IO) {
        val body = object : RequestBody() {
            override fun contentType() = contentType.toMediaTypeOrNull()
            override fun contentLength() = size
            override fun writeTo(sink: okio.BufferedSink) {
                openStream().use { input -> input.copyTo(sink.outputStream()) }
            }
        }
        val req = Request.Builder()
            .url(url(path))
            .header("If-None-Match", "*")
            .put(body)
            .build()
        httpClient.newCall(req).execute().use { res ->
            when {
                res.isSuccessful -> true
                res.code == 412 -> false // a file already exists there
                else -> throw DavException(res.code, "PUT $path -> HTTP ${res.code}")
            }
        }
    }

    private fun url(path: String): HttpUrl {
        val builder = baseUrl.toHttpUrl().newBuilder()
        path.trim('/').split('/').filter { it.isNotEmpty() }.forEach { builder.addPathSegment(it) }
        return builder.build()
    }

    companion object {
        // The legacy personal-space alias OpenCloud keeps next to the spaces API. It
        // avoids a PROPFIND/Graph call to discover the personal space id. ASSUMPTION to
        // verify end-to-end: OpenCloud still serves /remote.php/dav/files/<user>/.
        fun baseUrl(serverOrigin: String, username: String): String {
            val base = serverOrigin.trimEnd('/').toHttpUrl().newBuilder()
                .addPathSegments("remote.php/dav/files/$username")
                .build()
            return "$base/"
        }
    }
}

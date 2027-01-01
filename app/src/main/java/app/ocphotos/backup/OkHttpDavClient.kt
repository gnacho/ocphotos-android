package app.ocphotos.backup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.InputStream

// WebDAV client for the user's personal space on OpenCloud.
//
// The base is the canonical spaces endpoint `<origin>/dav/spaces/<personal drive id>/`.
// The legacy aliases (`remote.php/dav/files/<user>`, `remote.php/webdav`) are NOT
// reliable: on an OpenCloud 9.3.0 instance both answered 404 while the spaces path
// answered 207. The drive id is resolved once through Graph and cached.
class OkHttpDavClient(
    private val httpClient: OkHttpClient,
    private val serverOrigin: String,
) : DavClient {

    private val baseLock = Mutex()
    private var cachedBase: String? = null

    override suspend fun mkdirs(path: String) = withContext(Dispatchers.IO) {
        val base = base()
        var current = ""
        path.trim('/').split('/').filter { it.isNotEmpty() }.forEach { part ->
            current += "/$part"
            val req = Request.Builder().url(url(base, current)).method("MKCOL", null).build()
            httpClient.newCall(req).execute().use { res ->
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
        val base = base()
        // OpenCloud 9.3.0 ignores `If-None-Match: *` on PUT and overwrites (measured: a
        // second PUT answered 204). Check the target first; the header stays for servers
        // that do honour it.
        if (exists(url(base, path))) return@withContext false
        val body = object : RequestBody() {
            override fun contentType() = contentType.toMediaTypeOrNull()
            override fun contentLength() = size
            override fun writeTo(sink: okio.BufferedSink) {
                openStream().use { input -> input.copyTo(sink.outputStream()) }
            }
        }
        val req = Request.Builder()
            .url(url(base, path))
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

    private fun exists(target: HttpUrl): Boolean {
        val req = Request.Builder()
            .url(target)
            .header("Depth", "0")
            .method("PROPFIND", ByteArray(0).toRequestBody())
            .build()
        return httpClient.newCall(req).execute().use { res -> existsFromStatus(res.code) }
    }

    // Resolves (once) the DAV base of the personal space through Graph.
    private suspend fun base(): String = baseLock.withLock {
        cachedBase ?: withContext(Dispatchers.IO) {
            val req = Request.Builder().url(drivesUrl(serverOrigin)).get().build()
            val id = httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    throw DavException(res.code, "GET me/drives -> HTTP ${res.code}")
                }
                personalDriveId(res.body.string())
            } ?: throw DavException(404, "no personal drive in me/drives")
            spacesBaseUrl(serverOrigin, id)
        }.also { cachedBase = it }
    }

    private fun url(base: String, path: String): HttpUrl {
        val builder = base.toHttpUrl().newBuilder()
        path.trim('/').split('/').filter { it.isNotEmpty() }.forEach { builder.addPathSegment(it) }
        return builder.build()
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun drivesUrl(serverOrigin: String): HttpUrl =
            serverOrigin.trimEnd('/').toHttpUrl().newBuilder()
                .addPathSegments("graph/v1.0/me/drives")
                .addQueryParameter("\$filter", "driveType eq 'personal'")
                .build()

        // Id of the first personal drive in a Graph `me/drives` answer, or null.
        fun personalDriveId(body: String): String? = runCatching {
            json.parseToJsonElement(body).jsonObject["value"]?.jsonArray
                ?.map { it.jsonObject }
                ?.firstOrNull { it.stringOf("driveType") == "personal" }
                ?.stringOf("id")
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()

        fun spacesBaseUrl(serverOrigin: String, driveId: String): String {
            val base = serverOrigin.trimEnd('/').toHttpUrl().newBuilder()
                .addPathSegments("dav/spaces")
                .addPathSegment(driveId)
                .build()
            return "$base/"
        }

        // PROPFIND Depth 0 status -> does the target exist? Anything unexpected is an error,
        // so a doubtful answer never leads to a PUT that could overwrite.
        fun existsFromStatus(code: Int): Boolean = when (code) {
            200, 207 -> true
            404 -> false
            else -> throw DavException(code, "PROPFIND -> HTTP $code")
        }

        private fun JsonObject.stringOf(key: String): String? =
            this[key]?.jsonPrimitive?.takeIf { it.isString }?.content
    }
}

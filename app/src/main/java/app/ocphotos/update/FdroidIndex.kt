package app.ocphotos.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * The builds of one package in an F-Droid repository, read from its `index-v2.json` (#116). The
 * dev channel reads every build of the app there: the stable releases (`0.2.28`) and the dev
 * builds (`0.2.28-dev.3`), ordered by the versionCode the index publishes.
 */
object FdroidIndex {

    private val json = Json { ignoreUnknownKeys = true }

    /** The builds of [packageName] in the repository at [repoBase], highest versionCode first. */
    fun fetch(client: OkHttpClient, repoBase: String, packageName: String): List<AppRelease> {
        val request = Request.Builder().url("$repoBase/index-v2.json").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("The F-Droid repository answered ${response.code}")
            return parse(response.body.string(), repoBase, packageName)
        }
    }

    /**
     * The builds of [packageName] in the index [body], highest versionCode first. A build without
     * a versionCode, a file name or a SHA-256 is left out: it could not be offered safely.
     */
    internal fun parse(body: String, repoBase: String, packageName: String): List<AppRelease> {
        val root = try {
            json.parseToJsonElement(body) as? JsonObject
        } catch (e: Exception) {
            throw IOException("The F-Droid repository answered something unexpected", e)
        } ?: throw IOException("The F-Droid repository answered something unexpected")
        val versions = root.obj("packages")?.obj(packageName)?.obj("versions") ?: return emptyList()
        return versions.values.mapNotNull { (it as? JsonObject)?.toRelease(repoBase) }
            .sortedByDescending { it.versionCode }
    }

    private fun JsonObject.toRelease(repoBase: String): AppRelease? {
        val file = obj("file") ?: return null
        val manifest = obj("manifest") ?: return null
        val code = manifest.long("versionCode") ?: return null
        val name = file.string("name")?.takeIf { it.isNotEmpty() } ?: return null
        val sha256 = file.string("sha256")
            ?.takeIf { it.length == 64 && it.all { c -> c.isDigit() || c in 'a'..'f' || c in 'A'..'F' } }
            ?: return null
        val versionName = manifest.string("versionName") ?: code.toString()
        val url = repoBase + (if (name.startsWith("/")) name else "/$name")
        return AppRelease(
            version = versionName,
            url = url,
            notes = whatsNew() ?: "Build $versionName",
            publishedAt = long("added"),
            apk = ReleaseApk(url, file.long("size") ?: 0, sha256),
            versionCode = code,
        )
    }

    /** The release notes, in English when there are several languages. */
    private fun JsonObject.whatsNew(): String? {
        val notes = get("whatsNew") ?: return null
        val text = when (notes) {
            is JsonPrimitive -> notes.contentOrNull
            is JsonObject -> (notes["en-US"] ?: notes["en"] ?: notes.values.firstOrNull())
                ?.let { (it as? JsonPrimitive)?.contentOrNull }
            else -> null
        }
        return text?.takeIf { it.isNotBlank() }
    }

    private fun JsonObject.obj(key: String): JsonObject? = get(key) as? JsonObject

    private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.long(key: String): Long? = (get(key) as? JsonPrimitive)?.longOrNull
}

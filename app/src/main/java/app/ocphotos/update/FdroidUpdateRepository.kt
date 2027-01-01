package app.ocphotos.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * The updates of the dev build (#116), published to the project's F-Droid repository. A build is
 * newer when its versionCode is higher than [installedVersionCode]; the version names passed in
 * by the callers are ignored, since the dev names (`0.2.27+dev.3.abc1234`) do not sort.
 *
 * Like [GitHubUpdateRepository] it asks at most once every [CHECK_INTERVAL_MS], keeps what it
 * found in [store] and remembers the skipped build (as its versionCode).
 */
class FdroidUpdateRepository(
    private val fetchReleases: suspend () -> List<AppRelease>,
    private val store: UpdateStore,
    private val installedVersionCode: Long,
    private val now: () -> Long = { System.currentTimeMillis() },
) : UpdateRepository {

    private val mutex = Mutex()

    override suspend fun availableUpdate(installedVersion: String): AppUpdate? = mutex.withLock {
        val state = store.read()
        val known = if (checkDue(state)) check(state) else stored(state)
        val newer = newer(known, installedVersionCode)
        val skipped = state.skipped?.toLongOrNull()
        val latest = newer.firstOrNull()
            ?.takeUnless { skipped != null && (it.versionCode ?: 0) <= skipped }
            ?: return null
        AppUpdate(latest, newer)
    }

    override suspend fun checkNow(installedVersion: String): Result<AppUpdate?> = mutex.withLock {
        val state = store.read()
        val releases = try {
            fetchReleases()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Result.failure(e)
        }
        save(state, releases)
        val newer = newer(releases, installedVersionCode)
        Result.success(newer.firstOrNull()?.let { AppUpdate(it, newer) })
    }

    override suspend fun skip(release: AppRelease) = mutex.withLock {
        val code = release.versionCode ?: return@withLock
        store.write(store.read().copy(skipped = code.toString()))
    }

    private suspend fun check(state: UpdateState): List<AppRelease> {
        val releases = try {
            fetchReleases()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return stored(state)
        }
        save(state, releases)
        return releases
    }

    private suspend fun save(state: UpdateState, releases: List<AppRelease>) {
        store.write(state.copy(checkedAt = now(), retryAt = 0, releases = encode(releases)))
    }

    private fun checkDue(state: UpdateState): Boolean {
        if (state.checkedAt == 0L) return true
        val elapsed = now() - state.checkedAt
        return elapsed !in 0 until CHECK_INTERVAL_MS
    }

    private fun stored(state: UpdateState): List<AppRelease> {
        val text = state.releases ?: return emptyList()
        return try {
            json.decodeFromString(StoredReleases, text).map {
                AppRelease(
                    version = it.version,
                    url = it.url,
                    notes = it.notes,
                    publishedAt = it.publishedAt,
                    apk = ReleaseApk(it.url, it.size, it.sha256),
                    versionCode = it.versionCode,
                )
            }
        } catch (_: SerializationException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        }
    }

    private fun encode(releases: List<AppRelease>): String? {
        val stored = releases.mapNotNull { release ->
            val apk = release.apk ?: return@mapNotNull null
            val code = release.versionCode ?: return@mapNotNull null
            StoredBuild(release.version, code, apk.url, release.notes, release.publishedAt, apk.size, apk.sha256)
        }
        if (stored.isEmpty()) return null
        return json.encodeToString(StoredReleases, stored)
    }

    @Serializable
    private class StoredBuild(
        val version: String,
        val versionCode: Long,
        val url: String,
        val notes: String = "",
        val publishedAt: Long? = null,
        val size: Long = 0,
        val sha256: String? = null,
    )

    companion object {
        const val CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000

        /** The builds of [releases] with a versionCode above [installedVersionCode], highest first. */
        internal fun newer(releases: List<AppRelease>, installedVersionCode: Long): List<AppRelease> =
            releases
                .filter { (it.versionCode ?: 0) > installedVersionCode }
                .sortedByDescending { it.versionCode }

        private val json = Json { ignoreUnknownKeys = true }
        private val StoredReleases = ListSerializer(StoredBuild.serializer())
    }
}

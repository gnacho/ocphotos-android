package app.ocphotos.update

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

private class MemoryUpdateStore(var state: UpdateState = UpdateState()) : UpdateStore {
    override suspend fun read(): UpdateState = state
    override suspend fun write(state: UpdateState) {
        this.state = state
    }
}

private fun build(name: String, code: Long = AppVersion.code(name)!!) = AppRelease(
    version = name,
    url = "https://fdroid.cloudless.club/repo/app.ocphotos_$code.apk",
    apk = ReleaseApk("https://fdroid.cloudless.club/repo/app.ocphotos_$code.apk", 10, "a".repeat(64)),
    versionCode = code,
)

class FdroidUpdateRepositoryTest {

    // The dev channel sees stable releases and dev builds alike.
    private val newest = build("0.2.28-dev.2") // 2028002
    private val middle = build("0.2.28-dev.1") // 2028001
    private val oldest = build("0.2.27") // 2027999

    @Test
    fun `offers the build with the highest versionCode above the installed one`() = runTest {
        val repo = FdroidUpdateRepository({ listOf(middle, newest, oldest) }, MemoryUpdateStore()) { 1000 }
        val update = repo.availableUpdate(2027999)
        assertEquals(2028002L, update?.latest?.versionCode)
        assertEquals(listOf(2028002L, 2028001L), update?.releases?.map { it.versionCode })
    }

    @Test
    fun `offers the stable release over the dev builds of its version`() = runTest {
        val stable = build("0.2.28")
        val repo = FdroidUpdateRepository({ listOf(newest, stable, middle) }, MemoryUpdateStore()) { 1000 }
        assertEquals("0.2.28", repo.checkNow(AppVersion.code("0.2.28-dev.2")!!).getOrThrow()?.latest?.version)
    }

    @Test
    fun `offers nothing when the installed versionCode is the same`() = runTest {
        val repo = FdroidUpdateRepository({ listOf(newest, middle) }, MemoryUpdateStore()) { 1000 }
        assertNull(repo.availableUpdate(2028002))
    }

    @Test
    fun `offers nothing when the installed versionCode is higher, such as the stable release`() = runTest {
        val repo = FdroidUpdateRepository({ listOf(newest) }, MemoryUpdateStore()) { 1000 }
        assertNull(repo.availableUpdate(2028999))
        assertNull(repo.checkNow(2028999).getOrThrow())
    }

    @Test
    fun `asks once a day and answers from what it kept in between`() = runTest {
        var calls = 0
        var time = 1000L
        val store = MemoryUpdateStore()
        val repo = FdroidUpdateRepository({ calls++; listOf(newest) }, store) { time }
        repo.availableUpdate(1)
        time += 60_000
        val update = repo.availableUpdate(1)
        assertEquals(1, calls)
        assertEquals(2028002L, update?.latest?.versionCode)
        assertEquals(newest.apk, update?.latest?.apk)
    }

    @Test
    fun `a skipped build is hidden until a newer one appears, but checkNow offers it`() = runTest {
        var builds = listOf(middle)
        var time = 1000L
        val repo = FdroidUpdateRepository({ builds }, MemoryUpdateStore()) { time }
        repo.skip(middle)
        assertNull(repo.availableUpdate(1))
        assertEquals(2028001L, repo.checkNow(1).getOrThrow()?.latest?.versionCode)
        builds = listOf(newest, middle)
        time += FdroidUpdateRepository.CHECK_INTERVAL_MS
        assertEquals(2028002L, repo.availableUpdate(1)?.latest?.versionCode)
    }

    @Test
    fun `a failed check is reported by checkNow and falls back to what was kept`() = runTest {
        var fail = false
        var time = 1000L
        val repo = FdroidUpdateRepository({ if (fail) throw IOException("down") else listOf(newest) }, MemoryUpdateStore()) { time }
        repo.availableUpdate(1)
        fail = true
        assertTrue(repo.checkNow(1).isFailure)
        time += FdroidUpdateRepository.CHECK_INTERVAL_MS
        assertEquals(2028002L, repo.availableUpdate(1)?.latest?.versionCode)
    }
}

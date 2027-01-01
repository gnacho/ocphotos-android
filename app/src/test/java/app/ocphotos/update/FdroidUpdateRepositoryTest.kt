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

private fun build(code: Long, name: String) = AppRelease(
    version = name,
    url = "https://fdroid.cloudless.club/repo/app.ocphotos.dev_$code.apk",
    apk = ReleaseApk("https://fdroid.cloudless.club/repo/app.ocphotos.dev_$code.apk", 10, "a".repeat(64)),
    versionCode = code,
)

class FdroidUpdateRepositoryTest {

    // Version names that do not sort: only the versionCode says which build is newer.
    private val newest = build(524100, "0.2.27+dev.1.aaaaaaa")
    private val middle = build(524000, "0.2.27+dev.9.bbbbbbb")
    private val oldest = build(523000, "0.2.26+dev.20.ccccccc")

    @Test
    fun `offers the build with the highest versionCode above the installed one`() = runTest {
        val repo = FdroidUpdateRepository({ listOf(middle, newest, oldest) }, MemoryUpdateStore(), 523500) { 1000 }
        val update = repo.availableUpdate("0.2.27+dev.50.zzzzzzz")
        assertEquals(524100L, update?.latest?.versionCode)
        assertEquals(listOf(524100L, 524000L), update?.releases?.map { it.versionCode })
    }

    @Test
    fun `offers nothing when the installed versionCode is the same`() = runTest {
        val repo = FdroidUpdateRepository({ listOf(newest, middle) }, MemoryUpdateStore(), 524100) { 1000 }
        assertNull(repo.availableUpdate("x"))
    }

    @Test
    fun `offers nothing when the installed versionCode is higher`() = runTest {
        val repo = FdroidUpdateRepository({ listOf(newest) }, MemoryUpdateStore(), 600000) { 1000 }
        assertNull(repo.availableUpdate("x"))
        assertNull(repo.checkNow("x").getOrThrow())
    }

    @Test
    fun `asks once a day and answers from what it kept in between`() = runTest {
        var calls = 0
        var time = 1000L
        val store = MemoryUpdateStore()
        val repo = FdroidUpdateRepository({ calls++; listOf(newest) }, store, 1) { time }
        repo.availableUpdate("x")
        time += 60_000
        val update = repo.availableUpdate("x")
        assertEquals(1, calls)
        assertEquals(524100L, update?.latest?.versionCode)
        assertEquals(newest.apk, update?.latest?.apk)
    }

    @Test
    fun `a skipped build is hidden until a newer one appears, but checkNow offers it`() = runTest {
        var builds = listOf(middle)
        var time = 1000L
        val repo = FdroidUpdateRepository({ builds }, MemoryUpdateStore(), 1) { time }
        repo.skip(middle)
        assertNull(repo.availableUpdate("x"))
        assertEquals(524000L, repo.checkNow("x").getOrThrow()?.latest?.versionCode)
        builds = listOf(newest, middle)
        time += FdroidUpdateRepository.CHECK_INTERVAL_MS
        assertEquals(524100L, repo.availableUpdate("x")?.latest?.versionCode)
    }

    @Test
    fun `a failed check is reported by checkNow and falls back to what was kept`() = runTest {
        var fail = false
        var time = 1000L
        val repo = FdroidUpdateRepository({ if (fail) throw IOException("down") else listOf(newest) }, MemoryUpdateStore(), 1) { time }
        repo.availableUpdate("x")
        fail = true
        assertTrue(repo.checkNow("x").isFailure)
        time += FdroidUpdateRepository.CHECK_INTERVAL_MS
        assertEquals(524100L, repo.availableUpdate("x")?.latest?.versionCode)
    }
}

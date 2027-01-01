package app.ocphotos.update

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

private class NamedRepository(private val name: String) : UpdateRepository {
    var skipped: AppRelease? = null
    override suspend fun availableUpdate(installedVersionCode: Long): AppUpdate =
        AppUpdate(AppRelease(name, "u"))
    override suspend fun checkNow(installedVersionCode: Long): Result<AppUpdate?> =
        Result.success(AppUpdate(AppRelease(name, "u")))
    override suspend fun skip(release: AppRelease) {
        skipped = release
    }
}

private class MemoryChannels(var channel: UpdateChannel) : UpdateChannelStore {
    override suspend fun channel(): UpdateChannel = channel
    override suspend fun setChannel(channel: UpdateChannel) {
        this.channel = channel
    }
}

class ChannelUpdateRepositoryTest {

    @Test
    fun `answers from the repository of the chosen channel, read on every call`() = runTest {
        val channels = MemoryChannels(UpdateChannel.STABLE)
        val stable = NamedRepository("stable")
        val dev = NamedRepository("dev")
        val repo = ChannelUpdateRepository(channels, stable, dev)
        assertEquals("stable", repo.availableUpdate(1)?.latest?.version)
        channels.channel = UpdateChannel.DEV
        assertEquals("dev", repo.checkNow(1).getOrNull()?.latest?.version)
        val release = AppRelease("0.2.28-dev.1", "u")
        repo.skip(release)
        assertEquals(release, dev.skipped)
        assertEquals(null, stable.skipped)
    }
}

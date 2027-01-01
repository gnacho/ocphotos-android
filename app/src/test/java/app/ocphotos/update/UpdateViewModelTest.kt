package app.ocphotos.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

private val release = AppRelease(
    version = "v0.2.28",
    url = "https://github.com/gnacho/ocphotos-android/releases/tag/v0.2.28",
    notes = "What changed",
    apk = ReleaseApk(
        "https://github.com/gnacho/ocphotos-android/releases/download/v0.2.28/a.apk",
        1000,
        "a".repeat(64),
    ),
)

private class FakeUpdateRepository(
    var update: AppUpdate? = AppUpdate(release),
    var checkResult: Result<AppUpdate?> = Result.success(AppUpdate(release)),
) : UpdateRepository {
    var skipped: AppRelease? = null
    var checks = 0
    override suspend fun availableUpdate(installedVersionCode: Long): AppUpdate? = update
    override suspend fun checkNow(installedVersionCode: Long): Result<AppUpdate?> {
        checks++
        return checkResult
    }
    override suspend fun skip(release: AppRelease) {
        skipped = release
    }
}

private class FakeInstaller(
    var allowed: Boolean = true,
    var kept: DownloadedUpdate? = null,
    var failDownload: Boolean = false,
) : UpdateInstaller {
    var installed: String? = null
    var settingsOpened = false
    var deleted = false
    var failInstall: Exception? = null
    val failures = MutableSharedFlow<UpdateInstallFailure>(extraBufferCapacity = 8)

    override val installFailures: Flow<UpdateInstallFailure> = failures

    override fun canInstall(): Boolean = allowed
    override fun openInstallSettings() {
        settingsOpened = true
    }

    override fun download(release: AppRelease): Flow<UpdateDownloadProgress> = flow {
        emit(UpdateDownloadProgress.Progress(500, 1000))
        if (failDownload) throw IOException("The APK does not match its checksum")
        kept = DownloadedUpdate(release.version, 1000)
        emit(UpdateDownloadProgress.Done)
    }

    override fun install(version: String) {
        failInstall?.let { throw it }
        installed = version
    }

    override fun downloaded(): DownloadedUpdate? = kept

    override fun deleteDownloaded() {
        kept = null
        deleted = true
    }
}

private class FakeChannelStore(var channel: UpdateChannel = UpdateChannel.STABLE) : UpdateChannelStore {
    override suspend fun channel(): UpdateChannel = channel
    override suspend fun setChannel(channel: UpdateChannel) {
        this.channel = channel
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateViewModelTest {

    private fun viewModel(
        repository: FakeUpdateRepository = FakeUpdateRepository(),
        installer: FakeInstaller = FakeInstaller(),
        installedVersion: String = "0.2.26",
        channels: FakeChannelStore = FakeChannelStore(),
    ) = UpdateViewModel(repository, installer, AppVersion.code(installedVersion)!!, channels)

    @Test
    fun `the check on start announces the release`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val vm = viewModel()
            vm.checkOnStart()
            advanceUntilIdle()
            assertEquals("v0.2.28", vm.state.value.update?.latest?.version)
            assertFalse(vm.state.value.announced)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `being up to date is reported once`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val vm = viewModel(FakeUpdateRepository(update = null, checkResult = Result.success(null)))
            vm.checkNow()
            advanceUntilIdle()
            assertEquals(UpdateMessage.UpToDate, vm.state.value.message)
            assertFalse(vm.state.value.checking)
            vm.messageShown()
            assertNull(vm.state.value.message)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `a refused check reports the limit with its time`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val repository = FakeUpdateRepository(
                checkResult = Result.failure(GitHubRateLimitException(4242)),
            )
            val vm = viewModel(repository)
            vm.checkNow()
            advanceUntilIdle()
            assertEquals(UpdateMessage.RateLimited(4242), vm.state.value.message)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `a check that cannot reach github is reported`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val vm = viewModel(FakeUpdateRepository(checkResult = Result.failure(IOException())))
            vm.checkNow()
            advanceUntilIdle()
            assertEquals(UpdateMessage.CheckFailed, vm.state.value.message)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `a download that finishes leaves the update ready to install`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val installer = FakeInstaller()
            val vm = viewModel(installer = installer)
            vm.checkOnStart()
            advanceUntilIdle()
            vm.download()
            advanceUntilIdle()
            assertEquals("v0.2.28", vm.state.value.ready)
            assertNull(vm.state.value.download)
            vm.install()
            assertEquals("v0.2.28", installer.installed)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `a download that fails is reported and leaves no file`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val installer = FakeInstaller(failDownload = true)
            val vm = viewModel(installer = installer)
            vm.checkOnStart()
            advanceUntilIdle()
            vm.download()
            advanceUntilIdle()
            assertEquals(UpdateMessage.DownloadFailed, vm.state.value.message)
            assertNull(vm.state.value.ready)
            assertTrue(installer.deleted)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `without the install permission the download asks for it first`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val installer = FakeInstaller(allowed = false)
            val vm = viewModel(installer = installer)
            vm.checkOnStart()
            advanceUntilIdle()
            vm.download()
            advanceUntilIdle()
            assertTrue(vm.state.value.needsInstallPermission)
            assertNull(vm.state.value.download)
            vm.openInstallSettings()
            assertTrue(installer.settingsOpened)
            assertFalse(vm.state.value.needsInstallPermission)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `skipping a version forgets the release and its download`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val repository = FakeUpdateRepository()
            val installer = FakeInstaller()
            val vm = viewModel(repository, installer)
            vm.checkOnStart()
            advanceUntilIdle()
            vm.skip()
            advanceUntilIdle()
            assertEquals("v0.2.28", repository.skipped?.version)
            assertNull(vm.state.value.update)
            assertTrue(installer.deleted)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `later hides the announcement and the settings row brings it back`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val vm = viewModel()
            vm.checkOnStart()
            advanceUntilIdle()
            vm.dismissAnnouncement()
            assertTrue(vm.state.value.announced)
            assertEquals("v0.2.28", vm.state.value.update?.latest?.version)
            vm.showAnnouncement()
            assertFalse(vm.state.value.announced)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `an APK downloaded before the app closed is still offered`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val installer = FakeInstaller(kept = DownloadedUpdate("v0.2.28", 1000))
            val vm = viewModel(installer = installer)
            advanceUntilIdle()
            assertEquals("v0.2.28", vm.state.value.ready)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `an APK of a version no longer newer is deleted`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val installer = FakeInstaller(kept = DownloadedUpdate("v0.2.20", 1000))
            val vm = viewModel(installer = installer)
            advanceUntilIdle()
            assertNull(vm.state.value.ready)
            assertTrue(installer.deleted)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `a dev build keeps a downloaded APK with a higher versionCode`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val installer = FakeInstaller(kept = DownloadedUpdate("0.2.28-dev.2", 1000, 2028002))
            val vm = viewModel(installer = installer, installedVersion = "0.2.28-dev.1")
            advanceUntilIdle()
            assertEquals("0.2.28-dev.2", vm.state.value.ready)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `a downloaded APK that is not newer by versionCode is deleted`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            // The dev build of the installed stable release is older than it.
            val installer = FakeInstaller(kept = DownloadedUpdate("0.2.28-dev.5", 1000))
            val vm = viewModel(installer = installer, installedVersion = "0.2.28")
            advanceUntilIdle()
            assertNull(vm.state.value.ready)
            assertTrue(installer.deleted)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `the stored channel is shown`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val vm = viewModel(channels = FakeChannelStore(UpdateChannel.DEV))
            advanceUntilIdle()
            assertEquals(UpdateChannel.DEV, vm.state.value.channel)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `switching the channel stores it, drops the old download and checks at once`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val channels = FakeChannelStore()
            val repository = FakeUpdateRepository()
            val installer = FakeInstaller(kept = DownloadedUpdate("v0.2.28", 1000))
            val vm = viewModel(repository, installer, channels = channels)
            advanceUntilIdle()
            assertEquals("v0.2.28", vm.state.value.ready)
            vm.setChannel(UpdateChannel.DEV)
            advanceUntilIdle()
            assertEquals(UpdateChannel.DEV, channels.channel)
            assertEquals(UpdateChannel.DEV, vm.state.value.channel)
            assertTrue(installer.deleted)
            assertNull(vm.state.value.ready)
            assertEquals(1, repository.checks)
            assertEquals("v0.2.28", vm.state.value.update?.latest?.version)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `choosing the channel already in use does nothing`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val repository = FakeUpdateRepository()
            val vm = viewModel(repository)
            advanceUntilIdle()
            vm.setChannel(UpdateChannel.STABLE)
            advanceUntilIdle()
            assertEquals(0, repository.checks)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private suspend fun kotlinx.coroutines.test.TestScope.readyToInstall(
        installer: FakeInstaller,
    ): UpdateViewModel {
        val vm = viewModel(installer = installer)
        vm.checkOnStart()
        advanceUntilIdle()
        vm.download()
        advanceUntilIdle()
        vm.install()
        advanceUntilIdle()
        return vm
    }

    @Test
    fun `an install the system rejects is shown and install is offered again`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val installer = FakeInstaller()
            val vm = readyToInstall(installer)
            assertTrue(vm.state.value.installing)
            vm.dismissAnnouncement()
            installer.failures.emit(
                UpdateInstallFailure(InstallFailureKind.CONFLICT, "INSTALL_FAILED_UPDATE_INCOMPATIBLE"),
            )
            advanceUntilIdle()
            val state = vm.state.value
            assertEquals(
                UpdateInstallFailure(InstallFailureKind.CONFLICT, "INSTALL_FAILED_UPDATE_INCOMPATIBLE"),
                state.installFailure,
            )
            assertFalse(state.installing)
            assertFalse(state.announced)
            assertEquals("v0.2.28", state.ready)
            // Trying again clears the failure.
            vm.install()
            assertNull(vm.state.value.installFailure)
            assertTrue(vm.state.value.installing)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `a cancelled install is kept neutral and can be retried`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val installer = FakeInstaller()
            val vm = readyToInstall(installer)
            installer.failures.emit(UpdateInstallFailure(InstallFailureKind.ABORTED))
            advanceUntilIdle()
            assertEquals(InstallFailureKind.ABORTED, vm.state.value.installFailure?.kind)
            assertFalse(vm.state.value.installing)
            assertEquals("v0.2.28", vm.state.value.ready)
            assertNull(vm.state.value.message)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `an APK the system finds invalid is dropped so it can be downloaded again`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val installer = FakeInstaller()
            val vm = readyToInstall(installer)
            installer.failures.emit(UpdateInstallFailure(InstallFailureKind.INVALID))
            advanceUntilIdle()
            assertEquals(InstallFailureKind.INVALID, vm.state.value.installFailure?.kind)
            assertNull(vm.state.value.ready)
            assertTrue(installer.deleted)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `an install that cannot start is shown instead of crashing`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val installer = FakeInstaller()
            installer.failInstall = IOException("No space left on device")
            val vm = readyToInstall(installer)
            assertEquals(
                UpdateInstallFailure(InstallFailureKind.OTHER, "No space left on device"),
                vm.state.value.installFailure,
            )
            assertFalse(vm.state.value.installing)
        } finally {
            Dispatchers.resetMain()
        }
    }
}

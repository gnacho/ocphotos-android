package app.ocphotos.ui.settings

import app.ocphotos.backup.MediaFolder
import app.ocphotos.data.remote.dto.PhotoSettingsDto
import app.ocphotos.data.session.Session
import app.ocphotos.data.settings.AppSettings
import app.ocphotos.data.settings.CameraBackupRule
import app.ocphotos.data.settings.CameraBackupRulesJson
import app.ocphotos.data.settings.CameraBackupStatus
import app.ocphotos.data.settings.SettingsStore
import app.ocphotos.data.settings.ThemeMode
import app.ocphotos.testutil.FakeMediaStoreSource
import app.ocphotos.testutil.FakePhotosApi
import app.ocphotos.testutil.FakeSessionStore
import app.ocphotos.testutil.buildRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeSettingsStore : SettingsStore {
    val state = MutableStateFlow(AppSettings())
    override val settings: Flow<AppSettings> = state
    override suspend fun setTheme(mode: ThemeMode) {}
    override suspend fun setSyncInterval(minutes: Int) {}
    override suspend fun setCameraBackupEnabled(enabled: Boolean) {
        state.value = state.value.copy(cameraBackupEnabled = enabled)
    }
    override suspend fun setCameraBackupWifiOnly(wifiOnly: Boolean) {
        state.value = state.value.copy(cameraBackupWifiOnly = wifiOnly)
    }
    override suspend fun setCameraBackupChargingOnly(chargingOnly: Boolean) {
        state.value = state.value.copy(cameraBackupChargingOnly = chargingOnly)
    }
    override suspend fun setCameraBackupIncludeExisting(includeExisting: Boolean) {
        state.value = state.value.copy(cameraBackupIncludeExisting = includeExisting)
    }
    override suspend fun setCameraBackupRules(rules: List<CameraBackupRule>) {
        state.value = state.value.copy(cameraBackupRules = rules)
    }
    override suspend fun setCameraBackupStatus(status: CameraBackupStatus) {
        state.value = state.value.copy(cameraBackupStatus = status)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private fun vm(api: FakePhotosApi) = SettingsViewModel(FakeSettingsStore(), buildRepository(api))

    @Test
    fun `folder rules match the backend`() {
        assertEquals("Fotos", normaliseFolder(" /Fotos/ "))
        assertEquals("/", normaliseFolder(" / "))
        assertEquals("", normaliseFolder("  "))
        assertFalse(invalidRootFormat("Fotos/2026"))
        assertFalse(invalidRootFormat("/"))
        assertTrue(invalidRootFormat("Fotos/../etc"))
        assertTrue(invalidRootFormat("a//b"))
        assertTrue(invalidIgnoredFormat("/"))
        assertTrue(invalidIgnoredFormat(""))
        assertTrue(underAnyRoot("Fotos/Tapiz", listOf("Fotos")))
        assertFalse(underAnyRoot("Fotos", listOf("Fotos")))
        assertFalse(underAnyRoot("Fotos2/Tapiz", listOf("Fotos")))
        assertTrue(underAnyRoot("Camera/Sub", listOf("/")))
    }

    @Test
    fun `reloads the folders when a session appears instead of failing while signed out`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi().apply {
            photoSettingsResult = PhotoSettingsDto(
                scanRoots = listOf("Fotos"),
                effectiveScanRoots = listOf("Fotos"),
                defaultScanRoot = "Fotos",
            )
        }
        val store = FakeSessionStore()
        val repo = buildRepository(api, sessionStore = store)
        repo.bind(null) // signed out: no API client yet
        val vm = SettingsViewModel(FakeSettingsStore(), repo)
        advanceUntilIdle()

        // Creating the ViewModel before the session is bound is not an error.
        assertFalse(vm.folders.value.loading)
        assertNull(vm.folders.value.loadError)

        val session = Session("https://test.example.com", "nacho", "token")
        repo.bind(session)
        store.save(session)
        advanceUntilIdle()

        assertEquals(listOf("Fotos"), vm.folders.value.roots)
        assertNull(vm.folders.value.loadError)
        Dispatchers.resetMain()
    }

    @Test
    fun `loads the saved folders and edits them`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi().apply {
            photoSettingsResult = PhotoSettingsDto(
                scanRoots = listOf("Fotos"),
                ignoredFolders = listOf("Fotos/Tapiz"),
                defaultScanRoot = "Fotos",
                effectiveScanRoots = listOf("Fotos"),
            )
        }
        val vm = vm(api)
        advanceUntilIdle()

        val loaded = vm.folders.value
        assertFalse(loaded.loading)
        assertEquals(listOf("Fotos"), loaded.roots)
        assertEquals(listOf("Fotos/Tapiz"), loaded.ignored)
        assertFalse(loaded.changed)
        assertTrue(loaded.hasOwnSettings)

        vm.addRoot("Familia")
        vm.addRoot("Familia")
        vm.removeRoot("Fotos")
        assertEquals(listOf("Familia"), vm.folders.value.roots)
        assertTrue(vm.folders.value.changed)
        Dispatchers.resetMain()
    }

    @Test
    fun `a folder that climbs out sets the format error and is not added`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi()
        val vm = vm(api)
        advanceUntilIdle()

        vm.addRoot("Fotos/../etc")
        assertEquals(FolderError.FORMAT, vm.folders.value.addError)
        assertTrue(vm.folders.value.roots.isEmpty())

        vm.addRoot("Fotos")
        assertNull(vm.folders.value.addError)
        assertEquals(listOf("Fotos"), vm.folders.value.roots)
        Dispatchers.resetMain()
    }

    @Test
    fun `an ignored folder outside the scanned roots is refused`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi().apply {
            photoSettingsResult = PhotoSettingsDto(
                scanRoots = listOf("Fotos"),
                effectiveScanRoots = listOf("Fotos"),
                defaultScanRoot = "Fotos",
            )
        }
        val vm = vm(api)
        advanceUntilIdle()

        vm.addIgnored("Camera/Tapiz")
        assertEquals(FolderError.OUTSIDE_ROOTS, vm.folders.value.addError)
        assertTrue(vm.folders.value.ignored.isEmpty())

        vm.addIgnored("Fotos/Tapiz")
        assertNull(vm.folders.value.addError)
        assertEquals(listOf("Fotos/Tapiz"), vm.folders.value.ignored)
        Dispatchers.resetMain()
    }

    @Test
    fun `save sends both lists and keeps what the server answered`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi().apply {
            photoSettingsResult = PhotoSettingsDto(
                scanRoots = listOf("Fotos"),
                effectiveScanRoots = listOf("Fotos"),
                defaultScanRoot = "Fotos",
            )
        }
        val vm = vm(api)
        advanceUntilIdle()

        vm.addRoot("Familia")
        vm.addIgnored("Fotos/Tapiz")
        vm.save()
        advanceUntilIdle()

        assertEquals(listOf(listOf("Fotos", "Familia") to listOf("Fotos/Tapiz")), api.savedSettingsCalls)
        val state = vm.folders.value
        assertTrue(state.saved)
        assertFalse(state.changed)
        assertEquals(listOf("Fotos", "Familia"), state.savedRoots)
        assertEquals(listOf("Fotos/Tapiz"), state.savedIgnored)
        Dispatchers.resetMain()
    }

    @Test
    fun `save explains a missing folder and a server that could not check`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi().apply { putSettingsErrorStatus = 400 }
        val vm = vm(api)
        advanceUntilIdle()

        vm.addRoot("NoExiste")
        vm.save()
        advanceUntilIdle()
        assertEquals(FolderError.NOT_FOUND, vm.folders.value.saveError)
        assertFalse(vm.folders.value.saved)

        api.putSettingsErrorStatus = 503
        vm.save()
        advanceUntilIdle()
        assertEquals(FolderError.CHECK_FAILED, vm.folders.value.saveError)
        Dispatchers.resetMain()
    }

    @Test
    fun `save shows updating until the scan finishes and then syncs the mirror`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi().apply {
            photoSettingsResult = PhotoSettingsDto(
                scanRoots = listOf("Fotos"),
                effectiveScanRoots = listOf("Fotos"),
                defaultScanRoot = "Fotos",
                lastScanAt = 100,
            )
            putSettingsResult = PhotoSettingsDto(
                scanRoots = listOf("Fotos"),
                ignoredFolders = listOf("Fotos/Tapiz"),
                effectiveScanRoots = listOf("Fotos"),
                defaultScanRoot = "Fotos",
                lastScanAt = 100,
            )
        }
        val vm = vm(api)
        advanceUntilIdle()

        vm.addIgnored("Fotos/Tapiz")
        vm.save()
        advanceTimeBy(500)
        // Saved, but the scan the save queued has not finished: the indicator is on.
        assertTrue(vm.folders.value.updating)
        assertTrue(vm.folders.value.saved)

        // The scan finishes (lastScanAt moves forward).
        api.settingsQueue.add(
            PhotoSettingsDto(
                scanRoots = listOf("Fotos"),
                ignoredFolders = listOf("Fotos/Tapiz"),
                effectiveScanRoots = listOf("Fotos"),
                defaultScanRoot = "Fotos",
                lastScanAt = 200,
            )
        )
        advanceUntilIdle()

        val state = vm.folders.value
        assertFalse(state.updating)
        assertEquals(200L, state.lastScanAt)
        assertTrue("the local mirror should be synced after the scan", api.assetPages > 0)
        Dispatchers.resetMain()
    }

    @Test
    fun `using the server folder sends empty lists`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi().apply {
            photoSettingsResult = PhotoSettingsDto(
                scanRoots = listOf("Fotos"),
                ignoredFolders = listOf("Fotos/Tapiz"),
                effectiveScanRoots = listOf("Fotos"),
                defaultScanRoot = "Fotos",
            )
        }
        val vm = vm(api)
        advanceUntilIdle()

        vm.useServerDefault()
        advanceUntilIdle()

        assertEquals(listOf(emptyList<String>() to emptyList<String>()), api.savedSettingsCalls)
        assertEquals(listOf("Fotos"), vm.folders.value.effectiveRoots)
        Dispatchers.resetMain()
    }

    @Test
    fun `the picker browses into a folder and back up`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi().apply {
            folderListings[""] = listOf("Fotos", "Familia")
            folderListings["Fotos"] = listOf("Fotos/2024", "Fotos/Tapiz")
        }
        val vm = vm(api)
        advanceUntilIdle()

        vm.openBrowse(forIgnored = true)
        advanceUntilIdle()
        assertEquals(listOf("Fotos", "Familia"), vm.folders.value.browse?.folders)
        assertTrue(vm.folders.value.browse?.forIgnored == true)

        vm.browseInto("Fotos")
        advanceUntilIdle()
        assertEquals("Fotos", vm.folders.value.browse?.path)
        assertEquals(listOf("Fotos/2024", "Fotos/Tapiz"), vm.folders.value.browse?.folders)
        assertTrue(vm.folders.value.browse?.forIgnored == true)

        vm.browseUp()
        advanceUntilIdle()
        assertEquals("", vm.folders.value.browse?.path)
        assertEquals(listOf("", "Fotos", ""), api.browseCalls)

        vm.closeBrowse()
        assertNull(vm.folders.value.browse)
        Dispatchers.resetMain()
    }

    @Test
    fun `camera backup toggles persist through the store`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi()
        val store = FakeSettingsStore()
        val vm = SettingsViewModel(store, buildRepository(api))
        advanceUntilIdle()

        assertFalse(store.state.value.cameraBackupEnabled)

        vm.setCameraBackupEnabled(true)
        vm.setCameraBackupWifiOnly(false)
        vm.setCameraBackupChargingOnly(true)
        vm.setCameraBackupIncludeExisting(true)
        advanceUntilIdle()

        val s = store.state.value
        assertTrue(s.cameraBackupEnabled)
        assertFalse(s.cameraBackupWifiOnly)
        assertTrue(s.cameraBackupChargingOnly)
        assertTrue(s.cameraBackupIncludeExisting)

        vm.setCameraBackupEnabled(false)
        advanceUntilIdle()
        assertFalse(store.state.value.cameraBackupEnabled)
        Dispatchers.resetMain()
    }

    @Test
    fun `backup rules add remove and change through the store`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi()
        val store = FakeSettingsStore()
        val vm = SettingsViewModel(store, buildRepository(api))
        advanceUntilIdle()

        vm.addBackupRule("DCIM/Camera/")
        advanceUntilIdle()
        assertEquals(listOf("DCIM/Camera/"), store.state.value.cameraBackupRules.map { it.sourcePath })
        assertTrue(store.state.value.cameraBackupRules[0].addedAt > 0)

        vm.addBackupRule("Pictures/Screenshots/", "Mi Nube/Fotos Móvil")
        advanceUntilIdle()
        assertEquals(
            listOf("DCIM/Camera/", "Pictures/Screenshots/"),
            store.state.value.cameraBackupRules.map { it.sourcePath },
        )
        assertEquals("Mi Nube/Fotos Móvil", store.state.value.cameraBackupRules[1].destination)

        vm.changeBackupRuleDestination("DCIM/Camera/", "Fotos")
        advanceUntilIdle()
        assertEquals(
            "Fotos",
            store.state.value.cameraBackupRules.first { it.sourcePath == "DCIM/Camera/" }.destination,
        )

        vm.removeBackupRule("Pictures/Screenshots/")
        advanceUntilIdle()
        assertEquals(listOf("DCIM/Camera/"), store.state.value.cameraBackupRules.map { it.sourcePath })
        Dispatchers.resetMain()
    }

    @Test
    fun `adding a duplicate rule is ignored`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi()
        val store = FakeSettingsStore()
        val vm = SettingsViewModel(store, buildRepository(api))
        advanceUntilIdle()

        vm.addBackupRule("DCIM/Camera/")
        vm.addBackupRule("DCIM/Camera")
        advanceUntilIdle()
        assertEquals(1, store.state.value.cameraBackupRules.size)
        Dispatchers.resetMain()
    }

    @Test
    fun `available backup folders are listed through the media store`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val api = FakePhotosApi()
        val store = FakeSettingsStore()
        val media = FakeMediaStoreSource(
            folders = listOf(
                MediaFolder("DCIM/Camera/", "Camera", 12),
                MediaFolder("Pictures/Screenshots/", "Screenshots", 3),
            )
        )
        val vm = SettingsViewModel(store, buildRepository(api), media, dispatcher)
        advanceUntilIdle()

        vm.loadBackupFolders()
        advanceUntilIdle()

        assertEquals(
            listOf("DCIM/Camera/", "Pictures/Screenshots/"),
            vm.backupFolders.value.available.map { it.relativePath },
        )
        assertEquals(listOf(12, 3), vm.backupFolders.value.available.map { it.count })
        Dispatchers.resetMain()
    }

    @Test
    fun `rules JSON round-trips and tolerates bad data`() {
        val rules = listOf(
            CameraBackupRule("DCIM/Camera/", "", 1000),
            CameraBackupRule("Pictures/Screenshots/", "Fotos/Screenshots", 2000),
        )
        assertEquals(rules, CameraBackupRulesJson.decode(CameraBackupRulesJson.encode(rules)))
        assertEquals(emptyList<CameraBackupRule>(), CameraBackupRulesJson.decode(null))
        assertEquals(emptyList<CameraBackupRule>(), CameraBackupRulesJson.decode("not json"))
    }

    @Test
    fun `the backup destination is browsed on the server like the photo folders`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        // Same shape as the live /api/settings and /api/settings/folders answers.
        val api = FakePhotosApi().apply {
            photoSettingsResult = PhotoSettingsDto(
                scanRoots = listOf("Fotos", "Mi Nube/Fotos Móvil"),
                effectiveScanRoots = listOf("Fotos", "Mi Nube/Fotos Móvil"),
                defaultScanRoot = "Fotos",
                ignoredFolders = listOf("Fotos/Capturas de pantalla"),
            )
            folderListings[""] = listOf("Fotos", "Mi Nube", "SubidaInstantánea")
            folderListings["Fotos"] = listOf("Fotos/2024", "Fotos/Capturas de pantalla")
            folderListings["Fotos/2024"] = emptyList()
        }
        val vm = vm(api)
        advanceUntilIdle()

        vm.openBackupDestinationBrowse("DCIM/Camera/", "")
        advanceUntilIdle()
        var browse = vm.folders.value.browse!!
        assertEquals("Fotos", browse.path)
        assertEquals("DCIM/Camera/", browse.backupSource)
        assertEquals(listOf("Fotos/2024", "Fotos/Capturas de pantalla"), browse.folders)
        assertTrue(vm.folders.value.isIndexedBackupDestination(browse.path))

        vm.browseInto("Fotos/2024")
        advanceUntilIdle()
        browse = vm.folders.value.browse!!
        assertEquals("DCIM/Camera/", browse.backupSource)
        assertTrue(vm.folders.value.isIndexedBackupDestination(browse.path))

        vm.browseUp()
        vm.browseUp()
        advanceUntilIdle()
        browse = vm.folders.value.browse!!
        assertEquals("", browse.path)
        assertEquals("DCIM/Camera/", browse.backupSource)
        assertEquals(listOf("Fotos", "Mi Nube", "SubidaInstantánea"), browse.folders)
        assertFalse(vm.folders.value.isIndexedBackupDestination(""))
        assertFalse(vm.folders.value.isIndexedBackupDestination("SubidaInstantánea"))
        assertFalse(vm.folders.value.isIndexedBackupDestination("Fotos/Capturas de pantalla"))
        assertEquals("Fotos/Camera", vm.folders.value.automaticBackupDestination)
        Dispatchers.resetMain()
    }

    @Test
    fun `the destination browser reloads the photo folders when they never loaded`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        // Reproduces the report: Settings opened before the session was bound, so the
        // first load found no client, ended without error and left the roots empty.
        val api = FakePhotosApi().apply {
            photoSettingsResult = PhotoSettingsDto(
                effectiveScanRoots = listOf("Fotos"),
                defaultScanRoot = "Fotos",
            )
            folderListings["Fotos"] = listOf("Fotos/2024")
        }
        val repo = buildRepository(api)
        repo.bind(null)
        val vm = SettingsViewModel(FakeSettingsStore(), repo)
        advanceUntilIdle()
        assertEquals(emptyList<String>(), vm.folders.value.effectiveRoots)
        repo.bind(Session("https://test.example.com", "nacho", "token"))

        vm.openBackupDestinationBrowse("DCIM/Camera/", "")
        advanceUntilIdle()

        assertEquals(listOf("Fotos"), vm.folders.value.effectiveRoots)
        assertEquals("Fotos", vm.folders.value.browse?.path)
        assertEquals(listOf("Fotos/2024"), vm.folders.value.browse?.folders)
        Dispatchers.resetMain()
    }
}

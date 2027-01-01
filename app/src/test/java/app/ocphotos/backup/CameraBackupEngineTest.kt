package app.ocphotos.backup

import app.ocphotos.data.local.UploadEntity
import app.ocphotos.data.remote.dto.PhotoSettingsDto
import app.ocphotos.data.settings.CameraBackupRule
import app.ocphotos.testutil.FakeDavClient
import app.ocphotos.testutil.FakeMediaStoreSource
import app.ocphotos.testutil.FakePhotosApi
import app.ocphotos.testutil.FakeUploadDao
import app.ocphotos.testutil.mediaItem
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraBackupEngineTest {

    private fun api(root: String = "Fotos") = FakePhotosApi().apply {
        photoSettingsResult = PhotoSettingsDto(
            scanRoots = listOf(root),
            effectiveScanRoots = listOf(root),
            defaultScanRoot = root,
        )
    }

    private fun rule(
        sourcePath: String = "DCIM/Camera/",
        destination: String = "",
        addedAt: Long = 0L,
    ) = CameraBackupRule(sourcePath = sourcePath, destination = destination, addedAt = addedAt)

    private fun engine(
        api: FakePhotosApi,
        media: FakeMediaStoreSource,
        uploadDao: FakeUploadDao,
        dav: FakeDavClient,
        onBatchUploaded: suspend () -> Unit = {},
    ) = CameraBackupEngine(media, uploadDao, dav, api, onBatchUploaded)

    @Test
    fun `uploads new items, records them and triggers rescan plus sync`() = runTest {
        val api = api()
        val media = FakeMediaStoreSource(listOf(mediaItem(1), mediaItem(2)))
        val uploadDao = FakeUploadDao()
        val dav = FakeDavClient()
        var synced = 0

        val result = engine(api, media, uploadDao, dav, onBatchUploaded = { synced++ })
            .run(includeExisting = true, enabledAtMillis = 0, rules = listOf(rule()))

        assertEquals(2, result.uploaded)
        assertEquals(0, result.pending)
        assertTrue(result.error == null)
        assertEquals(setOf(1L, 2L), uploadDao.items.keys)
        assertEquals(1, api.rescanCalls)
        assertEquals(1, synced)
        assertEquals(2, dav.putCalls.size)
    }

    @Test
    fun `skips items already uploaded and does not rescan`() = runTest {
        val api = api()
        val media = FakeMediaStoreSource(listOf(mediaItem(1), mediaItem(2)))
        val uploadDao = FakeUploadDao()
        uploadDao.items[1] = UploadEntity(1, 1000, 1000, "Fotos/Camera/IMG_1.jpg")
        uploadDao.items[2] = UploadEntity(2, 1000, 1000, "Fotos/Camera/IMG_2.jpg")
        val dav = FakeDavClient()

        val result = engine(api, media, uploadDao, dav).run(
            includeExisting = true,
            enabledAtMillis = 0,
            rules = listOf(rule()),
        )

        assertEquals(0, result.uploaded)
        assertTrue(dav.putCalls.isEmpty())
        assertEquals(0, api.rescanCalls)
        assertTrue(1L in uploadDao.items)
        assertTrue(2L in uploadDao.items)
    }

    @Test
    fun `rescan is not called when nothing is uploaded`() = runTest {
        val api = api()
        val media = FakeMediaStoreSource(emptyList())
        val uploadDao = FakeUploadDao()
        val dav = FakeDavClient()

        val result = engine(api, media, uploadDao, dav).run(
            includeExisting = true,
            enabledAtMillis = 0,
            rules = listOf(rule()),
        )

        assertEquals(0, result.uploaded)
        assertEquals(0, api.rescanCalls)
        assertTrue(dav.putCalls.isEmpty())
    }

    @Test
    fun `collision renames with a numeric suffix instead of overwriting`() = runTest {
        val api = api()
        val media = FakeMediaStoreSource(listOf(mediaItem(1, displayName = "IMG.jpg")))
        val uploadDao = FakeUploadDao()
        val dav = FakeDavClient().apply {
            existing += "Fotos/Camera/IMG.jpg"
        }

        val result = engine(api, media, uploadDao, dav).run(
            includeExisting = true,
            enabledAtMillis = 0,
            rules = listOf(rule()),
        )

        assertEquals(1, result.uploaded)
        assertEquals("Fotos/Camera/IMG (1).jpg", uploadDao.items[1]?.remotePath)
        assertTrue("Fotos/Camera/IMG (1).jpg" in dav.written)
    }

    @Test
    fun `401 stops the batch and surfaces the error`() = runTest {
        val api = api()
        val media = FakeMediaStoreSource(listOf(mediaItem(1)))
        val uploadDao = FakeUploadDao()
        val dav = FakeDavClient().apply { failWith = DavException(401, "unauthorized") }

        var thrown: Throwable? = null
        try {
            engine(api, media, uploadDao, dav).run(
                includeExisting = true,
                enabledAtMillis = 0,
                rules = listOf(rule()),
            )
        } catch (e: Throwable) {
            thrown = e
        }

        assertTrue(thrown is DavException && thrown.code == 401)
        assertEquals(0, api.rescanCalls)
        assertTrue(uploadDao.items.isEmpty())
    }

    @Test
    fun `only items added after enabling are uploaded`() = runTest {
        val api = api()
        val media = FakeMediaStoreSource(
            listOf(
                mediaItem(1, dateAdded = 100),
                mediaItem(2, dateAdded = 300),
            )
        )
        val uploadDao = FakeUploadDao()
        val dav = FakeDavClient()

        // enabledAtMillis 200_000 -> minDateAdded 200 seconds.
        val result = engine(api, media, uploadDao, dav).run(
            includeExisting = false,
            enabledAtMillis = 200_000,
            rules = listOf(rule()),
        )

        assertEquals(1, result.uploaded)
        assertTrue(2L in uploadDao.items)
        assertTrue(1L !in uploadDao.items)
    }

    @Test
    fun `include existing uploads everything regardless of date`() = runTest {
        val api = api()
        val media = FakeMediaStoreSource(listOf(mediaItem(1, dateAdded = 100)))
        val uploadDao = FakeUploadDao()
        val dav = FakeDavClient()

        val result = engine(api, media, uploadDao, dav).run(
            includeExisting = true,
            enabledAtMillis = 200_000,
            rules = listOf(rule()),
        )

        assertEquals(1, result.uploaded)
        assertTrue(1L in uploadDao.items)
    }

    @Test
    fun `a newly added rule only uploads items added after it`() = runTest {
        val api = api()
        // WhatsApp was added as a rule later (addedAt 200_000 ms = 200 s): its older
        // items are not uploaded unless "include existing" is on.
        val media = FakeMediaStoreSource(
            listOf(
                mediaItem(1, dateAdded = 100, relativePath = "Android/media/com.whatsapp/WhatsApp Images/"),
                mediaItem(2, dateAdded = 300, relativePath = "Android/media/com.whatsapp/WhatsApp Images/"),
            )
        )
        val uploadDao = FakeUploadDao()
        val dav = FakeDavClient()

        val result = engine(api, media, uploadDao, dav).run(
            includeExisting = false,
            enabledAtMillis = 0,
            rules = listOf(rule(sourcePath = "Android/media/com.whatsapp/WhatsApp Images/", addedAt = 200_000)),
        )

        assertEquals(1, result.uploaded)
        assertTrue(2L in uploadDao.items)
        assertTrue(1L !in uploadDao.items)
    }

    @Test
    fun `a rule still honours the last enable even when added earlier`() = runTest {
        val api = api()
        // The rule existed before the last enable (enabledAt 200_000 ms): re-enabling
        // resets the window, so old items are skipped like the single-folder behaviour.
        val media = FakeMediaStoreSource(
            listOf(
                mediaItem(1, dateAdded = 100),
                mediaItem(2, dateAdded = 300),
            )
        )
        val uploadDao = FakeUploadDao()
        val dav = FakeDavClient()

        val result = engine(api, media, uploadDao, dav).run(
            includeExisting = false,
            enabledAtMillis = 200_000,
            rules = listOf(rule(addedAt = 100_000)),
        )

        assertEquals(1, result.uploaded)
        assertTrue(2L in uploadDao.items)
        assertTrue(1L !in uploadDao.items)
    }

    @Test
    fun `only items in matching folders are uploaded`() = runTest {
        val api = api()
        val media = FakeMediaStoreSource(
            listOf(
                mediaItem(1, relativePath = "DCIM/Camera/"),
                mediaItem(2, relativePath = "DCIM/Camera/"),
                mediaItem(3, relativePath = "Pictures/Screenshots/"),
            )
        )
        val uploadDao = FakeUploadDao()
        val dav = FakeDavClient()

        val result = engine(api, media, uploadDao, dav).run(
            includeExisting = true,
            enabledAtMillis = 0,
            rules = listOf(rule()), // only DCIM/Camera/
        )

        assertEquals(2, result.uploaded)
        assertTrue(1L in uploadDao.items)
        assertTrue(2L in uploadDao.items)
        assertTrue(3L !in uploadDao.items)
    }

    @Test
    fun `subfolders are not matched by a parent rule`() = runTest {
        val api = api()
        val media = FakeMediaStoreSource(
            listOf(
                mediaItem(1, relativePath = "DCIM/Camera/"),
                mediaItem(2, relativePath = "DCIM/Camera/Raw/"),
            )
        )
        val uploadDao = FakeUploadDao()
        val dav = FakeDavClient()

        val result = engine(api, media, uploadDao, dav).run(
            includeExisting = true,
            enabledAtMillis = 0,
            rules = listOf(rule()), // DCIM/Camera/ only
        )

        assertEquals(1, result.uploaded)
        assertTrue(1L in uploadDao.items)
        assertTrue(2L !in uploadDao.items)
    }

    @Test
    fun `a chosen destination folder is used for the upload`() = runTest {
        val api = FakePhotosApi().apply {
            photoSettingsResult = PhotoSettingsDto(
                scanRoots = listOf("Fotos", "Mi Nube/Fotos Móvil"),
                effectiveScanRoots = listOf("Fotos", "Mi Nube/Fotos Móvil"),
                defaultScanRoot = "Fotos",
            )
        }
        val media = FakeMediaStoreSource(listOf(mediaItem(1, displayName = "IMG.jpg")))
        val uploadDao = FakeUploadDao()
        val dav = FakeDavClient()

        engine(api, media, uploadDao, dav).run(
            includeExisting = true,
            enabledAtMillis = 0,
            rules = listOf(rule(destination = "Mi Nube/Fotos Móvil")),
        )

        assertEquals("Mi Nube/Fotos Móvil/IMG.jpg", uploadDao.items[1]?.remotePath)
        assertEquals(listOf("Mi Nube/Fotos Móvil"), dav.mkdirCalls)
    }

    @Test
    fun `creates each directory only once per batch`() = runTest {
        val api = api()
        val media = FakeMediaStoreSource(
            listOf(
                mediaItem(1, displayName = "A.jpg"),
                mediaItem(2, displayName = "B.jpg"),
            )
        )
        val uploadDao = FakeUploadDao()
        val dav = FakeDavClient()

        engine(api, media, uploadDao, dav).run(
            includeExisting = true,
            enabledAtMillis = 0,
            rules = listOf(rule()),
        )

        assertEquals(listOf("Fotos/Camera"), dav.mkdirCalls)
        assertEquals(2, dav.putCalls.size)
    }
}

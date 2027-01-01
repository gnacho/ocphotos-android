package app.ocphotos.data.download

import android.provider.MediaStore
import org.junit.Assert.assertEquals
import org.junit.Test

// #95: downloads go to Pictures/ocphotos through MediaStore.
class MediaStoreSaverTest {

    @Test
    fun `mime type follows the extension whatever its case`() {
        assertEquals("image/jpeg", mimeTypeFor("IMG_1.JPG"))
        assertEquals("image/heic", mimeTypeFor("IMG_2.heic"))
        assertEquals("image/png", mimeTypeFor("shot.png"))
        assertEquals("video/quicktime", mimeTypeFor("clip.MOV"))
        assertEquals("video/mp4", mimeTypeFor("clip.mp4"))
        assertEquals("image/jpeg", mimeTypeFor("no-extension"))
        assertEquals("image/jpeg", mimeTypeFor("odd.xyz"))
    }

    @Test
    fun `an image is inserted pending into Pictures ocphotos under its own name`() {
        val entry = mediaStoreEntryFor("IMG_1.heic", "image")
        assertEquals(MediaKind.IMAGE, entry.kind)
        assertEquals(
            mapOf(
                MediaStore.MediaColumns.DISPLAY_NAME to "IMG_1.heic",
                MediaStore.MediaColumns.MIME_TYPE to "image/heic",
                MediaStore.MediaColumns.RELATIVE_PATH to "Pictures/ocphotos",
                MediaStore.MediaColumns.IS_PENDING to 1,
            ),
            entry.columns(),
        )
    }

    @Test
    fun `a video goes to the video collection even without a video extension`() {
        assertEquals(MediaKind.VIDEO, mediaStoreEntryFor("clip.mov", null).kind)
        val odd = mediaStoreEntryFor("clip.bin", "video")
        assertEquals(MediaKind.VIDEO, odd.kind)
        assertEquals("video/mp4", odd.mimeType)
    }

    @Test
    fun `a path in the name keeps only the file name`() {
        assertEquals("a.jpg", mediaStoreEntryFor("2026/holidays/a.jpg").displayName)
        assertEquals("photo.jpg", mediaStoreEntryFor("dir/").displayName)
    }
}

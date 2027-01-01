package app.ocphotos.backup

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class CameraBackupPathsTest {

    // 2024-03-05 10:20:30 UTC, in millis.
    private fun millis(year: Int, month: Int, day: Int): Long {
        val cal = Calendar.getInstance().apply {
            timeZone = TimeZone.getTimeZone("UTC")
            clear()
            set(year, month - 1, day, 0, 0, 0)
        }
        return cal.timeInMillis
    }

    @Test
    fun `remote path is root plus Camera plus year and zero-padded month`() {
        val path = CameraBackupPaths.remotePath(
            root = "Fotos",
            epochMillis = millis(2024, 3, 5),
            displayName = "IMG_001.jpg",
        )
        assertEquals("Fotos/Camera/2024/03/IMG_001.jpg", path)
    }

    @Test
    fun `whole-space roots drop the root prefix`() {
        assertEquals(
            "Camera/2024/03/IMG_001.jpg",
            CameraBackupPaths.remotePath("", millis(2024, 3, 5), "IMG_001.jpg"),
        )
        assertEquals(
            "Camera/2024/03/IMG_001.jpg",
            CameraBackupPaths.remotePath("/", millis(2024, 3, 5), "IMG_001.jpg"),
        )
    }

    @Test
    fun `a nested root keeps its folders`() {
        val path = CameraBackupPaths.remotePath(
            root = "Familia/2024",
            epochMillis = millis(2024, 3, 5),
            displayName = "IMG_001.jpg",
        )
        assertEquals("Familia/2024/Camera/2024/03/IMG_001.jpg", path)
    }

    @Test
    fun `collision suffix goes before the extension`() {
        assertEquals("IMG_001.jpg", CameraBackupPaths.collisionName("IMG_001.jpg", 0))
        assertEquals("IMG_001 (1).jpg", CameraBackupPaths.collisionName("IMG_001.jpg", 1))
        assertEquals("IMG_001 (12).jpg", CameraBackupPaths.collisionName("IMG_001.jpg", 12))
    }

    @Test
    fun `collision suffix on a name without extension`() {
        assertEquals("raw (1)", CameraBackupPaths.collisionName("raw", 1))
    }

    @Test
    fun `path separators in the display name are neutralised`() {
        val path = CameraBackupPaths.remotePath("Fotos", millis(2024, 3, 5), "../evil.jpg")
        assertEquals("Fotos/Camera/2024/03/.._evil.jpg", path)
    }
}

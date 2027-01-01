package app.ocphotos.backup

import org.junit.Assert.assertEquals
import org.junit.Test

class CameraBackupPathsTest {

    @Test
    fun `remote path is flat destination plus name`() {
        assertEquals(
            "Fotos/Camera/IMG_001.jpg",
            CameraBackupPaths.remotePath("Fotos/Camera", "IMG_001.jpg"),
        )
        assertEquals("IMG_001.jpg", CameraBackupPaths.remotePath("", "IMG_001.jpg"))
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
        val path = CameraBackupPaths.remotePath("Fotos/Camera", "../evil.jpg")
        assertEquals("Fotos/Camera/.._evil.jpg", path)
    }

    @Test
    fun `source paths normalise to a trailing slash`() {
        assertEquals("DCIM/Camera/", CameraBackupPaths.normaliseSource("DCIM/Camera"))
        assertEquals("DCIM/Camera/", CameraBackupPaths.normaliseSource("DCIM/Camera/"))
        assertEquals("DCIM/Camera/", CameraBackupPaths.normaliseSource("/DCIM/Camera/"))
        assertEquals("", CameraBackupPaths.normaliseSource(""))
        assertEquals("", CameraBackupPaths.normaliseSource("/"))
    }

    @Test
    fun `default destination is Camera under the first root`() {
        assertEquals("Fotos/Camera", CameraBackupPaths.destinationFolder(listOf("Fotos"), ""))
        assertEquals(
            "Fotos/Camera",
            CameraBackupPaths.destinationFolder(listOf("Fotos", "Mi Nube/Fotos Móvil"), ""),
        )
    }

    @Test
    fun `a nested first root keeps its folders in the default`() {
        assertEquals(
            "Familia/2024/Camera",
            CameraBackupPaths.destinationFolder(listOf("Familia/2024"), ""),
        )
    }

    @Test
    fun `whole-space roots default to Camera at the space root`() {
        assertEquals("Camera", CameraBackupPaths.destinationFolder(listOf(""), ""))
        assertEquals("Camera", CameraBackupPaths.destinationFolder(listOf("/"), ""))
    }

    @Test
    fun `a chosen candidate is used as the destination`() {
        assertEquals(
            "Mi Nube/Fotos Móvil",
            CameraBackupPaths.destinationFolder(
                listOf("Fotos", "Mi Nube/Fotos Móvil"),
                "Mi Nube/Fotos Móvil",
            ),
        )
    }

    @Test
    fun `a chosen subfolder of a root is used as the destination`() {
        assertEquals(
            "Fotos/2024",
            CameraBackupPaths.destinationFolder(listOf("Fotos"), "Fotos/2024"),
        )
    }

    @Test
    fun `a stale choice outside the roots falls back to the default`() {
        assertEquals(
            "Fotos/Camera",
            CameraBackupPaths.destinationFolder(listOf("Fotos"), "Vieja"),
        )
    }

    @Test
    fun `a choice with dot segments falls back to the default`() {
        assertEquals("Fotos/Camera", CameraBackupPaths.destinationFolder(listOf("Fotos"), "Fotos/../Privado"))
        assertEquals("Fotos/Camera", CameraBackupPaths.destinationFolder(listOf("Fotos"), "Fotos/./x"))
        assertEquals("Camera", CameraBackupPaths.destinationFolder(listOf("/"), "../fuera"))
    }

    @Test
    fun `choosing the whole space resolves to the space root`() {
        assertEquals("", CameraBackupPaths.destinationFolder(listOf("/"), "/"))
        assertEquals("IMG_001.jpg", CameraBackupPaths.remotePath("", "IMG_001.jpg"))
    }

    @Test
    fun `candidates put the default first then every root deduplicated`() {
        assertEquals(
            listOf("Fotos/Camera", "Fotos", "Mi Nube/Fotos Móvil"),
            CameraBackupPaths.candidates(listOf("Fotos", "Mi Nube/Fotos Móvil")),
        )
        assertEquals(listOf("Camera", "/"), CameraBackupPaths.candidates(listOf("/")))
        assertEquals(listOf("Camera", "/"), CameraBackupPaths.candidates(listOf("")))
    }

    @Test
    fun `candidates deduplicate a root equal to the default`() {
        assertEquals(
            listOf("Fotos/Camera", "Fotos"),
            CameraBackupPaths.candidates(listOf("Fotos", "Fotos/Camera")),
        )
    }
}

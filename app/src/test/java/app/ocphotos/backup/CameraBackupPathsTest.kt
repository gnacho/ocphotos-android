package app.ocphotos.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun `a chosen folder outside the roots is kept`() {
        assertEquals("Vieja", CameraBackupPaths.destinationFolder(listOf("Fotos"), "Vieja"))
        assertEquals(
            "SubidaInstantánea/Móvil",
            CameraBackupPaths.destinationFolder(listOf("Fotos"), "/SubidaInstantánea/Móvil/"),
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
    fun `only folders inside a root and not ignored are indexed`() {
        val roots = listOf("Fotos", "Mi Nube/Fotos Móvil")
        val ignored = listOf("Fotos/Capturas de pantalla")
        fun indexed(folder: String) = CameraBackupPaths.isIndexed(roots, ignored, folder)
        assertTrue(indexed("Fotos"))
        assertTrue(indexed("Fotos/2024/Viaje"))
        assertTrue(indexed("/Mi Nube/Fotos Móvil/Cámara/"))
        assertFalse(indexed(""))
        assertFalse(indexed("Mi Nube"))
        assertFalse(indexed("FotosViejas"))
        assertFalse(indexed("Fotos/Capturas de pantalla"))
        assertFalse(indexed("Fotos/Capturas de pantalla/2024"))
        assertTrue(CameraBackupPaths.isIndexed(listOf("/"), emptyList(), ""))
        assertTrue(CameraBackupPaths.isIndexed(listOf(""), emptyList(), "Zbox"))
        assertFalse(CameraBackupPaths.isIndexed(emptyList(), emptyList(), "Fotos"))
    }

    @Test
    fun `a new folder name is appended to the browsed folder`() {
        assertEquals("Fotos/Móvil", CameraBackupPaths.childFolder("Fotos", " Móvil "))
        assertEquals("Móvil", CameraBackupPaths.childFolder("", "Móvil"))
        assertEquals(null, CameraBackupPaths.childFolder("Fotos", ""))
        assertEquals(null, CameraBackupPaths.childFolder("Fotos", "a/b"))
        assertEquals(null, CameraBackupPaths.childFolder("Fotos", "a\\b"))
        assertEquals(null, CameraBackupPaths.childFolder("Fotos", ".."))
        assertEquals(null, CameraBackupPaths.childFolder("Fotos", "."))
    }

    @Test
    fun `the destination browser starts at the root holding the current destination`() {
        val roots = listOf("Fotos", "Mi Nube/Fotos Móvil")
        assertEquals("Fotos", CameraBackupPaths.browseStart(roots, ""))
        assertEquals("Mi Nube/Fotos Móvil", CameraBackupPaths.browseStart(roots, "Mi Nube/Fotos Móvil/Cámara"))
        assertEquals("Fotos", CameraBackupPaths.browseStart(roots, "Zbox"))
        assertEquals("", CameraBackupPaths.browseStart(listOf("/"), "Camera"))
        assertEquals("", CameraBackupPaths.browseStart(emptyList(), ""))
    }

    @Test
    fun phoneFolderLabel_namesTheStorageRoot() {
        assertEquals("Internal storage", CameraBackupPaths.phoneFolderLabel("/", "", "Internal storage"))
        assertEquals("Internal storage", CameraBackupPaths.phoneFolderLabel("", null, "Internal storage"))
        // MediaStore may name the root bucket after the volume ("0"); the root label wins.
        assertEquals("Internal storage", CameraBackupPaths.phoneFolderLabel("/", "0", "Internal storage"))
    }

    @Test
    fun phoneFolderLabel_prefersTheBucketNameThenThePath() {
        assertEquals("Camera", CameraBackupPaths.phoneFolderLabel("DCIM/Camera/", "Camera", "root"))
        assertEquals("Screenshots", CameraBackupPaths.phoneFolderLabel("Pictures/Screenshots/", " ", "root"))
        assertEquals("Screenshots", CameraBackupPaths.phoneFolderLabel("Pictures/Screenshots/", null, "root"))
    }
}

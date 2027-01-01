package app.ocphotos.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OkHttpDavClientTest {

    @Test
    fun `personal drive id is read from the Graph answer`() {
        val body = """
            {"value":[
              {"driveType":"project","id":"p1"},
              {"driveType":"personal","id":"a1b2${'$'}c3d4","name":"Nacho"}
            ]}
        """.trimIndent()
        assertEquals("a1b2\$c3d4", OkHttpDavClient.personalDriveId(body))
    }

    @Test
    fun `no personal drive gives null`() {
        assertNull(OkHttpDavClient.personalDriveId("""{"value":[{"driveType":"project","id":"p1"}]}"""))
        assertNull(OkHttpDavClient.personalDriveId("""{"value":[]}"""))
        assertNull(OkHttpDavClient.personalDriveId("not json"))
        assertNull(OkHttpDavClient.personalDriveId("""{"value":[{"driveType":"personal","id":""}]}"""))
    }

    @Test
    fun `spaces base url keeps the drive id as one segment`() {
        assertEquals(
            "https://hub.example.org/dav/spaces/a1b2\$c3d4/",
            OkHttpDavClient.spacesBaseUrl("https://hub.example.org/", "a1b2\$c3d4"),
        )
    }

    @Test
    fun `drives url filters the personal drive`() {
        val url = OkHttpDavClient.drivesUrl("https://hub.example.org")
        assertEquals("/graph/v1.0/me/drives", url.encodedPath)
        assertEquals("driveType eq 'personal'", url.queryParameter("\$filter"))
    }
}

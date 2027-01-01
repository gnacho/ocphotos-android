package app.ocphotos.ui.login

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerUrlTest {

    @Test
    fun `keeps a full https url`() {
        assertEquals("https://drive.example.com", normalizeServerUrl("https://drive.example.com"))
    }

    @Test
    fun `keeps an explicit http scheme`() {
        assertEquals("http://10.0.2.2:8098", normalizeServerUrl("http://10.0.2.2:8098"))
    }

    @Test
    fun `adds https when no scheme is given`() {
        assertEquals("https://10.0.2.2:8098", normalizeServerUrl("10.0.2.2:8098"))
        assertEquals("https://drive.example.com", normalizeServerUrl("drive.example.com"))
    }

    @Test
    fun `trims spaces and trailing slashes`() {
        assertEquals("https://drive.example.com", normalizeServerUrl("  https://drive.example.com/  "))
        assertEquals("https://drive.example.com/cloud", normalizeServerUrl("drive.example.com/cloud//"))
    }

    @Test
    fun `rejects values that are not an http url`() {
        assertNull(normalizeServerUrl(""))
        assertNull(normalizeServerUrl("   "))
        assertNull(normalizeServerUrl("https://"))
        assertNull(normalizeServerUrl("ftp://drive.example.com"))
        assertNull(normalizeServerUrl("drive example.com"))
    }
}

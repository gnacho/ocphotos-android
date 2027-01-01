package app.ocphotos.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionTest {

    @Test
    fun `a tag with or without v parses the same`() {
        assertTrue(AppVersion.parse("v0.2.26") == AppVersion.parse("0.2.26"))
    }

    @Test
    fun `missing parts count as zero`() {
        assertTrue(AppVersion.parse("1.0") == AppVersion.parse("1.0.0"))
    }

    @Test
    fun `text that is not a version does not parse`() {
        assertNull(AppVersion.parse("nightly"))
        assertNull(AppVersion.parse(""))
        assertNull(AppVersion.parse("0.2.26.1.4"))
    }

    @Test
    fun `a newer release is an update`() {
        assertTrue(AppVersion.isUpdate("v0.2.28", c("0.2.26")))
        assertTrue(AppVersion.isUpdate("v0.3.0", c("0.2.26")))
        assertTrue(AppVersion.isUpdate("v1.0.0", c("0.9.9")))
    }

    @Test
    fun `the same or an older release is not an update`() {
        assertFalse(AppVersion.isUpdate("v0.2.26", c("0.2.26")))
        assertFalse(AppVersion.isUpdate("v0.2.25", c("0.2.26")))
    }

    @Test
    fun `a pre-release is never an update`() {
        assertFalse(AppVersion.isUpdate("v0.3.0-beta1", c("0.2.26")))
    }

    @Test
    fun `build metadata does not make a release newer`() {
        assertFalse(AppVersion.isUpdate("0.2.26+build.5", c("0.2.26")))
        assertTrue(AppVersion.isUpdate("0.2.27+build.5", c("0.2.26")))
    }

    @Test
    fun `a dev build is never a stable update`() {
        assertFalse(AppVersion.isUpdate("v0.2.28-dev.3", c("0.2.27")))
    }

    @Test
    fun `the stable release of a version replaces its dev builds`() {
        assertTrue(AppVersion.isUpdate("v0.2.28", c("0.2.28-dev.998")))
        assertFalse(AppVersion.isUpdate("v0.2.28", c("0.2.29-dev.1")))
    }

    @Test
    fun `the versionCode follows the formula`() {
        assertEquals(2028999L, AppVersion.code("0.2.28"))
        assertEquals(2028999L, AppVersion.code("v0.2.28"))
        assertEquals(2028003L, AppVersion.code("0.2.28-dev.3"))
        assertEquals(2027999L, AppVersion.code("0.2.27+dev.18.693cf30"))
        assertEquals(1_000_000_999L, AppVersion.code("10.0.0"))
        assertEquals(1_001L, AppVersion.code("0.0.1-dev.1"))
        assertEquals(((1L * 100 + 99) * 1000 + 999) * 1000 + 998, AppVersion.code("1.99.999-dev.998"))
    }

    @Test
    fun `dev builds sort below the stable release of their version and above the previous one`() {
        val order = listOf("0.2.27", "0.2.28-dev.1", "0.2.28-dev.2", "0.2.28-dev.998", "0.2.28", "0.2.29-dev.1", "0.3.0-dev.1", "0.3.0")
            .map { AppVersion.code(it)!! }
        assertEquals(order.sorted(), order)
        assertEquals(order.size, order.toSet().size)
    }

    @Test
    fun `names out of range or not of the form have no versionCode`() {
        assertNull(AppVersion.code("0.100.0"))
        assertNull(AppVersion.code("0.2.1000"))
        assertNull(AppVersion.code("0.2.28-dev.0"))
        assertNull(AppVersion.code("0.2.28-dev.999"))
        assertNull(AppVersion.code("0.2.28-beta"))
        assertNull(AppVersion.code("0.2"))
        assertNull(AppVersion.code("debug"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `the formula refuses a build number out of range`() {
        AppVersion.code(0, 2, 28, 1000)
    }

    @Test
    fun `dev builds are named after the next patch release`() {
        assertEquals("0.2.28", AppVersion.next("0.2.27"))
        assertEquals("1.0.1", AppVersion.next("1.0.0"))
        assertNull(AppVersion.next("0.2.27-dev.1"))
    }

    @Test
    fun `the installed 0_2_27 with versionCode 25 is offered every new release`() {
        // 0.2.27 predates the formula; its versionCode 25 is below any computed one.
        assertTrue(AppVersion.isUpdate("v0.2.28", 25))
    }
}

private fun c(name: String): Long = AppVersion.code(name)!!

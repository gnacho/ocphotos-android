package app.ocphotos.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

private const val REPO = "https://fdroid.cloudless.club/repo"

private val index = """
{
  "repo": {"address": "$REPO"},
  "packages": {
    "app.ocphotos": {
      "versions": {
        "${"c".repeat(64)}": {
          "added": 1,
          "file": {"name": "/app.ocphotos_25.apk", "sha256": "${"c".repeat(64)}", "size": 30},
          "manifest": {"versionCode": 25, "versionName": "0.2.27"}
        }
      }
    },
    "app.ocphotos.dev": {
      "metadata": {"name": {"en-US": "ocphotos dev"}},
      "versions": {
        "${"a".repeat(64)}": {
          "added": 1798000000000,
          "file": {"name": "/app.ocphotos.dev_524000.apk", "sha256": "${"a".repeat(64)}", "size": 100},
          "manifest": {"versionCode": 524000, "versionName": "0.2.27+dev.3.abc1234"}
        },
        "${"b".repeat(64)}": {
          "added": 1798100000000,
          "file": {"name": "/app.ocphotos.dev_524100.apk", "sha256": "${"b".repeat(64)}", "size": 200},
          "manifest": {"versionCode": 524100, "versionName": "0.2.27+dev.5.def5678"},
          "whatsNew": {"es-ES": "Cambios", "en-US": "- Dev channel"}
        },
        "${"d".repeat(64)}": {
          "added": 1797900000000,
          "file": {"name": "/app.ocphotos.dev_523000.apk", "sha256": "${"d".repeat(64)}", "size": 50},
          "manifest": {"versionCode": 523000, "versionName": "0.2.26+dev.9.0123456"}
        }
      }
    }
  }
}
"""

class FdroidIndexTest {

    @Test
    fun `reads only the builds of the package, highest versionCode first`() {
        val builds = FdroidIndex.parse(index, REPO, "app.ocphotos.dev")
        assertEquals(listOf(524100L, 524000L, 523000L), builds.map { it.versionCode })
        assertEquals("0.2.27+dev.5.def5678", builds.first().version)
    }

    @Test
    fun `builds the APK URL from the repository and the file name`() {
        val build = FdroidIndex.parse(index, REPO, "app.ocphotos.dev").first()
        assertEquals("$REPO/app.ocphotos.dev_524100.apk", build.apk?.url)
        assertEquals("b".repeat(64), build.apk?.sha256)
        assertEquals(200L, build.apk?.size)
        assertEquals(1798100000000L, build.publishedAt)
    }

    @Test
    fun `uses the English notes, or the build name when there are none`() {
        val builds = FdroidIndex.parse(index, REPO, "app.ocphotos.dev")
        assertEquals("- Dev channel", builds[0].notes)
        assertEquals("Build 0.2.27+dev.3.abc1234", builds[1].notes)
    }

    @Test
    fun `a package that is not in the index has no builds`() {
        assertTrue(FdroidIndex.parse(index, REPO, "app.other").isEmpty())
    }

    @Test
    fun `leaves out a build without a checksum`() {
        val body = """{"packages": {"p": {"versions": {"x": {
            "file": {"name": "/p_1.apk", "size": 1},
            "manifest": {"versionCode": 1, "versionName": "1"}}}}}}"""
        assertTrue(FdroidIndex.parse(body, REPO, "p").isEmpty())
    }

    @Test(expected = IOException::class)
    fun `an answer that is not an index is a failure`() {
        FdroidIndex.parse("<html>", REPO, "app.ocphotos.dev")
    }
}

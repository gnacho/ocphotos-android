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
    "app.other": {
      "versions": {
        "${"e".repeat(64)}": {
          "file": {"name": "/app.other_9999999.apk", "sha256": "${"e".repeat(64)}", "size": 30},
          "manifest": {"versionCode": 9999999, "versionName": "9.9.9"}
        }
      }
    },
    "app.ocphotos": {
      "metadata": {"name": {"en-US": "ocphotos"}},
      "versions": {
        "${"a".repeat(64)}": {
          "added": 1798000000000,
          "file": {"name": "/app.ocphotos_2028001.apk", "sha256": "${"a".repeat(64)}", "size": 100},
          "manifest": {"versionCode": 2028001, "versionName": "0.2.28-dev.1"},
          "releaseChannels": ["Beta"]
        },
        "${"b".repeat(64)}": {
          "added": 1798100000000,
          "file": {"name": "/app.ocphotos_2028002.apk", "sha256": "${"b".repeat(64)}", "size": 200},
          "manifest": {"versionCode": 2028002, "versionName": "0.2.28-dev.2"},
          "releaseChannels": ["Beta"],
          "whatsNew": {"es-ES": "Cambios", "en-US": "- Dev channel"}
        },
        "${"d".repeat(64)}": {
          "added": 1797900000000,
          "file": {"name": "/app.ocphotos_2027999.apk", "sha256": "${"d".repeat(64)}", "size": 50},
          "manifest": {"versionCode": 2027999, "versionName": "0.2.27"}
        },
        "${"c".repeat(64)}": {
          "added": 1,
          "file": {"name": "/app.ocphotos_25.apk", "sha256": "${"c".repeat(64)}", "size": 30},
          "manifest": {"versionCode": 25, "versionName": "0.2.27"}
        }
      }
    }
  }
}
"""

class FdroidIndexTest {

    @Test
    fun `reads the stable and dev builds of the package only, highest versionCode first`() {
        val builds = FdroidIndex.parse(index, REPO, "app.ocphotos")
        assertEquals(listOf(2028002L, 2028001L, 2027999L, 25L), builds.map { it.versionCode })
        assertEquals(listOf("0.2.28-dev.2", "0.2.28-dev.1", "0.2.27", "0.2.27"), builds.map { it.version })
    }

    @Test
    fun `builds the APK URL from the repository and the file name`() {
        val build = FdroidIndex.parse(index, REPO, "app.ocphotos").first()
        assertEquals("$REPO/app.ocphotos_2028002.apk", build.apk?.url)
        assertEquals("b".repeat(64), build.apk?.sha256)
        assertEquals(200L, build.apk?.size)
        assertEquals(1798100000000L, build.publishedAt)
    }

    @Test
    fun `uses the English notes, or the build name when there are none`() {
        val builds = FdroidIndex.parse(index, REPO, "app.ocphotos")
        assertEquals("- Dev channel", builds[0].notes)
        assertEquals("Build 0.2.28-dev.1", builds[1].notes)
    }

    @Test
    fun `a package that is not in the index has no builds`() {
        assertTrue(FdroidIndex.parse(index, REPO, "app.missing").isEmpty())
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
        FdroidIndex.parse("<html>", REPO, "app.ocphotos")
    }
}

package app.ocphotos.backup

import java.util.Calendar

// Pure destination-path logic for the camera backup, kept free of Android so it
// can be unit-tested on the JVM. The remote layout is:
//   <root>/Camera/YYYY/MM/<DISPLAY_NAME>
// where <root> is the first effective scan root; "" and "/" both mean the whole
// personal space, so the "Camera" folder then lives at the space root.
object CameraBackupPaths {

    /** Year and month (1-12) of an epoch-millis timestamp. */
    fun yearMonth(epochMillis: Long): Pair<Int, Int> {
        val cal = Calendar.getInstance().apply { timeInMillis = epochMillis }
        return cal.get(Calendar.YEAR) to (cal.get(Calendar.MONTH) + 1)
    }

    /**
     * Appends the collision suffix before the extension: "IMG.jpg" -> "IMG (1).jpg".
     * A suffix <= 0 returns the name unchanged.
     */
    fun collisionName(displayName: String, suffix: Int): String {
        if (suffix <= 0) return displayName
        val dot = displayName.lastIndexOf('.')
        return if (dot > 0) {
            displayName.substring(0, dot) + " ($suffix)" + displayName.substring(dot)
        } else {
            "$displayName ($suffix)"
        }
    }

    /**
     * Full remote path for an item. [epochMillis] is the taken/added timestamp used to
     * pick the YYYY/MM folder. Path separators in the display name are neutralised so a
     * hostile name cannot escape the Camera folder.
     */
    fun remotePath(root: String, epochMillis: Long, displayName: String, suffix: Int = 0): String {
        val name = collisionName(displayName.replace(Regex("[/\\\\]"), "_"), suffix)
        val (year, month) = yearMonth(epochMillis)
        val rootPart = root.trim('/')
        val base = if (rootPart.isEmpty()) "Camera" else "$rootPart/Camera"
        val monthPart = month.toString().padStart(2, '0')
        return "$base/$year/$monthPart/$name"
    }
}

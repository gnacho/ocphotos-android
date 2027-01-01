package app.ocphotos.backup

import java.util.Calendar

// Pure destination-path logic for the camera backup, kept free of Android so it
// can be unit-tested on the JVM. The remote layout is:
//   <destination>/YYYY/MM/<DISPLAY_NAME>
// where <destination> is the resolved destination folder, by default the "Camera"
// folder under the first effective scan root.
object CameraBackupPaths {

    /** Folder path without leading/trailing slashes; "" is the whole personal space. */
    fun normalise(path: String): String = path.trim('/')

    /** True when the scan root is the whole personal space ("" or "/"). */
    fun isWholeSpace(path: String): Boolean = path.isBlank() || path.trim('/').isEmpty()

    /**
     * The automatic destination: "Camera" under the first effective root, or just
     * "Camera" when that root is the whole space.
     */
    fun defaultDestination(roots: List<String>): String {
        val first = roots.firstOrNull()
        return if (first == null || isWholeSpace(first)) "Camera" else "${normalise(first)}/Camera"
    }

    /**
     * Destination choices for the picker, in order: the automatic default first, then
     * every effective root as-is. Whole-space roots ("" or "/") are shown as "/".
     * Deduplicated, keeping order.
     */
    fun candidates(roots: List<String>): List<String> {
        val out = mutableListOf<String>()
        fun add(value: String) { if (value !in out) out += value }
        add(defaultDestination(roots))
        for (root in roots) add(if (isWholeSpace(root)) "/" else normalise(root))
        return out
    }

    /**
     * Resolves the destination folder from a persisted choice and the effective roots.
     * A non-blank choice is kept when it is a candidate or lies inside an effective root
     * (the root itself or a subpath, compared without leading/trailing slashes). Anything
     * else falls back to the automatic default, so uploads never land in a folder ocapps
     * no longer indexes after the user removed that root.
     */
    fun destinationFolder(roots: List<String>, chosen: String): String {
        if (chosen.isNotBlank()) {
            val folder = normalise(chosen)
            // A dot segment could climb out of the indexed roots: never trust it.
            if (folder.split('/').any { it == ".." || it == "." }) return defaultDestination(roots)
            val isCandidate = folder in candidates(roots).map(::normalise)
            val inside = roots.any { root ->
                if (isWholeSpace(root)) {
                    folder.isNotEmpty()
                } else {
                    val r = normalise(root)
                    folder == r || folder.startsWith("$r/")
                }
            }
            if (isCandidate || inside) return folder
        }
        return defaultDestination(roots)
    }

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
     * Full remote path for an item. [destinationFolder] is the resolved destination
     * (already containing "Camera" when automatic). [epochMillis] is the taken/added
     * timestamp used to pick the YYYY/MM folder. Path separators in the display name are
     * neutralised so a hostile name cannot escape the folder.
     */
    fun remotePath(destinationFolder: String, epochMillis: Long, displayName: String, suffix: Int = 0): String {
        val name = collisionName(displayName.replace(Regex("[/\\\\]"), "_"), suffix)
        val (year, month) = yearMonth(epochMillis)
        val folder = destinationFolder.trim('/')
        val monthPart = month.toString().padStart(2, '0')
        return if (folder.isEmpty()) "$year/$monthPart/$name" else "$folder/$year/$monthPart/$name"
    }
}

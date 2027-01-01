package app.ocphotos.backup

// Pure destination-path logic for the camera backup, kept free of Android so it
// can be unit-tested on the JVM. Files land flat in the destination folder:
//   <destination>/<DISPLAY_NAME>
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
     * Resolves the destination folder from a persisted choice: any folder of the
     * personal space the user picked is kept as-is (without leading/trailing slashes;
     * "/" is the space root). A blank choice, or one with dot segments or backslashes,
     * falls back to the automatic default.
     */
    fun destinationFolder(roots: List<String>, chosen: String): String {
        if (chosen.isNotBlank() && isSafeFolder(chosen)) return normalise(chosen)
        return defaultDestination(roots)
    }

    private fun isSafeFolder(path: String): Boolean {
        if (path.contains('\\') || path.contains('\u0000')) return false
        return normalise(path).split('/').none { it == ".." || it == "." }
    }

    /**
     * True when ocapps indexes [folder]: it is an effective root or lies inside one, and
     * is not (inside) an ignored folder. Uploads elsewhere are stored but do not show in
     * the app, so the picker warns about them.
     */
    fun isIndexed(roots: List<String>, ignored: List<String>, folder: String): Boolean {
        val f = normalise(folder)
        fun under(base: String) = f == base || f.startsWith("$base/")
        val inside = roots.any { root -> isWholeSpace(root) || under(normalise(root)) }
        val skipped = ignored.any { ig -> !isWholeSpace(ig) && under(normalise(ig)) }
        return inside && !skipped
    }

    /** Where the destination browser opens: the root holding [destination], else the first root. */
    fun browseStart(roots: List<String>, destination: String): String {
        val d = normalise(destination)
        val holding = roots.firstOrNull { root ->
            val r = normalise(root)
            !isWholeSpace(root) && d.isNotEmpty() && (d == r || d.startsWith("$r/"))
        }
        return normalise(holding ?: roots.firstOrNull() ?: "")
    }

    /** [parent]/[name] for a folder to create, or null when [name] is not one plain segment. */
    fun childFolder(parent: String, name: String): String? {
        val n = name.trim()
        if (n.isEmpty() || n == "." || n == ".." || n.any { it == '/' || it == '\\' || it == '\u0000' }) {
            return null
        }
        val p = normalise(parent)
        return if (p.isEmpty()) n else "$p/$n"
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
     * Normalises a MediaStore source folder (RELATIVE_PATH) for exact comparison: no
     * leading/trailing slashes, then one trailing slash, so "DCIM/Camera" and
     * "DCIM/Camera/" are equal. "" stays "" (the volume root).
     */
    fun normaliseSource(path: String): String {
        val trimmed = path.trim().trim('/')
        return if (trimmed.isEmpty()) "" else "$trimmed/"
    }

    /**
     * Name shown for a phone folder: [rootLabel] for the root of the shared storage
     * (RELATIVE_PATH "/", which has no folder name of its own), else the MediaStore
     * bucket name, else the last segment of the path.
     */
    fun phoneFolderLabel(relativePath: String, bucketName: String?, rootLabel: String): String =
        if (normaliseSource(relativePath).isEmpty()) {
            rootLabel
        } else {
            bucketName?.takeIf { it.isNotBlank() }
                ?: relativePath.trim().trim('/').substringAfterLast('/')
        }

    /**
     * Full remote path for an item, flat inside [destinationFolder]. Path separators in
     * the display name are neutralised so a hostile name cannot escape the folder.
     */
    fun remotePath(destinationFolder: String, displayName: String, suffix: Int = 0): String {
        val name = collisionName(displayName.replace(Regex("[/\\\\]"), "_"), suffix)
        val folder = destinationFolder.trim('/')
        return if (folder.isEmpty()) name else "$folder/$name"
    }
}

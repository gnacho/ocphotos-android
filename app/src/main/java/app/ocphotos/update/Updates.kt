package app.ocphotos.update

import kotlinx.coroutines.flow.Flow

/**
 * A published release of the app: its tag, the page it was published on, the release notes as
 * written (Markdown) and when it was published, in epoch milliseconds (null when unknown).
 * [apk] is the installable build the release ships, when it has one. [versionCode] is the one the
 * source publishes (the F-Droid index); when null it is computed from [version] by
 * [AppVersion.code].
 */
data class AppRelease(
    val version: String,
    val url: String,
    val notes: String = "",
    val publishedAt: Long? = null,
    val apk: ReleaseApk? = null,
    val versionCode: Long? = null,
) {
    /** The versionCode the updater compares, or null when the version is not a build name. */
    val code: Long? get() = versionCode ?: AppVersion.code(version)
}

/**
 * The APK attached to a release: where to download it, its size in bytes and the SHA-256 the
 * GitHub API publishes for the asset (`sha256:<hex>` reduced to the hex), when it publishes one.
 */
data class ReleaseApk(val url: String, val size: Long, val sha256: String? = null)

/** A release newer than the installed one, with every newer release found (newest first). */
data class AppUpdate(val latest: AppRelease, val releases: List<AppRelease> = listOf(latest))

/**
 * The APK of an update that was downloaded and checked, kept until it is installed or dropped.
 * [versionCode] is read from the APK itself, when the system can read it.
 */
data class DownloadedUpdate(val version: String, val size: Long, val versionCode: Long? = null)

/** GitHub refused the request: this network used up its unauthenticated hourly requests. */
class GitHubRateLimitException(val retryAtMillis: Long?) : Exception("GitHub rate limit")

/** How the download of a release's APK is going. */
sealed interface UpdateDownloadProgress {
    /** [downloaded] of [total] bytes so far; [total] is 0 when the size is unknown. */
    data class Progress(val downloaded: Long, val total: Long) : UpdateDownloadProgress

    /** The APK is complete and matches the checksum the release publishes. */
    data object Done : UpdateDownloadProgress
}

/**
 * New releases of the app: on GitHub for the stable channel, in the F-Droid repository for the dev
 * channel. Builds are compared by versionCode ([AppVersion.code]); the installed one is passed as
 * `BuildConfig.VERSION_CODE`.
 */
interface UpdateRepository {
    /**
     * The releases newer than [installedVersionCode] when the newest was not skipped, else null.
     * Asks at most once a day; in between, or when the source cannot be reached, answers with
     * the releases the last check found.
     */
    suspend fun availableUpdate(installedVersionCode: Long): AppUpdate?

    /**
     * Asks now, for "Check for updates": ignores both the once-a-day limit and a skipped
     * version. Null when the installed build is the newest, a failure when the source cannot be
     * reached.
     */
    suspend fun checkNow(installedVersionCode: Long): Result<AppUpdate?>

    /** Hides [release] and anything older; a newer release is announced again. */
    suspend fun skip(release: AppRelease)
}

/** Downloads an update's APK and hands it to the system installer. */
interface UpdateInstaller {
    /** The system lets this app install apps; false until the user allows it. */
    fun canInstall(): Boolean

    /** Opens the system setting where the user allows this app to install apps. */
    fun openInstallSettings()

    /**
     * Downloads [release]'s APK, reporting progress as the bytes arrive and ending with
     * [UpdateDownloadProgress.Done]. Throws when the download or its checksum fails; a failed or
     * cancelled download leaves no file behind.
     */
    fun download(release: AppRelease): Flow<UpdateDownloadProgress>

    /**
     * Opens the system installer for the APK of [version] that [download] kept. Throws when the
     * install cannot be started; a refusal of the system arrives later on [installFailures].
     */
    fun install(version: String)

    /** The installs the system refused or the user cancelled, as they are reported. */
    val installFailures: Flow<UpdateInstallFailure>

    /** The APK [download] kept, or null when there is none. */
    fun downloaded(): DownloadedUpdate?

    /** Deletes every APK [download] kept. */
    fun deleteDownloaded()
}

/** Where updates come from: GitHub releases, or every build in the F-Droid repository. */
enum class UpdateChannel(val key: String) {
    STABLE("stable"),
    DEV("dev");

    companion object {
        fun of(key: String?): UpdateChannel? = entries.firstOrNull { it.key == key }
    }
}

/** The update channel the user chose, kept across starts. */
interface UpdateChannelStore {
    suspend fun channel(): UpdateChannel
    suspend fun setChannel(channel: UpdateChannel)
}

/**
 * A version such as `0.2.26`, `v0.2.26`, `0.2.26-beta` or `0.2.26+build.5`. Only the numbers are
 * compared; a `-` suffix marks a pre-release, which is never offered as an update, and a `+`
 * suffix is build metadata. A build whose name is not a version (a local or CI build) is never
 * told that a release is newer.
 */
class AppVersion private constructor(
    private val numbers: List<Int>,
    val isPreRelease: Boolean,
) : Comparable<AppVersion> {

    override fun compareTo(other: AppVersion): Int {
        for (i in 0 until maxOf(numbers.size, other.numbers.size)) {
            val diff = numbers.getOrElse(i) { 0 }.compareTo(other.numbers.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }

    override fun equals(other: Any?): Boolean = other is AppVersion && compareTo(other) == 0

    override fun hashCode(): Int = numbers.dropLastWhile { it == 0 }.hashCode()

    companion object {
        private val Pattern =
            Regex("""^[vV]?(\d{1,9}(?:\.\d{1,9}){0,3})(-[0-9A-Za-z.-]+)?(\+[0-9A-Za-z.-]+)?$""")

        /** Null when [text] is not a version. */
        fun parse(text: String): AppVersion? {
            val match = Pattern.matchEntire(text.trim()) ?: return null
            val numbers = match.groupValues[1].split('.').map { it.toInt() }
            return AppVersion(numbers, isPreRelease = match.groupValues[2].isNotEmpty())
        }

        /** n of a stable release in [code]; dev builds use 1 until [STABLE_BUILD]. */
        const val STABLE_BUILD = 999

        private val CodePattern =
            Regex("""^[vV]?(\d{1,4})\.(\d{1,2})\.(\d{1,3})(?:-dev\.(\d{1,3}))?(?:\+[0-9A-Za-z.-]+)?$""")

        /**
         * The versionCode of a build named [x].[y].[z] with build number [n], the same formula
         * app/build.gradle.kts gives every build (#116):
         * `((x * 100 + y) * 1000 + z) * 1000 + n`, n = [STABLE_BUILD] for the stable release and
         * 1 until [STABLE_BUILD] for its dev builds. So 0.2.28-dev.3 = 2028003 < 0.2.28 = 2028999
         * < 0.2.29-dev.1 = 2029001: a stable release replaces every dev build of its version.
         */
        fun code(x: Int, y: Int, z: Int, n: Int): Long {
            require(x >= 0 && y in 0..99 && z in 0..999 && n in 1..STABLE_BUILD) {
                "$x.$y.$z build $n is out of range"
            }
            return ((x * 100L + y) * 1000 + z) * 1000 + n
        }

        /**
         * The versionCode of the build named [name]: `X.Y.Z` (a stable release, with or without a
         * leading `v`) or `X.Y.Z-dev.N` (a dev build). Build metadata after `+` is ignored. Null
         * for any other name (`-beta`, `debug`) or numbers out of range: it is never offered.
         */
        fun code(name: String): Long? {
            val m = CodePattern.matchEntire(name.trim()) ?: return null
            val (x, y, z) = m.groupValues.subList(1, 4).map { it.toInt() }
            val n = m.groupValues[4].takeIf { it.isNotEmpty() }?.toInt() ?: STABLE_BUILD
            if (n !in 1 until STABLE_BUILD && m.groupValues[4].isNotEmpty()) return null
            return runCatching { code(x, y, z, n) }.getOrNull()
        }

        /** The version dev builds are named after, once [release] is out: 0.2.27 -> 0.2.28. */
        fun next(release: String): String? {
            val m = Regex("""^(\d+)\.(\d+)\.(\d+)$""").matchEntire(release.trim()) ?: return null
            return "${m.groupValues[1]}.${m.groupValues[2]}.${m.groupValues[3].toInt() + 1}"
        }

        /** [release] is a stable release (not a dev build) with a versionCode above [installedCode]. */
        fun isUpdate(release: String, installedCode: Long): Boolean {
            if (parse(release)?.isPreRelease != false) return false
            val code = code(release) ?: return false
            return code > installedCode
        }
    }
}

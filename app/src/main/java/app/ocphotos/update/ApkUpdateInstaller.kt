package app.ocphotos.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.provider.Settings
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Downloads the APK of a release into the app's cache and hands it to the system installer. Only
 * files under [downloadBases] are downloaded (this repository's GitHub releases and the project's
 * F-Droid repository, which the dev channel reads), over HTTPS, and the file is kept only
 * when it matches the SHA-256 the release publishes for it.
 *
 * Installing a build signed with another key is refused by Android itself: the checksum only
 * guards against a corrupt or truncated download.
 */
class ApkUpdateInstaller(
    private val context: Context,
    private val client: OkHttpClient,
    private val downloadBases: List<String> = DOWNLOAD_BASES,
) : UpdateInstaller {

    override val installFailures: Flow<UpdateInstallFailure> = UpdateInstallEvents.failures

    override fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    override fun openInstallSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            "package:${context.packageName}".toUri(),
        )
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun download(release: AppRelease): Flow<UpdateDownloadProgress> = flow {
        val apk = release.apk ?: throw IOException("The release has no APK")
        if (downloadBases.none { apk.url.startsWith(it) }) {
            throw IOException("Not an asset of this repository's releases")
        }
        val expected = apk.sha256 ?: throw IOException("The release publishes no checksum")
        val directory = File(context.cacheDir, DIRECTORY).apply { mkdirs() }
        val part = File(directory, "download.part")
        val kept = File(directory, apkName(release.version))
        try {
            val request = Request.Builder()
                .url(apk.url)
                .header("Accept", "application/octet-stream")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("The server answered ${response.code}")
                val body = response.body
                val total = apk.size.takeIf { it > 0 } ?: body.contentLength().coerceAtLeast(0)
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var reported = 0L
                var lastEmit = 0L
                body.byteStream().use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            // At most one report every EMIT_INTERVAL_MS: the UI needs no more.
                            val time = System.nanoTime() / 1_000_000
                            if (time - lastEmit >= EMIT_INTERVAL_MS) {
                                lastEmit = time
                                reported = downloaded
                                emit(UpdateDownloadProgress.Progress(downloaded, total))
                            }
                        }
                    }
                }
                if (reported != downloaded) {
                    emit(UpdateDownloadProgress.Progress(downloaded, total))
                }
                if (!digest.digest().toHex().equals(expected, ignoreCase = true)) {
                    throw IOException("The APK does not match its checksum")
                }
            }
            if (!part.renameTo(kept)) throw IOException("Could not keep the downloaded APK")
            // Only the APK of this release is kept: an older one is not going to be installed.
            directory.listFiles()?.forEach { if (it.name != kept.name) it.delete() }
            emit(UpdateDownloadProgress.Done)
        } catch (e: Throwable) {
            // A failed or cancelled download leaves nothing behind.
            part.delete()
            throw e
        }
    }.flowOn(Dispatchers.IO)

    override fun install(version: String) {
        val file = File(File(context.cacheDir, DIRECTORY), apkName(version))
        if (!file.exists()) throw IOException("The downloaded APK is gone")
        // A PackageInstaller session instead of ACTION_VIEW: the latter opens the
        // Google Package Installer and its Play Protect "analyse this app?" prompt
        // on every update (#80). The session still shows the system confirmation,
        // without the analyser, like F-Droid and Obtainium.
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            .apply { setSize(file.length()) }
        val sessionId = installer.createSession(params)
        val session = installer.openSession(sessionId)
        try {
            session.openWrite("base.apk", 0, file.length()).use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
                session.fsync(out)
            }
        } catch (e: Throwable) {
            session.abandon()
            throw e
        }
        val status = Intent(context, UpdateInstallReceiver::class.java).setPackage(context.packageName)
        val pending = PendingIntent.getBroadcast(
            context,
            sessionId,
            status,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        session.commit(pending.intentSender)
        session.close()
    }

    override fun downloaded(): DownloadedUpdate? {
        val file = File(context.cacheDir, DIRECTORY).listFiles()
            ?.firstOrNull { versionOfApk(it.name) != null }
            ?: return null
        val version = versionOfApk(file.name) ?: return null
        val code = runCatching {
            context.packageManager.getPackageArchiveInfo(file.path, 0)?.longVersionCode
        }.getOrNull()
        return DownloadedUpdate(version, file.length(), code)
    }

    override fun deleteDownloaded() {
        File(context.cacheDir, DIRECTORY).listFiles()?.forEach { it.delete() }
    }

    companion object {
        /** Only assets of this repository's releases and builds of the F-Droid repository are downloaded. */
        val DOWNLOAD_BASES = listOf(
            "https://github.com/gnacho/ocphotos-android/releases/download/",
            "https://fdroid.cloudless.club/repo/",
        )

        private const val DIRECTORY = "updates"
        private const val PREFIX = "update-"
        private const val EMIT_INTERVAL_MS = 100L
        private const val BUFFER_SIZE = 64 * 1024
    }
}

/**
 * Receives the PackageInstaller session status. STATUS_PENDING_USER_ACTION carries the intent of
 * the system confirmation screen, which has to be started from an activity context with
 * NEW_TASK; afterwards the installer reports success or failure here. A failure (another
 * signing key, a cancelled prompt...) is passed on to the update screen (#118).
 */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
            installFailureOf(status, message)?.let(UpdateInstallEvents::report)
            return
        }
        val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
            ?: return
        runCatching {
            context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

/** The name the APK of [version] is kept as. */
internal fun apkName(version: String): String = "update-$version.apk"

/** The version of the kept APK named [name], or null when [name] is not one of them. */
internal fun versionOfApk(name: String): String? = name
    .takeIf { it.startsWith("update-") && it.endsWith(".apk") }
    ?.removePrefix("update-")
    ?.removeSuffix(".apk")
    ?.takeIf { it.isNotEmpty() }

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

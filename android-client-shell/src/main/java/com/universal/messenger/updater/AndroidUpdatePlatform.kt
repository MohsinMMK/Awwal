package com.universal.messenger.updater

import android.app.DownloadManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.net.toUri
import com.universal.messenger.notifications.AwwalNotificationCenter
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

data class DownloadSnapshot(
    val state: State,
    val progressPercent: Int? = null,
    val reason: String? = null
) {
    enum class State { PENDING, RUNNING, PAUSED, SUCCESSFUL, FAILED, MISSING }
}

class AndroidUpdateDownloader(private val context: Context) {
    private val manager = context.getSystemService(DownloadManager::class.java)
        ?: error("Android DownloadManager is unavailable.")

    fun enqueue(payload: UpdateFeedPayload): Pair<Long, File> {
        val root = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: error("External app storage is unavailable.")
        val directory = File(root, "updates").apply { mkdirs() }
        val file = File(directory, "AwwalAndroidClient-${payload.versionName}.apk")
        if (file.exists() && !file.delete()) error("Previous update file could not be replaced.")
        val request = DownloadManager.Request(payload.apk.url.toUri())
            .setTitle("Awwal ${payload.versionName}")
            .setDescription("Downloading a verified Awwal update")
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
            .setDestinationUri(file.toUri())
        return manager.enqueue(request) to file
    }

    fun query(downloadId: Long): DownloadSnapshot {
        val cursor = manager.query(DownloadManager.Query().setFilterById(downloadId)) ?: return DownloadSnapshot(
            DownloadSnapshot.State.MISSING
        )
        cursor.use {
            if (!it.moveToFirst()) return DownloadSnapshot(DownloadSnapshot.State.MISSING)
            val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            val downloaded = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val progress = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else null
            val state = when (status) {
                DownloadManager.STATUS_PENDING -> DownloadSnapshot.State.PENDING
                DownloadManager.STATUS_RUNNING -> DownloadSnapshot.State.RUNNING
                DownloadManager.STATUS_PAUSED -> DownloadSnapshot.State.PAUSED
                DownloadManager.STATUS_SUCCESSFUL -> DownloadSnapshot.State.SUCCESSFUL
                DownloadManager.STATUS_FAILED -> DownloadSnapshot.State.FAILED
                else -> DownloadSnapshot.State.MISSING
            }
            val reason = if (state == DownloadSnapshot.State.FAILED) {
                "Download failed (${it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))})."
            } else null
            return DownloadSnapshot(state, progress, reason)
        }
    }

    fun remove(downloadId: Long) {
        manager.remove(downloadId)
    }

    fun cleanupStaleFiles(activePath: String?) {
        val root = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return
        File(root, "updates").listFiles()
            ?.filter { it.isFile && it.extension.equals("apk", ignoreCase = true) && it.absolutePath != activePath }
            ?.forEach { it.delete() }
    }
}

@Suppress("DEPRECATION")
internal fun readAwwalPackageArchive(
    manager: PackageManager,
    path: String,
    sdkInt: Int = Build.VERSION.SDK_INT
): PackageInfo? = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && sdkInt >= Build.VERSION_CODES.TIRAMISU -> manager.getPackageArchiveInfo(
        path, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
    )
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && sdkInt >= Build.VERSION_CODES.P -> manager.getPackageArchiveInfo(path, PackageManager.GET_SIGNING_CERTIFICATES)
    else -> manager.getPackageArchiveInfo(path, PackageManager.GET_SIGNATURES)
}

object AwwalApkVerifier {
    data class VerifiedApk(val file: File, val versionCode: Long, val versionName: String)

    @Suppress("DEPRECATION")
    fun verify(context: Context, file: File, expected: UpdateFeedPayload, installedVersionCode: Int): VerifiedApk {
        require(file.isFile) { "Downloaded update is missing." }
        require(file.length() == expected.apk.size) { "Downloaded update size does not match." }
        require(file.sha256().equals(expected.apk.sha256, ignoreCase = true)) { "Downloaded update checksum does not match." }
        val manager = context.packageManager
        val packageInfo = readAwwalPackageArchive(manager, file.absolutePath) ?: error("Downloaded file is not a valid Android package.")
        require(packageInfo.packageName == UpdateFeedVerifier.AWWAL_PACKAGE) { "Downloaded package is not Awwal." }
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) packageInfo.longVersionCode else packageInfo.versionCode.toLong()
        require(versionCode == expected.versionCode.toLong() && versionCode > installedVersionCode) {
            "Downloaded update version is not eligible."
        }
        require(packageInfo.versionName == expected.versionName) { "Downloaded update version name does not match." }
        val signers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.signingInfo?.apkContentsSigners?.toList().orEmpty()
        } else {
            packageInfo.signatures?.toList().orEmpty()
        }
        require(signers.size == 1) { "Downloaded update must have one signer." }
        val certificate = MessageDigest.getInstance("SHA-256").digest(signers.single().toByteArray()).toHex()
        require(certificate.equals(expected.apk.certificateSha256, ignoreCase = true)) {
            "Downloaded update signer does not match Awwal Production."
        }
        return VerifiedApk(file, versionCode, packageInfo.versionName.orEmpty())
    }

    private fun File.sha256(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}

class AndroidUpdateInstaller(private val context: Context) {
    fun canRequestInstalls(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun install(verified: AwwalApkVerifier.VerifiedApk): Int {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(UpdateFeedVerifier.AWWAL_PACKAGE)
            setSize(verified.file.length())
            setInstallReason(PackageManager.INSTALL_REASON_USER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                setPackageSource(PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE)
            }
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            FileInputStream(verified.file).use { input ->
                session.openWrite("Awwal.apk", 0, verified.file.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }
            val callback = Intent(context, UpdateInstallReceiver::class.java).apply {
                action = UpdateInstallReceiver.ACTION_INSTALL_STATUS
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                sessionId,
                callback,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            session.commit(pendingIntent.intentSender)
        }
        return sessionId
    }
}

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_INSTALL_STATUS) return
        val store = UpdateInstallStatusStore(context)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmation != null) {
                    store.write("pending_confirmation")
                    val notificationCenter = AwwalNotificationCenter.from(context)
                    val notified = notificationCenter.notifyUpdateConfirmation(confirmation)
                    runCatching {
                        confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(confirmation)
                    }.onFailure {
                        store.write(
                            if (notified) "pending_confirmation" else "failed",
                            if (notified) null else "Android is waiting for installation confirmation. Open Awwal and retry."
                        )
                    }
                } else {
                    store.write("failed", "Android did not provide an installation confirmation.")
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                AwwalNotificationCenter.from(context).cancelUpdateConfirmation()
                store.write("success")
            }
            else -> {
                AwwalNotificationCenter.from(context).cancelUpdateConfirmation()
                store.write(
                    "failed",
                    intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                        ?: "Android could not install the update."
                )
            }
        }
    }

    companion object {
        const val ACTION_INSTALL_STATUS = "com.universal.messenger.action.UPDATE_INSTALL_STATUS"
    }
}

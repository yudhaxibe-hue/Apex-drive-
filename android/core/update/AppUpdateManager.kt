package com.apexdrive.core.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.apexdrive.BuildConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class UpdateManifestInfo(
    val versionCode: Long,
    val versionName: String,
    val tag: String,
    val releaseNotes: String,
    val downloadUrl: String,
    val fallbackUrl: String,
    val sizeBytes: Long,
    val sha256: String?,
    val signingCertSha256: String?
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val currentVersion: String) : UpdateState
    data class Available(val info: UpdateManifestInfo) : UpdateState
    data class Downloading(val progressPct: Int, val versionName: String) : UpdateState
    data class ReadyToInstall(val apkFile: File, val versionName: String) : UpdateState
    data class Error(val message: String, val releasePageUrl: String = FALLBACK_RELEASE_URL) : UpdateState
}

const val WORKER_MANIFEST_URL = "https://apexdrive-api.apexdrive-yudha.workers.dev/latest.json"
const val GITHUB_MANIFEST_URL = "https://github.com/yudhaxibe-hue/Apex-drive-/releases/latest/download/latest.json"
const val FALLBACK_RELEASE_URL = "https://github.com/yudhaxibe-hue/Apex-drive-/releases/latest"

/**
 * Safe in-app OTA updater:
 * 1. Fetches latest.json from Cloudflare edge feed (with GitHub fallback)
 * 2. Verifies SHA-256 checksum & APK archive signing cert matches installed APK before rename
 * 3. Launches native FileProvider package installer cleanly without hunting through GitHub
 */
class AppUpdateManager(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    init {
        cleanupStaleUpdates()
    }

    fun checkForUpdates(silentIfUpToDate: Boolean = false) {
        scope.launch {
            if (!silentIfUpToDate) _state.value = UpdateState.Checking
            try {
                val jsonText = fetchText(WORKER_MANIFEST_URL) ?: fetchText(GITHUB_MANIFEST_URL)
                    ?: throw IllegalStateException("Unable to reach update server.")
                val root = JSONObject(jsonText)
                val androidObj = root.optJSONObject("android")
                    ?: throw IllegalStateException("Android build metadata missing.")

                val remoteCode = androidObj.optLong("versionCode", 0L)
                val remoteName = androidObj.optString("versionName", "")
                val minSdk = androidObj.optInt("minSdk", 26)
                val dlUrl = androidObj.optString("url", "")
                val fallback = androidObj.optString("fallbackUrl", dlUrl)
                if (dlUrl.isBlank()) throw IllegalStateException("Empty APK URL in manifest.")

                if (Build.VERSION.SDK_INT < minSdk || remoteCode <= BuildConfig.VERSION_CODE.toLong()) {
                    _state.value = UpdateState.UpToDate(BuildConfig.VERSION_NAME)
                    return@launch
                }

                val expectedCert = androidObj.optString("signingCertSha256", "").trim().lowercase().takeIf { it.length == 64 }
                val installedCert = readInstalledCertSha256()
                if (expectedCert != null && installedCert != null && expectedCert != installedCert) {
                    _state.value = UpdateState.Error(
                        "Current install uses a different signature; download v$remoteName once from the Hub."
                    )
                    return@launch
                }

                _state.value = UpdateState.Available(
                    UpdateManifestInfo(
                        versionCode = remoteCode,
                        versionName = remoteName.ifBlank { remoteCode.toString() },
                        tag = root.optString("tag", "v$remoteName"),
                        releaseNotes = root.optString("releaseNotes", ""),
                        downloadUrl = dlUrl,
                        fallbackUrl = fallback,
                        sizeBytes = androidObj.optLong("sizeBytes", 0L),
                        sha256 = androidObj.optString("sha256", "").trim().lowercase().takeIf { it.length == 64 },
                        signingCertSha256 = expectedCert
                    )
                )
            } catch (e: Exception) {
                if (!silentIfUpToDate) {
                    _state.value = UpdateState.Error(e.message ?: "Update check failed")
                }
            }
        }
    }

    fun downloadAndPrepare(info: UpdateManifestInfo, onBeforeInstall: () -> Unit) {
        scope.launch {
            try {
                _state.value = UpdateState.Downloading(0, info.versionName)
                val dir = File(context.cacheDir, "updates").apply { mkdirs() }
                val partFile = File(dir, "ApexDrive-${info.versionName}.apk.part")
                val finalFile = File(dir, "ApexDrive-${info.versionName}.apk")
                if (partFile.exists()) partFile.delete()

                val digest = MessageDigest.getInstance("SHA-256")
                val bytesRead = try {
                    streamUrlToFile(info.downloadUrl, partFile, digest, info.sizeBytes) { pct ->
                        _state.value = UpdateState.Downloading(pct, info.versionName)
                    }
                } catch (_: Exception) {
                    if (info.fallbackUrl != info.downloadUrl) {
                        digest.reset()
                        streamUrlToFile(info.fallbackUrl, partFile, digest, info.sizeBytes) { pct ->
                            _state.value = UpdateState.Downloading(pct, info.versionName)
                        }
                    } else {
                        throw IllegalStateException("Download failed")
                    }
                }

                if (info.sizeBytes > 0L && bytesRead != info.sizeBytes) {
                    partFile.delete()
                    throw IllegalStateException("Download incomplete ($bytesRead / ${info.sizeBytes} bytes)")
                }
                val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                if (info.sha256 != null && actualHash != info.sha256) {
                    partFile.delete()
                    throw IllegalStateException("APK SHA-256 checksum mismatch")
                }

                val installedCert = readInstalledCertSha256()
                val archiveCert = readArchiveCertSha256(partFile.absolutePath)
                if (installedCert != null && archiveCert != null && installedCert != archiveCert) {
                    partFile.delete()
                    throw IllegalStateException("Release signature differs from local dev build; uninstall old dev build once.")
                }

                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    throw IllegalStateException("Could not finalize update package")
                }

                _state.value = UpdateState.ReadyToInstall(finalFile, info.versionName)
                withContext(Dispatchers.Main) {
                    onBeforeInstall()
                    launchInstallerIntent(finalFile)
                }
            } catch (e: Exception) {
                _state.value = UpdateState.Error(e.message ?: "Download failed")
            }
        }
    }

    fun launchInstallerIntent(apkFile: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun cleanupStaleUpdates() {
        try {
            val dir = File(context.cacheDir, "updates")
            if (dir.exists()) {
                dir.listFiles()?.forEach { file ->
                    if (file.name.endsWith(".part") || file.name.endsWith(".apk")) {
                        val info = readArchiveVersionCode(file.absolutePath)
                        if (info == null || info <= BuildConfig.VERSION_CODE.toLong()) {
                            file.delete()
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun fetchText(urlStr: String): String? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "ApexDrive-Android/${BuildConfig.VERSION_NAME}")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun streamUrlToFile(
        urlStr: String,
        dest: File,
        digest: MessageDigest,
        expectedSize: Long,
        onProgress: (Int) -> Unit
    ): Long {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 20000
            instanceFollowRedirects = true
        }
        if (conn.responseCode !in 200..299) {
            throw IllegalStateException("HTTP ${conn.responseCode}")
        }
        val total = expectedSize.takeIf { it > 0L } ?: conn.contentLengthLong.takeIf { it > 0L } ?: -1L
        var copied = 0L
        var lastPct = -1
        conn.inputStream.use { input ->
            FileOutputStream(dest).use { out ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    digest.update(buf, 0, n)
                    copied += n
                    if (total > 0L) {
                        val pct = ((copied * 100L) / total).toInt().coerceIn(0, 100)
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(pct)
                        }
                    }
                }
            }
        }
        return copied
    }

    @Suppress("DEPRECATION")
    private fun readInstalledCertSha256(): String? {
        return try {
            val pkg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            }
            extractFirstCertSha256(pkg)
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun readArchiveCertSha256(path: String): String? {
        return try {
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val pkg = context.packageManager.getPackageArchiveInfo(path, flags) ?: return null
            extractFirstCertSha256(pkg)
        } catch (_: Exception) {
            null
        }
    }

    private fun readArchiveVersionCode(path: String): Long? {
        return try {
            val pkg = context.packageManager.getPackageArchiveInfo(path, 0) ?: return null
            PackageInfoCompat.getLongVersionCode(pkg)
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun extractFirstCertSha256(pkg: android.content.pm.PackageInfo): String? {
        val rawBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkg.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
        } else {
            pkg.signatures?.firstOrNull()?.toByteArray()
        } ?: return null
        val d = MessageDigest.getInstance("SHA-256").digest(rawBytes)
        return d.joinToString("") { "%02x".format(it) }
    }

    fun close() {
        scope.cancel()
    }
}

package com.wonderstudios.wondershield

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

internal data class ReleaseUpdate(
    val versionCode: Long,
    val releaseNotes: String,
    val downloadUrl: String,
    val assetSize: Long,
    val sha256: String?
)

internal sealed class ReleaseCheckResult {
    data class Available(val update: ReleaseUpdate, val installedVersionCode: Long) : ReleaseCheckResult()
    data class Current(val installedVersionCode: Long) : ReleaseCheckResult()
    data class Failed(val reason: String) : ReleaseCheckResult()
}

/** Fail-closed GitHub Release updater. Downloaded APKs stay in private app cache until installation. */
internal object UpdateManager {
    const val PRODUCTION_PACKAGE_ID = "com.wonderstudios.wondershield"
    private const val RELEASE_API = "https://api.github.com/repos/tuckerlowson-del/Wonder-Shield/releases/latest"
    private const val MAX_API_BYTES = 512 * 1024
    private const val MAX_APK_BYTES = 100L * 1024L * 1024L
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val MAX_REDIRECTS = 5
    private const val MAX_RELEASE_NOTES_CHARS = 8_000
    private val assetNamePattern = Regex("^WonderShield-v([0-9]+)\\.apk$")
    private val redirectHosts = setOf("github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com")

    fun checkLatest(context: Context): ReleaseCheckResult {
        if (context.packageName != PRODUCTION_PACKAGE_ID) {
            return ReleaseCheckResult.Failed("Updates are available only in the production app.")
        }
        return try {
            val installedVersion = installedVersionCode(context)
            val response = JSONObject(readHttpsText(URL(RELEASE_API), MAX_API_BYTES))
            val assets = response.optJSONArray("assets")
                ?: throw UpdateFailure("GitHub release has no asset list.")
            val candidates = (0 until assets.length()).mapNotNull { index ->
                val asset = assets.optJSONObject(index) ?: return@mapNotNull null
                val name = asset.optString("name", "")
                val match = assetNamePattern.matchEntire(name) ?: return@mapNotNull null
                val parsedCode = match.groupValues[1].toLongOrNull()
                    ?: throw UpdateFailure("Release APK version code is invalid.")
                if (parsedCode <= 0 || match.groupValues[1] != parsedCode.toString()) {
                    throw UpdateFailure("Release APK version code is invalid.")
                }
                val size = asset.optLong("size", -1L)
                val url = asset.optString("browser_download_url", "")
                val digestValue = asset.optString("digest", "").takeIf { it.isNotBlank() && it != "null" }
                AssetCandidate(parsedCode, size, url, digestValue)
            }
            if (candidates.size != 1) {
                throw UpdateFailure(if (candidates.isEmpty()) "Latest release does not contain a WonderShield-v<versionCode>.apk asset." else "Latest release has ambiguous Wonder Shield APK assets.")
            }
            val asset = candidates.single()
            if (asset.size !in 1L..MAX_APK_BYTES) throw UpdateFailure("Release APK size is missing or exceeds the 100 MB safety limit.")
            validateInitialAssetUrl(asset.url)
            val digest = parseDigest(asset.digest)
            if (asset.versionCode <= installedVersion) {
                ReleaseCheckResult.Current(installedVersion)
            } else {
                val notes = response.optString("body", "").take(MAX_RELEASE_NOTES_CHARS).trim()
                    .ifEmpty { "No release notes were provided." }
                ReleaseCheckResult.Available(
                    ReleaseUpdate(asset.versionCode, notes, asset.url, asset.size, digest),
                    installedVersion
                )
            }
        } catch (failure: Exception) {
            val reason = if (failure is java.io.IOException) {
                "Network error contacting GitHub. Check your internet connection and try again."
            } else {
                failure.message?.take(240) ?: "Could not safely check for updates."
            }
            ReleaseCheckResult.Failed(reason)
        }
    }

    fun downloadAndValidate(context: Context, update: ReleaseUpdate): File {
        check(context.packageName == PRODUCTION_PACKAGE_ID) { "Updates are available only in the production app." }
        require(update.versionCode > installedVersionCode(context)) { "This release is not newer than the installed app." }
        validateInitialAssetUrl(update.downloadUrl)
        require(update.assetSize in 1L..MAX_APK_BYTES) { "Release APK size is outside the allowed limit." }
        val directory = File(context.cacheDir, "updates")
        if (!directory.exists() && !directory.mkdirs()) throw UpdateFailure("Could not prepare private update storage.")
        val temporary = File.createTempFile("wonder-shield-", ".part", directory)
        val target = File(directory, "WonderShield-v${update.versionCode}.apk")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            downloadToFile(update.downloadUrl, update.assetSize, temporary, digest)
            val actualDigest = digest.digest().toHex()
            if (update.sha256 != null && !actualDigest.equals(update.sha256, ignoreCase = true)) {
                throw UpdateFailure("Downloaded APK checksum does not match GitHub's release metadata.")
            }
            validateApk(context, temporary, update)
            if (target.exists() && !target.delete()) throw UpdateFailure("Could not replace the previous cached update.")
            if (!temporary.renameTo(target)) throw UpdateFailure("Could not finalize the verified update file.")
            return target
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    fun installIntent(context: Context, apk: File): Intent {
        require(context.packageName == PRODUCTION_PACKAGE_ID) { "Updates are available only in the production app." }
        require(apk.isFile && apk.parentFile == File(context.cacheDir, "updates")) { "Verified APK is no longer available." }
        val uri = FileProvider.getUriForFile(context, "$PRODUCTION_PACKAGE_ID.updater.files", apk)
        return Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newUri(context.contentResolver, "Wonder Shield update", uri)
            putExtra(Intent.EXTRA_RETURN_RESULT, true)
        }
    }

    private data class AssetCandidate(val versionCode: Long, val size: Long, val url: String, val digest: String?)

    @Suppress("DEPRECATION")
    private fun installedVersionCode(context: Context): Long {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    }

    private fun readHttpsText(url: URL, maxBytes: Int): String {
        val connection = openHttps(url)
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw UpdateFailure("GitHub returned HTTP ${connection.responseCode}.")
            val length = connection.contentLengthLong
            if (length > maxBytes) throw UpdateFailure("GitHub release metadata is unexpectedly large.")
            return connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > maxBytes) throw UpdateFailure("GitHub release metadata exceeds the safety limit.")
                    output.write(buffer, 0, count)
                }
                output.toString(Charsets.UTF_8.name())
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun downloadToFile(urlText: String, expectedBytes: Long, destination: File, digest: MessageDigest) {
        var next = URL(urlText)
        var redirects = 0
        while (true) {
            validateDownloadUrl(next)
            val connection = openHttps(next)
            try {
                val status = connection.responseCode
                if (status in 300..399) {
                    if (redirects++ >= MAX_REDIRECTS) throw UpdateFailure("Too many redirects while downloading the release APK.")
                    val location = connection.getHeaderField("Location") ?: throw UpdateFailure("GitHub returned an invalid download redirect.")
                    next = URL(next, location)
                    continue
                }
                if (status != HttpURLConnection.HTTP_OK) throw UpdateFailure("APK download failed with HTTP $status.")
                val contentLength = connection.contentLengthLong
                if (contentLength >= 0 && contentLength != expectedBytes) throw UpdateFailure("Downloaded APK size differs from GitHub release metadata.")
                var total = 0L
                BufferedInputStream(connection.inputStream).use { input ->
                    FileOutputStream(destination, false).use { output ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > expectedBytes || total > MAX_APK_BYTES) throw UpdateFailure("Downloaded APK exceeds its declared size or safety limit.")
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                        }
                        output.fd.sync()
                    }
                }
                if (total != expectedBytes) throw UpdateFailure("Downloaded APK is incomplete.")
                return
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun openHttps(url: URL): HttpURLConnection {
        if (!url.protocol.equals("https", ignoreCase = true) || url.userInfo != null || (url.port != -1 && url.port != 443)) {
            throw UpdateFailure("Only standard HTTPS release URLs are allowed.")
        }
        return (url.openConnection() as? HttpURLConnection)?.apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", "WonderShield-Android-Updater")
            setRequestProperty("Accept", "application/vnd.github+json")
        } ?: throw UpdateFailure("Could not open a secure GitHub connection.")
    }

    private fun validateInitialAssetUrl(urlText: String) {
        val uri = runCatching { URI(urlText) }.getOrNull()
            ?: throw UpdateFailure("Latest release has an invalid APK URL.")
        if (uri.scheme != "https" || uri.host != "github.com" || uri.userInfo != null ||
            (uri.port != -1 && uri.port != 443) || !uri.path.orEmpty().startsWith("/tuckerlowson-del/Wonder-Shield/releases/download/")) {
            throw UpdateFailure("Latest release APK URL is not an expected GitHub release download.")
        }
    }

    private fun validateDownloadUrl(url: URL) {
        if (!url.protocol.equals("https", ignoreCase = true) || url.userInfo != null ||
            (url.port != -1 && url.port != 443) || url.host.lowercase(Locale.ROOT) !in redirectHosts) {
            throw UpdateFailure("GitHub redirected the APK to an untrusted download host.")
        }
    }

    private fun parseDigest(value: String?): String? {
        if (value == null) return null
        val match = Regex("^sha256:([0-9a-fA-F]{64})$").matchEntire(value)
            ?: throw UpdateFailure("GitHub release uses an unsupported or invalid asset checksum.")
        return match.groupValues[1].lowercase(Locale.ROOT)
    }

    private fun validateApk(context: Context, apk: File, update: ReleaseUpdate) {
        val pm = context.packageManager
        val archive = archivePackageInfo(pm, apk.absolutePath)
            ?: throw UpdateFailure("Downloaded file is not a readable Android APK.")
        if (archive.packageName != PRODUCTION_PACKAGE_ID) throw UpdateFailure("Downloaded APK has the wrong package ID.")
        val apkVersion = packageVersionCode(archive)
        if (apkVersion != update.versionCode) throw UpdateFailure("Downloaded APK version does not match the GitHub release asset.")
        val installed = installedPackageInfo(pm, context.packageName)
        val installedSigners = signingCertificates(installed)
        val updateSigners = signingCertificates(archive)
        if (installedSigners.isEmpty() || updateSigners.isEmpty() || installedSigners != updateSigners) {
            throw UpdateFailure("Downloaded APK signer does not match the installed production app.")
        }
        if (apkVersion <= packageVersionCode(installed)) throw UpdateFailure("Downloaded APK is not newer than the installed production app.")
    }

    @Suppress("DEPRECATION")
    private fun archivePackageInfo(pm: PackageManager, path: String): PackageInfo? =
        if (Build.VERSION.SDK_INT >= 28) pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNING_CERTIFICATES)
        else pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNATURES)

    @Suppress("DEPRECATION")
    private fun installedPackageInfo(pm: PackageManager, packageName: String): PackageInfo =
        if (Build.VERSION.SDK_INT >= 28) pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        else pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)

    @Suppress("DEPRECATION")
    private fun packageVersionCode(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()

    @Suppress("DEPRECATION")
    private fun signingCertificates(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        return signatures?.map { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).toHex()
        }?.toSet() ?: emptySet()
    }

    private fun ByteArray.toHex(): String = joinToString("") { byte -> "%02x".format(byte) }

    private class UpdateFailure(message: String) : Exception(message)
}

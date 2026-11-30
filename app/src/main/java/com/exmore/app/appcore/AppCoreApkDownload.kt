package com.exmore.app.appcore

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.HttpsURLConnection

/** Installer is opened only after independent archive and installed-certificate checks. */
object AppCoreApkDownload {
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    fun download(context: Context, r: AppCorePolicyV2.Release, cancelled: AtomicBoolean,
        progress: (Long, Long, Long) -> Unit): File {
        val directory = File(context.cacheDir, "verified-updates").apply { mkdirs() }
        val file = File(directory, "${r.sha256}.apk")
        val partial = File(directory, "${r.sha256}.part")
        try {
            require(directory.usableSpace >= r.bytes + 10L * 1024 * 1024) { "Insufficient storage" }
            // GitHub release downloads redirect to its signed asset CDN. Never forward credentials.
            var url = URL(r.url)
            var connection: HttpsURLConnection? = null
            for (hop in 0..5) {
                require(url.protocol == "https" && url.userInfo == null && url.port in setOf(-1, 443))
                require(url.host in setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com"))
                val c = url.openConnection() as HttpsURLConnection
                c.connectTimeout = 15000; c.readTimeout = 15000; c.instanceFollowRedirects = false
                if (c.responseCode in setOf(301, 302, 303, 307, 308)) {
                    val location = c.getHeaderField("Location"); c.disconnect()
                    require(location != null && hop < 5); url = URL(url, location)
                } else { connection = c; break }
            }
            val c = checkNotNull(connection)
            try {
                check(c.responseCode == 200)
                require(c.contentLengthLong == -1L || c.contentLengthLong == r.bytes)
                var count = 0L; val started = android.os.SystemClock.elapsedRealtime()
                c.inputStream.use { input -> partial.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        check(!cancelled.get()) { "Download cancelled" }
                        val n = input.read(buffer); if (n < 0) break
                        count += n; require(count <= r.bytes)
                        out.write(buffer, 0, n)
                        progress(count, r.bytes, android.os.SystemClock.elapsedRealtime() - started)
                    }
                    out.fd.sync()
                } }
                require(count == r.bytes)
            } finally { c.disconnect() }
            check(!cancelled.get())
            val md = MessageDigest.getInstance("SHA-256")
            partial.inputStream().use { input -> val b = ByteArray(65536); while (true) { val n = input.read(b); if (n < 0) break; md.update(b, 0, n) } }
            require(md.digest().joinToString("") { "%02x".format(it) } == r.sha256) { "Invalid file checksum" }
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
            @Suppress("DEPRECATION")
            val archive = requireNotNull(pm.getPackageArchiveInfo(partial.path, flags))
            @Suppress("DEPRECATION")
            val installed = pm.getPackageInfo(context.packageName, flags)
            require(archive.packageName == "com.exmore.app" && archive.packageName == installed.packageName)
            @Suppress("DEPRECATION")
            val code = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
            require(code == r.code.toLong() && code > com.exmore.app.BuildConfig.VERSION_CODE)
            @Suppress("DEPRECATION")
            fun signatures(p: android.content.pm.PackageInfo) = if (Build.VERSION.SDK_INT >= 28)
                p.signingInfo?.apkContentsSigners else p.signatures
            val original = signatures(installed)?.map { digest(it.toByteArray()) }?.toSet().orEmpty()
            val candidate = signatures(archive)?.map { digest(it.toByteArray()) }?.toSet().orEmpty()
            require(original.isNotEmpty() && candidate == original && candidate == setOf(r.signerSha256)) { "Incompatible signing certificate" }
            check(!cancelled.get())
            check(partial.renameTo(file)); return file
        } catch (e: Exception) { partial.delete(); throw e }
    }
}

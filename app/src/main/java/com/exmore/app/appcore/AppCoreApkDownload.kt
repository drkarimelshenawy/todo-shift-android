package com.exmore.app.appcore

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.HttpsURLConnection

/** Bounded, restart-safe download. A transport interruption preserves only identity-bound partials. */
object AppCoreApkDownload {
    internal var connectionFactory: (URL)->HttpsURLConnection = { it.openConnection() as HttpsURLConnection }
    enum class Phase { CONNECTING, DOWNLOADING, DOWNLOADED, HASH, COMPATIBILITY, READY }
    class Control {
        val cancelled = AtomicBoolean(false)
        @Volatile var connection: HttpsURLConnection? = null
        fun cancel() { cancelled.set(true); connection?.disconnect() }
        fun check() { if (cancelled.get()) throw CancellationException() }
    }
    private fun directory(c: Context) = File(c.cacheDir, "verified-updates").apply { check(mkdirs() || isDirectory) }
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private fun hash(file: File, control: Control): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input -> val b = ByteArray(65536); while (true) { control.check(); val n = input.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
    fun verify(context: Context, file: File, r: AppCorePolicyV2.Release, control: Control, phase: (Phase) -> Unit) {
        control.check(); require(file.length() == r.bytes)
        phase(Phase.HASH); require(hash(file, control) == r.sha256) { "Checksum mismatch" }
        control.check(); phase(Phase.COMPATIBILITY)
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        @Suppress("DEPRECATION")
        val archive = requireNotNull(pm.getPackageArchiveInfo(file.path, flags))
        @Suppress("DEPRECATION")
        val installed = pm.getPackageInfo(context.packageName, flags)
        require(archive.packageName == "com.exmore.app" && archive.packageName == installed.packageName)
        @Suppress("DEPRECATION")
        val code = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
        require(code == r.code.toLong() && code > com.exmore.app.BuildConfig.VERSION_CODE)
        @Suppress("DEPRECATION")
        fun signatures(p: android.content.pm.PackageInfo) = if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.apkContentsSigners else p.signatures
        val original = signatures(installed)?.map { digest(it.toByteArray()) }?.toSet().orEmpty()
        val candidate = signatures(archive)?.map { digest(it.toByteArray()) }?.toSet().orEmpty()
        require(original.isNotEmpty() && candidate == original && candidate == setOf(r.signerSha256)) { "Signing certificate mismatch" }
        control.check()
    }
    private fun connect(r: AppCorePolicyV2.Release, offset: Long, etag: String?, control: Control): HttpsURLConnection {
        var url = URL(r.url)
        for (hop in 0..5) {
            control.check()
            require(url.protocol == "https" && url.userInfo == null && url.port in setOf(-1, 443))
            require(url.host in setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com"))
            val c = connectionFactory(url)
            control.connection = c
            c.connectTimeout = 15000; c.readTimeout = 15000; c.instanceFollowRedirects = false
            c.setRequestProperty("Accept-Encoding", "identity")
            if (offset > 0 && etag != null) { c.setRequestProperty("Range", "bytes=$offset-"); c.setRequestProperty("If-Range", etag) }
            try {
                control.check()
                if (c.responseCode !in setOf(301,302,303,307,308)) return c
                val location = requireNotNull(c.getHeaderField("Location")); require(hop < 5)
                url = URL(url, location)
            } catch (e: Exception) { c.disconnect(); throw e }
            c.disconnect()
        }
        error("Too many redirects")
    }
    fun download(context: Context, r: AppCorePolicyV2.Release, control: Control,
        phase: (Phase) -> Unit, progress: (Long, Long, Long, Long) -> Unit): File {
        val directory = directory(context)
        val file = File(directory, "${r.sha256}.apk")
        val partial = File(directory, "${r.sha256}.part")
        val metadata = AtomicFile(File(directory, "${r.sha256}.resume"))
        // Only stale temporary update files in this dedicated cache are eligible for cleanup.
        directory.listFiles()?.filter { it.name.matches(Regex("[a-f0-9]{64}\\.(part|resume|resume\\.bak|apk)")) &&
            !it.name.startsWith(r.sha256) && System.currentTimeMillis() - it.lastModified() > 7 * 86400000L }?.forEach { it.delete() }
        var identity = runCatching { metadata.openRead().use { JSONObject(it.bufferedReader().readText()) } }.getOrNull()
        val storedETag = identity?.optString("etag")
        val resumable = identity?.optString("sha256") == r.sha256 && identity.optString("url") == r.url &&
            identity.optLong("bytes") == r.bytes && ResumeProtocol.strongETag(storedETag) && partial.length() in 1 until r.bytes
        if (!resumable) { partial.delete(); metadata.delete(); identity = null }
        try {
            if (file.exists()) {
                try { verify(context,file,r,control,phase); phase(Phase.READY); return file }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { file.delete() }
            }
            val offset = if (resumable) partial.length() else 0
            require(directory.usableSpace >= r.bytes - offset + 10L * 1024 * 1024) { "Insufficient storage" }
            phase(Phase.CONNECTING)
            val c = connect(r,offset,identity?.optString("etag"),control)
            try {
                val status = c.responseCode
                require(status == 200 || status == 206) { "Download HTTP error" }
                val append = status == 206
                if (append) {
                    require(resumable && c.getHeaderField("ETag") == storedETag &&
                        ResumeProtocol.validRange(c.getHeaderField("Content-Range"), offset, r.bytes, c.contentLengthLong)) { "Remote file changed" }
                } else require(c.contentLengthLong == -1L || c.contentLengthLong == r.bytes)
                require(c.contentEncoding == null || c.contentEncoding.equals("identity",true))
                val etag = c.getHeaderField("ETag")
                if (ResumeProtocol.strongETag(etag)) {
                    val value = JSONObject().put("sha256",r.sha256).put("url",r.url).put("bytes",r.bytes).put("etag",etag)
                    val stream = metadata.startWrite()
                    try { stream.write(value.toString().toByteArray()); metadata.finishWrite(stream) }
                    catch(e: Exception) { metadata.failWrite(stream); throw e }
                } else metadata.delete()
                var count = if (append) offset else 0L
                val initial = count; val started = android.os.SystemClock.elapsedRealtime()
                var lastEvent = 0L
                phase(Phase.DOWNLOADING); progress(count,r.bytes,0,initial)
                c.inputStream.use { input -> FileOutputStream(partial,append).use { out ->
                    val b = ByteArray(65536)
                    while (true) {
                        control.check(); val n = input.read(b); if(n < 0) break
                        require(count + n <= r.bytes); out.write(b,0,n); count += n
                        val elapsed = android.os.SystemClock.elapsedRealtime() - started
                        if (elapsed - lastEvent >= 150 || count == r.bytes) { progress(count,r.bytes,elapsed,initial); lastEvent=elapsed }
                    }
                    out.fd.sync()
                } }
                if(count != r.bytes) throw IOException("Incomplete transfer")
            } finally { c.disconnect(); control.connection = null }
            control.check(); phase(Phase.DOWNLOADED)
            verify(context,partial,r,control,phase)
            check(partial.renameTo(file)); metadata.delete(); phase(Phase.READY); return file
        } catch (e: Exception) {
            // Invalid identity/hash/range is never resumable. Transient IO/cancellation may retain a strong-ETag partial.
            if ((e !is IOException && e !is CancellationException && !control.cancelled.get()) || !metadata.baseFile.exists()) {
                partial.delete(); metadata.delete()
            }
            if (control.cancelled.get()) throw CancellationException()
            throw e
        } finally { control.connection?.disconnect(); control.connection = null }
    }
}

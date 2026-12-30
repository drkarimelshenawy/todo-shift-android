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
    @Volatile internal var connectionFactory: (URL)->HttpsURLConnection = { it.openConnection() as HttpsURLConnection }
    enum class Phase { CONNECTING, DOWNLOADING, DOWNLOADED, HASH, COMPATIBILITY, READY }
    class Control {
        val cancelled = AtomicBoolean(false)
        @Volatile var connection: HttpsURLConnection? = null
        fun cancel() { cancelled.set(true); connection?.disconnect() }
        fun check() { if (cancelled.get()) throw CancellationException() }
    }
    private fun directory(c: Context) = File(c.filesDir, "verified-updates").apply { check(mkdirs() || isDirectory) }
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
            if (offset > 0) {
                c.setRequestProperty("Range", "bytes=$offset-")
                if (ResumeProtocol.strongETag(etag)) c.setRequestProperty("If-Range", etag)
            }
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
    private fun matchesIdentity(identity: JSONObject?, r: AppCorePolicyV2.Release): Boolean =
        identity != null && identity.optString("sha256") == r.sha256 && identity.optString("url") == r.url &&
            identity.optLong("bytes") == r.bytes

    /** Never expose a partial as installable. Byte count is from disk, not a cached UI value. */
    internal fun retainedBytes(context: Context, r: AppCorePolicyV2.Release): Long {
        val dir = directory(context)
        val identity = runCatching { AtomicFile(File(dir, "${r.sha256}.resume")).openRead().use {
            JSONObject(it.bufferedReader().readText())
        } }.getOrNull()
        val part = File(dir, "${r.sha256}.part")
        return if (matchesIdentity(identity,r) && part.length() in 1..r.bytes) part.length() else 0L
    }

    internal fun completedFile(context: Context, r: AppCorePolicyV2.Release) =
        File(directory(context), "${r.sha256}.apk")

    // Serialize writes even when a user pauses and immediately requests the same release again.
    @Synchronized fun download(context: Context, r: AppCorePolicyV2.Release, control: Control,
        phase: (Phase) -> Unit, progress: (Long, Long, Long, Long) -> Unit): File {
        control.check()
        require(r.sha256.matches(Regex("[a-f0-9]{64}")) && r.bytes in 1..104857600L)
        val directory = directory(context)
        val file = completedFile(context,r)
        val partial = File(directory, "${r.sha256}.part")
        val metadata = AtomicFile(File(directory, "${r.sha256}.resume"))
        // Only stale files in the dedicated durable update directory are eligible for cleanup.
        directory.listFiles()?.filter { it.name.matches(Regex("[a-f0-9]{64}\\.(part|resume|resume\\.bak|apk)")) &&
            !it.name.startsWith(r.sha256) && System.currentTimeMillis() - it.lastModified() > 7 * 86400000L }?.forEach { it.delete() }
        val identity = runCatching { metadata.openRead().use { JSONObject(it.bufferedReader().readText()) } }.getOrNull()
        val storedETag = identity?.optString("etag")?.takeIf(ResumeProtocol::strongETag)
        val resumable = matchesIdentity(identity,r) && partial.length() in 1..r.bytes
        if (!resumable) { partial.delete(); metadata.delete() }
        try {
            if (file.exists()) {
                try { verify(context,file,r,control,phase); phase(Phase.READY); return file }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { file.delete() }
            }
            // A process may have stopped after EOF but before hash/signature verification.
            // Full partials are verified locally, not downloaded again.
            val offset = if (resumable) partial.length() else 0L
            if (offset != r.bytes) {
                require(directory.usableSpace >= r.bytes - offset + 10L * 1024 * 1024) { "Insufficient storage" }
                phase(Phase.CONNECTING)
                val c = connect(r,offset,storedETag,control)
                try {
                    val status = c.responseCode
                    control.check()
                    if(status == 408 || status == 429 || status == 403 || status in 500..599)
                        throw IOException("Temporary download HTTP $status")
                    require(status == 200 || status == 206) { "Download HTTP error $status" }
                    val append = status == 206
                    val etag = c.getHeaderField("ETag")?.takeIf(ResumeProtocol::strongETag)
                    if (append) {
                        require(resumable && (storedETag == null || etag == storedETag) &&
                            ResumeProtocol.validRange(c.getHeaderField("Content-Range"), offset, r.bytes, c.contentLengthLong)) { "Remote file changed" }
                    } else require(c.contentLengthLong == -1L || c.contentLengthLong == r.bytes)
                    require(c.contentEncoding == null || c.contentEncoding.equals("identity",true))
                    val responseEnd = if (append) requireNotNull(c.getHeaderField("Content-Range")).substringAfter('-').substringBefore('/').toLong() + 1 else r.bytes
                    // A full response to Range must replace, never append, the old representation.
                    // Truncate before persisting its identity so a process death can't pair old bytes with new metadata.
                    if (!append) {
                        metadata.delete()
                        FileOutputStream(partial,false).use { it.fd.sync() }
                    }
                    // Even without an HTTP validator, the exact range and pinned SHA-256/size
                    // are mandatory; no partial (or checksum mismatch) can pass APK verification.
                    val value = JSONObject().put("sha256",r.sha256).put("url",r.url).put("bytes",r.bytes).put("etag",etag ?: "")
                    val stream = metadata.startWrite()
                    try { stream.write(value.toString().toByteArray()); metadata.finishWrite(stream) }
                    catch(e: Exception) { metadata.failWrite(stream); throw e }
                    var count = if (append) offset else 0L
                    val initial = count; val started = android.os.SystemClock.elapsedRealtime()
                    var lastEvent = 0L
                    phase(Phase.DOWNLOADING); progress(count,r.bytes,0,initial)
                    c.inputStream.use { input -> FileOutputStream(partial,append).use { out ->
                        try {
                            val b = ByteArray(65536)
                            while (true) {
                                control.check(); val n = input.read(b); if(n < 0) break
                                require(count + n <= responseEnd); out.write(b,0,n); count += n
                                val elapsed = android.os.SystemClock.elapsedRealtime() - started
                                if (elapsed - lastEvent >= 150 || count == r.bytes) { progress(count,r.bytes,elapsed,initial); lastEvent=elapsed }
                            }
                        } finally { out.fd.sync() }
                    } }
                    if(count != r.bytes) throw IOException("Incomplete transfer")
                } finally { c.disconnect(); control.connection = null }
            } else progress(offset,r.bytes,0,offset)
            control.check(); phase(Phase.DOWNLOADED)
            verify(context,partial,r,control,phase)
            check(partial.renameTo(file)); metadata.delete(); phase(Phase.READY); return file
        } catch (e: Exception) {
            // Permanent representation/identity/hash errors cannot be resumed. Network failure or a
            // deliberate pause preserve pinned partials for the next worker, including weak/no ETag.
            if ((e !is IOException && e !is CancellationException && !control.cancelled.get()) || !metadata.baseFile.exists()) {
                partial.delete(); metadata.delete()
            }
            if (control.cancelled.get()) throw CancellationException()
            throw e
        } finally { control.connection?.disconnect(); control.connection = null }
    }
}

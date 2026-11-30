package com.exmore.app.appcore

import com.exmore.app.backup.Neo4BackupFormat
import org.junit.Assert.*
import org.junit.Test
import org.junit.After
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class AppCoreApkDownloadTest {
    private val bytes=ByteArray(1000) { (it%251).toByte() }
    private fun release()=AppCorePolicyV2.Release(84,"4.4.5","https://github.com/drkarimelshenawy/todo-shift-android/releases/download/v4.4.5/ExMore.apk",bytes.size.toLong(),Neo4BackupFormat.sha256(bytes),"a".repeat(64),"","","",false)
    private class Response(private val body: ByteArray,private val status: Int,private val headers: Map<String,String>): HttpsURLConnection(URL("https://github.com/test")) {
        var disconnected=false
        override fun connect()=Unit
        override fun disconnect() { disconnected=true }
        override fun usingProxy()=false
        override fun getResponseCode()=status
        override fun getHeaderField(name: String)=headers.entries.firstOrNull {it.key.equals(name,true)}?.value
        override fun getContentLengthLong()=body.size.toLong()
        override fun getInputStream()=body.inputStream()
        override fun getCipherSuite()="TLS_AES_128_GCM_SHA256"
        override fun getLocalCertificates(): Array<java.security.cert.Certificate>?=null
        override fun getServerCertificates(): Array<java.security.cert.Certificate> = emptyArray()
    }
    @After fun restoreTransport() { AppCoreApkDownload.connectionFactory={it.openConnection() as HttpsURLConnection} }
    private fun partial(): File {
        val r=release();val dir=File(RuntimeEnvironment.getApplication().cacheDir,"verified-updates").apply {mkdirs()}
        File(dir,"${r.sha256}.resume").writeText(JSONObject().put("sha256",r.sha256).put("url",r.url).put("bytes",r.bytes).put("etag","\"v1\"").toString())
        return File(dir,"${r.sha256}.part").apply {writeBytes(bytes.copyOfRange(0,100))}
    }
    @Test fun resumesOnlyExactRangesAndVerifiesBeforeInstaller() {
        partial();val response=Response(bytes.copyOfRange(100,1000),206,mapOf("ETag" to "\"v1\"","Content-Range" to "bytes 100-999/1000"))
        AppCoreApkDownload.connectionFactory={response}
        val progress=mutableListOf<Long>();val phases=mutableListOf<AppCoreApkDownload.Phase>()
        // Fixture is deliberately not an APK: it must pass transfer/hash, then fail package validation.
        assertTrue(runCatching {AppCoreApkDownload.download(RuntimeEnvironment.getApplication(),release(),AppCoreApkDownload.Control(),{phases+=it}) {count,_,_,_->progress+=count}}.isFailure)
        assertEquals("bytes=100-",response.getRequestProperty("Range"));assertEquals("\"v1\"",response.getRequestProperty("If-Range"))
        assertEquals(100L,progress.first());assertEquals(1000L,progress.last())
        assertTrue(phases.contains(AppCoreApkDownload.Phase.COMPATIBILITY));assertFalse(phases.contains(AppCoreApkDownload.Phase.READY))
        assertTrue(response.disconnected)
    }
    @Test fun ignoredRangeSafelyRestartsInsteadOfAppending() {
        partial();val response=Response(bytes,200,mapOf("ETag" to "\"v1\""));AppCoreApkDownload.connectionFactory={response}
        val phases=mutableListOf<AppCoreApkDownload.Phase>();val progress=mutableListOf<Long>()
        assertTrue(runCatching {AppCoreApkDownload.download(RuntimeEnvironment.getApplication(),release(),AppCoreApkDownload.Control(),{phases+=it}) {count,_,_,_->progress+=count}}.isFailure)
        assertEquals(0L,progress.first());assertTrue(phases.contains(AppCoreApkDownload.Phase.COMPATIBILITY))
    }
    @Test fun changedETagRejectsPartialAndCleansIt() {
        val file=partial();AppCoreApkDownload.connectionFactory={Response(bytes.copyOfRange(100,1000),206,mapOf("ETag" to "\"changed\"","Content-Range" to "bytes 100-999/1000"))}
        assertTrue(runCatching {AppCoreApkDownload.download(RuntimeEnvironment.getApplication(),release(),AppCoreApkDownload.Control(),{}) {_,_,_,_->}}.isFailure)
        assertFalse(file.exists())
    }
    @Test fun cancellationClosesConnectionAndNeverReportsReady() {
        val response=Response(bytes,200,emptyMap());AppCoreApkDownload.connectionFactory={response}
        val control=AppCoreApkDownload.Control();val phases=mutableListOf<AppCoreApkDownload.Phase>()
        val result=runCatching {AppCoreApkDownload.download(RuntimeEnvironment.getApplication(),release(),control,{phases+=it}) {_,_,_,_->control.cancel()}}
        assertTrue(result.exceptionOrNull() is java.util.concurrent.CancellationException)
        assertTrue(response.disconnected);assertFalse(phases.contains(AppCoreApkDownload.Phase.READY))
    }
}

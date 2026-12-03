package com.exmore.app.cloud

import org.json.JSONObject
import java.io.File
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/** User OAuth access only, in memory. This client has no developer backend or service account. */
interface SyncTransport {
    fun listSync(): List<DriveFiles.Entry>
    fun uploadSync(file: File): String
    fun download(entry: DriveFiles.Entry,target: File)
    fun delete(entry: DriveFiles.Entry)
}
class DriveFiles(private val token: String): SyncTransport {
    data class Entry(val id: String, val name: String, val size: Long, val created: String, val sha256: String)
    private fun request(path: String, method: String = "GET", body: ByteArray? = null, type: String = "application/json"): ByteArray {
        val c = URL("https://www.googleapis.com/$path").openConnection() as HttpsURLConnection
        try {
            c.requestMethod = method; c.connectTimeout = 15000; c.readTimeout = 60000; c.instanceFollowRedirects = false
            c.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", type); c.setFixedLengthStreamingMode(body.size); c.outputStream.use { it.write(body) } }
            check(c.responseCode in 200..299) { "Drive request failed" }
            return c.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(65536)
                while (true) { val n = input.read(buffer); if (n < 0) break; require(out.size().toLong() + n <= 110L * 1024 * 1024); out.write(buffer, 0, n) }
                out.toByteArray()
            }
        } finally { c.disconnect() }
    }
    fun list(): List<Entry> = listFormat("exmore-encrypted-v1")
    override fun listSync(): List<Entry> = listFormat("exmore-sync-v1")
    internal fun listVaultSync():List<Entry> = listFormat("exmore-vault-sync-v1")
    internal fun uploadVaultSync(file:File):String = uploadFormat(file,"exmore-vault-sync-v1")
    private fun listFormat(format: String): List<Entry> {
        val result = mutableListOf<Entry>(); var page = ""
        val seenPages=mutableSetOf<String>(); var pages=0
        do {
            require(++pages<=1000 && seenPages.add(page)) { "Invalid Drive pagination" }
            val payload = request("drive/v3/files?spaces=appDataFolder&q=trashed%3Dfalse&fields=nextPageToken,files(id,name,size,createdTime,appProperties)&pageSize=100" +
                if (page.isBlank()) "" else "&pageToken=" + java.net.URLEncoder.encode(page, "UTF-8"))
            val json = JSONObject(String(payload, Charsets.UTF_8)); val entries = json.getJSONArray("files")
            for (i in 0 until entries.length()) {
                val f = entries.getJSONObject(i); val props = f.optJSONObject("appProperties") ?: continue
                if (props.optString("format") != format) continue
                result += Entry(f.getString("id"), f.getString("name"), f.optString("size", "0").toLongOrNull() ?: continue, f.optString("createdTime"), props.optString("sha256"))
            }
            page = json.optString("nextPageToken")
            require(result.size <= 10000)
        } while (page.isNotBlank())
        return result.sortedByDescending { it.created }
    }
    private fun id(id: String): String { require(id.matches(Regex("[A-Za-z0-9_-]{1,256}"))); return id }
    private fun digest(md: MessageDigest)=md.digest().joinToString("") { "%02x".format(it) }
    private fun hash(file: File): String {
        val md=MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input -> val b=ByteArray(65536);while(true) { val n=input.read(b);if(n<0)break;md.update(b,0,n) } }
        return digest(md)
    }
    fun upload(file: File): String = uploadFormat(file,"exmore-encrypted-v1")
    override fun uploadSync(file: File): String = uploadFormat(file,"exmore-sync-v1")
    private fun uploadFormat(file: File, format: String): String {
        require(file.length() in 8..104857600)
        val header=ByteArray(8);file.inputStream().use { require(it.read(header)==8) }
        require(String(header,Charsets.US_ASCII)=="TDSB44E1")
        val hash = hash(file); val boundary = "exmore-" + java.util.UUID.randomUUID()
        val metadata = JSONObject().put("name", file.name).put("parents", org.json.JSONArray().put("appDataFolder"))
            .put("appProperties", JSONObject().put("format", format).put("sha256", hash))
        val prefix = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metadata\r\n--$boundary\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray()
        val suffix="\r\n--$boundary--\r\n".toByteArray()
        val connection=URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id").openConnection() as HttpsURLConnection
        val response=try {
            connection.requestMethod="POST";connection.connectTimeout=15000;connection.readTimeout=60000;connection.instanceFollowRedirects=false
            connection.setRequestProperty("Authorization","Bearer $token")
            connection.setRequestProperty("Content-Type","multipart/related; boundary=$boundary")
            connection.doOutput=true;connection.setFixedLengthStreamingMode(prefix.size+file.length()+suffix.size)
            connection.outputStream.use { output -> output.write(prefix);file.inputStream().use { it.copyTo(output,65536) };output.write(suffix) }
            check(connection.responseCode in 200..299)
            connection.inputStream.use { input -> val b=ByteArray(4097);val out=java.io.ByteArrayOutputStream();while(true){val n=input.read(b);if(n<0)break;require(out.size()+n<=4096);out.write(b,0,n)};out.toByteArray() }
        } finally {connection.disconnect()}
        val remoteId = JSONObject(String(response, Charsets.UTF_8)).getString("id")
        // Verify actual downloaded ciphertext, not metadata echoed back by Drive.
        verifyRemote(remoteId,file.length(),hash,null)
        return remoteId
    }
    override fun download(entry: Entry, target: File) {
        require(entry.size in 1..104857600 && entry.sha256.matches(Regex("[a-f0-9]{64}")))
        require(!target.exists())
        try { verifyRemote(entry.id,entry.size,entry.sha256,target) } catch(e: Exception) { target.delete();throw e }
    }
    private fun verifyRemote(remoteId: String,size: Long,sha256: String,target: File?) {
        val c=URL("https://www.googleapis.com/drive/v3/files/${id(remoteId)}?alt=media").openConnection() as HttpsURLConnection
        try {
            c.connectTimeout=15000;c.readTimeout=60000;c.instanceFollowRedirects=false;c.setRequestProperty("Authorization","Bearer $token")
            require(c.responseCode==200 && (c.contentLengthLong == -1L || c.contentLengthLong==size))
            val output=target?.outputStream();val md=MessageDigest.getInstance("SHA-256");var count=0L
            try {
                c.inputStream.use { input -> val b=ByteArray(65536);while(true){val n=input.read(b);if(n<0)break;count+=n;require(count<=size);md.update(b,0,n);output?.write(b,0,n)} }
                require(count==size && digest(md)==sha256);output?.fd?.sync()
            } finally {output?.close()}
        } finally {c.disconnect()}
    }
    override fun delete(entry: Entry) { request("drive/v3/files/${id(entry.id)}", "DELETE") }
}

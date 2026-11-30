package com.exmore.app.cloud

import org.json.JSONObject
import java.io.File
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/** User OAuth access only, in memory. This client has no developer backend or service account. */
class DriveFiles(private val token: String) {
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
    fun listSync(): List<Entry> = listFormat("exmore-sync-v1")
    private fun listFormat(format: String): List<Entry> {
        val result = mutableListOf<Entry>(); var page = ""
        do {
            val payload = request("drive/v3/files?spaces=appDataFolder&q=trashed%3Dfalse&fields=nextPageToken,files(id,name,size,createdTime,appProperties)&pageSize=100" +
                if (page.isBlank()) "" else "&pageToken=" + java.net.URLEncoder.encode(page, "UTF-8"))
            val json = JSONObject(String(payload, Charsets.UTF_8)); val entries = json.getJSONArray("files")
            for (i in 0 until entries.length()) {
                val f = entries.getJSONObject(i); val props = f.optJSONObject("appProperties") ?: continue
                if (props.optString("format") != format) continue
                result += Entry(f.getString("id"), f.getString("name"), f.optString("size", "0").toLong(), f.optString("createdTime"), props.optString("sha256"))
            }
            page = json.optString("nextPageToken")
            require(result.size <= 10000)
        } while (page.isNotBlank())
        return result.sortedByDescending { it.created }
    }
    private fun id(id: String): String { require(id.matches(Regex("[A-Za-z0-9_-]{1,256}"))); return id }
    private fun hash(data: ByteArray) = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
    fun upload(file: File): String = uploadFormat(file,"exmore-encrypted-v1")
    fun uploadSync(file: File): String = uploadFormat(file,"exmore-sync-v1")
    private fun uploadFormat(file: File, format: String): String {
        val data = file.readBytes()
        require(data.size in 1..104857600)
        require(String(data.copyOfRange(0, minOf(8, data.size)), Charsets.US_ASCII) == "TDSB44E1")
        val hash = hash(data); val boundary = "exmore-" + java.util.UUID.randomUUID()
        val metadata = JSONObject().put("name", file.name).put("parents", org.json.JSONArray().put("appDataFolder"))
            .put("appProperties", JSONObject().put("format", format).put("sha256", hash))
        val prefix = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metadata\r\n--$boundary\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray()
        val response = request("upload/drive/v3/files?uploadType=multipart&fields=id", "POST", prefix + data + "\r\n--$boundary--\r\n".toByteArray(), "multipart/related; boundary=$boundary")
        val remoteId = JSONObject(String(response, Charsets.UTF_8)).getString("id")
        // Verify actual downloaded ciphertext, not metadata echoed back by Drive.
        require(hash(request("drive/v3/files/${id(remoteId)}?alt=media")) == hash)
        return remoteId
    }
    fun download(entry: Entry, target: File) {
        require(entry.size in 1..104857600 && entry.sha256.matches(Regex("[a-f0-9]{64}")))
        val data = request("drive/v3/files/${id(entry.id)}?alt=media")
        require(data.size.toLong() == entry.size && hash(data) == entry.sha256)
        target.outputStream().use { it.write(data); it.fd.sync() }
    }
    fun delete(entry: Entry) { request("drive/v3/files/${id(entry.id)}", "DELETE") }
}

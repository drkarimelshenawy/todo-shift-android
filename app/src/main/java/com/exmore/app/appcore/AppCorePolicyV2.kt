package com.exmore.app.appcore

import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Mirrors AppCore sdk/web/release-policy-v2.mjs. No cached policy can enforce an update. */
object AppCorePolicyV2 {
    data class Release(val code: Int, val version: String, val url: String, val bytes: Long,
        val sha256: String, val signerSha256: String, val title: String, val message: String,
        val notes: String, val required: Boolean)
    data class Resolution(val release: Release? = null, val legacyFallback: Boolean = false,
        val authoritative: Boolean = release != null || legacyFallback)
    internal fun decode(f: JSONObject, current: Int, now: Long = System.currentTimeMillis(), arabic: Boolean = false): Resolution {
        fun s(k: String) = f.optJSONObject(k)?.optString("stringValue", "") ?: ""
        fun n(k: String) = f.getJSONObject(k).getString("integerValue").toLong()
        require(n("schemaVersion") == 2L && s("projectId") == "exmore" && s("platform") == "android")
        require(s("channel") == "production" && s("state") == "published")
        val mode = s("mode")
        require(mode in setOf("optional", "required", "deadline", "scheduled"))
        val stopped = f.getJSONObject("stopped").getBoolean("booleanValue")
        val available = n("availableAt"); val mandatory = n("mandatoryAt"); val minimum = n("minimumVersion")
        val code = n("versionCode"); val bytes = n("size")
        require(available >= 0 && mandatory >= 0 && minimum >= 0 && minimum <= code)
        require(mode != "scheduled" || available > 0)
        require(mode != "deadline" || mandatory > available)
        require(code in 1..2100000000L && bytes in 1..104857600L)
        val hash = s("sha256"); val signer = s("signerSha256")
        require(hash.matches(Regex("[a-f0-9]{64}")) && signer.matches(Regex("[a-f0-9]{64}")))
        val url = s("url")
        val prefix = "https://github.com/drkarimelshenawy/todo-shift-android/releases/download/"
        val central = "https://github.com/drkarimelshenawy/AppCore/releases/download/appcore-exmore-$hash/signed.apk"
        require((url == central && bytes <= 90L * 1024 * 1024) ||
            (url.startsWith(prefix) && url.removePrefix(prefix).matches(Regex("[A-Za-z0-9._-]+/[A-Za-z0-9._-]+\\.apk")) &&
                url.removePrefix(prefix).split('/').none { it == "." || it == ".." }))
        val version = s("versionName")
        require(version.isNotBlank() && version.length <= 100 && version.none { it.isISOControl() })
        if (stopped || code <= current || available > now) return Resolution(authoritative = true)
        fun localized(ar: String, en: String) = s(if (arabic) ar else en).ifBlank { s(if (arabic) en else ar) }.take(10000)
        return Resolution(Release(code.toInt(), version, url, bytes, hash, signer,
            localized("titleAr", "titleEn"), localized("messageAr", "messageEn"), localized("notes", "notesEn"),
            mode == "required" || mode == "deadline" && now >= mandatory || current < minimum))
    }
    fun check(current: Int, arabic: Boolean = java.util.Locale.getDefault().language == "ar"): Resolution {
        val c = URL("https://firestore.googleapis.com/v1/projects/appcore-2026/databases/(default)/documents/simpleReleases/exmore_android_production").openConnection() as HttpsURLConnection
        return try {
            c.connectTimeout = 5000; c.readTimeout = 5000; c.instanceFollowRedirects = false
            if (c.responseCode == 404) Resolution(legacyFallback = true)
            else {
                check(c.responseCode == 200)
                val data = c.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(4096)
                    while (out.size() <= 65536) {
                        val count = input.read(buffer, 0, minOf(buffer.size, 65537 - out.size()))
                        if (count < 0) break
                        out.write(buffer, 0, count)
                    }
                    out.toByteArray()
                }
                require(data.size <= 65536)
                decode(JSONObject(String(data, Charsets.UTF_8)).getJSONObject("fields"), current,
                    arabic = arabic)
            }
        } catch (_: Exception) { Resolution() } finally { c.disconnect() }
    }
}

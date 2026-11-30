package com.exmore.app.appcore

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AppCorePolicyV2Test {
    private fun record(mode: String = "optional", stopped: Boolean = false, available: Long = 0, deadline: Long = 0): JSONObject {
        val f = JSONObject()
        mapOf("projectId" to "exmore", "platform" to "android", "channel" to "production", "state" to "published",
            "mode" to mode, "versionName" to "4.4.3", "url" to "https://github.com/drkarimelshenawy/todo-shift-android/releases/download/v4.4.3/ExMore.apk",
            "sha256" to "a".repeat(64), "signerSha256" to "b".repeat(64)).forEach { (k,v) -> f.put(k, JSONObject().put("stringValue", v)) }
        mapOf("schemaVersion" to 2L, "versionCode" to 82L, "size" to 1000L, "minimumVersion" to 0L,
            "availableAt" to available, "mandatoryAt" to deadline).forEach { (k,v) -> f.put(k, JSONObject().put("integerValue", v.toString())) }
        return f.put("stopped", JSONObject().put("booleanValue", stopped))
    }
    @Test fun optionalAndRequired() {
        assertFalse(AppCorePolicyV2.decode(record(),81,100).release!!.required)
        assertTrue(AppCorePolicyV2.decode(record("required"),81,100).release!!.required)
    }
    @Test fun deadlineAndSchedule() {
        assertFalse(AppCorePolicyV2.decode(record("deadline", deadline=200),81,100).release!!.required)
        assertTrue(AppCorePolicyV2.decode(record("deadline", deadline=200),81,200).release!!.required)
        assertNull(AppCorePolicyV2.decode(record("scheduled",available=200),81,100).release)
    }
    @Test fun stoppedAndFutureNeverFallback() {
        for (f in listOf(record(stopped=true),record(available=200))) {
            val r=AppCorePolicyV2.decode(f,81,100); assertNull(r.release); assertFalse(r.legacyFallback)
        }
    }
    @Test fun oldReleaseDoesNotUpdate() { assertNull(AppCorePolicyV2.decode(record(),82).release) }
    @Test fun foreignPackageAndSilentAndroidRejected() {
        assertTrue(runCatching { AppCorePolicyV2.decode(record("silent"),81) }.isFailure)
        val f=record().put("projectId",JSONObject().put("stringValue","sona3"))
        assertTrue(runCatching { AppCorePolicyV2.decode(f,81) }.isFailure)
    }
    @Test fun invalidAssetAndChecksumRejected() {
        for ((key,value) in listOf("url" to "https://evil.example/ExMore.apk", "sha256" to "invalid")) {
            val f=record().put(key,JSONObject().put("stringValue",value))
            assertTrue(runCatching { AppCorePolicyV2.decode(f,81) }.isFailure)
        }
    }
}

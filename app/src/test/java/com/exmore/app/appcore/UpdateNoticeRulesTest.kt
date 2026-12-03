package com.exmore.app.appcore

import org.junit.Assert.*
import org.junit.Test

class UpdateNoticeRulesTest {
    private val valid = mapOf("type" to "appcore_update_v2",
        "appcoreNotificationId" to "d9449710-77aa-4bf9-a13e-febea2bde389",
        "projectId" to "exmore", "platform" to "android",
        "channel" to "production", "versionCode" to "90")

    @Test fun acceptsNewPublishedBuildNumber() {
        assertEquals(90, UpdateNoticeRules.version(valid, 89))
        assertNull(UpdateNoticeRules.version(valid, 90))
        assertNull(UpdateNoticeRules.version(valid, 91))
    }
    @Test fun rejectsWrongScopeAndMalformedPayload() {
        for (key in valid.keys) assertNull(UpdateNoticeRules.version(valid - key, 89))
        for ((key, value) in listOf("type" to "normal", "projectId" to "sona3",
            "platform" to "web", "channel" to "pilot", "appcoreNotificationId" to "bad",
            "versionCode" to "090", "versionCode" to "-90", "versionCode" to "2147483648"))
            assertNull(UpdateNoticeRules.version(valid + (key to value), 89))
    }
    @Test fun requiresMatchingActiveProductionRelease() {
        assertTrue(UpdateNoticeRules.matches(90, 89, 90))
        assertFalse(UpdateNoticeRules.matches(90, 89, null))
        assertFalse(UpdateNoticeRules.matches(90, 89, 91))
        assertFalse(UpdateNoticeRules.matches(90, 90, 90))
    }
    @Test fun suppressesDuplicateAndOldBuilds() {
        assertTrue(UpdateNoticeRules.fresh(90, 89, 0))
        assertFalse(UpdateNoticeRules.fresh(90, 89, 90))
        assertFalse(UpdateNoticeRules.fresh(90, 89, 91))
        assertFalse(UpdateNoticeRules.fresh(90, 90, 0))
    }
}

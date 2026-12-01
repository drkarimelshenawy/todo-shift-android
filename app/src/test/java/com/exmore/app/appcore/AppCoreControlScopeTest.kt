package com.exmore.app.appcore

import org.junit.Assert.*
import org.junit.Test

class AppCoreControlScopeTest {
    @Test fun pilotControlPathsAndCachesAreSeparate() {
        assertTrue(AppCoreConfig.endpoint(true).endsWith("/api/v1/pilot/apps/exmore/android/config"))
        assertTrue(AppCoreConfig.endpoint(false).endsWith("/api/v1/apps/exmore/android/config?persistent=1"))
        assertNotEquals(AppCoreConfig.storageKey(true), AppCoreConfig.storageKey(false))
        assertTrue(AppCoreBulletin.endpoint(true).endsWith("/pilotBulletins/exmore"))
        assertTrue(AppCoreBulletin.endpoint(false).endsWith("/publicBulletins/exmore"))
        assertNotEquals(AppCoreBulletin.storageKey(true), AppCoreBulletin.storageKey(false))
    }

    @Test fun permanentProductionDecisionSurvivesLongOfflineAndPilotRejectsIt() {
        val v = org.json.JSONObject("""{"schemaVersion":1,"projectId":"exmore","platform":"android","revision":9,"expiresAt":0,"maintenance":true,"flags":{}}""")
        assertTrue(AppCoreConfig.valid(v, true, 10L * 365 * 86400000L))
        assertFalse(AppCoreConfig.valid(v, false, 1000L))
        assertFalse(AppCoreConfig.sameRevisionContent(v, org.json.JSONObject(v.toString()).put("maintenance", false)))
        assertTrue(AppCoreConfig.sameRevisionContent(v, org.json.JSONObject(v.toString()).put("revision", 10)))
        assertFalse(AppCoreConfig.valid(org.json.JSONObject(v.toString()).put("projectId", "altabloh"), true, 1000L))
    }
}

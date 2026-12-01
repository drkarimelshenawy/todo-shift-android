package com.exmore.app

import android.content.Context
import com.exmore.app.appcore.AppCoreReleaseClient
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class OfficialIdentityMigrationTest {
    @Test
    fun runtimeIdentityAndReleaseSequenceAreOfficial() {
        val context: Context = RuntimeEnvironment.getApplication()
        assertEquals("com.exmore.app", context.packageName)
        assertEquals("com.exmore.app", BuildConfig.APPLICATION_ID)
        // The candidate manifest is the release source of truth; do not pin a historical build.
        val candidate = sequenceOf(java.io.File("tools/PREMIUM_CANDIDATE.json"), java.io.File("../tools/PREMIUM_CANDIDATE.json"))
            .firstOrNull { it.isFile } ?: error("Candidate release manifest missing")
        val identity = org.json.JSONObject(candidate.readText())
        assertEquals("com.exmore.app", identity.getString("applicationId"))
        assertEquals(identity.getInt("versionCode"), BuildConfig.VERSION_CODE)
        assertEquals(identity.getString("versionName"), BuildConfig.VERSION_NAME)
        org.junit.Assert.assertTrue("Release sequence must not precede official identity migration", BuildConfig.VERSION_CODE >= 81)
    }

    @Test
    fun appCoreUsesStableExMoreProjectIdentity() {
        assertEquals("exmore", AppCoreReleaseClient.PROJECT_ID)
    }
}

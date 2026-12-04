package com.exmore.app.appcore

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ExMoreFirstNotificationPromptTest {
    @Test fun newInstallPromptsOnceAndUpgradeKeepsPermissionPromptHistory() {
        val context=RuntimeEnvironment.getApplication()
        val p=context.getSharedPreferences("appcore_notifications_v2",0)
        p.edit().clear().commit()
        assertTrue(AppCoreNotifications.firstPromptNeeded(context))
        assertTrue(AppCoreNotifications.markFirstPromptHandled(context))
        assertFalse(AppCoreNotifications.firstPromptNeeded(context))
        p.edit().clear().putBoolean("enabled",false).commit()
        assertFalse(AppCoreNotifications.firstPromptNeeded(context))
        p.edit().clear().putBoolean("enabled",true).commit()
        assertFalse(AppCoreNotifications.firstPromptNeeded(context))
    }
}

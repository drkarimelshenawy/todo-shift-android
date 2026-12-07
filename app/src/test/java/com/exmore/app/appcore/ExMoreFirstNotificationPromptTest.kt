package com.exmore.app.appcore

import android.Manifest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ExMoreFirstNotificationPromptTest {
    @Test fun oldAndroidDoesNotAskForARuntimePermission() {
        val context=RuntimeEnvironment.getApplication()
        assertFalse(AppCoreNotifications.firstPromptNeeded(context))
    }

    @Config(sdk = [33])
    @Test fun nativePromptOnlyOnceWhenRuntimePermissionIsMissing() {
        val context=RuntimeEnvironment.getApplication()
        val appShadow=shadowOf(context)
        val p=context.getSharedPreferences("appcore_notifications_v2",0)
        p.edit().clear().commit()
        appShadow.denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertTrue(AppCoreNotifications.firstPromptNeeded(context))
        assertTrue(AppCoreNotifications.markFirstPromptHandled(context))
        assertFalse(AppCoreNotifications.firstPromptNeeded(context))
        p.edit().clear().putBoolean("enabled",false).commit()
        assertFalse(AppCoreNotifications.firstPromptNeeded(context))
        p.edit().clear().putBoolean("enabled",true).commit()
        assertFalse(AppCoreNotifications.firstPromptNeeded(context))
        p.edit().clear().commit()
        appShadow.grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(AppCoreNotifications.firstPromptNeeded(context))
    }
}

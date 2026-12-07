package com.exmore.app.appcore

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import com.exmore.app.BuildConfig
import com.exmore.app.R
import com.exmore.app.cloud.SyncVisibility
import com.exmore.app.reminders.ToDoShiftReminder
import com.google.firebase.messaging.RemoteMessage
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AppCoreNotificationDeliveryTest {
    private val context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val news = context.getSharedPreferences("appcore_notifications_v2",Context.MODE_PRIVATE)
    private val updates = context.getSharedPreferences("appcore_update_notice_v2",Context.MODE_PRIVATE)
    private val updateCode = BuildConfig.VERSION_CODE + 1
    private val defaultRetry = AppCoreUpdateNotice.scheduleRetry
    private var retry: Pair<Int,Long>? = null
    private val messageId = "00000000-0000-4000-8000-000000000123"

    @Before fun prepare() {
        AppCoreUpdateNotice.scheduleRetry = { _,version,time -> retry = version to time }
        news.edit().clear().commit()
        updates.edit().clear().commit()
        manager.cancelAll()
        shadowOf(manager).setNotificationsEnabled(true)
        AppCoreNotifications.channel(context)
        AppCoreUpdatePrompt.resolvePolicy = { _,_ -> AppCorePolicyV2.Resolution() }
        SyncVisibility.setForeground(false)
    }

    @After fun reset() {
        AppCoreUpdatePrompt.resolvePolicy = AppCorePolicyV2::check
        AppCoreUpdateNotice.scheduleRetry = defaultRetry
        SyncVisibility.setForeground(false)
    }

    @Test fun androidBlockPreventsDeliveryAndRestoredPermissionWorks() {
        shadowOf(manager).setNotificationsEnabled(false)
        assertEquals(AppCoreNotifications.Delivery.APP_BLOCKED,AppCoreNotifications.delivery(context))
        AppCoreNotifications.receive(context,ordinary("News"))
        assertEquals(0,manager.activeNotifications.size)

        shadowOf(manager).setNotificationsEnabled(true)
        assertEquals(AppCoreNotifications.Delivery.READY,AppCoreNotifications.delivery(context))
        AppCoreNotifications.receive(context,ordinary("News"))
        val notice = manager.activeNotifications.single().notification
        assertEquals("News",notice.extras.getCharSequence(Notification.EXTRA_TITLE))
        verifyExMoreNotificationAppearance(notice)
    }

    @Test fun malformedWrongBuildAndDuplicateBroadcastsDoNotSuppressGoodNews() {
        AppCoreNotifications.receive(context,ordinary(null))
        AppCoreNotifications.receive(context,ordinary("Wrong build", updateCode))
        assertEquals(0,manager.activeNotifications.size)

        AppCoreNotifications.receive(context,ordinary("News",BuildConfig.VERSION_CODE))
        AppCoreNotifications.receive(context,ordinary("Duplicate",BuildConfig.VERSION_CODE))
        assertEquals("News",manager.activeNotifications.single().notification.extras.getCharSequence(Notification.EXTRA_TITLE))
    }

    @Test fun priorUnsetOrDisabledAppCorePreferenceDoesNotGateNewsAndUpdates() {
        news.edit().putBoolean("enabled",false).putBoolean("firstPromptHandled",true).commit()
        AppCoreNotifications.receive(context,ordinary("News"))
        AppCoreUpdatePrompt.resolvePolicy = { _,_ -> AppCorePolicyV2.Resolution(release()) }
        sendUpdate()
        assertEquals(setOf("appcore-news:$messageId","appcore-update-v2"),manager.activeNotifications.map { it.tag }.toSet())
    }

    @Test fun appCoreChannelBlockDoesNotDisableIndependentLocalReminders() {
        manager.deleteNotificationChannel(AppCoreNotifications.CHANNEL)
        manager.createNotificationChannel(NotificationChannel(AppCoreNotifications.CHANNEL,
            "ExMore — Updates & News",NotificationManager.IMPORTANCE_NONE))
        assertEquals(AppCoreNotifications.Delivery.CHANNEL_BLOCKED,AppCoreNotifications.delivery(context))
        AppCoreNotifications.receive(context,ordinary("News"))
        assertEquals(0,manager.activeNotifications.size)
        ToDoShiftReminder.show(context,"task-fixture","Task reminder","A local reminder","2026-12-03")
        assertEquals(ToDoShiftReminder.CHANNEL_ID,manager.activeNotifications.single().notification.channelId)
    }

    @Test fun updateInBackgroundPostsOnlyAfterReleaseVerification() {
        sendUpdate() // A transient/unavailable policy cannot produce the notification.
        assertEquals(0,manager.activeNotifications.size)
        assertEquals(0,updates.getInt("seen",0))

        AppCoreUpdatePrompt.resolvePolicy = { _,_ -> AppCorePolicyV2.Resolution(release()) }
        sendUpdate()
        sendUpdate()
        val notice = manager.activeNotifications.single()
        assertEquals("appcore-update-v2",notice.tag)
        assertEquals("Update",notice.notification.extras.getCharSequence(Notification.EXTRA_TITLE))
        assertEquals("Details",notice.notification.extras.getCharSequence(Notification.EXTRA_TEXT))
        verifyExMoreNotificationAppearance(notice.notification)
        assertEquals(updateCode,updates.getInt("seen",0))
    }

    private fun verifyExMoreNotificationAppearance(notification: Notification) {
        assertEquals(R.drawable.exmore_notification_small,notification.smallIcon.resId)
        assertNotNull(notification.getLargeIcon())
        assertNotEquals(0,notification.flags and Notification.FLAG_ONLY_ALERT_ONCE)
    }

    @Test fun updateOnAnotherVisibleScreenDefersWithoutMarkingItSeen() {
        SyncVisibility.setForeground(true)
        AppCoreUpdatePrompt.resolvePolicy = { _,_ -> AppCorePolicyV2.Resolution(release()) }
        sendUpdate()
        assertEquals(0,manager.activeNotifications.size)
        assertEquals(0,updates.getInt("seen",0))
        assertEquals(updateCode,updates.getInt("posted",0))
    }

    @Test fun deferredUpdatePostsWhenLeavingLastActivityWithoutReturningHome() {
        SyncVisibility.setForeground(true)
        AppCoreUpdatePrompt.resolvePolicy = { _,_ -> AppCorePolicyV2.Resolution(release()) }
        sendUpdate()
        AppCoreUpdateNotice.appBackgrounded(context) // Another activity is still visible.
        assertEquals(0,manager.activeNotifications.size)
        assertEquals(0,updates.getInt("seen",0))

        SyncVisibility.setForeground(false)
        AppCoreUpdateNotice.appBackgrounded(context)
        AppCoreUpdateNotice.appBackgrounded(context)
        assertEquals("appcore-update-v2",manager.activeNotifications.single().tag)
        assertEquals(updateCode,updates.getInt("seen",0))
    }

    @Test fun androidPermissionRevokedBeforeBackgroundDoesNotPostDeferredUpdate() {
        SyncVisibility.setForeground(true)
        AppCoreUpdatePrompt.resolvePolicy = { _,_ -> AppCorePolicyV2.Resolution(release()) }
        sendUpdate()
        shadowOf(manager).setNotificationsEnabled(false)
        SyncVisibility.setForeground(false)
        AppCoreUpdateNotice.appBackgrounded(context)
        assertEquals(0,manager.activeNotifications.size)
        assertEquals(0,updates.getInt("seen",0))
        assertEquals(0,updates.getInt("posted",0))
    }

    @Test fun coldBackgroundRetriesTransientLookupWithoutActivityResume() {
        sendUpdate()
        assertEquals(0,manager.activeNotifications.size)
        val (version,receivedAt) = requireNotNull(retry)
        assertEquals(updateCode,version)

        AppCoreUpdatePrompt.resolvePolicy = { _,_ -> AppCorePolicyV2.Resolution(release()) }
        assertTrue(AppCoreUpdateNotice.verifyDelivery(context,version,receivedAt))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("appcore-update-v2",manager.activeNotifications.single().tag)
        assertEquals(updateCode,updates.getInt("seen",0))
    }

    @Test fun expiredOrAndroidBlockedRetryDoesNotFetchOrPost() {
        sendUpdate()
        val (version,receivedAt) = requireNotNull(retry)
        var checks = 0
        AppCoreUpdatePrompt.resolvePolicy = { _,_ -> checks++; AppCorePolicyV2.Resolution(release()) }
        assertTrue(AppCoreUpdateNotice.verifyDelivery(context,version,receivedAt-86_400_001L))
        shadowOf(manager).setNotificationsEnabled(false)
        assertTrue(AppCoreUpdateNotice.verifyDelivery(context,version,receivedAt))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0,checks)
        assertEquals(0,manager.activeNotifications.size)
    }

    private fun ordinary(title: String?, version: Int? = null): RemoteMessage =
        RemoteMessage.Builder("fixture").setMessageId(messageId)
            .addData("projectId","exmore").addData("appcoreNotificationId",messageId)
            .apply {
                if (title != null) addData("title",title)
                if (version != null) addData("targetVersion",version.toString())
            }.build()

    private fun sendUpdate() {
        val fixture = RemoteMessage.Builder("fixture").setMessageId(messageId)
            .setData(mapOf("type" to UpdateNoticeRules.TYPE,"projectId" to "exmore","platform" to "android",
                "appcoreNotificationId" to messageId,"channel" to "production","versionCode" to updateCode.toString()))
            .build()
        AppCoreNotifications.receive(context,fixture)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun release() = AppCorePolicyV2.Release(updateCode,"Test release","https://example.invalid/fixture.apk",
        10,"a".repeat(64),"b".repeat(64),"Update","Details","",false)
}

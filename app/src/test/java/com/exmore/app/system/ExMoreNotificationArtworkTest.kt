package com.exmore.app.system

import androidx.core.app.NotificationCompat
import com.exmore.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ExMoreNotificationArtworkTest {
    @Test fun setsStatusIconAndFullColorLargeIconWithoutChangingNotificationContent() {
        val context = RuntimeEnvironment.getApplication()
        val notification = NotificationCompat.Builder(context, "artwork-test")
            .setContentTitle("ExMore update available")
            .setContentText("Tap to check for the update")
            .withExMoreArtwork(context)
            .build()
        assertEquals(R.drawable.exmore_notification_small, notification.smallIcon.resId)
        assertNotNull(notification.getLargeIcon())
        assertEquals("ExMore update available", notification.extras.getCharSequence("android.title"))
        assertEquals("Tap to check for the update", notification.extras.getCharSequence("android.text"))
    }
}

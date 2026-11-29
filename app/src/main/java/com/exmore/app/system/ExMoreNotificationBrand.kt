package com.exmore.app.system

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context

/** New AppCore channels only. Existing quiet/shift/debt preferences are preserved. */
object ExMoreNotificationBrand {
    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel("exmore-alerts-v1", "تنبيهات ExMore / Alerts", NotificationManager.IMPORTANCE_DEFAULT))
        manager.createNotificationChannel(NotificationChannel("exmore-updates-v1", "تحديثات ExMore / Updates", NotificationManager.IMPORTANCE_LOW))
    }
}

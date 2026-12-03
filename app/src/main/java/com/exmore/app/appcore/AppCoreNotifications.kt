package com.exmore.app.appcore

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.exmore.app.BuildConfig
import com.exmore.app.MainActivity
import com.exmore.app.R
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

object AppCoreNotifications {
    const val CHANNEL="exmore_appcore_updates_v2"
    private fun prefs(c: Context)=c.getSharedPreferences("appcore_notifications_v2",0)
    fun enabled(c: Context)=prefs(c).getBoolean("enabled",false) && NotificationManagerCompat.from(c).areNotificationsEnabled()
    fun firstPromptNeeded(c: Context)=!prefs(c).getBoolean("firstPromptHandled",false) && !prefs(c).contains("enabled")
    fun markFirstPromptHandled(c: Context): Boolean = prefs(c).edit().putBoolean("firstPromptHandled",true).commit()
    fun channel(c: Context) {
        val manager=c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(NotificationChannel(CHANNEL,"ExMore — Updates & News",NotificationManager.IMPORTANCE_DEFAULT))
    }
    fun consent(c: Context,enable: Boolean) {
        check(prefs(c).edit().putBoolean("enabled",enable).putBoolean("firstPromptHandled",true).commit())
        refresh(c)
        AppCoreRegistry.refreshPush(c,true)
    }
    fun refresh(c: Context) {
        if(runCatching { FirebaseApp.getInstance().options.projectId }.getOrNull()!="appcore-2026") return
        channel(c)
        AppCoreRegistry.refreshPush(c,false)
        AppCoreUpdateNotice.refreshSubscription(c)
        val old=prefs(c).getInt("subscribedVersion",0)
        if(!prefs(c).getBoolean("enabled",false) && old==0) return
        val messaging=FirebaseMessaging.getInstance()
        val current=BuildConfig.VERSION_CODE
        if(old>0 && (old!=current || !enabled(c))) messaging.unsubscribeFromTopic("appcore_v2_exmore_android_v$old")
        if(enabled(c)) {
            messaging.isAutoInitEnabled=true
            messaging.subscribeToTopic("appcore_v2_exmore_android_all")
            messaging.subscribeToTopic("appcore_v2_exmore_android_v$current").addOnSuccessListener {
                prefs(c).edit().putInt("subscribedVersion",current).apply()
            }
        } else {
            messaging.isAutoInitEnabled=false
            messaging.unsubscribeFromTopic("appcore_v2_exmore_android_all")
            messaging.unsubscribeFromTopic("appcore_v2_exmore_android_v$current").addOnSuccessListener {
                prefs(c).edit().putInt("subscribedVersion",0).apply()
            }
        }
    }
    @Synchronized private fun first(c: Context,kind: String,id: String): Boolean {
        if(!id.matches(Regex("[A-Za-z0-9_-]{1,128}"))) return false
        val p=prefs(c); val seen=p.getStringSet(kind,emptySet()).orEmpty().toMutableSet()
        if(!seen.add(id)) return false
        if(seen.size>512) seen.remove(seen.first())
        return p.edit().putStringSet(kind,seen).commit()
    }
    fun opened(c: Context,intent: Intent?) {
        if(!enabled(c) || intent?.getStringExtra("projectId")!="exmore") return
        val id=intent.getStringExtra("appcoreNotificationId")?:return
        if(first(c,"received",id)) AppCoreEventCounters.event(c,"notificationsReceived")
        if(first(c,"opened",id)) AppCoreEventCounters.event(c,"notificationsOpened")
    }
    fun receive(c: Context,message: RemoteMessage) {
        if(message.data["type"] == UpdateNoticeRules.TYPE) {
            AppCoreUpdateNotice.receive(c,message.data)
            return
        }
        if(!enabled(c) || message.data["projectId"]!="exmore") return
        val targetVersion=message.data["targetVersion"]
        if(targetVersion!=null && targetVersion.toIntOrNull()!=BuildConfig.VERSION_CODE) return
        val id=message.data["appcoreNotificationId"]?:message.messageId?:return
        if(!first(c,"received",id)) return
        AppCoreEventCounters.event(c,"notificationsReceived")
        val title=message.data["title"]?:message.notification?.title?:return
        val body=message.data["body"]?:message.notification?.body.orEmpty()
        val intent=Intent(c,MainActivity::class.java).putExtra("projectId","exmore").putExtra("appcoreNotificationId",id)
        val pending=PendingIntent.getActivity(c,id.hashCode(),intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        channel(c)
        val notification=NotificationCompat.Builder(c,CHANNEL).setSmallIcon(R.drawable.exmore_notification_small)
            .setLargeIcon(android.graphics.BitmapFactory.decodeResource(c.resources,R.drawable.exmore_header_icon))
            .setContentTitle(title.take(160)).setContentText(body.take(1000)).setContentIntent(pending).setAutoCancel(true).build()
        if(Build.VERSION.SDK_INT>=33 && androidx.core.content.ContextCompat.checkSelfPermission(c,android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) return
        try { NotificationManagerCompat.from(c).notify(id.hashCode(),notification) } catch(_: SecurityException) { /* Permission may change between check and delivery. */ }
    }
}
class AppCoreMessagingService: FirebaseMessagingService() {
    override fun onNewToken(token: String) { AppCoreNotifications.refresh(applicationContext); AppCoreRegistry.refreshPush(applicationContext,true) }
    override fun onMessageReceived(message: RemoteMessage) { AppCoreNotifications.receive(applicationContext,message) }
}

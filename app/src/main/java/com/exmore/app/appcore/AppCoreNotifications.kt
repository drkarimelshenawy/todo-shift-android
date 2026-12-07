package com.exmore.app.appcore

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.exmore.app.BuildConfig
import com.exmore.app.MainActivity
import com.exmore.app.system.withExMoreArtwork
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

object AppCoreNotifications {
    const val CHANNEL="exmore_appcore_updates_v2"
    private fun prefs(c: Context)=c.getSharedPreferences("appcore_notifications_v2",0)
    private const val ALL_TOPIC = "appcore_v2_exmore_android_all"
    private const val REQUESTED_VERSIONS = "requestedTopicVersions"
    private var lastEffective: Boolean? = null
    private var lastRefresh = -300_000L

    enum class Delivery { READY, APP_BLOCKED, CHANNEL_BLOCKED }

    fun runtimePermissionMissing(c: Context): Boolean = Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    fun delivery(c: Context): Delivery {
        if (runtimePermissionMissing(c) || !NotificationManagerCompat.from(c).areNotificationsEnabled()) return Delivery.APP_BLOCKED
        val manager = c.getSystemService(NotificationManager::class.java)
        return if (manager?.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE)
            Delivery.CHANNEL_BLOCKED else Delivery.READY
    }
    // Android app permission and this notification channel are the only delivery gates.
    // In particular the retired "enabled" preference must not block upgraded installs.
    fun enabled(c: Context): Boolean = delivery(c) == Delivery.READY

    // The old flags are read solely so an existing install isn't prompted again.
    fun firstPromptNeeded(c: Context): Boolean = runtimePermissionMissing(c) &&
        !prefs(c).getBoolean("firstPromptHandled",false) && !prefs(c).contains("enabled")
    fun markFirstPromptHandled(c: Context): Boolean = prefs(c).edit().putBoolean("firstPromptHandled",true).commit()

    fun channel(c: Context) {
        val manager=c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(NotificationChannel(CHANNEL,"ExMore — Updates & News",NotificationManager.IMPORTANCE_DEFAULT))
    }

    @Synchronized fun refresh(c: Context, force: Boolean = false) {
        channel(c)
        if(runCatching { FirebaseApp.getInstance().options.projectId }.getOrNull()!="appcore-2026") return
        val effective = enabled(c)
        val now = SystemClock.elapsedRealtime()
        if (!force && lastEffective == effective && now - lastRefresh < 300_000L) return
        AppCoreRegistry.refreshPush(c, force || lastEffective != effective)
        lastEffective = effective
        lastRefresh = now

        val p = prefs(c)
        val current = BuildConfig.VERSION_CODE
        val old = p.getInt("subscribedVersion",0)
        val versions = p.getStringSet(REQUESTED_VERSIONS,emptySet()).orEmpty().toMutableSet()
        if (old > 0) versions += old.toString()
        val messaging = FirebaseMessaging.getInstance()
        messaging.isAutoInitEnabled = effective
        AppCoreUpdateNotice.refreshSubscription(c)
        if (effective) {
            // Record the request before enqueueing, including if the network or app stops mid-flight.
            versions += current.toString()
            if (!p.edit().putStringSet(REQUESTED_VERSIONS,versions).remove("subscribedVersion").commit()) return
            versions.filter { it != current.toString() }.forEach { previous ->
                messaging.unsubscribeFromTopic(versionTopic(previous)).addOnSuccessListener {
                    forgetRemovedVersion(c, previous)
                }
            }
            messaging.subscribeToTopic(ALL_TOPIC)
            messaging.subscribeToTopic(versionTopic(current.toString()))
        } else if (versions.isNotEmpty()) {
            val unsubscribe = versions.map { messaging.unsubscribeFromTopic(versionTopic(it)) } +
                messaging.unsubscribeFromTopic(ALL_TOPIC)
            Tasks.whenAll(unsubscribe).addOnSuccessListener {
                synchronized(this) {
                    if (!enabled(c)) p.edit().remove(REQUESTED_VERSIONS).remove("subscribedVersion").apply()
                }
            }
        }
    }

    private fun versionTopic(version: String) = "appcore_v2_exmore_android_v$version"

    @Synchronized private fun forgetRemovedVersion(c: Context, version: String) {
        val p = prefs(c)
        val pending = p.getStringSet(REQUESTED_VERSIONS,emptySet()).orEmpty().toMutableSet()
        if (enabled(c) && pending.remove(version)) p.edit().putStringSet(REQUESTED_VERSIONS,pending).apply()
    }
    private val validId = Regex("[A-Za-z0-9_-]{1,128}")
    @Synchronized private fun first(c: Context,kind: String,id: String): Boolean {
        if(!validId.matches(id)) return false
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
        receiveNews(c,message)
    }

    @Synchronized private fun receiveNews(c: Context,message: RemoteMessage) {
        if(!enabled(c) || message.data["projectId"]!="exmore") return
        val targetVersion=message.data["targetVersion"]
        if(targetVersion!=null && targetVersion.toIntOrNull()!=BuildConfig.VERSION_CODE) return
        val id=message.data["appcoreNotificationId"]?:message.messageId?:return
        if(!validId.matches(id) || id in prefs(c).getStringSet("received",emptySet()).orEmpty()) return
        val title=(message.data["title"]?:message.notification?.title)?.takeIf { it.isNotBlank() }?:return
        val body=message.data["body"]?:message.notification?.body.orEmpty()
        val intent=Intent(c,MainActivity::class.java)
            .setAction("com.exmore.app.action.OPEN_APPCORE_NEWS.$id")
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("projectId","exmore").putExtra("appcoreNotificationId",id)
        val pending=PendingIntent.getActivity(c,id.hashCode(),intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        channel(c)
        val notification=NotificationCompat.Builder(c,CHANNEL).withExMoreArtwork(c)
            .setContentTitle(title.take(160)).setContentText(body.take(1000)).setContentIntent(pending).setAutoCancel(true).setOnlyAlertOnce(true).build()
        if(!enabled(c)) return
        try {
            // A distinct tag prevents one broadcast (or a local reminder) replacing another.
            NotificationManagerCompat.from(c).notify("appcore-news:$id",0,notification)
            if(first(c,"received",id)) AppCoreEventCounters.event(c,"notificationsReceived")
        } catch(_: SecurityException) { /* Permission may change between check and delivery. */ }
    }
}
class AppCoreMessagingService: FirebaseMessagingService() {
    override fun onNewToken(token: String) { AppCoreNotifications.refresh(applicationContext,force = true) }
    override fun onMessageReceived(message: RemoteMessage) { AppCoreNotifications.receive(applicationContext,message) }
}

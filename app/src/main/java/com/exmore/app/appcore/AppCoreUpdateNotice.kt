package com.exmore.app.appcore

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.exmore.app.BuildConfig
import com.exmore.app.MainActivity
import com.exmore.app.R
import com.exmore.app.v11.NeoAppearanceStore
import com.exmore.app.v11.NeoLanguage
import com.google.firebase.messaging.FirebaseMessaging
import java.lang.ref.WeakReference
import java.util.concurrent.Executors

/** Uses existing FCM service and Smart Update V2 policy/dialog; no periodic work. */
object AppCoreUpdateNotice {
    private const val ACTION = "com.exmore.app.action.CHECK_UPDATE_NOTICE"
    private const val EXTRA = "appcoreUpdateVersion"
    private const val TAG = "appcore-update-v2"
    private const val ID = 20262
    private val main = Handler(Looper.getMainLooper())
    private val checks = Executors.newSingleThreadExecutor()
    private var foreground: WeakReference<MainActivity>? = null
    // Accessed only from the main thread; coalesce resume/tap lookups.
    private val verifying = mutableSetOf<Int>()
    private fun prefs(c: Context) = c.getSharedPreferences("appcore_update_notice_v2", Context.MODE_PRIVATE)
    private fun arabic(c: Context): Boolean = when (NeoAppearanceStore(c).load().language) {
        NeoLanguage.ARABIC -> true
        NeoLanguage.ENGLISH -> false
        else -> java.util.Locale.getDefault().language == "ar"
    }
    private fun allowed(c: Context): Boolean {
        val manager = c.getSystemService(NotificationManager::class.java) ?: return false
        return AppCoreNotifications.enabled(c) &&
            manager.getNotificationChannel(AppCoreNotifications.CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }
    fun refreshSubscription(c: Context) {
        val p = prefs(c)
        val messaging = FirebaseMessaging.getInstance()
        if (allowed(c)) {
            // Record intent before enqueueing, so disabling can undo even an in-flight subscription.
            if (p.edit().putBoolean("subscriptionRequested", true).commit())
                messaging.subscribeToTopic(UpdateNoticeRules.TOPIC)
        } else {
            main.post { clear(c) }
            if (p.getBoolean("subscriptionRequested", false)) {
                messaging.unsubscribeFromTopic(UpdateNoticeRules.TOPIC).addOnSuccessListener {
                    if (!allowed(c)) p.edit().putBoolean("subscriptionRequested", false).apply()
                }
            }
        }
    }
    private fun clear(c: Context) {
        NotificationManagerCompat.from(c).cancel(TAG, ID)
        prefs(c).edit().remove("posted").apply()
    }
    private fun policy(c: Context, version: Int): AppCorePolicyV2.Release? =
        runCatching { AppCorePolicyV2.check(BuildConfig.VERSION_CODE, arabic(c)).release }.getOrNull()
            ?.takeIf { UpdateNoticeRules.matches(version, BuildConfig.VERSION_CODE, it.code) }

    // Firebase calls this on its worker thread. Verify within the existing message handler.
    fun receive(c: Context, data: Map<String, String>) {
        if (!allowed(c)) return
        val version = UpdateNoticeRules.version(data, BuildConfig.VERSION_CODE) ?: return
        val p = prefs(c)
        if (!UpdateNoticeRules.fresh(version, BuildConfig.VERSION_CODE, p.getInt("seen", 0))) return
        val release = policy(c, version)
        main.post {
            if (!allowed(c)) { clear(c); return@post }
            if (release == null) {
                if (p.getInt("posted", 0) == version) clear(c)
                return@post
            }
            if (!UpdateNoticeRules.fresh(version, BuildConfig.VERSION_CODE, p.getInt("seen", 0))) return@post
            val activity = active()
            if (activity != null) {
                clear(c)
                AppCoreUpdateDialog.show(activity, release)
                p.edit().putInt("seen", version).apply()
            } else if (com.exmore.app.cloud.SyncVisibility.foreground) {
                // Another ExMore screen (including the secure vault) is visible.
                // Defer to MainActivity without putting a notification or dialog over that screen.
                p.edit().putInt("seen",version).putInt("posted",version).apply()
            } else {
                val intent = Intent(c, MainActivity::class.java).setAction(ACTION)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(EXTRA, version)
                val pending = PendingIntent.getActivity(c, ID, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                val ar = arabic(c)
                val notification = NotificationCompat.Builder(c, AppCoreNotifications.CHANNEL)
                    .setSmallIcon(R.drawable.exmore_notification_small)
                    .setContentTitle(if (ar) "تحديث ExMore متاح" else "ExMore update available")
                    .setContentText(if (ar) "اضغط للتحقق من التحديث" else "Tap to check for the update")
                    .setContentIntent(pending).setAutoCancel(true).build()
                if (android.os.Build.VERSION.SDK_INT >= 33 &&
                    androidx.core.content.ContextCompat.checkSelfPermission(c, android.Manifest.permission.POST_NOTIFICATIONS) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED) return@post
                try {
                    NotificationManagerCompat.from(c).notify(TAG, ID, notification)
                    p.edit().putInt("seen", version).putInt("posted", version).apply()
                } catch (_: SecurityException) { clear(c) }
            }
        }
    }
    private fun active(): MainActivity? = foreground?.get()?.takeUnless { it.isFinishing || it.isDestroyed }
    fun pause(activity: MainActivity) {
        if (foreground?.get() === activity) foreground = null
    }
    /** Called on main thread after resume; also clears obsolete notices on upgrade. */
    fun resume(activity: MainActivity, intent: Intent?): Boolean {
        foreground = WeakReference(activity)
        val c = activity.applicationContext
        val posted = prefs(c).getInt("posted", 0)
        if (!allowed(c) || posted <= BuildConfig.VERSION_CODE) clear(c)
        if (openIfResumed(activity, intent)) return true
        if (posted > BuildConfig.VERSION_CODE && allowed(c)) {
            verifyAndOpen(activity, posted, false)
            return true
        }
        return false
    }
    fun openIfResumed(activity: MainActivity, intent: Intent?): Boolean {
        if (active() !== activity || intent?.action != ACTION) return false
        val version = intent.getIntExtra(EXTRA, 0)
        intent.removeExtra(EXTRA)
        intent.action = null
        if (version > BuildConfig.VERSION_CODE && allowed(activity)) verifyAndOpen(activity, version, true)
        else clear(activity)
        return true
    }
    private fun verifyAndOpen(activity: MainActivity, version: Int, tapped: Boolean) {
        val c = activity.applicationContext
        if (!verifying.add(version)) return
        checks.execute {
            val release = policy(c, version)
            main.post {
                verifying.remove(version)
                val current = active() ?: return@post
                if (!allowed(c)) { clear(c); return@post }
                val posted=prefs(c).getInt("posted",0)
                if(posted>version)return@post
                if (posted == version) clear(c)
                if (release != null) AppCoreUpdateDialog.show(current, release)
                else if (tapped) Toast.makeText(current,
                    if (arabic(c)) "التحديث غير متاح حاليًا" else "Update is no longer available",
                    Toast.LENGTH_LONG).show()
            }
        }
    }
}

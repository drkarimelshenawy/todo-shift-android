package com.exmore.app.appcore

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.exmore.app.BuildConfig
import com.exmore.app.MainActivity
import com.exmore.app.system.withExMoreArtwork
import com.exmore.app.cloud.SyncVisibility
import com.exmore.app.v11.NeoAppearanceStore
import com.exmore.app.v11.NeoLanguage
import com.google.firebase.messaging.FirebaseMessaging
import java.lang.ref.WeakReference
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Uses existing FCM service and Smart Update V2 policy/dialog; no periodic work. */
object AppCoreUpdateNotice {
    private const val ACTION = "com.exmore.app.action.CHECK_UPDATE_NOTICE"
    private const val EXTRA = "appcoreUpdateVersion"
    private const val TAG = "appcore-update-v2"
    private const val ID = 20262
    private const val RECENT_VERIFICATION_MS = 2_000L
    private val main = Handler(Looper.getMainLooper())
    private val checks = Executors.newSingleThreadExecutor()
    private var foreground: WeakReference<MainActivity>? = null
    // Accessed only from the main thread; coalesce resume/tap lookups.
    private val verifying = mutableSetOf<Int>()
    private data class RecentRelease(val release: AppCorePolicyV2.Release, val verifiedAt: Long)
    private var deferredRelease: RecentRelease? = null
    private fun prefs(c: Context) = c.getSharedPreferences("appcore_update_notice_v2", Context.MODE_PRIVATE)
    private fun arabic(c: Context): Boolean = when (NeoAppearanceStore(c).load().language) {
        NeoLanguage.ARABIC -> true
        NeoLanguage.ENGLISH -> false
        else -> java.util.Locale.getDefault().language == "ar"
    }
    private fun allowed(c: Context): Boolean = AppCoreNotifications.enabled(c)
    fun refreshSubscription(c: Context) {
        val p = prefs(c)
        val messaging = FirebaseMessaging.getInstance()
        if (allowed(c)) {
            // Record intent before enqueueing, so disabling can undo even an in-flight subscription.
            if (p.edit().putBoolean("subscriptionRequested", true).commit())
                messaging.subscribeToTopic(UpdateNoticeRules.TOPIC)
        } else {
            main.post { if (!allowed(c)) clear(c) }
            if (p.getBoolean("subscriptionRequested", false)) {
                messaging.unsubscribeFromTopic(UpdateNoticeRules.TOPIC).addOnSuccessListener {
                    if (!allowed(c)) p.edit().putBoolean("subscriptionRequested", false).apply()
                }
            }
        }
    }
    private fun clear(c: Context) {
        deferredRelease = null
        NotificationManagerCompat.from(c).cancel(TAG, ID)
        prefs(c).edit().remove("posted").apply()
    }
    private data class Verification(val release: AppCorePolicyV2.Release?, val authoritative: Boolean)
    // Use the same resolver as the manual check; tests can exercise delivery without talking to production.
    private fun policy(c: Context, version: Int): Verification {
        val result = runCatching { AppCoreUpdatePrompt.resolvePolicy(BuildConfig.VERSION_CODE,arabic(c)) }.getOrNull()
        return Verification(result?.release?.takeIf { UpdateNoticeRules.matches(version,BuildConfig.VERSION_CODE,it.code) },
            result?.authoritative == true)
    }

    // Firebase calls this on its worker thread. Schedule bounded durable work on a transient
    // policy failure so a cold process need not stay alive or await an Activity resume.
    fun receive(c: Context, data: Map<String, String>) {
        if (!allowed(c)) return
        val version = UpdateNoticeRules.version(data, BuildConfig.VERSION_CODE) ?: return
        val receivedAt = System.currentTimeMillis()
        if (!verifyDelivery(c,version,receivedAt)) {
            runCatching { scheduleRetry(c,version,receivedAt) }
        }
    }

    @Volatile internal var scheduleRetry: (Context, Int, Long) -> Unit = { c, version, receivedAt ->
        val request = OneTimeWorkRequestBuilder<ExMoreUpdateNoticeRetryWorker>()
            .setInputData(workDataOf("version" to version,"receivedAt" to receivedAt))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.LINEAR,10,TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(c).enqueueUniqueWork("exmore-update-notice-$version",ExistingWorkPolicy.KEEP,request)
        Unit
    }

    /** Off main; false only for a fresh request blocked by a transient policy lookup. */
    internal fun verifyDelivery(c: Context, version: Int, receivedAt: Long): Boolean {
        if (receivedAt <= 0 || System.currentTimeMillis()-receivedAt !in 0..86_400_000L) return true
        if (!allowed(c)) return true
        val p = prefs(c)
        if (!UpdateNoticeRules.fresh(version,BuildConfig.VERSION_CODE,p.getInt("seen",0))) return true
        val result = policy(c,version)
        val verifiedAt = SystemClock.elapsedRealtime()
        main.post {
            if (!allowed(c)) { clear(c); return@post }
            if (result.release != null) {
                deliver(c,RecentRelease(result.release,verifiedAt))
            } else if (result.authoritative && p.getInt("posted",0) == version) {
                clear(c)
            } else if (!result.authoritative && UpdateNoticeRules.fresh(version,BuildConfig.VERSION_CODE,p.getInt("seen",0))) {
                // A subsequent resume can also retry; never show unverified content.
                defer(c,version)
            }
        }
        return result.authoritative || result.release != null
    }

    private fun deliver(c: Context, verified: RecentRelease) {
        if (!allowed(c)) { clear(c); return }
        val release = verified.release
        val version = release.code
        val p = prefs(c)
        if (!UpdateNoticeRules.fresh(version,BuildConfig.VERSION_CODE,p.getInt("seen",0))) return
        if (p.getInt("posted",0) > version) return
        val activity = active()
        if (activity != null && AppCoreUpdateDialog.show(activity,release)) {
            clear(c)
            presented(c,version)
            return
        }
        if (activity != null || SyncVisibility.foreground) {
            // Never surface a tray alert over a visible secondary activity (e.g. Vault).
            // The confirmed background callback replays this if MainActivity never resumes.
            deferredRelease = verified
            defer(c,version)
            return
        }

        val intent = Intent(c,MainActivity::class.java).setAction(ACTION)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA,version)
        val pending = PendingIntent.getActivity(c,ID,intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val ar = arabic(c)
        val title = release.title.ifBlank { if (ar) "تحديث ExMore متاح" else "ExMore update available" }.take(160)
        val body = release.message.ifBlank { if (ar) "اضغط للتحقق من التحديث" else "Tap to check for the update" }.take(400)
        val notification = NotificationCompat.Builder(c,AppCoreNotifications.CHANNEL)
            .withExMoreArtwork(c)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pending).setAutoCancel(true).setOnlyAlertOnce(true).build()
        if (!allowed(c)) return
        try {
            NotificationManagerCompat.from(c).notify(TAG,ID,notification)
            deferredRelease = null
            p.edit().putInt("seen",version).putInt("posted",version).apply()
        } catch (_: SecurityException) { clear(c) }
    }

    /** Main-thread callback when the last Activity has stopped and the debounce elapsed. */
    fun appBackgrounded(c: Context) {
        if (active() != null || SyncVisibility.foreground) return
        if (!allowed(c)) { clear(c); return }
        val p = prefs(c)
        val version = p.getInt("posted",0)
        if (!UpdateNoticeRules.fresh(version,BuildConfig.VERSION_CODE,p.getInt("seen",0))) return
        val recent = deferredRelease?.takeIf {
            it.release.code == version && SystemClock.elapsedRealtime()-it.verifiedAt <= RECENT_VERIFICATION_MS
        }
        if (recent != null) deliver(c,recent)
        else verifyAndOpen(c,version,false)
    }

    // Do not acknowledge a version merely because a different application screen was visible.
    private fun defer(c: Context, version: Int) {
        val p = prefs(c)
        if (version > p.getInt("posted",0)) p.edit().putInt("posted",version).apply()
    }

    private fun presented(c: Context, version: Int) {
        val p = prefs(c)
        if (version > p.getInt("seen",0)) p.edit().putInt("seen",version).apply()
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
            verifyAndOpen(c,posted,false)
            return true
        }
        return false
    }
    fun openIfResumed(activity: MainActivity, intent: Intent?): Boolean {
        if (active() !== activity || intent?.action != ACTION) return false
        val version = intent.getIntExtra(EXTRA, 0)
        intent.removeExtra(EXTRA)
        intent.action = null
        if (version > BuildConfig.VERSION_CODE && allowed(activity)) {
            defer(activity,version)
            verifyAndOpen(activity.applicationContext,version,true)
        } else clear(activity)
        return true
    }
    private fun verifyAndOpen(c: Context, version: Int, tapped: Boolean) {
        if (!verifying.add(version)) return
        checks.execute {
            val result = policy(c, version)
            val verifiedAt = SystemClock.elapsedRealtime()
            main.post {
                val release = result.release
                verifying.remove(version)
                val current = active()
                if (!allowed(c)) { clear(c); return@post }
                val posted=prefs(c).getInt("posted",0)
                if(posted>version)return@post
                if (current == null) {
                    if (release != null) deliver(c,RecentRelease(release,verifiedAt))
                    else if (result.authoritative && posted == version) clear(c)
                    return@post
                }
                if (release != null) {
                    if (AppCoreUpdateDialog.show(current,release)) {
                        if (posted == version) clear(c)
                        presented(c,version)
                    }
                } else {
                    if (result.authoritative && posted == version) clear(c)
                    if (tapped) {
                        val ar = arabic(c)
                        val message = if (result.authoritative) {
                            if (ar) "التحديث المطلوب غير متاح حاليًا" else "This update is no longer available"
                        } else if (ar) "تعذر التحقق من التحديث الآن" else "Could not verify the update right now"
                        Toast.makeText(current,message,Toast.LENGTH_LONG).show()
                    } else if (result.authoritative) {
                        // An obsolete notice must not hide a newer, eligible release.
                        AppCoreUpdatePrompt.check(current)
                    }
                }
                // A failed lookup may be transient. Recheck on the next foreground, not in a loop.
            }
        }
    }
}

/** Scoped to a single received push; at most one backoff retry and no periodic polling. */
class ExMoreUpdateNoticeRetryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context,params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val version = inputData.getInt("version",0)
        val receivedAt = inputData.getLong("receivedAt",0)
        val done = AppCoreUpdateNotice.verifyDelivery(applicationContext,version,receivedAt)
        // Drain the verified delivery route before releasing this worker's process lifetime.
        withContext(Dispatchers.Main.immediate) { Unit }
        if (done || runAttemptCount >= 1) Result.success() else Result.retry()
    }
}

package com.exmore.app.appcore

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import androidx.work.*
import com.exmore.app.BuildConfig
import com.exmore.app.R
import java.io.IOException
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit

/** The Android scheduler owns this transfer, independent of an Activity, dialog or Compose scope. */
class AppCoreUpdateWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    private val control = AppCoreApkDownload.Control()
    private val notifications = requireNotNull(context.getSystemService(NotificationManager::class.java))
    private var lastNotification = 0L

    companion object {
        internal const val UNIQUE_WORK = "exmore_apk_update"
        private const val CHANNEL = "exmore_update_download"
        private const val NOTIFICATION_ID = 42011
        private const val MAX_RETRIES = 8

        internal fun tag(release: AppCorePolicyV2.Release) = "exmore_update:${release.sha256}"
        internal fun same(a: AppCorePolicyV2.Release?, b: AppCorePolicyV2.Release?) =
            a != null && b != null && a.code == b.code && a.sha256 == b.sha256 &&
                a.bytes == b.bytes && a.url == b.url && a.signerSha256 == b.signerSha256

        internal fun encode(release: AppCorePolicyV2.Release) = workDataOf(
            "code" to release.code, "version" to release.version, "url" to release.url,
            "bytes" to release.bytes, "sha256" to release.sha256, "signer" to release.signerSha256,
            "title" to release.title.take(100), "message" to release.message.take(200),
            "notes" to release.notes.take(1000), "required" to release.required)

        internal fun decode(data: Data): AppCorePolicyV2.Release {
            val code = data.getInt("code", 0)
            val bytes = data.getLong("bytes", 0L)
            val hash = requireNotNull(data.getString("sha256"))
            val signer = requireNotNull(data.getString("signer"))
            require(code > 0 && bytes in 1..104857600L && hash.matches(Regex("[a-f0-9]{64}")) &&
                signer.matches(Regex("[a-f0-9]{64}")))
            return AppCorePolicyV2.Release(code, requireNotNull(data.getString("version")),
                requireNotNull(data.getString("url")), bytes, hash, signer, data.getString("title").orEmpty(),
                data.getString("message").orEmpty(), data.getString("notes").orEmpty(), data.getBoolean("required", false))
        }

        internal fun request(release: AppCorePolicyV2.Release) =
            OneTimeWorkRequestBuilder<AppCoreUpdateWorker>()
                .setInputData(encode(release)).addTag(tag(release))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                .build()
    }

    private fun notification(count: Long, total: Long, reconnecting: Boolean = false): Notification {
        val ar = java.util.Locale.getDefault().language == "ar"
        notifications.createNotificationChannel(NotificationChannel(CHANNEL,
            if (ar) "تنزيل تحديث التطبيق" else "Application update download", NotificationManager.IMPORTANCE_LOW))
        val open = applicationContext.packageManager.getLaunchIntentForPackage(applicationContext.packageName)
        val pending = open?.let { PendingIntent.getActivity(applicationContext, NOTIFICATION_ID, it,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE) }
        val percent = if (total > 0) (100L * count / total).coerceIn(0, 100).toInt() else 0
        return Notification.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.exmore_notification_small).setContentTitle(if (ar) "تحديث ExMore" else "ExMore update")
            .setContentText(if (reconnecting) {
                if (ar) "بانتظار استئناف الاتصال" else "Waiting to reconnect"
            } else if (count == total && total > 0) {
                if (ar) "جارٍ التحقق من الملف" else "Verifying update"
            } else "$percent%")
            .setContentIntent(pending).setProgress(100, percent, total <= 0).setOngoing(true).setOnlyAlertOnce(true).build()
    }

    private fun foreground(count: Long,total: Long): ForegroundInfo =
        if (Build.VERSION.SDK_INT >= 29)
            ForegroundInfo(NOTIFICATION_ID, notification(count,total), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NOTIFICATION_ID, notification(count,total))

    private fun reportNotification(count: Long,total: Long) {
        val now = SystemClock.elapsedRealtime()
        if (!isStopped && (now - lastNotification >= 1000L || count == total)) {
            // ForegroundInfo already established the system notification. Subsequent updates do not
            // launch another service or install anything.
            runCatching { notifications.notify(NOTIFICATION_ID, notification(count,total)) }
            lastNotification = now
        }
    }

    override fun doWork(): Result {
        val requested = runCatching { decode(inputData) }.getOrElse { return Result.failure() }
        if (!AppCoreUpdateSession.workerStarted(id,requested,
                runCatching { AppCoreApkDownload.retainedBytes(applicationContext,requested) }.getOrDefault(0L))) return Result.failure()
        try {
            control.check()
            try {
                setForegroundAsync(foreground(AppCoreApkDownload.retainedBytes(applicationContext,requested),requested.bytes))
                    .get(15, TimeUnit.SECONDS)
            } catch (e: Exception) {
                throw IOException("Foreground transfer unavailable",e)
            }
            control.check()
            val resolved = AppCorePolicyV2.check(BuildConfig.VERSION_CODE)
            if (!resolved.authoritative) throw IOException("Release policy temporarily unavailable")
            val active = requireNotNull(resolved.release) { "Release no longer published" }
            require(same(active,requested)) { "Release identity changed" }
            val file = AppCoreApkDownload.download(applicationContext,active,control,
                phase = { AppCoreUpdateSession.workerPhase(id,it) },
                progress = { count,total,elapsed,initial ->
                    AppCoreUpdateSession.workerProgress(id,count,total,elapsed,initial)
                    reportNotification(count,total)
                })
            control.check()
            AppCoreUpdateSession.workerReady(id,file)
            return Result.success()
        } catch (_: CancellationException) {
            AppCoreUpdateSession.workerWaiting(id,runCatching { AppCoreApkDownload.retainedBytes(applicationContext,requested) }.getOrDefault(0L))
            return if (isStopped) Result.retry() else Result.failure()
        } catch (e: Exception) {
            val retained = runCatching { AppCoreApkDownload.retainedBytes(applicationContext,requested) }.getOrDefault(0L)
            if ((e is IOException || isStopped) && runAttemptCount < MAX_RETRIES) {
                AppCoreUpdateSession.workerWaiting(id,retained)
                return Result.retry()
            }
            AppCoreUpdateSession.workerFailed(id,retained)
            AppCoreEventCounters.event(applicationContext,"updatesFailed")
            return Result.failure()
        }
    }

    override fun onStopped() {
        control.cancel()
        val requested = runCatching { decode(inputData) }.getOrNull()
        val retained = requested?.let { runCatching { AppCoreApkDownload.retainedBytes(applicationContext,it) }.getOrNull() }
        AppCoreUpdateSession.workerWaiting(id,retained)
        super.onStopped()
    }
}

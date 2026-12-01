package com.exmore.app.appcore

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import com.exmore.app.BuildConfig
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

object AppCoreUpdatePrompt {
    private val executor = Executors.newSingleThreadExecutor()
    private val checked = AtomicBoolean(false)
    // Injectable boundary for isolated UI tests; production always resolves the live policy by default.
    @Volatile internal var resolvePolicy: (Int, Boolean) -> AppCorePolicyV2.Resolution = AppCorePolicyV2::check
    @Volatile private var lastAttempt = -3600000L
    fun check(activity: Activity, manual: Boolean = false) {
        if(manual) AppCoreUpdateSession.state.value.let { state ->
            if(state.busy && state.release != null) {
                AppCoreUpdateDialog.show(activity,state.release); return
            }
        }
        if (!manual && (AppCoreConfig.maintenance() || AppCoreConfig.flag("disable_update_prompt"))) return
        val now = android.os.SystemClock.elapsedRealtime()
        if ((!manual && now - lastAttempt < 3600000L) || !checked.compareAndSet(false, true)) return
        lastAttempt = now
        val language=com.exmore.app.v11.NeoAppearanceStore(activity).load().language
        val arabic=language==com.exmore.app.v11.NeoLanguage.ARABIC || language==com.exmore.app.v11.NeoLanguage.SYSTEM && java.util.Locale.getDefault().language=="ar"
        executor.execute {
            val resolution = try { resolvePolicy(BuildConfig.VERSION_CODE,arabic) } catch (_: Exception) { AppCorePolicyV2.Resolution() }
            if (!resolution.legacyFallback) {
                checked.set(false)
                activity.runOnUiThread {
                    if (!activity.isFinishing && !activity.isDestroyed) {
                        resolution.release?.let { AppCoreUpdateDialog.show(activity, it) }
                        if (manual && resolution.release == null) android.widget.Toast.makeText(activity,
                            if(arabic) "تعذر العثور على تحديث متاح حاليًا" else "No update could be found at this time", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
                return@execute
            }
            val release = try { runCatching { AppCoreReleaseClient.check(BuildConfig.VERSION_CODE) }.getOrNull() } finally { checked.set(false) } ?: return@execute
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed || AppCoreConfig.maintenance() || AppCoreConfig.flag("disable_update_prompt")) return@runOnUiThread
                val arabic = java.util.Locale.getDefault().language == "ar"
                AlertDialog.Builder(activity)
                    .setTitle(if (arabic) "تحديث اختياري" else "Optional update")
                    .setMessage(release.version)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(if (arabic) "فتح الرابط" else "Open link") { _, _ ->
                        runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.url))) }
                    }.show()
            }
        }
    }
}

package com.exmore.app.appcore

import android.content.Context
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.perf.FirebasePerformance

/** SIMPLE excludes telemetry. Preserve call sites but never collect or enable it. */
object AppCoreDiagnostics {
    fun enabled(context: Context) = false
    fun operationalEvent(context: Context,event: String) = Unit
    fun setEnabled(context: Context, enable: Boolean) {
        context.getSharedPreferences("appcore_diagnostics_v1", Context.MODE_PRIVATE)
            .edit().putBoolean("enabled", false).apply()
        context.getSharedPreferences("appcore_observed_events_v2", Context.MODE_PRIVATE)
            .edit().clear().apply()
        runCatching { FirebaseAnalytics.getInstance(context).setAnalyticsCollectionEnabled(false) }
        runCatching { FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(false) }
        runCatching { FirebaseCrashlytics.getInstance().deleteUnsentReports() }
        runCatching { FirebasePerformance.getInstance().setPerformanceCollectionEnabled(false) }
    }
    fun startHeartbeatTrace(context: Context): com.google.firebase.perf.metrics.Trace? = null
}

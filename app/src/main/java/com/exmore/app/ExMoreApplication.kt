package com.exmore.app

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.exmore.app.appcore.AppCoreUpdateNotice
import com.exmore.app.cloud.SyncVisibility

/** Background sync must defer while any editor, shortcut or system-return activity is visible. */
class ExMoreApplication: Application() {
    override fun onCreate() {
        super.onCreate()
        com.exmore.app.appcore.AppCoreDiagnostics.setEnabled(this, false)
        val active=mutableSetOf<Activity>()
        val handler=Handler(Looper.getMainLooper())
        var generation=0L
        registerActivityLifecycleCallbacks(object: ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity,state: Bundle?) { generation++;SyncVisibility.setForeground(true) }
            override fun onActivityStarted(activity: Activity) { generation++;active.add(activity);SyncVisibility.setForeground(true) }
            override fun onActivityStopped(activity: Activity) {
                active.remove(activity);val ticket=++generation
                handler.postDelayed({
                    if (ticket==generation && active.isEmpty()) {
                        SyncVisibility.setForeground(false)
                        AppCoreUpdateNotice.appBackgrounded(this@ExMoreApplication)
                    }
                },750)
            }
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity,state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) { active.remove(activity) }
        })
    }
}

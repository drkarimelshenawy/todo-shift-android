package com.exmore.app.appcore

import com.exmore.app.BuildConfig

/** Call only on IO threads. No stale/offline mandatory decision is retained. Local storage never calls this. */
object AppCoreConnectedGate {
    class UpdateRequired: IllegalStateException("Application update required")
    fun requireAllowed() {
        if(AppCorePolicyV2.check(BuildConfig.VERSION_CODE).release?.required == true) throw UpdateRequired()
        check(!AppCoreConfig.maintenance()) { "Connected service maintenance" }
        check(!AppCoreConfig.flag("disable_cloud_services")) { "Cloud services temporarily disabled" }
    }
}

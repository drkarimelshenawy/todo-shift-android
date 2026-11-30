package com.exmore.app.appcore

import android.content.Context

/** Only observed operational events, and only with diagnostics consent. No content or account IDs. */
object AppCoreEventCounters {
    private val keys=listOf("updatesSucceeded","updatesFailed","notificationsReceived","notificationsOpened")
    @Synchronized fun event(c: Context,key: String) {
        if(!AppCoreDiagnostics.enabled(c) || key !in keys) return
        val p=c.getSharedPreferences("appcore_observed_events_v2",0)
        val next=(p.getLong(key,0)+1).coerceAtMost(1000000)
        val edit=p.edit().putBoolean("sampled",true).putLong(key,next)
        if(key=="notificationsOpened" && p.getLong("notificationsReceived",0)<next) edit.putLong("notificationsReceived",next)
        edit.apply()
    }
    fun metrics(c: Context): java.util.HashMap<String,Any>? {
        if(!AppCoreDiagnostics.enabled(c)) return null
        val p=c.getSharedPreferences("appcore_observed_events_v2",0)
        if(!p.getBoolean("sampled",false)) return null
        return java.util.HashMap<String,Any>().apply { keys.forEach { key -> put(key,p.getLong(key,0)) } }
    }
}

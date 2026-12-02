package com.exmore.app.appcore

/** Pure wire validation; the production policy is authoritative, not the push payload. */
internal object UpdateNoticeRules {
    const val TYPE = "appcore_update_v2"
    const val TOPIC = "appcore_v2_exmore_android_updates"
    fun version(data: Map<String, String>, installed: Int): Int? {
        if (data["type"] != TYPE || data["projectId"] != "exmore" ||
            data["platform"] != "android" || data["channel"] != "production") return null
        val id = data["appcoreNotificationId"] ?: return null
        if (!id.matches(Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))) return null
        val raw = data["versionCode"] ?: return null
        if (!raw.matches(Regex("[1-9][0-9]{0,9}"))) return null
        return raw.toIntOrNull()?.takeIf { it in 1..2100000000 && it > installed }
    }
    fun matches(requested: Int, installed: Int, live: Int?): Boolean =
        requested > installed && live == requested
    fun fresh(requested: Int, installed: Int, seen: Int): Boolean =
        requested > installed && requested > seen
}

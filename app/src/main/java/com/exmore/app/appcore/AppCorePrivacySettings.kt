package com.exmore.app.appcore

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.exmore.app.BuildConfig

@Composable
fun AppCorePrivacySettings(arabic: Boolean) {
    val app = LocalContext.current.applicationContext
    var enabled by remember { mutableStateOf(AppCoreRegistry.enabled(app)) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    fun label(ar: String, en: String) = if (arabic) ar else en
    Text(label("الخصوصية والإحصائيات التشغيلية", "Privacy and operational statistics"))
    Text(label("السماح بتسجيل تثبيت مجهول وإصدار التطبيق وآخر اتصال. لا تُرسل الملاحظات أو البيانات المالية أو حساب Google.",
        "Allow anonymous installation registration, app version and last connection. Notes, financial data and Google account information are not sent."))
    Switch(checked = enabled, enabled = !busy, onCheckedChange = { value ->
        busy = true
        AppCoreRegistry.consent(app, value, BuildConfig.VERSION_CODE) { result ->
            enabled = AppCoreRegistry.enabled(app); busy = false
            status = when (result) {
                "accepted" -> label("تم الاتصال", "Connected")
                "removed" -> label("تم إلغاء التسجيل", "Registration removed")
                else -> label("سيُعاد الاتصال عند توفر الخدمة", "Will retry when the service is available")
            }
        }
    })
    if (status.isNotBlank()) Text(status)
}

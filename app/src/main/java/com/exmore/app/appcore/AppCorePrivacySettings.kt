package com.exmore.app.appcore

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.exmore.app.BuildConfig
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

@Composable
fun AppCorePrivacySettings(arabic: Boolean) {
    val app = LocalContext.current.applicationContext
    var notifications by remember { mutableStateOf(AppCoreNotifications.enabled(app)) }
    var diagnostics by remember { mutableStateOf(AppCoreDiagnostics.enabled(app)) }
    var enabled by remember { mutableStateOf(AppCoreRegistry.enabled(app)) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    fun label(ar: String, en: String) = if (arabic) ar else en
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        AppCoreNotifications.consent(app,granted); notifications=AppCoreNotifications.enabled(app)
    }
    Text(label("الخصوصية والإحصائيات التشغيلية", "Privacy and operational statistics"))
    Text(label("السماح بتسجيل تثبيت مجهول وإصدار التطبيق وآخر اتصال. لا يرسل تسجيل الجهاز المجهول الملاحظات أو البيانات المالية أو معلومات حساب Google.",
        "Allow anonymous installation registration, app version and last connection. Anonymous installation registration does not send notes, financial data or Google account information."))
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
    Text(label("إشعارات التحديثات والأخبار", "Update and news notifications"))
    Switch(checked=notifications,onCheckedChange={ value ->
        if(value && android.os.Build.VERSION.SDK_INT>=33 && androidx.core.content.ContextCompat.checkSelfPermission(app,android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
            permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        else { AppCoreNotifications.consent(app,value); notifications=AppCoreNotifications.enabled(app) }
    })
    Text(label("مشاركة تشخيص الأعطال والأداء وعدّ أحداث التحديث والإشعارات دون محتوى شخصي", "Share crash/performance diagnostics and update/notification event counts without personal content"))
    Switch(checked=diagnostics,onCheckedChange={ value ->
        runCatching { AppCoreDiagnostics.setEnabled(app,value) }.onSuccess { diagnostics=value }
    })
}

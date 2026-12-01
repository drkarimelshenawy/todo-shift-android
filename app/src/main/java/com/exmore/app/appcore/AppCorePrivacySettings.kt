package com.exmore.app.appcore

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import com.exmore.app.BuildConfig

@Composable
fun ExMoreNewsNotificationSetting(arabic: Boolean) {
    val context = LocalContext.current
    val app = context.applicationContext
    var revision by remember { mutableIntStateOf(0) }
    fun label(ar: String, en: String) = if (arabic) ar else en
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) revision++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val notifications = remember(revision) { AppCoreNotifications.enabled(app) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        AppCoreNotifications.consent(app, granted)
        revision++
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label("أخبار التطبيق والتحديثات", "App news and updates"), style = MaterialTheme.typography.bodyMedium)
            Text(label("إشعارات الإصدارات والأخبار المهمة", "Release notices and important news"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = notifications, onCheckedChange = { value ->
            if (value && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                AppCoreNotifications.consent(app, value)
                revision++
                if (value && !NotificationManagerCompat.from(app).areNotificationsEnabled()) context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName))
            }
        })
    }
    if (!NotificationManagerCompat.from(app).areNotificationsEnabled()) TextButton(onClick = {
        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName))
    }) { Text(label("إعدادات إشعارات الهاتف", "Device notification settings")) }
}

@Composable
fun ExMoreFirstNotificationPrompt(arabic: Boolean) {
    val app = LocalContext.current.applicationContext
    var open by remember { mutableStateOf(AppCoreNotifications.firstPromptNeeded(app)) }
    fun label(ar: String, en: String) = if (arabic) ar else en
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        AppCoreNotifications.consent(app, granted)
        open = false
    }
    if (!open) return
    fun decline() {
        AppCoreNotifications.consent(app, false)
        open = false
    }
    AlertDialog(
        onDismissRequest = { decline() },
        title = { Text(label("فعّل الإشعارات", "Enable notifications")) },
        text = { Text(label("استقبل تذكيراتك وأخبار التطبيق والتحديثات المهمة. يمكنك تغيير تفضيلاتك لاحقًا من الإعدادات.", "Receive your reminders, app news and important updates. You can change your preferences later in Settings.")) },
        confirmButton = { Button(onClick = {
            if (!AppCoreNotifications.markFirstPromptHandled(app)) return@Button
            open = false
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            else AppCoreNotifications.consent(app, NotificationManagerCompat.from(app).areNotificationsEnabled())
        }) { Text(label("تفعيل", "Enable")) } },
        dismissButton = { TextButton(onClick = { decline() }) { Text(label("ليس الآن", "Not now")) } },
    )
}

@Composable
fun ExMoreConnectionPrivacySetting(arabic: Boolean) {
    val app = LocalContext.current.applicationContext
    var enabled by remember { mutableStateOf(AppCoreRegistry.enabled(app)) }
    var status by remember { mutableStateOf("") }
    fun label(ar: String, en: String) = if (arabic) ar else en
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label("تسجيل التثبيت المجهول", "Anonymous installation registration"), style = MaterialTheme.typography.bodyMedium)
            Text(label("تسجيل التثبيت المجهول يرسل إصدار التطبيق وآخر اتصال فقط، دون محتوياتك أو حساب Google.", "Anonymous installation registration sends app version and last connection only, not planner content or Google account information."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = enabled, onCheckedChange = { value ->
            AppCoreRegistry.consent(app, value, BuildConfig.VERSION_CODE) { result ->
                enabled = AppCoreRegistry.enabled(app)
                status = if (result == "storage_failed") label("تعذر حفظ الاختيار", "Could not save your choice") else ""
            }
            enabled = AppCoreRegistry.enabled(app)
        })
    }
    if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.error)
}

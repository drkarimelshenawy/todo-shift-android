package com.exmore.app.appcore

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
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
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.exmore.app.BuildConfig

private fun missingNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

private fun openNotificationSettings(context: Context, channelOnly: Boolean = false) {
    val appSettings = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    try {
        context.startActivity(if (channelOnly) Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, AppCoreNotifications.CHANNEL) else appSettings)
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            android.net.Uri.fromParts("package",context.packageName,null)))
    }
}

@Composable
fun ExMoreNewsNotificationSetting(arabic: Boolean) {
    val context = LocalContext.current
    val app = context.applicationContext
    var revision by remember { mutableIntStateOf(0) }
    var storageError by remember { mutableStateOf(false) }
    fun label(ar: String, en: String) = if (arabic) ar else en
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) revision++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val requested = remember(revision) { AppCoreNotifications.requested(app) }
    val delivery = remember(revision) { AppCoreNotifications.delivery(app) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        AppCoreNotifications.refresh(app,force = true)
        revision++
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label("أخبار التطبيق والتحديثات", "App news and updates"), style = MaterialTheme.typography.bodyMedium)
            Text(label("إشعارات الإصدارات والأخبار المهمة", "Release notices and important news"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = requested, onCheckedChange = { value ->
            storageError = !AppCoreNotifications.consent(app,value)
            revision++
            if (value && !storageError) {
                if (missingNotificationPermission(app)) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else if (delivery != AppCoreNotifications.Delivery.READY)
                    openNotificationSettings(context,delivery == AppCoreNotifications.Delivery.CHANNEL_BLOCKED)
            }
        })
    }
    if (delivery != AppCoreNotifications.Delivery.READY) {
        val channelBlocked = delivery == AppCoreNotifications.Delivery.CHANNEL_BLOCKED
        Text(if (channelBlocked)
            label("قناة الأخبار والتحديثات مقفولة في Android.", "Android has blocked the news and updates channel.")
        else label("إشعارات ExMore مقفولة في Android، بما فيها التذكيرات.", "Android has blocked ExMore notifications, including reminders."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { openNotificationSettings(context,channelBlocked) }) {
            Text(if (channelBlocked) label("فتح إعدادات القناة", "Open channel settings")
            else label("فتح إعدادات إشعارات الهاتف", "Open Android notification settings"))
        }
    }
    if (storageError) Text(label("تعذر حفظ الاختيار", "Could not save your choice"), color = MaterialTheme.colorScheme.error)
}

@Composable
fun ExMoreFirstNotificationPrompt(arabic: Boolean) {
    val app = LocalContext.current.applicationContext
    var open by remember { mutableStateOf(AppCoreNotifications.firstPromptNeeded(app)) }
    var storageError by remember { mutableStateOf(false) }
    fun label(ar: String, en: String) = if (arabic) ar else en
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        AppCoreNotifications.refresh(app,force = true)
    }
    if (!open) return
    fun save(enabled: Boolean) {
        storageError = !AppCoreNotifications.consent(app,enabled)
        if (storageError) return
        open = false
        if (enabled && missingNotificationPermission(app)) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    AlertDialog(
        onDismissRequest = { save(false) },
        title = { Text(label("فعّل الإشعارات", "Enable notifications")) },
        text = { Column {
            Text(label("استقبل تذكيراتك وأخبار التطبيق والتحديثات المهمة. يمكنك تغيير تفضيلاتك لاحقًا من الإعدادات.", "Receive your reminders, app news and important updates. You can change your preferences later in Settings."))
            if (storageError) Text(label("تعذر حفظ الاختيار", "Could not save your choice"), color = MaterialTheme.colorScheme.error)
        } },
        confirmButton = { Button(onClick = { save(true) }) { Text(label("تفعيل", "Enable")) } },
        dismissButton = { TextButton(onClick = { save(false) }) { Text(label("ليس الآن", "Not now")) } },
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

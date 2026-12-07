package com.exmore.app.appcore

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.exmore.app.BuildConfig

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
    fun label(ar: String, en: String) = if (arabic) ar else en
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) revision++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val delivery = remember(revision) { AppCoreNotifications.delivery(app) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        AppCoreNotifications.refresh(app,force = true)
        revision++
    }
    val status = when (delivery) {
        AppCoreNotifications.Delivery.READY ->
            label("مسموح بها في Android.", "Allowed by Android.")
        AppCoreNotifications.Delivery.CHANNEL_BLOCKED ->
            label("قناة الأخبار والتحديثات مقفولة في Android.", "Android has blocked the news and updates channel.")
        AppCoreNotifications.Delivery.APP_BLOCKED ->
            label("إشعارات ExMore مقفولة في Android، بما فيها التذكيرات.", "Android has blocked ExMore notifications, including reminders.")
    }
    Column(Modifier.fillMaxWidth()) {
        Text(label("أخبار التطبيق والتحديثات", "App news and updates"), style = MaterialTheme.typography.bodyMedium)
        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = {
            if (AppCoreNotifications.firstPromptNeeded(app) && AppCoreNotifications.markFirstPromptHandled(app)) {
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                AppCoreNotifications.channel(app)
                openNotificationSettings(context,delivery != AppCoreNotifications.Delivery.APP_BLOCKED)
            }
        }) {
            Text(if (delivery == AppCoreNotifications.Delivery.APP_BLOCKED)
                label("فتح إعدادات إشعارات الهاتف", "Open Android notification settings")
            else label("فتح إعدادات القناة", "Open channel settings"))
        }
    }
}

/** First eligible home composition requests the OS permission directly, at most once. */
@Composable
fun ExMoreFirstNotificationPrompt() {
    val app = LocalContext.current.applicationContext
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        AppCoreNotifications.refresh(app,force = true)
    }
    LaunchedEffect(app) {
        if (AppCoreNotifications.firstPromptNeeded(app) && AppCoreNotifications.markFirstPromptHandled(app)) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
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

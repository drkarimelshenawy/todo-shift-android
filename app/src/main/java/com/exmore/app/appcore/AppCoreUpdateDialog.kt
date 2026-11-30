package com.exmore.app.appcore

import android.app.Activity
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.exmore.app.BuildConfig
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

object AppCoreUpdateDialog {
    private val executor = Executors.newSingleThreadExecutor()
    private fun text(ar: String, en: String) = if (java.util.Locale.getDefault().language == "ar") ar else en
    fun show(activity: Activity, r: AppCorePolicyV2.Release) {
        val dialog = androidx.activity.ComponentDialog(activity)
        val cancel = AtomicBoolean(false)
        dialog.setOnDismissListener { cancel.set(true) }
        dialog.setContentView(ComposeView(activity).apply { setContent {
            MaterialTheme(colorScheme = if (androidx.compose.foundation.isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                var phase by remember { mutableStateOf("") }
                var done by remember { mutableLongStateOf(0L) }
                var elapsed by remember { mutableLongStateOf(0L) }
                var busy by remember { mutableStateOf(false) }
                var error by remember { mutableStateOf(false) }
                Surface(shape = MaterialTheme.shapes.large) {
                    Column(Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("ExMore", style = MaterialTheme.typography.titleLarge)
                        Text(r.title.ifBlank { text("إصدار جديد متاح", "New version available") })
                        Text("${BuildConfig.VERSION_NAME} → ${r.version} • ${r.bytes / 1024} KB")
                        Text(r.message); Text(r.notes.take(4000))
                        if (r.required) Text(text("يلزم التحديث للخدمات المتصلة. بياناتك ووظائفك المحلية متاحة.", "Update required for connected services. Local data and functions remain available."))
                        if (busy) {
                            LinearProgressIndicator(progress = { (done.toDouble() / r.bytes).toFloat() }, modifier = Modifier.fillMaxWidth())
                            Text("${done * 100 / r.bytes}% • ${done / 1024} / ${r.bytes / 1024} KB")
                            if (elapsed > 2000 && done > 0) Text("${done * 1000 / elapsed / 1024} KB/s • ~${(r.bytes - done) * elapsed / done / 1000}s")
                            TextButton(onClick = { cancel.set(true) }) { Text(text("إلغاء التنزيل", "Cancel download")) }
                        }
                        Text(phase, color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                        Button(enabled = !busy, onClick = {
                            cancel.set(false); busy = true; error = false; done = 0
                            phase = text("جارٍ التنزيل ثم التحقق من السلامة والتوقيع…", "Downloading, then verifying integrity and signature…")
                            executor.execute {
                                try {
                                    val file = AppCoreApkDownload.download(activity.applicationContext, r, cancel) { count, _, ms ->
                                        activity.runOnUiThread { done = count; elapsed = ms }
                                    }
                                    activity.runOnUiThread {
                                        busy = false
                                        if (!cancel.get() && !activity.isDestroyed) {
                                            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.attachments", file)
                                            val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            runCatching { activity.startActivity(intent) }.onSuccess {
                                                activity.getSharedPreferences("appcore_update_receipt", 0).edit().putInt("pendingCode", r.code).apply()
                                                phase = text("أكمل التثبيت من نافذة Android", "Complete installation in Android")
                                            }.onFailure { error = true; phase = text("تعذر فتح مثبت Android", "Unable to open Android installer") }
                                        }
                                    }
                                } catch (_: Exception) { activity.runOnUiThread {
                                    busy = false; error = true; phase = text("تعذر التحديث أو تم إلغاؤه. تحقق من الاتصال والمساحة ثم أعد المحاولة.", "Update failed or cancelled. Check connection and storage, then retry.")
                                } }
                            }
                        }) { Text(text("تحديث الآن / إعادة المحاولة", "Update now / Retry")) }
                        TextButton(enabled = !busy, onClick = { dialog.dismiss() }) {
                            Text(if (r.required) text("الوظائف المحلية", "Local functions") else text("لاحقًا", "Later"))
                        }
                    }
                }
            }
        } })
        dialog.show()
    }
    fun confirmInstalled(context: android.content.Context) {
        val p = context.getSharedPreferences("appcore_update_receipt", 0)
        if (p.getInt("pendingCode", -1) == BuildConfig.VERSION_CODE) {
            p.edit().remove("pendingCode").putInt("confirmedCode", BuildConfig.VERSION_CODE).apply()
            Toast.makeText(context, text("تم تحديث التطبيق بنجاح", "Application updated successfully"), Toast.LENGTH_LONG).show()
        }
    }
}

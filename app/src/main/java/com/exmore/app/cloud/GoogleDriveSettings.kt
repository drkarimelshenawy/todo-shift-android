package com.exmore.app.cloud

import android.accounts.Account
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.exmore.app.backup.*
import com.exmore.app.v11.V11Database
import com.exmore.app.v11.ui.BackupExportPasswordDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Explicit user actions only; Drive authorization never happens at app startup. */
@Composable
fun GoogleDriveSettings(db: V11Database, onImport: (android.net.Uri) -> Unit, arabic: Boolean) {
    val context = LocalContext.current
    val store = remember { GoogleAccountStore(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf<String?>(null) }
    var accountEmail by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var copies by remember { mutableStateOf<List<DriveFiles.Entry>>(emptyList()) }
    var password by remember { mutableStateOf(false) }
    var automaticPassword by remember { mutableStateOf(false) }
    var retention by remember { mutableIntStateOf(AutomaticDriveBackup.retention(context)) }
    var schedule by remember { mutableStateOf(CloudReadinessStore(context).schedule()) }
    var delete by remember { mutableStateOf<DriveFiles.Entry?>(null) }
    fun label(ar: String, en: String) = if (arabic) ar else en
    fun client(): DriveFiles {
        require(accountEmail != null && store.account()?.email == accountEmail)
        return DriveFiles(requireNotNull(token))
    }
    fun refresh() { scope.launch {
        busy = true
        try { copies = withContext(Dispatchers.IO) { client().list() }; message = label("تم عرض النسخ", "Backups loaded") }
        catch (_: Exception) { token = null; copies = emptyList(); message = label("تعذر الوصول إلى Drive. أعد الاتصال.", "Drive unavailable. Connect again.") }
        finally { busy = false }
    } }
    val authorization = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        try {
            require(result.resultCode == android.app.Activity.RESULT_OK)
            require(store.account()?.email == accountEmail)
            val auth = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(result.data)
            require(auth.grantedScopes.contains(CloudScope.DRIVE_APPDATA))
            token = requireNotNull(auth.accessToken); refresh()
        } catch (_: Exception) { busy = false; token = null; message = label("لم تكتمل الموافقة على Drive", "Drive authorization did not complete") }
    }
    // Profile changes invalidate the in-memory authorization; no token enters backups or preferences.
    LaunchedEffect(store.account()?.email) {
        if (accountEmail != store.account()?.email) { token = null; copies = emptyList() }
    }
    Text(label("التخزين السحابي — Google Drive", "Cloud storage — Google Drive"), style = MaterialTheme.typography.titleMedium)
    Text(label("نسخ مشفرة بكلمة مرور داخل حسابك. احتفظ بكلمة المرور للاستعادة على جهاز آخر.",
        "Password-encrypted backups in your own account. Keep the password for recovery on another device."))
    Button(enabled = !busy, onClick = {
        val email = store.account()?.email
        if (email == null) { message = label("سجل الدخول أولًا", "Sign in first"); return@Button }
        busy = true; accountEmail = email; token = null
        val request = AuthorizationRequest.builder().setAccount(Account(email, "com.google"))
            .setRequestedScopes(listOf(Scope(CloudScope.DRIVE_APPDATA))).build()
        Identity.getAuthorizationClient(context).authorize(request).addOnSuccessListener { auth ->
            if (store.account()?.email != accountEmail) { busy = false; return@addOnSuccessListener }
            if (auth.hasResolution()) {
                val intent = auth.pendingIntent
                if (intent != null) authorization.launch(IntentSenderRequest.Builder(intent).build()) else busy = false
            } else {
                token = auth.accessToken
                if (token != null && auth.grantedScopes.contains(CloudScope.DRIVE_APPDATA)) refresh() else busy = false
            }
        }.addOnFailureListener { busy = false; message = label("تعذر الاتصال بـDrive؛ تحقق من الاتصال والصلاحية", "Unable to connect to Drive; check connection and authorization") }
    }) { Text(label("الاتصال بحسابي على Drive", "Connect my Drive account")) }
    if (token != null) {
        Text(accountEmail.orEmpty())
        Button(enabled = !busy, onClick = { password = true }) { Text(label("إنشاء نسخة مشفرة", "Create encrypted backup")) }
        TextButton(enabled = !busy, onClick = { refresh() }) { Text(label("استعراض النسخ", "Browse backups")) }
        copies.forEach { entry ->
            Text("${entry.created} • ${entry.size / 1024} KB")
            TextButton(enabled = !busy, onClick = { scope.launch {
                busy = true
                val file = File(context.cacheDir, "drive-${java.util.UUID.randomUUID()}.tdsb")
                try { withContext(Dispatchers.IO) { client().download(entry, file) }; onImport(android.net.Uri.fromFile(file)) }
                catch (_: Exception) { file.delete(); message = label("تعذر تنزيل النسخة والتحقق منها", "Unable to download and verify backup") }
                finally { busy = false }
            } }) { Text(label("فحص واستعادة", "Inspect and restore")) }
            TextButton(enabled = !busy, onClick = { delete = entry }) { Text(label("حذف النسخة", "Delete backup")) }
        }
        Text(label("النسخ الاحتياطي التلقائي", "Automatic backup"))
        BackupFrequency.entries.forEach { frequency ->
            FilterChip(selected = schedule.frequency == frequency, onClick = {
                schedule = schedule.copy(frequency = frequency)
                if (frequency == BackupFrequency.DISABLED) AutomaticDriveBackup.disable(context)
            }, label = { Text(when (frequency) {
                BackupFrequency.DISABLED -> label("إيقاف", "Off")
                BackupFrequency.DAILY -> label("يومي", "Daily")
                BackupFrequency.WEEKLY -> label("أسبوعي", "Weekly")
                BackupFrequency.MONTHLY -> label("شهري", "Monthly")
            }) })
        }
        Text(label("Wi-Fi فقط", "Wi-Fi only"))
        Switch(checked = schedule.wifiOnly, onCheckedChange = { schedule = schedule.copy(wifiOnly = it) })
        Text(label("عدد النسخ التلقائية المحتفظ بها (يُحذف الأقدم). النسخ اليدوية محفوظة. التنفيذ تقديري حسب Android.",
            "Number of automatic copies to retain (older copies are deleted). Manual copies are retained. Android execution times are approximate."))
        listOf(1, 5, 10, 20).forEach { count -> FilterChip(selected = retention == count, onClick = { retention = count }, label = { Text(count.toString()) }) }
        Button(enabled = !busy && schedule.frequency != BackupFrequency.DISABLED, onClick = { automaticPassword = true }) {
            Text(label("حفظ وتفعيل النسخ التلقائي", "Save and enable automatic backup"))
        }
        val success = AutomaticDriveBackup.lastSuccess(context)
        if (success > 0) Text(label("آخر نجاح: ", "Last success: ") + java.time.Instant.ofEpochMilli(success))
        val next = AutomaticDriveBackup.nextEstimated(context)
        if (next > 0) Text(label("الموعد التقديري: ", "Estimated next run: ") + java.time.Instant.ofEpochMilli(next))
    }
    if (busy) CircularProgressIndicator()
    if (message.isNotBlank()) Text(message)
    if (password) BackupExportPasswordDialog(onDismiss = { password = false }) { secret ->
        password = false; busy = true
        scope.launch {
            val file = File(context.cacheDir, "ExMore-${java.time.Instant.now().toEpochMilli()}.tdsb")
            try {
                withContext(Dispatchers.IO) {
                    file.outputStream().use { Neo4LocalBackup(context).exportEncrypted(db, it, BackupSection.entries.toSet(), secret) }
                    client().upload(file)
                }
                message = label("اكتمل النسخ والتحقق بنجاح", "Backup completed and verified")
                refresh()
            } catch (_: Exception) { message = label("تعذر إتمام النسخ. لم يُسجل نجاح.", "Backup failed. No success recorded.") }
            finally { secret.fill('\u0000'); file.delete(); busy = false }
        }
    }
    if (automaticPassword) BackupExportPasswordDialog(onDismiss = { automaticPassword = false }) { secret ->
        automaticPassword = false
        try { AutomaticDriveBackup.configure(context, schedule, secret, retention); message = label("تمت جدولة النسخ؛ سيؤكد آخر نجاح اكتمال أول نسخة", "Backup scheduled; last success will confirm the first completed backup") }
        catch (_: Exception) { message = label("تعذر حفظ جدول النسخ", "Unable to save backup schedule") }
        finally { secret.fill('\u0000') }
    }
    delete?.let { entry -> AlertDialog(onDismissRequest = { delete = null },
        title = { Text(label("حذف نهائي لهذه النسخة؟", "Permanently delete this backup?")) },
        text = { Text(entry.created) },
        confirmButton = { TextButton(onClick = {
            delete = null; busy = true
            scope.launch {
                try { withContext(Dispatchers.IO) { client().delete(entry) }; refresh() }
                catch (_: Exception) { message = label("تعذر حذف النسخة", "Unable to delete backup") }
                finally { busy = false }
            }
        }) { Text(label("حذف", "Delete")) } },
        dismissButton = { TextButton(onClick = { delete = null }) { Text(label("إلغاء", "Cancel")) } }) }
}

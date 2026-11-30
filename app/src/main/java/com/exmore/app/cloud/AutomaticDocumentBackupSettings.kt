package com.exmore.app.cloud

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.exmore.app.v11.ui.BackupExportPasswordDialog

@Composable
fun AutomaticDocumentBackupSettings(arabic: Boolean) {
    val c=LocalContext.current
    val p=remember {AutomaticDocumentBackup.prefs(c)}
    var tree by remember {mutableStateOf(p.getString("tree",null)?.let(Uri::parse))}
    var frequency by remember {mutableStateOf(BackupFrequency.DAILY)}
    var wifi by remember {mutableStateOf(false)}
    var retention by remember {mutableIntStateOf(5)}
    var enabled by remember {mutableStateOf(AutomaticDocumentBackup.enabled(c))}
    var password by remember {mutableStateOf(false)}
    var message by remember {mutableStateOf("")}
    fun label(ar: String,en: String)=if(arabic)ar else en
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { value ->
        if(value!=null) runCatching {c.contentResolver.takePersistableUriPermission(value,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION);tree=value}
            .onFailure {message=label("لم يسمح مزود التخزين بالوصول المستمر للمجلد", "The provider did not allow persistent folder access")}
    }
    Text(label("نسخ تلقائي إلى مجلد أختاره", "Automatic backup to a chosen folder"),style=MaterialTheme.typography.titleMedium)
    Text(label("يشمل التخزين المحلي والخارجي ومزودات المستندات المدعومة. لا يحتاج حساب Google داخل التطبيق. قد لا يدعم بعض المزودين العمل في الخلفية.",
        "Supports local/external storage and compatible document providers. No in-app Google account is required. Some providers may not support background operations."))
    TextButton(onClick={picker.launch(tree)}) {Text(if(tree==null)label("اختيار مجلد", "Choose folder") else label("تغيير المجلد المختار", "Change selected folder"))}
    listOf(BackupFrequency.DAILY,BackupFrequency.WEEKLY,BackupFrequency.MONTHLY).forEach { f ->
        FilterChip(selected=frequency==f,onClick={frequency=f},label={Text(when(f){BackupFrequency.DAILY->label("يومي", "Daily");BackupFrequency.WEEKLY->label("أسبوعي", "Weekly");else->label("شهري", "Monthly")})})
    }
    Text(label("Wi-Fi فقط (اختياري للمزودات السحابية)", "Wi-Fi only (optional for cloud providers)"));Switch(checked=wifi,onCheckedChange={wifi=it})
    Text(label("الاحتفاظ بهذا العدد من النسخ التلقائية في المجلد وحذف الأقدم؛ النسخ اليدوية لا تتأثر.", "Retain this many automatic copies in the folder and delete older ones; manual backups are unaffected."))
    listOf(1,5,10,20).forEach {count->FilterChip(selected=retention==count,onClick={retention=count},label={Text(count.toString())})}
    Button(enabled=tree!=null,onClick={password=true}) {Text(label("حفظ وتفعيل / إعادة المحاولة", "Save and enable / Retry"))}
    if(enabled) TextButton(onClick={AutomaticDocumentBackup.disable(c);enabled=false}) {Text(label("إيقاف النسخ إلى المجلد", "Stop folder backup"))}
    val last=p.getLong("lastSuccess",0)
    if(enabled && p.getString("status",null)=="retry")Text(label("تعذرت آخر محاولة؛ راجع صلاحية المجلد والمساحة ثم اضغط إعادة المحاولة.", "The last attempt failed; check folder permission and storage, then tap Retry."))
    if(last>0)Text(label("آخر نجاح: ", "Last success: ")+java.time.Instant.ofEpochMilli(last))
    if(message.isNotBlank())Text(message)
    if(password) BackupExportPasswordDialog(onDismiss={password=false}) { secret ->
        password=false
        try {AutomaticDocumentBackup.configure(c,requireNotNull(tree),frequency,wifi,retention,secret);enabled=true;message=label("تمت الجدولة؛ الموعد تقديري حسب Android", "Scheduled; timing is approximate under Android")}
        catch(_: Exception) {message=label("تعذر تفعيل النسخ إلى المجلد", "Unable to enable folder backup")}
        finally {secret.fill('\u0000')}
    }
}

package com.exmore.app.cloud

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.exmore.app.v11.ui.BackupExportPasswordDialog

@Composable
fun AutomaticDocumentBackupSettings(arabic: Boolean, selectedFolder: Uri? = null, sharedFolder: Boolean = false) {
    val c=LocalContext.current
    val p=remember {AutomaticDocumentBackup.prefs(c)}
    var independentTree by remember {mutableStateOf(p.getString("tree",null)?.let(Uri::parse))}
    val tree = if(sharedFolder) selectedFolder else independentTree
    var frequency by remember {mutableStateOf(runCatching{BackupFrequency.valueOf(p.getString("frequency","DAILY")!!)}.getOrDefault(BackupFrequency.DAILY))}
    var wifi by remember {mutableStateOf(p.getBoolean("wifiOnly",false))}
    var retention by remember {mutableIntStateOf(p.getInt("retention",5))}
    var enabled by remember {mutableStateOf(AutomaticDocumentBackup.enabled(c))}
    var password by remember {mutableStateOf(false)}
    var message by remember {mutableStateOf("")}
    fun label(ar: String,en: String)=if(arabic)ar else en
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { value ->
        if(value!=null) runCatching {c.contentResolver.takePersistableUriPermission(value,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION);independentTree=value}
            .onFailure {message=label("لم يسمح مزود التخزين بالوصول المستمر للمجلد", "The provider did not allow persistent folder access")}
    }
    Text(label("النسخ المحلي التلقائي","Automatic local backup"),style=MaterialTheme.typography.titleMedium)
    Text(label("اختر مجلد ExMore في التخزين الداخلي أو Documents، حسب صلاحية Android.","Choose an ExMore folder in internal storage or Documents, as permitted by Android."),style=MaterialTheme.typography.bodySmall)
    tree?.let { uri ->
        val id=runCatching{android.provider.DocumentsContract.getTreeDocumentId(uri)}.getOrDefault(uri.toString())
        Text(label("مكان الحفظ: ","Save location: ")+id,style=MaterialTheme.typography.bodyMedium)
    }
    if(!sharedFolder) OutlinedButton(onClick={picker.launch(tree)},modifier=Modifier.fillMaxWidth()) {Text(if(tree==null)label("اختيار مجلد","Choose folder") else label("تغيير المجلد","Change folder"))}
    if(sharedFolder && enabled && p.getString("tree",null)!=tree?.toString()) Text(label("المجلد الحالي للنسخ التلقائي لن يتغير إلا بعد الحفظ.","The existing automatic destination changes only when you save."),style=MaterialTheme.typography.bodySmall)
    CloudChoice(label("تكرار النسخ","Backup frequency"),frequency,listOf(BackupFrequency.DAILY,BackupFrequency.WEEKLY,BackupFrequency.MONTHLY),
        { f -> when(f){BackupFrequency.DAILY->label("يومي","Daily");BackupFrequency.WEEKLY->label("أسبوعي","Weekly");else->label("شهري","Monthly")} },{frequency=it})
    Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
        Text(label("Wi-Fi فقط (للمزودات السحابية)","Wi-Fi only (cloud providers)"),Modifier.weight(1f))
        Switch(checked=wifi,onCheckedChange={wifi=it})
    }
    CloudChoice(label("عدد النسخ التلقائية المحتفظ بها","Automatic copies to retain"),retention,listOf(1,5,10,20),{it.toString()},{retention=it})
    Button(enabled=tree!=null,onClick={password=true}) {Text(label("حفظ وتفعيل / إعادة المحاولة", "Save and enable / Retry"))}
    if(enabled) TextButton(onClick={AutomaticDocumentBackup.disable(c);enabled=false}) {Text(label("إيقاف النسخ إلى المجلد", "Stop folder backup"))}
    val last=p.getLong("lastSuccess",0)
    if(enabled && p.getString("status",null)=="retry")Text(label("تعذرت آخر محاولة؛ راجع صلاحية المجلد والمساحة ثم اضغط إعادة المحاولة.", "The last attempt failed; check folder permission and storage, then tap Retry."))
    if(last>0)Text(label("آخر نجاح: ", "Last success: ")+cloudUiTime(last,arabic))
    if(message.isNotBlank())Text(message)
    if(password) RememberedRecoveryDialog(onDismiss={password=false}) { secret ->
        password=false
        try {AutomaticDocumentBackup.configure(c,requireNotNull(tree),frequency,wifi,retention,secret);enabled=true;message=label("تمت الجدولة؛ الموعد تقديري حسب Android", "Scheduled; timing is approximate under Android")}
        catch(_: Exception) {message=label("تعذر تفعيل النسخ إلى المجلد", "Unable to enable folder backup")}
        finally {secret.fill('\u0000')}
    }
}

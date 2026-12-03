package com.exmore.app.vault

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable internal fun VaultSafetyCopiesScreen(key:ByteArray?,onBack:()->Unit,onLock:()->Unit,l:(String,String)->String){
    val context=LocalContext.current
    val store=remember{VaultStore(context.applicationContext)}
    val scope=rememberCoroutineScope()
    var copies by remember{mutableStateOf<List<VaultStore.SafetyCopy>>(emptyList())}
    var loading by remember{mutableStateOf(true)}
    var busy by remember{mutableStateOf(false)}
    var selected by remember{mutableStateOf<VaultStore.SafetyCopy?>(null)}
    var message by remember{mutableStateOf("")}
    LaunchedEffect(Unit){try{copies=withContext(Dispatchers.IO){store.safetyCopies()}}finally{loading=false}}
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        TextButton(enabled=!busy,onClick=onBack){Text(l("رجوع","Back"))}
        Text(l("نسخ الأمان المشفرة","Encrypted safety copies"),style=MaterialTheme.typography.titleLarge)
        Text(l("تظل النسخ السابقة مشفرة. استعادة نسخة من خزنة أخرى تتطلب مفتاحها وإنشاء خزنة فارغة.","Earlier copies remain encrypted. Restoring a different vault requires its own recovery key and an empty vault."))
        if(loading||busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(!loading&&copies.isEmpty())Text(l("لا توجد نسخ أمان سابقة","No previous safety copies"))
        copies.forEach{copy->Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){
            Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(copy.time)))
            Text("${copy.size/1024} KiB")
            OutlinedButton(enabled=!busy,onClick={selected=copy}){Text(if(key==null)l("تجهيز الاستعادة","Prepare restore")else l("استعادة نسخة الأمان","Restore safety copy"))}
        }}}
        if(message.isNotBlank())Text(message)
    }
    selected?.let{copy->AlertDialog(onDismissRequest={if(!busy)selected=null},title={Text(l("تأكيد استعادة نسخة الأمان","Confirm safety restore"))},
        text={Text(l("إذا كانت الخزنة الحالية موجودة، سيتم حفظ نسخة أمان مشفرة منها قبل الاستبدال. لا يمكن استبدالها بنسخة من خزنة أخرى.","If a vault already exists, its encrypted safety copy is retained before replacement. A different vault cannot overwrite it."))},
        confirmButton={TextButton(enabled=!busy,onClick={
            busy=true;selected=null;val stable=key?.copyOf()
            scope.launch{
                try{
                    withContext(Dispatchers.IO){
                        val data=store.safetyCiphertext(copy.name)
                        if(stable==null)VaultBackupBridge.stage(context,data)
                        else{
                            val expected=com.exmore.app.backup.Neo4BackupFormat.sha256(store.portableCiphertext())
                            store.replacePortable(data,stable,expected)
                            VaultSync.setEnabled(context,false)
                        }
                    }
                    onLock()
                }catch(e:kotlinx.coroutines.CancellationException){throw e}
                catch(_:Exception){message=l("تعذر الاستعادة؛ النسخة الأصلية محفوظة","Restore failed; original copy retained")}
                finally{stable?.fill(0);busy=false}
            }
        }){Text(l("تأكيد","Confirm"))}},dismissButton={TextButton(onClick={selected=null}){Text(l("إلغاء","Cancel"))}})}
}

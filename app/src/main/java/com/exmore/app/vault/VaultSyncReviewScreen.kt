package com.exmore.app.vault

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

/** Review is not a silent merge. User chooses a complete encrypted snapshot, with local rollback. */
@Composable internal fun VaultSyncReviewScreen(key:ByteArray?,onBack:()->Unit,onLock:()->Unit,l:(String,String)->String){
    val context=LocalContext.current.applicationContext
    val engine=remember{VaultSync(context)}
    val scope=rememberCoroutineScope()
    var review by remember{mutableStateOf<VaultSync.Review?>(null)}
    var loading by remember{mutableStateOf(true)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var selected by remember{mutableStateOf<String?>(null)}
    var confirm by remember{mutableStateOf(false)}
    LaunchedEffect(Unit){
        try{review=withContext(Dispatchers.IO){engine.review()}}
        catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(_:Exception){message=l("تعذر قراءة المراجعة","Unable to read review")}
        finally{loading=false}
    }
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        Row{TextButton(enabled=!busy,onClick=onBack){Text(l("رجوع","Back"))};TextButton(onClick=onLock){Text(l("قفل","Lock"))}}
        Text(l("مراجعة مزامنة الخزنة","Vault sync review"),style=MaterialTheme.typography.titleLarge)
        if(loading||busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(!loading&&review==null)Text(l("لا توجد نسخ تحتاج مراجعة. نفّذ المزامنة من إعدادات Drive.","No revisions need review. Sync from Drive settings."))
        review?.let{value->
            Text(l("اختر نسخة كاملة. لا يتم دمج السجلات السرية تلقائيًا. عند الاستبدال تُحفظ نسخة أمان محلية مشفرة، وتبقى الإصدارات السحابية السابقة.","Choose a whole snapshot. Secret records are not automatically merged. Replacement retains encrypted local safety data and prior cloud revisions."))
            if(key!=null)OutlinedButton(enabled=!busy,onClick={selected=null;confirm=true},modifier=Modifier.fillMaxWidth()){Text(l("الاحتفاظ بخزنة هذا الجهاز","Keep this device's vault"))}
            value.heads.forEach{revision->
                Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){
                    Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(revision.time)))
                    Text("${revision.bytes.size/1024} KiB")
                    OutlinedButton(enabled=!busy,onClick={selected=revision.id;confirm=true}){Text(if(key==null)l("تجهيز الاستعادة","Prepare restore")else l("استخدام هذه النسخة","Use this snapshot"))}
                }}
            }
        }
        if(message.isNotBlank())Text(message)
    }
    if(confirm)AlertDialog(onDismissRequest={if(!busy)confirm=false},title={Text(l("تأكيد الاختيار","Confirm choice"))},
        text={Text(l("لن يُحذف أي إصدار سحابي. إذا كانت النسخة لخزنة مختلفة فلن تستبدل خزنتك الحالية.","No cloud revision is deleted. A snapshot from a different vault cannot replace your existing vault."))},
        confirmButton={TextButton(enabled=!busy,onClick={
            confirm=false;busy=true;val current=requireNotNull(review);val chosen=selected
            val stable=key?.copyOf()
            scope.launch{
                try{
                    withContext(Dispatchers.IO){if(stable==null)engine.stageEmpty(current,requireNotNull(chosen))else engine.resolve(current,chosen,stable)}
                    onLock()
                }catch(e:kotlinx.coroutines.CancellationException){throw e}
                catch(_:Exception){message=l("لم يتم التطبيق؛ النسخة مختلفة أو تغيرت البيانات. راجع المزامنة مجددًا.","Not applied; different vault or changed data. Sync and review again.")}
                finally{stable?.fill(0);busy=false}
            }
        }){Text(l("تأكيد","Confirm"))}},dismissButton={TextButton(onClick={confirm=false}){Text(l("إلغاء","Cancel"))}})
}

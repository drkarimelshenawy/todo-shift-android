package com.exmore.app.v11.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.exmore.app.v11.NeoDataIntegrity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Existing Data Health route owns this UI; explicit read-only scan, no new navigation state. */
@Composable internal fun NeoReadOnlyIntegrityCard(){
    val context=LocalContext.current.applicationContext
    val scope=rememberCoroutineScope()
    var report by remember{mutableStateOf<NeoDataIntegrity.Report?>(null)}
    var checking by remember{mutableStateOf(false)}
    var failed by remember{mutableStateOf(false)}
    var expanded by remember{mutableStateOf(false)}
    val verifiedLabel=neoLabel("تم التحقق","Verified")
    val notVerifiedLabel=neoLabel("تعذر التحقق","Not verified")
    val notCheckedLabel=neoLabel("لم يُفحص","Not checked")
    fun status(ok:Boolean)=if(ok)verifiedLabel else notVerifiedLabel
    fun count(n:Int?)=n?.toString()?:notCheckedLabel
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(neoLabel("فحص سلامة البيانات","Data integrity check"),style=MaterialTheme.typography.titleMedium)
            Text(neoLabel("فحص محلي للقراءة فقط. لا يُعدّل أو يحذف البيانات ولا يعرض محتوى الملاحظات أو المبالغ.","Local read-only check. No data modification or deletion; note contents and amounts are not displayed."),style=MaterialTheme.typography.bodySmall)
            OutlinedButton(enabled=!checking,onClick={
                checking=true;failed=false;report=null;expanded=false
                scope.launch{
                    try{report=withContext(Dispatchers.IO){NeoDataIntegrity.inspect(context)}}
                    catch(e:kotlinx.coroutines.CancellationException){throw e}
                    catch(_:Exception){failed=true}
                    finally{checking=false}
                }
            },modifier=Modifier.fillMaxWidth()){Text(neoLabel("فحص البيانات الآن","Check data now"))}
            if(checking)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(failed)Text(neoLabel("تعذر إكمال الفحص","Check incomplete"),color=MaterialTheme.colorScheme.error)
            report?.let{r->
                IntegrityRow(neoLabel("قاعدة البيانات","Database"),status(r.databaseReadable))
                IntegrityRow(neoLabel("البيانات الأصلية","Legacy data"),status(r.legacyReadable))
                IntegrityRow(neoLabel("بيانات المرفقات","Attachment metadata"),status(r.metadataReadable))
                IntegrityRow(neoLabel("معرفات مكررة","Duplicate IDs"),count(r.duplicateIds))
                IntegrityRow(neoLabel("روابط تحتاج مراجعة","References to review"),count(r.missingLinks))
                IntegrityRow(neoLabel("القواعد المالية","Financial invariants"),r.financialValid?.let{status(it)}?:neoLabel("لم يُفحص","Not checked"))
                IntegrityRow(neoLabel("ملاحظات الفحص الحالي","Existing health findings"),count(r.existingHealthIssues?.size))
                if(!r.existingHealthIssues.isNullOrEmpty()){
                    TextButton(onClick={expanded=!expanded}){Text(if(expanded)neoLabel("إخفاء التفاصيل","Hide details")else neoLabel("عرض تفاصيل الفحص السابق","Show existing check details"))}
                    if(expanded)Text(r.existingHealthIssues.take(100).joinToString("\n"),style=MaterialTheme.typography.bodySmall)
                    if(expanded&&r.existingHealthIssues.size>100)Text(neoLabel("عرض أول 100 نتيجة فقط","Showing first 100 findings"),style=MaterialTheme.typography.bodySmall)
                }
                IntegrityRow(neoLabel("مرفقات مفقودة","Missing attachments"),count(r.attachments?.missing))
                IntegrityRow(neoLabel("مرفقات بلا سجل مالك","Attachments with missing owners"),count(r.attachments?.orphanedOwners))
                IntegrityRow(neoLabel("ملفات غير مرتبطة","Detached files"),count(r.attachments?.detached))
                IntegrityRow(neoLabel("مراجع ملفات مكررة","Duplicate file references"),count(r.attachments?.duplicates))
                Text(neoLabel("النتائج تخص الفحوص المحددة فقط. الملفات غير المرتبطة قد تكون مسودات أو نسخًا يجب الاحتفاظ بها.","Results cover these checks only. Detached files may be drafts or copies worth retaining."),style=MaterialTheme.typography.bodySmall)
            }
        }
    }
}
@Composable private fun IntegrityRow(label:String,value:String){
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Text(label,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
        Text(value,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

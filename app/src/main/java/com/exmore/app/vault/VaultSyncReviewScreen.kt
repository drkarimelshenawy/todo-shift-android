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
@Composable internal fun VaultSyncReviewScreen(key:ByteArray?,onBack:()->Unit,onLock:()->Unit,l:(String,String)->String,mayCommit:()->Boolean){
    val context=LocalContext.current.applicationContext
    val engine=remember{VaultSync(context)}
    val scope=rememberCoroutineScope()
    var review by remember{mutableStateOf<VaultSync.Review?>(null)}
    var loading by remember{mutableStateOf(true)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var selected by remember{mutableStateOf<String?>(null)}
    var confirm by remember{mutableStateOf(false)}
    var mergePlan by remember{mutableStateOf<VaultRecordMerge.Plan?>(null)}
    val choices=remember{mutableStateMapOf<String,VaultRecordMerge.Choice>()}
    var conflictIndex by remember{mutableIntStateOf(0)}
    var confirmMerge by remember{mutableStateOf(false)}
    fun recordTitle(raw:String?):String=if(raw==null)l("السجل محذوف","Record removed")else
        runCatching{org.json.JSONObject(raw).optString("title").ifBlank{l("بدون عنوان","Untitled")}}.getOrDefault(l("سجل","Record"))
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
            Text(l("تُحفظ نسخة أمان قبل الاستبدال، وتبقى الإصدارات السحابية السابقة. عند وجود أصل مشترك مؤكّد يمكن مراجعة الدمج سجلًا بسجل.","Replacement retains a local safety copy and previous cloud revisions. A verified common ancestor allows record-level review."))
            if(key!=null&&value.base!=null){
                OutlinedButton(enabled=!busy,onClick={
                    busy=true;choices.clear();conflictIndex=0;mergePlan=null
                    val stable=key.copyOf()
                    scope.launch{
                        try{mergePlan=withContext(Dispatchers.IO){engine.planRecords(value,stable)}}
                        catch(e:kotlinx.coroutines.CancellationException){throw e}
                        catch(_:Exception){message=l("تعذر إثبات أصل مشترك صالح؛ راجع النسخ الكاملة دون استبدال تلقائي.","A valid common ancestor could not be verified; review whole snapshots without automatic replacement.")}
                        finally{stable.fill(0);busy=false}
                    }
                },modifier=Modifier.fillMaxWidth()){Text(l("مراجعة الدمج سجلًا بسجل","Review record-level merge"))}
            }
            mergePlan?.let{plan->
                Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Text(l("سجلات بلا تعارض: ","Non-conflicting records: ")+plan.clean.size)
                    Text(l("سجلات تحتاج اختيارك: ","Records needing your choice: ")+plan.conflicts.size)
                    plan.conflicts.getOrNull(conflictIndex)?.let{conflict->
                        Text("${conflictIndex+1} / ${plan.conflicts.size}",style=MaterialTheme.typography.labelLarge)
                        listOf(VaultRecordMerge.Choice.LOCAL to conflict.local,VaultRecordMerge.Choice.REMOTE to conflict.remote).forEach{(choice,raw)->
                            Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                                RadioButton(choices[conflict.id]==choice,{choices[conflict.id]=choice},enabled=!busy)
                                Column(Modifier.weight(1f)){
                                    Text(if(choice==VaultRecordMerge.Choice.LOCAL)l("نسخة الهاتف","Device copy")else l("نسخة Drive","Drive copy"))
                                    Text(recordTitle(raw),style=MaterialTheme.typography.bodyMedium)
                                    raw?.let{body->
                                        val time=runCatching{org.json.JSONObject(body).optLong("updated",0)}.getOrDefault(0)
                                        if(time>0)Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(time)),style=MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                        Row{TextButton(enabled=!busy&&conflictIndex>0,onClick={conflictIndex--}){Text(l("السابق","Previous"))}
                            TextButton(enabled=!busy&&conflictIndex+1<plan.conflicts.size,onClick={conflictIndex++}){Text(l("التالي","Next"))}}
                    }
                    Text(l("لن يتم تطبيق أي دمج قبل تأكيد جميع التعارضات. راجع النسختين كاملتين إذا لم تكفِ العناوين والتواريخ للاختيار.","No merge is applied until every conflict is explicitly resolved. Review whole copies if titles and dates are insufficient."),style=MaterialTheme.typography.bodySmall)
                    Button(enabled=!busy&&choices.size==plan.conflicts.size,onClick={confirmMerge=true},modifier=Modifier.fillMaxWidth()){Text(l("تطبيق الدمج بعد المراجعة","Apply reviewed merge"))}
                    TextButton(enabled=!busy,onClick={mergePlan=null;choices.clear()}){Text(l("إلغاء الدمج","Cancel merge"))}
                }}
            }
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
    if(confirmMerge)AlertDialog(onDismissRequest={confirmMerge=false},title={Text(l("تأكيد دمج السجلات","Confirm record merge"))},
        text={Text(l("ستُحفظ النسخة المحلية السابقة مشفرة. لن تُحذف الإصدارات السحابية؛ يلزم تشغيل المزامنة مرة أخرى لنشر النتيجة.","The previous local vault remains encrypted in a safety copy. No cloud revisions are deleted; sync again to publish the result."))},
        confirmButton={TextButton(enabled=!busy&&key!=null,onClick={
            confirmMerge=false;busy=true
            val current=requireNotNull(review);val stable=requireNotNull(key).copyOf();val decisions=choices.toMap()
            scope.launch{
                try{withContext(Dispatchers.IO){engine.resolveRecords(current,decisions,stable,mayCommit)};onLock()}
                catch(e:kotlinx.coroutines.CancellationException){throw e}
                catch(_:Exception){message=l("لم يتأكد الدمج؛ راجع حالة الخزنة والمزامنة مجددًا.","Merge not confirmed; review vault and sync again.")}
                finally{stable.fill(0);busy=false}
            }
        }){Text(l("تأكيد","Confirm"))}},dismissButton={TextButton(onClick={confirmMerge=false}){Text(l("إلغاء","Cancel"))}})
    if(confirm)AlertDialog(onDismissRequest={if(!busy)confirm=false},title={Text(l("تأكيد الاختيار","Confirm choice"))},
        text={Text(l("لن يُحذف أي إصدار سحابي. إذا كانت النسخة لخزنة مختلفة فلن تستبدل خزنتك الحالية.","No cloud revision is deleted. A snapshot from a different vault cannot replace your existing vault."))},
        confirmButton={TextButton(enabled=!busy,onClick={
            confirm=false;busy=true;val current=requireNotNull(review);val chosen=selected
            val stable=key?.copyOf()
            scope.launch{
                try{
                    withContext(Dispatchers.IO){if(stable==null)engine.stageEmpty(current,requireNotNull(chosen))else engine.resolve(current,chosen,stable,mayCommit)}
                    onLock()
                }catch(e:kotlinx.coroutines.CancellationException){throw e}
                catch(_:Exception){message=l("لم يتم التطبيق؛ النسخة مختلفة أو تغيرت البيانات. راجع المزامنة مجددًا.","Not applied; different vault or changed data. Sync and review again.")}
                finally{stable?.fill(0);busy=false}
            }
        }){Text(l("تأكيد","Confirm"))}},dismissButton={TextButton(onClick={confirm=false}){Text(l("إلغاء","Cancel"))}})
}

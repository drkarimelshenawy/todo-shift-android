package com.exmore.app.vault

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable internal fun VaultSecurityCenter(store:VaultStore,sessionKey:ByteArray,idleSeconds:Int,onBack:()->Unit,onLock:()->Unit,l:(String,String)->String,initialTest:Boolean=false,pasteKey:()->String?={null}){
    val context=LocalContext.current.applicationContext
    val scope=rememberCoroutineScope()
    var status by remember{mutableStateOf<VaultStore.SecurityStatus?>(null)}
    var loading by remember{mutableStateOf(true)}
    var refresh by remember{mutableIntStateOf(0)}
    var testedAt by remember{mutableLongStateOf(0)}
    var backups by remember{mutableStateOf<Map<VaultSecurityHistory.Destination,Long>>(emptyMap())}
    var showTest by remember{mutableStateOf(initialTest)}
    var recovery by remember{mutableStateOf("")}
    var testing by remember{mutableStateOf(false)}
    var result by remember{mutableStateOf<Boolean?>(null)}
    var error by remember{mutableStateOf(false)}
    fun date(t:Long)=if(t<=0)l("لم يُسجل بعد","Not recorded yet")else java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,java.text.DateFormat.SHORT).format(java.util.Date(t))
    fun method(m:VaultPlatformAuth.Method)=when{
        !VaultPlatformAuth.enabled(context,m)->l("غير مفعّل","Off")
        !VaultPlatformAuth.supported(context,m)->l("مفعّل؛ يلزم مراجعة التحقق","Configured; authentication needs review")
        else->l("مفعّل على هذا الجهاز","Configured on this device")
    }
    LaunchedEffect(refresh){
        loading=true;error=false
        val key=sessionKey.copyOf()
        try{
            val current=withContext(Dispatchers.IO){store.securityStatus(key)}
            status=current
            testedAt=VaultSecurityHistory.recoveryAt(context,current.vaultId)
            backups=VaultSecurityHistory.Destination.entries.associateWith{VaultSecurityHistory.backupAt(context,current.vaultId,it)}
        }catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(_:Exception){status=null;testedAt=0;backups=emptyMap();error=true}
        finally{key.fill(0);loading=false}
    }
    Column(Modifier.fillMaxSize().background(premiumBackdrop()).systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            TextButton(onClick=onBack,enabled=!testing){Text(l("رجوع","Back"))}
            Text(l("مركز أمان الخزنة","Vault security center"),Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
            IconButton(onClick=onLock){Icon(Icons.Rounded.Lock,l("قفل","Lock"))}
        }
        PremiumHero("ExMore Vault",l("تفاصيل حالة الحماية","Protection details"),compact=true)
        if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(error)Text(l("تعذر التحقق من حالة الخزنة. أعد المحاولة.","Vault status could not be verified. Retry."),color=MaterialTheme.colorScheme.error)
        PremiumPanel(Modifier.fillMaxWidth()){
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Text(l("الحماية","Protection"),style=MaterialTheme.typography.titleMedium)
                SecurityRow(l("وسيلة القفل الأساسية","Primary lock"),when(status?.credential){
                    VaultCredential.PATTERN->l("نمط مخفي","Hidden pattern")
                    VaultCredential.PIN->l("رمز رقمي","PIN")
                    VaultCredential.PASSWORD->l("كلمة مرور","Password")
                    null->l("غير متحقق","Not verified")
                })
                SecurityRow(l("البصمة / التحقق البيومتري","Biometrics"),method(VaultPlatformAuth.Method.BIOMETRIC))
                SecurityRow(l("رمز قفل الهاتف","Device credential"),method(VaultPlatformAuth.Method.DEVICE))
                SecurityRow(l("تشفير السجلات","Record encryption"),if(status!=null&&!loading)l("تم التحقق من فك التشفير","Decryption verified")else l("لم يتم التحقق","Not verified"))
                SecurityRow(l("القفل التلقائي","Auto-lock"),if(idleSeconds==0)l("عند المغادرة","On exit")else l("عند المغادرة أو بعد ${idleSeconds} ثانية","On exit or after ${idleSeconds}s"))
                SecurityRow(l("منع تصوير الشاشة","Screenshot protection"),l("مفعّل","On"))
            }
        }
        PremiumPanel(Modifier.fillMaxWidth()){
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Text(l("مفتاح الاستعادة","Recovery key"),style=MaterialTheme.typography.titleMedium)
                SecurityRow(l("آخر تحقق ناجح","Last successful check"),date(testedAt))
                Text(l("اختبر المفتاح الذي احتفظت به. الاختبار لا يغير رمز الخزنة ولا يمس السجلات.","Test the key you saved. This does not change credentials or records."),style=MaterialTheme.typography.bodySmall)
                Button(enabled=status!=null&&!loading&&!testing,onClick={recovery="";result=null;showTest=true},modifier=Modifier.fillMaxWidth()){
                    Text(l("اختبار مفتاح الاستعادة","Test recovery key"))
                }
                when(result){
                    true->Text(l("المفتاح صحيح ويستطيع فك تشفير الخزنة الحالية.","The key is correct and decrypts this vault."),color=MaterialTheme.colorScheme.primary)
                    false->Text(l("لم ينجح التحقق. راجع المفتاح الذي احتفظت به.","Verification failed. Check your saved key."),color=MaterialTheme.colorScheme.error)
                    null->Unit
                }
            }
        }
        PremiumPanel(Modifier.fillMaxWidth()){
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Text(l("النسخ الاحتياطي المشفر","Encrypted backup"),style=MaterialTheme.typography.titleMedium)
                SecurityRow(l("تضمين الخزنة في النسخ العامة","Include in general backups"),if(VaultBackupBridge.included(context))l("مفعّل","On")else l("غير مفعّل","Off"))
                SecurityRow(l("آخر نسخة محلية مؤكدة","Last verified local backup"),date(backups[VaultSecurityHistory.Destination.LOCAL]?:0))
                SecurityRow(l("آخر نسخة Drive مؤكدة","Last verified Drive backup"),date(backups[VaultSecurityHistory.Destination.DRIVE]?:0))
                SecurityRow(l("آخر تصدير مستقل مؤكد","Last verified standalone export"),date(backups[VaultSecurityHistory.Destination.STANDALONE]?:0))
                SecurityRow(l("مزامنة الخزنة","Vault sync"),if(VaultSync.enabled(context))l("مفعلة","On")else l("غير مفعلة","Off"))
                SecurityRow(l("آخر مزامنة مؤكدة","Last verified sync"),date(VaultSync.lastSuccess(context,status?.vaultId)))
                VaultSync.historyStatus(context)?.let{history->
                    SecurityRow(l("إصدارات المزامنة في آخر فحص","Sync revisions at last check"),"${history.count} / ${VaultHistoryBudget.MAX_COUNT}")
                    SecurityRow(l("حجم سجل المزامنة","Sync history size"),android.text.format.Formatter.formatFileSize(context,history.bytes))
                    if(history.nearLimit)Text(l("اقترب سجل المزامنة من حد المراجعة الآمن. احتفظ بنسخة مشفرة مستقلة؛ لن تُحذف أي نسخة تلقائيًا.","Sync history is nearing its safe review limit. Keep an independent encrypted copy; no revision is deleted automatically."),color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                }
                if(status!=null&&!loading&&backups.values.none{it>0}&&VaultSync.lastSuccess(context,status?.vaultId)<=0)
                    Text(l("لا توجد نسخة احتياطية أو مزامنة مؤكدة مسجلة لهذه الخزنة. احتفظ بنسخة مشفرة ومفتاح الاستعادة خارج الهاتف.","No verified backup or sync is recorded for this vault. Keep an encrypted copy and the recovery key outside the phone."),color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                Text(l("هذه تواريخ تحقق الحفظ على هذا الجهاز، وليست تأكيدًا أن الملفات ما زالت موجودة. النسخ القديمة قبل إضافة المركز قد لا تظهر.","These are confirmed write times on this device, not proof the files still exist. Earlier backups may not appear."),style=MaterialTheme.typography.bodySmall)
            }
        }
        status?.let{current->
            PremiumPanel(Modifier.fillMaxWidth()){
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                    Text(l("مساحة الخزنة","Vault storage"),style=MaterialTheme.typography.titleMedium)
                    SecurityRow(l("السجلات بما فيها المهملات","Records including trash"),current.recordCount.toString())
                    SecurityRow(l("عدد المرفقات","Attachments"),current.attachmentCount.toString())
                    SecurityRow(l("حجم المرفقات","Attachment size"),android.text.format.Formatter.formatFileSize(context,current.attachmentBytes))
                    SecurityRow(l("حجم ملف الخزنة المشفر","Encrypted vault file size"),android.text.format.Formatter.formatFileSize(context,current.encryptedBytes))
                    Text(l("الإزالة من السجلات والمهملات تتم يدويًا. قد تبقى نسخ الأمان القديمة محتوية على الملفات.","Manage records and trash manually. Older safety copies may still contain files."),style=MaterialTheme.typography.bodySmall)
                }
            }
        }
        OutlinedButton(enabled=!loading&&!testing,onClick={refresh++},modifier=Modifier.fillMaxWidth()){Text(l("تحديث الحالة","Refresh status"))}
    }
    if(showTest)AlertDialog(onDismissRequest={if(!testing){showTest=false;recovery=""}},
        title={Text(l("اختبار مفتاح الاستعادة","Test recovery key"))},
        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(l("أدخل المفتاح من المكان الذي حفظته فيه، وليس رمز الدخول اليومي.","Enter your saved recovery key, not your daily unlock credential."))
            OutlinedTextField(recovery,{recovery=it.take(100)},label={Text(l("مفتاح الاستعادة","Recovery key"))},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),enabled=!testing,singleLine=true)
            OutlinedButton(enabled=!testing,onClick={pasteKey()?.let{recovery=it}},modifier=Modifier.fillMaxWidth()){Text(l("لصق مفتاح الاستعادة","Paste recovery key"))}
            if(testing)LinearProgressIndicator(Modifier.fillMaxWidth())
        }},
        confirmButton={TextButton(enabled=recovery.isNotBlank()&&!testing,onClick={
            val input=recovery;recovery="";testing=true
            val key=sessionKey.copyOf()
            scope.launch{
                try{
                    val time=withContext(Dispatchers.IO){store.testRecovery(input,key)}
                    testedAt=time;result=true;showTest=false
                }catch(e:kotlinx.coroutines.CancellationException){throw e}
                catch(_:Exception){result=false;showTest=false}
                finally{key.fill(0);testing=false}
            }
        }){Text(l("تحقق","Verify"))}},
        dismissButton={TextButton(enabled=!testing,onClick={showTest=false;recovery=""}){Text(l("إلغاء","Cancel"))}})
}
@Composable private fun SecurityRow(label:String,value:String){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Text(label,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
        Text(value,Modifier.weight(1f),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
}

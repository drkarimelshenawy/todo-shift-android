package com.exmore.app.vault

import android.os.Bundle
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import android.view.WindowManager
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Isolated opt-in QA preview. Never saves plaintext to instance state. */
class VaultActivity : FragmentActivity() {
    companion object { const val EXTRA_OPEN_SETTINGS = "com.exmore.app.vault.OPEN_SETTINGS" }
    private var settingsEntry by mutableStateOf(false)
    private var session by mutableStateOf<ByteArray?>(null)
    private var generation by mutableIntStateOf(0)
    @Volatile private var active=false
    @Volatile private var operationEpoch=0
    private var authSignal:android.os.CancellationSignal?=null
    private val store by lazy { VaultStore(applicationContext) }
    private val uiPrefs by lazy { getSharedPreferences("exmore_vault_ui",0) }
    private val appearance by lazy { com.exmore.app.v11.NeoAppearanceStore(applicationContext).load() }
    private fun arabic()=when(appearance.language){
        com.exmore.app.v11.NeoLanguage.ARABIC->true
        com.exmore.app.v11.NeoLanguage.ENGLISH->false
        else->resources.configuration.locales[0].language=="ar"
    }
    private val handler=Handler(Looper.getMainLooper())
    private val idle=Runnable { lock() }
    private var clipboardToken:String?=null
    private val clearClip=Runnable { clearOwnedClipboard() }
    private var exportRequested=false
    private var resetDigest:String?=null
    private val resetConfirmation=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){result->
        val expected=resetDigest;resetDigest=null
        if(result.resultCode==android.app.Activity.RESULT_OK&&expected!=null)lifecycleScope.launch{
            transferMessage=try{
                withContext(Dispatchers.IO){store.resetAfterDeviceConfirmation(expected)}
                moveToken=null;generation++
                l("تمت إعادة التأسيس. النسخة القديمة محفوظة مشفرة ولا يمكن فتحها دون مفتاحها.","Vault reset. The old encrypted copy is retained and needs its recovery key.")
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){l("تعذر إعادة التأسيس؛ لم يتم تأكيد حذف الخزنة","Reset not confirmed")}
        }
    }
    private fun requestReset(expected:String){
        val manager=getSystemService(android.app.KeyguardManager::class.java)
        @Suppress("DEPRECATION") val request=manager?.createConfirmDeviceCredentialIntent("ExMore Vault",l("تأكيد إعادة التأسيس","Confirm vault reset"))
        if(request==null){transferMessage=l("يجب إعداد قفل الهاتف لتأكيد إعادة التأسيس","Set a device screen lock before resetting");return}
        resetDigest=expected;resetConfirmation.launch(request)
    }
    private var moveToken by mutableStateOf<String?>(null)
    private var attachmentTarget:String?=null
    private var pendingAttachment by mutableStateOf<android.net.Uri?>(null)
    private val attachmentPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        pendingAttachment=uri
        if(uri==null)attachmentTarget=null
    }
    private var transferMessage by mutableStateOf("")
    private val exportPicker=registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){ uri->
        val requested=exportRequested;exportRequested=false
        if(uri!=null&&requested) lifecycleScope.launch {
            transferMessage=try {
                withContext(Dispatchers.IO){
                    val data=store.portableCiphertext()
                    VaultBackupBridge.validatePortable(data)
                    requireNotNull(contentResolver.openOutputStream(uri,"wt")).use{it.write(data)}
                    requireNotNull(contentResolver.openInputStream(uri)).use{input->
                        val digest=java.security.MessageDigest.getInstance("SHA-256")
                        val buffer=ByteArray(65536);var total=0
                        while(true){val n=input.read(buffer);if(n<0)break;total+=n;require(total<=data.size);digest.update(buffer,0,n)}
                        require(total==data.size && digest.digest().contentEquals(java.security.MessageDigest.getInstance("SHA-256").digest(data)))
                    }
                    VaultSecurityHistory.recordBackup(applicationContext,VaultSecurityHistory.receipt(data),VaultSecurityHistory.Destination.STANDALONE)
                }
                l("تم تصدير الخزنة المشفرة والتحقق من الملف","Encrypted vault exported and verified")
            }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){l("تعذر تأكيد تصدير الخزنة","Vault export not confirmed")}
        }
    }
    private val importPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null&&!store.exists())lifecycleScope.launch{
            transferMessage=try{
                withContext(Dispatchers.IO){
                    val data=requireNotNull(contentResolver.openInputStream(uri)).use{input->
                        val out=java.io.ByteArrayOutputStream();val b=ByteArray(65536)
                        while(true){val n=input.read(b);if(n<0)break;require(out.size()+n<=12*1024*1024);out.write(b,0,n)}
                        out.toByteArray()
                    }
                    VaultBackupBridge.stage(applicationContext,data)
                }
                generation++;l("أدخل مفتاح الاستعادة لإكمال الاستيراد","Enter recovery key to complete import")
            }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){l("تعذر تجهيز الملف","Unable to stage vault file")}
        }
    }
    private fun armIdle(){
        handler.removeCallbacks(idle)
        val seconds=uiPrefs.getInt("idle",60)
        if(active&&session!=null&&seconds>0)handler.postDelayed(idle,seconds*1000L)
    }
    override fun onUserInteraction(){super.onUserInteraction();armIdle()}
    private fun copySecret(value:String){
        val token=java.util.UUID.randomUUID().toString()
        val clipboard=getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip=ClipData.newPlainText("ExMore Vault",value)
        clip.description.extras=android.os.PersistableBundle().apply{
            putBoolean("android.content.extra.IS_SENSITIVE",true);putString("exmore_clip_token",token)
        }
        clipboard.setPrimaryClip(clip);clipboardToken=token
        handler.removeCallbacks(clearClip);handler.postDelayed(clearClip,30_000)
    }
    private fun pasteRecovery():String? = runCatching {
        val clipboard=getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.primaryClip?.takeIf{it.itemCount>0}?.getItemAt(0)?.text?.toString()?.takeIf{it.length<=100}
    }.getOrNull()
    private fun clearOwnedClipboard(){
        val token=clipboardToken?:return
        runCatching {
            val clipboard=getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            if(clipboard.primaryClipDescription?.extras?.getString("exmore_clip_token")==token){
                if(android.os.Build.VERSION.SDK_INT>=28)clipboard.clearPrimaryClip()
                else clipboard.setPrimaryClip(ClipData.newPlainText("",""))
                clipboardToken=null
            }
        }
    }
    private fun lock(){
        handler.removeCallbacks(idle);clearOwnedClipboard()
        operationEpoch++;generation++;authSignal?.cancel();authSignal=null;session?.fill(0);session=null
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if(!com.exmore.app.BuildConfig.VAULT_PREVIEW_ENABLED){finish();return}
        settingsEntry=intent.getBooleanExtra(EXTRA_OPEN_SETTINGS,false)
        moveToken=intent.getStringExtra(VaultNoteMove.EXTRA)?.takeIf{VaultNoteMove.valid(it)}
        setContent {
            val prefs=uiPrefs
            var theme by remember{mutableStateOf(prefs.getString("theme","dark") ?: "dark")}
            val systemDark=androidx.compose.foundation.isSystemInDarkTheme()
            val appAppearance=remember{com.exmore.app.v11.V11UiSettingsStore(applicationContext).load()}
            val dark=theme=="dark" || ((theme=="system"||theme=="app") && when(appAppearance.premiumBrightness.name){"DARK"->true;"LIGHT"->false;else->systemDark})
            val navy=Color(0xFF071F45);val gold=Color(0xFFD4AF65)
            MaterialTheme(colorScheme=if(dark)darkColorScheme(primary=gold,onPrimary=navy,background=navy,surface=Color(0xFF142F52)) else lightColorScheme(primary=navy,secondary=Color(0xFF987039))){
                val rtl=when(appearance.uiDirection){
                    com.exmore.app.v11.NeoDirection.RTL->true
                    com.exmore.app.v11.NeoDirection.LTR->false
                    else->arabic()
                }
                CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides
                    if(rtl)androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr){
                    Surface(Modifier.fillMaxSize()){
                        key(generation){val unlocked=session
                            if(unlocked==null) Gate() else Records(unlocked,theme){theme=it;prefs.edit().putString("theme",it).apply()}
                        }
                    }
                }
            }
        }
    }
    override fun onNewIntent(intent:android.content.Intent){super.onNewIntent(intent);lock();settingsEntry=intent.getBooleanExtra(EXTRA_OPEN_SETTINGS,false);VaultNoteMove.cancel(moveToken);moveToken=intent.getStringExtra(VaultNoteMove.EXTRA)?.takeIf{VaultNoteMove.valid(it)};setIntent(intent)}
    override fun onResume(){super.onResume();active=true;clearOwnedClipboard();armIdle()}
    override fun onPause(){active=false;lock();super.onPause()}
    override fun onDestroy(){lock();if(isFinishing)VaultNoteMove.cancel(moveToken);handler.removeCallbacks(clearClip);super.onDestroy()}
    private fun l(ar:String,en:String)=if(arabic())ar else en
    @Composable private fun CredentialInput(kind:VaultCredential,value:String,change:(String)->Unit,title:String,enabled:Boolean,setup:Boolean=false,pinLength:Int=32){
        if(kind==VaultCredential.PATTERN){
            Text(title,style=MaterialTheme.typography.titleMedium)
            VaultPatternInput(Modifier.size(232.dp).testTag("vault_pattern_input"),enabled=enabled,showPath=setup){change(it.joinToString(""))}
            Text(if(value.isNotEmpty())l("تم إدخال النمط","Pattern entered")else l("اربط 6 نقاط مختلفة على الأقل","Connect at least 6 different dots"),style=MaterialTheme.typography.bodySmall)
        }else OutlinedTextField(value,{input->
            change(if(kind==VaultCredential.PIN)input.mapNotNull{it.digitToIntOrNull()?.toString()}.joinToString("").take(pinLength)else input.take(256))
        },label={Text(title)},enabled=enabled,singleLine=true,
            visualTransformation=if(setup&&kind==VaultCredential.PIN)VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions=KeyboardOptions(keyboardType=if(kind==VaultCredential.PIN)KeyboardType.NumberPassword else KeyboardType.Password),
            modifier=Modifier.fillMaxWidth().testTag("vault_credential_input"))
    }
    @Composable private fun PinLengthPicker(length:Int,enabled:Boolean,change:(Int)->Unit){
        var menu by remember{mutableStateOf(false)}
        Text(l("عدد أرقام PIN","PIN length"),style=MaterialTheme.typography.labelLarge)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically){
            listOf(4,6,8).forEach{n->FilterChip(selected=length==n,onClick={change(n)},enabled=enabled,label={Text(n.toString())},modifier=Modifier.testTag("vault_pin_length_$n"))}
            Box{
                OutlinedButton(enabled=enabled,onClick={menu=true}){Text(if(length in listOf(4,6,8))l("أخرى","Other")else length.toString())}
                DropdownMenu(expanded=menu,onDismissRequest={menu=false},modifier=Modifier.heightIn(max=280.dp)){
                    (4..32).filterNot{it in listOf(4,6,8)}.forEach{n->DropdownMenuItem(text={Text(n.toString())},onClick={change(n);menu=false})}
                }
            }
        }
        Text(if(length==4)l("4 أرقام أقل أمانًا؛ نوصي بـ 6 أرقام أو أكثر.","4 digits are less secure; 6 or more are recommended.")else l("سيُطلب نفس الرمز عند فتح الخزنة.","Use the same PIN to unlock the vault."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
    @Composable private fun VaultGateBrand(){
        Column(Modifier.fillMaxWidth().padding(vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)){
            Box(Modifier.size(86.dp).background(Brush.linearGradient(listOf(Color(0xFF17385F),Color(0xFF071F45))),RoundedCornerShape(25.dp)),contentAlignment=Alignment.Center){
                Icon(painterResource(com.exmore.app.R.drawable.exmore_vault_glyph),null,Modifier.size(59.dp),tint=Color.Unspecified)
            }
            Text("ExMore Vault",style=MaterialTheme.typography.headlineMedium)
            Text(l("مساحتك الخاصة • مشفرة على جهازك","Your private space • encrypted on your device"),style=MaterialTheme.typography.bodyMedium,textAlign=TextAlign.Center,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    @Composable private fun Gate(){
        val scope=rememberCoroutineScope();val request=generation
        var existing by remember{mutableStateOf(store.exists())}
        var recoveryMode by remember{mutableStateOf(false)}
        var resetDialog by remember{mutableStateOf(false)}
        var resetPhrase by remember{mutableStateOf("")}
        var safetyCopies by remember{mutableStateOf(false)}
        if(safetyCopies){
            VaultSafetyCopiesScreen(null,{safetyCopies=false},{generation++},::l)
            return
        }
        var emptyReview by remember{mutableStateOf(false)}
        if(emptyReview){
            val epoch=operationEpoch
            VaultSyncReviewScreen(null,{emptyReview=false},{generation++},::l){active&&operationEpoch==epoch}
            return
        }
        val pendingRestore=remember { !existing && VaultBackupBridge.hasPending(this) }
        var restorePending by remember{mutableStateOf(pendingRestore)}
        var discardPending by remember{mutableStateOf(false)}
        var kind by remember{mutableStateOf(runCatching{store.credential()}.getOrDefault(VaultCredential.PIN))}
        var secret by remember{mutableStateOf("")};var confirm by remember{mutableStateOf("")}
        var recovery by remember{mutableStateOf("")};var generated by remember{mutableStateOf("")}
        var saved by remember{mutableStateOf(false)}
        var recoveryConfirm by remember{mutableStateOf("")}
        var busy by remember{mutableStateOf(false)}
        var error by remember{mutableStateOf("")}
        var info by remember{mutableStateOf("")}
        var step by remember{mutableIntStateOf(0)}
        var pinLength by remember{mutableIntStateOf(6)}
        val setup=!existing||recoveryMode
        val newVault=setup&&!existing&&!restorePending
        fun previous(){
            if(busy)return
            if(setup&&step>0){
                step--;error="";info=""
                if(step<2)confirm=""
                if(step==2){saved=false;recoveryConfirm=""}
            }else finish()
        }
        BackHandler(enabled=setup&&step>0||busy){previous()}
        val scroll=rememberScrollState()
        LaunchedEffect(step){scroll.scrollTo(0)}
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(scroll).padding(horizontal=20.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
            TextButton(enabled=!busy,onClick={previous()}){Text(l("رجوع","Back"))}
            VaultGateBrand()
            if(setup){
                val total=if(newVault)4 else 2
                LinearProgressIndicator(progress={((step+1).toFloat()/total).coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
                Text(l("الخطوة ${step+1} من $total","Step ${step+1} of $total"),style=MaterialTheme.typography.labelMedium)
            }
            Text(if(!setup)l("فتح الخزنة","Unlock vault")else when(step){0->l("اختيار وسيلة الحماية","Choose your protection");1->l("تأكيد رمز الخزنة","Confirm vault credential");2->l("احفظ مفتاح الاستعادة","Save recovery key");else->l("تأكيد مفتاح الاستعادة","Confirm recovery key")},style=MaterialTheme.typography.titleLarge)
            if(setup&&step==0) {
                VaultCredential.entries.forEach{k->
                    OutlinedCard(onClick={if(kind!=k){kind=k;secret="";confirm="";error=""}},modifier=Modifier.fillMaxWidth().testTag("vault_kind_${k.name}"),enabled=!busy){
                        Row(Modifier.fillMaxWidth().padding(10.dp),verticalAlignment=Alignment.CenterVertically){
                            RadioButton(kind==k,onClick=null)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)){
                                Text(when(k){VaultCredential.PATTERN->l("النمط","Pattern");VaultCredential.PIN->"PIN";VaultCredential.PASSWORD->l("كلمة مرور","Password")},style=MaterialTheme.typography.titleMedium)
                                Text(when(k){VaultCredential.PATTERN->l("شبكة 3 × 3","3 × 3 grid");VaultCredential.PIN->l("من 4 إلى 32 رقمًا","4–32 digits");VaultCredential.PASSWORD->l("12 حرفًا على الأقل","At least 12 characters")},style=MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                if(kind==VaultCredential.PIN)PinLengthPicker(pinLength,!busy){if(pinLength!=it){pinLength=it;secret="";confirm=""}}
            }
            if(transferMessage.isNotBlank())Text(transferMessage,style=MaterialTheme.typography.bodySmall)
            if(!existing && step==0 && VaultSync.enabled(this@VaultActivity))TextButton(enabled=!busy,onClick={emptyReview=true}){Text(l("مراجعة النسخ السحابية المجهزة","Review staged cloud revisions"))}
            if(!existing&&step==0)OutlinedButton(onClick={importPicker.launch(arrayOf("application/octet-stream","application/json","*/*"))},enabled=!busy){Text(l("استيراد خزنة مشفرة","Import encrypted vault"))}
            if(!existing && pendingRestore && step==0) {
                Row(verticalAlignment=Alignment.CenterVertically){Checkbox(restorePending,{restorePending=it;step=0;secret="";confirm="";generated="";saved=false;recoveryConfirm=""},enabled=!busy);Text(l("استعادة الخزنة من النسخة المجهزة","Restore staged vault"))}
                TextButton(enabled=!busy,onClick={discardPending=true}){Text(l("إلغاء النسخة المجهزة","Discard staged copy"))}
                if(discardPending)AlertDialog(onDismissRequest={discardPending=false},title={Text(l("إلغاء تجهيز الاستعادة؟","Discard staged restore?"))},
                    text={Text(l("لن يُحذف ملف النسخة الاحتياطية الأصلي.","The original backup file is not deleted."))},
                    confirmButton={TextButton(onClick={VaultBackupBridge.discardPending(applicationContext);discardPending=false;generation++}){Text(l("تأكيد","Confirm"))}},
                    dismissButton={TextButton(onClick={discardPending=false}){Text(l("إلغاء","Cancel"))}})
            }
            if((recoveryMode||restorePending)&&step==0){
                OutlinedTextField(recovery,{recovery=it.take(100)},label={Text(l("مفتاح الاستعادة","Recovery key"))},visualTransformation=PasswordVisualTransformation(),enabled=!busy,modifier=Modifier.fillMaxWidth())
                TextButton(enabled=!busy,onClick={pasteRecovery()?.let{recovery=it}}){Text(l("لصق مفتاح الاستعادة","Paste recovery key"))}
            }
            if(!setup||step==0||step==1) Card(Modifier.fillMaxWidth()){
                Column(Modifier.fillMaxWidth().padding(16.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)){
                    key(kind,step){
                        CredentialInput(kind,if(step==1)confirm else secret,{if(step==1)confirm=it else secret=it},if(step==1)l("أعد إدخال الرمز","Re-enter credential")else l("رمز الخزنة","Vault credential"),!busy,setup,if(setup)pinLength else 32)
                    }
                    if(setup&&step==1&&confirm.isNotEmpty()&&secret!=confirm)Text(l("الرمزان غير متطابقين","Credentials do not match"),color=MaterialTheme.colorScheme.error)
                }
            }
            if(newVault&&step==2){
                Card(Modifier.fillMaxWidth()){
                    Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                        Text(l("هذا المفتاح هو وسيلة استعادة بياناتك إذا نسيت الرمز.","This key recovers your data if you forget your credential."),style=MaterialTheme.typography.bodyMedium)
                        Text(generated,style=MaterialTheme.typography.titleMedium,textAlign=TextAlign.Center,modifier=Modifier.fillMaxWidth().testTag("vault_recovery_key"))
                        Button(enabled=!busy&&generated.isNotEmpty(),onClick={
                            runCatching{copySecret(generated)}.onSuccess{info=l("تم النسخ؛ يمكنك لصقه في الخطوة التالية. تُمسح الحافظة تلقائيًا.","Copied; paste it in the next step. Clipboard clears automatically.");error=""}.onFailure{error=l("تعذر النسخ","Copy failed")}
                        },modifier=Modifier.fillMaxWidth().testTag("vault_copy_recovery")){Text(l("نسخ مفتاح الاستعادة","Copy recovery key"))}
                        Text(l("دوّن المفتاح واحفظه خارج الخزنة في مكان آمن. لا ترسله لأي شخص. النسخ إلى الحافظة ليس نسخة احتياطية.","Write down and store the key securely outside the vault. Never share it. The clipboard is not a backup."),style=MaterialTheme.typography.bodySmall)
                        Row(verticalAlignment=Alignment.CenterVertically){Checkbox(saved,{saved=it},enabled=!busy,modifier=Modifier.testTag("vault_recovery_saved"));Text(l("احتفظت بالمفتاح في مكان آمن","I stored the key safely"))}
                    }
                }
            }
            if(newVault&&step==3){
                OutlinedTextField(recoveryConfirm,{recoveryConfirm=it.take(100)},label={Text(l("أعد إدخال مفتاح الاستعادة","Re-enter recovery key"))},enabled=!busy,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),modifier=Modifier.fillMaxWidth().testTag("vault_recovery_confirmation"))
                OutlinedButton(enabled=!busy,onClick={
                    val pasted=pasteRecovery()
                    if(pasted==null)error=l("الحافظة فارغة أو غير متاحة؛ ارجع وانسخ المفتاح مرة أخرى.","Clipboard unavailable; go back and copy the key again.")
                    else {recoveryConfirm=pasted;error=""}
                },modifier=Modifier.fillMaxWidth().testTag("vault_paste_recovery")){Text(l("لصق مفتاح الاستعادة","Paste recovery key"))}
                if(recoveryConfirm.isNotBlank())Text(if(VaultCrypto.recoveryMatches(generated,recoveryConfirm))l("المفتاح مطابق","Key matches")else l("المفتاح غير مطابق","Key does not match"),color=if(VaultCrypto.recoveryMatches(generated,recoveryConfirm))MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
            }
            val valid=VaultSetupFlow.canContinue(kind,secret,confirm,pinLength,setup,newVault,step,recovery,generated,saved,recoveryConfirm)
            Button(enabled=valid&&!busy,onClick={
                error="";info=""
                if(setup&&step==0){confirm="";step=1;return@Button}
                if(newVault&&step==1){if(generated.isEmpty())generated=VaultCrypto.recoveryKey();saved=false;step=2;return@Button}
                if(newVault&&step==2){recoveryConfirm="";step=3;return@Button}
                clearOwnedClipboard()
                busy=true;error="";val input=secret.toCharArray();secret="";confirm=""
                val rk=if(recoveryMode||restorePending)recovery else recoveryConfirm;recovery="";recoveryConfirm=""
                val mode=kind;val create=!existing;val recover=recoveryMode;val importing=restorePending;val originalRecovery=generated
                scope.launch{
                    var unlocked:ByteArray?=null
                    try{
                        // NonCancellable ensures a key produced on IO can always be wiped if the surface closes.
                        withContext(kotlinx.coroutines.NonCancellable+Dispatchers.IO){unlocked=if(create&&importing)VaultBackupBridge.importPending(applicationContext,rk,mode,input) else if(create)store.create(mode,input,originalRecovery,rk) else if(recover)store.recover(rk,mode,input) else store.unlock(input)}
                        val value=requireNotNull(unlocked)
                        if(active&&generation==request&&!isFinishing){session=value;armIdle();unlocked=null;generated=""}
                    }catch(e:kotlinx.coroutines.CancellationException){throw e}
                    catch(_:Exception){existing=store.exists();step=0;error=l("تعذر الفتح؛ تحقق من الرمز أو مهلة المحاولات","Unlock failed; check credential or retry delay")}
                    finally{unlocked?.fill(0);input.fill('\u0000');busy=false}
                }
            },modifier=Modifier.fillMaxWidth().testTag("vault_gate_next")){Text(if(!setup)l("فتح الخزنة","Unlock")else if(step==0||newVault&&step<3)l("متابعة","Continue")else l("حفظ وفتح","Save and unlock"))}
            if(existing && !setup && android.os.Build.VERSION.SDK_INT>=30){
                VaultPlatformAuth.Method.entries.filter{VaultPlatformAuth.enabled(this@VaultActivity,it)&&VaultPlatformAuth.supported(this@VaultActivity,it)}.forEach{method->
                    OutlinedButton(enabled=!busy,onClick={
                        busy=true
                        val signal=android.os.CancellationSignal();authSignal=signal
                        VaultPlatformAuth.unlock(this@VaultActivity,method,"ExMore Vault",l("إلغاء","Cancel"),signal){key->
                            if(authSignal===signal)authSignal=null
                            busy=false
                            if(key!=null && active && generation==request && !isFinishing&&!signal.isCanceled){session=key;armIdle()}
                            else {key?.fill(0);error=l("لم يكتمل التحقق؛ استخدم رمز الخزنة","Authentication incomplete; use the vault credential")}
                        }
                    },modifier=Modifier.fillMaxWidth()){Text(if(method==VaultPlatformAuth.Method.BIOMETRIC)l("فتح بالتحقق البيومتري","Unlock with biometrics")else l("فتح برمز الهاتف","Unlock with device credential"))}
                }
            }
            if(existing)TextButton(enabled=!busy,onClick={recoveryMode=!recoveryMode;step=0;secret="";confirm="";recovery="";generated="";saved=false;recoveryConfirm="";kind=runCatching{store.credential()}.getOrDefault(VaultCredential.PIN)}){Text(if(recoveryMode)l("عودة","Back") else l("نسيت الرمز؟","Forgot credential?"))}
            if(existing&&recoveryMode)TextButton(enabled=!busy,onClick={resetPhrase="";resetDialog=true}){Text(l("فقدت كل وسائل الاستعادة","I lost all recovery methods"),color=MaterialTheme.colorScheme.error)}
            if(!existing&&step==0)TextButton(enabled=!busy,onClick={safetyCopies=true}){Text(l("نسخ الأمان السابقة","Previous safety copies"))}
            if(resetDialog)AlertDialog(onDismissRequest={if(!busy){resetDialog=false;resetPhrase=""}},
                title={Text(l("إعادة تأسيس خزنة فارغة؟","Reset to an empty vault?"))},
                text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Text(l("لن تستعيد هذه العملية البيانات. سيُعزل المحتوى القديم مشفرًا، ويتوقف نسخه ومزامنته تلقائيًا. يلزم رمز قفل الهاتف للتأكيد. اكتب RESET للمتابعة.","This does not recover your data. The old vault stays encrypted and isolated; backup and sync opt-ins are turned off. Device credential confirmation is required. Type RESET to continue."))
                    OutlinedTextField(resetPhrase,{resetPhrase=it.take(10)},label={Text("RESET")},singleLine=true,enabled=!busy)
                }},
                confirmButton={TextButton(enabled=!busy&&resetPhrase=="RESET",onClick={
                    busy=true;resetDialog=false;resetPhrase=""
                    scope.launch{
                        try{val expected=withContext(Dispatchers.IO){com.exmore.app.backup.Neo4BackupFormat.sha256(store.portableCiphertext())};requestReset(expected)}
                        catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){error=l("تعذر تجهيز إعادة التأسيس","Could not prepare reset")}finally{busy=false}
                    }
                }){Text(l("تأكيد إعادة التأسيس","Confirm reset"),color=MaterialTheme.colorScheme.error)}},dismissButton={TextButton(onClick={resetDialog=false;resetPhrase=""}){Text(l("إلغاء","Cancel"))}})
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(info.isNotBlank())Text(info,color=MaterialTheme.colorScheme.primary)
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        }
    }
    @Composable private fun Records(keyBytes:ByteArray,theme:String,onTheme:(String)->Unit){
        val scope=rememberCoroutineScope()
        var items by remember{mutableStateOf<List<JSONObject>>(emptyList())}
        var loading by remember{mutableStateOf(true)};var failed by remember{mutableStateOf(false)}
        var revision by remember{mutableStateOf("")}
        var message by remember{mutableStateOf("")};var query by remember{mutableStateOf("")}
        var type by remember{mutableStateOf(VaultTemplate.NOTE)}
        var typeFilter by remember{mutableStateOf<VaultTemplate?>(null)}
        var sortByDate by remember{mutableStateOf(false)}
        var idleSeconds by remember{mutableIntStateOf(uiPrefs.getInt("idle",60))}
        var hidden by remember{mutableStateOf(uiPrefs.getBoolean("hidden",false))}
        var edit by remember{mutableStateOf<JSONObject?>(null)}
        var settings by remember{mutableStateOf(settingsEntry)};var trash by remember{mutableStateOf(false)}
        var securityCenter by remember{mutableStateOf(false)}
        var syncReview by remember{mutableStateOf(false)}
        var safetyCopies by remember{mutableStateOf(false)}
        var authRevision by remember{mutableIntStateOf(0)}
        var changeCredential by remember{mutableStateOf(false)}
        var busy by remember{mutableStateOf(false)}
        suspend fun persist(next:List<JSONObject>){
            val expected=revision
            revision=withContext(Dispatchers.IO){store.saveRecords(keyBytes,JSONArray().apply{next.forEach{put(it)}}.toString(),expected)}
            items=next
        }
        LaunchedEffect(Unit){try{
                val snapshot=withContext(Dispatchers.IO){store.readSnapshot(keyBytes)}
                revision=snapshot.revision
                val a=JSONArray(snapshot.records);val loaded=List(a.length()){a.getJSONObject(it)}
                val cutoff=System.currentTimeMillis()-30L*24*60*60*1000
                val retained=loaded.filterNot{it.optLong("deleted",0) in 1..cutoff}
                if(retained.size!=loaded.size)persist(retained)else items=loaded
            }
            catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){failed=true;message=l("تعذر قراءة الخزنة","Vault read failed")}finally{loading=false}}
        BackHandler{if(safetyCopies)safetyCopies=false else if(syncReview)syncReview=false else if(securityCenter)securityCenter=false else if(settings&&!settingsEntry)settings=false else {lock();finish()}}
        if(safetyCopies){
            VaultSafetyCopiesScreen(keyBytes,{safetyCopies=false},{lock()},::l)
            return
        }
        if(syncReview){
            val epoch=operationEpoch
            VaultSyncReviewScreen(keyBytes,{syncReview=false},{lock()},::l){active&&operationEpoch==epoch}
            return
        }
        if(securityCenter){
            VaultSecurityCenter(store,keyBytes,idleSeconds,{securityCenter=false},{lock()},::l)
            return
        }
        val moving=moveToken
        if(moving!=null && !loading && !failed){
            AlertDialog(onDismissRequest={if(!busy){VaultNoteMove.cancel(moving);moveToken=null}},
                title={Text(l("تأكيد النقل المشفر","Confirm encrypted move"))},
                text={Text(l("سيتم التحقق من الملاحظة ومرفقاتها وسجلها داخل الخزنة قبل حذف الأصل. إذا تعذر الحذف سيبقى الأصل.","The note, media and history are verified in the vault before removing the original. If removal fails, the original remains."))},
                confirmButton={TextButton(enabled=!busy,onClick={
                    busy=true
                    val stable=keyBytes.copyOf()
                    val epoch=operationEpoch
                    scope.launch{
                        try{
                            val outcome=withContext(Dispatchers.IO){VaultNoteMove.execute(applicationContext,moving,stable){active&&operationEpoch==epoch}}
                            moveToken=null
                            transferMessage=when(outcome){
                                VaultNoteMove.Result.MOVED->l("تم النقل والتحقق؛ حُذف الأصل","Move verified; original removed")
                                VaultNoteMove.Result.COPIED_SOURCE_RETAINED->l("حُفظت النسخة المشفرة؛ الأصل ما زال موجودًا","Encrypted copy saved; original retained")
                                VaultNoteMove.Result.MOVED_CLEANUP_REVIEW->l("تم النقل؛ بعض آثار الأصل تحتاج مراجعة","Moved; some source traces need review")
                            }
                            lock()
                        }catch(e:kotlinx.coroutines.CancellationException){throw e}
                        catch(_:Exception){VaultNoteMove.cancel(moving);moveToken=null;message=l("لم يكتمل النقل؛ تحقق من المسودات والروابط وحجم المرفقات. لم يُحذف الأصل عند فشل النسخ.","Move incomplete; check drafts, links and attachment sizes. Copy failures do not delete the original.")}
                        finally{stable.fill(0);busy=false}
                    }
                }){Text(l("نقل","Move"))}},
                dismissButton={TextButton(enabled=!busy,onClick={VaultNoteMove.cancel(moving);moveToken=null}){Text(l("إلغاء","Cancel"))}})
        }
        val attachmentUri=pendingAttachment
        if(attachmentUri!=null && !loading && !failed) {
            AlertDialog(onDismissRequest={if(!busy){pendingAttachment=null;attachmentTarget=null}},
                title={Text(l("إضافة مرفق مشفر","Add encrypted attachment"))},
                text={Text(l("سيُحفظ الملف داخل الخزنة بعد التشفير. الحد الأقصى للملف 2 ميجابايت. لن يُحذف الملف الأصلي.","The file will be encrypted inside the vault. Limit: 2 MiB per file. The original file is not deleted."))},
                confirmButton={TextButton(enabled=!busy,onClick={
                    busy=true
                    val target=attachmentTarget
                    scope.launch {
                        try{
                            val record=requireNotNull(items.firstOrNull{it.optString("id")==target&&it.optLong("deleted",0)==0L})
                            val attachment=withContext(Dispatchers.IO){VaultAttachment.read(contentResolver,attachmentUri)}
                            val current=record.optJSONArray("attachments")?:JSONArray()
                            require(current.length()<4)
                            val next=JSONObject(record.toString()).put("attachments",JSONArray(current.toString()).put(attachment)).put("updated",System.currentTimeMillis())
                            persist(items.map{if(it.optString("id")==target)next else it})
                            pendingAttachment=null;attachmentTarget=null
                            message=l("تم حفظ المرفق مشفرًا","Attachment saved encrypted")
                        }catch(e:kotlinx.coroutines.CancellationException){throw e}
                        catch(_:Exception){message=l("تعذر حفظ المرفق؛ لم تتغير النسخة الأصلية","Attachment not saved; original file unchanged");pendingAttachment=null;attachmentTarget=null}
                        finally{busy=false}
                    }
                }){Text(l("إضافة","Add"))}},dismissButton={TextButton(enabled=!busy,onClick={pendingAttachment=null;attachmentTarget=null}){Text(l("إلغاء","Cancel"))}})
        }
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){TextButton(onClick={lock();finish()}){Text(l("رجوع","Back"))};Text("ExMore Vault",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge);IconButton(onClick={lock()}){Icon(Icons.Rounded.Lock,l("قفل","Lock"))}}
            if(settings)Text(l("إعدادات الخزنة","Vault settings"),style=MaterialTheme.typography.headlineSmall)
            if(!settingsEntry)Row{TextButton(onClick={settings=!settings}){Text(if(settings)l("السجلات","Records")else l("الإعدادات","Settings"))};if(!settings)TextButton(onClick={trash=!trash}){Text(if(trash)l("السجلات","Records") else l("المهملات","Trash"))}}
            if(settings){
                OutlinedButton(enabled=!busy&&!loading&&!failed,onClick={securityCenter=true},modifier=Modifier.fillMaxWidth()){
                    Text(l("مركز أمان الخزنة","Vault security center"))
                }
                OutlinedButton(enabled=!busy&&!loading&&!failed,onClick={syncReview=true},modifier=Modifier.fillMaxWidth()){
                    Text(l("مراجعة مزامنة الخزنة","Review vault sync"))
                }
                OutlinedButton(enabled=!busy&&!loading&&!failed,onClick={safetyCopies=true},modifier=Modifier.fillMaxWidth()){Text(l("نسخ الأمان السابقة","Previous safety copies"))}
                listOf("dark" to l("داكن","Dark"),"light" to l("فاتح","Light"),"app" to l("اتباع مظهر ExMore","Follow ExMore")).forEach{(id,name)->Row(verticalAlignment=Alignment.CenterVertically){RadioButton(theme==id,{onTheme(id)});Text(name)}}
                key(authRevision) {
                    VaultPlatformAuth.Method.entries.forEach{method->
                        val enabled=VaultPlatformAuth.enabled(this@VaultActivity,method)
                        val available=VaultPlatformAuth.supported(this@VaultActivity,method)
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Text(if(method==VaultPlatformAuth.Method.BIOMETRIC)l("التحقق البيومتري للهاتف","Phone biometrics") else l("رمز قفل الهاتف","Device credential"),Modifier.weight(1f))
                            Switch(enabled,enabled=!busy&&(available||enabled),onCheckedChange={v->
                                if(!v){runCatching{VaultPlatformAuth.disable(this@VaultActivity,method)};authRevision++}
                                else if(android.os.Build.VERSION.SDK_INT>=30){
                                    busy=true;val request=generation
                                    val signal=android.os.CancellationSignal();authSignal=signal
                                    VaultPlatformAuth.enroll(this@VaultActivity,method,"ExMore Vault",l("إلغاء","Cancel"),signal,
                                        {session?.takeIf{active&&generation==request}},
                                        {ok->if(authSignal===signal)authSignal=null;busy=false;authRevision++;if(!ok)message=l("لم يتم تفعيل وسيلة الفتح","Unlock method not enabled")})
                                }
                            })
                        }
                    }
                }
                Text(l("رمز الهاتف يسمح لأي شخص يعرفه بفتح الخزنة. التحقق البيومتري يقبل وسائل Android القوية المسجلة.","Anyone who knows the device credential can open the vault if enabled. Biometrics use enrolled strong Android methods."),style=MaterialTheme.typography.bodySmall)
                TextButton(enabled=!busy,onClick={changeCredential=true}){Text(l("تغيير رمز الخزنة","Change vault credential"))}
                var idleMenu by remember{mutableStateOf(false)}
                Box{OutlinedButton(onClick={idleMenu=true}){Text(l("القفل عند عدم الاستخدام: ","Inactivity lock: ")+if(idleSeconds==0)l("عند المغادرة","On exit")else "${idleSeconds}s")}
                    DropdownMenu(idleMenu,{idleMenu=false}){listOf(0,30,60,180,300).forEach{seconds->DropdownMenuItem(text={Text(if(seconds==0)l("عند المغادرة","On exit")else "${seconds}s")},onClick={idleSeconds=seconds;uiPrefs.edit().putInt("idle",seconds).apply();idleMenu=false;armIdle()})}}}
                Row(verticalAlignment=Alignment.CenterVertically){Text(l("إخفاء أيقونة الملاحظات","Hide Notes entry"),Modifier.weight(1f));Switch(hidden,{v->hidden=v;uiPrefs.edit().putBoolean("hidden",v).apply()})}
                Text(l("يمكن فتح الخزنة من قسم إعدادات الخزنة عند إخفاء الأيقونة.","Open Vault settings from ExMore Settings if the Notes entry is hidden."),style=MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled=!busy,onClick={exportRequested=true;exportPicker.launch("ExMore-Vault-${System.currentTimeMillis()}.vault")}){Text(l("تصدير خزنة مشفرة","Export encrypted vault"))}
            }
            if(!settings){
            OutlinedTextField(query,{query=it},label={Text(l("بحث داخلي","Search vault"))},singleLine=true,modifier=Modifier.fillMaxWidth())
            Row{
                TextButton(onClick={sortByDate=!sortByDate}){Text(if(sortByDate)l("الأحدث","Newest")else l("الاسم","Name"))}
                var filterMenu by remember{mutableStateOf(false)}
                Box{TextButton(onClick={filterMenu=true}){Text(typeFilter?.let(::template)?:l("كل الأنواع","All types"))}
                    DropdownMenu(filterMenu,{filterMenu=false}){
                        DropdownMenuItem(text={Text(l("كل الأنواع","All types"))},onClick={typeFilter=null;filterMenu=false})
                        VaultTemplate.entries.forEach{k->DropdownMenuItem(text={Text(template(k))},onClick={typeFilter=k;filterMenu=false})}
                    }}
            }
            if(!trash){
                var menu by remember{mutableStateOf(false)}
                Box{OutlinedButton(onClick={menu=true}){Text(template(type))};DropdownMenu(menu,{menu=false}){VaultTemplate.entries.forEach{k->DropdownMenuItem(text={Text(template(k))},onClick={type=k;menu=false})}}}
                Button(enabled=!busy&&!loading&&!failed,onClick={edit=JSONObject().put("id",java.util.UUID.randomUUID().toString()).put("type",type.name)},modifier=Modifier.fillMaxWidth()){Text(l("إضافة سجل","Add record"))}
            }
            if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
            items.filter{(it.optLong("deleted",0)>0)==trash&&(typeFilter==null||it.optString("type")==typeFilter?.name)&&
                (it.optString("title").contains(query,true)||it.optString("category").contains(query,true))}
                .let{if(sortByDate)it.sortedByDescending{r->r.optLong("updated",0)}else it.sortedBy{r->r.optString("title").lowercase()}}.forEach{record->
                Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Text(record.optString("icon","🔒"))
                        Text(record.optString("title"),Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                        val tint=runCatching{Color(android.graphics.Color.parseColor(record.optString("color","#D4AF65")))}.getOrDefault(Color(0xFFD4AF65))
                        Surface(Modifier.size(14.dp),shape=androidx.compose.foundation.shape.CircleShape,color=tint){}
                    }
                    record.optString("category").takeIf{it.isNotBlank()}?.let{Text(it,style=MaterialTheme.typography.bodySmall)}
                    Row{
                        if(!trash)TextButton(enabled=!busy,onClick={edit=JSONObject(record.toString())}){Text(l("فتح","Open"))}
                        if(!trash)TextButton(enabled=!busy&&!failed,onClick={
                            attachmentTarget=record.optString("id")
                            attachmentPicker.launch(arrayOf("*/*"))
                        }){Text(l("مرفق","Attach"))}
                        TextButton(enabled=!busy&&!failed,onClick={busy=true;scope.launch{try{persist(items.map{if(it.optString("id")==record.optString("id"))JSONObject(it.toString()).put("deleted",if(trash)0L else System.currentTimeMillis())else it})}
                            catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){message=l("تعذر الحفظ","Save failed")}finally{busy=false}}}){Text(if(trash)l("استعادة","Restore") else l("حذف","Delete"))}
                    }
                }}
            }
            }
            if(message.isNotBlank())Text(message,color=MaterialTheme.colorScheme.error)
            if(transferMessage.isNotBlank())Text(transferMessage,style=MaterialTheme.typography.bodySmall)
        }
        if(changeCredential){
            var kind by remember{mutableStateOf(VaultCredential.PIN)}
            var secret by remember{mutableStateOf("")}
            var confirm by remember{mutableStateOf("")}
            var pinLength by remember{mutableIntStateOf(6)}
            var confirming by remember{mutableStateOf(false)}
            AlertDialog(onDismissRequest={if(!busy)changeCredential=false},title={Text(l("تغيير رمز الخزنة","Change vault credential"))},
                text={Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState())){
                    if(!confirming){
                        VaultCredential.entries.forEach{k->Row(verticalAlignment=Alignment.CenterVertically){RadioButton(kind==k,{kind=k;secret="";confirm=""},enabled=!busy);Text(when(k){VaultCredential.PATTERN->l("النمط","Pattern");VaultCredential.PIN->"PIN";VaultCredential.PASSWORD->l("كلمة مرور","Password")})}}
                        if(kind==VaultCredential.PIN)PinLengthPicker(pinLength,!busy){pinLength=it;secret="";confirm=""}
                    }
                    key(kind,confirming){CredentialInput(kind,if(confirming)confirm else secret,{if(confirming)confirm=it else secret=it},if(confirming)l("تأكيد الرمز","Confirm credential")else l("الرمز الجديد","New credential"),!busy,true,pinLength)}
                    if(confirming&&confirm.isNotEmpty()&&confirm!=secret)Text(l("الرمزان غير متطابقين","Credentials do not match"),color=MaterialTheme.colorScheme.error)
                }},
                confirmButton={TextButton(enabled=!busy&&kind.valid(secret.toCharArray())&&(kind!=VaultCredential.PIN||secret.length==pinLength)&&(!confirming||secret==confirm),onClick={
                    if(!confirming){confirming=true;confirm="";return@TextButton}
                    busy=true;val input=secret.toCharArray();secret="";confirm=""
                    scope.launch{try{withContext(Dispatchers.IO){store.changeCredential(keyBytes,kind,input)};changeCredential=false;message=l("تم تغيير الرمز","Credential changed")}
                        catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){message=l("تعذر تغيير الرمز","Credential change failed")}finally{input.fill('\u0000');busy=false}}
                }){Text(if(confirming)l("حفظ","Save")else l("متابعة","Continue"))}},dismissButton={TextButton(enabled=!busy,onClick={if(confirming){confirming=false;confirm=""}else changeCredential=false}){Text(if(confirming)l("رجوع","Back")else l("إلغاء","Cancel"))}})
        }
        edit?.let{record->
            var title by remember(record){mutableStateOf(record.optString("title"))}
            var category by remember(record){mutableStateOf(record.optString("category"))}
            var color by remember(record){mutableStateOf(record.optString("color","#D4AF65"))}
            var symbol by remember(record){mutableStateOf(record.optString("icon","🔒"))}
            val fields=remember(record){mutableStateListOf<VaultField>().apply{addAll(VaultField.initial(record))}}
            var showSourceArchive by remember(record){mutableStateOf(false)}
            val attachments=remember(record){mutableStateListOf<JSONObject>().apply{val a=record.optJSONArray("attachments")?:JSONArray();repeat(a.length()){add(a.getJSONObject(it))}}}
            var previewAttachment by remember{mutableStateOf<JSONObject?>(null)}
            AlertDialog(onDismissRequest={if(!busy)edit=null},title={Text(l("سجل سري","Secret record"))},
                text={Column(Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    OutlinedTextField(title,{title=it.take(200)},label={Text(l("العنوان","Title"))},modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(category,{category=it.take(100)},label={Text(l("التصنيف","Category"))},modifier=Modifier.fillMaxWidth())
                    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        listOf("#D4AF65","#6A9BCB","#65AB8E","#B67EAD","#C87764").forEach{hex->
                            Surface(onClick={color=hex},modifier=Modifier.size(30.dp),shape=androidx.compose.foundation.shape.CircleShape,color=Color(android.graphics.Color.parseColor(hex)),
                                border=if(color==hex)androidx.compose.foundation.BorderStroke(2.dp,MaterialTheme.colorScheme.onSurface)else null){}
                        }
                    }
                    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                        listOf("🔒","🔑","💳","📄","📝").forEach{icon->FilterChip(symbol==icon,{symbol=icon},{Text(icon)})}
                    }
                    fields.forEachIndexed{index,field->key(field.id){
                        VaultFieldEditor(field,busy,{fields[index]=it},{fields.removeAt(index)},
                            {copySecret(it)}, {l("نسخ","Copy")},{l("إظهار / إخفاء","Reveal / hide")},{l("توليد كلمة مرور","Generate password")})
                    }}
                    if(record.has("sourceArchive"))TextButton(onClick={showSourceArchive=true}){Text(l("الأصل وسجل التعديلات المشفر","Encrypted original and revision history"))}
                    if(attachments.isNotEmpty())Text(l("المرفقات المشفرة","Encrypted attachments"),style=MaterialTheme.typography.titleSmall)
                    attachments.forEachIndexed{index,attachment->
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Text(attachment.optString("name"),Modifier.weight(1f),maxLines=2)
                            TextButton(onClick={previewAttachment=attachment}){Text(l("عرض","View"))}
                            TextButton(enabled=!busy,onClick={attachments.removeAt(index)}){Text(l("إزالة","Remove"))}
                        }
                    }
                    var addMenu by remember{mutableStateOf(false)}
                    Box{TextButton(enabled=!busy&&fields.size<40,onClick={addMenu=true}){Text(l("إضافة حقل","Add field"))}
                        DropdownMenu(addMenu,{addMenu=false}){
                            VaultFieldType.entries.filter{it!=VaultFieldType.ATTACHMENT}.forEach{k->DropdownMenuItem(text={Text(k.name)},onClick={fields.add(VaultField.new(k));addMenu=false})}
                        }}
                }},
                confirmButton={TextButton(enabled=!busy&&!failed&&title.isNotBlank()&&fields.all{it.name.isNotBlank()},onClick={busy=true;scope.launch{try{
                    val updated=JSONObject(record.toString()).removeLegacyValue().put("title",title).put("category",category).put("color",color).put("icon",symbol)
                        .put("fields",JSONArray().apply{fields.forEach{put(it.json())}}).put("attachments",JSONArray().apply{attachments.forEach{put(it)}}).put("updated",System.currentTimeMillis())
                    persist(items.filterNot{it.optString("id")==updated.optString("id")}+updated);edit=null
                }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){message=l("تعذر حفظ السجل","Record save failed")}finally{busy=false}}}){Text(l("حفظ","Save"))}},
                dismissButton={TextButton(enabled=!busy,onClick={edit=null}){Text(l("إلغاء","Cancel"))}})
            if(showSourceArchive){
                val archive=record.getJSONObject("sourceArchive")
                AlertDialog(onDismissRequest={showSourceArchive=false},title={Text(l("الأصل وسجل التعديلات","Original and revisions"))},
                    text={Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState())){
                        Text(archive.optString("date"));Text(archive.optString("title"));Text(archive.optString("details"))
                        val versions=archive.optJSONArray("history")?:JSONArray()
                        repeat(versions.length()){i->val version=versions.getJSONObject(i);HorizontalDivider();Text(java.util.Date(version.optLong("savedAt")).toString());Text(version.optString("title"));Text(version.optString("details"))}
                    }},confirmButton={TextButton(onClick={showSourceArchive=false}){Text(l("إغلاق","Close"))}})
            }
            previewAttachment?.let{attachment->
                AlertDialog(onDismissRequest={previewAttachment=null},title={Text(attachment.optString("name"))},
                    text={VaultAttachmentPreview(attachment,l("معاينة هذا النوع غير متاحة حاليًا؛ الملف محفوظ مشفرًا.","Preview is unavailable for this type; the file remains encrypted."))},
                    confirmButton={TextButton(onClick={previewAttachment=null}){Text(l("إغلاق","Close"))}})
            }
        }
    }
    private fun template(t:VaultTemplate)=when(t){
        VaultTemplate.PASSWORD->l("كلمات المرور","Passwords");VaultTemplate.CARD->l("البطاقات","Cards");VaultTemplate.ACCOUNT->l("الحسابات","Accounts");VaultTemplate.IDENTITY->l("الهويات","Identities");VaultTemplate.NOTE->l("ملاحظات سرية","Secure notes");VaultTemplate.CODE->l("أكواد","Codes");VaultTemplate.CUSTOM->l("مخصص","Custom")
    }
}

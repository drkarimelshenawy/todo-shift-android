package com.exmore.app.vault

import android.os.Bundle
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import android.view.WindowManager
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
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
import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.exmore.app.v11.NeoInterfaceTheme
import com.exmore.app.v11.NeoAppearance
import com.exmore.app.v11.ui.LocalNeoAppearance
import com.exmore.app.v11.ui.neoColorScheme
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Isolated opt-in QA preview. Never saves plaintext to instance state. */
class VaultActivity : FragmentActivity() {
    companion object {
        const val EXTRA_OPEN_SETTINGS = "com.exmore.app.vault.OPEN_SETTINGS"
        internal const val EXTRA_NOTES_GLYPH_ENTRY = "com.exmore.app.vault.NOTES_GLYPH_ENTRY"
    }
    private data class PrismRun(val id: Int, val entry: VaultPrismEntry)
    private var prismRun by mutableStateOf<PrismRun?>(null)
    private var prismId = 0
    private var fadeGateIn by mutableStateOf(false)

    private fun choosePrism(intent: Intent, restored: Boolean) {
        fadeGateIn = false
        prismRun = vaultPrismEntry(
            restored = restored,
            settings = settingsEntry,
            noteTransfer = moveToken != null,
            notesTap = intent.getBooleanExtra(EXTRA_NOTES_GLYPH_ENTRY, false),
            shortcutTap = intent.action == Intent.ACTION_VIEW,
        )?.let { PrismRun(++prismId, it) }
    }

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
                clearAttachmentHandoff();moveToken=null;generation++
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
    private var attachmentHandoff:VaultAttachmentDraft?=null
    private var attachmentResult by mutableStateOf<List<android.net.Uri>?>(null)
    private val expireAttachmentDraft=Runnable { clearAttachmentHandoff() }
    private fun clearAttachmentHandoff(){
        handler.removeCallbacks(expireAttachmentDraft)
        attachmentHandoff?.discard()
        attachmentHandoff=null
        attachmentResult=null
    }
    private val attachmentPicker=registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){ uris ->
        // Only the temporary system URI grants cross the activity boundary. Reopen the
        // encrypted in-memory draft after a fresh Vault unlock, even on picker cancel.
        if(attachmentHandoff!=null)attachmentResult=uris.distinct().take(5)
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
        if(!com.exmore.app.ExMoreLicenseRuntime.active(this)){com.exmore.app.LicenseIdentity.redirect(this);return}
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if(android.os.Build.VERSION.SDK_INT>=33) setRecentsScreenshotEnabled(false)
        if(!com.exmore.app.BuildConfig.VAULT_PREVIEW_ENABLED){finish();return}
        settingsEntry=intent.getBooleanExtra(EXTRA_OPEN_SETTINGS,false)
        moveToken=intent.getStringExtra(VaultNoteMove.EXTRA)?.takeIf{VaultNoteMove.valid(it)}
        choosePrism(intent, restored = savedInstanceState != null)
        if (prismRun != null) {
            // The transition owns this Window only; never show a light fill between activities.
            window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0xFF081524.toInt()))
        }
        setContent {
            LaunchedEffect(Unit){while(true){if(!com.exmore.app.ExMoreLicenseRuntime.active(this@VaultActivity)){com.exmore.app.LicenseIdentity.redirect(this@VaultActivity);break};kotlinx.coroutines.delay(1000L)}}
            val prefs=uiPrefs
            var theme by remember{mutableStateOf(prefs.getString("theme","dark") ?: "dark")}
            val systemDark=androidx.compose.foundation.isSystemInDarkTheme()
            val appAppearance=remember{com.exmore.app.v11.V11UiSettingsStore(applicationContext).load()}
            val followIdentity = theme=="app" && appearance.interfaceTheme!=NeoInterfaceTheme.LEGACY
            val customColors = if(followIdentity) neoColorScheme(appearance,systemDark) else null
            val dark=if(followIdentity) when(appearance.brightness.name){"DARK","AMOLED"->true;"LIGHT"->false;else->systemDark}
                else theme=="dark" || ((theme=="system"||theme=="app") && when(appAppearance.premiumBrightness.name){"DARK"->true;"LIGHT"->false;else->systemDark})
            val navy=VaultDeep;val gold=VaultGold
            val motionAllowed = vaultPrismMotionAllowed()
            val visiblePrism = prismRun?.takeIf { showVaultPrism(it.entry, session != null, motionAllowed) }
            val darkBars = dark || visiblePrism != null
            val gateVisibility = remember(fadeGateIn) {
                MutableTransitionState(!fadeGateIn).apply { targetState = true }
            }
            SideEffect {
                window.statusBarColor=if(visiblePrism != null)0xFF081524.toInt() else customColors?.background?.toArgb() ?: if(dark)0xFF071625.toInt() else 0xFFF2F6FC.toInt()
                window.navigationBarColor=window.statusBarColor
                androidx.core.view.WindowCompat.getInsetsController(window,window.decorView).apply {
                    isAppearanceLightStatusBars=!darkBars
                    isAppearanceLightNavigationBars=!darkBars
                }
            }
            MaterialTheme(colorScheme=customColors ?: if(dark)darkColorScheme(primary=gold,onPrimary=navy,background=navy,surface=Color(0xFF10283E),surfaceVariant=Color(0xFF1B3448),onSurface=Color(0xFFF4F6FA),onSurfaceVariant=Color(0xFFBCC9D6),outline=Color(0xFF54738A),outlineVariant=Color(0xFF38566E)) else lightColorScheme(primary=VaultNavy,secondary=Color(0xFF987039),background=Color(0xFFF2F6FC),surface=Color.White)){
                val rtl=when(appearance.uiDirection){
                    com.exmore.app.v11.NeoDirection.RTL->true
                    com.exmore.app.v11.NeoDirection.LTR->false
                    else->arabic()
                }
                CompositionLocalProvider(LocalNeoAppearance provides if(followIdentity) appearance else NeoAppearance(),
                    androidx.compose.ui.platform.LocalLayoutDirection provides
                    if(rtl)androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr){
                    VaultTimedClipboard(::copySecret) {
                        Surface(Modifier.fillMaxSize()){
                            if (visiblePrism != null) {
                                key(visiblePrism.id) {
                                    VaultPreUnlockPrism(
                                        gateBackground = MaterialTheme.colorScheme.background,
                                        onBack = { finish() },
                                        onFinished = {
                                            if (prismRun?.id == visiblePrism.id) {
                                                fadeGateIn = true
                                                prismRun = null
                                            }
                                        },
                                    )
                                }
                            } else key(generation){val unlocked=session
                                if (unlocked == null) {
                                    if (fadeGateIn && motionAllowed) {
                                        AnimatedVisibility(
                                            visibleState = gateVisibility,
                                            modifier = Modifier.fillMaxSize(),
                                            enter = fadeIn(tween(VaultPrismTimeline.GATE_FADE_IN_MS)),
                                        ) { Gate() }
                                    } else Gate()
                                } else VaultUnlockedEntrance(
                                    skip = settingsEntry || moveToken != null || attachmentHandoff != null,
                                    subtitle = l("خزنتك الآمنة للبيانات الحساسة", "Your secure vault for sensitive data"),
                                ){
                                    Records(unlocked,theme){theme=it;prefs.edit().putString("theme",it).apply()}
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        clearAttachmentHandoff()
        lock()
        settingsEntry = intent.getBooleanExtra(EXTRA_OPEN_SETTINGS, false)
        VaultNoteMove.cancel(moveToken)
        moveToken = intent.getStringExtra(VaultNoteMove.EXTRA)?.takeIf { VaultNoteMove.valid(it) }
        setIntent(intent)
        choosePrism(intent, restored = false)
    }
    override fun onResume(){super.onResume();if(!com.exmore.app.ExMoreLicenseRuntime.active(this)){com.exmore.app.LicenseIdentity.redirect(this);return};active=true;clearOwnedClipboard();armIdle()}
    override fun onPause(){active=false;prismRun=null;fadeGateIn=false;lock();super.onPause()}
    override fun onDestroy(){clearAttachmentHandoff();lock();if(isFinishing)VaultNoteMove.cancel(moveToken);handler.removeCallbacks(clearClip);super.onDestroy()}
    private fun l(ar:String,en:String)=if(arabic())ar else en
    @Composable private fun CredentialInput(kind:VaultCredential,value:String,change:(String)->Unit,title:String,enabled:Boolean,setup:Boolean=false,pinLength:Int=32){
        if(kind==VaultCredential.PATTERN){
            Text(title,style=MaterialTheme.typography.titleMedium)
            VaultPatternInput(Modifier.size(246.dp).testTag("vault_pattern_input"),enabled=enabled,showPath=setup){change(it.joinToString(""))}
            Text(if(value.isNotEmpty())l("تم إدخال النمط","Pattern entered")else l("اربط 4 نقاط مختلفة على الأقل","Connect at least 4 different dots"),style=MaterialTheme.typography.bodySmall)
        }else OutlinedTextField(value,{input->
            change(if(kind==VaultCredential.PIN)input.mapNotNull{it.digitToIntOrNull()?.toString()}.joinToString("").take(pinLength)else input.take(256))
        },label={Text(title)},enabled=enabled,singleLine=true,
            visualTransformation=if(setup&&kind==VaultCredential.PIN)VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions=KeyboardOptions(keyboardType=if(kind==VaultCredential.PIN)KeyboardType.NumberPassword else KeyboardType.Password),
            modifier=Modifier.fillMaxWidth().testTag("vault_credential_input"))
    }
    @Composable private fun PinLengthPicker(length:Int,enabled:Boolean,change:(Int)->Unit){
        var menu by remember{mutableStateOf(false)}
        Text(l("طول رمز PIN","PIN length"),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold,color=premiumInk())
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically){
            listOf(4,6,8).forEach{n->FilterChip(selected=length==n,onClick={change(n)},enabled=enabled,label={Text(l("$n أرقام","$n digits"),style=MaterialTheme.typography.labelSmall)},modifier=Modifier.weight(1f).testTag("vault_pin_length_$n"),colors=FilterChipDefaults.filterChipColors(selectedContainerColor=VaultGold,selectedLabelColor=VaultDeep))}
            Box(Modifier.weight(1f)){
                val custom=length !in listOf(4,6,8)
                FilterChip(selected=custom,onClick={menu=true},enabled=enabled,modifier=Modifier.fillMaxWidth(),
                    label={Text(if(custom)length.toString()else l("مخصص","Custom"),style=MaterialTheme.typography.labelSmall)},
                    colors=FilterChipDefaults.filterChipColors(selectedContainerColor=VaultGold,selectedLabelColor=VaultDeep))
                DropdownMenu(expanded=menu,onDismissRequest={menu=false},modifier=Modifier.heightIn(max=280.dp)){
                    (4..32).filterNot{it in listOf(4,6,8)}.forEach{n->DropdownMenuItem(text={Text(n.toString())},onClick={change(n);menu=false})}
                }
            }
        }
        Text(if(length==4)l("4 أرقام أقل أمانًا؛ نوصي بـ 6 أرقام أو أكثر.","4 digits are less secure; 6 or more are recommended.")else l("سيُطلب نفس الرمز عند فتح الخزنة.","Use the same PIN to unlock the vault."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
    @Composable private fun VaultGateBrand(setup:Boolean){
        PremiumHero(if(setup)l("إعداد خزنة ExMore","Set up ExMore Vault")else "ExMore Vault",
            l("مكان آمن ومشفر لحفظ بياناتك الحساسة","A private, encrypted space for your sensitive data"),artHeight=88.dp)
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
        Column(Modifier.fillMaxSize().premiumSurface().systemBarsPadding().imePadding().verticalScroll(scroll).padding(horizontal=14.dp,vertical=5.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)){
                Image(painterResource(com.exmore.app.R.drawable.exmore_vault_glyph),null,Modifier.size(28.dp))
                Column(Modifier.weight(1f)){
                    Text("ExMore",style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.Bold,color=premiumInk())
                    Text("Life Planner",style=MaterialTheme.typography.labelSmall,color=premiumMuted())
                }
                TextButton(enabled=!busy,onClick={previous()}){Text(if(newVault&&step==0)l("إلغاء","Cancel")else l("رجوع","Back"))}
            }
            VaultGateBrand(setup)
            if(setup){
                PremiumStepper(if(newVault)listOf(l("طريقة القفل","Lock method"),l("تأكيد الرمز","Confirm"),l("مفتاح الاستعادة","Recovery key"),l("التأكيد","Verify"))else listOf(l("طريقة القفل","Lock method"),l("تأكيد الرمز","Confirm")),step)
            }
            if(setup&&step==0) PremiumPanel(Modifier.fillMaxWidth()){
                Text(l("اختر طريقة القفل","Choose lock method"),fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleLarge,color=premiumInk())
                Text(l("ستستخدم هذه الطريقة لفتح خزنة ExMore","Use this method to unlock ExMore Vault"),color=premiumMuted(),style=MaterialTheme.typography.bodySmall)
                VaultMethodTiles(kind,!busy,::l){if(kind!=it){kind=it;secret="";confirm="";error=""}}
                if(kind==VaultCredential.PIN)PinLengthPicker(pinLength,!busy){if(pinLength!=it){pinLength=it;secret="";confirm=""}}
            }else Text(if(!setup)l("فتح الخزنة","Unlock vault")else when(step){1->l("تأكيد رمز الخزنة","Confirm credential");2->l("احفظ مفتاح الاستعادة","Save recovery key");else->l("تأكيد مفتاح الاستعادة","Confirm recovery key")},style=MaterialTheme.typography.titleLarge,color=premiumInk(),fontWeight=FontWeight.Bold)
            if(transferMessage.isNotBlank())Text(transferMessage,style=MaterialTheme.typography.bodySmall)
            if(!existing && step==0 && VaultSync.enabled(this@VaultActivity))TextButton(enabled=!busy,onClick={emptyReview=true}){Text(l("مراجعة النسخ السحابية المجهزة","Review staged cloud revisions"))}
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
            if(!setup||step==0||step==1) PremiumPanel(Modifier.fillMaxWidth(),padding=9.dp){
                Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)){
                    key(kind,step){
                        CredentialInput(kind,if(step==1)confirm else secret,{if(step==1)confirm=it else secret=it},if(step==1)l("أعد إدخال الرمز","Re-enter credential")else l("رمز الخزنة","Vault credential"),!busy,setup,if(setup)pinLength else 32)
                    }
                    if(setup&&step==1&&confirm.isNotEmpty()&&secret!=confirm)Text(l("الرمزان غير متطابقين","Credentials do not match"),color=MaterialTheme.colorScheme.error)
                }
            }
            if(newVault&&step==2){
                PremiumPanel(Modifier.fillMaxWidth(),highlight=true){
                    Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                        Text(l("هذا المفتاح هو وسيلة استعادة بياناتك إذا نسيت الرمز.","This key recovers your data if you forget your credential."),style=MaterialTheme.typography.bodyMedium)
                        CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr){
                            Text(generated,style=MaterialTheme.typography.titleMedium.copy(fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace),textAlign=TextAlign.Center,color=premiumInk(),modifier=Modifier.fillMaxWidth().border(1.dp,premiumAccent(),RoundedCornerShape(12.dp)).padding(12.dp).testTag("vault_recovery_key"))
                        }
                        PremiumGoldButton(text=l("نسخ مفتاح الاستعادة","Copy recovery key"),enabled=!busy&&generated.isNotEmpty(),onClick={
                            runCatching{copySecret(generated)}.onSuccess{info=l("تم النسخ؛ يمكنك لصقه في الخطوة التالية. تُمسح الحافظة تلقائيًا.","Copied; paste it in the next step. Clipboard clears automatically.");error=""}.onFailure{error=l("تعذر النسخ","Copy failed")}
                        },modifier=Modifier.fillMaxWidth().testTag("vault_copy_recovery"))
                        Text(l("دوّن المفتاح واحفظه خارج الخزنة في مكان آمن. لا ترسله لأي شخص. النسخ إلى الحافظة ليس نسخة احتياطية.","Write down and store the key securely outside the vault. Never share it. The clipboard is not a backup."),style=MaterialTheme.typography.bodySmall)
                        Row(verticalAlignment=Alignment.CenterVertically){Checkbox(saved,{saved=it},enabled=!busy,modifier=Modifier.testTag("vault_recovery_saved"));Text(l("احتفظت بالمفتاح في مكان آمن","I stored the key safely"))}
                    }
                }
            }
            if(newVault&&step==3) PremiumPanel(Modifier.fillMaxWidth(),highlight=true){
                OutlinedTextField(recoveryConfirm,{recoveryConfirm=it.take(100)},label={Text(l("أعد إدخال مفتاح الاستعادة","Re-enter recovery key"))},enabled=!busy,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),modifier=Modifier.fillMaxWidth().testTag("vault_recovery_confirmation"))
                OutlinedButton(enabled=!busy,onClick={
                    val pasted=pasteRecovery()
                    if(pasted==null)error=l("الحافظة فارغة أو غير متاحة؛ ارجع وانسخ المفتاح مرة أخرى.","Clipboard unavailable; go back and copy the key again.")
                    else {recoveryConfirm=pasted;error=""}
                },modifier=Modifier.fillMaxWidth().testTag("vault_paste_recovery")){Text(l("لصق مفتاح الاستعادة","Paste recovery key"))}
                if(recoveryConfirm.isNotBlank())Text(if(VaultCrypto.recoveryMatches(generated,recoveryConfirm))l("المفتاح مطابق","Key matches")else l("المفتاح غير مطابق","Key does not match"),color=if(VaultCrypto.recoveryMatches(generated,recoveryConfirm))MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
            }
            if(newVault&&step==0)PremiumPanel(Modifier.fillMaxWidth(),highlight=true){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Icon(Icons.Rounded.Key,null,tint=premiumAccent())
                    Column(Modifier.weight(1f)){
                        Text(l("مفتاح الاستعادة","Recovery key"),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold,color=premiumInk())
                        Text(l("سيظهر مفتاحك الفريد بعد تأكيد الرمز.","Your unique key appears after you confirm your credential."),style=MaterialTheme.typography.bodySmall,color=premiumMuted())
                    }
                }
            }
            val valid=VaultSetupFlow.canContinue(kind,secret,confirm,pinLength,setup,newVault,step,recovery,generated,saved,recoveryConfirm)
            PremiumGoldButton(text=if(!setup)l("فتح الخزنة","Unlock")else if(step==0||newVault&&step<3)l("التالي","Next")else l("حفظ وفتح","Save and unlock"),enabled=valid&&!busy,onClick={
                error="";info=""
                if(setup&&step==0){confirm="";step=1;return@PremiumGoldButton}
                if(newVault&&step==1){if(generated.isEmpty())generated=VaultCrypto.recoveryKey();saved=false;step=2;return@PremiumGoldButton}
                if(newVault&&step==2){recoveryConfirm="";step=3;return@PremiumGoldButton}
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
            },modifier=Modifier.fillMaxWidth().testTag("vault_gate_next"))
            if(!existing&&step==0)OutlinedButton(onClick={importPicker.launch(arrayOf("application/octet-stream","application/json","*/*"))},enabled=!busy){Text(l("استيراد خزنة مشفرة","Import encrypted vault"))}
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
        var message by remember{mutableStateOf("")}
        var idleSeconds by remember{mutableIntStateOf(uiPrefs.getInt("idle",60))}
        var hidden by remember{mutableStateOf(uiPrefs.getBoolean("hidden",false))}
        // Reader and draft IDs are session-only. Do not retain titles, record contents or
        // reveal state across lock, process death, or saved instance state.
        var viewId by remember{mutableStateOf<String?>(null)}
        var edit by remember{mutableStateOf<JSONObject?>(null)}
        var settings by remember{mutableStateOf(settingsEntry)}
        val premiumScreenshotDark=premiumDark()
        var captureConsent by remember{mutableStateOf(false)}
        var securityCenter by remember{mutableStateOf(false)}
        var recoveryTestEntry by remember{mutableStateOf(false)}
        var backupSettings by remember{mutableStateOf(false)}
        var credentialRevision by remember{mutableIntStateOf(0)}
        var syncReview by remember{mutableStateOf(false)}
        var safetyCopies by remember{mutableStateOf(false)}
        var authRevision by remember{mutableIntStateOf(0)}
        var changeCredential by remember{mutableStateOf(false)}
        var busy by remember{mutableStateOf(false)}
        fun pickForDraft(draft:JSONObject){
            if(busy||loading||failed||!active)return
            busy=true
            val expected=revision
            val epoch=operationEpoch
            val stable=keyBytes.copyOf()
            scope.launch{
                var sealed:VaultAttachmentDraft?=null
                try{
                    withContext(Dispatchers.IO){sealed=VaultAttachmentDraft.prepare(stable,draft,expected)}
                    if(!active||operationEpoch!=epoch)return@launch
                    clearAttachmentHandoff()
                    attachmentHandoff=requireNotNull(sealed)
                    sealed=null
                    handler.postDelayed(expireAttachmentDraft,5*60_000)
                    attachmentPicker.launch(arrayOf("*/*"))
                }catch(e:kotlinx.coroutines.CancellationException){throw e}
                 catch(_:Exception){
                    clearAttachmentHandoff()
                    message=l("تعذر فتح منتقي المرفقات","Could not open the attachment picker")
                }finally{sealed?.discard();stable.fill(0);busy=false}
            }
        }
        suspend fun persist(next:List<JSONObject>){
            val expected=revision
            revision=withContext(Dispatchers.IO){store.saveRecords(keyBytes,JSONArray().apply{next.forEach{put(it)}}.toString(),expected)}
            items=next
        }
        fun toggleRecordDeletion(record:JSONObject,exitReader:Boolean=false){
            if(busy||loading||failed||!active)return
            val id=record.optString("id")
            if(id.isBlank())return
            val current=items.firstOrNull{it.optString("id")==id}?:return
            val stamp=if(current.optLong("deleted",0)>0)0L else System.currentTimeMillis()
            busy=true;message=""
            scope.launch{
                try{
                    persist(items.map{if(it.optString("id")==id)JSONObject(it.toString()).put("deleted",stamp)else it})
                    if(exitReader) viewId=null
                }catch(e:kotlinx.coroutines.CancellationException){throw e}
                catch(_:Exception){message=l("تعذر الحفظ؛ لم يتغير السجل.","Could not save; the record is unchanged.")}
                finally{busy=false}
            }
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
        LaunchedEffect(loading,failed,attachmentResult){
            val selection=attachmentResult ?: return@LaunchedEffect
            val handoff=attachmentHandoff ?: return@LaunchedEffect
            if(loading)return@LaunchedEffect
            if(failed||revision!=handoff.expectedRevision){
                clearAttachmentHandoff()
                message=l("تغيّرت الخزنة أثناء اختيار المرفقات؛ افتح السجل من جديد قبل التعديل.","The vault changed while the picker was open; reopen the record before editing.")
                return@LaunchedEffect
            }
            busy=true
            val stable=keyBytes.copyOf()
            val epoch=operationEpoch
            try{
                var skipped=0
                val opened=withContext(Dispatchers.IO){
                    val draft=handoff.reopen(stable)
                    val attached=draft.optJSONArray("attachments")?:JSONArray()
                    draft.put("attachments",attached)
                    // Account for base64, rich content and all other records before accepting
                    // the temporary imports. The store independently checks the same bound.
                    fun encodedSize(value:String):Int{
                        val bytes=value.toByteArray(Charsets.UTF_8)
                        return try{bytes.size}finally{bytes.fill(0)}
                    }
                    val otherBytes=items.filterNot{it.optString("id")==draft.optString("id")}
                        .sumOf{encodedSize(it.toString())+1}
                    var budget=VaultStore.MAX_RECORD_BYTES-otherBytes-encodedSize(draft.toString())-256
                    for(uri in selection){
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        if(attached.length()>=4||budget<=0){skipped++;continue}
                        try{
                            val file=VaultAttachment.read(contentResolver,uri)
                            val cost=encodedSize(file.toString())+1
                            if(cost>budget){skipped++;continue}
                            attached.put(file);budget-=cost
                        }
                        catch(e:kotlinx.coroutines.CancellationException){throw e}
                        catch(_:Exception){skipped++}
                    }
                    draft
                }
                if(active&&operationEpoch==epoch&&attachmentHandoff===handoff){
                    viewId=opened.optString("id").takeIf{id->items.any{it.optString("id")==id}}
                    edit=opened;settings=false
                    message=if(skipped>0)l("لم تُضف بعض الملفات. راجع المساحة المتاحة والحد الأقصى: ٤ مرفقات و٢ ميجابايت للملف.","Some files were not added. Check available space and the limits: 4 attachments and 2 MiB per file.")else ""
                    clearAttachmentHandoff()
                }
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
             catch(_:Exception){
                if(attachmentHandoff===handoff)clearAttachmentHandoff()
                message=l("تعذر استعادة مسودة المرفقات","Could not restore the attachment draft")
            }finally{stable.fill(0);busy=false}
        }
        BackHandler{if(edit!=null){if(!busy){edit=null;message=""}}else if(viewId!=null){if(!busy){viewId=null;message=""}}else if(safetyCopies)safetyCopies=false else if(syncReview)syncReview=false else if(securityCenter)securityCenter=false else if(backupSettings)backupSettings=false else if(settings&&!settingsEntry)settings=false else {lock();finish()}}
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
            VaultSecurityCenter(store,keyBytes,idleSeconds,{securityCenter=false},{lock()},::l,initialTest=recoveryTestEntry,pasteKey=::pasteRecovery)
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
        edit?.let { record ->
            val kind=record.vaultFinalType()
            if(kind in listOf(VaultTemplate.ACCOUNT,VaultTemplate.PASSWORD,VaultTemplate.CARD,VaultTemplate.WALLET,VaultTemplate.IDENTITY,VaultTemplate.NOTE)){
                val save:(JSONObject)->Unit = save@{ next ->
                    if(busy||failed||!active||next.optString("title").isBlank())return@save
                    if(next.optString("id")!=record.optString("id")){
                        message=l("تعذر التحقق من السجل","Could not verify the record")
                        return@save
                    }
                    busy=true;message=""
                    scope.launch {
                        try{
                            next.put("updated",System.currentTimeMillis())
                            persist(items.filterNot{it.optString("id")==next.optString("id")}+next)
                            edit=null
                        }catch(e:kotlinx.coroutines.CancellationException){throw e}
                        catch(_:Exception){message=l("تعذر حفظ السجل؛ لم تتغير النسخة المحفوظة.","Could not save; the stored record is unchanged.")}
                        finally{busy=false}
                    }
                }
                val cancel={if(!busy){edit=null;message=""}}
                Column(Modifier.fillMaxSize()) {
                    if(message.isNotBlank()) Text(message,color=MaterialTheme.colorScheme.error,modifier=Modifier.padding(horizontal=14.dp,vertical=5.dp))
                    Box(Modifier.weight(1f)) {
                        if(kind==VaultTemplate.NOTE)VaultRichNoteScreen(record,::l,busy,save,cancel,::copySecret,::pickForDraft)
                        else VaultFinalRecordForm(record,kind,::l,busy,::copySecret,save,cancel,::pickForDraft)
                    }
                }
                return
            }
        }
        if(edit==null && !settings){
            val viewed=viewId?.let { id->items.firstOrNull{it.optString("id")==id} }
            if(viewed!=null){
                key(viewed.optString("id"),viewed.optLong("updated",0)) {
                    VaultRecordReadScreen(viewed,::l,busy,message,
                        onBack={if(!busy){viewId=null;message=""}},
                        onEdit={if(!busy && viewed.optLong("deleted",0)<=0){edit=JSONObject(viewed.toString());message=""}},
                        onDelete={toggleRecordDeletion(viewed,exitReader=true)},
                        // Even nominally public fields may be private when stored here.
                        // Use the existing token, sensitive flag, and 30-second expiry for all.
                        onCopy={value,_->if(active && !busy)copySecret(value)})
                }
                return
            }
        }
        if(!settings){
            VaultDashboard(items,::l,{vaultTemplateLabel(it,::l)},loading,failed,busy,false,listOf(message,transferMessage).filter{it.isNotBlank()}.joinToString("\n"),
                back={lock();finish()},lock={lock()},settings={settings=true},backup={settings=true;backupSettings=true},
                recovery={recoveryTestEntry=true;securityCenter=true},
                add={kind->viewId=null;message="";edit=JSONObject().put("id",java.util.UUID.randomUUID().toString()).put("type",kind.name)},
                open={record->if(!busy && !loading && active){viewId=record.optString("id").takeIf{it.isNotBlank()};message=""}},
                toggleDeleted={toggleRecordDeletion(it)})
        }else if(settings) Column(Modifier.fillMaxSize().premiumSurface().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(14.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){TextButton(onClick={if(backupSettings)backupSettings=false else if(!settingsEntry)settings=false else {lock();finish()}}){Text(l("رجوع","Back"))};Text("ExMore Vault",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge);IconButton(onClick={lock()}){Icon(Icons.Rounded.Lock,l("قفل","Lock"))}}
                if(backupSettings){
                    PremiumHero(l("النسخ الاحتياطي المشفر","Encrypted backup"),l("بيانات مشفرة تظل تحت سيطرتك","Encrypted data under your control"),compact=true)
                    var include by remember{mutableStateOf(VaultBackupBridge.included(this@VaultActivity))}
                    var sync by remember{mutableStateOf(VaultSync.enabled(this@VaultActivity))}
                    PremiumActionRow(l("تضمين الخزنة في النسخ العامة","Include vault in backups"),l("يتطلب مفتاح الاستعادة لفك تشفيرها","Recovery key required"),Icons.Rounded.CloudUpload,checked=include,onCheckedChange={v->runCatching{VaultBackupBridge.include(this@VaultActivity,v)}.onSuccess{include=v}.onFailure{message=l("تعذر حفظ الإعداد","Setting not saved")}},enabled=!busy&&!loading&&!failed)
                    PremiumActionRow(l("مزامنة الخزنة","Vault sync"),l("مستقلة عن مزامنة بيانات المخطط، وتتطلب حساب Google","Separate from planner sync; requires Google account"),Icons.Rounded.Sync,checked=sync,onCheckedChange={v->runCatching{VaultSync.setEnabled(this@VaultActivity,v)}.onSuccess{sync=VaultSync.enabled(this@VaultActivity)}.onFailure{message=l("تعذر تغيير المزامنة؛ تحقق من حساب Google","Sync setting failed; check Google account")}},enabled=!busy&&!loading&&!failed)
                    PremiumActionRow(l("تصدير خزنة مشفرة","Export encrypted vault"),l("اختيار ملف الحفظ","Choose destination"),Icons.Rounded.FileDownload,enabled=!busy&&!loading&&!failed,onClick={exportRequested=true;exportPicker.launch("ExMore-Vault-${System.currentTimeMillis()}.vault")})
                    PremiumActionRow(l("مراجعة مزامنة الخزنة","Review vault sync"),"",Icons.Rounded.Sync,enabled=!busy&&!loading&&!failed,onClick={syncReview=true})
                    PremiumActionRow(l("نسخ الأمان السابقة","Previous safety copies"),"",Icons.Rounded.History,enabled=!busy,onClick={safetyCopies=true})
                    TextButton(onClick={backupSettings=false}){Text(l("رجوع لمركز الأمان","Back to security center"))}
                }else{
                    PremiumHero("ExMore Vault",l("مركز أمان الخزنة","Vault security center"),compact=true,modifier=Modifier.testTag("vault_security_center"))
                    PremiumPanel(Modifier.fillMaxWidth().then(if(!loading&&!failed)Modifier.testTag("vault_security_center_ready")else Modifier),highlight=true){
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                            Image(painterResource(com.exmore.app.R.drawable.exmore_security_shield),null,Modifier.size(78.dp))
                            Column(Modifier.weight(1f)){
                                Text(if(loading)l("جارٍ التحقق","Checking")else if(failed)l("تعذر التحقق","Verification failed")else l("الخزنة محمية","Vault protected"),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold,color=if(failed)MaterialTheme.colorScheme.error else premiumAccent())
                                Text(if(loading)l("جارٍ قراءة البيانات المشفرة","Reading encrypted data")else if(failed)l("راجع تفاصيل الأمان","Review security details")else l("تم فتح البيانات المشفرة والتحقق منها","Encrypted data authenticated"),style=MaterialTheme.typography.bodySmall,color=premiumMuted())
                            }
                        }
                    }
                    val ready=!busy&&!loading&&!failed
                    val currentKind=remember(credentialRevision){runCatching{store.credential()}.getOrNull()}
                    PremiumActionRow(l("طريقة القفل الحالية","Current lock method"),when(currentKind){VaultCredential.PIN->"PIN";VaultCredential.PATTERN->l("النمط","Pattern");VaultCredential.PASSWORD->l("كلمة مرور","Password");null->l("غير متحقق","Not verified")},Icons.Rounded.Lock,enabled=ready,onClick={changeCredential=true})
                    key(authRevision) {
                        VaultPlatformAuth.Method.entries.forEach{method->
                            val enabled=VaultPlatformAuth.enabled(this@VaultActivity,method)
                            val available=VaultPlatformAuth.supported(this@VaultActivity,method)
                            PremiumActionRow(if(method==VaultPlatformAuth.Method.BIOMETRIC)l("استخدام البصمة","Use biometrics")else l("رمز قفل الهاتف","Device credential"),
                                if(!available&&!enabled)l("غير متاح على هذا الجهاز","Unavailable on this device")else if(method==VaultPlatformAuth.Method.BIOMETRIC)l("فتح الخزنة بالتحقق البيومتري","Unlock with biometrics")else l("أي شخص يعرف رمز الهاتف يمكنه الفتح","Anyone knowing device PIN can unlock"),
                                if(method==VaultPlatformAuth.Method.BIOMETRIC)Icons.Rounded.Fingerprint else Icons.Rounded.PhoneAndroid,checked=enabled,enabled=ready&&(available||enabled),onCheckedChange={v->
                                if(!v){runCatching{VaultPlatformAuth.disable(this@VaultActivity,method)}.onFailure{message=l("تعذر إلغاء الوسيلة","Unable to disable")};authRevision++}
                                else if(android.os.Build.VERSION.SDK_INT>=30){
                                    busy=true;val request=generation
                                    val signal=android.os.CancellationSignal();authSignal=signal
                                    VaultPlatformAuth.enroll(this@VaultActivity,method,"ExMore Vault",l("إلغاء","Cancel"),signal,{session?.takeIf{active&&generation==request}},{ok->if(authSignal===signal)authSignal=null;busy=false;authRevision++;if(!ok)message=l("لم يتم تفعيل وسيلة الفتح","Unlock method not enabled")})
                                }
                            })
                        }
                    }
                    PremiumActionRow(l("القفل الفوري","Instant lock"),l("مفعّل دائمًا عند مغادرة الخزنة","Always on when leaving vault"),Icons.Rounded.Bolt,checked=true,onCheckedChange={},enabled=false)
                    var idleMenu by remember{mutableStateOf(false)}
                    PremiumActionRow(l("القفل التلقائي","Auto-lock"),if(idleSeconds==0)l("عند المغادرة","On exit")else l("بعد ${idleSeconds} ثانية من عدم النشاط","After ${idleSeconds}s of inactivity"),Icons.Rounded.Schedule,modifier=Modifier.testTag("vault_center_autolock"),enabled=ready,onClick={idleMenu=true})
                    DropdownMenu(idleMenu,{idleMenu=false}){listOf(0,30,60,180,300).forEach{seconds->DropdownMenuItem(text={Text(if(seconds==0)l("عند المغادرة","On exit")else "${seconds}s")},onClick={idleSeconds=seconds;uiPrefs.edit().putInt("idle",seconds).apply();idleMenu=false;armIdle()})}}
                    PremiumActionRow(l("تغيير الرمز","Change credential"),l("PIN أو نمط أو كلمة مرور","PIN, pattern or password"),Icons.Rounded.Dialpad,modifier=Modifier.testTag("vault_center_change_credential"),enabled=ready,onClick={changeCredential=true})
                    PremiumActionRow(l("اختبار مفتاح الاستعادة","Test recovery key"),l("تحقق من المفتاح المحفوظ دون تعديل البيانات","Verify saved key without changing data"),Icons.Rounded.VerifiedUser,enabled=ready,onClick={recoveryTestEntry=true;securityCenter=true})
                    PremiumActionRow(l("نسخ احتياطي مشفر","Encrypted backup"),l("النسخ والتصدير ومراجعة المزامنة","Backups, exports and sync review"),Icons.Rounded.CloudUpload,enabled=ready,onClick={backupSettings=true})
                    val manager=remember{getSystemService(android.content.pm.ShortcutManager::class.java)}
                    PremiumActionRow(l("اختصار الشاشة الرئيسية","Home screen shortcut"),l("طلب تثبيت اختصار آمن للخزنة","Request a secure vault shortcut"),Icons.Rounded.Home,enabled=manager?.isRequestPinShortcutSupported==true,onClick={
                        message=runCatching{
                            val shortcut=android.content.pm.ShortcutInfo.Builder(this@VaultActivity,"vault").setShortLabel("ExMore Vault").setIcon(android.graphics.drawable.Icon.createWithResource(this@VaultActivity,com.exmore.app.R.drawable.exmore_shortcut_vault)).setIntent(android.content.Intent(this@VaultActivity,VaultActivity::class.java).setAction(android.content.Intent.ACTION_VIEW)).build()
                            if(manager?.requestPinShortcut(shortcut,null)==true)l("أُرسل الطلب للمشغّل؛ أكمل التأكيد","Request sent; confirm in launcher")else l("لم يقبل المشغّل الطلب","Launcher rejected request")
                        }.getOrElse{l("تعذر طلب الاختصار","Shortcut request failed")}
                    })
                    PremiumActionRow(l("إخفاء أيقونة الملاحظات","Hide Notes entry"),l("يبقى الدخول من الإعدادات متاحًا","Settings entry remains available"),Icons.Rounded.VisibilityOff,checked=hidden,onCheckedChange={v->hidden=v;uiPrefs.edit().putBoolean("hidden",v).apply()})
                    var themeMenu by remember{mutableStateOf(false)}
                    PremiumActionRow(l("معاينة للتصوير","Screenshot preview"),l("تسمح باللقطات مع بيانات تجريبية فقط","Allow screenshots of sample data only"),Icons.Rounded.Screenshot,
                        modifier=Modifier.testTag("vault_screenshot_option"),enabled=ready,onClick={captureConsent=true})
                    PremiumActionRow(l("مظهر الخزنة","Vault appearance"),when(theme){"dark"->l("داكن","Dark");"light"->l("فاتح","Light");else->l("اتباع مظهر ExMore","Follow ExMore")},Icons.Rounded.Palette,onClick={themeMenu=true})
                    DropdownMenu(themeMenu,{themeMenu=false}){listOf("dark" to l("داكن","Dark"),"light" to l("فاتح","Light"),"app" to l("اتباع مظهر ExMore","Follow ExMore")).forEach{(id,name)->DropdownMenuItem(text={Text(name)},onClick={onTheme(id);themeMenu=false})}}
                    PremiumActionRow(l("تفاصيل حالة الحماية","Protection details"),l("التشفير والنسخ المؤكدة والمساحة","Encryption, verified backups and storage"),Icons.Rounded.Shield,enabled=ready,onClick={recoveryTestEntry=false;securityCenter=true})
                    if(!settingsEntry)TextButton(onClick={settings=false}){Text(l("العودة للسجلات","Back to records"))}
                }
            if(message.isNotBlank())Text(message,color=MaterialTheme.colorScheme.error)
            if(transferMessage.isNotBlank())Text(transferMessage,style=MaterialTheme.typography.bodySmall)
        }
        if(captureConsent) AlertDialog(onDismissRequest={captureConsent=false},
            title={Text(l("معاينة آمنة للتصوير","Safe screenshot preview"))},
            text={Text(l("هتعرض نسخة تجريبية من واجهة الخزنة. بياناتك الحقيقية ورموز القفل ومفتاح الاستعادة تفضل محمية من التصوير.","Opens the dashboard with sample records. Real records, credentials, and recovery keys stay protected."))},
            confirmButton={TextButton(onClick={captureConsent=false
                startActivity(android.content.Intent(this@VaultActivity,VaultScreenshotPreviewActivity::class.java)
                    .putExtra("arabic",arabic()).putExtra("dark",premiumScreenshotDark))},modifier=Modifier.testTag("vault_screenshot_confirm")){Text(l("فتح المعاينة","Open preview"))}},
            dismissButton={TextButton(onClick={captureConsent=false}){Text(l("إلغاء","Cancel"))}})
        if(changeCredential){
            var kind by remember{mutableStateOf(VaultCredential.PIN)}
            var secret by remember{mutableStateOf("")}
            var confirm by remember{mutableStateOf("")}
            var pinLength by remember{mutableIntStateOf(6)}
            var confirming by remember{mutableStateOf(false)}
            AlertDialog(onDismissRequest={if(!busy)changeCredential=false},title={Text(l("تغيير رمز الخزنة","Change vault credential"))},
                text={Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState())){
                    if(!confirming){
                        VaultMethodTiles(kind,!busy,::l){kind=it;secret="";confirm=""}
                        if(kind==VaultCredential.PIN)PinLengthPicker(pinLength,!busy){pinLength=it;secret="";confirm=""}
                    }
                    key(kind,confirming){CredentialInput(kind,if(confirming)confirm else secret,{if(confirming)confirm=it else secret=it},if(confirming)l("تأكيد الرمز","Confirm credential")else l("الرمز الجديد","New credential"),!busy,true,pinLength)}
                    if(confirming&&confirm.isNotEmpty()&&confirm!=secret)Text(l("الرمزان غير متطابقين","Credentials do not match"),color=MaterialTheme.colorScheme.error)
                }},
                confirmButton={TextButton(enabled=!busy&&kind.valid(secret.toCharArray())&&(kind!=VaultCredential.PIN||secret.length==pinLength)&&(!confirming||secret==confirm),onClick={
                    if(!confirming){confirming=true;confirm="";return@TextButton}
                    busy=true;val input=secret.toCharArray();secret="";confirm=""
                    scope.launch{try{withContext(Dispatchers.IO){store.changeCredential(keyBytes,kind,input)};changeCredential=false;credentialRevision++;message=l("تم تغيير الرمز","Credential changed")}
                        catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){message=l("تعذر تغيير الرمز","Credential change failed")}finally{input.fill('\u0000');busy=false}}
                }){Text(if(confirming)l("حفظ","Save")else l("متابعة","Continue"))}},dismissButton={TextButton(enabled=!busy,onClick={if(confirming){confirming=false;confirm=""}else changeCredential=false}){Text(if(confirming)l("رجوع","Back")else l("إلغاء","Cancel"))}})
        }
        edit?.let{record->
            var title by remember(record){mutableStateOf(record.optString("title"))}
            var category by remember(record){mutableStateOf(record.optString("category"))}
            var color by remember(record){mutableStateOf(record.optString("color","#D4AF65"))}
            var symbol by remember(record){mutableStateOf(record.optString("icon",""))}
            var artwork by remember(record){mutableStateOf(record.vaultArtwork())}
            var artworkMenu by remember(record){mutableStateOf(false)}
            val artworkChoices=remember(record){VaultArtwork.choices(record.vaultType())}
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
                    if(artworkChoices.isNotEmpty()) Box {
                        TextButton(onClick={artworkMenu=true},enabled=!busy,modifier=Modifier.fillMaxWidth().testTag("vault_artwork_select")){
                            VaultArtworkBadge(artwork,record.vaultType().symbol());Spacer(Modifier.width(8.dp))
                            Text(artwork?.let{l(it.ar,it.label)}?:l("اختيار أيقونة السجل","Choose record icon"),Modifier.weight(1f))
                        }
                        DropdownMenu(artworkMenu,{artworkMenu=false},modifier=Modifier.heightIn(max=325.dp)) {
                            DropdownMenuItem(text={Text(l("أيقونة عامة","Default icon"))},onClick={artwork=null;artworkMenu=false})
                            artworkChoices.forEach{art->
                                DropdownMenuItem(text={Text(l(art.ar,art.label))},leadingIcon={VaultArtworkBadge(art,record.vaultType().symbol())},
                                    modifier=Modifier.testTag("vault_artwork_${art.name}"),onClick={artwork=art;artworkMenu=false})
                            }
                        }
                    }
                    if(artworkChoices.isEmpty()) Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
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
                    val updated=JSONObject(record.toString()).removeLegacyValue().put("title",title).put("category",category).put("color",color).put("icon",symbol).put("artwork",artwork?.name.orEmpty())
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
}

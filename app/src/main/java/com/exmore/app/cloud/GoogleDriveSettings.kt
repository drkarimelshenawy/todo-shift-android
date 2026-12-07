package com.exmore.app.cloud

import android.accounts.Account
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
fun GoogleDriveSettings(db: V11Database, onImport: (android.net.Uri) -> Unit, arabic: Boolean, onRestored: (Neo4RestoredState) -> Unit) {
    val context = LocalContext.current
    val store = remember { GoogleAccountStore(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf<String?>(null) }
    var accountEmail by remember { mutableStateOf<String?>(null) }
    var accountSession by remember { mutableStateOf<String?>(null) }
    var profileSession by remember { mutableStateOf(store.session()) }
    DisposableEffect(store) {
        val subscription=store.observeSession { profileSession=store.session() }
        onDispose { subscription.close() }
    }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var copies by remember { mutableStateOf<List<DriveFiles.Entry>>(emptyList()) }
    var password by remember { mutableStateOf(false) }
    var syncPassword by remember { mutableStateOf(false) }
    var syncSecret by remember { mutableStateOf<CharArray?>(null) }
    var syncConflicts by remember { mutableIntStateOf(0) }
    var reviewedPlan by remember { mutableStateOf<PortableSync.Plan?>(null) }
    var syncAutomaticPassword by remember { mutableStateOf(false) }
    var syncAutomatic by remember { mutableStateOf(AutomaticUserSync.enabled(context)) }
    var vaultSyncEnabled by remember { mutableStateOf(com.exmore.app.vault.VaultSync.enabled(context)) }
    var vaultSyncPassword by remember { mutableStateOf(false) }
    var vaultSyncMessage by remember { mutableStateOf("") }
    var syncHours by remember { mutableIntStateOf(AutomaticUserSync.hours(context)) }
    var syncWifi by remember { mutableStateOf(AutomaticUserSync.wifiOnly(context)) }
    var cloudTab by remember { mutableIntStateOf(0) }
    var advanced by remember { mutableStateOf(false) }
    var deleteAll by remember { mutableStateOf(false) }
    var disconnect by remember { mutableStateOf(false) }
    var lastSyncSuccess by remember { mutableLongStateOf(PortableSync(context).lastSuccess()) }
    DisposableEffect(Unit) { onDispose { syncSecret?.fill('\u0000') } }
    var automaticPassword by remember { mutableStateOf(false) }
    var retention by remember { mutableIntStateOf(AutomaticDriveBackup.retention(context)) }
    var schedule by remember { mutableStateOf(CloudReadinessStore(context).schedule()) }
    var delete by remember { mutableStateOf<DriveFiles.Entry?>(null) }
    fun label(ar: String, en: String) = if (arabic) ar else en
    fun currentSession() = accountSession != null && accountSession == store.session() && accountEmail != null && store.account()?.email == accountEmail
    suspend fun client(): DriveFiles {
        require(currentSession())
        com.exmore.app.appcore.AppCoreConnectedGate.requireAllowed()
        val session=requireNotNull(accountSession)
        val email=requireNotNull(accountEmail)
        val auth=withContext(Dispatchers.IO) {
            val request=AuthorizationRequest.builder().setAccount(Account(email,"com.google"))
                .setRequestedScopes(listOf(Scope(CloudScope.DRIVE_APPDATA))).build()
            com.google.android.gms.tasks.Tasks.await(Identity.getAuthorizationClient(context).authorize(request),30,java.util.concurrent.TimeUnit.SECONDS)
        }
        check(currentSession() && store.session()==session)
        require(!auth.hasResolution() && auth.grantedScopes.contains(CloudScope.DRIVE_APPDATA))
        val fresh=auth.accessToken ?: error("Drive authorization required")
        return DriveFiles(fresh)
    }
    fun refresh() { scope.launch {
        busy = true
        try { val session=requireNotNull(accountSession); val drive=client(); val loaded=withContext(Dispatchers.IO) { drive.list() }; check(currentSession() && store.session()==session); copies=loaded; store.markDriveLinked(true); message = label("تم عرض النسخ", "Backups loaded") }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { token = null; copies = emptyList(); message = label("تعذر الوصول إلى Drive. أعد الاتصال.", "Drive unavailable. Connect again.") }
        finally { busy = false }
    } }
    fun sync(secret: CharArray,preferRemote: Boolean?=null,confirmedPlan: PortableSync.Plan?=null) {
        busy=true
        scope.launch {
            var keepSecret=false
            try {
                val session=requireNotNull(accountSession)
                val drive=client()
                val engine=PortableSync(context.applicationContext)
                val plan=withContext(Dispatchers.IO) { engine.prepare(drive,secret,preferRemote) }
                check(currentSession() && store.session()==session)
                // A choice applies only to the local snapshot and remote revisions actually reviewed.
                val changedSinceReview=confirmedPlan!=null && (
                    confirmedPlan.expected!=plan.expected || confirmedPlan.baselineHash!=plan.baselineHash ||
                    confirmedPlan.account!=plan.account || confirmedPlan.conflicts!=plan.conflicts ||
                    confirmedPlan.predecessors.map { it.id to it.sha256 }.toSet()!=plan.predecessors.map { it.id to it.sha256 }.toSet())
                if(changedSinceReview) {
                    reviewedPlan=null
                    message=label("تغيرت البيانات أثناء مراجعة التعارض. أعد المزامنة لمراجعة التعارضات الجديدة.", "Data changed during conflict review. Sync again to review the new conflicts.")
                } else if(plan.conflicts.isNotEmpty() && preferRemote==null) {
                    reviewedPlan=plan; syncConflicts=plan.conflicts.size; syncSecret=secret; keepSecret=true
                } else {
                    val outcome=withContext(Dispatchers.IO) { engine.apply(drive,plan,secret,preferRemote!=null,mayContinue={store.session()==session}) }
                    outcome.restored?.let(onRestored)
                    lastSyncSuccess=PortableSync(context).lastSuccess()
                    if(outcome.uploaded) com.exmore.app.appcore.AppCoreDiagnostics.operationalEvent(context,"sync_completed")
                    message=if(outcome.uploaded) label("اكتملت المزامنة والتحقق", "Sync completed and verified") else
                        label("تم دمج البيانات محليًا، وتعذر الرفع. أعد المزامنة لإكمال الإرسال.", "Data merged locally; upload failed. Sync again to finish sending.")
                }
            } catch(e: kotlinx.coroutines.CancellationException) { throw e }
            catch(_: Exception) { message=label("تعذرت المزامنة. تحقق من كلمة الاستعادة والاتصال؛ إذا تغيرت البيانات فأعد المحاولة.", "Sync could not complete. Check recovery passphrase and connection; retry if local data changed.") }
            finally { if(!keepSecret) secret.fill('\u0000'); busy=false }
        }
    }
    val authorization = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        try {
            require(result.resultCode == android.app.Activity.RESULT_OK)
            require(currentSession())
            val auth = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(result.data)
            require(auth.grantedScopes.contains(CloudScope.DRIVE_APPDATA))
            token = requireNotNull(auth.accessToken); refresh()
        } catch (_: Exception) { busy = false; token = null; message = label("لم تكتمل الموافقة على Drive", "Drive authorization did not complete") }
    }
    // Profile changes invalidate the in-memory authorization; no token enters backups or preferences.
    LaunchedEffect(profileSession) {
        if (!currentSession()) {
            token=null; copies=emptyList(); delete=null; syncConflicts=0; reviewedPlan=null
            syncSecret?.fill('\u0000'); syncSecret=null
            password=false; syncPassword=false; automaticPassword=false; syncAutomaticPassword=false
            syncAutomatic=AutomaticUserSync.enabled(context); lastSyncSuccess=PortableSync(context).lastSuccess()
            vaultSyncEnabled=com.exmore.app.vault.VaultSync.enabled(context);vaultSyncPassword=false;vaultSyncMessage=""
            schedule=CloudReadinessStore(context).schedule(); retention=AutomaticDriveBackup.retention(context)
            syncHours=AutomaticUserSync.hours(context);syncWifi=AutomaticUserSync.wifiOnly(context)
        }
    }
    Text(label("التخزين السحابي — Google Drive", "Cloud storage — Google Drive"), style = MaterialTheme.typography.titleMedium)
    Text(label("نسخ مشفرة بكلمة مرور داخل حسابك. احتفظ بكلمة المرور للاستعادة على جهاز آخر.",
        "Password-encrypted backups in your own account. Keep the password for recovery on another device."))
    fun connect(interactive: Boolean) {
        val email = store.account()?.email
        if (email == null) { message = label("سجل الدخول أولًا", "Sign in first"); return }
        busy = true; accountEmail = email; accountSession=store.session(); token = null; copies=emptyList()
        val request = AuthorizationRequest.builder().setAccount(Account(email, "com.google"))
            .setRequestedScopes(listOf(Scope(CloudScope.DRIVE_APPDATA))).build()
        Identity.getAuthorizationClient(context).authorize(request).addOnSuccessListener { auth ->
            if (!currentSession()) { busy = false; return@addOnSuccessListener }
            if (auth.hasResolution()) {
                val intent = auth.pendingIntent
                if (interactive && intent != null) authorization.launch(IntentSenderRequest.Builder(intent).build()) else {
                    busy = false; message=label("يلزم إعادة الاتصال بـDrive","Drive authorization required")
                }
            } else {
                token = auth.accessToken?.takeIf { auth.grantedScopes.contains(CloudScope.DRIVE_APPDATA) }
                if (token != null) refresh() else { busy = false; message = label("لم يتم منح إذن Drive المطلوب", "Required Drive permission was not granted") }
            }
        }.addOnFailureListener { busy = false; message = label("تعذر الاتصال بـDrive؛ تحقق من الاتصال والصلاحية", "Unable to connect to Drive; check connection and authorization") }
    }
    LaunchedEffect(profileSession) { if (store.driveLinked() && !busy) connect(false) }
    if (token == null && profileSession == null) {
        GoogleSupportSignInActions(
            arabic = arabic,
            accountLinked = false,
            registrationAvailable = com.exmore.app.BuildConfig.REGISTERED_ACCOUNTS_ENABLED,
            enabled = !busy && store.configured() && context is android.app.Activity,
            forDrive = true,
        ) { registerAccount ->
            busy = true
            message = ""
            scope.launch {
                try {
                    store.signIn(context as android.app.Activity, registerAccount = registerAccount)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    busy = false
                    throw e
                } catch (_: Exception) {
                    busy = false
                    message = label("لم يكتمل تسجيل الدخول. حاول مرة أخرى.", "Sign-in did not complete. Try again.")
                    return@launch
                }
                connect(true)
            }
        }
        GoogleAccountPrivacyLink(arabic)
    } else if (token == null) Button(enabled = !busy, onClick = { connect(true) }, modifier = Modifier.fillMaxWidth()) {
        Text(label("ربط Google Drive", "Connect Google Drive"))
    }
    if (token != null) {
        Text(label("متصل بحساب Google Drive", "Google Drive connected"), color = MaterialTheme.colorScheme.primary)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected=cloudTab==0,onClick={cloudTab=0},label={Text(label("النسخ والاستعادة","Backup & restore"))})
            FilterChip(selected=cloudTab==1,onClick={cloudTab=1},label={Text(label("المزامنة","Sync"))})
        }
        if (cloudTab == 0) {
        Button(enabled = !busy, onClick = { password = true }) { Text(label("إنشاء نسخة مشفرة", "Create encrypted backup")) }
        TextButton(enabled = !busy, onClick = { refresh() }) { Text(label("استعراض النسخ", "Browse backups")) }
        }
        if (cloudTab == 1) {
        Text(label("المزامنة بين أجهزتي", "Sync my devices"),style=MaterialTheme.typography.titleMedium)
        Text(label("استخدم كلمة استعادة واحدة على أجهزتك. تُدمج السجلات مع تتبع الحذف، ويُطلب قرارك عند التعارض. لا يتم اختيار أحدث ملف بدل قاعدة بياناتك.",
            "Use the same recovery passphrase on your devices. Records and deletions are merged; conflicts require your choice. A latest-file snapshot never blindly replaces your database."))
        Button(enabled=!busy,onClick={syncPassword=true}) { Text(label("مزامنة الآن", "Sync now")) }
        if(com.exmore.app.BuildConfig.VAULT_PREVIEW_ENABLED){
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                Text(label("مزامنة الخزنة المشفرة","Encrypted vault sync"),Modifier.weight(1f))
                Switch(vaultSyncEnabled,{value->
                    com.exmore.app.vault.VaultSync.setEnabled(context,value);vaultSyncEnabled=value
                },enabled=!busy&&currentSession())
            }
            if(vaultSyncEnabled){
                Text(label("تستخدم نفس جدول المزامنة التلقائية، ويُراجع أي اختلاف داخل الخزنة بعد فتحها.","Uses the existing automatic sync schedule. Review any differing revision inside the unlocked vault."),style=MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled=!busy,onClick={vaultSyncPassword=true}){Text(label("مزامنة الخزنة الآن","Sync vault now"))}
                TextButton(onClick={context.startActivity(android.content.Intent(context,com.exmore.app.vault.VaultActivity::class.java))}){Text(label("فتح الخزنة ومراجعة النسخ","Open vault and review revisions"))}
                if(vaultSyncMessage.isNotBlank())Text(vaultSyncMessage)
            }
            HorizontalDivider()
        }
        Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
            Text(label("المزامنة التلقائية","Automatic sync"), Modifier.weight(1f))
            Switch(checked=syncAutomatic,enabled=!busy,onCheckedChange={ value ->
                if(value) syncAutomaticPassword=true else { AutomaticUserSync.disable(context);syncAutomatic=false }
            })
        }
        CloudChoice(label("تكرار المزامنة","Sync interval"),syncHours,AutomaticUserSync.intervals,
            { h -> if(h==1) label("كل ساعة","Every hour") else label("كل $h ساعات","Every $h hours") },
            { h -> AutomaticUserSync.updateSchedule(context,h,syncWifi);syncHours=h }, !busy)
        Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
            Text(label("Wi-Fi فقط","Wi-Fi only"),Modifier.weight(1f))
            Switch(checked=syncWifi,enabled=!busy,onCheckedChange={v->AutomaticUserSync.updateSchedule(context,syncHours,v);syncWifi=v})
        }
        if(lastSyncSuccess>0) Text(label("آخر مزامنة ناجحة: ", "Last successful sync: ")+cloudUiTime(lastSyncSuccess,arabic))
        if(syncAutomatic) Text(when(AutomaticUserSync.status(context)) {
            "conflicts" -> label("تحتاج التعارضات مراجعة: اضغط مزامنة الآن", "Conflicts need review: tap Sync now")
            "authorization_required" -> label("أعد الاتصال بحساب Drive للسماح بالمزامنة", "Reconnect Drive to allow synchronization")
            "success" -> label("آخر مزامنة تلقائية ناجحة", "Last automatic sync succeeded")
            "retry" -> label("المزامنة تحتاج إعادة محاولة", "Sync needs a retry")
            else -> label("مجدولة — الوقت تقديري حسب Android", "Scheduled — Android timing is approximate")
        })
        }
        if (cloudTab == 0) {
        if(copies.isEmpty()) Text(label("لا توجد نسخ محفوظة","No saved backups"))
        copies.forEach { entry ->
            Text("${entry.created} • ${entry.size / 1024} KB")
            TextButton(enabled = !busy, onClick = { scope.launch {
                busy = true
                val file = File(context.cacheDir, "drive-${java.util.UUID.randomUUID()}.tdsb")
                try { val session=requireNotNull(accountSession); val drive=client(); withContext(Dispatchers.IO) { drive.download(entry, file) }; check(currentSession() && store.session()==session); onImport(android.net.Uri.fromFile(file)) }
                catch (_: Exception) { file.delete(); message = label("تعذر تنزيل النسخة والتحقق منها", "Unable to download and verify backup") }
                finally { busy = false }
            } }) { Text(label("فحص واستعادة", "Inspect and restore")) }
            TextButton(enabled = !busy, onClick = { delete = entry }) { Text(label("حذف النسخة", "Delete backup")) }
        }
        Text(label("النسخ الاحتياطي التلقائي", "Automatic backup"))
        CloudChoice(label("تكرار النسخ","Backup frequency"),schedule.frequency,BackupFrequency.entries.toList(),
            { f -> when(f) {
                BackupFrequency.DISABLED -> label("إيقاف","Off")
                BackupFrequency.DAILY -> label("يومي","Daily")
                BackupFrequency.WEEKLY -> label("أسبوعي","Weekly")
                BackupFrequency.MONTHLY -> label("شهري","Monthly")
            } }, { f -> schedule=schedule.copy(frequency=f);if(f==BackupFrequency.DISABLED) AutomaticDriveBackup.disable(context) }, !busy)
        Text(label("Wi-Fi فقط", "Wi-Fi only"))
        Switch(checked = schedule.wifiOnly, onCheckedChange = { schedule = schedule.copy(wifiOnly = it) })
        Text(label("عدد النسخ التلقائية المحتفظ بها (يُحذف الأقدم). النسخ اليدوية محفوظة. التنفيذ تقديري حسب Android.",
            "Number of automatic copies to retain (older copies are deleted). Manual copies are retained. Android execution times are approximate."))
        CloudChoice(label("عدد النسخ","Copies to retain"),retention,listOf(1,5,10,20),{it.toString()},{retention=it},!busy)
        Button(enabled = !busy && schedule.frequency != BackupFrequency.DISABLED, onClick = { automaticPassword = true }) {
            Text(label("حفظ وتفعيل النسخ التلقائي", "Save and enable automatic backup"))
        }
        val success = AutomaticDriveBackup.lastSuccess(context)
        if(AutomaticDriveBackup.status(context)=="authorization_required") Text(label("النسخ التلقائي يحتاج مراجعة الاتصال أو الصلاحية؛ أعد الاتصال بـDrive ثم احفظ الجدول لإعادة المحاولة.", "Automatic backup needs connection or authorization review; reconnect Drive, then save the schedule to retry."))
        if (success > 0) Text(label("آخر نجاح: ", "Last success: ") + cloudUiTime(success,arabic))
        val next = AutomaticDriveBackup.nextEstimated(context)
        if (next > 0) Text(label("الموعد التقديري: ", "Estimated next run: ") + cloudUiTime(next,arabic))
        }
        HorizontalDivider()
        TextButton(onClick={advanced=!advanced}) { Text(label("إعدادات Drive المتقدمة","Advanced Drive settings")) }
        if(advanced) {
            TextButton(enabled=!busy,onClick={
                accountEmail?.let { RecoveryKeyStore.clear(context,it) }
                AutomaticDriveBackup.disable(context);AutomaticUserSync.disable(context);syncAutomatic=false
                schedule=CloudReadinessStore(context).schedule()
                message=label("تم إيقاف النسخ والمزامنة التلقائية. احتفظ بالمفتاح القديم للنسخ السابقة.","Automatic backup and sync stopped. Keep the previous key for older backups.")
            }) { Text(label("نسيان مفتاح الاستعادة المحفوظ","Forget saved recovery key")) }
            OutlinedButton(enabled=!busy,onClick={disconnect=true},modifier=Modifier.fillMaxWidth()) { Text(label("إلغاء ربط Drive","Disconnect Drive")) }
            TextButton(enabled=!busy,onClick={deleteAll=true}) { Text(label("حذف بيانات ExMore من Drive","Delete ExMore data from Drive"),color=MaterialTheme.colorScheme.error) }
        }
    }
    if(disconnect) AlertDialog(onDismissRequest={disconnect=false},title={Text(label("إلغاء ربط Drive؟","Disconnect Drive?"))},
        text={Text(label("تتوقف المزامنة والنسخ السحابي. لا يُطلب حذف بياناتك.","Cloud backup and sync stop. No data deletion is requested."))},
        confirmButton={TextButton(onClick={disconnect=false;busy=true;scope.launch {
            try { store.revokeDrive(); token=null;copies=emptyList();syncAutomatic=false;message=label("تم إلغاء ربط Drive","Drive disconnected") }
            catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){token=null;copies=emptyList();syncAutomatic=false;message=label("لم يتأكد إلغاء الصلاحية من Google","Google revocation not confirmed")}
            finally{busy=false}
        }}){Text(label("تأكيد","Confirm"))}},
        dismissButton={TextButton(onClick={disconnect=false}){Text(label("إلغاء","Cancel"))}})
    if(deleteAll) AlertDialog(onDismissRequest={deleteAll=false},title={Text(label("حذف جميع بيانات ExMore السحابية؟","Delete all ExMore cloud data?"))},
        text={Text(label("ستُحذف النسخ وبيانات المزامنة من Drive لهذا الحساب. بيانات الهاتف وسجل AppCore لا يتغيران. أوقف المزامنة والنسخ على الأجهزة الأخرى أولًا.","Deletes backups and sync data in this account. Phone data and AppCore registry remain unchanged. Stop sync and backup on other devices first."))},
        confirmButton={TextButton(onClick={deleteAll=false;busy=true;scope.launch {
            try {
                val session=requireNotNull(accountSession)
                val drive=client()
                AutomaticDriveBackup.disable(context);AutomaticUserSync.disable(context);syncAutomatic=false
                schedule=CloudReadinessStore(context).schedule()
                com.exmore.app.vault.VaultSync.setEnabled(context,false);vaultSyncEnabled=false
                withContext(Dispatchers.IO) {
                    com.exmore.app.vault.VaultSync.awaitStopped(context)
                    check(store.session()==session)
                    val entries=(drive.list()+drive.listSync()+drive.listVaultSync()).distinctBy{it.id}
                    entries.forEach { check(store.session()==session);drive.delete(it) }
                    check(store.session()==session && drive.list().isEmpty() && drive.listSync().isEmpty() && drive.listVaultSync().isEmpty())
                }
                copies=emptyList();message=label("تم حذف النسخ وبيانات المزامنة","Cloud backups and sync data deleted")
            } catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){message=label("لم يتأكد حذف جميع البيانات؛ راجع النسخ وأعد المحاولة","Deletion not fully confirmed; review and retry")}
            finally{busy=false}
        }}){Text(label("حذف نهائي","Delete permanently"),color=MaterialTheme.colorScheme.error)}},
        dismissButton={TextButton(onClick={deleteAll=false}){Text(label("إلغاء","Cancel"))}})
    if (busy) CircularProgressIndicator()
    if(vaultSyncPassword)RememberedRecoveryDialog(email=accountEmail,onDismiss={vaultSyncPassword=false}){secret->
        vaultSyncPassword=false;busy=true
        scope.launch{
            try{
                val session=requireNotNull(accountSession);val drive=client()
                val result=withContext(Dispatchers.IO){com.exmore.app.vault.VaultSync(context.applicationContext).run(drive,secret){store.session()==session}}
                vaultSyncMessage=when(result){
                    com.exmore.app.vault.VaultSync.Outcome.CURRENT,com.exmore.app.vault.VaultSync.Outcome.UPLOADED->label("تم التحقق من مزامنة الخزنة","Vault sync verified")
                    com.exmore.app.vault.VaultSync.Outcome.REVIEW->label("توجد نسخ تحتاج مراجعة داخل الخزنة","Vault revisions require review")
                    com.exmore.app.vault.VaultSync.Outcome.RESTORE_STAGED->label("افتح الخزنة واستعدها بمفتاح الاستعادة","Open vault and restore with its recovery key")
                    com.exmore.app.vault.VaultSync.Outcome.NO_VAULT->label("لا توجد خزنة محلية أو سحابية","No local or cloud vault")
                    else->label("المزامنة غير مفعلة","Vault sync is off")
                }
            }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){vaultSyncMessage=label("تعذرت مزامنة الخزنة؛ لم تُستبدل بياناتك","Vault sync failed; your records were not replaced")}
            finally{secret.fill('\u0000');busy=false}
        }
    }
    if(syncPassword) RememberedRecoveryDialog(email=accountEmail,onDismiss={syncPassword=false}) { secret -> syncPassword=false; sync(secret) }
    if(syncAutomaticPassword) RememberedRecoveryDialog(email=accountEmail,onDismiss={syncAutomaticPassword=false}) { secret ->
        syncAutomaticPassword=false;busy=true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val session=requireNotNull(accountSession)
                    val plan=PortableSync(context).prepare(client(),secret)
                    require(plan.conflicts.isEmpty() && store.session()==session)
                    AutomaticUserSync.enable(context,secret,syncHours,syncWifi)
                }
                syncAutomatic=true;message=label("تمت جدولة المزامنة التلقائية", "Automatic sync scheduled")
            } catch(_: Exception) { message=label("تعذر تفعيل المزامنة؛ نفّذ مزامنة يدوية وراجع الصلاحيات أولًا", "Unable to enable sync; run manual sync and review authorization first") }
            finally { secret.fill('\u0000');busy=false }
        }
    }
    if(syncConflicts>0) AlertDialog(onDismissRequest={syncConflicts=0;reviewedPlan=null;syncSecret?.fill('\u0000');syncSecret=null},
        title={Text(label("تعارضات تحتاج قرارك", "Conflicts need your decision"))},
        text={Text(label("يوجد $syncConflicts قرار مطلوب. البيانات المالية المرتبطة وحدة واحدة. بعد استعادة نسخة قديمة، اختر الإبقاء على البيانات المستعادة أو العودة إلى بيانات المزامنة الأحدث؛ وفي التعارضات العادية يقتصر الاختيار على السجلات المتعارضة. ستُنشأ نسخة أمان قبل التطبيق.",
            "$syncConflicts decisions needed. Related financial data is one unit. After restoring an older backup, choose to keep restored data or return to the latest synced data; ordinary conflicts affect only conflicting records. A safety copy is created before applying."))},
        confirmButton={TextButton(onClick={val secret=syncSecret;val plan=reviewedPlan;reviewedPlan=null;syncSecret=null;syncConflicts=0;if(secret!=null && plan!=null)sync(secret,false,plan) else secret?.fill('\u0000')}) {Text(label("الاحتفاظ بتعديلات جهازي", "Keep this device's changes"))}},
        dismissButton={TextButton(onClick={val secret=syncSecret;val plan=reviewedPlan;reviewedPlan=null;syncSecret=null;syncConflicts=0;if(secret!=null && plan!=null)sync(secret,true,plan) else secret?.fill('\u0000')}) {Text(label("استخدام النسخة الأخرى للتعارضات", "Use other version for conflicts"))}})
    if (message.isNotBlank()) Text(message)
    if (password) RememberedRecoveryDialog(email=accountEmail,onDismiss = { password = false }) { secret ->
        password = false; busy = true
        scope.launch {
            val file = File(context.cacheDir, "ExMore-${java.time.Instant.now().toEpochMilli()}.tdsb")
            try {
                withContext(Dispatchers.IO) {
                    var vaultReceipt:String?=null
                    val session=requireNotNull(accountSession)
                    file.outputStream().use { Neo4LocalBackup(context).exportEncrypted(db, it, BackupSection.entries.toSet(), secret,onVaultExported={id->vaultReceipt=id}) }
                    client().upload(file)
                    check(store.session()==session)
                    com.exmore.app.vault.VaultSecurityHistory.recordBackup(context,vaultReceipt,com.exmore.app.vault.VaultSecurityHistory.Destination.DRIVE)
                }
                message = label("اكتمل النسخ والتحقق بنجاح", "Backup completed and verified")
                com.exmore.app.appcore.AppCoreDiagnostics.operationalEvent(context,"backup_completed")
                refresh()
            } catch (_: Exception) { message = label("تعذر إتمام النسخ. لم يُسجل نجاح.", "Backup failed. No success recorded.") }
            finally { secret.fill('\u0000'); file.delete(); busy = false }
        }
    }
    if (automaticPassword) RememberedRecoveryDialog(email=accountEmail,onDismiss = { automaticPassword = false }) { secret ->
        automaticPassword = false
        try { check(currentSession()); AutomaticDriveBackup.configure(context, schedule, secret, retention); message = label("تمت جدولة النسخ؛ سيؤكد آخر نجاح اكتمال أول نسخة", "Backup scheduled; last success will confirm the first completed backup") }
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

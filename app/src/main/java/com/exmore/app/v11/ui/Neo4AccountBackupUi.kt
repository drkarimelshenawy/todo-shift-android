package com.exmore.app.v11.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.exmore.app.backup.*
import com.exmore.app.cloud.*
import com.exmore.app.v11.*
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Neo4AccountBackupPage(
    db: V11Database,
    financeAuthorized: Boolean,
    security: V11SecuritySettings,
    securityStore: V11SecurityStore,
    onUnlocked: () -> Unit,
    onRestored: (Neo4RestoredState) -> Unit,
    onBack: () -> Unit,
    onPolicy: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext
    val backup = remember { Neo4LocalBackup(app) }
    val cloud = remember { CloudReadinessStore(app) }
    val scope = rememberCoroutineScope()
    var schedule by remember { mutableStateOf(cloud.schedule()) }
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var advancedLocal by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<Uri?>(null) }
    var createdInFolder by remember { mutableStateOf(false) }
    var folder by remember { mutableStateOf(LocalBackupFolder.current(app)) }
    var saveAs by remember { mutableStateOf(false) }
    var lastLocation by remember { mutableStateOf(LocalBackupFolder.lastLocation(app)) }
    var pendingImport by remember { mutableStateOf<Uri?>(null) }
    var prepared by remember { mutableStateOf<Neo4PreparedRestore?>(null) }
    var encryptedInput by remember { mutableStateOf<ByteArray?>(null) }
    var exportPassword by remember { mutableStateOf<CharArray?>(null) }
    var requestExportPassword by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var includeVault by remember { mutableStateOf(com.exmore.app.vault.VaultBackupBridge.included(app)) }
    var vaultMessage by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var exportScope by remember { mutableStateOf(BackupSection.entries.toSet()) }
    var restoreScope by remember { mutableStateOf(BackupSection.entries.toSet()) }
    var restoreMode by remember { mutableStateOf(RestoreMode.MERGE) }
    var inspection by remember { mutableStateOf<RestoreInspection?>(null) }
    var inspectionError by remember { mutableStateOf<String?>(null) }
    var inspectionLimit by remember(inspection) {mutableIntStateOf(200)}
    var backupAuthorized by remember(security) { mutableStateOf(security.mode == V11LockMode.NONE && !security.biometricEnabled) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner, security) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP && (security.mode != V11LockMode.NONE || security.biometricEnabled)) backupAuthorized = false
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(prepared, restoreScope, restoreMode) {
        inspection = null
        inspectionError = null
        prepared?.let { value ->
            runCatching { withContext(Dispatchers.IO) { backup.inspect(value, restoreScope, restoreMode) } }
                .onSuccess { inspection = it }.onFailure { inspectionError = it.message }
        }
    }
    var lastLocal by remember { mutableLongStateOf(cloud.lastLocalSuccess()) }
    var lastBytes by remember { mutableLongStateOf(cloud.lastLocalBytes()) }
    val exportPicker =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/octet-stream")
        ) {
            createdInFolder = false
            pendingExport = it
            if (it == null) { exportPassword?.fill('\u0000'); exportPassword = null }
        }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { selected ->
        if(selected!=null) {
            try { LocalBackupFolder.select(app,selected);folder=LocalBackupFolder.current(app);message=null }
            catch(_:Exception) { failed=true;message=neoLiteral("اختر مجلدًا محليًا في التخزين الداخلي أو المستندات","Choose a local folder in internal storage or Documents") }
        }
    }
    val importPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
            pendingImport = it
        }
    BackHandler(
        enabled = busy
    ) { /* Restore/export cannot be abandoned halfway through a transaction. */
    }
    LaunchedEffect(backupAuthorized, pendingExport, pendingImport) {
        if (backupAuthorized && !busy && (pendingExport != null || pendingImport != null)) {
            val destination = pendingExport
            val removeIncomplete = createdInFolder
            createdInFolder = false
            val source = pendingImport
            pendingExport = null
            pendingImport = null
            busy = true
            message = null
            failed = false
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        if (destination != null) {
                            var count = 0L
                            var vaultReceipt:String?=null
                            val digest = java.security.MessageDigest.getInstance("SHA-256")
                            context.contentResolver.openOutputStream(destination, "wt")?.use { raw
                                ->
                                val counted =
                                    object : java.io.OutputStream() {
                                        override fun write(value: Int) {
                                            raw.write(value)
                                            digest.update(value.toByte())
                                            count++
                                        }

                                        override fun write(
                                            buffer: ByteArray,
                                            offset: Int,
                                            length: Int,
                                        ) {
                                            raw.write(buffer, offset, length)
                                            digest.update(buffer,offset,length)
                                            count += length
                                        }

                                        override fun flush() = raw.flush()

                                        override fun close() = raw.close()
                                    }
                                val secret = exportPassword ?: error("Backup password required")
                                try { backup.exportEncrypted(db, counted, exportScope, secret,onVaultExported={id->vaultReceipt=id}) }
                                finally { secret.fill('\u0000'); exportPassword = null }
                            } ?: error("Cannot open backup destination")
                            val expected=digest.digest()
                            val actual=java.security.MessageDigest.getInstance("SHA-256")
                            var read=0L
                            requireNotNull(context.contentResolver.openInputStream(destination)).use { input ->
                                val buffer=ByteArray(65536)
                                while(true) { val n=input.read(buffer);if(n<0)break;read+=n;require(read<=count);actual.update(buffer,0,n) }
                            }
                            require(count>0 && read==count && expected.contentEquals(actual.digest())) { "Backup verification failed" }
                            LocalBackupFolder.record(app,destination)
                            cloud.localSuccess(count)
                            com.exmore.app.vault.VaultSecurityHistory.recordBackup(app,vaultReceipt,com.exmore.app.vault.VaultSecurityHistory.Destination.LOCAL)
                            null
                        } else
                            context.contentResolver.openInputStream(source!!)?.use {
                                backup.preview(it)
                            } ?: error("Cannot read backup file")
                    }
                }
                result
                    .onSuccess { value ->
                        if (value == null) {
                            lastLocal = cloud.lastLocalSuccess()
                            lastBytes = cloud.lastLocalBytes()
                            lastLocation = LocalBackupFolder.lastLocation(app)
                            message = neoLiteral("تم إنشاء النسخة المحلية", "Local backup created")
                            com.exmore.app.appcore.AppCoreDiagnostics.operationalEvent(context,"backup_completed")
                        } else { restoreScope = value.preview.availableSections; prepared = value }
                    }
                    .onFailure {
                        if(destination!=null && removeIncomplete) withContext(Dispatchers.IO) {
                            runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver,destination) }
                        }
                        exportPassword?.fill('\u0000');exportPassword=null
                        if (it is BackupPasswordRequired) encryptedInput = it.envelope
                        failed = it !is BackupPasswordRequired
                        message =
                            neoLiteral("تعذر إتمام العملية: ", "Operation failed: ") +
                                (it.message ?: it.javaClass.simpleName)
                    }
                busy = false
            }
        }
    }
    if (busy)
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        ) {
            Surface(shape = MaterialTheme.shapes.large) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    CircularProgressIndicator()
                    Text(neoLabel("جارٍ التحقق أو حفظ النسخة…", "Validating or writing backup…"))
                }
            }
        }
    if (!backupAuthorized) {
        Column(Modifier.fillMaxSize()) {
            if (!LocalNeoShellPageHeader.current)
                TextButton(onClick = onBack) { Text(neoLabel("رجوع", "Back")) }
            Text(
                neoLabel(
                    "تحتوي النسخ على بيانات مالية؛ تحقق من هويتك أولًا",
                    "Backups contain financial data. Verify your identity first.",
                ),
                Modifier.padding(16.dp),
            )
            V11AccountsUnlockScreen(security, securityStore) { backupAuthorized = true; onUnlocked() }
        }
        return
    }
    if (requestExportPassword) RememberedRecoveryDialog(onDismiss = { requestExportPassword = false }) { secret ->
        exportPassword?.fill('\u0000'); exportPassword = secret; requestExportPassword = false
        if(saveAs) {
            saveAs=false
            exportPicker.launch("ExMore-${java.time.LocalDate.now()}.tdsb")
        } else {
            val chosen=LocalBackupFolder.current(app)
            if(chosen==null) {
                exportPassword?.fill('\u0000');exportPassword=null
                folderPicker.launch(LocalBackupFolder.initial())
            } else {
                busy=true
                scope.launch {
                    try {
                        val destination=withContext(Dispatchers.IO) { LocalBackupFolder.create(app,chosen) }
                        createdInFolder=true;pendingExport=destination
                    } catch(e:kotlinx.coroutines.CancellationException){throw e}
                    catch(_:Exception) { exportPassword?.fill('\u0000');exportPassword=null;failed=true;message=neoLiteral("تعذر إنشاء الملف في المجلد","Unable to create file in the folder") }
                    finally { busy=false }
                }
            }
        }
    }
    encryptedInput?.let { envelope -> BackupImportPasswordDialog(envelope, backup, onDismiss = { encryptedInput = null }) { value ->
        restoreScope = value.preview.availableSections; prepared = value; encryptedInput = null; message = null; failed = false
    } }
    BackHandler(enabled=page!=0 && !busy && prepared==null) { page=0 }
    val scroll = remember(page) { androidx.compose.foundation.ScrollState(0) }
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!LocalNeoShellPageHeader.current)
            TextButton(onClick = onBack) { Text(neoLabel("رجوع", "Back")) }
        if (!LocalNeoShellPageHeader.current)
            Text(
                neoLabel("الحساب والنسخ الاحتياطي", "Account & Backup"),
                style = MaterialTheme.typography.titleLarge,
            )
        if(page==0) {
            listOf(1 to neoLabel("حسابي","My account"),2 to neoLabel("النسخ الاحتياطي المحلي","Local backup"),3 to neoLabel("Google Drive والمزامنة","Google Drive & sync")).forEach { (id,title) ->
                OutlinedButton(onClick={page=id},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)) {
                    Text(title,Modifier.weight(1f));Text("›")
                }
            }
            if(com.exmore.app.BuildConfig.VAULT_PREVIEW_ENABLED) {
                Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){
                        Text("ExMore Vault")
                        Text(neoLabel("تضمين الخزنة المشفرة في النسخ المحلية وDrive","Include encrypted vault in local and Drive backups"),style=MaterialTheme.typography.bodySmall)
                    }
                    Switch(includeVault,{v->com.exmore.app.vault.VaultBackupBridge.include(app,v);includeVault=v},enabled=com.exmore.app.vault.VaultBackupBridge.exists(app))
                }
            }
            TextButton(onClick=onPolicy){Text(neoLabel("سياسة النسخ والمزامنة","Backup & sync policy"))}
        }
        if(page!=0) TextButton(onClick={page=0},enabled=!busy){Text(neoLabel("‹ الحساب والبيانات","‹ Account & data"))}
        if(page==1) GoogleAccountSettings(arabic=!LocalNeoEnglish.current)
        if(page==3) GoogleDriveSettings(db,onImport={pendingImport=it},arabic=!LocalNeoEnglish.current,onRestored=onRestored)
        if(page==2) {
        Text(neoLabel("النسخ الاحتياطي المحلي","Local backup"),style=MaterialTheme.typography.titleMedium)
        Text(neoLabel("نسخ مشفرة؛ النسخ القديمة مدعومة أيضًا.","Encrypted backups; older backups are also supported."),style=MaterialTheme.typography.bodySmall)
        TextButton(onClick={advancedLocal=!advancedLocal}) {Text(neoLabel("خيارات النسخ المتقدمة","Advanced backup options"))}
        if(advancedLocal) {
            BackupScopeControls(exportScope) { exportScope=it }
            TextButton(onClick={RecoveryKeyStore.clear(app);AutomaticDocumentBackup.disable(app);message=neoLiteral("تم إيقاف النسخ التلقائي. احتفظ بالمفتاح القديم للنسخ السابقة.","Automatic backup stopped. Keep your old key for previous backups.")}) { Text(neoLabel("نسيان مفتاح الاستعادة المحفوظ","Forget saved recovery key")) }
            TextButton(onClick={saveAs=true;requestExportPassword=true},enabled=!busy && exportScope.isNotEmpty()){Text(neoLabel("تصدير إلى ملف آخر","Export to another file"))}
        }
        Text(neoLabel("مكان الحفظ","Save location"),style=MaterialTheme.typography.titleSmall)
        Text(folder?.let(LocalBackupFolder::label) ?: neoLabel("اختر مجلد ExMore في التخزين الداخلي أو المستندات","Choose an ExMore folder in internal storage or Documents"),style=MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick={folderPicker.launch(folder ?: LocalBackupFolder.initial())},enabled=!busy,modifier=Modifier.fillMaxWidth()){
            Text(neoLabel("اختيار / تغيير المجلد","Choose / change folder"))
        }
        Button(
            enabled = !busy && exportScope.isNotEmpty() && folder!=null,
            onClick = { saveAs=false;requestExportPassword = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(neoLabel("نسخ الآن", "Back up now"))
        }
        OutlinedButton(
            enabled = !busy,
            onClick = {
                importPicker.launch(
                    arrayOf("application/zip", "application/json", "application/octet-stream")
                )
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(neoLabel("فحص نسخة للاستعادة", "Inspect backup for restore"))
        }
        Text(
            if (lastLocal > 0)
                neoLabel("آخر نسخة محلية: ", "Last local backup: ") +
                    Instant.ofEpochMilli(lastLocal) +
                    " • $lastBytes bytes"
            else neoLabel("لا توجد نسخة محلية ناجحة مسجلة", "No successful local backup recorded"),
            style = MaterialTheme.typography.bodySmall,
        )
        lastLocation?.let { Text(neoLabel("آخر ملف: ","Last file: ")+it,style=MaterialTheme.typography.bodySmall) }
        message?.let {
            Text(
                it,
                color =
                    if (failed) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface,
            )
        }
        val safetyCopies = remember {
            java.io
                .File(app.filesDir, "safety-copies")
                .listFiles()
                ?.filter { it.extension in setOf("zip","sealed") }
                ?.sortedByDescending { it.lastModified() }
                .orEmpty()
        }
        if (safetyCopies.isNotEmpty()) {
            Text(
                neoLabel("نسخ أمان قبل التعديلات الكبرى", "Safety copies before major changes"),
                style = MaterialTheme.typography.titleSmall,
            )
            safetyCopies.take(5).forEach { file ->
                TextButton(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            try {
                                prepared =
                                    withContext(Dispatchers.IO) {
                                        openNeoSafetyCopy(file).use { backup.preview(it) }
                                    }
                            } catch (e: Exception) {
                                failed = true
                                message = e.message
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) {
                    Text(
                        neoLabel("فحص نسخة ", "Inspect copy ") +
                            java.time.Instant.ofEpochMilli(file.lastModified())
                    )
                }
            }
        }
        HorizontalDivider()
        key(folder) { AutomaticDocumentBackupSettings(arabic = !LocalNeoEnglish.current,selectedFolder=folder,sharedFolder=true) }
        }
        if(page==3) message?.let { Text(it,color=if(failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
    }
    prepared?.let { pending ->
        AlertDialog(
            onDismissRequest = { if (!busy) prepared = null },
            title = { Text(neoLabel("مراجعة قبل الاستعادة", "Review before restoring")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BackupScopeControls(restoreScope, pending.preview.availableSections) { restoreScope = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RestoreMode.entries.forEach { mode -> FilterChip(selected = restoreMode == mode, onClick = { restoreMode = mode }, label = { Text(if (mode == RestoreMode.MERGE) neoLabel("دمج", "Merge") else neoLabel("استبدال", "Replace")) }) }
                    }
                    Text("${pending.preview.createdAt} • ${pending.preview.appVersion}")
                    if(pending.preview.vaultIncluded && !com.exmore.app.BuildConfig.VAULT_PREVIEW_ENABLED)
                        Text(neoLabel("النسخة تحتوي خزنة؛ إصدار التطبيق الحالي لا يتيح استعادتها. احتفظ بملف النسخة الأصلي.","This backup includes a vault. This build cannot restore it; keep the original file."),style=MaterialTheme.typography.bodySmall)
                    if(pending.preview.vaultIncluded && com.exmore.app.BuildConfig.VAULT_PREVIEW_ENABLED) {
                        Text(neoLabel("تحتوي النسخة على خزنة مشفرة. استعادتها مستقلة عن البيانات العادية.","This backup includes an encrypted vault. Its restore is separate from normal data."),style=MaterialTheme.typography.bodySmall)
                        OutlinedButton(enabled=!busy && !com.exmore.app.vault.VaultBackupBridge.exists(app),onClick={
                            busy=true
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO){backup.stageVaultRestore(pending,pending.token)}
                                    vaultMessage=neoLiteral("تم تجهيز الخزنة. افتح ExMore Vault وأدخل مفتاح الاستعادة.","Vault staged. Open ExMore Vault and enter the recovery key.")
                                }catch(e:kotlinx.coroutines.CancellationException){throw e}
                                catch(_:Exception){vaultMessage=neoLiteral("لم يتم تجهيز الخزنة؛ لم تتغير بياناتها.","Vault not staged; its data is unchanged.")}
                                finally{busy=false}
                            }
                        }){Text(neoLabel("تجهيز استعادة الخزنة","Prepare vault restore"))}
                        vaultMessage?.let{Text(it,style=MaterialTheme.typography.bodySmall)}
                    }
                    Text(neoLabel("ملاحظات: ${pending.preview.notes} • ورديات: ${pending.preview.shifts} • أحداث: ${pending.preview.events}","Notes: ${pending.preview.notes} • shifts: ${pending.preview.shifts} • events: ${pending.preview.events}"))
                    Text(
                        neoLabel(
                            "تقاويم: ${pending.preview.calendars} • أيام: ${pending.preview.days} • مهام: ${pending.preview.tasks} • دفعات: ${pending.preview.payments} • صور: ${pending.preview.images}",
                            "Calendars: ${pending.preview.calendars} • days: ${pending.preview.days} • tasks: ${pending.preview.tasks} • payments: ${pending.preview.payments} • images: ${pending.preview.images}",
                        )
                    )
                    Text(
                        neoLabel(
                            "تُنشأ نسخة أمان تلقائيًا. الاستبدال يخص الأقسام المحددة فقط، وتُحفظ التبعيات المشتركة الحالية.",
                            "A safety snapshot is created automatically. Replace affects selected sections; current shared dependencies are preserved.",
                        )
                    )
                    inspection?.let { plan ->
                        if(plan.details.isNotEmpty()) {
                            Text(neoLabel("تفاصيل الفحص (${minOf(inspectionLimit,plan.details.size)} سجل من ${plan.details.size})","Inspection details (${minOf(inspectionLimit,plan.details.size)} of ${plan.details.size} records)"),style=MaterialTheme.typography.titleSmall)
                            plan.details.take(inspectionLimit).forEach {Text(it,style=MaterialTheme.typography.labelSmall)}
                            if(inspectionLimit<plan.details.size) TextButton(onClick={inspectionLimit+=200}) {Text(neoLabel("عرض المزيد من السجلات","Show more records"))}
                        }
                        Text(neoLabel("إضافات: ${plan.additions} • متطابق: ${plan.duplicates} • تعارضات: ${plan.conflicts} • استبدال: ${plan.replacements} • تبعيات مشتركة: ${plan.dependencies}", "Additions: ${plan.additions} • duplicates: ${plan.duplicates} • conflicts: ${plan.conflicts} • replacements: ${plan.replacements} • shared dependencies: ${plan.dependencies}"))
                        if (BackupSection.CASHBOOK in restoreScope) Text(neoLabel("حسابات: ${plan.cashAccounts} • قيود: ${plan.cashTransactions} • مديونيات: ${plan.cashDebts}", "Accounts: ${plan.cashAccounts} • transactions: ${plan.cashTransactions} • debts: ${plan.cashDebts}"))
                        if (BackupSection.CASHBOOK in restoreScope) Text(neoLabel("تُفحص قيود كاش بوك قبل الحفظ؛ يُرفض تعارض المعرفات والدفعات المرتبطة.", "Cash Book identifiers and linked receipts are validated before writing; conflicts are rejected."))
                    }
                    inspectionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (restoreMode == RestoreMode.MERGE && (inspection?.conflicts ?: 0) > 0) Text(neoLabel("توجد تعارضات: راجع النسخة واختر الاستبدال إن كان مقصودًا.", "Conflicting records: review the backup and choose Replace if intended."), color = MaterialTheme.colorScheme.error)
                    if (pending.preview.legacyJson)
                        Text(
                            neoLabel(
                                "هذه صيغة JSON قديمة: تستعيد V11 فقط وتحتفظ بأماكن العمل والإعدادات الحالية.",
                                "Legacy JSON restores V11 only, preserving current workplaces and settings.",
                            )
                        )
                }
            },
            confirmButton = {
                Button(
                    enabled = !busy && inspection != null && restoreScope.isNotEmpty() && !(restoreMode == RestoreMode.MERGE && inspection!!.conflicts > 0),
                    onClick = {
                        scope.launch {
                            busy = true
                            runCatching {
                                    withContext(Dispatchers.IO) {
                                        backup.restore(pending, pending.token, restoreScope, restoreMode, inspection!!.currentFingerprint)
                                    }
                                }
                                .onSuccess { value ->
                                    prepared = null
                                    onRestored(value)
                                    failed = false
                                    message =
                                        neoLiteral(
                                            "تمت الاستعادة المحلية والتحقق من الحفظ. إضافات: ${inspection?.additions ?: 0} • استبدالات: ${inspection?.replacements ?: 0} • متطابق: ${inspection?.duplicates ?: 0}",
                                            "Restore committed and validated. Additions: ${inspection?.additions ?: 0} • replacements: ${inspection?.replacements ?: 0} • duplicates: ${inspection?.duplicates ?: 0}",
                                        ) +
                                            if (value.warnings.isEmpty()) ""
                                            else " • " + value.warnings.joinToString()
                                }
                                .onFailure {
                                    failed = true
                                    message =
                                        neoLiteral("تعذرت الاستعادة: ", "Restore failed: ") +
                                            it.message
                                }
                            busy = false
                        }
                    },
                ) {
                    Text(neoLabel("تأكيد الاستعادة", "Confirm restore"))
                }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { prepared = null }) {
                    Text(neoLabel("إلغاء", "Cancel"))
                }
            },
        )
    }
}

@Composable
private fun BackupScopeControls(selected: Set<BackupSection>, available: Set<BackupSection> = BackupSection.entries.toSet(), onChange: (Set<BackupSection>) -> Unit) {
    val presets = listOf(
        neoLabel("الكل", "Full application") to available,
        neoLabel("التقويم", "Calendar only") to setOf(BackupSection.CALENDAR),
        neoLabel("التقويم والمستحقات", "Calendar + Salary") to setOf(BackupSection.CALENDAR, BackupSection.SALARY),
        neoLabel("كاش بوك كامل", "Complete Cash Book") to setOf(BackupSection.CASHBOOK, BackupSection.SALARY),
        neoLabel("المهام والملاحظات", "Notes + Tasks") to setOf(BackupSection.TASKS),
        neoLabel("الإعدادات", "Settings only") to setOf(BackupSection.SETTINGS),
    )
    Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        presets.filter { (_, scope) -> available.containsAll(scope) }.forEach { (label, scope) ->
            FilterChip(selected == scope, onClick = { onChange(scope) }, label = { Text(label) })
        }
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        available.forEach { section -> FilterChip(section in selected, onClick = { onChange(if (section in selected) selected - section else selected + section) }, label = { Text(when (section) {
            BackupSection.CALENDAR -> neoLabel("التقويم", "Calendar")
            BackupSection.TASKS -> neoLabel("المهام والملاحظات", "Tasks + Notes")
            BackupSection.SALARY -> neoLabel("المستحقات", "Salary")
            BackupSection.CASHBOOK -> neoLabel("الإدارة المالية", "Cash Book")
            BackupSection.SETTINGS -> neoLabel("الإعدادات", "Settings")
        }) }) }
    }
}

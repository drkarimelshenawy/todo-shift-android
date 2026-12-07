package com.exmore.app.v11.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.exmore.app.R
import com.exmore.app.data.AppStorage
import com.exmore.app.v11.*
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class NeoReloadSlot {
    var action: (() -> Unit)? = null
}

@Composable
fun V11Home(
    initialDate: LocalDate? = null,
    initialTab: Int = 0,
    initialTaskAction: String? = null,
    initialTaskId: String? = null,
    entry: NeoEntry? = null,
    onEntryConsumed: () -> Unit = {},
) {
    val context = LocalContext.current

    val runtime = remember { V11Runtime(context.applicationContext) }

    val oldStorage = remember { AppStorage(context.applicationContext) }

    val uiStore = remember { V11UiSettingsStore(context.applicationContext) }

    val securityStore = remember { V11SecurityStore(context.applicationContext) }

    val activeCalendarStore = remember { V11ActiveCalendarStore(context.applicationContext) }

    val writeScope = rememberCoroutineScope()
    var effectsRefreshJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var writeBusy by remember { mutableStateOf(false) }
    var reloadBusy by remember { mutableStateOf(false) }
    val reloadSlot = remember { NeoReloadSlot() }
    var writeFailure by remember { mutableStateOf<String?>(null) }
    var recoveryOpen by remember { mutableStateOf(false) }
    var bootAttempt by remember { mutableIntStateOf(0) }
    var bootFailure by remember { mutableStateOf(false) }
    var boot by
        remember(bootAttempt) { mutableStateOf<com.exmore.app.backup.Neo4BootState?>(null) }
    LaunchedEffect(bootAttempt) {
        bootFailure = false
        try {
            boot =
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    NeoSmartStore(context.applicationContext).snapshot()
                    val confirmed = runtime.start()
                    val legacy = oldStorage.load()
                    // Complete essential rate reconciliation before exposing editable state.
                    // Doing this after rendering lets the first paint race a background DB write.
                    val reconciled = NeoRatePolicy.reconcile(confirmed, legacy.workplaces)
                    if (reconciled != confirmed) {
                        com.exmore.app.backup.Neo4LocalBackup(context.applicationContext)
                            .commitDatabase(confirmed, reconciled)
                    }
                    // Never block initial screen rendering on reminders or widget Binder calls.
                    com.exmore.app.backup.Neo4BootState(
                        reconciled,
                        legacy,
                        uiStore.load(),
                        NeoAppearanceStore(context.applicationContext).load(),
                        securityStore.load(),
                        activeCalendarStore.load(),
                    )
                }
            // Journal remains durable; retry side effects only after the UI has loaded.
            writeScope.launch {
                kotlinx.coroutines.delay(1500)
                withContext(Dispatchers.IO) {
                    runCatching { NeoCommittedEffects(context).reconcileCurrent() }
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            bootFailure = true
        }
    }
    if (recoveryOpen)
        SafeStorageRecovery(
            onDismiss = { recoveryOpen = false },
            onRecovered = {
                // Recreate all remembered state only after a successful, explicitly confirmed
                // recovery.
                (context as? android.app.Activity)?.recreate()
            },
        )
    if (writeFailure != null)
        androidx.compose.ui.window.Dialog(
            onDismissRequest = {},
            properties =
                androidx.compose.ui.window.DialogProperties(
                    dismissOnBackPress = false,
                    dismissOnClickOutside = false,
                ),
        ) {
            Surface(shape = MaterialTheme.shapes.large) {
                Column(
                    Modifier.heightIn(max = 440.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                        Text(
                            "حالة الحفظ / Save status",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            if (writeFailure!!.startsWith("Data saved;"))
                                "حُفظت البيانات؛ تحديث الخدمات يحتاج إعادة محاولة. / Data saved; service refresh needs retry."
                            else
                                "لم يتأكد الحفظ؛ المسودة باقية للمراجعة والمحاولة. / Save not confirmed; your draft remains for review and retry."
                        )
                        Text(writeFailure!!, style = MaterialTheme.typography.bodySmall)
                        if (boot != null)
                            TextButton(
                                onClick = { reloadSlot.action?.invoke() },
                                enabled = !writeBusy,
                            ) {
                                Text("إعادة التحميل مع حفظ المسودة / Reload and keep draft")
                            }
                        TextButton(onClick = { writeFailure = null }) {
                            Text("العودة للمحرر / Return to editor")
                        }
                }
            }
        }
    var showWriteProgress by remember { mutableStateOf(false) }
    LaunchedEffect(writeBusy) {
        showWriteProgress = false
        if (writeBusy) {
            kotlinx.coroutines.delay(400)
            showWriteProgress = true
        }
    }
    val loaded = boot
    if (loaded == null) {
        Surface(Modifier.fillMaxSize()) {
            Box(contentAlignment = Alignment.Center) {
                if (bootFailure)
                    Column(
                        Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("تعذر فتح البيانات بأمان / Unable to open data safely")
                        Text("لا إعادة ضبط تلقائية / No automatic data reset")
                        Button(onClick = { bootAttempt++ }) { Text("إعادة المحاولة / Retry") }
                        OutlinedButton(onClick = { recoveryOpen = true }) {
                            Text("استعادة نسخة موثوقة / Recover from backup")
                        }
                    }
                else {
                    // Display the approved brand artwork only while essential data loads.
                    // No artificial startup delay; recovery/error actions above stay usable.
                    ExMoreBootSplash()
                }
            }
        }
        return
    }

    var securitySettings by remember { mutableStateOf(loaded.security) }

    var accountsUnlocked by remember {
        mutableStateOf(
            !(securitySettings.anyProtection) ||
                (securitySettings.mode == V11LockMode.NONE && !securitySettings.biometricEnabled)
        )
    }



    var backgroundAt by remember { mutableLongStateOf(0L) }

    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, securitySettings) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    backgroundAt = System.currentTimeMillis()

                    if (
                        (securitySettings.anyProtection) &&
                            (securitySettings.mode != V11LockMode.NONE ||
                                securitySettings.biometricEnabled) &&
                            securitySettings.autoLockMinutes == 0
                    ) {
                        accountsUnlocked = false
                    }
                }

                Lifecycle.Event.ON_START -> {
                    if (
                        (securitySettings.anyProtection) &&
                            (securitySettings.mode != V11LockMode.NONE ||
                                securitySettings.biometricEnabled) &&
                            backgroundAt > 0L
                    ) {
                        val limit = securitySettings.autoLockMinutes * 60_000L

                        if (
                            securitySettings.autoLockMinutes == 0 ||
                                System.currentTimeMillis() - backgroundAt >= limit
                        ) {
                            accountsUnlocked = false
                        }
                    }
                }

                else -> Unit
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // PIN protection hides locked records in the UI; it must not force
    // FLAG_SECURE onto unrelated tabs in a shared Activity.
    DisposableEffect(context, securitySettings.protectApplication) {
        val window = (context as? android.app.Activity)?.window
        if (securitySettings.protectApplication)
            window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        else
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) }
    }
    var db by remember { mutableStateOf(loaded.database) }
    var cashSyncError by remember { mutableStateOf<String?>(null) }
    var cashSyncNotice by remember { mutableStateOf<String?>(null) }
    // Startup reconciliation of historical receipts must not falsely signal a new deposit.
    var acknowledgedCashRevisions by remember {
        mutableStateOf(loaded.database.payments.filter { it.cashBookAccountId != null }
            .associate { it.id to it.cashBookRevision })
    }
    var cashSyncAttempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(db.payments, cashSyncAttempt) {
        val changed = db.payments.filter { payment ->
            payment.cashBookAccountId != null &&
                acknowledgedCashRevisions[payment.id] != payment.cashBookRevision
        }
        try {
            withContext(Dispatchers.IO) {
                com.exmore.app.integration.SalaryCashSync.reconcile(context.applicationContext, db)
            }
            cashSyncError = null
            acknowledgedCashRevisions = db.payments.filter { it.cashBookAccountId != null }
                .associate { it.id to it.cashBookRevision }
            if (changed.isNotEmpty()) {
                cashSyncNotice = if (changed.all { it.reversedAt != null })
                    "تم ترحيل إلغاء الاستلام إلى Cash Book دون إضافة دخل جديد. / Receipt reversal reconciled."
                else
                    "تم حفظ الاستلام وترحيل دخل واحد إلى حساب Cash Book المختار. / One income posted to Cash Book."
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            cashSyncNotice = null
            cashSyncError = "تم حفظ الدفعة. تعذر ترحيلها إلى كاش بوك؛ أعد المحاولة دون تسجيلها مرة أخرى. / Receipt saved. Cash Book posting pending; retry without adding another receipt."
        }
    }
    cashSyncError?.let { message ->
        AlertDialog(onDismissRequest = { cashSyncError = null },
            title = { Text("Cash Book") }, text = { Text(message) },
            confirmButton = { TextButton(onClick = { cashSyncAttempt++ }) { Text("إعادة المحاولة / Retry") } },
            dismissButton = { TextButton(onClick = { cashSyncError = null }) { Text("إغلاق / Close") } })
    }
    if (cashSyncError == null) cashSyncNotice?.let { message ->
        AlertDialog(onDismissRequest = { cashSyncNotice = null },
            title = { Text("Cash Book") }, text = { Text(message) },
            confirmButton = { TextButton(onClick = { cashSyncNotice = null }) { Text("تم / OK") } })
    }

    var oldData by remember { mutableStateOf(loaded.legacy) }

    var activeCalendarId by remember { mutableStateOf(loaded.activeCalendarId) }

    LaunchedEffect(db.calendars, activeCalendarId) {
        val valid = db.calendars.any { it.id == activeCalendarId }

        if (!valid) {
            val fallback = db.calendars.sortedBy { it.order }.firstOrNull()?.id

            try {
                withContext(Dispatchers.IO) { activeCalendarStore.save(fallback) }
                activeCalendarId = fallback
            } catch (failure: Exception) {
                writeFailure = failure.message ?: "Unable to save primary calendar"
            }
        }
    }

    var uiSettings by remember { mutableStateOf(loaded.ui) }

    val neoStore = remember { NeoAppearanceStore(context.applicationContext) }
    var neoAppearance by remember { mutableStateOf(loaded.appearance) }
    val navigation = rememberSaveable(saver = NeoNavigator.saver) { NeoNavigator(if (entry != null || initialTab != 0) initialTab else NeoLaunchPreferences(context).landingTab) }
    val leaveGate = remember { NeoLeaveGate() }
    val financialAccess = accountsUnlocked || !(securitySettings.protectApplication || securitySettings.protectAccounts || securitySettings.protectCashBook || securitySettings.protectSalary)
    val routeState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    fun go(action: () -> Unit) {
        if (!writeBusy && writeFailure == null) leaveGate.request(action)
    }
    var pendingTaskAction by rememberSaveable { mutableStateOf(initialTaskAction) }
    var pendingTaskId by rememberSaveable { mutableStateOf(initialTaskId) }
    var pendingSharedNoteText by rememberSaveable { mutableStateOf<String?>(null) }
    var requestedFinanceSection by rememberSaveable { mutableStateOf<String?>(null) }
    var temporaryFocus by remember { mutableStateOf(false) }
    var calendarAction by remember { mutableStateOf<NeoQuickAction?>(null) }
    var calendarActionId by remember { mutableIntStateOf(0) }
    var calendarManagerRequest by remember { mutableIntStateOf(0) }

    val contentAlpha = remember { androidx.compose.animation.core.Animatable(1f) }

    LaunchedEffect(
        navigation.tab,
        uiSettings.experience,
        neoAppearance.motion,
        neoAppearance.reduceMotion,
        neoAppearance.palette,
        neoAppearance.brightness,
        neoAppearance.accentHex,
        neoAppearance.transition,
        neoAppearance.transitionSpeed,
        neoAppearance.optionalTransitions,
        neoAppearance.performance,
        temporaryFocus,
    ) {
        if (
            uiSettings.experience == V11Experience.PREMIUM &&
                neoAppearance.motionMillis > 0 &&
                !temporaryFocus &&
                !(neoAppearance.performance == NeoPerformance.AUTO &&
                    (context.getSystemService(android.content.Context.ACTIVITY_SERVICE)
                            as android.app.ActivityManager)
                        .isLowRamDevice)
        ) {
            contentAlpha.snapTo(0f)
            contentAlpha.animateTo(
                1f,
                androidx.compose.animation.core.tween(neoAppearance.motionMillis),
            )
        } else contentAlpha.snapTo(1f)
    }

    var launchDate by
        rememberSaveable(
            stateSaver =
                androidx.compose.runtime.saveable.Saver<LocalDate, String>(
                    save = { it.toString() },
                    restore = { LocalDate.parse(it) },
                )
        ) {
            mutableStateOf(initialDate ?: LocalDate.now())
        }

    var month by
        rememberSaveable(
            stateSaver =
                androidx.compose.runtime.saveable.Saver<YearMonth, String>(
                    save = { it.toString() },
                    restore = { YearMonth.parse(it) },
                )
        ) {
            mutableStateOf(YearMonth.from(launchDate))
        }

    LaunchedEffect(entry?.token, writeBusy, writeFailure) {
        val request = entry ?: return@LaunchedEffect
        if (writeBusy || writeFailure != null) return@LaunchedEffect
        // Consume delivery once when offered to the guard. Keep editing cancels the route;
        // a later save must not unexpectedly replay a rejected warm link.
        onEntryConsumed()
        go {
            navigation.selectTab(request.tab)
            request.date?.let {
                launchDate = it
                month = YearMonth.from(it)
            }
            pendingTaskAction = request.taskAction
            pendingTaskId = request.taskId
            pendingSharedNoteText = request.sharedNoteText
            requestedFinanceSection = request.financeSection
            calendarAction = null
        }
    }
    var moneyVisible by remember { mutableStateOf(!securitySettings.hideAmounts) }

    LaunchedEffect(moneyVisible, securitySettings.protectAccounts, securitySettings.hideAmounts) {
        // Finance privacy is persisted and widget IPC delivered off the Compose main thread.
        withContext(Dispatchers.IO) {
            com.exmore.app.widget.Neo4WidgetPrivacy.update(
                context.applicationContext,
                !moneyVisible || securitySettings.protectAccounts || securitySettings.hideAmounts,
            )
        }
    }

    val undoHistory = remember { mutableStateListOf<V11Database>() }
    val displayedDb = db
    val displayedLegacy = oldData
    fun saveDb(value: V11Database, recordUndo: Boolean = true, completed: (Boolean) -> Unit = {}) {
        if (writeBusy || writeFailure != null) {
            completed(false)
            return
        }
        val expected = displayedDb
        if (expected != db) {
            writeFailure = "Data changed; reopen before editing. No overwrite was made."
            completed(false)
            return
        }
        writeBusy = true
        writeScope.launch {
            var committed = false
            try {
                withContext(Dispatchers.IO) {
                    com.exmore.app.backup
                        .Neo4LocalBackup(context.applicationContext)
                        .commitDatabase(expected, value)
                }
                committed = true
                if (recordUndo) {
                    undoHistory.add(expected)
                    if (undoHistory.size > 20) undoHistory.removeAt(0)
                } else if (undoHistory.isNotEmpty()) undoHistory.removeAt(undoHistory.lastIndex)
                db = value

            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                writeFailure = failure.message ?: "Storage failure"
            } finally {
                writeBusy = false
                completed(committed)
                if (committed) {
                    effectsRefreshJob?.cancel()
                    effectsRefreshJob = writeScope.launch {
                        // Coalesce rapid strokes. The durable journal also schedules OS retries.
                        kotlinx.coroutines.delay(350)
                        withContext(Dispatchers.IO) {
                            runCatching { NeoCommittedEffects(context).reconcileCurrent() }
                        }
                    }
                }
            }
        }
    }

    fun saveWorkplaces(
        workplaces: List<com.exmore.app.data.Workplace>,
        completed: (Boolean) -> Unit = {},
        proposed: V11Database? = null,
    ) {
        if (writeBusy || writeFailure != null) {
            completed(false)
            return
        }
        val expectedLegacy = displayedLegacy
        val expected = displayedDb
        writeBusy = true
        writeScope.launch {
            var committed = false
            try {
                val (savedLegacy, savedDb) =
                    withContext(Dispatchers.IO) {
                        com.exmore.app.backup
                            .Neo4LocalBackup(context.applicationContext)
                            .updateWorkplaces(expectedLegacy, expected, workplaces, proposed)
                    }
                committed = true
                oldData = savedLegacy
                db = savedDb
                withContext(Dispatchers.IO) {
                    runCatching { NeoCommittedEffects(context).reconcileCurrent() }
                        .onFailure {
                            writeFailure =
                                "Data saved; reminder/widget refresh is pending and will retry on reopening."
                        }
                }
            } catch (failure: Exception) {
                writeFailure = failure.message ?: "Workplace save not confirmed; draft retained"
            } finally {
                writeBusy = false
                completed(committed)
            }
        }
    }

    fun adoptRestore(state: com.exmore.app.backup.Neo4RestoredState) {
        db = state.database
        oldData = state.legacy
        uiSettings = state.ui
        neoAppearance = state.appearance
        activeCalendarId = state.activeCalendarId
        undoHistory.clear()
        accountsUnlocked =
            securitySettings.mode == V11LockMode.NONE && !securitySettings.biometricEnabled
    }

    fun reloadEditorData() {
        if (writeBusy) return
        writeBusy = true
        reloadBusy = true
        writeFailure = null
        writeScope.launch {
            try {
                val confirmed =
                    withContext(Dispatchers.IO) {
                        synchronized(com.exmore.app.backup.Neo4DataGate.monitor) {
                            runtime.start() to oldStorage.load()
                        }
                    }
                if (confirmed.first != db || confirmed.second != oldData) undoHistory.clear()
                db = confirmed.first
                oldData = confirmed.second
            } catch (failure: Exception) {
                writeFailure = failure.message ?: "Reload failed; draft retained"
            } finally {
                writeBusy = false
                reloadBusy = false
            }
        }
    }
    SideEffect { reloadSlot.action = { reloadEditorData() } }
    var resumeRefreshPending by remember { mutableStateOf(false) }
    LaunchedEffect(resumeRefreshPending, writeBusy, writeFailure) {
        if (resumeRefreshPending && !writeBusy && writeFailure == null) {
            resumeRefreshPending = false
            reloadEditorData()
        }
    }
    DisposableEffect(lifecycleOwner) {
        // Initial boot already loads the current committed database. Android delivers
        // the first ON_RESUME when we register this observer, even on initial launch.
        // Avoid immediately repeating the expensive recovery and full DB parse.
        var initialResumeObserved = false
        val observer =
            androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                    if (!initialResumeObserved) {
                        initialResumeObserved = true
                    } else if (!writeBusy && writeFailure == null) {
                        resumeRefreshPending = false
                        reloadEditorData()
                    } else resumeRefreshPending = true
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun saveAppearance(value: NeoAppearance, done: () -> Unit = {}) {
        if (writeBusy || writeFailure != null) return
        writeBusy = true
        writeScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    synchronized(com.exmore.app.backup.Neo4DataGate.monitor) {
                        NeoCommittedEffects(context).prepareWidgets()
                        neoStore.save(value)
                    }
                }
                neoAppearance = value
                done()
                withContext(Dispatchers.IO) {
                    runCatching { NeoCommittedEffects(context).reconcileCurrent() }
                }
            } catch (failure: Exception) {
                writeFailure = failure.message ?: "Appearance save failed; preview retained"
            } finally {
                writeBusy = false
            }
        }
    }

    fun saveUi(value: V11UiSettings) {
        if (writeBusy || writeFailure != null) return
        val expected = uiSettings
        writeBusy = true
        writeScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    synchronized(com.exmore.app.backup.Neo4DataGate.monitor) {
                        check(uiStore.load() == expected) { "Settings changed; reopen before editing" }
                        NeoCommittedEffects(context).prepareWidgets()
                        uiStore.save(value)
                    }
                }
                uiSettings = value
                withContext(Dispatchers.IO) {
                    runCatching { NeoCommittedEffects(context).reconcileCurrent() }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                writeFailure = failure.message ?: "Settings save failed"
            } finally {
                writeBusy = false
            }
        }
    }

    BackHandler(enabled = navigation.canBack) { go { navigation.back() } }

    val sectionTitle =
        if (uiSettings.experience == V11Experience.PREMIUM) {
            when {
                navigation.workplacesOpen -> stringResource(R.string.premium_title_workplaces)
                navigation.tab == 0 -> stringResource(R.string.premium_nav_calendar)
                navigation.tab == 1 -> stringResource(R.string.premium_nav_schedules)
                navigation.tab == 2 -> neoLabel("الملاحظات", "Notes")
                navigation.tab == 3 -> stringResource(R.string.premium_nav_settings)
                navigation.tab == 4 -> stringResource(R.string.premium_nav_tasks)
                else -> stringResource(R.string.premium_nav_calendar)
            }
        } else {
            when {
                navigation.workplacesOpen -> "أماكن العمل"
                navigation.tab == 0 -> "التقويم"
                navigation.tab == 1 -> neoLabel("الإدارة المالية", "Cash Book")
                navigation.tab == 2 -> neoLabel("الملاحظات", "Notes")
                navigation.tab == 3 -> "الإعدادات"
                navigation.tab == 4 -> neoLabel("المهام والملاحظات", "Tasks & Notes")
                else -> "التقويم"
            }
        }

    NeoEnvironment(
        appearance = neoAppearance,
        enabled = uiSettings.experience == V11Experience.PREMIUM,
        onChange = { value -> saveAppearance(value) },
    ) {
        V11AppThemeProvider(
            theme = uiSettings.appTheme,
            experience = uiSettings.experience,
            premiumBrightness = uiSettings.premiumBrightness,
        ) {
            androidx.compose.runtime.CompositionLocalProvider(
                LocalNeoShellPageHeader provides
                    (uiSettings.experience == V11Experience.PREMIUM && navigation.featureOpen && navigation.feature !in setOf("ABOUT", "LEGAL")),
                LocalNeoLeaveGate provides leaveGate,
                LocalNeoAppearanceCommit provides { value, done -> saveAppearance(value, done) },
                LocalNeoOpenNoteTask provides {taskId -> pendingTaskAction="open";pendingTaskId=taskId;navigation.selectTab(4)},
                LocalNeoNoteCommitted provides
                    { next ->
                        undoHistory.add(db)
                        if (undoHistory.size > 20) undoHistory.removeAt(0)
                        db = next
                    },
                LocalNeoFinanceAccess provides { accountsUnlocked || !(securitySettings.protectApplication || securitySettings.protectAccounts || if(navigation.tab==1) securitySettings.protectCashBook else securitySettings.protectSalary) },
                LocalNeoRestoreCommitted provides { state -> adoptRestore(state) },
                LocalNeoWorkplaceCommitRequest provides
                    { places, completed ->
                        saveWorkplaces(places, completed)
                    },
                LocalNeoRejectWrite provides { message -> writeFailure = message },
                LocalNeoCommitRequest provides
                    { next, completed ->
                        saveDb(next, completed = completed)
                    },
                LocalNeoEditorWriteState provides NeoEditorWriteState(writeBusy, writeFailure, showWriteProgress),
                LocalV11NeoEnabled provides (uiSettings.experience == V11Experience.PREMIUM),
                LocalNeoFeatures provides
                    NeoFeatureNavigator { id, owner ->
                        go {
                            when (id) {
                                "TASK_DETAIL" -> {
                                    navigation.back()
                                    navigation.selectTab(4)
                                    pendingTaskAction = "open"
                                    pendingTaskId = owner
                                }
                                "WORKPLACES" -> {
                                    navigation.openWorkplaces()
                                }
                                "CALENDAR_MANAGER" -> {
                                    navigation.openCalendarManager()
                                    calendarManagerRequest++
                                }
                                else -> {
                                    navigation.openFeature(id, owner)
                                }
                            }
                        }
                    },
                LocalNeoUndo provides
                    NeoUndoAction(
                        undoHistory.isNotEmpty() &&
                            !writeBusy &&
                            ModernOperations.canUndo(db, undoHistory.last(), financialAccess)
                    ) {
                        if (
                            undoHistory.isNotEmpty() &&
                                ModernOperations.canUndo(db, undoHistory.last(), financialAccess)
                        ) {
                            val audit =
                                AuditEntryV11(
                                    java.util.UUID.randomUUID().toString(),
                                    "UNDO",
                                    "DATABASE",
                                    "last-edit",
                                    "User confirmed undo",
                                )
                            saveDb(undoHistory.last().copy(auditLog = db.auditLog + audit), false)
                        }
                    },
                LocalNeoFocus provides temporaryFocus,
                LocalNeoFocusChange provides { temporaryFocus = it },
                LocalNeoNavigateDate provides
                    { date ->
                        launchDate = date
                        month = YearMonth.from(date)
                        navigation.selectTab(0)
                        calendarAction = null
                    },
            ) {
                val navigationFrame =
                    neoNavigationFrame(
                        neoAppearance,
                        contentAlpha.value,
                        androidx.compose.ui.platform.LocalLayoutDirection.current ==
                            androidx.compose.ui.unit.LayoutDirection.Rtl,
                        LocalNeoRuntimeReduced.current || temporaryFocus,
                    )
                val standaloneInfo = navigation.featureOpen && navigation.feature in setOf("ABOUT", "LEGAL")
                val notificationPromptAllowed = accountsUnlocked || !securitySettings.anyProtection ||
                    (securitySettings.mode == V11LockMode.NONE && !securitySettings.biometricEnabled)
                if (notificationPromptAllowed) com.exmore.app.appcore.ExMoreFirstNotificationPrompt(arabic = !LocalNeoEnglish.current)
                if ((securitySettings.protectApplication ||
                    (navigation.tab==0 && securitySettings.protectCalendar) ||
                    (navigation.tab==2 && securitySettings.protectNotes) ||
                    (navigation.tab==1 && (securitySettings.protectCashBook||securitySettings.protectAccounts)) ||
                    (navigation.tab==4 && securitySettings.protectTasks)) &&
                    (securitySettings.mode != V11LockMode.NONE || securitySettings.biometricEnabled) &&
                    !accountsUnlocked) {
                    V11AccountsUnlockScreen(settings = securitySettings, securityStore = securityStore,
                        onUnlocked = { accountsUnlocked = true })
                } else Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    topBar = {
                        if (!standaloneInfo) Column {
                            V11GlobalHeader(
                                onBack =
                                    if (navigation.featureOpen) ({ go { navigation.back() } })
                                    else null,
                                calendarActions = navigation.tab == 0 && navigation.isRoot,
                                onToday = {
                                    calendarAction = NeoQuickAction.TODAY
                                    calendarActionId++
                                },
                                onAdd = {
                                    calendarAction = NeoQuickAction.ADD_SHIFT
                                    calendarActionId++
                                },
                                onManage = { calendarManagerRequest++ },
                                onOverview = { go { navigation.openFeature("SEARCH") } },
                                featureDestination =
                                    if (!navigation.isRoot) ""
                                    else
                                        when (navigation.tab) {
                                            0 -> "Calendar"
                                            1 -> "Cash Book"
                                            4 -> "Tasks"
                                            2 -> "Notes"
                                            else -> "Settings"
                                        },
                                title =
                                    if (uiSettings.experience == V11Experience.PREMIUM)
                                        when {
                                            navigation.featureOpen ->
                                                NeoFeatureCatalog.get(navigation.feature)?.let {
                                                    neoLabel(it.ar, it.en)
                                                } ?: neoLabel("أدوات", "Tools")
                                            navigation.workplacesOpen ->
                                                neoLabel("أماكن العمل", "Workplaces")
                                            navigation.tab == 0 -> neoLabel("التقويم", "Calendar")
                                            navigation.tab == 1 -> neoLabel("الإدارة المالية", "Cash Book")
                                            navigation.tab == 2 -> neoLabel("الملاحظات", "Notes")
                                            navigation.tab == 3 -> neoLabel("الإعدادات", "Settings")
                                            else -> neoLabel("المهام", "Tasks")
                                        }
                                    else sectionTitle,
                                showMoneyAction =
                                    navigation.tab == 1 && navigation.isRoot && accountsUnlocked,
                                moneyVisible = moneyVisible,
                                onToggleMoney = { moneyVisible = !moneyVisible },
                            )
                        }
                    },
                    bottomBar = {
                        if (!standaloneInfo) Column {
                            if (showWriteProgress) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
                        if (uiSettings.experience == V11Experience.PREMIUM) {
                            V11PremiumBottomBar(
                                selectedTab = navigation.tab,
                                onSelectTab = { destination ->
                                    go {
                                        pendingTaskAction = null
                                        pendingTaskId = null
                                        calendarAction = null
                                        requestedFinanceSection = null
                                        navigation.selectTab(destination)
                                    }
                                },
                            )
                        } else {
                            V11HeroBottomBar(
                                selectedTab = navigation.tab,
                                onSelectTab = { destination ->
                                    go {
                                        pendingTaskAction = null
                                        pendingTaskId = null
                                        calendarAction = null
                                        requestedFinanceSection = null
                                        navigation.selectTab(destination)
                                    }
                                },
                            )
                        }
                        }
                    },
                ) { padding ->
                    Box(
                        modifier =
                            Modifier.fillMaxSize()
                                .padding(padding)
                                .then(
                                    if (uiSettings.experience == V11Experience.PREMIUM)
                                        Modifier.graphicsLayer {
                                            alpha = navigationFrame.alpha
                                            translationX = navigationFrame.x * size.width
                                            translationY = navigationFrame.y * size.height
                                            scaleX = navigationFrame.scale
                                            scaleY = navigationFrame.scale
                                            rotationY = navigationFrame.rotationY
                                            cameraDistance = 12f * density
                                        }
                                    else Modifier
                                )
                    ) {
                        if (uiSettings.experience == V11Experience.PREMIUM)
                            Neo4Atmosphere(Modifier.matchParentSize())
                        routeState.SaveableStateProvider(navigation.stateKey) {
                            if (navigation.featureOpen) {
                                BackHandler { navigation.back() }
                                key(navigation.feature, navigation.owner) {
                                    if (navigation.feature == "WORK_SUMMARY") {
                                        NeoOperationalWorkSummary(db, oldData.workplaces, month, {month=it})
                                    } else if (
                                        NeoFeatureRoutePolicy.isSettingsPage(navigation.feature)
                                    ) {
                                        NeoRescueSettings(
                                            db,
                                            uiSettings,
                                            securitySettings,
                                            securityStore,
                                            accountsUnlocked,
                                            { accountsUnlocked = true },
                                            {
                                                securitySettings = it
                                                moneyVisible = !it.hideAmounts
                                                accountsUnlocked =
                                                    !(it.anyProtection) ||
                                                        (it.mode == V11LockMode.NONE &&
                                                            !it.biometricEnabled)
                                            },
                                            { saveUi(it) },
                                            { state -> adoptRestore(state) },
                                            initialPage = navigation.feature,
                                            onBack = { navigation.back() },
                                        )
                                    } else
                                        NeoModernHub(
                                            db,
                                            oldData.workplaces,
                                            financialAccess,
                                            moneyVisible,
                                            { saveDb(it) },
                                            { date ->
                                                navigation.back()
                                                launchDate = date
                                                month = YearMonth.from(date)
                                                navigation.selectTab(0)
                                                calendarAction = null
                                            },
                                            { navigation.back() },
                                            onRevealMoney = {
                                                // Explicit user action; finance lock remains authoritative.
                                                if (financialAccess && !moneyVisible) moneyVisible = true
                                            },
                                            initialSection = navigation.feature,
                                            searchScope = when(navigation.tab) { 4 -> "TASKS"; 2 -> "SALARY"; 1 -> "CASHBOOK"; 3 -> "SETTINGS"; else -> "CALENDAR" },
                                            focused = true,
                                            initialOwner = navigation.owner,
                                            initialMonth = month,
                                        )
                                }
                            } else if (navigation.workplacesOpen) {
                                V11WorkplacesScreen(
                                    workplaces = NeoRatePolicy.display(db, oldData.workplaces),
                                    database = db,
                                    saveDetails = {places,next,done->saveWorkplaces(places,{ok->if(ok)done()},next)},
                                    datedRateKeys = NeoRatePolicy.ownedKeys(db),
                                    protectedWorkplaceIds =
                                        (db.days
                                                .flatMap { it.segments }
                                                .mapNotNull { it.workplaceId } +
                                                db.tasks.mapNotNull { it.workplaceId })
                                            .toSet(),
                                    onBack = { navigation.back() },
                                    onSaveWorkplaces = { saveWorkplaces(it) },
                                )
                            } else {
                                when (navigation.tab) {
                                    0 ->
                                        Column(modifier = Modifier.fillMaxSize()) {
                                            Box(modifier = Modifier.weight(1f)) {
                                                V11CalendarScreen(
                                                    managerRequest = calendarManagerRequest,
                                                    onManagerHandled = {
                                                        calendarManagerRequest = 0
                                                    },
                                                    onOpenWorkplaces = {
                                                        navigation.openWorkplaces()
                                                    },
                                                    financeAuthorized = financialAccess,
                                                    financeAmountsVisible = moneyVisible,
                                                    quickAction = calendarAction,
                                                    quickActionId = calendarActionId,
                                                    month = month,
                                                    initialDate = launchDate,
                                                    db = db,
                                                    workplaces = oldData.workplaces,
                                                    uiSettings = uiSettings,
                                                    activeCalendarId = activeCalendarId,
                                                    onActiveCalendarChange = { id ->
                                                        try {
                                                            activeCalendarStore.save(id)
                                                            activeCalendarId = id
                                                        } catch (failure: Exception) {
                                                            writeFailure =
                                                                failure.message
                                                                    ?: "Unable to save primary calendar"
                                                        }
                                                    },
                                                    onMonthChange = { month = it },
                                                    onDatabaseChange = { saveDb(it) },
                                                    onUiSettingsChange = { saveUi(it) },
                                                )
                                            }
                                        }

                                    1 ->
                                        if (
                                            securitySettings.protectAccounts &&
                                                (securitySettings.mode != V11LockMode.NONE ||
                                                    securitySettings.biometricEnabled) &&
                                                !accountsUnlocked
                                        ) {
                                            V11AccountsUnlockScreen(
                                                settings = securitySettings,
                                                securityStore = securityStore,
                                                onUnlocked = { accountsUnlocked = true },
                                            )
                                        } else {
                                            com.exmore.app.integration.EmbeddedCashBookScreen(
                                                weekStart = java.time.DayOfWeek.of(neoAppearance.firstWeekday),
                                                entrySection = requestedFinanceSection,
                                                legacyObligationsContent = {
                                                    if ((securitySettings.protectAccounts || securitySettings.protectCashBook ||
                                                        securitySettings.protectSalary || securitySettings.protectApplication) &&
                                                        !accountsUnlocked)
                                                        V11AccountsUnlockScreen(securitySettings,securityStore) { accountsUnlocked = true }
                                                    else V11ObligationsPanel(
                                                        month = month, db = db,
                                                        moneyVisible = moneyVisible,
                                                        securitySettings = securitySettings,
                                                        securityStore = securityStore,
                                                        onDatabaseChange = { saveDb(it) },
                                                    )
                                                },
                                                salaryContent = {
                                                    if(securitySettings.protectSalary&&!accountsUnlocked) V11AccountsUnlockScreen(securitySettings,securityStore) {accountsUnlocked=true}
                                                    else V11FinanceScreen(
                                                        month = month,
                                                        db = db,
                                                        workplaces = oldData.workplaces,
                                                        moneyVisible = moneyVisible,
                                                        onPrevious = { month = month.minusMonths(1) },
                                                        onNext = { month = month.plusMonths(1) },
                                                        onToggleMoney = { moneyVisible = !moneyVisible },
                                                        securitySettings = securitySettings,
                                                        securityStore = securityStore,
                                                        onDatabaseChange = { saveDb(it) },
                                                    )
                                                },
                                            )
                                        }

                                    2 ->
                                        V11TasksScreen(
                                            db = db,
                                            workplaces = oldData.workplaces,
                                            initialAction = pendingTaskAction ?: "notes",
                                            initialTaskId = pendingTaskId,
                                            initialSharedNoteText = pendingSharedNoteText,
                                            fixedNotesTab = true,
                                            onInitialActionHandled = {
                                                pendingTaskAction = null
                                                pendingTaskId = null
                                                pendingSharedNoteText = null
                                            },
                                            onDatabaseChange = { saveDb(it) },
                                        )

                                    3 ->
                                        V11MoreScreen(
                                            workplaces = oldData.workplaces,
                                            financeAuthorized = financialAccess,
                                            onAccountsUnlocked = { accountsUnlocked = true },
                                            onNeoRestored = { state -> adoptRestore(state) },
                                            db = db,
                                            uiSettings = uiSettings,
                                            moneyVisible = moneyVisible,
                                            securitySettings = securitySettings,
                                            securityStore = securityStore,
                                            onSecuritySettingsChange = {
                                                securitySettings = it

                                                moneyVisible = !it.hideAmounts

                                                accountsUnlocked =
                                                    !(it.anyProtection) ||
                                                        (it.mode == V11LockMode.NONE &&
                                                            !it.biometricEnabled)
                                            },
                                            onDatabaseRestored = { saveDb(it) },
                                            onUiSettingsChange = { saveUi(it) },
                                            onToggleMoney = { moneyVisible = !moneyVisible },
                                            onOpenWorkplaces = { navigation.openWorkplaces() },
                                        )

                                    4 ->
                                        if (securitySettings.protectTasks &&
                                            (securitySettings.mode != V11LockMode.NONE || securitySettings.biometricEnabled) &&
                                            !accountsUnlocked) {
                                            V11AccountsUnlockScreen(settings = securitySettings, securityStore = securityStore,
                                                onUnlocked = { accountsUnlocked = true })
                                        } else V11TasksScreen(
                                            financeAuthorized = financialAccess,
                                            moneyVisible = moneyVisible,
                                            onQuickAction = { action ->
                                                navigation.selectTab(0)
                                                calendarAction = action
                                                calendarActionId++
                                            },
                                            db = db,
                                            workplaces = oldData.workplaces,
                                            initialAction = pendingTaskAction ?: "tasks",
                                            fixedNotesTab = false,
                                            initialTaskId = pendingTaskId,
                                            initialSharedNoteText = pendingSharedNoteText,
                                            onInitialActionHandled = {
                                                pendingTaskAction = null
                                                pendingTaskId = null
                                                pendingSharedNoteText = null
                                            },
                                            onDatabaseChange = { saveDb(it) },
                                        )

                                    else ->
                                        V11CalendarScreen(
                                            managerRequest = calendarManagerRequest,
                                            onManagerHandled = { calendarManagerRequest = 0 },
                                            onManagerDismiss = {
                                                if (navigation.hasParent) navigation.back()
                                            },
                                            onOpenWorkplaces = { navigation.openWorkplaces() },
                                            financeAuthorized = financialAccess,
                                            financeAmountsVisible = moneyVisible,
                                            month = month,
                                            initialDate = launchDate,
                                            db = db,
                                            workplaces = oldData.workplaces,
                                            uiSettings = uiSettings,
                                            activeCalendarId = activeCalendarId,
                                            onActiveCalendarChange = { id ->
                                                try {
                                                    activeCalendarStore.save(id)
                                                    activeCalendarId = id
                                                } catch (failure: Exception) {
                                                    writeFailure =
                                                        failure.message
                                                            ?: "Unable to save primary calendar"
                                                }
                                            },
                                            onMonthChange = { month = it },
                                            onDatabaseChange = { saveDb(it) },
                                            onUiSettingsChange = { saveUi(it) },
                                        )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun V11HeroBottomBar(selectedTab: Int, onSelectTab: (Int) -> Unit) {
    // Keep the approved five destinations at stable physical positions.
    // Arabic text remains shaped by its own content; language alone never
    // reverses where Calendar, Tasks, Salary, Cash Book and Settings sit.
    CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides
            androidx.compose.ui.unit.LayoutDirection.Ltr
    ) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .navigationBarsPadding()
                    .height(82.dp)
                    .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            V11BottomDestination(
                modifier = Modifier.weight(1f),
                label = neoLiteral("الإدارة المالية", "Cash Book"),
                selected = selectedTab == 1,
                onClick = { onSelectTab(1) },
                icon = { Icon(Icons.Default.DateRange, contentDescription = null) },
            )

            V11BottomDestination(
                modifier = Modifier.weight(1f),
                label = neoLiteral("المهام", "Tasks"),
                selected = selectedTab == 4,
                onClick = { onSelectTab(4) },
                icon = { Icon(Icons.Default.CheckCircle, contentDescription = null) },
            )

            V11CalendarHeroDestination(
                modifier = Modifier.weight(1.15f),
                selected = selectedTab == 0,
                onClick = { onSelectTab(0) },
            )

            V11BottomDestination(
                modifier = Modifier.weight(1f),
                label = neoLiteral("الملاحظات", "Notes"),
                selected = selectedTab == 2,
                onClick = { onSelectTab(2) },
                icon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
            )

            V11BottomDestination(
                modifier = Modifier.weight(1f),
                label = neoLiteral("الإعدادات", "Settings"),
                selected = selectedTab == 3,
                onClick = { onSelectTab(3) },
                icon = { Icon(Icons.Default.Settings, contentDescription = null) },
            )
        }
    }
    }
}

@Composable
private fun V11BottomDestination(
    modifier: Modifier = Modifier,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val color =
        if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.onSurfaceVariant

    TextButton(
        modifier = modifier.fillMaxHeight(),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            CompositionLocalProvider(LocalContentColor provides color) {
                Box(modifier = Modifier.size(25.dp), contentAlignment = Alignment.Center) { icon() }
            }

            Spacer(Modifier.height(3.dp))

            Text(
                text = label,
                color = color,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun V11CalendarHeroDestination(
    modifier: Modifier = Modifier,
    selected: Boolean,
    onClick: () -> Unit,
) {
    TextButton(
        modifier = modifier.fillMaxHeight(),
        onClick = onClick,
        contentPadding = PaddingValues(0.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Surface(
                modifier = Modifier.size(if (selected) 54.dp else 50.dp),
                shape = MaterialTheme.shapes.extraLarge,
                color =
                    if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.primaryContainer,
                shadowElevation = if (selected) 7.dp else 3.dp,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.CalendarMonth,
                        contentDescription = neoLiteral("التقويم", "Calendar"),
                        modifier = Modifier.size(28.dp),
                        tint =
                            if (selected) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            Spacer(Modifier.height(2.dp))

            Text(
                neoLiteral("التقويم", "Calendar"),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Black,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun V11GlobalHeader(
    title: String,
    showMoneyAction: Boolean = false,
    moneyVisible: Boolean = true,
    onToggleMoney: () -> Unit = {},
    calendarActions: Boolean = false,
    onToday: () -> Unit = {},
    onAdd: () -> Unit = {},
    onManage: () -> Unit = {},
    onOverview: () -> Unit = {},
    featureDestination: String = "",
    onBack: (() -> Unit)? = null,
) {
    if (LocalV11NeoEnabled.current) {
        val p = LocalNeoAppearance.current
        Neo4CompactHeader(
            title,
            calendarActions,
            showMoneyAction,
            moneyVisible,
            onToggleMoney,
            onToday,
            onAdd,
            onManage,
            false,
            onOverview,
            featureDestination,
            onBack,
        )
        return
    }
    Surface(
        modifier = Modifier.fillMaxWidth().statusBarsPadding(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 1.dp,
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .then(
                        if (LocalV11NeoEnabled.current) Modifier.heightIn(min = 64.dp)
                        else Modifier.height(64.dp)
                    )
                    .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.foundation.Image(
                painter = painterResource(R.drawable.exmore_header_icon),
                contentDescription = "ExMore",
                modifier = Modifier.size(40.dp).exMoreLaunchLogoAnchor().clip(MaterialTheme.shapes.medium),
            )

            Spacer(Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "ExMore — Life Planner",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                )

                Text(
                    title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            if (showMoneyAction) {
                IconButton(onClick = onToggleMoney) {
                    Icon(
                        imageVector =
                            if (moneyVisible) Icons.Default.Visibility
                            else Icons.Default.VisibilityOff,
                        contentDescription =
                            if (moneyVisible) neoLiteral("إخفاء المبالغ", "Hide amounts")
                            else neoLiteral("إظهار المبالغ", "Show amounts"),
                    )
                }
            }
        }
    }
}

@Composable
internal fun V11PremiumBottomBar(selectedTab: Int, onSelectTab: (Int) -> Unit) {
    // The five navigation destinations have fixed physical positions across locales.
    CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides
            androidx.compose.ui.unit.LayoutDirection.Ltr
    ) {
        Surface(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(26.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.surface),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 4.dp,
        ) {
            NavigationBar(containerColor = Color.Transparent, tonalElevation = 0.dp) {
                listOf(
                    Triple(1, neoLabel("الإدارة المالية", "Finance"), Icons.Rounded.AccountBalanceWallet),
                    Triple(4, neoLabel("المهام", "Tasks"), Icons.Rounded.CheckCircle),
                    Triple(0, neoLabel("التقويم", "Calendar"), Icons.Rounded.CalendarMonth),
                    Triple(2, neoLabel("الملاحظات", "Notes"), Icons.Rounded.Edit),
                    Triple(3, neoLabel("الإعدادات", "Settings"), Icons.Rounded.Settings),
                )
                    .forEach { (index, label, icon) ->
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = { onSelectTab(index) },
                            icon = { Icon(icon, contentDescription = null) },
                            label = {
                                val width =
                                    androidx.compose.ui.platform.LocalConfiguration.current
                                        .screenWidthDp
                                        .dp / 5 - 2.dp
                                val large =
                                    androidx.compose.ui.platform.LocalDensity.current.fontScale >
                                        1.3f
                                Text(
                                    label,
                                    modifier = Modifier.widthIn(max = width),
                                    maxLines = 2,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    style =
                                        MaterialTheme.typography.labelSmall.copy(
                                            fontSize = if (large) 10.sp else 11.sp
                                        ),
                                    fontWeight =
                                        if (selectedTab == index) FontWeight.Bold
                                        else FontWeight.Normal,
                                )
                            },
                            alwaysShowLabel = true,
                            colors =
                                NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.secondary,
                                    indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurface,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurface,
                                ),
                        )
                    }
            }
        }
    }
}




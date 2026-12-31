package com.exmore.app.v11.ui

import android.graphics.Color as AndroidColor
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.exmore.app.data.Workplace
import com.exmore.app.v11.*
import java.time.LocalDate
import java.time.YearMonth

private fun v11Color(hex: String): Color =
    runCatching { Color(AndroidColor.parseColor(hex)) }.getOrDefault(Color(0xFF90CAF9))

@Composable
fun V11CalendarScreen(
    month: YearMonth,
    initialDate: LocalDate = LocalDate.now(),
    db: V11Database,
    workplaces: List<Workplace>,
    uiSettings: V11UiSettings,
    activeCalendarId: String?,
    onActiveCalendarChange: (String) -> Unit,
    onMonthChange: (YearMonth) -> Unit,
    onDatabaseChange: (V11Database) -> Unit,
    onUiSettingsChange: (V11UiSettings) -> Unit,
    quickAction: NeoQuickAction? = null,
    quickActionId: Int = 0,
    financeAuthorized: Boolean = false,
    financeAmountsVisible: Boolean = false,
    onOpenWorkplaces: () -> Unit = {},
    managerRequest: Int = 0,
    onManagerHandled: () -> Unit = {},
    onManagerDismiss: () -> Unit = {},
) {
    val commit = rememberNeoCommit(onDatabaseChange)
    var selectedDate by
        rememberSaveable(
            initialDate,
            stateSaver =
                androidx.compose.runtime.saveable.Saver<LocalDate, String>(
                    save = { it.toString() },
                    restore = { LocalDate.parse(it) },
                ),
        ) {
            mutableStateOf(initialDate)
        }
    var paletteOpen by remember { mutableStateOf(false) }
    var selectedWorkplace by remember { mutableStateOf<Workplace?>(null) }
    var selectedPaintKind by remember { mutableStateOf<ShiftKind?>(null) }
    var paintMode by rememberSaveable { mutableStateOf(false) }
    var paintSession by rememberSaveable { mutableIntStateOf(0) }
    var selectorVisible by rememberSaveable {mutableStateOf(false)}
    var finishPainterRequest by remember {mutableIntStateOf(0)}
    var painterRequestedWorkplace by rememberSaveable { mutableStateOf<String?>(null) }
    var modernPaintRequest by remember { mutableIntStateOf(0) }
    var paintPreview by remember { mutableStateOf<V11Database?>(null) }
    var bulkPaint by rememberSaveable { mutableStateOf(false) }
    var paintDates by
        rememberSaveable(
            stateSaver =
                androidx.compose.runtime.saveable.listSaver<Set<LocalDate>, String>(
                    save = { it.map(LocalDate::toString) },
                    restore = { it.map(LocalDate::parse).toSet() },
                )
        ) {
            mutableStateOf(setOf<LocalDate>())
        }
    var openDay by
        rememberSaveable(
            stateSaver =
                androidx.compose.runtime.saveable.Saver<LocalDate?, String>(
                    save = { it?.toString() },
                    restore = { LocalDate.parse(it) },
                )
        ) {
            mutableStateOf<LocalDate?>(null)
        }
    var showCalendarManager by rememberSaveable { mutableStateOf(false) }
    var quickAddOpen by remember { mutableStateOf(false) }
    LaunchedEffect(managerRequest) {
        if (managerRequest > 0) {
            showCalendarManager = true
            onManagerHandled()
        }
    }
    LaunchedEffect(quickActionId) {
        if (quickActionId > 0)
            when (quickAction) {
                NeoQuickAction.ADD_SHIFT -> {
                    openDay = null
                    if (!paintMode) paintSession++
                    paintMode = true
                    selectorVisible = true
                    paletteOpen = false
                    paintDates = emptySet()
                    modernPaintRequest = 0
                }
                NeoQuickAction.TODAY -> {
                    openDay = null
                    selectedDate = LocalDate.now()
                    onMonthChange(YearMonth.from(selectedDate))
                }
                else -> Unit
            }
    }

    BackHandler(enabled = openDay != null) { openDay = null }

    var pendingConflict by remember { mutableStateOf<V11PendingPaintConflict?>(null) }

    var pendingPaintQueue by remember { mutableStateOf<List<LocalDate>>(emptyList()) }

    var pendingPaintDb by remember { mutableStateOf<V11Database?>(null) }

    val visibleCalendarIds =
        remember(db.calendars) { db.calendars.filter { it.visible }.map { it.id }.toSet() }

    val activeCalendar =
        remember(db.calendars, activeCalendarId) {
            db.calendars.firstOrNull { it.id == activeCalendarId }
                ?: db.calendars.sortedBy { it.order }.firstOrNull()
        }

    // Day details replace the calendar route instead of being a second full-size
    // sibling drawn on top of the still interactive month grid.
    val day = openDay
    if (day != null) {
        Surface(Modifier.fillMaxSize().testTag("calendar-day-route"), color = MaterialTheme.colorScheme.background) {
            V11DayDetailsScreen(
                financeAuthorized = financeAuthorized,
                financeAmountsVisible = financeAmountsVisible,
                initialDate = day,
                db = db,
                workplaces = workplaces,
                activeCalendarId = activeCalendarId,
                onBack = { openDay = null },
                onDatabaseChange = onDatabaseChange,
            )
        }
    } else Scaffold(
        containerColor =
            if (LocalV11NeoEnabled.current) androidx.compose.ui.graphics.Color.Transparent
            else MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = if (LocalV11NeoEnabled.current) 6.dp else 10.dp)) {
        Column(
            modifier =
                Modifier.fillMaxSize()
        ) {
            NeoCalendarArea(
                month = month,
                db = paintPreview ?: db,
                workplaces = workplaces,
                visibleCalendarIds = visibleCalendarIds,
                selectedDate = selectedDate,
                paintMode = paintMode,
                paintDates = paintDates,
                bulkPainting = bulkPaint,
                onSelectedDate = { date ->
                    selectedDate = date
                    if (paintMode) {
                        if (bulkPaint)
                            paintDates =
                                if (date in paintDates) paintDates - date else paintDates + date
                        else modernPaintRequest++
                    }
                },
                onMonthChange = onMonthChange,
                onToday = {
                    selectedDate = LocalDate.now()
                    onMonthChange(YearMonth.from(selectedDate))
                },
                creationCalendarId = activeCalendar?.id,
                onOpenDay = { date -> openDay = date },
                modifier = Modifier.weight(1f),
                onDatabaseChange = onDatabaseChange,
            )

            // This slot is ALWAYS reserved, even while the workplace painter is closed.
            // Opening the bar cannot resize the calendar or cover its final week.
            if (LocalV11NeoEnabled.current) {
                Spacer(Modifier.fillMaxWidth().height(56.dp).testTag("calendar-painter-slot"))
            } else if (paintMode) {
                V11PaintStatusBar(
                    workplace = selectedWorkplace,
                    kind = selectedPaintKind,
                    count = paintDates.size,
                    onCancel = {
                        paintMode = false
                        paintDates = emptySet()
                        selectedPaintKind = null
                        selectedWorkplace = null
                        paletteOpen = false
                    },
                )
            }
        }
        if (LocalV11NeoEnabled.current) {
            val motionMs = if (LocalNeoFocus.current || LocalNeoRuntimeReduced.current) 0
                else LocalNeoAppearance.current.motionMillis.coerceIn(0, 220)
            AnimatedVisibility(
                visible = paintMode,
                modifier = Modifier.matchParentSize(),
                enter = fadeIn(tween(motionMs)),
                exit = fadeOut(tween(motionMs)),
            ) {
                // A fresh session on reopening even if the previous fade has not finished.
                val session = paintSession
                key(session) {
                    NeoPainterBar(
                        db, workplaces, activeCalendar?.id, paintDates, selectedDate, modernPaintRequest, bulkPaint,
                        { bulkPaint = it }, { paintDates = emptySet() }, onDatabaseChange,
                        {
                            if (paintSession == session) {
                                paintMode = false; selectorVisible = false; paintDates = emptySet()
                                modernPaintRequest = 0; paintPreview = null; finishPainterRequest = 0
                            }
                        },
                        onPreview = { if (paintMode && paintSession == session) paintPreview = it },
                        initialWorkplaceId = painterRequestedWorkplace,
                        selectorVisible = selectorVisible || !paintMode,
                        finishRequest = finishPainterRequest,
                        onNeedsAttention = { if (paintMode) selectorVisible = true },
                        active = paintMode,
                        externalFinish = true,
                    )
                }
            }
            Box(Modifier.align(Alignment.BottomEnd).height(56.dp), contentAlignment = Alignment.CenterEnd) {
                val actionColor by animateColorAsState(
                    if (paintMode) Color.Transparent else MaterialTheme.colorScheme.primaryContainer,
                    animationSpec = tween(motionMs), label = "painter-action-color",
                )
                val actionShadow by animateDpAsState(if (paintMode) 0.dp else 4.dp, tween(motionMs), label = "painter-action-shadow")
                Surface(
                    onClick = {
                        if (paintMode) finishPainterRequest++
                        else {
                            paintSession++
                            painterRequestedWorkplace = null; paintMode = true; selectorVisible = true
                            paintDates = emptySet(); bulkPaint = false
                        }
                    },
                    modifier = Modifier.size(48.dp).testTag("calendar-paint-fab"),
                    shape = RoundedCornerShape(16.dp),
                    color = actionColor,
                    contentColor = if (paintMode) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimaryContainer,
                    shadowElevation = actionShadow,
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Icon(
                        if (paintMode) Icons.Default.Check else Icons.Default.Add,
                        if (paintMode) neoLabel("إنهاء الرسم", "Finish painting") else neoLabel("رسم الشيفتات", "Paint shifts"),
                    ) }
                }
            }
        }
        }
    }

    if (quickAddOpen) {
        AlertDialog(
            onDismissRequest = { quickAddOpen = false },
            title = { Text(neoLabel(neoLiteral("إضافة سريعة", "Quick add"), "Quick add")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(
                        onClick = {
                            quickAddOpen = false
                            openDay = selectedDate
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            neoLabel(
                                neoLiteral(
                                    "شيفت أو مهمة أو موعد لليوم المختار",
                                    "Shift, task or event for selected day",
                                ),
                                "Shift, task or event for selected day",
                            )
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            quickAddOpen = false
                            paletteOpen = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            neoLabel(
                                neoLiteral("رسم الشيفتات على التقويم", "Paint shifts on calendar"),
                                "Paint shifts on calendar",
                            )
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { quickAddOpen = false }) {
                    Text(neoLabel(neoLiteral("إغلاق", "Close"), "Close"))
                }
            },
        )
    }

    pendingConflict?.let { conflict ->
        AlertDialog(
            onDismissRequest = {
                pendingConflict = null
                pendingPaintDb = null
                pendingPaintQueue = emptyList()
                paintMode = false
                paintDates = emptySet()
                selectedPaintKind = null
                selectedWorkplace = null
                paletteOpen = false
            },
            title = { Text(neoLiteral("تعارض في الشيفت", "Shift conflict")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        neoLiteral(
                            "اليوم ${conflict.date} يحتوي على شيفت يتداخل زمنياً مع الشيفت الجديد.",
                            "Day ${conflict.date} has a shift overlapping the new shift.",
                        )
                    )

                    Text(
                        neoLiteral(
                            "اختر طريقة حل التعارض. لن يتم إنشاء شيفتين متداخلين.",
                            "Choose a conflict resolution. Overlapping shifts will not be created.",
                        )
                    )

                    conflict.analysis.options
                        .filter { it.action != ShiftConflictActionV11.REJECT }
                        .forEachIndexed { index, option ->
                            OutlinedButton(
                                onClick = {
                                    val base = pendingPaintDb ?: db

                                    var updated =
                                        V11PaintConflictResolver.applyOption(
                                            db = base,
                                            pending = conflict,
                                            option = option,
                                        )

                                    pendingConflict = null

                                    val remaining = pendingPaintQueue

                                    val kind = selectedPaintKind

                                    val calendar = conflict.calendarId

                                    if (kind == null || remaining.isEmpty()) {
                                        commit(updated) {
                                            pendingPaintDb = null
                                            pendingPaintQueue = emptyList()
                                            paintMode = false
                                            paintDates = emptySet()
                                            selectedPaintKind = null
                                            selectedWorkplace = null
                                            paletteOpen = false
                                        }
                                    } else {
                                        val queue = remaining.toMutableList()

                                        while (queue.isNotEmpty()) {
                                            val date = queue.removeAt(0)

                                            val next =
                                                V11PaintConflictResolver.analyse(
                                                    db = updated,
                                                    date = date.toString(),
                                                    calendarId = calendar,
                                                    kind = kind,
                                                    workplaceId =
                                                        if (kind == ShiftKind.OFF) null
                                                        else selectedWorkplace?.id,
                                                )

                                            if (next.analysis.canAddDirectly) {
                                                updated =
                                                    V11PaintConflictResolver.applyDirect(
                                                        updated,
                                                        next,
                                                    )

                                                continue
                                            }

                                            pendingPaintDb = updated

                                            pendingPaintQueue = queue

                                            pendingConflict = next

                                            return@OutlinedButton
                                        }

                                        pendingPaintDb = null

                                        pendingPaintQueue = emptyList()

                                        commit(updated) {
                                            paintMode = false
                                            paintDates = emptySet()
                                            selectedPaintKind = null
                                            selectedWorkplace = null
                                            paletteOpen = false
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    when (option.action) {
                                        ShiftConflictActionV11.REPLACE ->
                                            neoLiteral(
                                                "استبدال الشيفت القديم",
                                                "Replace existing shift",
                                            )

                                        ShiftConflictActionV11.SPLIT_EXISTING ->
                                            neoLiteral(
                                                "تقسيم الشيفت القديم وحفظ الوقت المتبقي",
                                                "Split existing shift and keep remaining time",
                                            )

                                        ShiftConflictActionV11.TRIM_EXISTING_BEFORE ->
                                            neoLiteral(
                                                "تقصير الشيفت القديم قبل الجديد",
                                                "Trim existing shift before the new one",
                                            )

                                        ShiftConflictActionV11.TRIM_EXISTING_AFTER ->
                                            neoLiteral(
                                                "تقصير الشيفت القديم بعد الجديد",
                                                "Trim existing shift after the new one",
                                            )

                                        ShiftConflictActionV11.ADD -> neoLiteral("إضافة", "Add")

                                        else ->
                                            neoLiteral("الحل ${index + 1}", "Option ${index + 1}")
                                    }
                                )
                            }
                        }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingConflict = null
                        pendingPaintDb = null
                        pendingPaintQueue = emptyList()
                        paintMode = false
                        paintDates = emptySet()
                        selectedPaintKind = null
                        selectedWorkplace = null
                        paletteOpen = false
                    }
                ) {
                    Text(neoLiteral("إلغاء بدون تغيير", "Cancel without changes"))
                }
            },
        )
    }

    if (showCalendarManager) {
        V11CalendarManagerSheet(
            db = db,
            activeCalendarId = activeCalendarId,
            onActiveCalendarChange = onActiveCalendarChange,
            onDismiss = {
                showCalendarManager = false
                onManagerDismiss()
            },
            onDatabaseChange = onDatabaseChange,
        )
    }
}

@Composable
private fun V11PaintStatusBar(
    workplace: Workplace?,
    kind: ShiftKind?,
    count: Int,
    onCancel: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(13.dp),
        color = if (LocalV11NeoEnabled.current) MaterialTheme.colorScheme.surface else Color.White,
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onCancel,
                contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp),
            ) {
                Text(neoLiteral("إلغاء", "Cancel"), fontSize = 11.sp)
            }

            Spacer(Modifier.weight(1f))

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    buildString {
                        append(kind?.let { neoShiftText(it) } ?: "")

                        if (kind != ShiftKind.OFF && workplace != null) {
                            append(" • ")
                            append(workplace.name)
                        }
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )

                Text(
                    if (count == 0) neoLiteral("حدد الأيام ثم اضغط ✓", "Select days, then tap ✓")
                    else neoLiteral("تم تحديد $count يوم", "$count days selected"),
                    fontSize = 12.sp,
                    color =
                        if (LocalV11NeoEnabled.current) MaterialTheme.colorScheme.onSurfaceVariant
                        else Color(0xFF6B7280),
                )
            }

            Spacer(Modifier.width(8.dp))

            Box(
                Modifier.size(18.dp)
                    .clip(CircleShape)
                    .background(
                        if (kind == ShiftKind.OFF || workplace == null) Color(0xFFECEFF1)
                        else v11Color(workplace.colorHex)
                    )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun V11CalendarManagerSheet(
    db: V11Database,
    activeCalendarId: String?,
    onActiveCalendarChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onDatabaseChange: (V11Database) -> Unit,
) {
    val commit = rememberNeoCommit(onDatabaseChange)
    if (LocalV11NeoEnabled.current) {
        NeoCalendarManagerDialog(
            db,
            activeCalendarId,
            onActiveCalendarChange,
            onDatabaseChange,
            onDismiss,
        )
        return
    }
    var newName by remember { mutableStateOf("") }

    var selectedColor by remember { mutableStateOf("#4F709C") }

    val colors =
        listOf(
            "#213555",
            "#4F709C",
            "#9DD8AE",
            "#FFE28A",
            "#D7ACE8",
            "#91C1EE",
            "#FFAB91",
            "#80CBC4",
        )

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 30.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, neoLiteral("إغلاق", "Close"))
                }

                Text(
                    neoLiteral("إدارة التقاويم", "Manage calendars"),
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Black,
                )
            }

            Spacer(Modifier.height(10.dp))

            db.calendars
                .sortedBy { it.order }
                .forEach { calendar ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = {
                                onDatabaseChange(
                                    V11CalendarController.deleteCalendar(db, calendar.id)
                                )
                            },
                            enabled =
                                db.calendars.size > 1 &&
                                    db.days.none { it.calendarId == calendar.id } &&
                                    db.tasks.none { it.calendarId == calendar.id } &&
                                    db.dayItems.none { it.calendarId == calendar.id } &&
                                    db.incomeSources.none { it.calendarId == calendar.id } &&
                                    db.settlements.none { it.calendarId == calendar.id },
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                neoLiteral("حذف تقويم فارغ فقط", "Delete an empty calendar only"),
                            )
                        }

                        IconButton(
                            onClick = {
                                onDatabaseChange(
                                    V11CalendarController.toggleVisibility(db, calendar.id)
                                )
                            }
                        ) {
                            Icon(
                                if (calendar.visible) Icons.Default.Visibility
                                else Icons.Default.VisibilityOff,
                                neoLiteral("إظهار أو إخفاء", "Show or hide"),
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        Column(horizontalAlignment = Alignment.End) {
                            Text(calendar.name, fontWeight = FontWeight.Bold)

                            TextButton(
                                onClick = { onActiveCalendarChange(calendar.id) },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                            ) {
                                Text(
                                    if (calendar.id == activeCalendarId)
                                        neoLiteral("✓ الأساسي للإضافة", "✓ Primary for new entries")
                                    else neoLiteral("تعيين كأساسي", "Set as primary"),
                                    fontSize = 12.sp,
                                    color =
                                        if (calendar.id == activeCalendarId)
                                            MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Spacer(Modifier.width(8.dp))

                        Box(
                            Modifier.size(18.dp)
                                .clip(CircleShape)
                                .background(v11Color(calendar.colorHex))
                        )
                    }
                }

            HorizontalDivider()

            Spacer(Modifier.height(14.dp))

            Text(neoLiteral("تقويم جديد", "New calendar"), fontWeight = FontWeight.Bold)

            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                label = { Text(neoLiteral("اسم التقويم", "Calendar name")) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                colors.forEach { color ->
                    Box(
                        modifier =
                            Modifier.size(31.dp)
                                .clip(CircleShape)
                                .background(v11Color(color))
                                .then(
                                    if (selectedColor == color)
                                        Modifier.border(3.dp, Color.Black, CircleShape)
                                    else Modifier
                                )
                                .clickable { selectedColor = color }
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Button(
                onClick = {
                    if (newName.isBlank()) return@Button

                    commit(V11CalendarController.addCalendar(db, newName, selectedColor)) {
                        newName = ""
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Default.Add, null)
                Spacer(Modifier.width(5.dp))
                Text(neoLiteral("إنشاء التقويم", "Create calendar"))
            }
        }
    }
}




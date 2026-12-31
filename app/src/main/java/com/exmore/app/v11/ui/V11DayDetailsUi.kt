package com.exmore.app.v11.ui

import android.Manifest
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.exmore.app.data.Workplace
import com.exmore.app.v11.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

@Composable
fun V11DayDetailsScreen(
    initialDate: LocalDate,
    db: V11Database,
    workplaces: List<Workplace>,
    activeCalendarId: String?,
    onBack: () -> Unit,
    onDatabaseChange: (V11Database) -> Unit,
    financeAuthorized: Boolean = false,
    financeAmountsVisible: Boolean = false,
) {
    val commit = rememberNeoCommit(onDatabaseChange)
    var editingNoteId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingNoticeId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteItemId by rememberSaveable { mutableStateOf<String?>(null) }
    var convertItemId by rememberSaveable { mutableStateOf<String?>(null) }
    val noteNavigator = LocalNeoFeatures.current
    val showDayMoney = !LocalV11NeoEnabled.current || (financeAuthorized && financeAmountsVisible)
    var date by remember(initialDate) { mutableStateOf(initialDate) }

    var addType by rememberSaveable { mutableStateOf<DayItemTypeV11?>(null) }

    var pendingEditSegmentId by rememberSaveable { mutableStateOf<String?>(null) }

    var pendingDeleteSegmentId by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val securityStore = remember(context) { V11SecurityStore(context.applicationContext) }
    val includeTaskContent = securityStore.load().let {!it.protectTasks&&!it.protectTasksOnly}
    val includeNoteContent = securityStore.load().let {!it.protectTasks&&!it.protectNotes}


    val notificationPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    fun ensureNotificationPermission() {
        if (
            Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val entries = db.days.filter { it.date == date.toString() }
    val folderAssignments = remember(db.dayItems) { NeoSmartStore(context.applicationContext).noteFolderAssignments() }
    val draftStore = remember { NeoNoteDraftStore(context.applicationContext) }
    val shiftCount = entries.sumOf { it.segments.count { segment -> segment.kind != ShiftKind.OFF } }
    val taskCount = if (includeTaskContent) db.tasks.count { it.date == date.toString() && !(it.linkedNoteId != null && !includeNoteContent) } +
        db.dayItems.count { it.date == date.toString() && it.type == DayItemTypeV11.TASK } else 0
    val noticeCount = db.dayItems.count { it.date == date.toString() && it.type == DayItemTypeV11.NOTICE }
    val locale = if (LocalNeoEnglish.current) java.util.Locale.ENGLISH else java.util.Locale.forLanguageTag("ar")

    val items =
        db.dayItems
            .filter { it.date == date.toString() &&
                (when(it.type) {DayItemTypeV11.NOTE -> includeNoteContent;DayItemTypeV11.TASK -> includeTaskContent;else -> true}) &&
                (it.type != DayItemTypeV11.NOTE || (includeNoteContent && it.noteCalendarLinked && it.noteVisible && !it.notePrivate)) }
            .sortedWith(
                compareByDescending<DayItemV11> { it.title.startsWith("📌") }
                    .thenBy { it.createdAt }
            )

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, neoLiteral("رجوع", "Back")) }
                    IconButton(onClick = { date = date.minusDays(1) }) {
                        Icon(Icons.Default.ChevronLeft, neoLiteral("اليوم السابق", "Previous day"))
                    }
                    Text(date.format(java.time.format.DateTimeFormatter.ofPattern("EEEE، d MMMM yyyy", locale)),
                        Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    IconButton(onClick = { date = date.plusDays(1) }) {
                        Icon(Icons.Default.ChevronRight, neoLiteral("اليوم التالي", "Next day"))
                    }
                }
                HorizontalDivider(Modifier.padding(horizontal = 8.dp))
                Row(Modifier.fillMaxWidth().padding(7.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Text(neoLabel("$shiftCount شيفتات", "$shiftCount shifts"), style = MaterialTheme.typography.labelMedium)
                    Text(neoLabel("$taskCount مهام", "$taskCount tasks"), style = MaterialTheme.typography.labelMedium)
                    Text(neoLabel("$noticeCount تنويه", "$noticeCount notices"), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(neoLiteral("الشيفتات", "Shifts"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            if (entries.all { it.segments.isEmpty() })
                Text(neoLiteral("لا توجد شيفتات", "No shifts"), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
            entries.forEach { entry ->
                val calendar = db.calendars.firstOrNull { it.id == entry.calendarId }

                entry.segments.forEach { segment ->
                    val place = workplaces.firstOrNull { it.id == segment.workplaceId }

                    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 5.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = { pendingDeleteSegmentId = segment.id }) {
                                Icon(
                                    Icons.Default.Delete,
                                    neoLiteral("حذف", "Delete"),
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }

                            if (segment.kind != ShiftKind.OFF) {
                                IconButton(onClick = { pendingEditSegmentId = segment.id }) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription =
                                            neoLiteral("تعديل وقت الشيفت", "Edit shift time"),
                                    )
                                }
                            }

                            Spacer(Modifier.weight(1f))

                            Column(horizontalAlignment = Alignment.End) {
                                Text(neoShiftText(segment.kind), fontWeight = FontWeight.Black)

                                Text(
                                    listOfNotNull(place?.name, calendar?.name).joinToString(" • "),
                                    style = MaterialTheme.typography.bodySmall,
                                )

                                segment.timeRange()?.let { range ->
                                    Text(
                                        "${neoDayTimeText(range.startMinute, LocalNeoEnglish.current)} - ${neoDayTimeText(range.endMinute, LocalNeoEnglish.current)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color =
                                            if (LocalV11NeoEnabled.current)
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            else Color.Gray,
                                    )
                                }
                            }
                        }
                    }
                }
            }


            val dueObligations = remember(db, date) { V11ObligationEngine.itemsForDate(db, date) }

            if (dueObligations.isNotEmpty()) {

                Text(
                    neoLiteral("التزامات اليوم", "Today's commitments"),
                    fontWeight = FontWeight.Black,
                    fontSize = 18.sp,
                )


                dueObligations.forEach { info ->
                    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Column(modifier = Modifier.padding(11.dp)) {
                            Text(info.obligation.name, fontWeight = FontWeight.Black)

                            Text(
                                neoObligationState(info.state),
                                style = MaterialTheme.typography.labelMedium,
                            )

                            Text(
                                if (!showDayMoney) "••••••"
                                else
                                    neoLiteral(
                                        "المستحق: ${
                                    "%.2f".format(
                                        info.expected
                                    )
                                } ج • المتبقي: ${
                                    "%.2f".format(
                                        info.remaining
                                    )
                                } ج",
                                        "Expected: ${
                                    "%.2f".format(
                                        info.expected
                                    )
                                } EGP • Remaining: ${
                                    "%.2f".format(
                                        info.remaining
                                    )
                                } EGP",
                                    ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }

            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                V11AddItemButton(neoLiteral("مهمة", "Task"), Icons.Default.TaskAlt, Modifier.weight(1f)) { addType = DayItemTypeV11.TASK }
                V11AddItemButton(neoLiteral("مشوار", "Errand"), Icons.Default.DirectionsCar, Modifier.weight(1f)) { addType = DayItemTypeV11.ERRAND }
                V11AddItemButton(neoLiteral("تذكير", "Reminder"), Icons.Default.Notifications, Modifier.weight(1f)) { addType = DayItemTypeV11.REMINDER }
                V11AddItemButton(neoLiteral("تنويه", "Notice"), Icons.Default.Info, Modifier.weight(1f)) { addType = DayItemTypeV11.NOTICE }
            }

            Text(
                neoLiteral("تنظيم اليوم", "Day organizer"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            Spacer(Modifier.height(8.dp))

            if (items.isEmpty()) Text(neoLabel("لا توجد عناصر اليوم", "Nothing scheduled today"),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            items.forEach { item ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (item.type == DayItemTypeV11.NOTICE) {
                            IconButton(onClick = { commit(NeoCalendarNotices.setVisible(db, item.id, !item.noticeOnCalendar)) {} }) {
                                Icon(if (item.noticeOnCalendar) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    if (item.noticeOnCalendar) neoLabel("إخفاء التنويه من التقويم", "Hide notice from calendar")
                                    else neoLabel("إظهار التنويه على التقويم", "Show notice on calendar"))
                            }
                        } else if (item.type == DayItemTypeV11.NOTE) {
                            Icon(Icons.Default.Notes, null, Modifier.padding(8.dp))
                        } else {
                            Checkbox(checked = item.completed, onCheckedChange = { commit(V11DayOrganizerController.toggle(db, item.id)) {} })
                        }
                        Column(Modifier.weight(1f)) {
                            Text(item.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            if (item.details.isNotBlank()) Text(noteDisplayText(item.details), style = MaterialTheme.typography.bodySmall)
                            Text(if (item.type == DayItemTypeV11.NOTICE)
                                if (item.noticeOnCalendar) neoLabel("تنويه · ظاهر على التقويم", "Notice · Shown on calendar")
                                else neoLabel("تنويه · داخل اليوم فقط", "Notice · Day details only")
                                else itemTypeLabel(item.type),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            item.reminderAt?.let { millis ->
                                val reminderTime =
                                    java.time.Instant.ofEpochMilli(millis)
                                        .atZone(ZoneId.systemDefault())

                                Text(
                                    neoLiteral(
                                        "تنبيه ${"%02d:%02d".format(
                                        reminderTime.hour,
                                        reminderTime.minute,
                                    )}",
                                        "Reminder ${"%02d:%02d".format(
                                        reminderTime.hour,
                                        reminderTime.minute,
                                    )}",
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        if (item.type == DayItemTypeV11.NOTICE || item.type == DayItemTypeV11.NOTE) {
                            IconButton(onClick = {
                                if (item.type == DayItemTypeV11.NOTICE) editingNoticeId = item.id
                                else editingNoteId = item.id
                            }) { Icon(Icons.Default.Edit, neoLabel("تعديل", "Edit")) }
                            var menu by remember(item.id) { mutableStateOf(false) }
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, neoLabel("خيارات", "Options")) }
                                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text(neoLabel("المرفقات", "Attachments")) },
                                        onClick = { menu = false; noteNavigator.open("ATTACHMENTS", item.id) })
                                    if (NeoCalendarNotices.canConvert(db, item, item.id in folderAssignments) && runCatching { draftStore.read(item.id) == null }.getOrDefault(false))
                                        DropdownMenuItem(text = { Text(neoLabel("تحويل إلى تنويه", "Convert to notice")) },
                                            onClick = { menu = false; convertItemId = item.id })
                                    DropdownMenuItem(text = { Text(neoLabel("حذف", "Delete")) },
                                        onClick = { menu = false; deleteItemId = item.id })
                                }
                            }
                        } else IconButton(onClick = { deleteItemId = item.id }) {
                            Icon(Icons.Default.Delete, neoLabel("حذف", "Delete"))
                        }
                    }
                }
            }
    }

    deleteItemId?.let { id ->
        val item = db.dayItems.firstOrNull { it.id == id }
        AlertDialog(onDismissRequest = { deleteItemId = null },
            title = { Text(neoLabel("تأكيد الحذف", "Confirm deletion")) },
            text = { Text(item?.title.orEmpty()) },
            confirmButton = { TextButton(onClick = {
                val next = if (item?.type == DayItemTypeV11.NOTE) db.copy(dayItems = db.dayItems.map {
                    if (it.id == id) it.copy(noteTrashed = true, noteTrashedAt = System.currentTimeMillis()) else it
                }) else V11DayOrganizerController.delete(db, id)
                commit(next) { deleteItemId = null }
            }) { Text(neoLabel("حذف", "Delete")) } },
            dismissButton = { TextButton(onClick = { deleteItemId = null }) { Text(neoLabel("إلغاء", "Cancel")) } })
    }
    convertItemId?.let { id ->
        AlertDialog(onDismissRequest = { convertItemId = null },
            title = { Text(neoLabel("تحويل إلى تنويه", "Convert to notice")) },
            text = { Text(neoLabel("سيبقى المحتوى والمرفقات بنفس التاريخ، وسيختفي العنصر من Notes.", "Content and attachments keep the same date; the item will leave Notes.")) },
            confirmButton = { TextButton(onClick = {
                val assigned = id in NeoSmartStore(context.applicationContext).noteFolderAssignments()
                if (db.dayItems.any { it.id == id && NeoCalendarNotices.canConvert(db, it, assigned) } && includeNoteContent && runCatching { draftStore.read(id) == null }.getOrDefault(false))
                    commit(NeoCalendarNotices.convert(db, id, assigned)) { convertItemId = null }
                else convertItemId = null
            }) { Text(neoLabel("تحويل", "Convert")) } },
            dismissButton = { TextButton(onClick = { convertItemId = null }) { Text(neoLabel("إلغاء", "Cancel")) } })
    }

    pendingEditSegmentId?.let { segmentId ->
        val segment = db.days.flatMap { it.segments }.firstOrNull { it.id == segmentId }
        if (segment == null) {
            LaunchedEffect(segmentId) { pendingEditSegmentId = null }
        } else {
            val range = segment.timeRange()
            var startText by
                rememberSaveable(segmentId) {
                    mutableStateOf(
                        range?.startMinute?.let { "%02d:%02d".format(it / 60, it % 60) } ?: ""
                    )
                }
            var endText by
                rememberSaveable(segmentId) {
                    mutableStateOf(
                        range?.endMinute?.let {
                            if (it == 1440) "24:00" else "%02d:%02d".format((it / 60) % 24, it % 60)
                        } ?: ""
                    )
                }
            var editError by remember(segmentId) { mutableStateOf<String?>(null) }
            fun parseTime(value: String, end: Boolean): Int? {
                val parts = value.trim().split(":")
                if (parts.size != 2) return null
                val h = parts[0].toLocalizedIntOrNull() ?: return null
                val m = parts[1].toLocalizedIntOrNull() ?: return null
                if (m !in 0..59 || h !in 0..24 || (h == 24 && (m != 0 || !end))) return null
                return h * 60 + m
            }
            val leaveTime =
                rememberNeoEditorExit(listOf(startText, endText), { pendingEditSegmentId = null })
            AlertDialog(
                onDismissRequest = leaveTime,
                title = { Text(neoLiteral("تعديل أوقات الشيفت", "Edit shift times")) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            neoLiteral(
                                "الشيفت العابر لمنتصف الليل يظل في يوم بدايته فقط، بحد أقصى 24 ساعة.",
                                "An overnight shift stays on its start date, up to 24 hours.",
                            )
                        )
                        OutlinedTextField(
                            value = startText,
                            onValueChange = { startText = it },
                            label = { Text(neoLiteral("البداية HH:mm", "Start HH:mm")) },
                            singleLine = true,
                        )
                        OutlinedTextField(
                            value = endText,
                            onValueChange = { endText = it },
                            label = { Text(neoLiteral("النهاية HH:mm", "End HH:mm")) },
                            singleLine = true,
                        )
                        editError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                },
                confirmButton = {
                    leaveTime.SaveButton(
                        onClick = {
                            val start = parseTime(startText, false)
                            val end = parseTime(endText, true)
                            if (start == null || end == null) {
                                editError =
                                    neoLiteral(
                                        "أدخل الوقت بصيغة HH:mm",
                                        "Enter time in HH:mm format",
                                    )
                            } else {
                                try {
                                    val normalizedEnd = if (end <= start) end + 1440 else end
                                    val updated =
                                        V11DayController.editSegmentTime(
                                            db,
                                            segmentId,
                                            start,
                                            normalizedEnd,
                                        )
                                    commit(updated) { pendingEditSegmentId = null }
                                } catch (e: IllegalArgumentException) {
                                    editError =
                                        e.message
                                            ?: neoLiteral("تعذر تعديل الوقت", "Cannot change time")
                                }
                            }
                        }
                    ) {
                        Text(neoLiteral("حفظ", "Save"))
                    }
                },
                dismissButton = {
                    TextButton(onClick = leaveTime) { Text(neoLiteral("إلغاء", "Cancel")) }
                },
            )
        }
    }

    pendingDeleteSegmentId?.let { segmentId ->
        AlertDialog(
            onDismissRequest = { pendingDeleteSegmentId = null },
            title = { Text(neoLiteral("حذف الشيفت", "Delete shift")) },
            text = { Text(neoLiteral("هل تريد حذف هذا الشيفت؟", "Delete this shift?")) },
            confirmButton = {
                Button(
                    onClick = {
                        commit(V11DayController.deleteSegment(db, segmentId)) {
                            pendingDeleteSegmentId = null
                        }
                    },
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        ),
                ) {
                    Text(neoLiteral("حذف", "Delete"))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSegmentId = null }) {
                    Text(neoLiteral("إلغاء", "Cancel"))
                }
            },
        )
    }

    if (LocalV11NeoEnabled.current && (editingNoteId != null || addType == DayItemTypeV11.NOTE)) {
        val existing = db.dayItems.firstOrNull { it.id == editingNoteId }
        NeoDayNoteDialog(
            date,
            existing,
            db,
            activeCalendarId,
            {
                editingNoteId = null
                addType = null
            },
        ) { note ->
            editingNoteId = null
            addType = null
        }
    }
    if (addType == DayItemTypeV11.NOTICE || editingNoticeId != null) {
        NeoNoticeDialog(db, date, activeCalendarId, db.dayItems.firstOrNull { it.id == editingNoticeId },
            onDismiss = { addType = null; editingNoticeId = null },
            onSave = { next -> commit(next) { addType = null; editingNoticeId = null } })
    }
    addType
        ?.takeIf { it != DayItemTypeV11.NOTICE && (!LocalV11NeoEnabled.current || it != DayItemTypeV11.NOTE) }
        ?.let { type ->
            val recordId = rememberSaveable { java.util.UUID.randomUUID().toString() }
            V11AddDayItemDialog(
                type = type,
                dateForReminder = date.toString(),
                onDismiss = { addType = null },
                onSave = { title, details, reminderAt ->
                    val calendarId =
                        db.calendars.firstOrNull { it.id == activeCalendarId }?.id
                            ?: db.calendars.sortedBy { it.order }.firstOrNull()?.id

                    val updated =
                        V11DayOrganizerController.add(
                            db = db,
                            date = date.toString(),
                            calendarId = calendarId,
                            type = type,
                            title = title,
                            details = details,
                            reminderAt = reminderAt,
                            recordId = recordId,
                        )

                    val created = updated.dayItems.lastOrNull()
                    commit(updated) {
                        if (created?.reminderAt != null) ensureNotificationPermission()
                        addType = null
                    }
                },
            )
        }
}

@Composable
private fun V11EmptyCard(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color =
            if (LocalV11NeoEnabled.current) MaterialTheme.colorScheme.surfaceVariant
            else Color(0xFFF2F4F7),
    ) {
        Text(
            text,
            modifier = Modifier.padding(14.dp),
            color =
                if (LocalV11NeoEnabled.current) MaterialTheme.colorScheme.onSurfaceVariant
                else Color.Gray,
        )
    }
}

@Composable
private fun V11AddItemButton(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Surface(onClick = onClick, modifier = modifier.heightIn(min = 52.dp),
        shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.padding(horizontal = 2.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, null, modifier = Modifier.size(19.dp))
            Text(text, style = MaterialTheme.typography.labelMedium,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
        }
    }
}

@Composable
private fun V11AddDayItemDialog(
    type: DayItemTypeV11,
    dateForReminder: String,
    onDismiss: () -> Unit,
    onSave: (String, String, Long?) -> Unit,
) {
    NeoTaskEditorGate(onDismiss) { V11AddDayItemDialogContent(type, dateForReminder, onDismiss, onSave) }
}

@Composable
private fun V11AddDayItemDialogContent(
    type: DayItemTypeV11,
    dateForReminder: String,
    onDismiss: () -> Unit,
    onSave: (String, String, Long?) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf("") }

    var details by rememberSaveable { mutableStateOf("") }

    val context = LocalContext.current

    var reminderHour by rememberSaveable { mutableIntStateOf(9) }

    var reminderMinute by rememberSaveable { mutableIntStateOf(0) }

    var reminderEnabled by rememberSaveable { mutableStateOf(type == DayItemTypeV11.REMINDER) }

    val leave =
        rememberNeoEditorExit(
            listOf(title, details, reminderHour, reminderMinute, reminderEnabled),
            onDismiss,
        )
    AlertDialog(
        properties = neoTaskDialogProperties(),
        onDismissRequest = leave,
        title = { Text(neoLiteral("إضافة ${itemTypeLabel(type)}", "Add ${itemTypeLabel(type)}")) },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(neoLiteral("العنوان", "Title")) },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it },
                    label = { Text(neoLiteral("التفاصيل", "Details")) },
                    modifier = Modifier.fillMaxWidth(),
                )

                if (type != DayItemTypeV11.NOTE) {

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Switch(
                            checked = reminderEnabled,
                            onCheckedChange = { reminderEnabled = it },
                        )

                        Spacer(Modifier.width(8.dp))

                        Text(neoLiteral("تنبيه", "Alert"))

                        Spacer(Modifier.weight(1f))

                        if (reminderEnabled) {
                            OutlinedButton(
                                onClick =
                                    neoWriteAction {
                                        TimePickerDialog(
                                                context,
                                                { _, hour, minute ->
                                                    reminderHour = hour

                                                    reminderMinute = minute
                                                },
                                                reminderHour,
                                                reminderMinute,
                                                true,
                                            )
                                            .show()
                                    }
                            ) {
                                Text("%02d:%02d".format(reminderHour, reminderMinute))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            leave.SaveButton(
                onClick =
                    neoWriteAction {
                        val reminderAt =
                            if (reminderEnabled && type != DayItemTypeV11.NOTE) {
                                LocalDateTime.of(
                                        LocalDate.parse(dateForReminder),
                                        LocalTime.of(reminderHour, reminderMinute),
                                    )
                                    .atZone(ZoneId.systemDefault())
                                    .toInstant()
                                    .toEpochMilli()
                            } else {
                                null
                            }

                        onSave(title, details, reminderAt)
                    },
                enabled = title.isNotBlank(),
            ) {
                Text(neoLiteral("حفظ", "Save"))
            }
        },
        dismissButton = { TextButton(onClick = leave) { Text(neoLiteral("إلغاء", "Cancel")) } },
    )
}

private fun itemTypeLabel(type: DayItemTypeV11): String =
    when (type) {
        DayItemTypeV11.TASK -> neoLiteral("مهمة", "Task")
        DayItemTypeV11.ERRAND -> neoLiteral("مشوار", "Errand")
        DayItemTypeV11.REMINDER -> neoLiteral("تذكير", "Reminder")
        DayItemTypeV11.NOTE -> neoLiteral("ملاحظة", "Note")
        DayItemTypeV11.NOTICE -> neoLiteral("تنويه", "Notice")
    }

internal fun neoDayTimeText(minute: Int, english: Boolean): String {
    val days = minute / 1440
    val clock = minute % 1440
    val text = "%02d:%02d".format(clock / 60, clock % 60)
    return if (days == 0) text else
        "$text (+$days ${if (english) if (days == 1) "day" else "days" else "يوم"})"
}

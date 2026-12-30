package com.exmore.app.v11.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.exmore.app.v11.*
import java.time.LocalDate
import java.util.UUID

@Composable
internal fun NeoNoticeDialog(db: V11Database, date: LocalDate, calendarId: String?,
    existing: DayItemV11?, onDismiss: () -> Unit, onSave: (V11Database) -> Unit) {
    val id = rememberSaveable(existing?.id) { existing?.id ?: UUID.randomUUID().toString() }
    var title by rememberSaveable(id) { mutableStateOf(existing?.title.orEmpty()) }
    var details by rememberSaveable(id) { mutableStateOf(existing?.details.orEmpty()) }
    var visible by rememberSaveable(id) { mutableStateOf(existing?.noticeOnCalendar ?: true) }
    val leave = rememberNeoEditorExit(listOf(title, details, visible), onDismiss)
    AlertDialog(properties = neoTaskDialogProperties(), onDismissRequest = leave,
        title = { Text(if (existing == null) neoLabel("إضافة تنويه", "Add notice") else neoLabel("تعديل التنويه", "Edit notice")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(existing?.date ?: date.toString(), style = MaterialTheme.typography.labelMedium)
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text(neoLabel("التنويه", "Notice")) })
                OutlinedTextField(details, { details = it }, Modifier.fillMaxWidth(),
                    label = { Text(neoLabel("التفاصيل (اختياري)", "Details (optional)")) },
                    visualTransformation = NeoNoteVisualTransformation(), minLines = 2)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(neoLabel("إظهار على التقويم", "Show on calendar"))
                        Text(if (visible) neoLabel("يظهر في خلية اليوم وتفاصيله", "Visible in calendar and day details")
                            else neoLabel("يظهر داخل تفاصيل اليوم فقط", "Visible only in day details"),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(visible, { visible = it })
                }
            }
        },
        confirmButton = { leave.SaveButton(enabled = title.isNotBlank(), onClick = {
            onSave(NeoCalendarNotices.save(db, date.toString(), calendarId?.takeIf { id -> db.calendars.any { it.id == id } },
                id, title, details, visible))
        }) { Text(neoLabel("حفظ", "Save")) } },
        dismissButton = { TextButton(onClick = leave) { Text(neoLabel("إلغاء", "Cancel")) } })
}

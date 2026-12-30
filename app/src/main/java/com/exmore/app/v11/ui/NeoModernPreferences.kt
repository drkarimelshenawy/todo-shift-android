package com.exmore.app.v11.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.exmore.app.v11.*

@Composable
fun NeoDirectionPreferences(p: NeoAppearance, update: (NeoAppearance) -> Unit) {
    listOf(
            Triple(neoLabel("اتجاه الواجهة", "UI direction"), p.uiDirection, 0),
            Triple(neoLabel("اتجاه التنقل", "Navigation direction"), p.navigationDirection, 1),
            Triple(neoLabel("اتجاه التقويم", "Grid direction"), p.gridDirection, 2),
            Triple(neoLabel("اتجاه أيام الأسبوع", "Weekday direction"), p.weekdayDirection, 3),
        )
        .forEach { (label, value, index) ->
            NeoChoice(
                label,
                NeoDirection.entries,
                value,
                {
                    when (it) {
                        NeoDirection.AUTO -> neoLabel("تلقائي", "Auto")
                        NeoDirection.RTL -> neoLabel("يمين إلى يسار", "Right to left")
                        NeoDirection.LTR -> neoLabel("يسار إلى يمين", "Left to right")
                    }
                },
            ) {
                update(
                    when (index) {
                        0 -> p.copy(uiDirection = it)
                        1 -> p.copy(navigationDirection = it)
                        2 -> p.copy(gridDirection = it)
                        else -> p.copy(weekdayDirection = it)
                    }
                )
            }
        }
}

@Composable
fun NeoCalendarPreferences(p: NeoAppearance, update: (NeoAppearance) -> Unit) {
    NeoChoice(
        neoLabel("حجم الخلايا", "Cell size"),
        NeoCellSize.entries,
        p.cellSize,
        { neoEnumLabel(it) },
        { update(p.copy(cellSize = it)) },
    )
    NeoSwitch(neoLabel("التواريخ خارج الشهر", "Outside-month dates"), p.showOutsideDates) {
        update(p.copy(showOutsideDates = it))
    }
    NeoSwitch(neoLabel("تمييز الغد", "Tomorrow marker"), p.showTomorrow) {
        update(p.copy(showTomorrow = it))
    }
    NeoSwitch(neoLabel("نص الملاحظات", "Note text"), p.showNotes) { update(p.copy(showNotes = it)) }
    NeoSwitch(neoLabel("رموز الملاحظات", "Note icons"), p.showNoteIcons) {
        update(p.copy(showNoteIcons = it))
    }
    NeoSwitch(neoLabel("إظهار اسم مكان العمل", "Show workplace name"), p.showWorkplaceNames) {
        update(p.copy(showWorkplaceNames = it))
    }
    NeoSwitch(neoLabel("أسماء الشيفتات", "Shift names"), p.showShiftNames) {
        update(p.copy(showShiftNames = it))
    }
    NeoSwitch(neoLabel("مؤشرات المهام", "Task indicators"), p.showTaskIndicators) {
        update(p.copy(showTaskIndicators = it))
    }
}

@Composable
fun NeoTodayPreferences(p: NeoAppearance, update: (NeoAppearance) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
            Box(Modifier.size(68.dp), contentAlignment = Alignment.Center) {
                NeoTodayDecoration(p.todayStyle != NeoTodayStyle.NONE, false, p)
                Text(java.time.LocalDate.now().dayOfMonth.toString(), style = MaterialTheme.typography.titleMedium)
            }
        }
        Text(neoLabel("معاينة تمييز اليوم", "Today highlight preview"))
    }
    NeoChoice(
        neoLabel("تمييز اليوم", "Today highlight"),
        NeoTodayStyle.entries,
        p.todayStyle,
        { neoEnumLabel(it) },
        { update(p.copy(todayStyle = it)) },
    )
    var color by remember(p.todayColor) { mutableStateOf(p.todayColor) }
    OutlinedTextField(
        color,
        {
            color = it
            if (it.matches(Regex("#[0-9a-fA-F]{6}"))) update(p.copy(todayColor = it))
        },
        label = { Text(neoLabel("لون اليوم #RRGGBB", "Today color #RRGGBB")) },
        isError = !color.matches(Regex("#[0-9a-fA-F]{6}")),
    )
    Text(neoLabel("قوة التمييز", "Highlight intensity"))
    Slider(p.todayIntensity, { update(p.copy(todayIntensity = it)) })
    if (p.todayStyle == NeoTodayStyle.PULSE) {
        NeoChoice(
            neoLabel("سرعة النبض", "Pulse speed"),
            NeoSpeed.entries,
            p.todaySpeed,
            { neoEnumLabel(it) },
            { update(p.copy(todaySpeed = it)) },
        )
        if (!neoTodayPulseEnabled(p, LocalNeoRuntimeReduced.current, LocalNeoFocus.current))
            Text(neoLabel("التمييز ثابت بسبب إعدادات الحركة أو الأداء.", "Highlight is steady due to motion or performance settings."))
    }
}

@Composable
fun NeoMotionPreview(p: NeoAppearance) {
    val motion = remember { NeoInteractiveMotion(false) }
    val duration = if (LocalNeoRuntimeReduced.current || LocalNeoFocus.current) 0 else p.motionMillis
    val rtl = neoDirection(p.navigationDirection,
        if (LocalNeoEnglish.current) LayoutDirection.Ltr else LayoutDirection.Rtl) == LayoutDirection.Rtl
    LaunchedEffect(motion.generation, motion.settle, duration) { motion.finish(duration) {} }
    TextButton(enabled = !motion.busy, onClick = {
        val next = !motion.base
        if (duration == 0) motion.reset(next)
        else motion.button(next, neoMotionDirection(if (next) 1L else -1L, rtl), 1L)
    }) {
        Text(neoLabel("معاينة الحركة", "Preview animation"))
    }
    Box(Modifier.fillMaxWidth().clipToBounds()) {
        val target = motion.target
        val frames = if (target != null && duration > 0)
            neoPageFrames(p.transition, motion.progress, motion.direction) else null
        val pages = if (target != null && frames != null)
            listOf(motion.base to frames.outgoing, target to frames.incoming)
        else listOf(motion.base to NeoNavigationFrame())
        pages.forEach { (value, frame) ->
            Surface(
                modifier = Modifier.fillMaxWidth().graphicsLayer {
                    alpha = frame.alpha
                    translationX = frame.x * size.width
                    translationY = frame.y * size.height
                    rotationY = frame.rotationY
                    scaleX = frame.scale
                    scaleY = frame.scale
                    cameraDistance = 12f * density
                },
                color = if (value) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Text(if (value) "ExMore" else neoLabel("المعاينة", "Preview"),
                    Modifier.fillMaxWidth().padding(20.dp))
            }
        }
    }
}

package com.exmore.app.v11.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.exmore.app.v11.*
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class NeoNoticeDayUiTest {
    @get:Rule val compose = createComposeRule()
    private val date=LocalDate.of(2026,11,29)
    private var result = V11Database()
    @Test fun compactDayAddsHiddenNoticeWithoutCreatingNoteAndCanToggleVisibility() {
        compose.setContent {
            var db by remember { mutableStateOf(V11Database(calendars=listOf(AppCalendarV11("a","Work","#123456")))) }
            NeoEnvironment(NeoAppearance(language=NeoLanguage.ENGLISH),true,{}) {
                V11AppThemeProvider(V11AppTheme.TODO_SHIFT,V11Experience.PREMIUM) {
                    Box(Modifier.width(360.dp).height(600.dp)) {
                        V11DayDetailsScreen(date,db,emptyList(),"a",{}, { db=it;result=it })
                    }
                }
            }
        }
        listOf("Task","Errand","Reminder","Notice").forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        compose.onNodeWithText("Notice").performClick()
        compose.onNodeWithText("Add notice").assertExists()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Appointment note")
        compose.onNode(isToggleable()).performClick()
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("Appointment note").assertExists()
        compose.runOnIdle {
            assertEquals(DayItemTypeV11.NOTICE,result.dayItems.single().type)
            assertFalse(result.dayItems.single().noticeOnCalendar)
        }
        compose.onNodeWithContentDescription("Show notice on calendar").performClick()
        compose.runOnIdle { assertTrue(result.dayItems.single().noticeOnCalendar) }
        compose.onNodeWithContentDescription("Edit").performClick()
        compose.onNodeWithText("Edit notice").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithContentDescription("Options").performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("Confirm deletion").assertExists()
        compose.onNodeWithText("Delete").performClick()
        compose.runOnIdle { assertTrue(result.dayItems.isEmpty()) }
    }
    private fun verifyDayRoute(theme: NeoInterfaceTheme, brightness: NeoBrightness, rtl: Boolean, filled: Boolean) {
        val initial = YearMonth.from(date)
        val day = date.toString()
        val db = V11Database(
            calendars = listOf(AppCalendarV11("a", "Work", "#123456")),
            days = if (filled) listOf(DayEntryV11("entry", day, "a", listOf(ShiftSegmentV11("shift", ShiftKind.FULL_DAY)))) else emptyList(),
            dayItems = if (filled) listOf(DayItemV11("notice", day, type = DayItemTypeV11.NOTICE, title = "Fixture notice")) else emptyList(),
        )
        compose.setContent {
            var month by remember { mutableStateOf(initial) }
            NeoEnvironment(neoThemeDefaults(theme).copy(language = NeoLanguage.ENGLISH, brightness = brightness,
                uiDirection = if (rtl) NeoDirection.RTL else NeoDirection.LTR,
                gridDirection = if (rtl) NeoDirection.RTL else NeoDirection.LTR,
                calendarView = NeoCalendarView.MONTH, reduceMotion = true), true, {}) {
                V11AppThemeProvider(V11AppTheme.TODO_SHIFT, V11Experience.PREMIUM) {
                    CompositionLocalProvider(LocalV11NeoEnabled provides true) {
                        Column(Modifier.width(360.dp).height(650.dp)) {
                            Box(Modifier.weight(1f)) {
                                V11CalendarScreen(month, date, db, emptyList(), V11UiSettings(), "a",
                                    {}, { month = it }, {}, {})
                            }
                            V11PremiumBottomBar(0) {}
                        }
                    }
                }
            }
        }
        val outline = SemanticsMatcher.keyIsDefined(NeoMonthOutlineInfo)
        val cell = compose.onNodeWithContentDescription(day, substring = true)
        val monthNode = compose.onNode(outline)
        monthNode.assertExists()
        val originalBounds = monthNode.fetchSemanticsNode().boundsInRoot
        cell.performClick()
        cell.performClick()
        compose.onNodeWithTag("calendar-day-route").assertIsDisplayed()
        compose.onNode(outline, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("calendar-paint-fab").assertDoesNotExist()
        compose.onNodeWithTag("exmore-tab-0").assertIsSelected()
        if (filled) compose.onNodeWithText("Fixture notice").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        monthNode.assertExists()
        assertEquals(originalBounds, monthNode.fetchSemanticsNode().boundsInRoot)
        cell.assertIsSelected()
        compose.onNodeWithTag("calendar-day-route").assertDoesNotExist()
        compose.onNodeWithTag("calendar-paint-fab").assertExists()
    }

    @Test fun emptyMonthDayRouteReplacesGridAndReturnsInLightMono() =
        verifyDayRoute(NeoInterfaceTheme.MONO, NeoBrightness.LIGHT, false, false)

    @Test fun populatedRtlDayRouteReplacesGridAndReturnsInDarkGlass() =
        verifyDayRoute(NeoInterfaceTheme.MIDNIGHT_GLASS, NeoBrightness.DARK, true, true)

    @Test fun overnightShiftTimeNeverUsesAnInvalidClockHour() {
        assertEquals("09:00", neoDayTimeText(540, true))
        assertEquals("09:00 (+1 day)", neoDayTimeText(1980, true))
        assertEquals("00:00 (+1 day)", neoDayTimeText(1440, true))
        assertEquals("09:00 (+1 يوم)", neoDayTimeText(1980, false))
    }
}

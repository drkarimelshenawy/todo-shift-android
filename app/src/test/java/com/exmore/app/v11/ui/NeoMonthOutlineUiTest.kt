package com.exmore.app.v11.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.exmore.app.v11.*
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
class NeoMonthOutlineUiTest {
    @get:Rule val compose = createComposeRule()
    private val month = YearMonth.of(2026,12)
    private val outline = SemanticsMatcher.keyIsDefined(NeoMonthOutlineInfo)

    private fun render(brightness: NeoBrightness, rtl: Boolean, outside: Boolean = true,
        view: NeoCalendarView = NeoCalendarView.MONTH) {
        val db = V11Database(
            calendars = listOf(AppCalendarV11("a","Work","#123456")),
            days = listOf(DayEntryV11("outside","2026-11-30","a",
                listOf(ShiftSegmentV11("shift",ShiftKind.FULL_DAY)))),
        )
        compose.setContent {
            NeoEnvironment(NeoAppearance(language=NeoLanguage.ENGLISH, brightness=brightness,
                firstWeekday=6, gridDirection=if(rtl) NeoDirection.RTL else NeoDirection.LTR,
                calendarView=view, showOutsideDates=outside, reduceMotion=true), true, {}) {
                V11AppThemeProvider(V11AppTheme.TODO_SHIFT,V11Experience.PREMIUM) {
                    Box(Modifier.width(360.dp).height(600.dp)) {
                        NeoCalendarArea(month,db,emptyList(),setOf("a"),month.atDay(1),
                            false,emptySet(),{},{},{},{})
                    }
                }
            }
        }
    }

    private fun checkMonth(rtl: Boolean) {
        val info = compose.onNode(outline).fetchSemanticsNode().config[NeoMonthOutlineInfo]
        val expected = NeoMonthGrid.outline(month,6,rtl).joinToString(";") { "${it.column},${it.row}" }
        assertEquals("$month|${if(rtl) "RTL" else "LTR"}|$expected",info)
        val outside = compose.onNodeWithContentDescription("2026-11-30, 1 shifts",substring=true)
        outside.assertExists()
        assertEquals(.30f,outside.fetchSemanticsNode().config[NeoCalendarCellOpacity],0f)
        val inside = compose.onNodeWithContentDescription("2026-12-01",substring=true)
        assertEquals(1f,inside.fetchSemanticsNode().config[NeoCalendarCellOpacity],0f)
    }

    @Test fun lightMonthIsOutlinedAndAdjacentShiftIsDimmed() {
        render(NeoBrightness.LIGHT,false)
        checkMonth(false)
    }

    @Test fun amoledRtlMonthMirrorsOutlineAndKeepsAdjacentContentDimmed() {
        render(NeoBrightness.AMOLED,true)
        checkMonth(true)
    }

    @Test fun hiddenOutsideDaysKeepIdenticalOutline() {
        render(NeoBrightness.DARK,false,outside=false)
        compose.onNode(outline).assertExists()
        compose.onNodeWithContentDescription("2026-11-30",substring=true).assertDoesNotExist()
    }

    @Test fun weekViewDoesNotDrawAMonthOutline() {
        render(NeoBrightness.LIGHT,true,view=NeoCalendarView.WEEK)
        compose.onNode(outline).assertDoesNotExist()
    }
}

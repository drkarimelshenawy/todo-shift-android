package com.exmore.app.v11.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.exmore.app.data.Workplace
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
class NeoPainterMotionUiTest {
    @get:Rule val compose = createComposeRule()

    private fun checkPainter(theme: NeoInterfaceTheme, brightness: NeoBrightness, rtl: Boolean) {
        val date = LocalDate.of(2026, 12, 10)
        val places = listOf(Workplace("w", "Clinic", "#00A4B8"), Workplace("x", "Hospital", "#8052A5"))
        val db = V11Database(calendars = listOf(AppCalendarV11("a", "Work", "#123456")))
        compose.setContent {
            var month by remember { mutableStateOf(YearMonth.from(date)) }
            NeoEnvironment(neoThemeDefaults(theme).copy(
                language = NeoLanguage.ENGLISH, brightness = brightness,
                uiDirection = if (rtl) NeoDirection.RTL else NeoDirection.LTR,
                gridDirection = if (rtl) NeoDirection.RTL else NeoDirection.LTR,
                calendarView = NeoCalendarView.MONTH, reduceMotion = false,
                optionalTransitions = true, motion = 2,
                // Exercise the real animation regardless of the test device's RAM profile.
                performance = NeoPerformance.NORMAL, transitionSpeed = NeoSpeed.NORMAL,
            ), true, {}) {
                V11AppThemeProvider(V11AppTheme.TODO_SHIFT, V11Experience.PREMIUM) {
                    CompositionLocalProvider(LocalV11NeoEnabled provides true) {
                        Column(Modifier.width(320.dp).height(600.dp)) {
                            Box(Modifier.weight(1f)) {
                                V11CalendarScreen(month, date, db, places, V11UiSettings(), "a",
                                    {}, { month = it }, {}, {})
                            }
                            V11PremiumBottomBar(0) {}
                        }
                    }
                }
            }
        }
        val grid = compose.onNode(SemanticsMatcher.keyIsDefined(NeoMonthOutlineInfo))
        val footer = compose.onNodeWithTag("exmore-tab-0")
        val fab = compose.onNodeWithTag("calendar-paint-fab")
        val rail = compose.onNodeWithTag("painter-workplace-rail", useUnmergedTree = true)
        val chip = compose.onNodeWithTag("painter-workplace-w")
        val types = compose.onNodeWithTag("painter-shift-types", useUnmergedTree = true)
        val tools = compose.onNodeWithTag("painter_tools_anchor")
        fun bounds(node: SemanticsNodeInteraction): Rect = node.fetchSemanticsNode().boundsInRoot
        val initialGrid = bounds(grid)
        val initialFooter = bounds(footer)
        val initialFab = bounds(fab)
        fun fixed() {
            assertEquals(initialGrid, bounds(grid))
            assertEquals(initialFooter, bounds(footer))
            assertEquals(initialFab, bounds(fab))
        }
        fab.performClick()
        rail.assertIsDisplayed()
        val initialRail = bounds(rail)
        val initialChip = bounds(chip)
        val initialTools = bounds(tools)
        fun fixedRail() {
            fixed()
            assertEquals(initialRail, bounds(rail))
            assertEquals(initialChip, bounds(chip))
            assertEquals(initialTools, bounds(tools))
            assertFalse(bounds(chip).overlaps(bounds(fab)))
        }

        repeat(3) {
            chip.performClick()
            types.assertIsDisplayed()
            chip.assertIsSelected()
            assertTrue(bounds(types).bottom <= initialRail.top)
            fixedRail()
            compose.onNodeWithTag("painter-kind-FULL_DAY").performClick()
            types.assertDoesNotExist()
            fixedRail()
            chip.performClick()
            compose.onNodeWithTag("painter-kind-FULL_DAY").assertIsSelected()
            compose.onNodeWithContentDescription("Close shift types").performClick()
            fixedRail()
        }

        // A type panel can reverse its exit without moving the rail or losing the brush.
        chip.performClick()
        // Synchronize the opening composition before freezing the clock. A semantics click
        // schedules recomposition; it does not guarantee the new button exists in the next call
        // if autoAdvance is turned off first.
        types.assertIsDisplayed()
        val closeTypes = compose.onNodeWithContentDescription("Close shift types")
        closeTypes.assertIsDisplayed()
        compose.onNodeWithTag("painter-kind-FULL_DAY").assertIsSelected()
        val openTypes = bounds(types)
        compose.mainClock.autoAdvance = false
        try {
            closeTypes.performClick()
            compose.mainClock.advanceTimeBy(96)
            // Still composed during the exit; the reversal must happen mid-animation.
            types.assertExists()
            assertTrue("Type panel must be moving during exit", bounds(types).top > openTypes.top)
            fixedRail()
            chip.performClick()
            compose.mainClock.advanceTimeBy(48)
            fixedRail()
            compose.mainClock.advanceTimeBy(400)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.onNodeWithTag("painter-kind-FULL_DAY").assertIsSelected()
        compose.onNodeWithContentDescription("Close shift types").performClick()

        tools.performClick()
        compose.onNodeWithText("Multiple dates").performClick()
        fixedRail()
        val cell = compose.onNodeWithContentDescription(date.plusDays(1).toString(), substring = true)
        cell.performClick()
        cell.assertIsSelected()
        cell.performClick()
        cell.assertIsNotSelected()
        fixedRail()

        // Reverse an in-flight close: the old session must not hide or move the new rail.
        compose.mainClock.autoAdvance = false
        try {
            fab.performClick()
            compose.mainClock.advanceTimeBy(64)
            rail.assertExists()
            compose.onNodeWithContentDescription("Paint shifts").assertExists()
            fixed()
            fab.performClick()
            compose.mainClock.advanceTimeBy(64)
            compose.onNodeWithContentDescription("Finish painting").assertExists()
            fixed()
            compose.mainClock.advanceTimeBy(400)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        rail.assertIsDisplayed()
        chip.assertIsNotSelected()
        compose.onNodeWithText("Review 0").assertDoesNotExist()
        fixedRail()
        fab.performClick()
        rail.assertDoesNotExist()
        fixed()
    }

    @Test fun lightMonoLtrPainterDoesNotMoveCalendarOrFooter() =
        checkPainter(NeoInterfaceTheme.MONO, NeoBrightness.LIGHT, false)

    @Test fun darkGlassRtlPainterDoesNotMoveCalendarOrFooter() =
        checkPainter(NeoInterfaceTheme.MIDNIGHT_GLASS, NeoBrightness.DARK, true)
}

package com.exmore.app.v11.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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
class NeoCalendarGestureTest {
    @get:Rule val compose = createComposeRule()
    private val start = YearMonth.of(2026, 11)
    private val grid = SemanticsMatcher.keyIsDefined(NeoCalendarMotionProgress)
    private val commits = mutableListOf<YearMonth>()

    private fun render(style: NeoTransition, rtl: Boolean = false, reduced: Boolean = false, view: NeoCalendarView = NeoCalendarView.MONTH) {
        compose.setContent {
            var month by remember { mutableStateOf(start) }
            var date by remember { mutableStateOf(LocalDate.of(2026, 11, 9)) }
            NeoEnvironment(
                NeoAppearance(
                    language = NeoLanguage.ENGLISH,
                    navigationDirection = if (rtl) NeoDirection.RTL else NeoDirection.LTR,
                    calendarView = view,
                    transition = style, motion = 2, optionalTransitions = true,
                    reduceMotion = reduced, performance = NeoPerformance.NORMAL,
                ),
                true, {},
            ) {
                V11AppThemeProvider(V11AppTheme.TODO_SHIFT, V11Experience.PREMIUM) {
                    Box(Modifier.width(360.dp).height(600.dp)) {
                        NeoCalendarArea(month, V11Database(), emptyList(), emptySet(), date,
                            false, emptySet(), { date = it }, { month = it; commits.add(it) }, {}, {})
                    }
                }
            }
        }
    }

    @Test fun flipMovesBeforeReleaseAndCancelsWithoutCommit() {
        render(NeoTransition.FLIP)
        val node = compose.onNode(grid)
        node.performTouchInput {
            down(center)
            moveBy(Offset(-width * .35f, 0f))
        }
        val config = node.fetchSemanticsNode().config
        assertTrue(config[NeoCalendarMotionProgress] in .05f..0.8f)
        assertEquals("2026-12-01", config[NeoCalendarMotionTarget])
        assertTrue(commits.isEmpty())
        compose.onNodeWithText("November 2026").assertExists()
        node.performTouchInput { cancel() }
        compose.waitForIdle()
        assertEquals(0f, node.fetchSemanticsNode().config[NeoCalendarMotionProgress], 0f)
        compose.onNodeWithText("November 2026").assertExists()
        assertTrue(commits.isEmpty())
        val outline = compose.onNode(SemanticsMatcher.keyIsDefined(NeoMonthOutlineInfo))
        assertTrue(outline.fetchSemanticsNode().config[NeoMonthOutlineInfo].startsWith("2026-11|"))
    }

    @Test fun swipeInReversedDirectionAndButtonUseTheSameCalendar() {
        render(NeoTransition.STACK, rtl = true)
        val node = compose.onNode(grid)
        node.performTouchInput {
            down(center)
            moveBy(Offset(width * .4f, 0f))
        }
        assertEquals("2026-12-01", node.fetchSemanticsNode().config[NeoCalendarMotionTarget])
        node.performTouchInput { up() }
        compose.waitForIdle()
        compose.onNodeWithText("December 2026").assertExists()
        assertEquals(listOf(YearMonth.of(2026,12)), commits)
        val outline = compose.onNode(SemanticsMatcher.keyIsDefined(NeoMonthOutlineInfo))
        assertTrue(outline.fetchSemanticsNode().config[NeoMonthOutlineInfo].startsWith("2026-12|"))
        compose.onNodeWithContentDescription("Previous").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("November 2026").assertExists()
        assertEquals(listOf(YearMonth.of(2026,12), start), commits)
    }
    @Test fun reducedMotionStillNavigatesButDoesNotChangeDateBeforeRelease() {
        render(NeoTransition.VERTICAL, reduced = true)
        val node = compose.onNode(grid)
        node.performTouchInput {
            down(center)
            moveBy(Offset(-width * .4f, 0f))
        }
        compose.onNodeWithText("November 2026").assertExists()
        assertTrue(commits.isEmpty())
        node.performTouchInput { up() }
        compose.waitForIdle()
        compose.onNodeWithText("December 2026").assertExists()
        assertEquals(listOf(YearMonth.of(2026,12)), commits)
    }

    @Test fun weekSwipeTargetsTheFollowingWeekWithinTheSameMonth() {
        render(NeoTransition.ZOOM, view = NeoCalendarView.WEEK)
        val node = compose.onNode(grid)
        node.performTouchInput {
            down(center)
            moveBy(Offset(-width * .4f, 0f))
        }
        assertEquals("2026-11-16", node.fetchSemanticsNode().config[NeoCalendarMotionTarget])
        node.performTouchInput { up() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("2026-11-16", substring = true).assertExists()
        assertEquals(listOf(start), commits)
    }

    private fun verifyMonthHandoffs(style: NeoTransition, rtl: Boolean) {
        render(style, rtl)
        val node = compose.onNode(grid)
        val outline = compose.onNode(SemanticsMatcher.keyIsDefined(NeoMonthOutlineInfo))
        fun check(month: YearMonth) {
            compose.waitForIdle()
            assertEquals(0f, node.fetchSemanticsNode().config[NeoCalendarMotionProgress], 0f)
            assertEquals("", node.fetchSemanticsNode().config[NeoCalendarMotionTarget])
            assertTrue(outline.fetchSemanticsNode().config[NeoMonthOutlineInfo].startsWith("$month|"))
        }
        val next = YearMonth.of(2026, 12)
        val direction = if (rtl) 1f else -1f
        node.performTouchInput {
            down(center)
            moveBy(Offset(direction * width * .4f, 0f))
        }
        assertEquals("2026-12-01", node.fetchSemanticsNode().config[NeoCalendarMotionTarget])
        node.performTouchInput { cancel() }
        check(start)
        assertTrue(commits.isEmpty())
        node.performTouchInput {
            down(center)
            moveBy(Offset(direction * width * .4f, 0f))
            up()
        }
        check(next)
        compose.onNodeWithText("December 2026").assertExists()
        node.performTouchInput {
            down(center)
            moveBy(Offset(-direction * width * .4f, 0f))
            up()
        }
        check(start)
        compose.onNodeWithContentDescription("Next").performClick()
        check(next)
        compose.onNodeWithContentDescription("Previous").performClick()
        check(start)
        assertEquals(listOf(next, start, next, start), commits)
    }

    @Test fun fadeHandoffsLtr() = verifyMonthHandoffs(NeoTransition.FADE, false)
    @Test fun slideHandoffsRtl() = verifyMonthHandoffs(NeoTransition.SLIDE, true)
    @Test fun flipHandoffsLtr() = verifyMonthHandoffs(NeoTransition.FLIP, false)
    @Test fun zoomHandoffsRtl() = verifyMonthHandoffs(NeoTransition.ZOOM, true)
    @Test fun stackHandoffsLtr() = verifyMonthHandoffs(NeoTransition.STACK, false)
    @Test fun verticalHandoffsRtl() = verifyMonthHandoffs(NeoTransition.VERTICAL, true)
}

package com.exmore.app.v11.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.exmore.app.v11.*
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
class NeoTodayPulseRenderingTest {
    @get:Rule val compose = createComposeRule()

    @Test fun todayRingChangesOpacityButReducedMotionStaysSteady() {
        compose.mainClock.autoAdvance = false
        val paint = NeoAppearance(todayStyle = NeoTodayStyle.PULSE, todayIntensity = 1f, todaySpeed = NeoSpeed.FAST)
        val reduced = androidx.compose.runtime.mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(LocalNeoRuntimeReduced provides false, LocalNeoFocus provides false) {
                Box(Modifier.size(76.dp)) {
                    NeoTodayDecoration(true, false, paint.copy(reduceMotion = reduced.value))
                }
            }
        }
        fun alpha() = compose.onNodeWithTag("today-pulse").fetchSemanticsNode().config[NeoTodayPulseAlpha]
        compose.mainClock.advanceTimeBy(100)
        val start = alpha()
        compose.mainClock.advanceTimeBy(450)
        assertTrue("Pulse must visibly change opacity", alpha() > start + .12f)
        compose.runOnIdle { reduced.value = true }
        compose.mainClock.advanceTimeBy(80)
        val steady = alpha()
        compose.mainClock.advanceTimeBy(450)
        assertEquals(steady, alpha(), .001f)
        assertTrue(neoPulseHalfCycleMillis(NeoSpeed.FAST) < neoPulseHalfCycleMillis(NeoSpeed.NORMAL))
        assertTrue(neoPulseHalfCycleMillis(NeoSpeed.NORMAL) < neoPulseHalfCycleMillis(NeoSpeed.SLOW))
    }
}

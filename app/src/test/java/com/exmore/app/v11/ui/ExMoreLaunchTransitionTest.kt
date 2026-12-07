package com.exmore.app.v11.ui

import android.view.ContextThemeWrapper
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.exmore.app.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ExMoreLaunchTransitionTest {
    @get:Rule val ui = createComposeRule()

    @Test fun waitsOnTheSameCoverThenRemovesItWhenBootResolves() {
        val ready = mutableStateOf(false)
        ui.mainClock.autoAdvance = false
        ui.setContent { ExMoreLaunchTransition(true, ready.value, true) { Text("Calendar ready") } }
        val cover = ui.onNodeWithTag("exmore-launch-cover", useUnmergedTree = true)
        cover.assertExists()
        ui.mainClock.advanceTimeBy(ExMoreBrandMotionMs.toLong() + 700)
        cover.assertExists()
        ui.runOnIdle { ready.value = true }
        // Let Compose process the new readiness state and run the finite exit tween.
        // A single manual time jump may precede the Android recomposition on Robolectric.
        ui.mainClock.autoAdvance = true
        ui.waitUntil(timeoutMillis = 5000) {
            ui.onAllNodesWithTag("exmore-launch-cover", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
        }
        cover.assertDoesNotExist()
        ui.onNodeWithText("Calendar ready").assertExists()
    }

    @Test fun reducedMotionAndDirectRoutesDoNotShowTheTimedIntro() {
        val allowed = mutableStateOf(false)
        val enabled = mutableStateOf(true)
        ui.setContent {
            ExMoreLaunchTransition(enabled.value, true, allowed.value) { Text("Destination") }
        }
        ui.onNodeWithTag("exmore-launch-cover", useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithText("Destination").assertExists()
        ui.runOnIdle { enabled.value = false; allowed.value = true }
        ui.onNodeWithTag("exmore-launch-cover", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun theRingClosesFullyAndTheEntireAnimationUsesTheApprovedSlowerTimeline() {
        assertEquals(0f, exMoreOpeningRingSweep(0f), .001f)
        org.junit.Assert.assertTrue(exMoreOpeningRingSweep(.35f) in 1f..359f)
        assertEquals(360f, exMoreOpeningRingSweep(.81f), .001f)
        assertEquals(2120, ExMoreBrandMotionMs)
        assertEquals(520, ExMorePanelExitMs)
    }

    @Test @Config(sdk = [31])
    fun androidStartingWindowAndFirstComposeFrameUseTheSameNavy() {
        val ctx = RuntimeEnvironment.getApplication()
        val wrapped = ContextThemeWrapper(ctx, R.style.Theme_ToDoShift_Splash)
        val attrs = wrapped.obtainStyledAttributes(intArrayOf(
            android.R.attr.windowBackground,
            android.R.attr.windowSplashScreenBackground,
            android.R.attr.windowSplashScreenAnimatedIcon,
        ))
        try {
            assertEquals(R.color.exmore_launch_navy, attrs.getResourceId(0, 0))
            assertEquals(R.color.exmore_launch_navy, attrs.getResourceId(1, 0))
            assertEquals(R.drawable.exmore_starting_no_icon, attrs.getResourceId(2, 0))
        } finally { attrs.recycle() }
    }
}

package com.exmore.app.cloud

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class GoogleSupportSignInActionsTest {
    @get:Rule val ui = createComposeRule()

    @Test fun normalSignInDisclosesSupportAndAlternativeDoesNotShare() {
        val choices = mutableListOf<Boolean>()
        ui.setContent {
            MaterialTheme { GoogleSupportSignInActions(false, false, true, true) { choices.add(it) } }
        }
        ui.onNodeWithText("shares your verified name", substring = true).assertExists()
        ui.onNodeWithText("Sign in with Google").performClick()
        ui.onNodeWithText("Sign in without sharing support details").performClick()
        assertEquals(listOf(true, false), choices)
        ui.onNodeWithText("Consent and register account").assertDoesNotExist()
    }

    @Test fun registrationDisabledBuildOnlySignsInWithoutSharing() {
        val choices = mutableListOf<Boolean>()
        ui.setContent {
            MaterialTheme { GoogleSupportSignInActions(false, true, false, true) { choices.add(it) } }
        }
        ui.onNodeWithText("Switch account").performClick()
        ui.onNodeWithText("Sign in without sharing support details").assertDoesNotExist()
        assertEquals(listOf(false), choices)
    }
}

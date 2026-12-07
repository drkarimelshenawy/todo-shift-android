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

    @Test fun payloadContainsActionAndVersionOnly() {
        val body = com.exmore.app.appcore.RegisteredAccountClient.accountSignInPayload(123)
        assertEquals(setOf("versionCode", "registrationAction"), body.keys().asSequence().toSet())
        assertEquals(123, body.getInt("versionCode"))
        assertEquals("app-account-sign-in", body.getString("registrationAction"))
    }

    @Test fun createsAppAccountWithOneExplicitAction() {
        val choices = mutableListOf<Boolean>()
        ui.setContent {
            MaterialTheme { GoogleSupportSignInActions(false, false, true, true) { choices.add(it) } }
        }
        ui.onNodeWithText("identify your ExMore account", substring = true).assertExists()
        ui.onNodeWithText("Create an ExMore account with Google").performClick()
        ui.runOnIdle { assertEquals(listOf(true), choices) }
        ui.onNodeWithText("Sign in without sharing support details").assertDoesNotExist()
        ui.onNodeWithText("Consent and register account").assertDoesNotExist()
    }

    @Test fun signedOutDriveStartsTheSameDisclosedAccountFlow() {
        val choices = mutableListOf<Boolean>()
        ui.setContent {
            MaterialTheme { GoogleSupportSignInActions(true, false, true, true, forDrive = true) { choices.add(it) } }
        }
        ui.onNodeWithText("إنشاء حساب ExMore ومتابعة ربط Drive").performClick()
        ui.runOnIdle { assertEquals(listOf(true), choices) }
    }

    @Test fun switchingAccountAlsoStartsSupportRegistration() {
        val choices = mutableListOf<Boolean>()
        ui.setContent {
            MaterialTheme { GoogleSupportSignInActions(false, true, true, true) { choices.add(it) } }
        }
        ui.onNodeWithText("Switch ExMore account with Google").performClick()
        ui.runOnIdle { assertEquals(listOf(true), choices) }
    }

    @Test fun registrationDisabledBuildUsesOrdinaryGoogleSignIn() {
        val choices = mutableListOf<Boolean>()
        ui.setContent {
            MaterialTheme { GoogleSupportSignInActions(false, false, false, true, forDrive = true) { choices.add(it) } }
        }
        ui.onNodeWithText("Sign in with Google").performClick()
        ui.onNodeWithText("identify your ExMore account", substring = true).assertDoesNotExist()
        ui.runOnIdle { assertEquals(listOf(false), choices) }
    }
}

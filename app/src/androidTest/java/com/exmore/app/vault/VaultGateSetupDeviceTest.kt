package com.exmore.app.vault

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.exmore.app.BuildConfig
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Actual setup screen, on an empty test installation only. Does not create or reset a vault. */
@RunWith(AndroidJUnit4::class)
class VaultGateSetupDeviceTest {
    @get:Rule val compose=createEmptyComposeRule()
    @Test fun fourDigitSetupCanCopyAndPasteRecoveryKeyWithoutCreatingVault(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(BuildConfig.VAULT_PREVIEW_ENABLED)
        assumeTrue(!VaultStore(context).exists()&&!VaultBackupBridge.hasPending(context))
        ActivityScenario.launch(VaultActivity::class.java).use {
            fun tap(tag:String)=compose.onNodeWithTag(tag).performScrollTo().performClick()
            tap("vault_kind_PIN")
            tap("vault_pin_length_4")
            compose.onNodeWithTag("vault_credential_input").performScrollTo().performTextInput("4821")
            tap("vault_gate_next")
            compose.onNodeWithTag("vault_credential_input").performScrollTo().performTextInput("4821")
            tap("vault_gate_next")
            tap("vault_copy_recovery")
            tap("vault_recovery_saved")
            tap("vault_gate_next")
            compose.onNodeWithTag("vault_gate_next").assertIsNotEnabled()
            tap("vault_paste_recovery")
            compose.onNodeWithTag("vault_gate_next").assertIsEnabled()
            assertFalse(VaultStore(context).exists())
        }
    }
}

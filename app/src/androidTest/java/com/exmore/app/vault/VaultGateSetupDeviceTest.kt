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
    @Test fun fourPointPatternUsesOneGridPerStep(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(BuildConfig.VAULT_PREVIEW_ENABLED)
        assumeTrue(!VaultStore(context).exists()&&!VaultBackupBridge.hasPending(context))
        ActivityScenario.launch(VaultActivity::class.java).use {
            fun draw(){
                val node=compose.onNodeWithTag("vault_pattern_input")
                node.performScrollTo().performTouchInput {
                    val w=width.toFloat();val h=height.toFloat()
                    down(androidx.compose.ui.geometry.Offset(w/4,h/4))
                    moveTo(androidx.compose.ui.geometry.Offset(w/2,h/4))
                    moveTo(androidx.compose.ui.geometry.Offset(w*3/4,h/4))
                    moveTo(androidx.compose.ui.geometry.Offset(w*3/4,h/2))
                    up()
                }
            }
            compose.onNodeWithTag("vault_kind_PATTERN").performScrollTo().performClick()
            compose.onAllNodesWithTag("vault_pattern_input").assertCountEquals(1)
            draw()
            compose.onNodeWithTag("vault_gate_next").performScrollTo().assertIsEnabled().performClick()
            compose.onAllNodesWithTag("vault_pattern_input").assertCountEquals(1)
            compose.onNodeWithTag("vault_gate_next").assertIsNotEnabled()
            draw()
            compose.onNodeWithTag("vault_gate_next").performScrollTo().assertIsEnabled()
            assertFalse(VaultStore(context).exists())
        }
    }

}

package com.exmore.app.vault

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.WindowManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.exmore.app.BuildConfig
import com.exmore.app.MainActivity
import com.exmore.app.v11.NeoAppearanceStore
import com.exmore.app.v11.NeoBrightness
import com.exmore.app.v11.NeoDirection
import com.exmore.app.v11.NeoLanguage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Device checks for an empty test install. Visual fixtures may create a synthetic vault only on an explicitly opted-in emulator. */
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

    /** Creates only fixture data on a new emulator explicitly designated for visual QA. */
    @Test fun captureFreshFixtureWithoutChangingProductionCaptureProtection(){
        val instrument=InstrumentationRegistry.getInstrumentation()
        val context=instrument.targetContext
        assumeTrue(InstrumentationRegistry.getArguments().getString("exmoreVisualFixture")=="true")
        assumeTrue(android.os.Build.FINGERPRINT.contains("generic")||android.os.Build.FINGERPRINT.contains("emulator"))
        assumeTrue(BuildConfig.VAULT_PREVIEW_ENABLED)
        assumeTrue(!VaultStore(context).exists()&&!VaultBackupBridge.hasPending(context))
        val intent=Intent(context,VaultActivity::class.java).putExtra(VaultActivity.EXTRA_OPEN_SETTINGS,true)
        val appearance=NeoAppearanceStore(context)
        val previous=appearance.load()
        appearance.save(previous.copy(language=NeoLanguage.ARABIC,uiDirection=NeoDirection.RTL,brightness=NeoBrightness.DARK))
        try {
            ActivityScenario.launch<VaultActivity>(intent).use { scenario ->
                fun capture(name:String){
                    compose.waitForIdle()
                    scenario.onActivity{activity->captureFixture(activity,context,name,secure=true)}
                }
                fun tap(tag:String)=compose.onNodeWithTag(tag).performScrollTo().performClick()
                compose.onNodeWithTag("vault_credential_input").assertExists()
                capture("setup")
                tap("vault_kind_PIN")
                tap("vault_pin_length_4")
                compose.onNodeWithTag("vault_credential_input").performScrollTo().performTextInput("4821")
                tap("vault_gate_next")
                compose.onNodeWithTag("vault_credential_input").performScrollTo().performTextInput("4821")
                tap("vault_gate_next")
                tap("vault_copy_recovery")
                tap("vault_recovery_saved")
                tap("vault_gate_next")
                tap("vault_paste_recovery")
                compose.onNodeWithTag("vault_gate_next").performScrollTo().assertIsEnabled().performClick()
                try{
                    compose.waitUntil(timeoutMillis=90_000) {
                        compose.onAllNodesWithTag("vault_security_center_ready").fetchSemanticsNodes().isNotEmpty()
                    }
                }catch(e:androidx.compose.ui.test.ComposeTimeoutException){
                    val exists=VaultStore(context).exists()
                    val locked=compose.onAllNodesWithTag("vault_gate_next").fetchSemanticsNodes().isNotEmpty()
                    val readyView=compose.onAllNodesWithTag("vault_security_center").fetchSemanticsNodes().isNotEmpty()
                    throw AssertionError("Fixture state after creation: stored=$exists; gate=$locked; center=$readyView",e)
                }
                capture("security-center")
                compose.onNodeWithTag("vault_center_autolock").performScrollTo().assertIsEnabled().performClick()
                compose.onNodeWithText("180s").assertIsDisplayed().performClick()
                compose.onNodeWithTag("vault_center_change_credential").performScrollTo().assertIsEnabled().performClick()
                compose.onNodeWithTag("vault_kind_PATTERN").assertExists()
                compose.onNodeWithText("إلغاء").performClick()
                tap("vault_screenshot_option")
                compose.onNodeWithTag("vault_screenshot_confirm").performClick()
                compose.waitUntil(45_000) { compose.onAllNodesWithTag("vault_screenshot_preview").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("vault_screenshot_preview").assertIsDisplayed()
                val preview = instrument.uiAutomation.takeScreenshot()
                assertTrue("Android must be able to screenshot the separate sample window",preview!=null)
                preview?.let { bitmap ->
                    context.openFileOutput("vault-qa-dashboard-preview.png",0).use { out ->
                        assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out))
                    }
                    bitmap.recycle()
                }
                compose.onNodeWithText("معاينة رموز الإعداد").performClick()
                compose.onNodeWithTag("vault_kind_PATTERN").assertIsDisplayed().performClick()
                compose.onNodeWithTag("vault_credential_input").assertDoesNotExist()
                compose.onNodeWithText("إنهاء المعاينة").performClick()
                compose.waitUntil(45_000) { compose.onAllNodesWithTag("vault_gate_next").fetchSemanticsNodes().isNotEmpty() }
                scenario.onActivity { activity -> assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) }
            }
        } finally { appearance.save(previous) }
    }

    @Test fun captureSecurityPrivacyFromTheMainSettingsEntry(){
        val instrument=InstrumentationRegistry.getInstrumentation()
        val context=instrument.targetContext
        assumeTrue(InstrumentationRegistry.getArguments().getString("exmoreVisualFixture")=="true")
        assumeTrue(android.os.Build.FINGERPRINT.contains("generic")||android.os.Build.FINGERPRINT.contains("emulator"))
        val appearance=NeoAppearanceStore(context)
        val previous=appearance.load()
        appearance.save(previous.copy(language=NeoLanguage.ARABIC,uiDirection=NeoDirection.RTL,brightness=NeoBrightness.LIGHT))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun present(label:String)=compose.onAllNodesWithText(label,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()
                compose.waitUntil(60000){present("التقويم")||present("ليس الآن")}
                if(present("ليس الآن"))compose.onNodeWithText("ليس الآن").performClick()
                compose.waitUntil(60000){present("التقويم")&&!present("ليس الآن")}
                compose.onAllNodes(hasText("الإعدادات") and hasClickAction()).onFirst().performClick()
                compose.onNodeWithTag("exmore_settings_group_SECURITY").performScrollTo().performClick()
                compose.onNodeWithTag("security_privacy_overview").assertIsDisplayed()
                compose.waitForIdle()
                scenario.onActivity{activity->captureFixture(activity,context,"security-privacy",secure=false)}
            }
        } finally { appearance.save(previous) }
    }

    /** Requires only the fixture vault created by the immediately preceding fixture test. */
    @Test fun finalVaultFiveFormsAndEncryptedPickerDraft(){
        val instrument=InstrumentationRegistry.getInstrumentation()
        val context=instrument.targetContext
        assumeTrue(InstrumentationRegistry.getArguments().getString("exmoreVisualFixture")=="true")
        assumeTrue(android.os.Build.FINGERPRINT.contains("generic")||android.os.Build.FINGERPRINT.contains("emulator"))
        assumeTrue(BuildConfig.VAULT_PREVIEW_ENABLED&&VaultStore(context).exists())
        val appearance=NeoAppearanceStore(context)
        val previous=appearance.load()
        appearance.save(previous.copy(language=NeoLanguage.ARABIC,uiDirection=NeoDirection.RTL,brightness=NeoBrightness.DARK))
        val device=androidx.test.uiautomator.UiDevice.getInstance(instrument)
        try {
            ActivityScenario.launch(VaultActivity::class.java).use {scenario->
                fun await(tag:String)=compose.waitUntil(timeoutMillis=90_000){compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()}
                fun unlock(){
                    await("vault_credential_input")
                    compose.onNodeWithTag("vault_credential_input").performScrollTo().performTextInput("4821")
                    compose.onNodeWithTag("vault_gate_next").performScrollTo().performClick()
                }
                val kinds=listOf("ACCOUNT","CARD","WALLET","NOTE","IDENTITY")
                unlock()
                await("vault_dashboard_ready")
                compose.onNodeWithTag("vault_dashboard_add").performClick()
                kinds.forEach { compose.onNodeWithTag("vault_add_$it").assertIsDisplayed() }
                compose.onNodeWithTag("vault_dashboard_add").performClick()
                fun create(kind:String,attempt:Int){
                    await("vault_dashboard_ready")
                    compose.onNodeWithTag("vault_dashboard_add").performClick()
                    compose.onNodeWithTag("vault_add_$kind").performClick()
                    await("vault_final_form_$kind")
                    compose.onNodeWithTag("vault_final_save").assertIsNotEnabled()
                    compose.onNodeWithTag("vault_final_title").performScrollTo().performTextInput("Fixture $attempt")
                }
                val retryPickerOnly=InstrumentationRegistry.getArguments().getString("exmorePickerOnly")=="true"
                kinds.forEachIndexed { idx,kind ->
                    if(retryPickerOnly&&kind!="IDENTITY")return@forEachIndexed
                    create(kind,idx)
                    if(kind=="NOTE"){
                        compose.onNodeWithTag("notes_body_input").performScrollTo().performTextInput("Private synthetic body")
                    }
                    if(kind=="IDENTITY"){
                        compose.onNodeWithTag("vault_final_pick_files").performScrollTo().performClick()
                        // Some headless emulators do not expose DocumentsUI nodes through
                        // accessibility, even when ActivityManager reports it on screen.
                        var pickerResumed=false
                        val end=android.os.SystemClock.elapsedRealtime()+60_000
                        while(!pickerResumed && android.os.SystemClock.elapsedRealtime()<end){
                            val tasks=device.executeShellCommand("dumpsys activity activities")
                            pickerResumed=tasks.lineSequence().any { line ->
                                (line.contains("mResumedActivity")||line.contains("topResumedActivity")) &&
                                    line.contains(".documentsui/") && line.contains("PickActivity")
                            }
                            if(!pickerResumed)android.os.SystemClock.sleep(300)
                        }
                        assertTrue("The Android documents picker must be the resumed system activity",pickerResumed)
                        device.pressBack()
                        await("vault_gate_next")
                        unlock()
                        await("vault_final_form_IDENTITY")
                        compose.onNodeWithTag("vault_final_title").assertTextContains("Fixture $idx")
                    }
                    compose.onNodeWithTag("vault_final_save").assertIsEnabled().performClick()
                    await("vault_dashboard")
                }
                scenario.onActivity { activity ->
                    assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
                }
            }
            val store=VaultStore(context)
            val key=store.unlock(charArrayOf('4','8','2','1'))
            try {
                val persisted=org.json.JSONArray(store.readSnapshot(key).records)
                val rows=(0 until persisted.length()).map(persisted::getJSONObject)
                assertTrue(rows.any { it.optString("type")=="NOTE"&&VaultRichNoteRecord.content(it).contains("Private synthetic body") })
                assertTrue(listOf("ACCOUNT","CARD","WALLET","NOTE","IDENTITY").all { kind->
                    rows.any{it.optString("type")==kind&&it.optString("title").startsWith("Fixture ")}
                })
            } finally { key.fill(0) }
        } finally {appearance.save(previous)}
    }

    private fun captureFixture(activity:Activity,context:Context,name:String,secure:Boolean){
        if(secure)assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        val view=activity.window.decorView
        val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
        try{
            view.draw(Canvas(bitmap))
            context.openFileOutput("vault-qa-$name.png",0).use { out ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out))
            }
        } finally {bitmap.recycle()}
    }
}

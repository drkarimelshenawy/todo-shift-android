package com.exmore.app.vault

import android.content.ClipboardManager
import android.graphics.Bitmap
import android.view.WindowManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.exmore.app.BuildConfig
import com.exmore.app.v11.NeoAppearanceStore
import com.exmore.app.v11.NeoDirection
import com.exmore.app.v11.NeoLanguage
import java.io.ByteArrayOutputStream
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Runs against a newly installed emulator only. Every value and image here is synthetic. */
@RunWith(AndroidJUnit4::class)
class VaultRecordReadDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun opensSavedRecordsReadOnlyAndCommitsOnlyExplicitChanges() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val context = instrument.targetContext
        val store = VaultStore(context)
        assumeTrue(InstrumentationRegistry.getArguments().getString("exmoreVisualFixture") == "true")
        assumeTrue(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.FINGERPRINT.contains("emulator"))
        assumeTrue(BuildConfig.VAULT_PREVIEW_ENABLED && !store.exists() && !VaultBackupBridge.hasPending(context))
        val appearance = NeoAppearanceStore(context)
        val previous = appearance.load()
        appearance.save(previous.copy(language = NeoLanguage.ENGLISH, uiDirection = NeoDirection.LTR))
        // Semantics clicks do not necessarily reach Activity.onUserInteraction on a slow emulator.
        // Disable only the synthetic session's idle timer; lock-on-leaving remains on.
        val ui = context.getSharedPreferences("exmore_vault_ui", android.content.Context.MODE_PRIVATE)
        val hadIdle = ui.contains("idle")
        val oldIdle = ui.getInt("idle", 60)
        check(ui.edit().putInt("idle", 0).commit())
        val pin = charArrayOf('4','8','2','1')
        val recovery = VaultCrypto.recoveryKey()
        val key = store.create(VaultCredential.PIN, pin, recovery, recovery)
        try {
            val seeded = JSONArray().put(record("account", "ACCOUNT", "Fixture account",
                field("password","fixture-password",true), field("custom","demo@example.invalid",name="Email"))
                .put("artwork","GMAIL"))
                .put(record("card","CARD","Fixture card",field("card_number","0000999900004587",true),
                    field("card_cvc","999",true),field("card_expiry","12/29",true))
                    .put("bankArtwork","NBE").put("cardKind","DEBIT").put("cardStyle","WAVE").put("cardPalette","PLUM"))
                .put(record("wallet","WALLET","Fixture wallet",field("wallet_id","fixture@payment.invalid",true),
                    field("wallet_pin","0000",true)).put("artwork","INSTAPAY"))
                .put(record("note","NOTE","Fixture note",field("notes","Fixture rich reader",name="Note")))
                .put(record("doc","IDENTITY","Fixture document").put("attachments",JSONArray().put(image("first.png",0xFF384B73.toInt()))
                    .put(image("second.png",0xFF76593A.toInt()))))
            val initialRevision = store.saveRecords(key, seeded.toString(), store.readSnapshot(key).revision)
            ActivityScenario.launch(VaultActivity::class.java).use { scenario ->
                fun get(tag:String)=compose.onNodeWithTag(tag,useUnmergedTree=true)
                fun await(tag:String)=compose.waitUntil(90_000) {
                    compose.onAllNodesWithTag(tag,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()
                }
                fun tap(tag:String)=get(tag).performClick()
                fun open(title:String){
                    await("vault_dashboard_ready")
                    // Find the clickable row, not a matching descendant of another record.
                    val row=hasTestTag("vault_record_row") and hasAnyDescendant(hasText(title))
                    get("vault_dashboard_list").performScrollToNode(row)
                    compose.onNode(row,useUnmergedTree=true).performClick()
                    await("vault_record_read")
                    get("vault_read_edit").assertIsDisplayed()
                    get("vault_final_title").assertDoesNotExist()
                }
                fun unlock(){
                    await("vault_credential_input")
                    get("vault_credential_input").performTextInput("4821")
                    get("vault_gate_next").performScrollTo().performClick()
                    await("vault_dashboard_ready")
                }

                unlock()
                open("Fixture account")
                await("vault_view_account")
                compose.onNodeWithText("fixture-password",useUnmergedTree=true).assertDoesNotExist()
                tap("vault_view_reveal_password")
                compose.onNodeWithText("fixture-password",useUnmergedTree=true).assertExists()
                tap("vault_view_reveal_password")
                compose.onNodeWithText("fixture-password",useUnmergedTree=true).assertDoesNotExist()
                tap("vault_view_copy_password")
                scenario.onActivity { a ->
                    assertTrue(a.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
                    val clip = a.getSystemService(ClipboardManager::class.java)
                    assertEquals("fixture-password",clip.primaryClip?.getItemAt(0)?.text?.toString())
                    assertTrue(clip.primaryClipDescription?.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true)
                }
                tap("vault_read_edit")
                await("vault_final_form_ACCOUNT")
                get("vault_final_title").performScrollTo().performTextReplacement("Discard this title")
                tap("vault_form_back")
                await("vault_edit_discard_confirm")
                tap("vault_edit_discard_confirm")
                await("vault_record_read")
                compose.onNodeWithText("Discard this title",useUnmergedTree=true).assertDoesNotExist()
                assertEquals(initialRevision,store.readSnapshot(key).revision)

                tap("vault_read_edit")
                await("vault_final_form_ACCOUNT")
                get("vault_final_title").performScrollTo().performTextReplacement("Fixture account saved")
                get("vault_final_save").assertIsDisplayed().performClick()
                await("vault_record_read")
                assertTrue(store.readSnapshot(key).records.contains("Fixture account saved"))
                assertFalse(store.portableCiphertext().toString(Charsets.UTF_8).contains("fixture-password"))
                tap("vault_read_back")

                open("Fixture card")
                await("vault_view_card_preview")
                compose.onNodeWithText("0000999900004587",useUnmergedTree=true).assertDoesNotExist()
                compose.onNodeWithText("999",useUnmergedTree=true).assertDoesNotExist()
                tap("vault_read_back")

                open("Fixture wallet")
                await("vault_view_wallet_preview")
                get("vault_view_card_preview").assertDoesNotExist()
                compose.onNodeWithText("0000",useUnmergedTree=true).assertDoesNotExist()
                tap("vault_read_back")

                open("Fixture note")
                await("vault_read_note_body")
                compose.onNodeWithText("Fixture rich reader",useUnmergedTree=true).assertExists()
                tap("vault_read_back")

                open("Fixture document")
                await("vault_document_read_body")
                get("vault_read_attachment_0").performScrollTo().performClick()
                await("vault_read_attachment_dialog")
                await("vault_attachment_zoom_in")
                tap("vault_attachment_zoom_in")
                tap("vault_read_attachment_next")
                compose.onNode(hasText("second.png") and hasAnyAncestor(hasTestTag("vault_read_attachment_dialog")),
                    useUnmergedTree=true).assertIsDisplayed()
                compose.onNodeWithContentDescription("Close preview",useUnmergedTree=true).performClick()
                await("vault_document_read_body")
                tap("vault_read_menu")
                tap("vault_read_delete")
                await("vault_read_delete_confirm")
                tap("vault_read_delete_confirm")
                await("vault_dashboard_ready")
                val snapshot = JSONArray(store.readSnapshot(key).records)
                val remaining = (0 until snapshot.length()).map(snapshot::getJSONObject)
                assertEquals(5,remaining.size)
                val removed = remaining.first { it.optString("id") == "doc" }
                assertTrue(removed.optLong("deleted") > 0)
                assertEquals(2,removed.optJSONArray("attachments")?.length())
                assertTrue(remaining.any { it.optString("title") == "Fixture account saved" })
            }
        } finally {
            key.fill(0)
            pin.fill('\u0000')
            val uiEdit=ui.edit()
            if(hadIdle)uiEdit.putInt("idle",oldIdle) else uiEdit.remove("idle")
            uiEdit.commit()
            appearance.save(previous)
        }
    }

    @Test fun rendersScreenshotSafeArabicAccountCardAndWallet() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val context = instrument.targetContext
        assumeTrue(InstrumentationRegistry.getArguments().getString("exmoreVisualFixture") == "true")
        assumeTrue(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.FINGERPRINT.contains("emulator"))
        val intent=android.content.Intent(context,VaultScreenshotPreviewActivity::class.java)
            .putExtra("arabic",true).putExtra("dark",true)
        ActivityScenario.launch<VaultScreenshotPreviewActivity>(intent).use {
            listOf("حساب بريد تجريبي" to "account","بطاقة تجريبية" to "card","محفظة تجريبية" to "wallet").forEach { (title,key) ->
                compose.waitUntil(45_000) {
                    compose.onAllNodesWithTag("vault_screenshot_preview").fetchSemanticsNodes().isNotEmpty()
                }
                val row=hasTestTag("vault_record_row") and hasAnyDescendant(hasText(title))
                compose.onNodeWithTag("vault_dashboard_list",useUnmergedTree=true).performScrollToNode(row)
                compose.onNode(row,useUnmergedTree=true).performClick()
                compose.onNodeWithTag("vault_record_read").assertIsDisplayed()
                compose.onNodeWithTag("vault_read_edit").assertDoesNotExist()
                compose.waitForIdle()
                instrument.uiAutomation.waitForIdle(250, 5000)
                val bitmap=instrument.uiAutomation.takeScreenshot()
                assertNotNull(bitmap)
                context.openFileOutput("vault-v16-reader-$key.png",0).use { out ->
                    assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out))
                }
                bitmap.recycle()
                compose.onNodeWithTag("vault_read_back").performClick()
            }
        }
    }

    private fun field(role:String,value:String,secret:Boolean=false,name:String=role)=
        JSONObject().put("id",role).put("role",role).put("name",name).put("value",value)
            .put("kind",if(secret)"SECRET" else "TEXT")

    private fun record(id:String,type:String,title:String,vararg fields:JSONObject)=
        JSONObject().put("id",id).put("type",type).put("title",title)
            .put("fields",JSONArray().apply { fields.forEach { put(it) } })

    private fun image(name:String,color:Int):JSONObject {
        val bitmap=Bitmap.createBitmap(100,80,Bitmap.Config.ARGB_8888).apply{eraseColor(color)}
        val bytes=ByteArrayOutputStream().use { out ->
            try { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out)); out.toByteArray() }
            finally { bitmap.recycle() }
        }
        return JSONObject().put("id",name).put("name",name).put("mime","image/png").put("size",bytes.size)
            .put("data",android.util.Base64.encodeToString(bytes,android.util.Base64.NO_WRAP))
    }
}

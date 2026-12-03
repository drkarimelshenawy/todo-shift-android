package com.exmore.app.vault

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.exmore.app.v11.ui.NeoDocumentBlocks
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VaultRichNoteReadDeviceTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()

    @Test fun originalReaderShowsVisibleTextTableAndStaticChecklistWithoutChangingRecord() {
        val source="<b>Synthetic rich note</b>\n- [x] Reviewed\n\n"+
            NeoDocumentBlocks.serializeTable(listOf(listOf("Owner","Status"),listOf("Fixture","Done")))
        val record=JSONObject().put("id","vault-read-fixture").put("value",source)
        val before=record.toString()
        var copy:String?=null
        compose.activityRule.scenario.onActivity { it.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        compose.setContent {
            MaterialTheme{Column(Modifier.verticalScroll(rememberScrollState())){
                VaultRichNoteReadBody(record,{_,en->en},{},onCopy={copy=it})
            }}
        }
        compose.onNodeWithTag("vault_read_note_body").assertExists()
        compose.onNodeWithText("Synthetic rich note").assertExists()
        compose.onNodeWithText("Reviewed",substring=true).assertExists().assert(!hasClickAction())
        compose.onNodeWithText("Owner").assertExists()
        compose.onNodeWithTag("notes_body_input").assertDoesNotExist()
        compose.onNodeWithTag("vault_read_note_copy").performClick()
        compose.runOnIdle {
            assertTrue(copy?.contains("Synthetic rich note")==true)
            assertFalse(copy.orEmpty().contains("<b>"))
            assertEquals(before,record.toString())
        }
    }

    @Test fun inlineImageRequiresVaultAttachmentAndFilePreviewUsesOriginalEntry() {
        val file=JSONObject().put("id","synthetic-file").put("name","Vault fixture.pdf")
            .put("mime","application/pdf")
        val record=JSONObject().put("id","vault-read-file-fixture")
            .put("value",NeoDocumentBlocks.image("neo-attachment-not-in-vault.png"))
            .put("attachments",JSONArray().put(file))
        var opened:JSONObject?=null
        compose.activityRule.scenario.onActivity { it.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        compose.setContent {
            MaterialTheme{Column(Modifier.verticalScroll(rememberScrollState())){
                VaultRichNoteReadBody(record,{_,en->en},{opened=it})
            }}
        }
        compose.onNodeWithText("This image isn't available in the vault.").assertExists()
        compose.onNodeWithTag("vault_read_note_attachment_0").performScrollTo().performClick()
        compose.runOnIdle {
            assertSame(file,opened)
            assertEquals(1,record.getJSONArray("attachments").length())
        }
    }
}

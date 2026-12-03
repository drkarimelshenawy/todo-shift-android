package com.exmore.app.vault

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VaultRichNoteRecordTest {
    @Test fun migratedRichNotePreservesArchiveAndExistingFieldIdentity() {
        val archive=JSONObject().put("details","<b>Original</b>").put("history",JSONArray()
            .put(JSONObject().put("details","<i>Earlier</i>")))
        val field=JSONObject().put("id","original").put("name","Content").put("kind","SECRET").put("value","<b>Original</b>")
        val unknown=JSONObject().put("id","other").put("name","Extra").put("kind","TEXT").put("value","retained")
        val attachment=JSONObject().put("id","photo").put("mime","image/png").put("data","fake")
        val original=JSONObject().put("type","NOTE").put("title","Title").put("fields",JSONArray().put(field).put(unknown))
            .put("sourceArchive",archive).put("attachments",JSONArray().put(attachment))
        assertEquals("<b>Original</b>",VaultRichNoteRecord.content(original))
        val saved=VaultRichNoteRecord.build(original,"Renamed","<i>Edited</i>","rtl",VaultRichNoteRecord.attachments(original))
        assertEquals("<i>Edited</i>",VaultRichNoteRecord.content(saved))
        assertEquals("original",saved.getJSONArray("fields").getJSONObject(0).getString("id"))
        assertTrue(unknown.similar(saved.getJSONArray("fields").getJSONObject(1)))
        assertTrue(archive.similar(saved.getJSONObject("sourceArchive")))
        assertEquals("image/png",VaultRichNoteRecord.attachments(saved).single().getString("mime"))
        assertEquals("<b>Original</b>",VaultRichNoteRecord.content(original))
    }

    @Test fun legacySingleValueMigratesWithoutDiscardingStoredDataOrUnknownFields() {
        val record=JSONObject().put("value","**legacy**").put("other","untouched")
        val saved=VaultRichNoteRecord.build(record,"Note","", "invalid",emptyList())
        assertEquals("**legacy**",VaultRichNoteRecord.content(record))
        assertEquals("",VaultRichNoteRecord.content(saved))
        assertEquals("untouched",saved.getString("other"))
        assertEquals("auto",saved.getString("vaultNoteDirection"))
    }

    @Test fun untouchedMarkupSurvivesTitleEditAndPreviewAttachmentRemovalIsExplicit() {
        val custom="first <b>line</b>\n- [ ] check\n<custom option=\"1\"/>"
        val original=JSONObject().put("value",custom).put("attachments",JSONArray().put(JSONObject().put("name","fixture")))
        val saved=VaultRichNoteRecord.build(original,"Changed title",VaultRichNoteRecord.content(original),"auto",emptyList())
        assertEquals(custom,VaultRichNoteRecord.content(saved))
        assertEquals(1,VaultRichNoteRecord.attachments(original).size)
        assertEquals(0,VaultRichNoteRecord.attachments(saved).size)
    }
}

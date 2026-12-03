package com.exmore.app.vault

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VaultAttachmentDraftTest {
    @Test fun pickerDraftOnlyReopensWithVaultKeyAndRemainsUnsaved() {
        val key = ByteArray(32) { 1 }
        val wrong = ByteArray(32) { 2 }
        val record = JSONObject().put("title", "").put("memo", "only in this draft")
        val sealed = VaultAttachmentDraft.prepare(key, record, "disk-revision")
        record.put("memo", "changed afterwards")
        assertEquals("disk-revision", sealed.expectedRevision)
        assertTrue(runCatching { sealed.reopen(wrong) }.isFailure)
        assertEquals("only in this draft", sealed.reopen(key).getString("memo"))
        sealed.discard()
        assertTrue(runCatching { sealed.reopen(key) }.isFailure)
    }
}

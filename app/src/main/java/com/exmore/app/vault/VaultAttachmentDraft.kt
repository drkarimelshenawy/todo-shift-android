package com.exmore.app.vault

import org.json.JSONObject

/**
 * One picker handoff, retained in this Activity's memory only. No plaintext or key in
 * saved instance state, external intent, disk, or draft object. Unlock is still required.
 */
internal class VaultAttachmentDraft private constructor(
    private val ciphertext: ByteArray,
    val expectedRevision: String,
) {
    fun reopen(key: ByteArray): JSONObject {
        val bytes = VaultCrypto.open(key, ciphertext, PURPOSE)
        return try { JSONObject(bytes.toString(Charsets.UTF_8)) } finally { bytes.fill(0) }
    }

    fun discard() = ciphertext.fill(0)

    companion object {
        private const val PURPOSE = "exmore-vault-picker-draft-v1"
        private const val MAX_DRAFT = 16 * 1024 * 1024

        fun prepare(key: ByteArray, draft: JSONObject, expectedRevision: String): VaultAttachmentDraft {
            val bytes = draft.toString().toByteArray(Charsets.UTF_8)
            return try {
                require(bytes.size <= MAX_DRAFT)
                VaultAttachmentDraft(VaultCrypto.seal(key, bytes, PURPOSE), expectedRevision)
            } finally { bytes.fill(0) }
        }
    }
}

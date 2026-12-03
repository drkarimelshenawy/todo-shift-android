package com.exmore.app.vault

import org.junit.Assert.*
import org.junit.Test

class VaultRecoveryProofTest {
    @Test fun verifiesRealRecoveryWithoutChangingCiphertext(){
        val key=VaultCrypto.randomBytes(32)
        val recovery=VaultCrypto.recoveryKey()
        val recoveryBytes=VaultCrypto.decodeRecovery(recovery)
        val wrapped=VaultCrypto.seal(recoveryBytes,key,"exmore-vault-recovery-v1")
        val payload=VaultCrypto.seal(key,"[]".toByteArray(),"exmore-vault-records-v1")
        val beforeWrap=wrapped.copyOf()
        val beforePayload=payload.copyOf()
        VaultCrypto.verifyRecovery(recovery,wrapped,payload,key)
        assertArrayEquals(beforeWrap,wrapped)
        assertArrayEquals(beforePayload,payload)
        assertTrue(runCatching{VaultCrypto.verifyRecovery(VaultCrypto.recoveryKey(),wrapped,payload,key)}.isFailure)
        assertTrue(runCatching{VaultCrypto.verifyRecovery(recovery,wrapped,payload,VaultCrypto.randomBytes(32))}.isFailure)
        assertTrue(runCatching{VaultCrypto.verifyRecovery("invalid",wrapped,payload,key)}.isFailure)
        payload[payload.lastIndex]=(payload.last().toInt() xor 1).toByte()
        assertTrue(runCatching{VaultCrypto.verifyRecovery(recovery,wrapped,payload,key)}.isFailure)
    }
}

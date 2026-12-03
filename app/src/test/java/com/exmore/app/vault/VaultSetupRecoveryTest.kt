package com.exmore.app.vault
import org.junit.Assert.*
import org.junit.Test

class VaultSetupRecoveryTest {
    @Test fun confirmationMustMatchDecodedKey(){
        val original=VaultCrypto.recoveryKey()
        assertTrue(VaultCrypto.recoveryMatches(original,original))
        assertTrue(VaultCrypto.recoveryMatches(original,original.replace("-","").lowercase()))
        assertFalse(VaultCrypto.recoveryMatches(original,VaultCrypto.recoveryKey()))
        assertFalse(VaultCrypto.recoveryMatches(original,""))
        assertFalse(VaultCrypto.recoveryMatches("invalid","invalid"))
        assertFalse(VaultCrypto.recoveryMatches(original,original.dropLast(1)))
    }
}

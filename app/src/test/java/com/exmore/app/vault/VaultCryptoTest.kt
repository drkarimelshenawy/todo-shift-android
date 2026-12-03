package com.exmore.app.vault

import org.junit.Assert.*
import org.junit.Test

class VaultCryptoTest {
    @Test fun roundTripAndRandomNonce() {
        val key=VaultCrypto.randomBytes(32);val plain="private title and value".toByteArray()
        val a=VaultCrypto.seal(key,plain,"records");val b=VaultCrypto.seal(key,plain,"records")
        assertFalse(a.contentEquals(b))
        assertArrayEquals(plain,VaultCrypto.open(key,a,"records"))
    }
    @Test fun tamperingWrongKeyAndPurposeFail() {
        val key=VaultCrypto.randomBytes(32)
        val sealed=VaultCrypto.seal(key,byteArrayOf(1,2,3),"records")
        assertTrue(runCatching{VaultCrypto.open(VaultCrypto.randomBytes(32),sealed,"records")}.isFailure)
        assertTrue(runCatching{VaultCrypto.open(key,sealed,"local")}.isFailure)
        sealed[sealed.lastIndex]=(sealed.last().toInt() xor 1).toByte()
        assertTrue(runCatching{VaultCrypto.open(key,sealed,"records")}.isFailure)
    }
    @Test fun recoveryHas256BitsAndCredentialRules() {
        assertEquals(32,VaultCrypto.decodeRecovery(VaultCrypto.recoveryKey()).size)
        assertTrue(VaultCredential.PIN.valid("123456".toCharArray()))
        (4..32).forEach{n->assertTrue(VaultCredential.PIN.valid("1".repeat(n).toCharArray()))}
        assertFalse(VaultCredential.PIN.valid("123".toCharArray()))
        assertFalse(VaultCredential.PIN.valid("1".repeat(33).toCharArray()))
        assertFalse(VaultCredential.PIN.valid("12x4".toCharArray()))
        assertFalse(VaultCredential.PATTERN.valid("012343".toCharArray()))
        assertTrue(VaultCredential.PATTERN.valid("012345".toCharArray()))
        assertTrue(VaultCredential.PATTERN.valid("0123".toCharArray()))
        assertFalse(VaultCredential.PATTERN.valid("012".toCharArray()))
        assertFalse(VaultCredential.PATTERN.valid("0120".toCharArray()))
        assertFalse(VaultCredential.PASSWORD.valid("short".toCharArray()))
    }
}

package com.exmore.app.vault

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** All callers use explicit purpose labels. No plaintext or key is serialized by this class. */
internal object VaultCrypto {
    private val random = SecureRandom()
    fun randomBytes(size: Int) = ByteArray(size).also(random::nextBytes)
    fun recoveryKey(): String = randomBytes(32).let { bytes ->
        try { bytes.joinToString("") { "%02X".format(it.toInt() and 255) }.chunked(4).joinToString("-") }
        finally { bytes.fill(0) }
    }
    fun decodeRecovery(text: String): ByteArray {
        val canonical = text.replace("-", "").trim()
        require(canonical.matches(Regex("[0-9a-fA-F]{64}")))
        return ByteArray(32) { canonical.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }
    fun recoveryMatches(original:String,entered:String):Boolean {
        val a=runCatching{decodeRecovery(original)}.getOrNull()?:return false
        try{
            val b=runCatching{decodeRecovery(entered)}.getOrNull()?:return false
            try{return java.security.MessageDigest.isEqual(a,b)}finally{b.fill(0)}
        }finally{a.fill(0)}
    }
    /** Read-only recovery proof: authenticate the wrapped key and current payload. */
    fun verifyRecovery(recovery: String, wrapped: ByteArray, payload: ByteArray, expectedKey: ByteArray) {
        val recoveryBytes=decodeRecovery(recovery)
        try {
            val key=open(recoveryBytes,wrapped,"exmore-vault-recovery-v1")
            try {
                require(java.security.MessageDigest.isEqual(key,expectedKey)) { "Recovery key mismatch" }
                open(key,payload,"exmore-vault-records-v1").fill(0)
            } finally {key.fill(0)}
        } finally {recoveryBytes.fill(0)}
    }
    fun derive(secret: CharArray, salt: ByteArray): ByteArray {
        require(salt.size == 16 && secret.size in 1..256)
        val spec = PBEKeySpec(secret, salt, 600_000, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }
    fun seal(key: ByteArray, plain: ByteArray, purpose: String): ByteArray {
        require(key.size == 32)
        val iv = randomBytes(12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(purpose.toByteArray(Charsets.UTF_8))
        return iv + cipher.doFinal(plain)
    }
    fun open(key: ByteArray, sealed: ByteArray, purpose: String): ByteArray {
        require(key.size == 32 && sealed.size >= 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, sealed.copyOfRange(0,12)))
        cipher.updateAAD(purpose.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(sealed, 12, sealed.size-12)
    }
}
internal enum class VaultCredential {
    PATTERN, PIN, PASSWORD;
    fun valid(value: CharArray): Boolean = when(this) {
        PATTERN -> value.size in 4..9 && value.all { it in '0'..'8' } && value.toSet().size == value.size
        PIN -> value.size in 4..32 && value.all { it in '0'..'9' }
        PASSWORD -> value.size in 12..256
    }
}
internal enum class VaultTemplate { PASSWORD, CARD, ACCOUNT, IDENTITY, NOTE, CODE, CUSTOM, WALLET }
internal enum class VaultFieldType { TEXT, SECRET, NUMBER, EMAIL, URL, DATE, PHONE, ATTACHMENT }

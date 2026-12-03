package com.exmore.app.cloud
import android.content.Context
import com.exmore.app.backup.EncryptedBackup
import java.security.MessageDigest

internal object RecoveryKeyStore {
    private fun prefs(c: Context) = c.getSharedPreferences("exmore_recovery_key_v1", Context.MODE_PRIVATE)
    private fun key(email: String?): String = if(email==null) "local" else "google_" +
        MessageDigest.getInstance("SHA-256").digest(email.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    fun load(c: Context, email: String? = null): CharArray? {
        if(email!=null && GoogleAccountStore(c).account()?.email!=email) return null
        return runCatching {
            val wrapped=prefs(c).getString(key(email),null) ?: return null
            AutomaticDriveBackup.recoverSecret(wrapped).also {
                if(!EncryptedBackup.validPassword(it)) { it.fill('\u0000'); error("Invalid recovery key") }
            }
        }.getOrNull()
    }
    fun save(c: Context, secret: CharArray, email: String? = null) {
        require(EncryptedBackup.validPassword(secret))
        require(email==null || GoogleAccountStore(c).account()?.email==email)
        check(prefs(c).edit().putString(key(email),AutomaticDriveBackup.protectSecret(secret)).commit())
    }
    fun clear(c: Context, email: String? = null) { prefs(c).edit().remove(key(email)).commit() }
}

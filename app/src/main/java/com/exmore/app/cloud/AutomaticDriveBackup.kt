package com.exmore.app.cloud

import android.content.Context
import android.accounts.Account
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.work.*
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import com.exmore.app.backup.*
import com.exmore.app.v11.V11Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.KeyStore
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.util.Base64

/** Device-wrapped copy of the user's recovery passphrase; never exported in backups. */
object AutomaticDriveBackup {
    private const val NAME = "exmore-user-drive-backup"
    private const val KEY = "exmore-backup-passphrase-v1"
    private fun prefs(c: Context) = c.getSharedPreferences("exmore_private_backup_schedule", 0)
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return (ks.getKey(KEY, null) as? SecretKey) ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun configure(c: Context, schedule: BackupSchedule, passphrase: CharArray, retention: Int = 5) {
        val email = requireNotNull(GoogleAccountStore(c).account()?.email)
        require(retention in 1..50)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val plain = String(passphrase).toByteArray(Charsets.UTF_8)
        try {
            val data = cipher.iv + cipher.doFinal(plain)
            val edit=prefs(c).edit().putString("secret", Base64.encodeToString(data, Base64.NO_WRAP))
                .putString("account", email).putInt("retention", retention).putBoolean("enabled", true).putString("status","pending")
            if(prefs(c).getString("account",null)!=email)edit.remove("lastSuccess")
            check(edit.commit())
            CloudReadinessStore(c).save(schedule)
            enqueue(c, Instant.now(), schedule, replace = true)
        } finally { plain.fill(0); passphrase.fill('\u0000') }
    }
    fun disable(c: Context) {
        prefs(c).edit().remove("secret").putBoolean("enabled", false).remove("nextEstimated").commit()
        WorkManager.getInstance(c).cancelUniqueWork(NAME)
        CloudReadinessStore(c).save(BackupSchedule())
    }
    internal fun secret(c: Context): CharArray {
        return recoverSecret(requireNotNull(prefs(c).getString("secret", null)))
    }
    internal fun protectSecret(secret: CharArray): String {
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE,key()) }
        val plain=String(secret).toByteArray(Charsets.UTF_8)
        return try { Base64.encodeToString(cipher.iv+cipher.doFinal(plain),Base64.NO_WRAP) } finally { plain.fill(0) }
    }
    internal fun recoverSecret(encoded: String): CharArray {
        val data = Base64.decode(encoded, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data.copyOfRange(0, 12))) }
        val plain = cipher.doFinal(data, 12, data.size - 12)
        return try { String(plain, Charsets.UTF_8).toCharArray() } finally { plain.fill(0) }
    }
    internal fun enqueue(c: Context, from: Instant, schedule: BackupSchedule, replace: Boolean = false) {
        val due = BackupSchedulePlanner.nextDue(from, schedule, ZoneId.systemDefault()) ?: return
        val request = OneTimeWorkRequestBuilder<UserDriveBackupWorker>()
            .setInitialDelay((due.toEpochMilli() - System.currentTimeMillis()).coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (schedule.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(c).enqueueUniqueWork(NAME, if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        prefs(c).edit().putLong("nextEstimated", due.toEpochMilli()).apply()
    }
    internal fun active(c: Context) = prefs(c).getBoolean("enabled", false) && prefs(c).getString("account", null) == GoogleAccountStore(c).account()?.email
    internal fun binding(c: Context) = prefs(c).getString("secret",null)
    internal fun isCurrent(c: Context,email: String,binding: String) = active(c) &&
        prefs(c).getString("account",null)==email && prefs(c).getString("secret",null)==binding
    internal fun retention(c: Context) = prefs(c).getInt("retention", 5).coerceIn(1, 50)
    internal fun success(c: Context) { prefs(c).edit().putLong("lastSuccess", System.currentTimeMillis()).putString("status", "success").apply() }
    internal fun needsAttention(c: Context) { prefs(c).edit().putString("status", "authorization_required").apply() }
    fun lastSuccess(c: Context) = if(prefs(c).getString("account",null)==GoogleAccountStore(c).account()?.email) prefs(c).getLong("lastSuccess",0) else 0
    fun nextEstimated(c: Context) = prefs(c).getLong("nextEstimated", 0)
    fun status(c: Context) = prefs(c).getString("status","pending")?:"pending"
}

class UserDriveBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val c = applicationContext
        if(!com.exmore.app.ExMoreLicenseRuntime.active(c))return@withContext Result.retry()
        if (!AutomaticDriveBackup.active(c)) return@withContext Result.failure()
        val schedule = CloudReadinessStore(c).schedule()
        val email = GoogleAccountStore(c).account()?.email ?: return@withContext Result.success()
        val binding = AutomaticDriveBackup.binding(c) ?: return@withContext Result.success()
        fun current() = !isStopped && com.exmore.app.ExMoreLicenseRuntime.active(c) && AutomaticDriveBackup.isCurrent(c,email,binding)
        if (schedule.frequency == BackupFrequency.DISABLED) return@withContext Result.success()
        if (schedule.wifiOnly) {
            val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            if (cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) != true)
                return@withContext Result.retry()
        }
        val file = File(c.cacheDir, "ExMore-auto-${System.currentTimeMillis()}.tdsb")
        var secret: CharArray? = null
        try {
            val auth = Tasks.await(Identity.getAuthorizationClient(c).authorize(AuthorizationRequest.builder()
                .setAccount(Account(email, "com.google")).setRequestedScopes(listOf(Scope(CloudScope.DRIVE_APPDATA))).build()), 30, TimeUnit.SECONDS)
            if (auth.hasResolution() || auth.accessToken == null || !auth.grantedScopes.contains(CloudScope.DRIVE_APPDATA)) {
                if(current()) AutomaticDriveBackup.needsAttention(c)
                return@withContext Result.failure()
            }
            check(current())
            secret = AutomaticDriveBackup.recoverSecret(binding)
            var vaultReceipt:String?=null
            file.outputStream().use { Neo4LocalBackup(c).exportEncrypted(V11Storage(c).load(), it, BackupSection.entries.toSet(), requireNotNull(secret),onVaultExported={id->vaultReceipt=id}) }
            val drive = DriveFiles(requireNotNull(auth.accessToken))
            com.exmore.app.appcore.AppCoreConnectedGate.requireAllowed()
            check(current()); drive.upload(file)
            check(current()); AutomaticDriveBackup.success(c)
            com.exmore.app.vault.VaultSecurityHistory.recordBackup(c,vaultReceipt,com.exmore.app.vault.VaultSecurityHistory.Destination.DRIVE)
            // Retention applies only to automatic copies; manual copies are never removed.
            runCatching { drive.list().filter { it.name.startsWith("ExMore-auto-") }.drop(AutomaticDriveBackup.retention(c)).forEach { check(current()); drive.delete(it) } }
            check(current())
            AutomaticDriveBackup.enqueue(c, Instant.now(), schedule)
            Result.success()
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { if(!current()) Result.success() else if (runAttemptCount < 3) Result.retry() else { AutomaticDriveBackup.needsAttention(c); Result.failure() } }
        finally { secret?.fill('\u0000'); file.delete() }
    }
}

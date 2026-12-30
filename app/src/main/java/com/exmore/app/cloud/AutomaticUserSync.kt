package com.exmore.app.cloud

import android.content.Context
import android.accounts.Account
import androidx.work.*
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import com.exmore.app.backup.Neo4DataGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

object SyncVisibility {
    @Volatile var foreground=false
        private set
    fun setForeground(value: Boolean) = synchronized(Neo4DataGate.monitor) { foreground=value }
}

object AutomaticUserSync {
    private const val WORK="exmore-user-owned-sync"
    private fun prefs(c: Context)=c.getSharedPreferences("exmore_private_sync_schedule",0)
    fun enabled(c: Context)=prefs(c).getBoolean("enabled",false) && prefs(c).getString("account",null)==GoogleAccountStore(c).account()?.email
    val intervals = listOf(1, 3, 6, 8, 12, 24)
    fun hours(c: Context): Int = prefs(c).getInt("hours", 8).takeIf { it in intervals } ?: 8
    fun wifiOnly(c: Context): Boolean = prefs(c).getBoolean("wifiOnly", false)
    private fun schedule(c: Context, hours: Int, wifiOnly: Boolean) {
        require(hours in intervals)
        val request=PeriodicWorkRequestBuilder<UserOwnedSyncWorker>(hours.toLong(),TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if(wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(c).enqueueUniquePeriodicWork(WORK,ExistingPeriodicWorkPolicy.UPDATE,request)
    }
    fun updateSchedule(c: Context, hours: Int, wifiOnly: Boolean) {
        require(hours in intervals)
        check(prefs(c).edit().putInt("hours",hours).putBoolean("wifiOnly",wifiOnly).commit())
        if(enabled(c)) schedule(c,hours,wifiOnly)
    }
    fun enable(c: Context,password: CharArray, hours: Int = hours(c), wifiOnly: Boolean = wifiOnly(c)) {
        require(hours in intervals)
        val email=requireNotNull(GoogleAccountStore(c).account()?.email)
        check(prefs(c).edit().putString("account",email).putString("secret",AutomaticDriveBackup.protectSecret(password)).putBoolean("enabled",true).putString("status","pending").putInt("hours",hours).putBoolean("wifiOnly",wifiOnly).commit())
        schedule(c,hours,wifiOnly)
    }
    fun disable(c: Context) {
        check(prefs(c).edit().putBoolean("enabled",false).remove("secret").commit())
        WorkManager.getInstance(c).cancelUniqueWork(WORK)
    }
    internal fun secret(c: Context)=AutomaticDriveBackup.recoverSecret(requireNotNull(prefs(c).getString("secret",null)))
    internal fun binding(c: Context)=prefs(c).getString("secret",null)
    internal fun isCurrent(c: Context,email: String,binding: String)=enabled(c) && GoogleAccountStore(c).account()?.email==email && prefs(c).getString("secret",null)==binding
    internal fun status(c: Context,value: String) { prefs(c).edit().putString("status",value).apply() }
    fun status(c: Context)=prefs(c).getString("status","pending")?:"pending"
}

class UserOwnedSyncWorker(c: Context,p: WorkerParameters): CoroutineWorker(c,p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val c=applicationContext
        if(!com.exmore.app.ExMoreLicenseRuntime.active(c))return@withContext Result.retry()
        if(!AutomaticUserSync.enabled(c)) return@withContext Result.success()
        if(SyncVisibility.foreground) return@withContext Result.retry()
        if (AutomaticUserSync.wifiOnly(c)) {
            val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            if (cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) != true)
                return@withContext Result.retry()
        }
        val email=GoogleAccountStore(c).account()?.email ?: return@withContext Result.success()
        val binding=AutomaticUserSync.binding(c) ?: return@withContext Result.success()
        fun current() = !isStopped && com.exmore.app.ExMoreLicenseRuntime.active(c) && AutomaticUserSync.isCurrent(c,email,binding)
        var password: CharArray?=null
        try {
            val request=AuthorizationRequest.builder().setAccount(Account(email,"com.google")).setRequestedScopes(listOf(Scope(CloudScope.DRIVE_APPDATA))).build()
            val auth=Tasks.await(Identity.getAuthorizationClient(c).authorize(request),30,TimeUnit.SECONDS)
            if(auth.hasResolution() || auth.accessToken==null || !auth.grantedScopes.contains(CloudScope.DRIVE_APPDATA)) {
                if(current()) AutomaticUserSync.status(c,"authorization_required")
                return@withContext Result.success()
            }
            com.exmore.app.appcore.AppCoreConnectedGate.requireAllowed()
            check(current());password=AutomaticDriveBackup.recoverSecret(binding)
            val drive=DriveFiles(requireNotNull(auth.accessToken)); val engine=PortableSync(c)
            val plan=engine.prepare(drive,requireNotNull(password))
            if(plan.conflicts.isNotEmpty()) { if(current()) AutomaticUserSync.status(c,"conflicts"); return@withContext Result.success() }
            check(current())
            val result=engine.apply(drive,plan,requireNotNull(password),false,requireBackground=true,mayContinue=::current)
            if(current()) AutomaticUserSync.status(c,if(result.uploaded) "success" else "retry")
            if(result.uploaded && current() && !SyncVisibility.foreground){
                // Existing schedule only; vault failure never rolls back the ordinary sync.
                try {com.exmore.app.vault.VaultSync(c).run(drive,requireNotNull(password)){current()&&!SyncVisibility.foreground}}
                catch(e:kotlinx.coroutines.CancellationException){throw e}
                catch(_:Exception){ /* Local/remote vault remain intact; user can retry explicitly. */ }
            }
            if(result.uploaded) Result.success() else Result.retry()
        } catch(e: kotlinx.coroutines.CancellationException) { throw e }
        catch(_: Exception) {
            if(!current()) Result.success() else {
                AutomaticUserSync.status(c,"retry")
                if(runAttemptCount<3) Result.retry() else Result.success()
            }
        } finally { password?.fill('\u0000') }
    }
}

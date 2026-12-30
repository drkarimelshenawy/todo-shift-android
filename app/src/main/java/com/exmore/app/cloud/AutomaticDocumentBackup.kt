package com.exmore.app.cloud

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.*
import com.exmore.app.backup.Neo4LocalBackup
import com.exmore.app.backup.BackupSection
import com.exmore.app.v11.V11Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.DigestOutputStream
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** Android-selected document providers only; no account/cloud backend is required for a local folder. */
object AutomaticDocumentBackup {
    private const val WORK="exmore-document-backup"
    internal fun prefs(c: Context)=c.getSharedPreferences("exmore_private_document_backup",0)
    fun configure(c: Context,tree: Uri,frequency: BackupFrequency,wifiOnly: Boolean,retention: Int,secret: CharArray) {
        require(tree.scheme=="content" && frequency!=BackupFrequency.DISABLED && retention in 1..50)
        val edit=prefs(c).edit().putString("tree",tree.toString()).putString("secret",AutomaticDriveBackup.protectSecret(secret))
            .putString("frequency",frequency.name).putBoolean("wifiOnly",wifiOnly).putInt("retention",retention).putBoolean("enabled",true).putString("status","pending")
        if(prefs(c).getString("tree",null)!=tree.toString())edit.remove("lastSuccess")
        check(edit.commit())
        enqueue(c,true)
    }
    fun disable(c: Context) {
        prefs(c).edit().putBoolean("enabled",false).remove("secret").apply()
        WorkManager.getInstance(c).cancelUniqueWork(WORK)
    }
    fun enabled(c: Context)=prefs(c).getBoolean("enabled",false)
    internal fun enqueue(c: Context,replace: Boolean=false) {
        val p=prefs(c)
        val schedule=BackupSchedule(BackupFrequency.valueOf(requireNotNull(p.getString("frequency",null))),p.getBoolean("wifiOnly",false))
        val next=BackupSchedulePlanner.nextDue(Instant.now(),schedule,ZoneId.systemDefault())?:return
        val request=OneTimeWorkRequestBuilder<DocumentBackupWorker>()
            .setInitialDelay((next.toEpochMilli()-System.currentTimeMillis()).coerceAtLeast(0),TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if(schedule.wifiOnly)NetworkType.UNMETERED else NetworkType.NOT_REQUIRED).build()).build()
        WorkManager.getInstance(c).enqueueUniqueWork(WORK,if(replace)ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE,request)
    }
}

class DocumentBackupWorker(c: Context,p: WorkerParameters): CoroutineWorker(c,p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val c=applicationContext
        if(!com.exmore.app.ExMoreLicenseRuntime.active(c))return@withContext Result.retry();val p=AutomaticDocumentBackup.prefs(c)
        if(!AutomaticDocumentBackup.enabled(c)) return@withContext Result.success()
        val selectedTree=p.getString("tree",null) ?: return@withContext Result.failure()
        val binding=p.getString("secret",null) ?: return@withContext Result.failure()
        fun current() = !isStopped && com.exmore.app.ExMoreLicenseRuntime.active(c) && AutomaticDocumentBackup.enabled(c) && p.getString("tree",null)==selectedTree && p.getString("secret",null)==binding
        if(p.getBoolean("wifiOnly",false)) {
            val cm=c.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            if(cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)!=true) return@withContext Result.retry()
        }
        var created: Uri?=null;var secret: CharArray?=null;var verified=false
        try {
            check(current())
            val tree=Uri.parse(selectedTree);val resolver=c.contentResolver
            val parent=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree))
            secret=AutomaticDriveBackup.recoverSecret(binding)
            check(current())
            val uri=requireNotNull(DocumentsContract.createDocument(resolver,parent,"application/octet-stream","ExMore-auto-doc-${System.currentTimeMillis()}.tdsb"))
            created=uri;val md=MessageDigest.getInstance("SHA-256")
            var vaultReceipt:String?=null
            requireNotNull(resolver.openOutputStream(uri,"wt")).use { raw ->
                DigestOutputStream(raw,md).use { output -> Neo4LocalBackup(c).exportEncrypted(V11Storage(c).load(),output,BackupSection.entries.toSet(),requireNotNull(secret),onVaultExported={id->vaultReceipt=id}) }
            }
            val expected=md.digest();val actual=MessageDigest.getInstance("SHA-256");var size=0L
            requireNotNull(resolver.openInputStream(uri)).use { input -> val b=ByteArray(65536);while(true){val n=input.read(b);if(n<0)break;size+=n;require(size<=32L*1024*1024+128);actual.update(b,0,n)} }
            require(size>0 && expected.contentEquals(actual.digest()));check(current());verified=true
            com.exmore.app.vault.VaultSecurityHistory.recordBackup(c,vaultReceipt,com.exmore.app.vault.VaultSecurityHistory.Destination.LOCAL)
            p.edit().putLong("lastSuccess",System.currentTimeMillis()).putString("status","success").apply()
            runCatching {
                val children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree))
                val rows=mutableListOf<Pair<String,Uri>>()
                resolver.query(children,arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME),null,null,null)?.use { cursor ->
                    while(cursor.moveToNext()) { val name=cursor.getString(1);if(name.matches(Regex("ExMore-auto-doc-[0-9]+\\.tdsb"))) rows+=name to DocumentsContract.buildDocumentUriUsingTree(tree,cursor.getString(0)) }
                }
                rows.sortedByDescending {it.first}.drop(p.getInt("retention",5).coerceIn(1,50)).forEach {check(current());DocumentsContract.deleteDocument(resolver,it.second)}
            }
            check(current());AutomaticDocumentBackup.enqueue(c);Result.success()
        } catch(e: kotlinx.coroutines.CancellationException) {throw e}
        catch(_: Exception) {if(!current()) Result.success() else {p.edit().putString("status","retry").apply();if(runAttemptCount<3)Result.retry() else Result.failure()}}
        finally {secret?.fill('\u0000');if(!verified)created?.let {runCatching {DocumentsContract.deleteDocument(c.contentResolver,it)}}}
    }
}

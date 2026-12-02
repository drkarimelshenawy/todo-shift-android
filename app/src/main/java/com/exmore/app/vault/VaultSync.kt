package com.exmore.app.vault

import android.content.Context
import android.util.AtomicFile
import android.util.Base64
import com.exmore.app.backup.EncryptedBackup
import com.exmore.app.backup.Neo4BackupFormat
import com.exmore.app.cloud.DriveFiles
import com.exmore.app.cloud.GoogleAccountStore
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
import java.util.UUID

/** Whole-vault ciphertext revisions, isolated from ordinary planner synchronization.
 *  A different vault or a concurrent revision is never silently overwritten.
 *  Remote history is immutable. No automatic deletion of vault revisions.
 */
internal class VaultSync(private val context:Context) {
    companion object {
        private val monitor=Any()
        private const val MAX_HEADS=4
        private fun prefs(c:Context)=c.getSharedPreferences("exmore_vault_sync_v1",0)
        private fun account(c:Context)=GoogleAccountStore(c).account()?.email
        private fun accountId(c:Context)=account(c)?.let{Neo4BackupFormat.sha256(it.toByteArray())}
        fun enabled(c:Context)=com.exmore.app.BuildConfig.VAULT_PREVIEW_ENABLED&&
            accountId(c)?.let{it==prefs(c).getString("account",null)}==true
        fun setEnabled(c:Context,enabled:Boolean){
            val edit=prefs(c).edit()
            if(enabled){
                check(com.exmore.app.BuildConfig.VAULT_PREVIEW_ENABLED)
                val id=requireNotNull(accountId(c))
                if(!enabled(c))clearLineage(edit,id)
                edit.putString("account",id)
            }else{
                prefs(c).getString("account",null)?.let{clearLineage(edit,it)}
                accountId(c)?.let{clearLineage(edit,it)}
                edit.remove("account")
            }
            check(edit.commit())
        }
        private fun clearLineage(edit:android.content.SharedPreferences.Editor,id:String){
            listOf("base_","digest_","resolved_","resolved_digest_").forEach{edit.remove(it+id)}
        }
        /** Call off the UI thread after disabling sync, before deleting cloud files. */
        fun awaitStopped(c:Context)=synchronized(monitor){check(!enabled(c))}
        fun invalidateLineage(c:Context){
            val edit=prefs(c).edit()
            accountId(c)?.let{clearLineage(edit,it)}
            prefs(c).getString("account",null)?.let{clearLineage(edit,it)}
            check(edit.commit())
        }
        fun lastSuccess(c:Context,vaultId:String?):Long {
            val id=accountId(c)?:return 0
            if(vaultId==null||prefs(c).getString("success_vault_"+id,null)!=vaultId)return 0
            return prefs(c).getLong("success_"+id,0)
        }
        fun historyStatus(c:Context):VaultHistoryBudget.Status?{
            val id=accountId(c)?:return null
            val p=prefs(c)
            val count=p.getInt("history_count_"+id,-1)
            val bytes=p.getLong("history_bytes_"+id,-1)
            return if(count>=0&&bytes>=0)VaultHistoryBudget.Status(count,bytes)else null
        }
        private fun hash(b:ByteArray)=Neo4BackupFormat.sha256(b)
    }
    enum class Outcome { OFF, CURRENT, UPLOADED, REVIEW, RESTORE_STAGED, NO_VAULT }
    data class Revision(val id:String,val parents:Set<String>,val bytes:ByteArray,val time:Long){
        val digest get()=hash(bytes)
        override fun toString()="VaultRevision(redacted)"
    }
    data class Review(val expected:String,val heads:List<Revision>,val account:String,val base:Revision?=null){
        override fun toString()="VaultReview(redacted)"
    }
    private val store=VaultStore(context)
    private fun accountKey()=requireNotNull(accountId(context))
    private fun p()=prefs(context)
    private fun path(account:String)=AtomicFile(File(context.noBackupFilesDir,"vault-sync-review-$account.json"))
    private fun b64(b:ByteArray)=Base64.encodeToString(b,Base64.NO_WRAP)
    private fun decode(s:String)=Base64.decode(s,Base64.NO_WRAP)
    private fun json(r:Revision)=JSONObject().put("v",1).put("id",r.id).put("parents",JSONArray(r.parents.sorted()))
        .put("portable",b64(r.bytes)).put("createdAt",r.time)
    private fun parse(j:JSONObject):Revision{
        require(j.getInt("v")==1)
        val id=j.getString("id");require(id.matches(Regex("[a-f0-9-]{36}")))
        val a=j.getJSONArray("parents");require(a.length()<=MAX_HEADS)
        val parents=(0 until a.length()).map{a.getString(it)}.toSet()
        require(parents.size==a.length()&&id !in parents&&parents.all{it.matches(Regex("[a-f0-9-]{36}"))})
        val bytes=decode(j.getString("portable"));VaultBackupBridge.validatePortable(bytes)
        return Revision(id,parents,bytes,j.getLong("createdAt"))
    }
    private fun heads(all:List<Revision>):List<Revision>{
        val ids=VaultSyncPolicy.heads(all.map{VaultSyncPolicy.Node(it.id,it.parents)})
        return all.filter{it.id in ids}.sortedByDescending{it.time}.also{require(it.size<=MAX_HEADS)}
    }
    private fun current(account:String,session:String,mayContinue:()->Boolean):Boolean=
        enabled(context)&&accountId(context)==account&&GoogleAccountStore(context).session()==session&&mayContinue()
    private fun loadReview(account:String):Review?{
        val f=path(account)
        if(!f.baseFile.exists()&&!File(f.baseFile.path+".bak").exists())return null
        val raw=f.openRead().use{it.readBytes()}
        require(raw.size<=64*1024*1024)
        val j=JSONObject(String(raw,Charsets.UTF_8));require(j.getString("account")==account)
        val a=j.getJSONArray("heads");require(a.length() in 1..MAX_HEADS)
        return Review(j.getString("expected"),List(a.length()){parse(a.getJSONObject(it))},account,j.optJSONObject("base")?.let(::parse))
    }
    fun review():Review?=synchronized(monitor){if(!enabled(context))null else loadReview(accountKey())}
    private fun stageReview(account:String,digest:String,heads:List<Revision>,base:Revision?=null){
        val j=JSONObject().put("account",account).put("expected",digest).put("heads",JSONArray().apply{heads.forEach{put(json(it))}})
        base?.let{j.put("base",json(it))}
        val raw=j.toString().toByteArray(Charsets.UTF_8);require(raw.size<=64*1024*1024)
        val f=path(account);val out=f.startWrite()
        try{out.write(raw);f.finishWrite(out)}catch(e:Exception){f.failWrite(out);throw e}
    }
    private fun rememberHistory(account:String,status:VaultHistoryBudget.Status){
        // Local informational metadata only; never a basis for deleting files.
        p().edit().putInt("history_count_"+account,status.count).putLong("history_bytes_"+account,status.bytes).apply()
    }
    private fun baseline(account:String)=p().getString("base_"+account,null)
    private fun baselineDigest(account:String)=p().getString("digest_"+account,null)
    private fun mark(account:String,base:String,digest:String,vaultId:String){
        check(p().edit().putString("base_"+account,base).putString("digest_"+account,digest)
            .remove("resolved_"+account).remove("resolved_digest_"+account)
            .putString("success_vault_"+account,vaultId).putLong("success_"+account,System.currentTimeMillis()).commit())
        path(account).delete()
    }
    private fun resolvedHeads(account:String)=p().getString("resolved_"+account,null)?.let{raw->
        val a=JSONArray(raw);(0 until a.length()).map{a.getString(it)}.toSet()
    }
    fun run(drive:DriveFiles,password:CharArray,mayContinue:()->Boolean):Outcome=synchronized(monitor){
        if(!enabled(context))return@synchronized Outcome.OFF
        val account=accountKey();val session=requireNotNull(GoogleAccountStore(context).session())
        fun checkCurrent(){check(current(account,session,mayContinue))}
        checkCurrent()
        val entries=drive.listVaultSync()
        checkCurrent()
        val history=VaultHistoryBudget.inspect(entries.map{it.size})
        rememberHistory(account,history)
        require(history.readable){"Vault history requires review; no revision deleted"}
        val all=mutableListOf<Revision>()
        // Bound both total downloaded bytes and individual files, not just revision count.
        var downloaded=0L
        for(entry in entries){
            checkCurrent();require(entry.size in 1..VaultHistoryBudget.MAX_REVISION_BYTES)
            downloaded+=entry.size;require(downloaded<=VaultHistoryBudget.MAX_BYTES){"Vault history exceeds review limit"}
            val file=File(context.cacheDir,"vault-sync-in-${UUID.randomUUID()}.bin")
            try{
                drive.download(entry,file)
                val plain=EncryptedBackup.decrypt(file.readBytes(),password)
                try{all.add(parse(JSONObject(String(plain,Charsets.UTF_8))))}finally{plain.fill(0)}
            }finally{file.delete()}
        }
        val heads=heads(all);val headIds=heads.map{it.id}.toSet()
        checkCurrent()
        if(!store.exists()){
            if(heads.isEmpty())return@synchronized Outcome.NO_VAULT
            // Empty-device import is still gated by the independent recovery key.
            if(heads.size!=1){stageReview(account,"empty",heads);return@synchronized Outcome.REVIEW}
            VaultBackupBridge.stage(context,heads.single().bytes)
            return@synchronized Outcome.RESTORE_STAGED
        }
        val local=store.portableCiphertext();VaultBackupBridge.validatePortable(local)
        val digest=hash(local)
        val matching=heads.singleOrNull()?.takeIf{it.digest==digest}
        if(matching!=null){checkCurrent();mark(account,matching.id,digest,VaultSecurityHistory.receipt(local));return@synchronized Outcome.CURRENT}
        val action=VaultSyncPolicy.decide(digest,heads.associate{it.id to it.digest},baseline(account),baselineDigest(account),
            resolvedHeads(account),p().getString("resolved_digest_"+account,null))
        if(action!=VaultSyncPolicy.Action.PUBLISH){
            val remote=heads.singleOrNull()
            val common=all.firstOrNull{it.id==baseline(account)&&it.digest==baselineDigest(account)}?.takeIf{ancestor->
                remote!=null&&VaultSyncPolicy.isAncestor(all.map{VaultSyncPolicy.Node(it.id,it.parents)},ancestor.id,remote.id)
            }
            checkCurrent();stageReview(account,digest,heads,common)
            return@synchronized Outcome.REVIEW
        }
        require(entries.size<VaultHistoryBudget.MAX_COUNT){"Vault history limit; no revision deleted"}
        checkCurrent()
        require(hash(store.portableCiphertext())==digest){"Vault changed during sync"}
        val revision=Revision(UUID.randomUUID().toString(),headIds,local,System.currentTimeMillis())
        val plain=json(revision).toString().toByteArray(Charsets.UTF_8)
        val envelope=try{EncryptedBackup.encrypt(plain,password)}finally{plain.fill(0)}
        val file=File(context.cacheDir,"ExMore-vault-sync-${UUID.randomUUID()}.tdsb")
        try{
            require(history.canAppend(envelope.size.toLong())){"Next revision exceeds safe history budget; no upload or deletion"}
            file.writeBytes(envelope)
            checkCurrent();drive.uploadVaultSync(file);checkCurrent()
            rememberHistory(account,VaultHistoryBudget.Status(history.count+1,history.bytes+envelope.size))
            mark(account,revision.id,digest,VaultSecurityHistory.receipt(local))
            Outcome.UPLOADED
        }finally{file.delete();envelope.fill(0)}
    }
    private fun sameReview(a:Review,b:Review):Boolean =
        a.account==b.account&&a.expected==b.expected&&
        a.heads.map{it.id to it.digest}.toSet()==b.heads.map{it.id to it.digest}.toSet()&&
        a.base?.let{it.id to it.digest}==b.base?.let{it.id to it.digest}
    private fun currentReview(review:Review):Review{
        check(enabled(context)&&accountKey()==review.account&&store.exists())
        val current=requireNotNull(loadReview(review.account))
        require(sameReview(current,review)){"Review changed"}
        require(hash(store.portableCiphertext())==current.expected){"Vault changed; sync again"}
        return current
    }
    private fun mergePlan(current:Review,key:ByteArray):VaultRecordMerge.Plan{
        val common=requireNotNull(current.base){"No verified common ancestor"}
        val remote=current.heads.single()
        require(common.id==baseline(current.account)&&common.digest==baselineDigest(current.account)){"Baseline changed"}
        val local=store.portableCiphertext()
        require(hash(local)==current.expected)
        return VaultRecordMerge.plan(
            store.authenticatedRecords(common.bytes,key),
            store.authenticatedRecords(local,key),
            store.authenticatedRecords(remote.bytes,key))
    }
    fun planRecords(review:Review,key:ByteArray):VaultRecordMerge.Plan=synchronized(monitor){
        mergePlan(currentReview(review),key)
    }
    fun resolveRecords(review:Review,choices:Map<String,VaultRecordMerge.Choice>,key:ByteArray,mayCommit:()->Boolean)=synchronized(monitor){
        val current=currentReview(review)
        val session=requireNotNull(GoogleAccountStore(context).session())
        val merged=mergePlan(current,key).finish(choices)
        check(this.current(current.account,session,mayCommit))
        // All record bodies were authenticated; preserve the previous ciphertext before replacing it.
        val digest=store.replaceMergedRecords(merged,key,current.expected)
        check(this.current(current.account,session){true})
        check(p().edit().putString("resolved_"+review.account,JSONArray(current.heads.map{it.id}.sorted()).toString())
            .putString("resolved_digest_"+review.account,digest).commit())
        path(review.account).delete()
    }
    /** An authenticated user chooses a whole snapshot; the previous local ciphertext is retained.
     *  Next sync publishes a successor only if the reviewed remote heads remain unchanged.
     */
    fun resolve(review:Review,selectedId:String?,key:ByteArray,mayCommit:()->Boolean)=synchronized(monitor){
        check(enabled(context)&&accountKey()==review.account&&store.exists())
        val current=currentReview(review)
        store.verifyKey(key)
        check(mayCommit())
        if(selectedId!=null){
            val selected=current.heads.single{it.id==selectedId}
            store.replacePortable(selected.bytes,key,current.expected)
        }
        val digest=hash(store.portableCiphertext())
        check(p().edit().putString("resolved_"+review.account,JSONArray(current.heads.map{it.id}.sorted()).toString())
            .putString("resolved_digest_"+review.account,digest).commit())
        path(review.account).delete()
    }
    fun stageEmpty(review:Review,selectedId:String)=synchronized(monitor){
        check(enabled(context)&&accountKey()==review.account&&!store.exists())
        val current=requireNotNull(loadReview(review.account))
        require(current.expected=="empty"&&current.heads.map{it.id to it.digest}.toSet()==review.heads.map{it.id to it.digest}.toSet())
        VaultBackupBridge.stage(context,current.heads.single{it.id==selectedId}.bytes)
        // Keep the original remote history; importing does not resolve it.
        path(review.account).delete()
    }
}

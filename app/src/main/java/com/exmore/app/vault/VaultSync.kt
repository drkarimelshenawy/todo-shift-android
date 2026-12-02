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
        private const val MAX_HISTORY=200
        private const val MAX_HEADS=4
        private fun prefs(c:Context)=c.getSharedPreferences("exmore_vault_sync_v1",0)
        private fun account(c:Context)=GoogleAccountStore(c).account()?.email
        private fun accountId(c:Context)=account(c)?.let{Neo4BackupFormat.sha256(it.toByteArray())}
        fun enabled(c:Context)=com.exmore.app.BuildConfig.VAULT_PREVIEW_ENABLED&&
            accountId(c)?.let{it==prefs(c).getString("account",null)}==true
        fun setEnabled(c:Context,enabled:Boolean){
            val edit=prefs(c).edit()
            if(enabled){check(com.exmore.app.BuildConfig.VAULT_PREVIEW_ENABLED);edit.putString("account",requireNotNull(accountId(c)))}
            else edit.remove("account")
            check(edit.commit())
        }
        fun lastSuccess(c:Context):Long {
            val id=accountId(c)?:return 0
            return prefs(c).getLong("success_"+id,0)
        }
        private fun hash(b:ByteArray)=Neo4BackupFormat.sha256(b)
    }
    enum class Outcome { OFF, CURRENT, UPLOADED, REVIEW, RESTORE_STAGED, NO_VAULT }
    data class Revision(val id:String,val parents:Set<String>,val bytes:ByteArray,val time:Long){
        val digest get()=hash(bytes)
        override fun toString()="VaultRevision(redacted)"
    }
    data class Review(val expected:String,val heads:List<Revision>,val account:String){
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
        require(all.map{it.id}.distinct().size==all.size)
        val known=all.associateBy{it.id}
        all.forEach{r->require(r.parents.all{it in known}){"Incomplete vault history"}}
        // Reject cycles before considering any remote revision eligible.
        val visited=mutableSetOf<String>();val active=mutableSetOf<String>()
        fun visit(id:String){
            if(id in visited)return
            require(active.add(id)){"Cyclic vault history"}
            known.getValue(id).parents.forEach(::visit)
            active.remove(id);visited.add(id)
        }
        all.forEach{visit(it.id)}
        val parents=all.flatMap{it.parents}.toSet()
        return all.filter{it.id !in parents}.sortedByDescending{it.time}.also{require(it.size<=MAX_HEADS)}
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
        return Review(j.getString("expected"),List(a.length()){parse(a.getJSONObject(it))},account)
    }
    fun review():Review?=synchronized(monitor){if(!enabled(context))null else loadReview(accountKey())}
    private fun stageReview(account:String,digest:String,heads:List<Revision>){
        val j=JSONObject().put("account",account).put("expected",digest).put("heads",JSONArray().apply{heads.forEach{put(json(it))}})
        val raw=j.toString().toByteArray(Charsets.UTF_8);require(raw.size<=64*1024*1024)
        val f=path(account);val out=f.startWrite()
        try{out.write(raw);f.finishWrite(out)}catch(e:Exception){f.failWrite(out);throw e}
    }
    private fun baseline(account:String)=p().getString("base_"+account,null)
    private fun baselineDigest(account:String)=p().getString("digest_"+account,null)
    private fun mark(account:String,base:String,digest:String){
        check(p().edit().putString("base_"+account,base).putString("digest_"+account,digest)
            .remove("resolved_"+account).remove("resolved_digest_"+account)
            .putLong("success_"+account,System.currentTimeMillis()).commit())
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
        val entries=drive.listVaultSync();require(entries.size<=MAX_HISTORY){"Vault history requires review"}
        val all=mutableListOf<Revision>()
        // Bound both total downloaded bytes and individual files, not just revision count.
        var downloaded=0L
        for(entry in entries){
            checkCurrent();require(entry.size in 1..24L*1024*1024)
            downloaded+=entry.size;require(downloaded<=64L*1024*1024){"Vault history exceeds review limit"}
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
        if(matching!=null){checkCurrent();mark(account,matching.id,digest);return@synchronized Outcome.CURRENT}
        val resolved=resolvedHeads(account)==headIds&&p().getString("resolved_digest_"+account,null)==digest
        val safeUpload=heads.isEmpty()||resolved||(heads.size==1&&baseline(account)==heads.single().id&&baselineDigest(account)!=null)
        if(!safeUpload){
            checkCurrent();stageReview(account,digest,heads)
            return@synchronized Outcome.REVIEW
        }
        require(entries.size<MAX_HISTORY){"Vault history limit; no revision deleted"}
        checkCurrent()
        require(hash(store.portableCiphertext())==digest){"Vault changed during sync"}
        val revision=Revision(UUID.randomUUID().toString(),headIds,local,System.currentTimeMillis())
        val plain=json(revision).toString().toByteArray(Charsets.UTF_8)
        val envelope=try{EncryptedBackup.encrypt(plain,password)}finally{plain.fill(0)}
        val file=File(context.cacheDir,"ExMore-vault-sync-${UUID.randomUUID()}.tdsb")
        try{
            file.writeBytes(envelope)
            checkCurrent();drive.uploadVaultSync(file);checkCurrent()
            mark(account,revision.id,digest)
            Outcome.UPLOADED
        }finally{file.delete();envelope.fill(0)}
    }
    /** An authenticated user chooses a whole snapshot; the previous local ciphertext is retained.
     *  Next sync publishes a successor only if the reviewed remote heads remain unchanged.
     */
    fun resolve(review:Review,selectedId:String?,key:ByteArray)=synchronized(monitor){
        check(enabled(context)&&accountKey()==review.account&&store.exists())
        val current=requireNotNull(loadReview(review.account))
        require(current.expected==review.expected&&current.heads.map{it.id to it.digest}.toSet()==review.heads.map{it.id to it.digest}.toSet())
        val local=store.portableCiphertext()
        require(hash(local)==current.expected){"Vault changed; sync again"}
        store.verifyKey(key)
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

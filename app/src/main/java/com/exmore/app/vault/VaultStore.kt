package com.exmore.app.vault

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/** Ciphertext-only private file. Portable export excludes the device-bound credential wrap. */
internal class VaultStore(context: Context) {
    private val app = context.applicationContext
    private val file = AtomicFile(File(app.noBackupFilesDir, "exmore-vault-v1.json"))
    private val prefs = app.getSharedPreferences("exmore_vault_attempts_v1",Context.MODE_PRIVATE)
    companion object {
        private val monitor = Any()
        private const val ALIAS = "exmore-vault-credential-hmac-v1"
        private const val MAX = 16 * 1024 * 1024
        internal const val MAX_RECORD_BYTES = MAX / 2
    }
    fun exists() = file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()
    private fun b64(b: ByteArray) = Base64.encodeToString(b,Base64.NO_WRAP)
    private fun bytes(j: JSONObject,k: String) = Base64.decode(j.getString(k),Base64.NO_WRAP)
    private fun read(): JSONObject {
        val data=file.openRead().use { input ->
            val out=java.io.ByteArrayOutputStream()
            val buffer=ByteArray(65536)
            while(true){
                val n=input.read(buffer)
                if(n<0)break
                require(out.size()+n<=MAX){"Vault exceeds supported size"}
                out.write(buffer,0,n)
            }
            out.toByteArray()
        }
        require(data.size in 1..MAX)
        return JSONObject(String(data,Charsets.UTF_8)).also { require(it.getInt("v")==1) }
    }
    private fun write(j: JSONObject) {
        val data=j.toString().toByteArray(Charsets.UTF_8)
        require(data.size<=MAX)
        val out=file.startWrite()
        try { out.write(data);file.finishWrite(out) }
        catch(e: Exception) {file.failWrite(out);throw e}
    }
    /** Authenticate and verify the exact committed envelope; restore the old ciphertext on failure. */
    private fun writeChecked(old:JSONObject,next:JSONObject,key:ByteArray){
        verify(next,key)
        try{
            write(next)
            val actual=read()
            require(actual.toString()==next.toString()){"Vault write verification failed"}
            verify(actual,key)
        }catch(e:Exception){
            runCatching{write(old);verify(read(),key)}.onFailure{e.addSuppressed(it)}
            throw e
        }
    }
    private fun pepper(create: Boolean): SecretKey {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS,null) as? SecretKey)?.let { return it }
        check(create) { "Device credential key unavailable; use recovery" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256,"AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY).setDigests(KeyProperties.DIGEST_SHA256).build())
        }.generateKey()
    }
    private fun localKey(secret: CharArray,salt: ByteArray,create: Boolean): ByteArray {
        val derived=VaultCrypto.derive(secret,salt)
        return try { Mac.getInstance("HmacSHA256").apply { init(pepper(create)) }.doFinal(derived) }
        finally { derived.fill(0) }
    }
    fun credential(): VaultCredential = synchronized(monitor) { VaultCredential.valueOf(read().getString("kind")) }
    fun retrySeconds(): Long {
        val now=android.os.SystemClock.elapsedRealtime()
        val stamp=prefs.getLong("attemptElapsed",-1)
        val monotonic=if(stamp>=0 && now>=stamp) prefs.getLong("elapsedUntil",0)-now else 0
        return (maxOf(monotonic,prefs.getLong("until",0)-System.currentTimeMillis(),0).coerceAtMost(300_000)+999)/1000
    }
    private fun failure() {
        val count=(prefs.getInt("count",0)+1).coerceAtMost(30)
        val delay=if(count<3) 0L else (1000L shl (count-3).coerceAtMost(8)).coerceAtMost(300_000)
        val now=android.os.SystemClock.elapsedRealtime()
        check(prefs.edit().putInt("count",count).putLong("until",System.currentTimeMillis()+delay)
            .putLong("attemptElapsed",now).putLong("elapsedUntil",now+delay).commit())
    }
    private fun success() { check(prefs.edit().clear().commit()) }
    private fun localWrap(j:JSONObject,key:ByteArray,kind:VaultCredential,secret:CharArray,create:Boolean) {
        require(kind.valid(secret))
        val salt=VaultCrypto.randomBytes(16)
        val wrap=localKey(secret,salt,create)
        try { j.put("kind",kind.name).put("salt",b64(salt)).put("local",b64(VaultCrypto.seal(wrap,key,"exmore-vault-local-v1:"+kind.name))) }
        finally { wrap.fill(0) }
    }
    fun create(kind: VaultCredential, secret: CharArray, recovery: String, confirmedRecovery:String): ByteArray = synchronized(monitor) {
        check(!exists())
        VaultSync.invalidateLineage(app)
        require(VaultCrypto.recoveryMatches(recovery,confirmedRecovery)){"Recovery confirmation does not match"}
        val key=VaultCrypto.randomBytes(32)
        val recoveryBytes=VaultCrypto.decodeRecovery(recovery)
        try {
            val j=JSONObject().put("v",1)
            localWrap(j,key,kind,secret,true)
            j.put("recovery",b64(VaultCrypto.seal(recoveryBytes,key,"exmore-vault-recovery-v1")))
            j.put("payload",b64(VaultCrypto.seal(key,"[]".toByteArray(),"exmore-vault-records-v1")))
            VaultCrypto.verifyRecovery(confirmedRecovery,bytes(j,"recovery"),bytes(j,"payload"),key)
            write(j)
            verify(read(),key)
            // A historical receipt is not part of the vault commit; never misreport a durable creation as failed.
            runCatching {VaultSecurityHistory.recordRecovery(app,com.exmore.app.backup.Neo4BackupFormat.sha256(bytes(j,"recovery")))}
            success();key
        } catch(e: Exception) {key.fill(0);throw e}
        finally { recoveryBytes.fill(0) }
    }
    fun unlock(secret: CharArray): ByteArray = synchronized(monitor) {
        check(retrySeconds()==0L) { "Try again later" }
        val j=read();val kind=VaultCredential.valueOf(j.getString("kind"))
        try {
            require(kind.valid(secret))
            val wrap=localKey(secret,bytes(j,"salt"),false)
            try {
                val key=VaultCrypto.open(wrap,bytes(j,"local"),"exmore-vault-local-v1:"+kind.name)
                try { verify(j,key);success();key } catch(e:Exception){key.fill(0);throw e}
            } finally {wrap.fill(0)}
        } catch(e:Exception) {failure();throw e}
    }
    fun recover(recovery: String,kind: VaultCredential,secret: CharArray): ByteArray = synchronized(monitor) {
        check(retrySeconds()==0L) { "Try again later" }
        require(kind.valid(secret))
        val j=read()
        val recoveryBytes=try { VaultCrypto.decodeRecovery(recovery) } catch(e:Exception){failure();throw e}
        try {
            val key=try { VaultCrypto.open(recoveryBytes,bytes(j,"recovery"),"exmore-vault-recovery-v1") }
                catch(e:Exception){failure();throw e}
            try {
                verify(j,key)
                val next=JSONObject(j.toString())
                localWrap(next,key,kind,secret,true)
                writeChecked(j,next,key);success();key
            }
            catch(e:Exception){key.fill(0);throw e}
        } finally {recoveryBytes.fill(0)}
    }
    private fun verify(j:JSONObject,key:ByteArray) {
        VaultCrypto.open(key,bytes(j,"payload"),"exmore-vault-records-v1").fill(0)
    }
    fun verifyKey(key:ByteArray)=synchronized(monitor){verify(read(),key)}
    data class SecurityStatus(val credential:VaultCredential,val vaultId:String,val recordCount:Int,val attachmentCount:Int,val attachmentBytes:Long,val encryptedBytes:Long)
    fun securityStatus(key:ByteArray):SecurityStatus=synchronized(monitor){
        val j=read()
        val plain=VaultCrypto.open(key,bytes(j,"payload"),"exmore-vault-records-v1")
        try{
            val records=org.json.JSONArray(String(plain,Charsets.UTF_8))
            var count=0;var size=0L
            for(i in 0 until records.length()){
                val attachments=records.getJSONObject(i).optJSONArray("attachments")?:continue
                for(k in 0 until attachments.length()){
                    val attachment=attachments.getJSONObject(k)
                    val decoded=VaultAttachment.decode(attachment)
                    try{count++;size+=decoded.size}finally{decoded.fill(0)}
                }
            }
            SecurityStatus(VaultCredential.valueOf(j.getString("kind")),
                com.exmore.app.backup.Neo4BackupFormat.sha256(bytes(j,"recovery")),records.length(),count,size,file.baseFile.length())
        }finally{plain.fill(0)}
    }
    /** Does not change credentials, ciphertext, or the normal unlock attempt counter. */
    fun testRecovery(recovery:String,key:ByteArray):Long=synchronized(monitor){
        val j=read()
        val stable=key.copyOf()
        try {
            VaultCrypto.verifyRecovery(recovery,bytes(j,"recovery"),bytes(j,"payload"),stable)
            VaultSecurityHistory.recordRecovery(app,com.exmore.app.backup.Neo4BackupFormat.sha256(bytes(j,"recovery")))
        } finally {stable.fill(0)}
    }
    fun changeCredential(key:ByteArray,kind:VaultCredential,secret:CharArray)=synchronized(monitor){
        val stable=key.copyOf()
        try {
            val j=read();verify(j,stable)
            val next=JSONObject(j.toString());localWrap(next,stable,kind,secret,true)
            writeChecked(j,next,stable);success()
        }
        finally{stable.fill(0)}
    }
    data class Snapshot(val records:String,val revision:String){
        override fun toString()="VaultSnapshot(redacted)"
    }
    private fun revision(j:JSONObject)=com.exmore.app.backup.Neo4BackupFormat.sha256(bytes(j,"payload"))
    fun readSnapshot(key:ByteArray):Snapshot=synchronized(monitor){
        val stable=key.copyOf()
        try{
            val j=read()
            val plain=VaultCrypto.open(stable,bytes(j,"payload"),"exmore-vault-records-v1")
            try{Snapshot(String(plain,Charsets.UTF_8),revision(j))}finally{plain.fill(0)}
        }finally{stable.fill(0)}
    }
    fun saveRecords(key: ByteArray, records: String, expectedRevision:String):String = synchronized(monitor) {
        val stable=key.copyOf()
        val plain=records.toByteArray(Charsets.UTF_8)
        try {
            val j=read();verify(j,stable)
            check(revision(j)==expectedRevision){"Vault changed; reopen before saving"}
            require(plain.size<=MAX_RECORD_BYTES)
            val next=JSONObject(j.toString()).put("payload",b64(VaultCrypto.seal(stable,plain,"exmore-vault-records-v1")))
            writeChecked(j,next,stable);revision(next)
        }
        finally {plain.fill(0);stable.fill(0)}
    }
    fun portableCiphertext(): ByteArray = synchronized(monitor) {
        val j=read()
        JSONObject().put("v",1).put("recovery",j.getString("recovery")).put("payload",j.getString("payload")).toString().toByteArray(Charsets.UTF_8)
    }
    private fun retainCiphertext(data:ByteArray,prefix:String):File {
        val target=File(app.noBackupFilesDir,"$prefix-${java.util.UUID.randomUUID()}.vault")
        val safe=AtomicFile(target);val out=safe.startWrite()
        try{out.write(data);safe.finishWrite(out)}catch(e:Exception){safe.failWrite(out);throw e}
        require(safe.openRead().use{it.readBytes()}.contentEquals(data))
        return target
    }
    /** Called only after explicit reset confirmation and OS device-credential confirmation. */
    fun resetAfterDeviceConfirmation(expectedDigest:String)=synchronized(monitor){
        val data=portableCiphertext()
        require(com.exmore.app.backup.Neo4BackupFormat.sha256(data)==expectedDigest)
        retainCiphertext(data,"vault-before-reset")
        // Turn off outgoing sync and backup before removing the local vault.
        VaultSync.setEnabled(app,false)
        VaultBackupBridge.include(app,false)
        VaultPlatformAuth.disableAll(app)
        file.delete();check(!exists())
        success()
    }
    data class SafetyCopy(val name:String,val time:Long,val size:Long)
    fun safetyCopies():List<SafetyCopy> = synchronized(monitor){
        app.noBackupFilesDir.listFiles().orEmpty().filter{it.isFile&&it.name.matches(Regex("vault-before-(sync|reset)-[a-f0-9-]{36}[.]vault"))}
            .map{SafetyCopy(it.name,it.lastModified(),it.length())}.sortedByDescending{it.time}
    }
    fun safetyCiphertext(name:String):ByteArray=synchronized(monitor){
        require(name.matches(Regex("vault-before-(sync|reset)-[a-f0-9-]{36}[.]vault")))
        val f=File(app.noBackupFilesDir,name);require(f.isFile&&f.length() in 1..12L*1024*1024)
        f.readBytes().also(VaultBackupBridge::validatePortable)
    }
    private fun canonicalRecord(value:Any?):String=when(value){
        null,JSONObject.NULL->"null"
        is JSONObject->value.keys().asSequence().toList().sorted().joinToString(",","{","}"){JSONObject.quote(it)+":"+canonicalRecord(value.get(it))}
        is org.json.JSONArray->(0 until value.length()).joinToString(",","[","]"){canonicalRecord(value.get(it))}
        is String->JSONObject.quote(value)
        is Number,is Boolean->value.toString()
        else->error("Unsupported record value")
    }
    /** A same-vault authenticated snapshot, never persisted as plaintext. */
    fun authenticatedRecords(data:ByteArray,key:ByteArray):Map<String,String> = synchronized(monitor){
        VaultBackupBridge.validatePortable(data)
        val local=read()
        verify(local,key)
        val remote=JSONObject(String(data,Charsets.UTF_8))
        require(java.security.MessageDigest.isEqual(bytes(local,"recovery"),bytes(remote,"recovery")))
        val plain=VaultCrypto.open(key,bytes(remote,"payload"),"exmore-vault-records-v1")
        try{
            val array=org.json.JSONArray(String(plain,Charsets.UTF_8))
            require(array.length()<=10000)
            val result=linkedMapOf<String,String>()
            repeat(array.length()){i->
                val record=array.getJSONObject(i);val id=record.getString("id")
                require(id.isNotBlank()&&id.length<=200&&id !in result)
                result[id]=canonicalRecord(record)
            }
            result
        }finally{plain.fill(0)}
    }
    fun replaceMergedRecords(records:Map<String,String>,key:ByteArray,expectedDigest:String):String=synchronized(monitor){
        val old=read()
        val local=portableCiphertext()
        require(com.exmore.app.backup.Neo4BackupFormat.sha256(local)==expectedDigest)
        verify(old,key)
        val array=org.json.JSONArray()
        require(records.size<=10000)
        records.toSortedMap().forEach{(id,value)->
            val record=JSONObject(value);require(record.getString("id")==id)
            array.put(record)
        }
        val plain=array.toString().toByteArray(Charsets.UTF_8)
        try{
            require(plain.size<=MAX_RECORD_BYTES)
            val merged=JSONObject(String(local,Charsets.UTF_8)).put("payload",b64(VaultCrypto.seal(key,plain,"exmore-vault-records-v1")))
                .toString().toByteArray(Charsets.UTF_8)
            replacePortable(merged,key,expectedDigest)
            com.exmore.app.backup.Neo4BackupFormat.sha256(portableCiphertext())
        }finally{plain.fill(0)}
    }
    /** Replace only an authenticated revision from the same vault; keep exact previous portable ciphertext. */
    fun replacePortable(data:ByteArray,key:ByteArray,expectedDigest:String)=synchronized(monitor){
        VaultBackupBridge.validatePortable(data)
        val stable=key.copyOf()
        try{
            val old=read()
            val local=portableCiphertext()
            require(com.exmore.app.backup.Neo4BackupFormat.sha256(local)==expectedDigest)
            verify(old,stable)
            val incoming=JSONObject(String(data,Charsets.UTF_8))
            require(java.security.MessageDigest.isEqual(bytes(old,"recovery"),bytes(incoming,"recovery"))){"Different vault; cannot overwrite"}
            verify(incoming,stable)
            retainCiphertext(local,"vault-before-sync")
            val next=JSONObject(old.toString()).put("payload",incoming.getString("payload"))
            writeChecked(old,next,stable)
        }finally{stable.fill(0)}
    }
    /** Initial restore only; never overwrite an existing vault. Recovery authenticates the payload before write. */
    fun importNew(data:ByteArray,recovery:String,kind:VaultCredential,secret:CharArray): ByteArray = synchronized(monitor) {
        check(!exists());require(data.size in 1..MAX && kind.valid(secret))
        VaultSync.invalidateLineage(app)
        val portable=JSONObject(String(data,Charsets.UTF_8))
        require(portable.getInt("v")==1)
        val recoveryBytes=VaultCrypto.decodeRecovery(recovery)
        try {
            val key=VaultCrypto.open(recoveryBytes,bytes(portable,"recovery"),"exmore-vault-recovery-v1")
            try {
                verify(portable,key)
                val j=JSONObject().put("v",1).put("recovery",portable.getString("recovery")).put("payload",portable.getString("payload"))
                localWrap(j,key,kind,secret,true);write(j);success();key
            } catch(e:Exception){key.fill(0);throw e}
        } finally {recoveryBytes.fill(0)}
    }
}

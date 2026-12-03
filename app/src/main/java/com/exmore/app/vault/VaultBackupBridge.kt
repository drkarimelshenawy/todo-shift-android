package com.exmore.app.vault

import android.content.Context
import android.util.AtomicFile
import android.util.Base64
import java.io.File
import org.json.JSONObject

/** No device credential wrappers are exported. Pending ciphertext is independent of ordinary restores. */
internal object VaultBackupBridge {
    const val SECTION="vault/portable-v1.json"
    private const val MAX=12*1024*1024
    private val monitor=Any()
    private fun prefs(c:Context)=c.getSharedPreferences("exmore_vault_backup_optin",0)
    fun included(c:Context)=com.exmore.app.BuildConfig.VAULT_PREVIEW_ENABLED && prefs(c).getBoolean("include",false)
    fun include(c:Context,v:Boolean){check(prefs(c).edit().putBoolean("include",v).commit())}
    fun exists(c:Context)=VaultStore(c).exists()
    private fun pending(c:Context)=AtomicFile(File(c.noBackupFilesDir,"exmore-vault-pending-v1.json"))
    fun validatePortable(raw:ByteArray) {
        require(raw.size in 1..MAX)
        val j=JSONObject(String(raw,Charsets.UTF_8))
        require(j.getInt("v")==1 && j.keys().asSequence().toSet()==setOf("v","payload","recovery"))
        require(Base64.decode(j.getString("recovery"),Base64.NO_WRAP).size==60)
        require(Base64.decode(j.getString("payload"),Base64.NO_WRAP).size>=28)
    }
    fun export(c:Context):ByteArray? {
        if(!included(c)||!exists(c))return null
        return VaultStore(c).portableCiphertext().also(::validatePortable)
    }
    fun stage(c:Context,raw:ByteArray)=synchronized(monitor) {
        require(com.exmore.app.BuildConfig.VAULT_PREVIEW_ENABLED)
        validatePortable(raw)
        check(!exists(c)) {"Existing vault is protected; use separate export and review"}
        val target=pending(c)
        if(target.baseFile.exists()||File(target.baseFile.path+".bak").exists()){
            check(target.openRead().use{it.readBytes()}.contentEquals(raw)) {"Another vault restore is already pending"}
            return@synchronized
        }
        val out=target.startWrite()
        try{out.write(raw);target.finishWrite(out)}catch(e:Exception){target.failWrite(out);throw e}
    }
    fun hasPending(c:Context)=pending(c).let{it.baseFile.exists()||File(it.baseFile.path+".bak").exists()}
    fun discardPending(c:Context)=synchronized(monitor){pending(c).delete()}
    fun importPending(c:Context,recovery:String,kind:VaultCredential,secret:CharArray):ByteArray=synchronized(monitor){
        val target=pending(c)
        val raw=target.openRead().use{it.readBytes()}
        validatePortable(raw)
        val key=VaultStore(c).importNew(raw,recovery,kind,secret)
        // The vault has been committed atomically and authenticated before clearing staging.
        target.delete()
        key
    }
}

package com.exmore.app.vault

import android.content.Context
import com.exmore.app.backup.Neo4BackupFormat
import android.util.Base64
import org.json.JSONObject

/** Local-only historical receipts. Never stores the recovery key, secret fields, or account email. */
internal object VaultSecurityHistory {
    enum class Destination { LOCAL, DRIVE, STANDALONE }
    private val monitor=Any()
    private fun prefs(c:Context)=c.getSharedPreferences("exmore_vault_security_history_v1",Context.MODE_PRIVATE)
    fun receipt(portable:ByteArray):String {
        VaultBackupBridge.validatePortable(portable)
        return Neo4BackupFormat.sha256(Base64.decode(JSONObject(String(portable,Charsets.UTF_8)).getString("recovery"),Base64.NO_WRAP))
    }
    private fun record(c:Context,id:String,kind:String):Long=synchronized(monitor){
        require(id.matches(Regex("[a-f0-9]{64}")))
        val time=System.currentTimeMillis()
        val p=prefs(c)
        val previous=if(p.getString(kind+"_id",null)==id)p.getLong(kind+"_at",0)else 0
        val confirmed=maxOf(time,previous)
        check(p.edit().putString(kind+"_id",id).putLong(kind+"_at",confirmed).commit())
        confirmed
    }
    private fun read(c:Context,id:String,kind:String):Long=synchronized(monitor){
        val p=prefs(c)
        if(p.getString(kind+"_id",null)==id)p.getLong(kind+"_at",0)else 0
    }
    fun recordRecovery(c:Context,id:String)=record(c,id,"recovery")
    fun recoveryAt(c:Context,id:String)=read(c,id,"recovery")
    /** Only call after the destination has verified the completed ciphertext. */
    fun recordBackup(c:Context,id:String?,destination:Destination){
        if(id==null)return
        // Failure to record display metadata must not turn a verified backup into a failed backup.
        runCatching {record(c,id,destination.name)}
    }
    fun backupAt(c:Context,id:String,destination:Destination)=read(c,id,destination.name)
}

package com.exmore.app.cloud

import android.content.Context
import android.util.AtomicFile
import android.util.Base64
import com.exmore.app.backup.*
import com.exmore.app.v11.V11Storage
import org.json.JSONObject
import org.json.JSONArray
import java.io.*
import java.util.zip.*

/** Immutable encrypted Drive revisions. Existing transactional restore applies a merged plan, never a remote snapshot blindly. */
class PortableSync(private val context: Context) {
    data class Plan internal constructor(val records: Map<String,RecordSync.Record>,val conflicts: Set<String>,
        internal val sections: Map<String,ByteArray>,internal val manifest: JSONObject,internal val expected: String,internal val account: String,
        internal val changed: Boolean,internal val uploadNeeded: Boolean,internal val predecessors: List<DriveFiles.Entry>,internal val baselineHash: String?)
    data class Outcome(val restored: Neo4RestoredState?,val uploaded: Boolean)
    // All instances share the commit lock; stale plans cannot overwrite a newer baseline.
    private companion object { val commitLock=Any() }
    private val backup=Neo4LocalBackup(context)
    private val prefs=context.getSharedPreferences("exmore_sync_identity",0)
    private fun account()=requireNotNull(GoogleAccountStore(context).account()?.email)
    private fun baseline(email: String)=AtomicFile(File(context.noBackupFilesDir,"exmore-sync-"+Neo4BackupFormat.sha256(email.toByteArray())+".bin"))
    private fun device(): String = synchronized(commitLock) { prefs.getString("device",null) ?: java.util.UUID.randomUUID().toString().also {
        check(prefs.edit().putString("device",it).commit())
    } }
    private fun baselineBytes(email: String): ByteArray? = baseline(email).let { file ->
        if(file.baseFile.exists() || File(file.baseFile.path+".bak").exists()) file.openRead().use { it.readBytes() } else null
    }
    private fun baselineHash(bytes: ByteArray?): String? = bytes?.let { Neo4BackupFormat.sha256(it) }
    private fun canonical(v: Any?): String = when(v) {
        null, JSONObject.NULL -> "null"
        is JSONObject -> v.keys().asSequence().toList().sorted().joinToString(",","{","}") { JSONObject.quote(it)+":"+canonical(v.get(it)) }
        is JSONArray -> (0 until v.length()).joinToString(",","[","]") { canonical(v.get(it)) }
        is String -> JSONObject.quote(v)
        else -> v.toString()
    }
    private fun encode(b: ByteArray)=Base64.encodeToString(b,Base64.NO_WRAP)
    private fun decode(s: String)=Base64.decode(s,Base64.NO_WRAP)
    private val financial=setOf("calendars","days","rates","incomeSources","paymentMethods","payments","settlements","monthSnapshots","obligations","obligationPayments")
    private fun records(sections: Map<String,ByteArray>): Map<String,String> {
        val result=linkedMapOf<String,String>()
        val db=JSONObject(String(sections.getValue("data/v11.json")))
        val finance=JSONObject()
        db.keys().forEach { name ->
            val value=db.get(name)
            if(name in financial) finance.put(name,value)
            else if(value is JSONArray) {
                val seen=mutableSetOf<String>()
                for(i in 0 until value.length()) {
                    val item=value.getJSONObject(i); val id=item.getString("id"); require(seen.add(id))
                    result["record/$name/"+java.net.URLEncoder.encode(id,"UTF-8")]=canonical(item)
                }
                result["array/$name"]="[]"
            } else result["field/$name"]=canonical(value)
        }
        sections["data/cashbook.bin"]?.let { finance.put("cashbook",encode(it)) }
        sections["data/legacy.json"]?.let { finance.put("legacy",encode(it)) }
        result["finance"]=canonical(finance)
        sections.filterKeys { it !in setOf("data/v11.json","data/cashbook.bin","data/legacy.json","prefs/todo_shift_cloud_readiness.json") }
            .forEach { (name,value) -> result["section/$name"]=encode(value) }
        return result
    }
    private fun serialize(records: Map<String,RecordSync.Record>): ByteArray {
        val data=JSONObject()
        records.forEach { (key,value) -> data.put(key,JSONObject().put("value",value.value?:JSONObject.NULL).put("revisions",JSONObject(value.revisions))) }
        return JSONObject().put("schemaVersion",1).put("applicationId","com.exmore.app").put("records",data).toString().toByteArray()
    }
    private fun revisionHash(records: Map<String,RecordSync.Record>): String {
        val digest=java.security.MessageDigest.getInstance("SHA-256")
        records.toSortedMap().forEach { (key,record) ->
            val item=JSONObject().put("key",key).put("value",record.value?:JSONObject.NULL).put("revisions",JSONObject(record.revisions))
            digest.update(canonical(item).toByteArray(Charsets.UTF_8));digest.update(0.toByte())
        }
        return digest.digest().joinToString("") {"%02x".format(it)}
    }
    private fun deserialize(raw: ByteArray): Map<String,RecordSync.Record> {
        require(raw.size <= Neo4BackupFormat.MAX_BYTES)
        val json=JSONObject(String(raw)); require(json.getInt("schemaVersion")==1 && json.getString("applicationId")=="com.exmore.app")
        val data=json.getJSONObject("records"); require(data.length()<=100000)
        return data.keys().asSequence().associateWith { name ->
            require(name.length<=1000)
            val r=data.getJSONObject(name); val versions=r.getJSONObject("revisions")
            require(versions.length() in 1..100)
            val revision=versions.keys().asSequence().associateWith { d ->
                require(d.matches(Regex("[A-Za-z0-9_-]{1,128}"))); versions.getLong(d).also { require(it in 1..9007199254740991L) }
            }
            RecordSync.Record(if(r.isNull("value")) null else r.getString("value"),revision)
        }
    }
    private fun unpack(bytes: ByteArray): Map<String,ByteArray> {
        val all=linkedMapOf<String,ByteArray>(); var total=0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while(true) {
                val entry=zip.nextEntry?:break; require(!entry.isDirectory && all.size<70 && entry.name !in all)
                val out=ByteArrayOutputStream(); val b=ByteArray(8192)
                while(true) { val n=zip.read(b); if(n<0) break; total+=n; require(total<=Neo4BackupFormat.MAX_BYTES && out.size()+n<=Neo4BackupFormat.MAX_SECTION); out.write(b,0,n) }
                all[entry.name]=out.toByteArray()
            }
        }
        return all
    }
    fun prepare(drive: SyncTransport,password: CharArray,preferRemote: Boolean?=null): Plan {
        val email=account(); val expected=backup.syncFingerprint()
        val exported=ByteArrayOutputStream()
        backup.exportEncrypted(V11Storage(context).load(),exported,BackupSection.entries.toSet(),password,includeVault=false)
        val raw=EncryptedBackup.decrypt(exported.toByteArray(),password)
        val sections=try { unpack(raw) } finally { raw.fill(0) }
        val baselineSnapshot=synchronized(commitLock) { baselineBytes(email) }
        val previous=baselineSnapshot?.let { bytes ->
            val plain=EncryptedBackup.decrypt(bytes,password)
            try { deserialize(plain) } finally { plain.fill(0) }
        } ?: emptyMap()
        val review=prefs.getBoolean("reviewAfterRestore",false) && previous.isNotEmpty()
        var merged=if(review && preferRemote==true) previous else RecordSync.capture(device(),records(sections.filterKeys { it!="manifest.json" }),previous)
        val conflicts=mutableSetOf<String>()
        if(review) conflicts+="restore-review"
        val copies=drive.listSync(); require(copies.size<=200) { "Sync history requires consolidation" }
        val remoteHashes=mutableSetOf<String>()
        for(entry in copies.sortedBy { it.created }) {
            check(account()==email)
            val file=File(context.cacheDir,"sync-in-${java.util.UUID.randomUUID()}.bin")
            try {
                drive.download(entry,file)
                val plain=EncryptedBackup.decrypt(file.readBytes(),password)
                val remote=try { deserialize(plain) } finally { plain.fill(0) }
                remoteHashes+=revisionHash(remote)
                val outcome=RecordSync.merge(merged,remote,preferRemote)
                conflicts+=outcome.conflicts; merged=outcome.records
            } finally { file.delete() }
        }
        check(account()==email && backup.syncFingerprint()==expected) { "Local data changed; retry sync" }
        // A persisted local merge is not evidence of a completed upload. Retry until a verified remote head contains it.
        return Plan(merged,conflicts,sections,JSONObject(String(sections.getValue("manifest.json"))),expected,email,
            merged!=previous || review,revisionHash(merged) !in remoteHashes,copies,baselineHash(baselineSnapshot))
    }
    private fun archive(plan: Plan): ByteArray {
        val db=JSONObject(); val sections=linkedMapOf<String,ByteArray>()
        // Keep device-specific scheduling settings local.
        plan.sections["prefs/todo_shift_cloud_readiness.json"]?.let { sections["prefs/todo_shift_cloud_readiness.json"]=it }
        val live=plan.records.filterValues { it.value!=null }
        live.forEach { (key,record) ->
            val value=requireNotNull(record.value)
            when {
                key=="finance" -> {
                    val finance=JSONObject(value)
                    financial.forEach { name -> db.put(name,finance.getJSONArray(name)) }
                    if(finance.has("cashbook")) sections["data/cashbook.bin"]=decode(finance.getString("cashbook"))
                    if(finance.has("legacy")) sections["data/legacy.json"]=decode(finance.getString("legacy"))
                }
                key.startsWith("field/") -> db.put(key.removePrefix("field/"),org.json.JSONTokener(value).nextValue())
                key.startsWith("array/") -> db.put(key.removePrefix("array/"),JSONArray())
                key.startsWith("section/") -> sections[key.removePrefix("section/")]=decode(value)
            }
        }
        live.filterKeys { it.startsWith("record/") }.toSortedMap().forEach { (key,record) ->
            val field=key.split('/',limit=3)[1]; db.getJSONArray(field).put(JSONObject(requireNotNull(record.value)))
        }
        sections["data/v11.json"]=db.toString().toByteArray()
        require(sections.size<70 && sections.values.sumOf { it.size.toLong() }<=Neo4BackupFormat.MAX_BYTES)
        val manifest=JSONObject(plan.manifest.toString()).put("createdAt",java.time.Instant.now().toString())
        manifest.put("dataManifest",JSONObject().put("calendars",db.getJSONArray("calendars").length()).put("days",db.getJSONArray("days").length()).put("tasks",db.getJSONArray("tasks").length()).put("payments",db.getJSONArray("payments").length()))
        manifest.put("sections",JSONArray().apply { sections.forEach { (name,data) -> put(JSONObject().put("name",name).put("bytes",data.size).put("sha256",Neo4BackupFormat.sha256(data))) } })
        val out=ByteArrayOutputStream()
        ZipOutputStream(out).use { zip -> (mapOf("manifest.json" to manifest.toString().toByteArray())+sections).forEach { (name,data) -> zip.putNextEntry(ZipEntry(name)); zip.write(data); zip.closeEntry() } }
        return out.toByteArray()
    }
    fun apply(drive: SyncTransport,plan: Plan,password: CharArray,conflictsConfirmed: Boolean,requireBackground: Boolean=false,mayContinue: ()->Boolean = {true}): Outcome = synchronized(commitLock) {
        require(plan.conflicts.isEmpty() || conflictsConfirmed)
        check(baselineHash(baselineBytes(plan.account))==plan.baselineHash) { "Sync baseline changed; prepare again" }
        if(requireBackground) check(!SyncVisibility.foreground)
        check(mayContinue())
        check(account()==plan.account)
        if(!plan.changed && !plan.uploadNeeded) {
            check(mayContinue() && account()==plan.account && backup.syncFingerprint()==plan.expected)
            if(requireBackground) check(!SyncVisibility.foreground)
            prefs.edit().remove("reviewAfterRestore").putLong("lastSuccess",System.currentTimeMillis()).putString("lastAccount",plan.account).apply()
            return@synchronized Outcome(null,true)
        }
        val prepared=if(plan.changed) backup.preview(ByteArrayInputStream(archive(plan))) else null
        val raw=serialize(plan.records)
        val envelope=try { EncryptedBackup.encrypt(raw,password) } finally { raw.fill(0) }
        val restored=synchronized(Neo4DataGate.monitor) {
            check(mayContinue())
            if(requireBackground) check(!SyncVisibility.foreground)
            check(account()==plan.account)
            check(backup.syncFingerprint()==plan.expected) {"Local data or settings changed; retry sync"}
            if(prepared!=null) backup.restore(prepared,prepared.token,BackupSection.entries.toSet(),RestoreMode.REPLACE,syncRestore=true) else null
        }
        val local=baseline(plan.account)
        val output=try {local.startWrite()} catch(_: Exception) {return@synchronized Outcome(restored,false)}
        try { output.write(envelope); local.finishWrite(output) } catch(e: Exception) { local.failWrite(output); return@synchronized Outcome(restored,false) }
        prefs.edit().remove("reviewAfterRestore").apply()
        val file=File(context.cacheDir,"ExMore-sync-${java.util.UUID.randomUUID()}.tdsb")
        val uploaded=try {
            check(mayContinue() && account()==plan.account); file.writeBytes(envelope); drive.uploadSync(file)
            // A verified successor contains the joined revisions and every tombstone. Only its observed predecessors are compacted.
            plan.predecessors.forEach { previous -> runCatching { check(mayContinue() && account()==plan.account); drive.delete(previous) } }
            true
        } catch(e: kotlinx.coroutines.CancellationException) { throw e }
        catch(_: Exception) { false } finally { file.delete() }
        if(uploaded && mayContinue() && account()==plan.account) prefs.edit().putLong("lastSuccess",System.currentTimeMillis()).putString("lastAccount",plan.account).apply()
        return@synchronized Outcome(restored,uploaded)
    }
    fun lastSuccess(): Long = if(prefs.getString("lastAccount",null)==GoogleAccountStore(context).account()?.email) prefs.getLong("lastSuccess",0) else 0
}

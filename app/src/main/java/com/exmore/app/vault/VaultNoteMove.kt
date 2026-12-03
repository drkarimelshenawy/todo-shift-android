package com.exmore.app.vault

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import com.exmore.app.backup.Neo4BackupFormat
import com.exmore.app.backup.Neo4DataGate
import com.exmore.app.backup.Neo4LocalBackup
import com.exmore.app.v11.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** One in-memory authorization ticket; no note plaintext is passed via an Intent or saved state. */
internal object VaultNoteMove {
    const val EXTRA="exmore_vault_move_ticket"
    private data class Ticket(val token:String,val noteId:String,val revision:String,val expires:Long)
    private var ticket:Ticket?=null
    private fun digest(note:DayItemV11)=Neo4BackupFormat.sha256(note.toString().toByteArray(Charsets.UTF_8))
    @Synchronized fun request(note:DayItemV11):String {
        require(note.type==DayItemTypeV11.NOTE&&!note.notePrivate&&!note.noteTrashed)
        return UUID.randomUUID().toString().also{ticket=Ticket(it,note.id,digest(note),SystemClock.elapsedRealtime()+600_000)}
    }
    @Synchronized fun valid(token:String?):Boolean=ticket?.let{it.token==token&&SystemClock.elapsedRealtime()<it.expires}==true
    @Synchronized fun cancel(token:String?){if(ticket?.token==token)ticket=null}
    enum class Result { MOVED, COPIED_SOURCE_RETAINED, MOVED_CLEANUP_REVIEW }
    fun execute(context:Context,token:String,key:ByteArray,mayCommit:()->Boolean):Result=synchronized(Neo4DataGate.monitor){
        val authorization=synchronized(this){require(valid(token));requireNotNull(ticket)}
        val app=context.applicationContext
        val db=V11Storage(app).load()
        val source=requireNotNull(db.dayItems.singleOrNull{it.id==authorization.noteId})
        require(digest(source)==authorization.revision&&source.type==DayItemTypeV11.NOTE&&!source.notePrivate&&!source.noteTrashed)
        require(db.tasks.none{it.linkedNoteId==source.id}){"Unlink tasks first"}
        require(NeoNoteDraftStore(app).read(source.id)==null){"Save or discard the pending draft first"}
        // Preserve raw rich-note format and history. Refuse oversized media instead of silently dropping it.
        val allMedia=NeoAttachmentStore(app).list()
        val media=allMedia.filter{it.owner==source.id}
        require(media.size<=4)
        // Existing cleanup deletes physical files. Never allow a shared or duplicated path
        // to be removed while another record still references it.
        val references=allMedia.groupingBy{it.name}.eachCount()
        require(media.all{references[it.name]==1}){"Shared attachment requires manual review"}
        val attachments=JSONArray()
        for(a in media){
            val file=File(app.filesDir,"attachments/${a.name}")
            require(NeoAttachmentStore.safeName(a.name)&&file.isFile&&file.length() in 1..2L*1024*1024)
            val bytes=file.readBytes()
            try{
                require(bytes.size in 1..2*1024*1024)
                attachments.put(JSONObject().put("id",a.name).put("name",a.name).put("mime",a.mime)
                    .put("size",bytes.size).put("data",Base64.encodeToString(bytes,Base64.NO_WRAP)))
            }finally{bytes.fill(0)}
        }
        val history=JSONArray().apply{NeoNoteHistoryStore(app).revisions(source.id).forEach{r->
            put(JSONObject().put("savedAt",r.savedAt).put("title",r.title).put("details",r.details))
        }}
        val meta=NeoSmartStore(app).snapshot()
        val decorations=JSONObject()
        listOf("noteColors","noteBorders","notePageBorders","notePresentations","noteFolderAssignments").forEach{name->
            meta.optJSONObject(name)?.opt(source.id)?.let{decorations.put(name,it)}
        }
        val archive=JSONObject().put("originalId",source.id).put("title",source.title).put("date",source.date)
            .put("calendarId",source.calendarId?:JSONObject.NULL).put("createdAt",source.createdAt)
            .put("updatedAt",source.updatedAt).put("documentA4",source.noteDocumentA4)
            .put("tags",source.noteTags).put("details",source.details)
            .put("history",history).put("decorations",decorations)
        val recordId=UUID.nameUUIDFromBytes(("vault-move:"+source.id+":"+authorization.revision).toByteArray()).toString()
        val record=JSONObject().put("id",recordId).put("type",if(source.noteDocumentA4)VaultTemplate.IDENTITY.name else VaultTemplate.NOTE.name)
            .put("title",source.title.ifBlank{"Untitled"}).put("category",if(source.noteDocumentA4)"Documents" else "Notes")
            .put("color",NeoSmartStore(app).noteColor(source.id)).put("icon",if(source.noteDocumentA4)"📄" else "📝")
            .put("fields",JSONArray().put(VaultField.new(VaultFieldType.SECRET,"Content").copy(value=source.details).json()))
            .put("attachments",attachments).put("sourceArchive",archive).put("updated",System.currentTimeMillis())
        val vault=VaultStore(app)
        val snapshot=vault.readSnapshot(key)
        val existing=JSONArray(snapshot.records)
        // A previous interrupted move may have left the same source safely copied.
        val prior=(0 until existing.length()).map(existing::getJSONObject).firstOrNull{it.optString("id")==recordId}
        if(prior==null){
            existing.put(record)
            vault.saveRecords(key,existing.toString(),snapshot.revision)
        }else{
            require(prior.optLong("deleted",0)==0L)
            require(prior.getJSONObject("sourceArchive").toString()==archive.toString())
            require(prior.getJSONArray("attachments").toString()==attachments.toString())
        }
        val verified=JSONArray(vault.readSnapshot(key).records)
        val saved=(0 until verified.length()).map(verified::getJSONObject).single{it.optString("id")==recordId}
        require(saved.getJSONObject("sourceArchive").toString()==archive.toString()&&saved.getJSONArray("attachments").toString()==attachments.toString())
        // Do not remove source if the app crashed, data changed, or the destination could not be read back.
        val next=db.copy(dayItems=db.dayItems.filterNot{it.id==source.id})
        if(!mayCommit()||!valid(token)){cancel(token);return@synchronized Result.COPIED_SOURCE_RETAINED}
        try{Neo4LocalBackup(app).commitDatabase(db,next)}
        catch(_:Exception){cancel(token);return@synchronized Result.COPIED_SOURCE_RETAINED}
        cancel(token)
        var clean=true
        fun cleanup(action:()->Unit){if(runCatching(action).isFailure)clean=false}
        cleanup{NeoSmartStore(app).moveNotesToFolder(listOf(source.id),null)}
        cleanup{NeoSmartStore(app).setNoteFavorites(listOf(source.id),false)}
        cleanup{NeoSmartStore(app).update{json->
            listOf("noteColors","noteBorders","notePageBorders","notePresentations").forEach{json.optJSONObject(it)?.remove(source.id)}
        }}
        cleanup{NeoNoteHistoryStore(app).remove(listOf(source.id))}
        cleanup{NeoNoteDraftStore(app).remove(source.id)}
        cleanup{NeoAttachmentStore(app).purgeOwners(setOf(source.id))
            media.forEach{check(!File(app.filesDir,"attachments/${it.name}").exists())}}
        cleanup{com.exmore.app.reminders.ToDoShiftReminder.cancel(app,source.id)}
        return@synchronized if(clean)Result.MOVED else Result.MOVED_CLEANUP_REVIEW
    }
}

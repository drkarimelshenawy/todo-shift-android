package com.exmore.app.v11

import android.content.Context
import com.exmore.app.backup.Neo4DataGate
import com.exmore.app.data.AppStorage
import java.io.File

/** Local diagnostics only: no migration, recovery, cleanup, writes, telemetry or vault access. */
internal object NeoDataIntegrity {
    data class Report(
        val databaseReadable:Boolean,
        val legacyReadable:Boolean,
        val metadataReadable:Boolean,
        val duplicateIds:Int?,
        val missingLinks:Int?,
        val financialValid:Boolean?,
        val existingHealthIssues:Int?,
        val attachments:NeoIntegrityRules.AttachmentCounts?
    )
    fun inspect(context:Context):Report=synchronized(Neo4DataGate.monitor){
        val app=context.applicationContext
        val db=runCatching{V11Storage(app).load()}.getOrNull()
        val legacy=runCatching{AppStorage(app).load()}.getOrNull()
        val metadata=runCatching{NeoAttachmentStore(app).list()}.getOrNull()
        val files=runCatching{
            val dir=File(app.filesDir,"attachments")
            if(!dir.exists())emptySet()else requireNotNull(dir.listFiles()).filter{it.isFile&&NeoAttachmentStore.safeName(it.name)}.map{it.name}.toSet()
        }.getOrNull()
        val attachmentCounts=if(db!=null&&metadata!=null&&files!=null)
            NeoIntegrityRules.attachments((db.tasks.map{it.id}+db.dayItems.map{it.id}).toSet(),metadata.map{it.owner to it.name},files)
            else null
        val duplicateIds=db?.let{data->
            val groups=listOf(data.calendars.map{it.id},data.days.map{it.id},data.days.flatMap{it.segments}.map{it.id},
                data.tasks.map{it.id},data.dayItems.map{it.id},data.rates.map{it.id},data.payments.map{it.id},
                data.obligations.map{it.id},data.obligationPayments.map{it.id},data.incomeSources.map{it.id})
            groups.sumOf(NeoIntegrityRules::duplicates)
        }
        val missingLinks=db?.let{data->
            val calendars=data.calendars.map{it.id}.toSet()
            val shifts=data.days.flatMap{it.segments}.map{it.id}.toSet()
            val notes=data.dayItems.filter{it.type==DayItemTypeV11.NOTE}.map{it.id}.toSet()
            val obligations=data.obligations.map{it.id}.toSet()
            val places=legacy?.workplaces?.map{it.id}?.toSet()
            NeoIntegrityRules.missingReferences(data.days.map{it.calendarId}+data.dayItems.mapNotNull{it.calendarId}+data.tasks.mapNotNull{it.calendarId},calendars)+
                NeoIntegrityRules.missingReferences(data.tasks.mapNotNull{it.linkedNoteId},notes)+
                NeoIntegrityRules.missingReferences(data.tasks.mapNotNull{it.linkedShiftId},shifts)+
                NeoIntegrityRules.missingReferences(data.obligationPayments.map{it.obligationId},obligations)+
                (places?.let{NeoIntegrityRules.missingReferences(data.tasks.mapNotNull{it.workplaceId}+data.days.flatMap{it.segments}.mapNotNull{it.workplaceId},it)}?:0)
        }
        Report(db!=null,legacy!=null,metadata!=null,duplicateIds,missingLinks,
            db?.let{runCatching{FinancialDataValidation.validate(it)}.isSuccess},
            db?.let{runCatching{ModernOperations.health(it).size}.getOrNull()},attachmentCounts)
    }
}

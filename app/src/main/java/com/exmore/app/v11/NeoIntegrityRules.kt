package com.exmore.app.v11

/** Read-only counts; never returns record contents or identifiers. */
internal object NeoIntegrityRules {
    fun duplicates(ids:List<String>):Int=ids.size-ids.distinct().size
    fun missingReferences(references:List<String>,targets:Set<String>):Int=references.count{it !in targets}
    data class AttachmentCounts(val missing:Int,val orphanedOwners:Int,val detached:Int,val duplicates:Int)
    fun attachments(owners:Set<String>,metadata:List<Pair<String,String>>,files:Set<String>):AttachmentCounts{
        val names=metadata.map{it.second}
        return AttachmentCounts(missingReferences(names,files),metadata.count{it.first !in owners},
            (files-names.toSet()).size,duplicates(names))
    }
}

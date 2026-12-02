package com.exmore.app.vault

/** A preflight limit, not a deletion policy. Never upload a revision that cannot be read next time. */
internal object VaultHistoryBudget {
    const val MAX_COUNT=200
    const val MAX_BYTES=64L*1024*1024
    const val MAX_REVISION_BYTES=24L*1024*1024
    data class Status(val count:Int,val bytes:Long){
        val nearLimit:Boolean get()=count>=MAX_COUNT*4/5||bytes>=MAX_BYTES*4/5
        val readable:Boolean get()=count in 0..MAX_COUNT&&bytes in 0..MAX_BYTES
        fun canAppend(size:Long):Boolean=readable&&count<MAX_COUNT&&size in 1..MAX_REVISION_BYTES&&size<=MAX_BYTES-bytes
    }
    fun inspect(sizes:List<Long>):Status{
        require(sizes.all{it in 1..MAX_REVISION_BYTES})
        return Status(sizes.size,sizes.fold(0L){total,size->Math.addExact(total,size)})
    }
}

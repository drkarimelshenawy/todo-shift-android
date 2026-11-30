package com.exmore.app.cloud

/** Storage-independent vector revisions. Null is a durable tombstone, never absence of history. */
object RecordSync {
    data class Record(val value: String?, val revisions: Map<String,Long>)
    data class Merge(val records: Map<String,Record>, val conflicts: Set<String>)
    private fun dominates(a: Map<String,Long>, b: Map<String,Long>): Boolean =
        (a.keys+b.keys).all { (a[it]?:0) >= (b[it]?:0) } && (a.keys+b.keys).any { (a[it]?:0) > (b[it]?:0) }
    private fun joined(a: Map<String,Long>, b: Map<String,Long>) = (a.keys+b.keys).associateWith { maxOf(a[it]?:0,b[it]?:0) }
    fun capture(device: String, live: Map<String,String>, previous: Map<String,Record>): Map<String,Record> {
        require(device.matches(Regex("[A-Za-z0-9_-]{1,128}")))
        return (live.keys+previous.keys).associateWith { key ->
            val old=previous[key]; val value=live[key]
            if(old != null && old.value == value) old
            else Record(value,(old?.revisions.orEmpty()).toMutableMap().apply {
                val next=Math.addExact(get(device)?:0,1); require(next in 1..9007199254740991L); put(device,next)
            })
        }
    }
    fun merge(local: Map<String,Record>, remote: Map<String,Record>, preferRemote: Boolean? = null): Merge {
        val result=linkedMapOf<String,Record>(); val conflicts=mutableSetOf<String>()
        for(key in (local.keys+remote.keys).sorted()) {
            val a=local[key]; val b=remote[key]
            val selected=when {
                a==null -> requireNotNull(b)
                b==null -> a
                a.value==b.value -> Record(a.value,joined(a.revisions,b.revisions))
                dominates(a.revisions,b.revisions) -> a
                dominates(b.revisions,a.revisions) -> b
                else -> {
                    conflicts+=key
                    if(preferRemote==null) a else Record(if(preferRemote) b.value else a.value,joined(a.revisions,b.revisions))
                }
            }
            require(selected.revisions.isNotEmpty() && selected.revisions.size <= 100 && selected.revisions.values.all { it in 1..9007199254740991L })
            result[key]=selected
        }
        return Merge(result,conflicts)
    }
}

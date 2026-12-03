package com.exmore.app.vault

/** Three-way merge of authenticated canonical record bodies.
 * A missing record is a deletion relative to the common ancestor, never an empty body.
 * A delete/edit or edit/edit conflict requires an explicit choice. No clock-based winner.
 */
internal object VaultRecordMerge {
    enum class Choice { LOCAL, REMOTE }
    data class Conflict(val id:String,val local:String?,val remote:String?) {
        override fun toString()="VaultRecordConflict(redacted)"
    }
    data class Plan(val clean:Map<String,String>,val conflicts:List<Conflict>) {
        override fun toString()="VaultRecordMergePlan(redacted)"
        fun finish(choices:Map<String,Choice>):Map<String,String>{
            require(choices.keys==conflicts.map{it.id}.toSet())
            return clean.toMutableMap().apply {
                conflicts.forEach{c->
                    val selected=if(choices.getValue(c.id)==Choice.LOCAL)c.local else c.remote
                    if(selected==null)remove(c.id)else put(c.id,selected)
                }
            }.toSortedMap()
        }
    }
    fun plan(base:Map<String,String>,local:Map<String,String>,remote:Map<String,String>):Plan {
        val clean=linkedMapOf<String,String>()
        val conflicts=mutableListOf<Conflict>()
        (base.keys+local.keys+remote.keys).sorted().forEach{id->
            require(id.isNotBlank())
            val b=base[id];val l=local[id];val r=remote[id]
            val selected=when {
                l==r->l
                l==b->r
                r==b->l
                else->{conflicts.add(Conflict(id,l,r));null}
            }
            if(selected!=null)clean[id]=selected
        }
        return Plan(clean,conflicts)
    }
}

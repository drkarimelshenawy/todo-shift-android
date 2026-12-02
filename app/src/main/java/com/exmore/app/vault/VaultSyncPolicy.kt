package com.exmore.app.vault

/** Pure conservative decisions for immutable ciphertext history; no Android or network dependency. */
internal object VaultSyncPolicy {
    data class Node(val id:String,val parents:Set<String>)
    fun heads(nodes:List<Node>):Set<String>{
        require(nodes.map{it.id}.distinct().size==nodes.size)
        val known=nodes.associateBy{it.id}
        nodes.forEach{n->require(n.parents.all{it in known}){"Incomplete vault history"}}
        val visited=mutableSetOf<String>()
        val active=mutableSetOf<String>()
        fun visit(id:String){
            if(id in visited)return
            require(active.add(id)){"Cyclic vault history"}
            known.getValue(id).parents.forEach(::visit)
            active.remove(id);visited.add(id)
        }
        nodes.forEach{visit(it.id)}
        return known.keys-nodes.flatMap{it.parents}.toSet()
    }
    enum class Action { CURRENT,PUBLISH,REVIEW,STAGE_RESTORE,NO_VAULT }
    fun decide(localDigest:String?,heads:Map<String,String>,baseline:String?,baselineDigest:String?,
        resolvedHeads:Set<String>?,resolvedDigest:String?):Action {
        if(localDigest==null)return when(heads.size){0->Action.NO_VAULT;1->Action.STAGE_RESTORE;else->Action.REVIEW}
        if(heads.size==1&&heads.values.single()==localDigest)return Action.CURRENT
        if(heads.isEmpty())return Action.PUBLISH
        if(resolvedHeads==heads.keys&&resolvedDigest==localDigest)return Action.PUBLISH
        if(heads.size==1&&baseline==heads.keys.single()&&baselineDigest==heads.values.single())return Action.PUBLISH
        return Action.REVIEW
    }
}

package com.exmore.app.vault
import org.junit.Assert.*
import org.junit.Test

class VaultSyncPolicyTest {
    private val p=VaultSyncPolicy
    private fun decision(local:String?,heads:Map<String,String>,base:String?=null,digest:String?=null,
        resolved:Set<String>?=null,chosen:String?=null)=p.decide(local,heads,base,digest,resolved,chosen)
    @Test fun noVaultAndFirstUpload(){
        assertEquals(VaultSyncPolicy.Action.NO_VAULT,decision(null,emptyMap()))
        assertEquals(VaultSyncPolicy.Action.STAGE_RESTORE,decision(null,mapOf("r" to "remote")))
        assertEquals(VaultSyncPolicy.Action.REVIEW,decision(null,mapOf("r" to "a","s" to "b")))
        assertEquals(VaultSyncPolicy.Action.PUBLISH,decision("local",emptyMap()))
    }
    @Test fun safePublishOnlyFromVerifiedBaselineOrReviewedHeads(){
        assertEquals(VaultSyncPolicy.Action.CURRENT,decision("same",mapOf("r" to "same")))
        assertEquals(VaultSyncPolicy.Action.PUBLISH,decision("new",mapOf("r" to "old"),"r","old"))
        assertEquals(VaultSyncPolicy.Action.REVIEW,decision("new",mapOf("r" to "changed"),"r","old"))
        assertEquals(VaultSyncPolicy.Action.REVIEW,decision("new",mapOf("s" to "remote"),"r","old"))
        assertEquals(VaultSyncPolicy.Action.REVIEW,decision("local",mapOf("r" to "local","s" to "other")))
        assertEquals(VaultSyncPolicy.Action.PUBLISH,decision("chosen",mapOf("r" to "a","s" to "b"),resolved=setOf("r","s"),chosen="chosen"))
        assertEquals(VaultSyncPolicy.Action.REVIEW,decision("changed",mapOf("r" to "a","s" to "b"),resolved=setOf("r","s"),chosen="chosen"))
        assertEquals(VaultSyncPolicy.Action.REVIEW,decision("chosen",mapOf("r" to "a","s" to "b","t" to "c"),resolved=setOf("r","s"),chosen="chosen"))
    }
    @Test fun graphRejectsIncompleteDuplicateAndCyclicHistories(){
        fun n(id:String,vararg parents:String)=VaultSyncPolicy.Node(id,parents.toSet())
        assertEquals(setOf("b","c"),p.heads(listOf(n("a"),n("b","a"),n("c","a"))))
        assertEquals(setOf("d"),p.heads(listOf(n("a"),n("b","a"),n("c","a"),n("d","b","c"))))
        assertTrue(runCatching{p.heads(listOf(n("b","missing")))}.isFailure)
        assertTrue(runCatching{p.heads(listOf(n("a"),n("a")))}.isFailure)
        assertTrue(runCatching{p.heads(listOf(n("a","b"),n("b","a")))}.isFailure)
    }
}

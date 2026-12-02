package com.exmore.app.vault
import org.junit.Assert.*
import org.junit.Test
class VaultSyncAncestryTest {
    @Test fun ancestorMustBeInVerifiedGraph(){
        val nodes=listOf(VaultSyncPolicy.Node("a",emptySet()),VaultSyncPolicy.Node("b",setOf("a")),VaultSyncPolicy.Node("c",setOf("a")),VaultSyncPolicy.Node("d",setOf("b","c")))
        assertTrue(VaultSyncPolicy.isAncestor(nodes,"a","d"))
        assertTrue(VaultSyncPolicy.isAncestor(nodes,"c","d"))
        assertFalse(VaultSyncPolicy.isAncestor(nodes,"b","c"))
        assertFalse(VaultSyncPolicy.isAncestor(nodes,"missing","d"))
        assertTrue(runCatching{VaultSyncPolicy.isAncestor(listOf(VaultSyncPolicy.Node("a",setOf("missing"))),"a","a")}.isFailure)
    }
}

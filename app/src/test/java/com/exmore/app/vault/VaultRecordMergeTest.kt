package com.exmore.app.vault

import org.junit.Assert.*
import org.junit.Test

class VaultRecordMergeTest {
    private val p=VaultRecordMerge
    @Test fun independentEditsAndAdditionsAreRetained(){
        val plan=p.plan(mapOf("a" to "a0","b" to "b0"),mapOf("a" to "a1","b" to "b0","c" to "c"),
            mapOf("a" to "a0","b" to "b1","d" to "d"))
        assertTrue(plan.conflicts.isEmpty())
        assertEquals(mapOf("a" to "a1","b" to "b1","c" to "c","d" to "d"),plan.finish(emptyMap()))
    }
    @Test fun deletionsAndConflictsRequireCorrectDecisions(){
        val plan=p.plan(mapOf("a" to "old","b" to "old","c" to "old"),mapOf("b" to "local","c" to "old"),
            mapOf("a" to "remote","b" to "remote"))
        assertEquals(setOf("a","b"),plan.conflicts.map{it.id}.toSet())
        assertTrue(runCatching{plan.finish(emptyMap())}.isFailure)
        assertTrue(runCatching{plan.finish(mapOf("a" to VaultRecordMerge.Choice.LOCAL,"b" to VaultRecordMerge.Choice.REMOTE,"extra" to VaultRecordMerge.Choice.LOCAL))}.isFailure)
        assertEquals(mapOf("b" to "remote"),plan.finish(mapOf("a" to VaultRecordMerge.Choice.LOCAL,"b" to VaultRecordMerge.Choice.REMOTE)))
        assertEquals(mapOf("a" to "remote","b" to "local"),plan.finish(mapOf("a" to VaultRecordMerge.Choice.REMOTE,"b" to VaultRecordMerge.Choice.LOCAL)))
    }
    @Test fun commonEditsAndDeletesDoNotCreateConflicts(){
        assertEquals(mapOf("a" to "same"),p.plan(mapOf("a" to "old","b" to "old"),mapOf("a" to "same"),mapOf("a" to "same")).finish(emptyMap()))
        assertTrue(p.plan(emptyMap(),mapOf("a" to "new"),mapOf("a" to "different")).conflicts.size==1)
    }
}

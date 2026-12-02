package com.exmore.app.v11
import org.junit.Assert.*
import org.junit.Test
class NeoIntegrityRulesTest {
    @Test fun duplicatesAndMissingTargets(){
        assertEquals(0,NeoIntegrityRules.duplicates(emptyList()))
        assertEquals(2,NeoIntegrityRules.duplicates(listOf("a","a","a","b")))
        assertEquals(2,NeoIntegrityRules.missingReferences(listOf("a","b","b"),setOf("a")))
    }
    @Test fun attachmentFindingsAreIndependent(){
        val counts=NeoIntegrityRules.attachments(setOf("owner"),listOf("owner" to "a","missing" to "b","owner" to "a"),setOf("a","c"))
        assertEquals(1,counts.missing)
        assertEquals(1,counts.orphanedOwners)
        assertEquals(1,counts.detached)
        assertEquals(1,counts.duplicates)
    }
}

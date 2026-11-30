package com.exmore.app.cloud

import org.junit.Assert.*
import org.junit.Test

class RecordSyncTest {
    @Test fun independentAddsNeverDuplicate() {
        val a=RecordSync.capture("A",mapOf("notes/1" to "one"),emptyMap())
        val b=RecordSync.capture("B",mapOf("notes/2" to "two"),emptyMap())
        val merged=RecordSync.merge(a,b)
        assertEquals(2,merged.records.size); assertTrue(merged.conflicts.isEmpty())
        assertEquals(merged.records,RecordSync.merge(merged.records,b).records)
    }
    @Test fun stalePeerCannotResurrectDeletedRecord() {
        val first=RecordSync.capture("A",mapOf("notes/1" to "one"),emptyMap())
        val deleted=RecordSync.capture("A",emptyMap(),first)
        assertNull(RecordSync.merge(deleted,first).records.getValue("notes/1").value)
    }
    @Test fun concurrentDeleteAndEditNeedsExplicitResolution() {
        val first=RecordSync.capture("A",mapOf("notes/1" to "one"),emptyMap())
        val deleted=RecordSync.capture("A",emptyMap(),first)
        val edited=RecordSync.capture("B",mapOf("notes/1" to "two"),first)
        assertEquals(setOf("notes/1"),RecordSync.merge(deleted,edited).conflicts)
        val chosen=RecordSync.merge(deleted,edited,true).records
        assertEquals("two",chosen.getValue("notes/1").value)
        assertTrue(RecordSync.merge(chosen,deleted).conflicts.isEmpty())
    }
    @Test fun financialBundleIsAtomicAndNeverLastWriterWins() {
        val a=RecordSync.capture("A",mapOf("finance" to "balance=100"),emptyMap())
        val b=RecordSync.capture("B",mapOf("finance" to "balance=200"),emptyMap())
        assertEquals(setOf("finance"),RecordSync.merge(a,b).conflicts)
    }
}

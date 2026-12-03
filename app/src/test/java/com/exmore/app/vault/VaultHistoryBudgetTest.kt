package com.exmore.app.vault

import org.junit.Assert.*
import org.junit.Test

class VaultHistoryBudgetTest {
    @Test fun budgetChecksBeforePublishing(){
        val b=VaultHistoryBudget
        assertTrue(VaultHistoryBudget.Status(0,0).canAppend(1))
        assertTrue(VaultHistoryBudget.Status(199,b.MAX_BYTES-10).canAppend(10))
        assertFalse(VaultHistoryBudget.Status(199,b.MAX_BYTES-10).canAppend(11))
        assertFalse(VaultHistoryBudget.Status(200,0).canAppend(1))
        assertFalse(VaultHistoryBudget.Status(0,0).canAppend(0))
        assertFalse(VaultHistoryBudget.Status(0,0).canAppend(b.MAX_REVISION_BYTES+1))
        assertTrue(VaultHistoryBudget.Status(160,0).nearLimit)
        assertFalse(VaultHistoryBudget.Status(159,0).nearLimit)
        assertFalse(VaultHistoryBudget.Status(1,b.MAX_BYTES+1).readable)
        assertEquals(VaultHistoryBudget.Status(2,5),b.inspect(listOf(2,3)))
    }
}

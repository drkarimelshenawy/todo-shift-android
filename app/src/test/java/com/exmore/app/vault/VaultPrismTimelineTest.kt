package com.exmore.app.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultPrismTimelineTest {
    @Test fun onlyDeliberateNotesAndLauncherEntriesStartPrism() {
        assertEquals(VaultPrismEntry.NOTES, start(notes = true))
        assertEquals(VaultPrismEntry.SHORTCUT, start(shortcut = true))
        assertNull(start())
        assertNull(start(notes = true, restored = true))
        assertNull(start(shortcut = true, restored = true))
        assertNull(start(notes = true, settings = true))
        assertNull(start(shortcut = true, transfer = true))
    }

    @Test fun quickFractureLeavesAFullReadablyTimedGlyphField() {
        assertTrue(VaultPrismTimeline.showsFragments(200f))
        assertFalse(VaultPrismTimeline.showsFragments(285f))
        assertEquals(0f, VaultPrismTimeline.codesOpacity(0f), .001f)
        assertEquals(1f, VaultPrismTimeline.codesOpacity(300f), .001f)
        assertEquals(1f, VaultPrismTimeline.codesOpacity(1_040f), .001f)
        assertEquals(0f, VaultPrismTimeline.codesOpacity(1_290f), .001f)
        assertTrue(VaultPrismTimeline.END_MS > 1_290)
    }

    @Test fun reducedMotionAndCompletedTimeNeverHoldTheGate() {
        assertFalse(VaultPrismTimeline.isPlaying(0f, motionAllowed = false))
        assertTrue(VaultPrismTimeline.isPlaying(1_140f, motionAllowed = true))
        assertFalse(VaultPrismTimeline.isPlaying(1_510f, motionAllowed = true))
    }

    @Test fun prismCannotAppearInPlaceOfThePostAuthenticationEntrance() {
        assertTrue(showVaultPrism(VaultPrismEntry.NOTES, unlocked = false, motionAllowed = true))
        assertFalse(showVaultPrism(VaultPrismEntry.NOTES, unlocked = true, motionAllowed = true))
        assertFalse(showVaultPrism(VaultPrismEntry.SHORTCUT, unlocked = false, motionAllowed = false))
        assertFalse(showVaultPrism(null, unlocked = false, motionAllowed = true))
    }

    private fun start(
        notes: Boolean = false,
        shortcut: Boolean = false,
        restored: Boolean = false,
        settings: Boolean = false,
        transfer: Boolean = false,
    ) = vaultPrismEntry(restored, settings, transfer, notes, shortcut)
}

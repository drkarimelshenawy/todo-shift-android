package com.exmore.app.vault

internal enum class VaultPrismEntry { NOTES, SHORTCUT }

internal fun vaultPrismEntry(
    restored: Boolean,
    settings: Boolean,
    noteTransfer: Boolean,
    notesTap: Boolean,
    shortcutTap: Boolean,
): VaultPrismEntry? = when {
    restored || settings || noteTransfer -> null
    notesTap -> VaultPrismEntry.NOTES
    shortcutTap -> VaultPrismEntry.SHORTCUT
    else -> null
}

internal fun showVaultPrism(entry: VaultPrismEntry?, unlocked: Boolean, motionAllowed: Boolean): Boolean =
    entry != null && !unlocked && motionAllowed

/** Timed fade only: no split, geometric displacement, flashes or user data. */
internal object VaultPrismTimeline {
    const val CODES_ENTER_MS = 480
    const val CODES_EXIT_START_MS = 970
    const val CODES_EXIT_END_MS = 1_430
    const val END_MS = 1_470
    const val GATE_FADE_IN_MS = 360

    fun ease(ms: Float, start: Int, end: Int): Float {
        val f = ((ms - start) / (end - start)).coerceIn(0f, 1f)
        return f * f * (3 - 2 * f)
    }

    fun codesOpacity(ms: Float): Float =
        ease(ms, 70, CODES_ENTER_MS) * (1 - ease(ms, CODES_EXIT_START_MS, CODES_EXIT_END_MS))

    fun backdropOpacity(ms: Float): Float =
        ease(ms, 0, 360) * (1 - ease(ms, 1_020, END_MS))

    fun isPlaying(ms: Float, motionAllowed: Boolean): Boolean = motionAllowed && ms < END_MS
}

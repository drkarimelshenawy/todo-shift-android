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

/** Exact beats from the approved Prism preview; independent of lock state and data. */
internal object VaultPrismTimeline {
    const val SHATTER_END_MS = 285
    const val CODES_VISIBLE_UNTIL_MS = 1_040
    const val END_MS = 1_510

    fun ease(ms: Float, start: Int, end: Int): Float {
        val t = ((ms - start) / (end - start)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    fun codesOpacity(ms: Float): Float =
        ease(ms, 140, 300) * (1 - ease(ms, CODES_VISIBLE_UNTIL_MS, 1_290))

    fun showsFragments(ms: Float): Boolean = ms < SHATTER_END_MS

    fun isPlaying(ms: Float, motionAllowed: Boolean): Boolean = motionAllowed && ms < END_MS
}

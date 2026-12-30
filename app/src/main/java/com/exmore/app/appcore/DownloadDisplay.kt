package com.exmore.app.appcore

import java.util.Locale
import kotlin.math.ceil

/** Decimal SI bytes, consistent across device locales, including Arabic. */
internal object DownloadDisplay {
    fun size(bytes: Long): String {
        val value = bytes.coerceAtLeast(0L)
        val divisor = if (value >= 1_000_000L) 1_000_000.0 else 1_000.0
        val unit = if (divisor == 1_000_000.0) "MB" else "KB"
        val scaled = value / divisor
        return when {
            value == 0L -> "0 $unit"
            scaled < 0.01 -> "<0.01 $unit"
            else -> String.format(Locale.US, "%.2f %s", scaled, unit)
        }
    }

    fun speed(bytesPerSecond: Long): String = size(bytesPerSecond) + "/s"
}

/** A rolling sample based only on newly transferred bytes, never the saved partial.
 *  elapsed is the transfer's monotonic elapsed time and now is elapsedRealtime.
 */
data class DownloadRate(
    private val anchorCount: Long = 0,
    private val anchorElapsed: Long = 0,
    private val previousCount: Long = 0,
    private val previousElapsed: Long = -1,
    private val lastProgressAt: Long = -1,
    private val sampled: Long? = null,
) {
    data class Reading(val bytesPerSecond: Long?, val remainingSeconds: Long?)

    fun observe(count: Long, elapsed: Long, initial: Long, now: Long): DownloadRate {
        if (elapsed == 0L || elapsed < previousElapsed || count < previousCount) {
            return DownloadRate(count, elapsed, count, elapsed, now)
        }
        val old = if (previousElapsed < 0) DownloadRate(initial,0,initial,0,now-elapsed) else this
        val delta = elapsed - old.anchorElapsed
        val freshAt = if (count > old.previousCount) now else old.lastProgressAt
        if (delta < 1000L) return old.copy(previousCount=count,previousElapsed=elapsed,lastProgressAt=freshAt)
        val rate = ((count-old.anchorCount).coerceAtLeast(0L)*1000.0/delta).toLong()
        return DownloadRate(count,elapsed,count,elapsed,freshAt,rate)
    }

    fun reading(now: Long, received: Long, total: Long): Reading {
        if (received >= total && total > 0) return Reading(null,null)
        val rate = if (lastProgressAt >= 0L && now-lastProgressAt >= 3000L) 0L else sampled
        val remaining = if (rate != null && rate > 0 && total > received)
            ceil((total-received).toDouble()/rate).toLong() else null
        return Reading(rate,remaining)
    }
}

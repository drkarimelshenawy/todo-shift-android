package com.exmore.app.v11.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import com.exmore.app.v11.NeoTransition
import kotlin.math.abs
import kotlin.math.roundToInt

/** Both pages use the same progress for a gesture, button or external date change. */
internal data class NeoPageFrames(
    val outgoing: NeoNavigationFrame,
    val incoming: NeoNavigationFrame,
)

internal fun neoPageFrames(
    transition: NeoTransition, progress: Float, direction: Float,
): NeoPageFrames {
    val t = progress.coerceIn(0f, 1f)
    val remaining = 1f - t
    val sign = if (direction < 0f) -1f else 1f
    val (out, incoming) = when (transition) {
        NeoTransition.FADE -> NeoPageFrames(
            NeoNavigationFrame(alpha = remaining), NeoNavigationFrame(alpha = t))
        NeoTransition.SLIDE -> NeoPageFrames(
            NeoNavigationFrame(x = -sign * t),
            NeoNavigationFrame(x = sign * remaining))
        NeoTransition.FLIP -> NeoPageFrames(
            NeoNavigationFrame(alpha = remaining, rotationY = -85f * sign * t),
            NeoNavigationFrame(alpha = t, rotationY = 85f * sign * remaining))
        NeoTransition.ZOOM -> NeoPageFrames(
            NeoNavigationFrame(alpha = remaining, scale = 1f + .2f * t),
            NeoNavigationFrame(alpha = t, scale = .8f + .2f * t))
        NeoTransition.STACK -> NeoPageFrames(
            NeoNavigationFrame(alpha = remaining, scale = 1f - .1f * t),
            NeoNavigationFrame(alpha = t, x = sign * remaining / 3f, scale = .9f + .1f * t))
        NeoTransition.VERTICAL -> NeoPageFrames(
            NeoNavigationFrame(y = -sign * t),
            NeoNavigationFrame(y = sign * remaining))
    }
    return NeoPageFrames(
        when (t) { 0f -> NeoNavigationFrame(); 1f -> out.copy(alpha = 0f); else -> out },
        when (t) { 0f -> incoming.copy(alpha = 0f); 1f -> NeoNavigationFrame(); else -> incoming },
    )
}

internal fun neoDragProgress(distance: Float, width: Float): Float =
    (abs(distance) / width.coerceAtLeast(1f)).coerceIn(0f, 1f)

internal fun neoMotionDirection(step: Long, rtl: Boolean): Float =
    if ((step > 0) != rtl) 1f else -1f

internal class NeoInteractiveMotion<T>(initial: T) {
    var base by mutableStateOf(initial)
        private set
    var target by mutableStateOf<T?>(null)
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    var direction by mutableFloatStateOf(1f)
        private set
    var dragging by mutableStateOf(false)
        private set
    var settle by mutableStateOf<Float?>(null)
        private set
    var generation by mutableIntStateOf(0)
        private set
    private var commitStep: Long? = null

    val busy get() = dragging || settle != null

    /**
     * Resolve the role by the page key at layer-read time, not by the index
     * from composition. An old layer can still be drawn during the handoff.
     */
    fun frameFor(page: T, transition: NeoTransition, animated: Boolean): NeoNavigationFrame {
        val outgoing = base
        val incoming = target
        if (!animated || incoming == null) {
            return if (page == outgoing) NeoNavigationFrame() else NeoNavigationFrame(alpha = 0f)
        }
        val frames = neoPageFrames(transition, progress, direction)
        return when (page) {
            outgoing -> frames.outgoing
            incoming -> frames.incoming
            else -> NeoNavigationFrame(alpha = 0f)
        }
    }

    fun begin(): Boolean {
        if (busy) return false
        dragging = true
        return true
    }

    fun seek(next: T, fraction: Float, sign: Float, step: Long) {
        if (!dragging) return
        Snapshot.withMutableSnapshot {
            if (fraction <= 0f || next == base) {
                target = null
                progress = 0f
                commitStep = null
            } else {
                target = next
                progress = fraction.coerceIn(0f, 1f)
                direction = sign
                commitStep = step
            }
        }
    }

    fun release(accept: Boolean) {
        if (!dragging) return
        if (target == null) { reset(base); return }
        Snapshot.withMutableSnapshot {
            dragging = false
            generation++
            settle = if (accept) 1f else 0f
            if (!accept) commitStep = null
        }
    }

    fun button(next: T, sign: Float, step: Long) {
        if (busy || next == base) return
        Snapshot.withMutableSnapshot {
            target = next
            direction = sign
            progress = 0f
            commitStep = step
            generation++
            settle = 1f
        }
    }

    /** An external calendar update wins over an in-flight gesture. */
    fun synchronize(actual: T, sign: Float, animate: Boolean) {
        if (actual == base) return
        if (!animate) { reset(actual); return }
        Snapshot.withMutableSnapshot {
            // If the external selection is already the incoming page, keep
            // its current transform instead of restarting from zero.
            if (target != actual) {
                target = actual
                progress = 0f
                direction = sign
            }
            dragging = false
            commitStep = null
            generation++
            settle = 1f
        }
    }

    fun reset(actual: T) {
        Snapshot.withMutableSnapshot {
            base = actual
            target = null
            progress = 0f
            dragging = false
            settle = null
            commitStep = null
            generation++
        }
    }

    suspend fun finish(durationMillis: Int, onCommit: (Long) -> Unit) {
        val end = settle ?: return
        val next = target ?: return
        val token = generation
        if (durationMillis > 0 && progress != end) {
            val duration = (durationMillis * abs(end - progress)).roundToInt().coerceAtLeast(1)
            animate(progress, end, animationSpec = tween(duration, easing = FastOutSlowInEasing)) { value, _ ->
                if (generation == token) progress = value
            }
        }
        if (generation != token || target != next || settle != end) return
        val step = commitStep
        reset(if (end == 1f) next else base)
        if (end == 1f && step != null) onCommit(step)
    }
}

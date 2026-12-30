package com.exmore.app.v11.ui

import androidx.compose.ui.unit.LayoutDirection
import com.exmore.app.v11.*

fun neoDirection(value: NeoDirection, inherited: LayoutDirection): LayoutDirection =
    when (value) {
        NeoDirection.AUTO -> inherited
        NeoDirection.RTL -> LayoutDirection.Rtl
        NeoDirection.LTR -> LayoutDirection.Ltr
    }

data class NeoNavigationFrame(
    val alpha: Float = 1f,
    val x: Float = 0f,
    val y: Float = 0f,
    val scale: Float = 1f,
    val rotationY: Float = 0f,
)

fun neoNavigationFrame(
    p: NeoAppearance,
    progress: Float,
    rtl: Boolean,
    runtimeReduced: Boolean,
    forward: Boolean = true,
): NeoNavigationFrame {
    if (p.motionMillis == 0 || runtimeReduced) return NeoNavigationFrame()
    val t = progress.coerceIn(0f, 1f)
    val left = 1f - t
    val sign = neoMotionDirection(if (forward) 1L else -1L, rtl)
    return when (p.transition) {
        NeoTransition.FADE -> NeoNavigationFrame(alpha = t)
        NeoTransition.SLIDE -> NeoNavigationFrame(alpha = .7f + .3f * t, x = left * sign)
        NeoTransition.FLIP ->
            NeoNavigationFrame(alpha = .7f + .3f * t, rotationY = 85f * left * sign)
        NeoTransition.ZOOM -> NeoNavigationFrame(alpha = .7f + .3f * t, scale = .9f + .1f * t)
        NeoTransition.STACK ->
            NeoNavigationFrame(
                alpha = .7f + .3f * t,
                x = .25f * left * sign,
                scale = .95f + .05f * t,
            )
        NeoTransition.VERTICAL -> NeoNavigationFrame(alpha = .7f + .3f * t, y = left * sign)
    }
}

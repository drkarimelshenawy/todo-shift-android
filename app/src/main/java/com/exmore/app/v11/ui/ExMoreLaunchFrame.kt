package com.exmore.app.v11.ui

import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.exmore.app.R
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

private const val OpeningMs = 1740
private const val TravelStart = 0.70f
private val Navy = Color(0xFF091831)
private val Mint = Color(0xFF82FFE2)
private val Gold = Color(0xFFFFD780)
private val LaunchLogo = compositionLocalOf<((Rect) -> Unit)?> { null }

@Composable
internal fun Modifier.exMoreLaunchLogoAnchor(): Modifier {
    val report = LaunchLogo.current ?: return this
    return this.onGloballyPositioned { coordinates ->
        if (coordinates.isAttached) report(coordinates.boundsInRoot())
    }
}

/** Visual overlay only. Boot, navigation, authentication, and storage continue underneath. */
@Composable
internal fun ExMoreLaunchFrame(enabled: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val motionAllowed = remember(context) {
        val accessibility = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        accessibility?.isTouchExplorationEnabled != true &&
            (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled())
    }
    var finished by remember { mutableStateOf(!enabled || !motionAllowed) }
    val progress = remember { Animatable(0f) }
    var availableTarget by remember { mutableStateOf<Rect?>(null) }
    var exitTarget by remember { mutableStateOf<Rect?>(null) }
    val showing = enabled && motionAllowed && !finished
    val reportTarget: (Rect) -> Unit = remember { { bounds ->
        if (bounds.width > 0 && bounds.height > 0) availableTarget = bounds
    } }
    LaunchedEffect(showing) {
        if (showing) {
            progress.animateTo(TravelStart, tween((OpeningMs * TravelStart).roundToInt(), easing = LinearEasing))
            exitTarget = availableTarget
            progress.animateTo(1f, tween((OpeningMs * (1f - TravelStart)).roundToInt(), easing = LinearEasing))
            finished = true
        } else {
            // An external route that arrives during the intro must not trigger a second intro.
            finished = true
        }
    }
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LaunchLogo provides if (showing) reportTarget else null) { content() }
        if (showing) OpeningArtwork(progress.value, exitTarget)
    }
}

private fun ease(x: Float): Float {
    val v = x.coerceIn(0f, 1f)
    return v * v * (3f - 2f * v)
}

@Composable
private fun OpeningArtwork(progress: Float, target: Rect?) {
    val density = LocalDensity.current
    val exit = ease((progress - TravelStart) / (1f - TravelStart))
    val entering = ease(progress / .17f)
    val title = ease((progress - .34f) / .17f) * (1f - exit)
    BoxWithConstraints(
        Modifier.fillMaxSize().clipToBounds().clearAndSetSemantics {}
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            },
    ) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val compact = h < with(density) { 470.dp.toPx() }
        val hero = min(min(w * .78f, h * .52f), with(density) { 272.dp.toPx() })
        val original = Offset(w * .50f, h * if (compact) .37f else .40f)
        val position = target?.center?.let { original + (it - original) * exit } ?: original
        val endDiameter = target?.width?.times(1.65f) ?: hero
        val diameter = hero * (0.94f + 0.06f * entering) + (endDiameter - hero) * exit
        val px = with(density) { diameter.toDp() }
        val offset = Modifier.absoluteOffset {
            IntOffset((position.x - diameter / 2).roundToInt(), (position.y - diameter / 2).roundToInt())
        }
        Box(Modifier.fillMaxSize().background(Navy.copy(alpha = 1f - exit)))
        Image(
            painter = painterResource(R.drawable.exmore_splash_center),
            contentDescription = null,
            modifier = offset.size(px).alpha(entering * (1f - ease((exit - .75f) / .25f))),
        )
        Canvas(offset.size(px)) {
            val a = (1f - exit) * entering
            val path = ease((progress - .22f) / .23f)
            val trace = (1f - ease((progress - .49f) / .15f)) * a
            fun point(x: Float, y: Float) = Offset(size.width * x, size.height * y)
            if (trace > 0f && path > 0f) {
                val start = point(.425f, .536f)
                val bend = point(.473f, .582f)
                val end = point(.553f, .490f)
                drawLine(Mint.copy(alpha = trace * .79f), start,
                    start + (bend - start) * (path * 2.45f).coerceIn(0f, 1f), 2.dp.toPx(), StrokeCap.Round)
                if (path > .41f) drawLine(Mint.copy(alpha = trace * .79f), bend,
                    bend + (end - bend) * ((path - .41f) / .59f), 2.dp.toPx(), StrokeCap.Round)
            }
            fun glint(fx: Float, fy: Float, at: Float) {
                val shine = (1f - abs(progress - at) / .08f).coerceIn(0f, 1f) * a
                if (shine <= 0f) return
                val center = point(fx, fy)
                val radius = 6.dp.toPx() * shine
                drawLine(Gold.copy(alpha = shine * .88f), center - Offset(radius, 0f),
                    center + Offset(radius, 0f), 1.dp.toPx(), StrokeCap.Round)
                drawLine(Gold.copy(alpha = shine * .88f), center - Offset(0f, radius),
                    center + Offset(0f, radius), 1.dp.toPx(), StrokeCap.Round)
            }
            glint(.40f, .219f, .22f)
            glint(.619f, .215f, .34f)
        }
        Column(
            modifier = Modifier.align(Alignment.TopCenter)
                .absoluteOffset { IntOffset(0, (h * if (compact) .62f else .58f).roundToInt()) }
                .alpha(title),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("ExMore", color = Color(0xFFF2FBFF), fontSize = if (compact) 33.sp else 43.sp,
                fontWeight = FontWeight.Bold, maxLines = 1)
            Text("LIFE PLANNER", color = Color(0xFF9AD7E2), fontSize = 12.sp,
                letterSpacing = 2.5.sp, maxLines = 1)
        }
    }
}

package com.exmore.app.v11.ui

import android.animation.ValueAnimator
import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.exmore.app.R
import kotlin.math.min

private const val BrandMotionMs = 1120
private const val PanelExitMs = 340
private val Gold = Color(0xFFFFCC68)
private val Teal = Color(0xFF69E9D3)
internal val LocalExMoreOpeningActive = compositionLocalOf { false }

@Composable
internal fun ExMoreLaunchFrame(
    enabled: Boolean,
    bootResolved: Boolean,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val motionAllowed = remember(context) {
        val accessibility = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        accessibility?.isTouchExplorationEnabled != true && ValueAnimator.areAnimatorsEnabled()
    }
    ExMoreLaunchTransition(enabled, bootResolved, motionAllowed, content)
}

@Composable
internal fun ExMoreLaunchTransition(
    enabled: Boolean,
    bootResolved: Boolean,
    motionAllowed: Boolean,
    content: @Composable () -> Unit,
) {
    var introDone by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(!enabled || !motionAllowed) }
    val progress = remember { Animatable(0f) }
    val panelExit = remember { Animatable(0f) }
    val showing = enabled && motionAllowed && !finished

    LaunchedEffect(showing) {
        if (!showing) finished = true
        else {
            progress.animateTo(1f, tween(BrandMotionMs, easing = LinearEasing))
            introDone = true
        }
    }
    LaunchedEffect(showing, introDone, bootResolved) {
        if (showing && introDone && bootResolved) {
            panelExit.animateTo(1f, tween(PanelExitMs, easing = FastOutSlowInEasing))
            finished = true
        }
    }

    Box(Modifier.fillMaxSize().clipToBounds()) {
        CompositionLocalProvider(LocalExMoreOpeningActive provides showing) { content() }
        if (showing) {
            Box(
                Modifier.fillMaxSize()
                    .clearAndSetSemantics { testTag = "exmore-launch-cover" }
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) awaitPointerEvent().changes.forEach { it.consume() }
                        }
                    },
            ) {
                // The whole opaque scene moves as a single panel. The wordmark never fades
                // over the calendar, and storage/error UI stays covered until it is ready.
                Box(Modifier.fillMaxSize().graphicsLayer {
                    translationY = -size.height * panelExit.value
                }) { ExMoreOpeningArtwork(progress.value) }
            }
        }
    }
}

@Composable
internal fun ExMoreOpeningArtwork(progress: Float) {
    val navy = colorResource(R.color.exmore_launch_navy)
    val p = progress.coerceIn(0f, 1f)
    fun beat(at: Float, span: Float): Float = FastOutSlowInEasing.transform(((p - at) / span).coerceIn(0f, 1f))
    val iconIn = beat(.06f, .40f)
    val nameIn = beat(.47f, .27f)
    val trail = beat(.06f, .65f)
    val afterglow = 1f - beat(.87f, .13f) * .48f
    BoxWithConstraints(Modifier.fillMaxSize().background(navy), contentAlignment = Alignment.Center) {
        val compact = maxHeight < 510.dp
        val hero = min(maxWidth.value * .57f, maxHeight.value * .45f).coerceAtMost(234f).dp
        val textRise = with(LocalDensity.current) { (14.dp * (1f - nameIn)).toPx() }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(hero), contentAlignment = Alignment.Center) {
                if (trail > 0f) Canvas(Modifier.fillMaxSize()) {
                    val ring = size.width * .43f
                    val tl = Offset(center.x - ring, center.y - ring)
                    val box = Size(ring * 2, ring * 2)
                    drawCircle(
                        Brush.radialGradient(listOf(Teal.copy(alpha = .11f * afterglow), Color.Transparent), center, ring),
                        radius = ring,
                        center = center,
                    )
                    drawArc(Gold.copy(alpha = .9f * afterglow), -142f, 222f * trail, false, tl, box,
                        style = Stroke(1.4.dp.toPx(), cap = StrokeCap.Round))
                    drawArc(Teal.copy(alpha = .66f * afterglow), 96f, 88f * trail, false, tl, box,
                        style = Stroke(1.2.dp.toPx(), cap = StrokeCap.Round))
                }
                Image(
                    painterResource(R.drawable.exmore_splash_center), contentDescription = null,
                    modifier = Modifier.size(hero * .90f).graphicsLayer {
                        scaleX = .68f + .32f * iconIn
                        scaleY = scaleX
                        alpha = iconIn
                    },
                )
            }
            Spacer(Modifier.height(if (compact) 6.dp else 12.dp))
            Column(Modifier.alpha(nameIn).graphicsLayer { translationY = textRise },
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text("ExMore", color = Color(0xFFF2FBFF), fontSize = if (compact) 29.sp else 40.sp,
                    fontWeight = FontWeight.Bold, maxLines = 1)
                Text("LIFE PLANNER", color = Color(0xFFA5DED8), fontSize = if (compact) 10.sp else 12.sp,
                    letterSpacing = 3.sp, maxLines = 1)
            }
            Spacer(Modifier.height(if (compact) 12.dp else 20.dp))
            Box(Modifier.width(60.dp * nameIn).height(2.dp)
                .background(Gold, RoundedCornerShape(50)))
        }
    }
}

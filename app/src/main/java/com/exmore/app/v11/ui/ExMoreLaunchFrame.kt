package com.exmore.app.v11.ui

import android.animation.ValueAnimator
import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.exmore.app.R
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.pow

internal const val ExMoreBrandMotionMs = 2120
internal const val ExMorePanelExitMs = 520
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
            progress.animateTo(1f, tween(ExMoreBrandMotionMs, easing = LinearEasing))
            introDone = true
        }
    }
    LaunchedEffect(showing, introDone, bootResolved) {
        if (showing && introDone && bootResolved) {
            panelExit.animateTo(1f, tween(ExMorePanelExitMs, easing = FastOutSlowInEasing))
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
    val iconIn = openingBeat(p, .06f, .40f)
    val nameIn = openingBeat(p, .47f, .27f)
    val sweep = exMoreOpeningRingSweep(p)
    val afterglow = 1f - openingBeat(p, .87f, .13f) * .48f
    val logo = ImageBitmap.imageResource(R.drawable.exmore_splash_center)
    BoxWithConstraints(Modifier.fillMaxSize().background(navy), contentAlignment = Alignment.Center) {
        val compact = maxHeight < 510.dp
        val hero = min(maxWidth.value * .57f, maxHeight.value * .45f).coerceAtMost(234f).dp
        val textRise = with(LocalDensity.current) { (14.dp * (1f - nameIn)).toPx() }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(hero), contentAlignment = Alignment.Center) {
                if (sweep > 0f) Canvas(Modifier.fillMaxSize()) {
                    val ring = size.width * .43f
                    val tl = Offset(center.x - ring, center.y - ring)
                    val box = Size(ring * 2, ring * 2)
                    drawCircle(
                        Brush.radialGradient(listOf(Teal.copy(alpha = .11f * afterglow), Color.Transparent), center, ring),
                        radius = ring,
                        center = center,
                    )
                    drawArc(Gold.copy(alpha = .87f * afterglow), -142f, sweep, false, tl, box,
                        style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round))
                    if (sweep < 359f) {
                        drawArc(Color(0xFFFFECB1), -142f + (sweep - 29f).coerceAtLeast(0f),
                            min(sweep, 29f), false, tl, box, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                    } else if (p < 1f) {
                        val tip = -142f + 265f * ((p - .70f) / .30f).coerceIn(0f, 1f)
                        drawArc(Color(0xFF84E5D1).copy(alpha = .70f),
                            tip - 18f, 26f, false, tl, box, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
                    }
                }
                Canvas(Modifier.size(hero * .90f).graphicsLayer {
                    scaleX = .68f + .32f * iconIn
                    scaleY = scaleX
                    alpha = iconIn
                }) { drawExMoreLogo(logo, p) }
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


private fun openingBeat(progress: Float, start: Float, span: Float): Float =
    FastOutSlowInEasing.transform(((progress - start) / span).coerceIn(0f, 1f))

internal fun exMoreOpeningRingSweep(progress: Float): Float = 360f * openingBeat(progress, .06f, .65f)

private val CheckTrace = listOf(Offset(181f, 228f), Offset(202f, 248f), Offset(239f, 209f))
private val RibbonTrace = listOf(
    Offset(114f, 326f), Offset(141f, 306f), Offset(169f, 294f), Offset(205f, 279f),
    Offset(246f, 264f), Offset(287f, 247f), Offset(313f, 225f), Offset(333f, 201f),
)
private val CoinClip = listOf(
    Offset(250f, 271f), Offset(265f, 259f), Offset(298f, 260f), Offset(318f, 270f),
    Offset(324f, 282f), Offset(322f, 326f), Offset(312f, 333f), Offset(282f, 340f),
    Offset(250f, 334f), Offset(238f, 326f), Offset(239f, 289f),
)

private fun DrawScope.drawExMoreLogo(logo: ImageBitmap, progress: Float) {
    val extent = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
    fun toCanvas(point: Offset) = Offset(point.x * size.width / 432f, point.y * size.height / 432f)
    drawImage(logo, dstSize = extent)
    val coinPhase = (progress - .67f) / .23f
    val hop = if (coinPhase in 0f..1f) sin(Math.PI * coinPhase).toFloat().coerceAtLeast(0f).pow(1.4f) else 0f
    if (hop > .01f) {
        val mask = Path().apply {
            val first = toCanvas(CoinClip.first())
            moveTo(first.x, first.y)
            CoinClip.drop(1).forEach { toCanvas(it).let { pt -> lineTo(pt.x, pt.y) } }
            close()
        }
        translate(top = -3.dp.toPx() * hop) {
            clipPath(mask) { drawImage(logo, dstSize = extent, alpha = .86f) }
        }
        listOf(276f, 296f, 315f).forEachIndexed { i, y ->
            val top = toCanvas(Offset(250f - i * 4f, y - 7f - 4f * hop))
            val bottom = toCanvas(Offset(318f, y + 12f - 4f * hop))
            drawArc(Color(0xFFFFE899).copy(alpha = .68f * hop / (1f + i * .24f)),
                215f, 130f, false, top, Size(bottom.x - top.x, bottom.y - top.y),
                style = Stroke(1.4.dp.toPx(), cap = StrokeCap.Round))
        }
    }
    fun trace(points: List<Offset>, drawn: Float, color: Color, opacity: Float, width: Float) {
        if (drawn <= 0f || opacity <= 0f) return
        val segments = points.zipWithNext()
        var left = segments.sumOf { (it.second - it.first).getDistance().toDouble() }.toFloat() * drawn
        val start = toCanvas(points.first())
        val path = Path().apply {
            moveTo(start.x, start.y)
            for ((a, b) in segments) {
                val length = (b - a).getDistance()
                if (left <= 0f) break
                val point = toCanvas(a + (b - a) * (left / length).coerceAtMost(1f))
                lineTo(point.x, point.y)
                left -= length
            }
        }
        drawPath(path, color.copy(alpha = opacity * .33f), style = Stroke(width * 2.3f, cap = StrokeCap.Round))
        drawPath(path, color.copy(alpha = opacity * .91f), style = Stroke(width, cap = StrokeCap.Round))
    }
    trace(CheckTrace, openingBeat(progress, .26f, .25f), Color(0xFFADFFE3),
        (1f - openingBeat(progress, .57f, .21f)) * .96f, 2.4.dp.toPx())
    trace(RibbonTrace, openingBeat(progress, .49f, .30f), Color(0xFFFFE894),
        (1f - openingBeat(progress, .82f, .14f)) * .89f, 1.8.dp.toPx())
}

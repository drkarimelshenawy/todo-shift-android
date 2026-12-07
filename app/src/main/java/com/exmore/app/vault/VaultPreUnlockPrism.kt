package com.exmore.app.vault

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlin.random.Random

private val PrismNavy = Color(0xFF081524)
private val PrismHighlight = Color(0xFF122A44)
private val PrismGold = Color(0xFFE9BC73)
private val PrismTeal = Color(0xFF86CFD7)
private const val SceneWidth = 720f
private const val SceneHeight = 1560f

@Composable
internal fun vaultPrismMotionAllowed(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        ValueAnimator.areAnimatorsEnabled() &&
            (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)
                ?.isTouchExplorationEnabled != true
    }
}

/**
 * The decorative codes are synthetic. No private UI is captured or reproduced.
 * The real locked gate is only composed once this timed lead-in ends.
 */
@Composable
internal fun VaultPreUnlockPrism(
    gateBackground: Color,
    onBack: () -> Unit,
    onFinished: () -> Unit,
) {
    val progress = remember { Animatable(0f) }
    val latestFinished = androidx.compose.runtime.rememberUpdatedState(onFinished)
    val streams = remember {
        val random = Random(47)
        val alphabet = "0123456789ABCDEF"
        List(12) { List(11) { "${alphabet[random.nextInt(alphabet.length)]}${alphabet[random.nextInt(alphabet.length)]}" } }
    }
    val paints = remember { VaultPrismPaints() }

    BackHandler(onBack = onBack)
    LaunchedEffect(progress) {
        progress.animateTo(
            VaultPrismTimeline.END_MS.toFloat(),
            animationSpec = tween(VaultPrismTimeline.END_MS, easing = LinearEasing),
        )
        latestFinished.value()
    }
    Canvas(
        Modifier.fillMaxSize()
            .testTag("vault_pre_unlock_prism")
            .clearAndSetSemantics { }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            },
    ) {
        val actualWidth = size.width
        val actualHeight = size.height
        if (actualWidth <= 0f || actualHeight <= 0f) return@Canvas
        val x = actualWidth / SceneWidth
        val y = actualHeight / SceneHeight
        val ms = progress.value
        val tone = VaultPrismTimeline.backdropOpacity(ms)
        drawRect(Brush.verticalGradient(listOf(lerp(gateBackground, PrismHighlight, tone), lerp(gateBackground, PrismNavy, tone))))
        withTransform({ scale(x, y, Offset.Zero) }) {
            drawPrismScene(streams, paints, ms)
        }
    }
}

private class VaultPrismPaints {
    val codes = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.CENTER
    }

}


private val lockSites = listOf(
    Offset(92f, 352f), Offset(306f, 405f), Offset(602f, 302f), Offset(518f, 606f),
    Offset(191f, 641f), Offset(620f, 870f), Offset(368f, 827f), Offset(90f, 980f),
    Offset(496f, 1098f), Offset(251f, 1158f), Offset(591f, 1304f),
)

private fun DrawScope.drawPrismScene(
    streams: List<List<String>>,
    paints: VaultPrismPaints,
    ms: Float,
) {
    val opacity = VaultPrismTimeline.codesOpacity(ms)
    if (opacity > 0f) {
        val mesh = opacity * .09f
        for (col in 0..15) drawLine(PrismTeal.copy(alpha = mesh), Offset(col * 48f, 0f), Offset(col * 48f, SceneHeight), 1f)
        for (row in 0..32) drawLine(PrismTeal.copy(alpha = mesh), Offset(0f, row * 48f), Offset(SceneWidth, row * 48f), 1f)
        drawIntoCanvas { canvas ->
            for ((col, stream) in streams.withIndex()) {
                val speed = .17f + (col % 4) * .058f
                val y = (col * 193f + (ms - 100) * speed + 1_900f) % 1_900f
                for ((row, word) in stream.withIndex()) {
                    val yy = (y - row * 48f + 1_900f) % 1_900f
                    if (yy > SceneHeight || yy < 20f) continue
                    paints.codes.textSize = if (row < 3) 26f else 21f
                    val yellow = (col + row) % 8 == 0
                    paints.codes.color = if (yellow) 0xFFE4C17E.toInt() else 0xFF7CC0C8.toInt()
                    paints.codes.alpha = (((if (row == 0) 176 else 99) * (1f - row / 12f)) * opacity).toInt()
                    canvas.nativeCanvas.drawText(word, 25f + col * 62f, yy, paints.codes)
                }
            }
        }
        lockSites.forEachIndexed { index, base ->
            val appear = VaultPrismTimeline.ease(ms, 150 + index * 12, 560 + index * 12)
            val alpha = appear * opacity
            if (alpha > 0f) {
                val drift = VaultPrismTimeline.ease(ms, 180, 1_190)
                val pos = Offset(base.x, base.y + 66f * drift - 48f * (1 - appear))
                val key = index == 1 || index == 4 || index == 6 || index == 9
                if (key) drawPrismKey(pos, 1.03f + .44f * appear, PrismGold.copy(alpha = alpha * .93f))
                else drawPrismLock(pos, 1.01f + .41f * appear,
                    (if (index % 3 == 0) PrismGold else PrismTeal).copy(alpha = alpha * .82f))
            }
        }
    }
}

private fun DrawScope.drawPrismKey(center: Offset, scale: Float, color: Color) {
    fun at(x: Float, y: Float) = center + Offset(x * scale, y * scale)
    val w = 3 * scale
    drawCircle(color, 8 * scale, at(-5f, -2f), style = Stroke(w))
    drawLine(color, at(3f, -2f), at(16f, -2f), w, StrokeCap.Round)
    drawLine(color, at(13f, -2f), at(13f, 4f), w, StrokeCap.Round)
    drawLine(color, at(8f, -2f), at(8f, 2f), w, StrokeCap.Round)
}

private fun DrawScope.drawPrismLock(center: Offset, scale: Float, color: Color) {
    fun at(x: Float, y: Float) = center + Offset(x * scale, y * scale)
    val w = 2.5f * scale
    drawArc(color, 180f, 180f, false, at(-8f, -18f), Size(16f * scale, 17f * scale), style = Stroke(w))
    drawRoundRect(color, at(-11f, -5f), Size(22f * scale, 16f * scale),
        CornerRadius(4 * scale), style = Stroke(w))
    drawCircle(color, 1.6f * scale, at(0f, 3f))
}

package com.exmore.app.vault

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** Presentation only. Called exclusively from the established unlocked branch. */
@Composable
internal fun VaultUnlockedEntrance(
    skip: Boolean,
    label: String,
    content: @Composable () -> Unit,
) {
    var finished by remember { mutableStateOf(false) }
    if (skip || finished || !ValueAnimator.areAnimatorsEnabled()) {
        content()
        return
    }

    val opening = remember { Animatable(0f) }
    LaunchedEffect(opening) {
        opening.animateTo(1f, animationSpec = tween(durationMillis = 850, delayMillis = 120, easing = FastOutSlowInEasing))
        finished = true
    }

    // Render no records at all until the entry is over. Leaving this composition
    // on lock immediately cancels the animation; it does not retain a session.
    Surface(
        modifier = Modifier.fillMaxSize().testTag("vault_unlocked_entrance"),
        color = VaultDeep,
    ) {
        Box(Modifier.fillMaxSize()) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(Brush.radialGradient(
                    colors = listOf(Color(0xFF16334E), VaultDeep),
                    center = Offset(center.x, center.y * .90f),
                    radius = size.minDimension * .65f,
                ))
            }
            Column(
                modifier = Modifier.align(Alignment.Center).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(23.dp),
            ) {
                Canvas(Modifier.size(155.dp)) {
                    val r = size.minDimension * .395f
                    val stroke = r * .037f
                    val p = opening.value
                    val glow = (1f - kotlin.math.abs(p * 2f - 1f)).coerceIn(0f, 1f)
                    drawCircle(VaultGold.copy(alpha = .14f + glow * .13f), r * 1.19f, style = Stroke(stroke * .65f))
                    drawCircle(Color(0xFF1E3E58), r * 1.08f)
                    drawCircle(Color(0xFF08131E), r)
                    drawCircle(Brush.radialGradient(
                        colors = listOf(VaultGold.copy(alpha = .18f * p), Color(0xFF08131E)),
                        center = center, radius = r,
                    ), r)
                    val openingMask = Path().apply {
                        addOval(androidx.compose.ui.geometry.Rect(center.x - r, center.y - r, center.x + r, center.y + r))
                    }
                    clipPath(openingMask) {
                        val travel = p * r * .94f
                        val top = center.y - r
                        val leftPanel = center.x - r - travel
                        val rightPanel = center.x + travel
                        drawRect(Color(0xFF1A3C58), Offset(leftPanel, top), Size(r - stroke / 2f, r * 2f))
                        drawRect(Color(0xFF12314B), Offset(rightPanel + stroke / 2f, top), Size(r, r * 2f))
                        drawLine(VaultGold.copy(alpha = .65f), Offset(center.x - travel, top), Offset(center.x - travel, top + r * 2f), stroke)
                        drawLine(VaultGold.copy(alpha = .47f), Offset(rightPanel, top), Offset(rightPanel, top + r * 2f), stroke * .7f)
                        // Wheel stays on the left door and slides with it.
                        val wheel = Offset(center.x - travel - r * .37f, center.y)
                        drawCircle(Color(0xFF10253A), r * .25f, wheel)
                        drawCircle(VaultGold.copy(alpha = .78f), r * .25f, wheel, style = Stroke(stroke))
                        drawLine(VaultGold, wheel - Offset(r * .115f, 0f), wheel + Offset(r * .115f, 0f), stroke, StrokeCap.Round)
                        drawRoundRect(VaultGold.copy(alpha = .72f), Offset(center.x + r * .38f + travel, center.y - r * .18f),
                            Size(stroke * 1.4f, r * .36f), CornerRadius(stroke))
                    }
                    drawCircle(VaultGold.copy(alpha = .79f), r * 1.01f, style = Stroke(stroke))
                }
                Text(label, color = Color(0xFFF7F1E7), style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

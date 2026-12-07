package com.exmore.app.vault

import android.animation.ValueAnimator
import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.exmore.app.R

/** Presentation only. Called exclusively from the established unlocked branch. */
@Composable
internal fun VaultUnlockedEntrance(
    skip: Boolean,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val motionEnabled = remember(context) {
        val accessibility = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        accessibility?.isTouchExplorationEnabled != true && ValueAnimator.areAnimatorsEnabled()
    }
    var finished by remember { mutableStateOf(false) }
    if (skip || finished || !motionEnabled) {
        content()
        return
    }

    val entrance = remember { Animatable(0f) }
    LaunchedEffect(entrance) {
        entrance.animateTo(1f, animationSpec = tween(1390, easing = LinearEasing))
        finished = true
    }

    // Records remain outside this composition. Locking still cancels it immediately.
    Surface(Modifier.fillMaxSize().testTag("vault_unlocked_entrance"), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(Modifier.fillMaxSize().premiumSurface().padding(20.dp)) {
            val art = minOf(212.dp, maxWidth * .60f, maxHeight * .51f)
            val compact = maxHeight < 305.dp
            val progress = entrance.value
            val arrival = smooth(progress / .22f)
            val turn = smooth((progress - .11f) / .41f)
            val settle = smooth((progress - .52f) / .14f)
            val wheelAngle = 127f * turn - 7f * settle
            val light = ((progress - .33f) / .34f).coerceIn(0f, 1f)
            val glint = smooth((progress - .33f) / .06f) * (1f - smooth((progress - .62f) / .06f))
            val words = smooth((progress - .55f) / .19f)
            val fade = 1f - smooth((progress - .89f) / .11f)
            val ink = premiumInk()
            val gold = premiumAccent()
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 19.dp),
            ) {
                Box(
                    modifier = Modifier.size(art).graphicsLayer {
                        alpha = fade
                        scaleX = .92f + .08f * arrival
                        scaleY = scaleX
                        translationY = (1f - arrival) * 16.dp.toPx()
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.exmore_vault_hero_motion_body),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Image(
                        painter = painterResource(R.drawable.exmore_vault_hero_motion_wheel),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            transformOrigin = TransformOrigin(59f / 128f, 65f / 128f)
                            rotationZ = wheelAngle
                        },
                    )
                    if (glint > 0f) Canvas(Modifier.fillMaxSize()) {
                        // A moving highlight follows the actual gold bezel, not the screen.
                        val rim = listOf(Offset(27f, 15f), Offset(79f, 19f), Offset(90f, 25f),
                            Offset(92f, 33f), Offset(95f, 68f))
                        for (i in 0 until 12) {
                            val t = light - i * .021f
                            if (t <= 0f || t >= 1f) continue
                            val segment = (t * (rim.size - 1)).toInt().coerceAtMost(rim.lastIndex - 1)
                            val within = t * (rim.size - 1) - segment
                            val point = rim[segment] + (rim[segment + 1] - rim[segment]) * within
                            val here = Offset(point.x * size.width / 128, point.y * size.height / 128)
                            val alpha = glint * (1f - i / 12f)
                            drawCircle(VaultGold.copy(alpha = alpha * .24f), radius = (5f - i * .23f).dp.toPx(), center = here)
                            if (i == 0) {
                                val tip = 5.dp.toPx() * glint
                                drawLine(VaultGold.copy(alpha = alpha), here - Offset(tip, 0f), here + Offset(tip, 0f), 1.dp.toPx(), StrokeCap.Round)
                                drawLine(VaultGold.copy(alpha = alpha), here - Offset(0f, tip), here + Offset(0f, tip), 1.dp.toPx(), StrokeCap.Round)
                            }
                        }
                    }
                }
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = ink)) { append("ExMore") }
                        append(" ")
                        withStyle(SpanStyle(color = gold)) { append("Vault") }
                    },
                    modifier = Modifier.graphicsLayer {
                        alpha = words * fade
                        translationY = (1f - words) * 11.dp.toPx()
                    },
                    style = (if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium)
                        .copy(textDirection = TextDirection.Ltr),
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
                Text(
                    subtitle,
                    modifier = Modifier.graphicsLayer {
                        alpha = words * fade
                        translationY = (1f - words) * 11.dp.toPx()
                    },
                    color = premiumMuted(),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
            }
        }
    }
}

private fun smooth(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

package com.exmore.app.vault

import android.animation.ValueAnimator
import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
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
        entrance.animateTo(1f, animationSpec = tween(1140, easing = LinearEasing))
        finished = true
    }

    // Records remain outside this composition. Locking still cancels it immediately.
    Surface(Modifier.fillMaxSize().testTag("vault_unlocked_entrance"), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(Modifier.fillMaxSize().premiumSurface().padding(20.dp)) {
            val art = minOf(212.dp, maxWidth * .60f, maxHeight * .51f)
            val compact = maxHeight < 305.dp
            val progress = entrance.value
            val reveal = smooth(progress / .42f)
            val words = smooth((progress - .18f) / .37f)
            val fade = 1f - smooth((progress - .84f) / .16f)
            val ink = premiumInk()
            val gold = premiumAccent()
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 19.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Image(
                        painter = painterResource(R.drawable.exmore_vault_hero),
                        contentDescription = null,
                        modifier = Modifier.size(art).graphicsLayer {
                            alpha = reveal * fade
                            scaleX = .94f + .06f * reveal
                            scaleY = scaleX
                            translationY = (1f - reveal) * 12.dp.toPx()
                        },
                    )
                }
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = ink)) { append("ExMore") }
                        append(" ")
                        withStyle(SpanStyle(color = gold)) { append("Vault") }
                    },
                    modifier = Modifier.graphicsLayer { alpha = words * fade },
                    style = (if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium)
                        .copy(textDirection = TextDirection.Ltr),
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
                Text(
                    subtitle,
                    modifier = Modifier.graphicsLayer { alpha = words * fade },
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

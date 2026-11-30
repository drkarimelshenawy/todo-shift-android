package com.exmore.app.v11.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import com.exmore.app.v11.*

@Composable
fun BoxScope.NeoTodayDecoration(today: Boolean, tomorrow: Boolean, p: NeoAppearance) {
    val color = neoHexColor(p.todayColor)
    if (today) {
        val animate = neoTodayPulseEnabled(p, LocalNeoRuntimeReduced.current, LocalNeoFocus.current)
        val alpha =
            if (animate)
                rememberInfiniteTransition(label = "todayPulse")
                    .animateFloat(
                        .25f,
                        .85f,
                        infiniteRepeatable(
                            tween(
                                when (p.todaySpeed) {
                                    NeoSpeed.SLOW -> 1800
                                    NeoSpeed.NORMAL -> 1100
                                    NeoSpeed.FAST -> 700
                                }
                            ),
                            RepeatMode.Reverse,
                        ),
                        label = "pulseAlpha",
                    )
                    .value
            else .65f
        when (p.todayStyle) {
            NeoTodayStyle.NONE -> Unit
            NeoTodayStyle.CIRCLE ->
                Canvas(
                    Modifier.align(Alignment.TopStart)
                        .padding(start = 4.dp, top = 3.dp)
                        .size(27.dp)
                ) {
                    // Open, tapered brush ring; transparent centre preserves shift colours.
                    val inset = 3.dp.toPx()
                    val oval = Size(size.width - 2 * inset, size.height - 2 * inset)
                    for (i in 0 until 40) {
                        val t = i / 39f
                        drawArc(color.copy(alpha = .45f + .45f * t),
                            -68f + i * 8f, 9f, false,
                            Offset(inset, inset), oval,
                            style = Stroke((.65f + 1.6f * kotlin.math.sin(t * Math.PI).toFloat()).dp.toPx(), cap = StrokeCap.Round))
                    }
                }
            NeoTodayStyle.GLOW,
            NeoTodayStyle.PULSE ->
                Box(
                    Modifier.fillMaxSize()
                        .border(
                            if (p.todayStyle == NeoTodayStyle.GLOW) 3.dp else 2.dp,
                            color.copy(alpha = alpha * p.todayIntensity),
                        )
                )
            NeoTodayStyle.BACKGROUND ->
                Box(
                    Modifier.fillMaxSize()
                        .background(color.copy(alpha = .05f + p.todayIntensity * .2f))
                )
            NeoTodayStyle.UNDERLINE ->
                Box(
                    Modifier.align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(color)
                )
            NeoTodayStyle.DOTS -> Text("•••", Modifier.align(Alignment.TopEnd), color = color)
            NeoTodayStyle.LABEL ->
                Text(
                    neoLabel("اليوم", "Today"),
                    Modifier.align(Alignment.TopEnd),
                    style = MaterialTheme.typography.labelSmall,
                    color = color,
                )
        }
    } else if (tomorrow && p.showTomorrow)
        Text(
            "+1",
            Modifier.align(Alignment.TopEnd),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.secondary,
        )
}

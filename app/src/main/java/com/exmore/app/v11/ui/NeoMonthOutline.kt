package com.exmore.app.v11.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.exmore.app.v11.NeoMonthGrid
import java.time.YearMonth

internal val NeoMonthOutlineInfo = SemanticsPropertyKey<String>("MonthOutline")
internal val NeoCalendarCellOpacity = SemanticsPropertyKey<Float>("CalendarCellOpacity")
internal val neoMonthOutlineWidth = 2.dp
internal const val NEO_OUTSIDE_MONTH_OPACITY = .30f

internal fun neoCalendarCellOpacity(muted: Boolean, detailMode: Int, dark: Boolean): Float =
    if (!muted) 1f else if (detailMode == 0) NEO_OUTSIDE_MONTH_OPACITY else if (dark) .72f else .5f

internal fun neoOutlineContrast(ink: Color, background: Color): Float {
    val a = ink.luminance()
    val b = background.luminance()
    return (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
}

internal fun neoMonthOutlineColor(scheme: ColorScheme): Color {
    val surfaces = listOf(scheme.surfaceContainerLow, scheme.surfaceContainer, scheme.surface)
    return listOf(scheme.primary, scheme.onSurface, scheme.onBackground).firstOrNull { ink ->
        surfaces.all { neoOutlineContrast(ink, it) >= 3f }
    } ?: neoInkOn(scheme.surfaceContainer)
}

/** Locate interior intersections in the centre of the actual row/column gaps.
 * At the outer edges, inset half the stroke so clipping cannot remove the border.
 */
internal fun neoMonthOutlinePoints(
    vertices: List<NeoMonthGrid.Vertex>,
    rows: Int,
    width: Float,
    height: Float,
    columnGap: Float,
    rowGap: Float,
    stroke: Float,
): List<Offset> {
    fun point(index: Int, count: Int, extent: Float, gap: Float): Float {
        val inset = minOf(stroke / 2f, extent / 2f)
        if (index == 0) return inset
        if (index == count) return extent - inset
        val cell = ((extent - gap * (count - 1)) / count).coerceAtLeast(0f)
        return (index * cell + (index - .5f) * gap).coerceIn(inset, extent - inset)
    }
    return vertices.map { vertex ->
        Offset(point(vertex.column, 7, width, columnGap), point(vertex.row, rows, height, rowGap))
    }
}

/** The outline is drawn once over the entire month grid. It follows this page's
 * own dates and transform, including the two calendars shown during a swipe. */
internal fun Modifier.neoMonthOutline(
    month: YearMonth, firstWeekday: Int, rtl: Boolean,
    rows: Int, columnGap: Dp, rowGap: Dp, ink: Color,
): Modifier {
    val vertices = NeoMonthGrid.outline(month, firstWeekday, rtl)
    val info = "$month|${if (rtl) "RTL" else "LTR"}|${vertices.joinToString(";") { "${it.column},${it.row}" }}"
    return semantics { this[NeoMonthOutlineInfo] = info }
        .drawWithCache {
            val stroke = neoMonthOutlineWidth.toPx()
            val points = neoMonthOutlinePoints(vertices, rows, size.width, size.height,
                columnGap.roundToPx().toFloat(), rowGap.roundToPx().toFloat(), stroke)
            val path = Path().apply {
                moveTo(points.first().x, points.first().y)
                points.drop(1).forEach { lineTo(it.x, it.y) }
                close()
            }
            onDrawWithContent {
                drawContent()
                if (size.width >= stroke && size.height >= stroke) {
                    drawPath(path, ink, style = Stroke(width = stroke, join = StrokeJoin.Miter))
                }
            }
        }
}

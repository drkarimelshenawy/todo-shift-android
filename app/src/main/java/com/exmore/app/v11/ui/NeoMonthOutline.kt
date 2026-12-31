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

/** Tangent points for a round corner; collinear unit grid edges are collapsed
 * first so long outer edges can follow the parent card's radius. */
internal data class NeoOutlineCorner(val vertex: Offset, val enter: Offset, val exit: Offset)

internal fun neoRoundedMonthCorners(
    points: List<Offset>, width: Float, height: Float, stroke: Float,
    outerRadius: Float, stepRadius: Float,
): List<NeoOutlineCorner> {
    val turns = points.filterIndexed { i, p ->
        val prev = points[(i + points.size - 1) % points.size]
        val next = points[(i + 1) % points.size]
        !(prev.x == p.x && p.x == next.x || prev.y == p.y && p.y == next.y)
    }
    return turns.mapIndexed { i, p ->
        val before = turns[(i + turns.size - 1) % turns.size] - p
        val after = turns[(i + 1) % turns.size] - p
        val a = before.getDistance()
        val b = after.getDistance()
        val inset = stroke / 2f
        val atSide = p.x <= inset || p.x >= width - inset
        val atTopOrBottom = p.y <= inset || p.y >= height - inset
        val desired = if (atSide && atTopOrBottom) outerRadius else stepRadius
        val radius = minOf(desired, a / 2f, b / 2f).coerceAtLeast(0f)
        NeoOutlineCorner(p,
            if (a > 0f) p + before * (radius / a) else p,
            if (b > 0f) p + after * (radius / b) else p)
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
            // The 24dp card has 5dp side/bottom padding and 1dp half-stroke.
            // Its inset circular corner is therefore 18dp. Small step corners
            // are rounded independently, without changing the underlying cells.
            val corners = neoRoundedMonthCorners(points, size.width, size.height,
                stroke, 18.dp.toPx(), 5.dp.toPx())
            val path = Path().apply {
                if (corners.isNotEmpty()) {
                    moveTo(corners.first().enter.x, corners.first().enter.y)
                    corners.forEach { corner ->
                        lineTo(corner.enter.x, corner.enter.y)
                        // Circular quarter-arc approximation, not a clipped miter.
                        val c1 = corner.enter + (corner.vertex - corner.enter) * .55228475f
                        val c2 = corner.exit + (corner.vertex - corner.exit) * .55228475f
                        cubicTo(c1.x, c1.y, c2.x, c2.y, corner.exit.x, corner.exit.y)
                    }
                    close()
                }
            }
            onDrawWithContent {
                drawContent()
                if (size.width >= stroke && size.height >= stroke) {
                    drawPath(path, ink, style = Stroke(width = stroke, join = StrokeJoin.Round))
                }
            }
        }
}

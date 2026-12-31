package com.exmore.app.v11.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.exmore.app.v11.*
import com.exmore.app.v11.NeoMonthGrid.Vertex
import java.time.YearMonth
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class NeoMonthOutlineTest {
    @Test fun everyMonthAndWeekStartHaveOneClosedPerimeterAroundExactlyTheirDays() {
        val rowCounts = mutableSetOf<Int>()
        for (year in 1996..2032) for (m in 1..12) for (weekday in 1..7) {
            val month = YearMonth.of(year, m)
            val dates = NeoMonthGrid.dates(month, weekday)
            rowCounts.add(dates.size / 7)
            val occupied = dates.mapIndexedNotNull { i, date ->
                if (YearMonth.from(date) == month) i % 7 to i / 7 else null
            }.toSet()
            val expected = mutableSetOf<Set<Vertex>>()
            for ((col, row) in occupied) {
                if ((col to (row - 1)) !in occupied) expected.add(setOf(Vertex(col,row),Vertex(col+1,row)))
                if (((col + 1) to row) !in occupied) expected.add(setOf(Vertex(col+1,row),Vertex(col+1,row+1)))
                if ((col to (row + 1)) !in occupied) expected.add(setOf(Vertex(col,row+1),Vertex(col+1,row+1)))
                if (((col - 1) to row) !in occupied) expected.add(setOf(Vertex(col,row),Vertex(col,row+1)))
            }
            val path = NeoMonthGrid.outline(month, weekday)
            val edges = path.zipWithNext() + (path.last() to path.first())
            assertEquals("$month/$weekday exterior only", expected, edges.map { setOf(it.first,it.second) }.toSet())
            assertEquals("No repeated vertices", path.size, path.toSet().size)
            assertEquals("No repeated edges", expected.size, edges.size)
            val area2 = abs(edges.sumOf { (a,b) -> a.column*b.row - b.column*a.row })
            assertEquals("No days outside month enclosed", month.lengthOfMonth()*2, area2)
            assertEquals(path.map { Vertex(7-it.column,it.row) }, NeoMonthGrid.outline(month,weekday,true))
        }
        assertEquals(setOf(4,5,6), rowCounts)
    }

    @Test fun referenceDecemberMonthHasStepsAtBothEnds() {
        val path = NeoMonthGrid.outline(YearMonth.of(2026,12), 6)
        assertTrue(path.containsAll(listOf(Vertex(3,0),Vertex(7,0),Vertex(7,4),
            Vertex(6,4),Vertex(6,5),Vertex(0,5),Vertex(0,1),Vertex(3,1))))
        assertFalse(path.contains(Vertex(0,0)))
        assertFalse(path.contains(Vertex(7,5)))
    }

    @Test fun strokeSpansTheGapsAndStaysInsideTheDrawingArea() {
        val month = YearMonth.of(2026,12)
        val vertices = NeoMonthGrid.outline(month,6)
        val points = neoMonthOutlinePoints(vertices, 5, 712f, 512f, 2f, 3f, 2f)
        assertEquals(2.dp, neoMonthOutlineWidth)
        assertEquals(Offset(305f,1f), points[vertices.indexOf(Vertex(3,0))])
        assertEquals(Offset(711f,410.5f), points[vertices.indexOf(Vertex(7,4))])
        assertEquals(Offset(1f,511f), points[vertices.indexOf(Vertex(0,5))])
        assertTrue(points.all { it.x in 1f..711f && it.y in 1f..511f })
        val mirror = neoMonthOutlinePoints(NeoMonthGrid.outline(month,6,true),5,712f,512f,2f,3f,2f)
        points.zip(mirror).forEach { (a,b) ->
            assertEquals(712f - a.x, b.x, .001f)
            assertEquals(a.y,b.y,.001f)
        }
    }

    @Test fun outlineColorContrastsAcrossAllPalettesBrightnessModesAndCustomAccents() {
        for (palette in NeoPalette.entries) for (mode in NeoBrightness.entries)
            for (systemDark in listOf(false,true)) for (accent in listOf("", "#000000", "#FFFFFF")) {
                val scheme = neoColorScheme(NeoAppearance(palette=palette,brightness=mode,accentHex=accent),systemDark)
                val ink = neoMonthOutlineColor(scheme)
                assertTrue(listOf(scheme.primary,scheme.onSurface,scheme.onBackground).contains(ink))
                for (surface in listOf(scheme.surfaceContainerLow,scheme.surfaceContainer,scheme.surface))
                    assertTrue("$palette/$mode/$accent", neoOutlineContrast(ink,surface) >= 3f)
            }
    }

    @Test fun monthOpacityIsIndependentOfThemeAndDoesNotChangeWeekOrDay() {
        for (dark in listOf(false,true)) {
            assertEquals(.30f, neoCalendarCellOpacity(true,0,dark), 0f)
            assertEquals(1f, neoCalendarCellOpacity(false,0,dark), 0f)
            for (mode in 1..2) assertEquals(if (dark) .72f else .5f, neoCalendarCellOpacity(true,mode,dark), 0f)
        }
    }
    @Test fun roundedPerimeterFollowsCardCornersAndIsMirroredWithoutClipping() {
        for (month in listOf(YearMonth.of(2026,2), YearMonth.of(2026,11), YearMonth.of(2026,8), YearMonth.of(2026,12))) {
            for (weekday in 1..7) {
                val rows = NeoMonthGrid.dates(month, weekday).size / 7
                fun corners(rtl: Boolean) = neoRoundedMonthCorners(
                    neoMonthOutlinePoints(NeoMonthGrid.outline(month, weekday, rtl),
                        rows, 350f, 480f, 2f, 3f, 2f), 350f, 480f, 2f, 18f, 5f)
                val left = corners(false)
                val right = corners(true)
                assertTrue(left.size >= 4)
                assertEquals(left.size, right.size)
                left.zip(right).forEach { (a,b) ->
                    listOf(a.vertex to b.vertex, a.enter to b.enter, a.exit to b.exit).forEach { (p,q) ->
                        assertEquals(350f - p.x, q.x, .001f)
                        assertEquals(p.y, q.y, .001f)
                        assertTrue(p.x in 1f..349f && p.y in 1f..479f)
                    }
                    val radius = (a.enter - a.vertex).getDistance()
                    val outer = a.vertex.x in listOf(1f,349f) && a.vertex.y in listOf(1f,479f)
                    assertEquals(if (outer) 18f else 5f, radius, .001f)
                    assertEquals(radius, (a.exit - a.vertex).getDistance(), .001f)
                }
            }
        }
    }
}

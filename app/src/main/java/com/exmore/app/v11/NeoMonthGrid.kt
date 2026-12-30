package com.exmore.app.v11

import java.time.LocalDate
import java.time.YearMonth

/** Calendar geometry shared by Compose and RemoteViews, independent of layout direction. */
object NeoMonthGrid {
    data class Edges(val top: Boolean, val bottom: Boolean, val start: Boolean, val end: Boolean)
    fun start(month: YearMonth, firstWeekday: Int): LocalDate = month.atDay(1).let {
        it.minusDays(((it.dayOfWeek.value - firstWeekday.coerceIn(1,7) + 7) % 7).toLong())
    }
    fun dates(month: YearMonth, firstWeekday: Int): List<LocalDate> {
        val start = start(month, firstWeekday)
        val offset = java.time.temporal.ChronoUnit.DAYS.between(start,month.atDay(1)).toInt()
        val rows = (offset + month.lengthOfMonth() + 6)/7
        return List(rows*7) { start.plusDays(it.toLong()) }
    }
    fun edges(date: LocalDate, month: YearMonth, firstWeekday: Int): Edges {
        if (YearMonth.from(date) != month) return Edges(false,false,false,false)
        val col = (date.dayOfWeek.value-firstWeekday.coerceIn(1,7)+7)%7
        return Edges(YearMonth.from(date.minusDays(7))!=month,
            YearMonth.from(date.plusDays(7))!=month,
            col==0 || date.dayOfMonth==1, col==6 || date.dayOfMonth==month.lengthOfMonth())
    }

    /** A closed perimeter in grid intersections. Internal cell edges are excluded. */
    data class Vertex(val column: Int, val row: Int)

    fun outline(month: YearMonth, firstWeekday: Int, rtl: Boolean = false): List<Vertex> {
        val dates = dates(month, firstWeekday)
        val boundary = linkedMapOf<Vertex, Vertex>()
        dates.forEachIndexed { index, date ->
            if (YearMonth.from(date) != month) return@forEachIndexed
            val column = index % 7
            val row = index / 7
            val topLeft = Vertex(column, row)
            val topRight = Vertex(column + 1, row)
            val bottomRight = Vertex(column + 1, row + 1)
            val bottomLeft = Vertex(column, row + 1)
            val edge = edges(date, month, firstWeekday)
            if (edge.top) boundary[topLeft] = topRight
            if (edge.end) boundary[topRight] = bottomRight
            if (edge.bottom) boundary[bottomRight] = bottomLeft
            if (edge.start) boundary[bottomLeft] = topLeft
        }
        val first = boundary.keys.first()
        val result = mutableListOf(first)
        var next = boundary.getValue(first)
        while (next != first) {
            result.add(next)
            next = boundary.getValue(next)
        }
        // Mirror only the physical columns. Dates and first weekday remain unchanged.
        return if (rtl) result.map { Vertex(7 - it.column, it.row) } else result
    }
}


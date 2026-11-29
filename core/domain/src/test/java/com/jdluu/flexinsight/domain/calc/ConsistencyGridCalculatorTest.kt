package com.jdluu.flexinsight.domain.calc

import com.jdluu.flexinsight.domain.model.DayInfo
import java.time.LocalDate
import java.time.Month
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsistencyGridCalculatorTest {

    private val zone = ZoneOffset.UTC

    private fun days(endInclusive: LocalDate, count: Int): List<DayInfo> =
        (count - 1 downTo 0).map { back ->
            val date = endInclusive.minusDays(back.toLong())
            DayInfo(
                name = date.dayOfWeek.name.take(3),
                date = date.dayOfMonth,
                timestamp = date.atStartOfDay(zone).toInstant().toEpochMilli(),
                hasWorkout = false,
                isCompleted = false,
                workoutCount = 0
            )
        }

    @Test
    fun `labels the three months a 13-week window ending Nov 28 actually covers`() {
        // Regression: the grid used to print AUG/SEP/OCT on Nov 28, dropping November.
        val grid = ConsistencyGridCalculator.build(days(LocalDate.of(2026, 11, 28), 91), zone)

        assertEquals(listOf(Month.SEPTEMBER, Month.OCTOBER, Month.NOVEMBER), grid.monthLabels.map { it.month })
    }

    @Test
    fun `each month label sits on the week containing its first day`() {
        val grid = ConsistencyGridCalculator.build(days(LocalDate.of(2026, 11, 28), 91), zone)

        grid.monthLabels.forEach { label ->
            val firstOfMonth = grid.columns[label.column].filterNotNull().map {
                LocalDate.ofEpochDay(it.timestamp / 86_400_000L)
            }
            assertTrue(firstOfMonth.any { it.dayOfMonth == 1 && it.month == label.month })
        }
    }

    @Test
    fun `today lands in the last column on its weekday row`() {
        val today = LocalDate.of(2026, 11, 28) // Saturday
        val grid = ConsistencyGridCalculator.build(days(today, 91), zone)

        val lastColumn = grid.columns.last()
        assertEquals(28, lastColumn[5]?.date)
        assertNull(lastColumn[6]) // Sunday has not happened yet
    }

    @Test
    fun `a partial leading month is labelled only when there is room`() {
        // Window starts Tue Sep 1: September begins in column 0, no extra leading label.
        val grid = ConsistencyGridCalculator.build(days(LocalDate.of(2026, 11, 28), 89), zone)
        assertEquals(Month.SEPTEMBER, grid.monthLabels.first().month)
        assertEquals(grid.monthLabels.map { it.column }.distinct(), grid.monthLabels.map { it.column })
    }

    @Test
    fun `empty input gives an empty grid`() {
        val grid = ConsistencyGridCalculator.build(emptyList(), zone)

        assertTrue(grid.columns.isEmpty())
        assertTrue(grid.monthLabels.isEmpty())
    }
}

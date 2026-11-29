package com.jdluu.flexinsight.domain.calc

import com.jdluu.flexinsight.domain.model.DayInfo
import java.time.Instant
import java.time.Month
import java.time.ZoneId

/** A week-per-column training calendar: [columns] hold Monday..Sunday, null where no day falls. */
data class ConsistencyGrid(
    val columns: List<List<DayInfo?>>,
    val monthLabels: List<MonthLabel>
)

/** A month name to draw above [column], the week in which that month begins. */
data class MonthLabel(val column: Int, val month: Month)

/**
 * Lays consecutive days (oldest first, ending today) into week columns, most recent week last,
 * and decides where month labels go.
 */
object ConsistencyGridCalculator {

    const val WEEKS = 13
    const val DAYS_PER_WEEK = 7

    /** A label closer than this many columns to the next one would overlap it. */
    private const val MIN_LABEL_GAP_COLUMNS = 3

    fun build(days: List<DayInfo>, zone: ZoneId, weeks: Int = WEEKS): ConsistencyGrid {
        val recent = days.takeLast(weeks * DAYS_PER_WEEK)
        if (recent.isEmpty()) return ConsistencyGrid(emptyList(), emptyList())

        val grid = Array(weeks) { arrayOfNulls<DayInfo>(DAYS_PER_WEEK) }
        var column = weeks - 1
        var row = recent.last().dayOfWeek(zone) - 1 // Monday = 0
        for (index in recent.indices.reversed()) {
            if (column < 0) break
            grid[column][row] = recent[index]
            row--
            if (row < 0) {
                row = DAYS_PER_WEEK - 1
                column--
            }
        }

        return ConsistencyGrid(
            columns = grid.map { it.toList() },
            monthLabels = monthLabels(grid, zone)
        )
    }

    private fun monthLabels(grid: Array<Array<DayInfo?>>, zone: ZoneId): List<MonthLabel> {
        // A month is labelled on the week that contains its 1st.
        val starts = grid.indices.mapNotNull { column ->
            grid[column].firstOrNull { it != null && it.localDate(zone).dayOfMonth == 1 }
                ?.let { MonthLabel(column, it.localDate(zone).month) }
        }

        // The partial month at the left edge gets a label only if it has room before the next.
        val firstDay = grid.asSequence().flatMap { it.asSequence() }.firstOrNull { it != null }
            ?: return starts
        val leading = MonthLabel(0, firstDay.localDate(zone).month)
        val nextColumn = starts.firstOrNull()?.column ?: Int.MAX_VALUE
        return if (starts.firstOrNull()?.column != 0 && nextColumn >= MIN_LABEL_GAP_COLUMNS) {
            listOf(leading) + starts
        } else {
            starts
        }
    }

    private fun DayInfo.localDate(zone: ZoneId) = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate()

    private fun DayInfo.dayOfWeek(zone: ZoneId) = localDate(zone).dayOfWeek.value
}

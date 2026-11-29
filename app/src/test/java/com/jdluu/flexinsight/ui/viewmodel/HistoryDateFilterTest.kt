package com.jdluu.flexinsight.ui.viewmodel

import com.jdluu.flexinsight.fakes.TestDefaults
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryDateFilterTest {

    private val day = 24L * 60 * 60 * 1000
    private val now = 1_000 * day
    private val workouts = listOf(1, 6, 29, 60, 120).map { daysAgo ->
        TestDefaults.workout("w$daysAgo", startTime = now - daysAgo * day)
    }

    @Test
    fun `each range keeps only workouts inside it`() {
        assertEquals(5, HistoryDateFilter.ALL_TIME.apply(workouts, now).size)
        assertEquals(listOf("w1", "w6"), HistoryDateFilter.THIS_WEEK.apply(workouts, now).map { it.id })
        assertEquals(listOf("w1", "w6", "w29"), HistoryDateFilter.THIS_MONTH.apply(workouts, now).map { it.id })
        assertEquals(4, HistoryDateFilter.LAST_3_MONTHS.apply(workouts, now).size)
    }
}

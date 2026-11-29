package com.jdluu.flexinsight.domain.calc

import org.junit.Assert.assertEquals
import org.junit.Test

class ElapsedTimeTest {

    private val now = 10_000_000_000L
    private val minute = 60_000L

    @Test
    fun `elapsed time picks the coarsest useful unit`() {
        assertEquals(Elapsed.JustNow, ElapsedTime.since(now - 59_000, now))
        assertEquals(Elapsed.Minutes(5), ElapsedTime.since(now - 5 * minute, now))
        assertEquals(Elapsed.Hours(2), ElapsedTime.since(now - 125 * minute, now))
        assertEquals(Elapsed.Days, ElapsedTime.since(now - 24 * 60 * minute, now))
    }

    @Test
    fun `a timestamp from the future reads as just now`() {
        assertEquals(Elapsed.JustNow, ElapsedTime.since(now + 5 * minute, now))
    }

    @Test
    fun `greeting periods split at noon and six`() {
        assertEquals(DayPeriod.MORNING, DayPeriod.ofHour(0))
        assertEquals(DayPeriod.MORNING, DayPeriod.ofHour(11))
        assertEquals(DayPeriod.AFTERNOON, DayPeriod.ofHour(12))
        assertEquals(DayPeriod.AFTERNOON, DayPeriod.ofHour(17))
        assertEquals(DayPeriod.EVENING, DayPeriod.ofHour(18))
    }
}

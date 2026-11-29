package com.jdluu.flexinsight.domain.calc

/** How long ago something happened, in the coarsest unit a label needs. */
sealed interface Elapsed {
    data object JustNow : Elapsed
    data class Minutes(val count: Long) : Elapsed
    data class Hours(val count: Long) : Elapsed
    /** A day or more: callers show a date instead of a count. */
    data object Days : Elapsed
}

object ElapsedTime {
    private const val MINUTE_MILLIS = 60_000L
    private const val HOUR_MILLIS = 60 * MINUTE_MILLIS
    private const val DAY_MILLIS = 24 * HOUR_MILLIS

    /** A [timestamp] in the future (clock skew) counts as just now. */
    fun since(timestamp: Long, nowMillis: Long): Elapsed {
        val diff = (nowMillis - timestamp).coerceAtLeast(0)
        return when {
            diff < MINUTE_MILLIS -> Elapsed.JustNow
            diff < HOUR_MILLIS -> Elapsed.Minutes(diff / MINUTE_MILLIS)
            diff < DAY_MILLIS -> Elapsed.Hours(diff / HOUR_MILLIS)
            else -> Elapsed.Days
        }
    }
}

/** The part of the day a greeting refers to. */
enum class DayPeriod {
    MORNING, AFTERNOON, EVENING;

    companion object {
        /** Before noon is morning, before 18:00 afternoon, the rest evening. */
        fun ofHour(hourOfDay: Int): DayPeriod = when {
            hourOfDay < 12 -> MORNING
            hourOfDay < 18 -> AFTERNOON
            else -> EVENING
        }
    }
}

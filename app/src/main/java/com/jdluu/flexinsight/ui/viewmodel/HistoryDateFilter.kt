package com.jdluu.flexinsight.ui.viewmodel

import androidx.annotation.StringRes
import com.jdluu.flexinsight.R
import com.jdluu.flexinsight.domain.model.Workout

/** The date ranges History can be narrowed to, newest data always included. */
enum class HistoryDateFilter(@StringRes val label: Int, private val days: Long?) {
    ALL_TIME(R.string.history_filter_all_time, null),
    THIS_WEEK(R.string.history_filter_this_week, 7),
    THIS_MONTH(R.string.history_filter_this_month, 30),
    LAST_3_MONTHS(R.string.history_filter_last_3_months, 90);

    fun apply(workouts: List<Workout>, nowMillis: Long): List<Workout> {
        val cutoff = days?.let { nowMillis - it * DAY_MILLIS } ?: return workouts
        return workouts.filter { it.startTime >= cutoff }
    }

    private companion object {
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
    }
}

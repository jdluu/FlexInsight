package com.jdluu.flexinsight.ui.screens.dashboard.parts

import com.jdluu.flexinsight.domain.calc.DurationCalculator

/** Formats duration in minutes as "Xm" or "Xh Xm". */
fun formatDuration(minutes: Long): String = DurationCalculator.durationLabel(minutes)

/** Formats integer with thousands separators. */
fun formatNumber(value: Int): String =
    value.toString().reversed().chunked(3).joinToString(",").reversed()

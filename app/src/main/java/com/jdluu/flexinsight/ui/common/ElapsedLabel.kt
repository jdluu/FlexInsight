package com.jdluu.flexinsight.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.jdluu.flexinsight.R
import com.jdluu.flexinsight.domain.calc.Elapsed
import com.jdluu.flexinsight.domain.calc.ElapsedTime

/** "Just now", "5m ago" or "2h ago"; anything a day or older uses [olderLabel]. */
@Composable
fun elapsedLabel(
    timestamp: Long,
    nowMillis: Long = System.currentTimeMillis(),
    olderLabel: @Composable () -> String
): String = when (val elapsed = ElapsedTime.since(timestamp, nowMillis)) {
    Elapsed.JustNow -> stringResource(id = R.string.sync_status_just_now)
    is Elapsed.Minutes -> stringResource(id = R.string.sync_status_mins_ago, elapsed.count)
    is Elapsed.Hours -> stringResource(id = R.string.sync_status_hours_ago, elapsed.count)
    Elapsed.Days -> olderLabel()
}

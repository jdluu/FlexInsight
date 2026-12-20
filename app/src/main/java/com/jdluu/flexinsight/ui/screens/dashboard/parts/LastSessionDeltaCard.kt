package com.jdluu.flexinsight.ui.screens.dashboard.parts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jdluu.flexinsight.R
import com.jdluu.flexinsight.domain.model.LastSessionDelta
import com.jdluu.flexinsight.ui.components.PlateStatusPill
import com.jdluu.flexinsight.ui.theme.FlexTheme

/**
 * Compact post-session comparison block rendered inside the consolidated Last Session card.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SessionDeltaSection(
    delta: LastSessionDelta,
    modifier: Modifier = Modifier
) {
    val hasPills = delta.prCount > 0 || delta.improvedCount > 0 || delta.stalledLifts.isNotEmpty()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (hasPills) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (delta.prCount > 0) {
                    PlateStatusPill(
                        label = pluralStringResource(
                            R.plurals.dashboard_delta_pr_count,
                            delta.prCount,
                            delta.prCount
                        ),
                        containerColor = FlexTheme.colors.recoveredContainer,
                        contentColor = FlexTheme.colors.onRecoveredContainer,
                        icon = Icons.Outlined.EmojiEvents
                    )
                }

                if (delta.improvedCount > 0) {
                    PlateStatusPill(
                        label = pluralStringResource(
                            R.plurals.dashboard_delta_improved_count,
                            delta.improvedCount,
                            delta.improvedCount
                        ),
                        containerColor = FlexTheme.colors.recoveredContainer,
                        contentColor = FlexTheme.colors.onRecoveredContainer,
                        icon = Icons.AutoMirrored.Outlined.TrendingUp
                    )
                }

                if (delta.stalledLifts.isNotEmpty()) {
                    PlateStatusPill(
                        label = pluralStringResource(
                            R.plurals.dashboard_delta_stalled_count,
                            delta.stalledLifts.size,
                            delta.stalledLifts.size
                        ),
                        containerColor = FlexTheme.colors.moderateContainer,
                        contentColor = FlexTheme.colors.onModerateContainer,
                        icon = Icons.AutoMirrored.Outlined.TrendingDown
                    )
                }
            }
        }

        if (delta.topPrNames.isNotEmpty()) {
            Text(
                text = stringResource(
                    R.string.dashboard_delta_pr_lifts,
                    formatLiftSummary(delta.topPrNames)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (delta.stalledLifts.isNotEmpty()) {
            Text(
                text = stringResource(
                    R.string.dashboard_delta_stalled_lifts,
                    formatLiftSummary(delta.stalledLifts)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (delta.underTrainedMuscles.isNotEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(
                    R.string.dashboard_delta_undertrained_summary,
                    delta.underTrainedMuscles.joinToString(", ") { it.displayName }
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SessionAskCoachAction(
    workoutTitle: String,
    onAskCoach: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coachDesc = stringResource(R.string.dashboard_delta_ask_coach_desc, workoutTitle)
    TextButton(
        onClick = onAskCoach,
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { contentDescription = coachDesc },
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.AutoAwesome,
            contentDescription = null,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = stringResource(id = R.string.dashboard_delta_ask_coach),
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
private fun formatLiftSummary(lifts: List<String>): String {
    val maxVisible = 3
    if (lifts.size <= maxVisible) return lifts.joinToString(", ")
    val remaining = lifts.size - maxVisible
    return lifts.take(maxVisible).joinToString(", ") +
        " " +
        pluralStringResource(R.plurals.dashboard_delta_more_suffix, remaining, remaining)
}

package com.jdluu.flexinsight.ui.screens.dashboard.parts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jdluu.flexinsight.R
import com.jdluu.flexinsight.domain.model.LastSessionDelta
import com.jdluu.flexinsight.ui.components.PlateCard
import com.jdluu.flexinsight.ui.components.PlateStatusPill
import com.jdluu.flexinsight.ui.theme.FlexTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LastSessionDeltaCard(
    delta: LastSessionDelta,
    onOpenWorkoutDetail: (String) -> Unit,
    onAskCoach: () -> Unit,
    modifier: Modifier = Modifier
) {
    val inspectDesc = stringResource(R.string.dashboard_delta_inspect_session_desc, delta.workoutTitle)
    val coachDesc = stringResource(R.string.dashboard_delta_ask_coach_desc, delta.workoutTitle)

    PlateCard(
        modifier = modifier.padding(horizontal = 16.dp),
        contentPadding = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(id = R.string.dashboard_session_delta_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = delta.workoutTitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(thickness = 1.dp, color = FlexTheme.colors.hairline)
        Spacer(modifier = Modifier.height(12.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PlateStatusPill(
                label = pluralStringResource(R.plurals.dashboard_delta_pr_count, delta.prCount, delta.prCount),
                containerColor = if (delta.prCount > 0) {
                    FlexTheme.colors.recoveredContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                contentColor = if (delta.prCount > 0) {
                    FlexTheme.colors.onRecoveredContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                icon = if (delta.prCount > 0) Icons.Outlined.EmojiEvents else null,
                borderColor = if (delta.prCount > 0) null else FlexTheme.colors.hairline
            )

            PlateStatusPill(
                label = pluralStringResource(
                    R.plurals.dashboard_delta_improved_count,
                    delta.improvedCount,
                    delta.improvedCount
                ),
                containerColor = if (delta.improvedCount > 0) {
                    FlexTheme.colors.recoveredContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                contentColor = if (delta.improvedCount > 0) {
                    FlexTheme.colors.onRecoveredContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                icon = if (delta.improvedCount > 0) Icons.AutoMirrored.Outlined.TrendingUp else null,
                borderColor = if (delta.improvedCount > 0) null else FlexTheme.colors.hairline
            )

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

        if (delta.topPrNames.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(
                    R.string.dashboard_delta_pr_lifts,
                    formatLiftSummary(delta.topPrNames)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        if (delta.stalledLifts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(
                    R.string.dashboard_delta_stalled_lifts,
                    formatLiftSummary(delta.stalledLifts)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(thickness = 1.dp, color = FlexTheme.colors.hairline)
        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = stringResource(id = R.string.dashboard_delta_undertrained_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(6.dp))

        if (delta.underTrainedMuscles.isEmpty()) {
            Text(
                text = stringResource(id = R.string.dashboard_delta_all_muscles_hit),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                delta.underTrainedMuscles.forEach { muscle ->
                    PlateStatusPill(
                        label = muscle.displayName,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        borderColor = FlexTheme.colors.hairline
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(thickness = 1.dp, color = FlexTheme.colors.hairline)
        Spacer(modifier = Modifier.height(10.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { onOpenWorkoutDetail(delta.workoutId) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = inspectDesc },
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = stringResource(id = R.string.dashboard_delta_inspect_session),
                    style = MaterialTheme.typography.labelLarge
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }

            TextButton(
                onClick = onAskCoach,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = coachDesc },
                shape = MaterialTheme.shapes.small,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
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

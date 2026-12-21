package com.jdluu.flexinsight.ui.screens.dashboard.parts

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jdluu.flexinsight.R
import com.jdluu.flexinsight.domain.model.MuscleGroup
import com.jdluu.flexinsight.domain.calc.RecoveryScoreCalculator
import com.jdluu.flexinsight.ui.components.CalibratedPlateBar
import com.jdluu.flexinsight.ui.components.MuscleHeatmap
import com.jdluu.flexinsight.ui.components.PlateCard
import com.jdluu.flexinsight.ui.components.PlateStatusPill
import com.jdluu.flexinsight.ui.components.recoveryColorFor
import com.jdluu.flexinsight.ui.components.recoveryContainerFor
import com.jdluu.flexinsight.ui.components.recoveryLabelFor
import com.jdluu.flexinsight.ui.theme.FlexTheme
import com.jdluu.flexinsight.ui.theme.PlateNumeralLarge

@Composable
fun RecoveryPreviewCard(
    muscleRecovery: Map<MuscleGroup, Float>,
    hasTrainingHistory: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strengthEntries = RecoveryScoreCalculator.strengthEntries(muscleRecovery)
    val totalStrengthGroups = strengthEntries.size.coerceAtLeast(1)
    val restedGroups = RecoveryScoreCalculator.restedGroupCount(muscleRecovery)
    val score = RecoveryScoreCalculator.overallRecoveryScore(muscleRecovery)
    val fraction = score / 100f
    val statusColor = recoveryColorFor(fraction)
    val (pillBg, pillFg) = recoveryContainerFor(fraction)
    val statusLabel = recoveryLabelFor(fraction)

    PlateCard(
        modifier = modifier.padding(horizontal = 16.dp),
        onClick = onClick,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(id = R.string.recovery_composite_readiness),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(id = R.string.recovery_open_details),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (hasTrainingHistory && strengthEntries.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.recovery_rested_count, restedGroups, totalStrengthGroups),
                    style = PlateNumeralLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.recovery_rested_label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                PlateStatusPill(
                    label = statusLabel,
                    containerColor = pillBg,
                    contentColor = pillFg
                )
            } else {
                Text(
                    text = stringResource(id = R.string.recovery_no_history_value),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (!hasTrainingHistory) {
            Text(
                text = stringResource(id = R.string.recovery_no_history_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@PlateCard
        }

        CalibratedPlateBar(
            progress = fraction,
            segments = 10,
            activeColor = statusColor,
            barHeight = 10.dp
        )

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(thickness = 1.dp, color = FlexTheme.colors.hairline)
        Spacer(modifier = Modifier.height(10.dp))

        MuscleHeatmap(
            recoveryMap = muscleRecovery,
            figureHeight = 114.dp
        )
    }
}

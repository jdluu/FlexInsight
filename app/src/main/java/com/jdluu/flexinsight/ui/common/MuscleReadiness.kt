package com.jdluu.flexinsight.ui.common

import com.jdluu.flexinsight.domain.ai.InsightPrompts
import com.jdluu.flexinsight.domain.model.MuscleGroup
import kotlin.math.roundToInt

/** Muscle groups under [threshold] recovered, as AI prompt input; most fatigued first. */
fun Map<MuscleGroup, Float>.toReadiness(threshold: Float = 0.70f): List<InsightPrompts.MuscleReadiness> =
    filterValues { it < threshold }
        .map { (group, fraction) -> InsightPrompts.MuscleReadiness(group.displayName, (fraction * 100).roundToInt()) }
        .sortedBy { it.percent }

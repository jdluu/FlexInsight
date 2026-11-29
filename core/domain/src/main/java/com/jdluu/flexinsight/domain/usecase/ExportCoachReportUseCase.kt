package com.jdluu.flexinsight.domain.usecase

import com.jdluu.flexinsight.domain.ai.AiTask
import com.jdluu.flexinsight.domain.ai.AiPrompt
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.domain.ai.FlexAIClient
import com.jdluu.flexinsight.domain.repository.StatsQueryRepository
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

class ExportCoachReportUseCase @Inject constructor(
    private val statsQueryRepository: StatsQueryRepository,
    private val buildAiContextUseCase: BuildAiContextUseCase,
    private val aiClient: FlexAIClient,
    private val calculateTrainingLoadUseCase: CalculateTrainingLoadUseCase
) {
    suspend operator fun invoke(): String {
        val dateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.getDefault())
        val sb = StringBuilder()
        sb.appendLine("# FlexInsight Weekly Coach Report")
        sb.appendLine("Generated: ${LocalDate.now().format(dateFmt)}")
        sb.appendLine()

        val stats = runCatching { statsQueryRepository.calculateStats() }.getOrNull()
        stats?.let {
            sb.appendLine("## Summary")
            sb.appendLine("- Total workouts: ${it.totalWorkouts}")
            sb.appendLine("- Total volume: ${"%.0f".format(it.totalVolume)} kg")
            sb.appendLine()
        }

        val load = calculateTrainingLoadUseCase()
        sb.appendLine("## Training load")
        sb.appendLine("- Overall: ${load.overall}/100 (${load.label})")
        sb.appendLine("- ${load.detail}")
        sb.appendLine()

        val prs = runCatching { statsQueryRepository.getPRsWithDetails(10) }.getOrDefault(emptyList())
        if (prs.isNotEmpty()) {
            sb.appendLine("## Recent PRs")
            prs.forEach { pr ->
                sb.appendLine("- ${pr.exerciseName}: ${pr.weight} kg")
            }
            sb.appendLine()
        }

        val context = buildAiContextUseCase().text
        if (aiClient.isAvailable()) {
            val prompt = AiPrompt(
                text = "## Task\nWrite this week's coaching summary in 3 paragraphs: what went well, " +
                    "what to watch, and one change for next week.",
                task = AiTask.REPORT,
                context = context
            )
            when (val ai = aiClient.generate(prompt)) {
                is Result.Success -> {
                    sb.appendLine("## AI Coach Notes")
                    sb.appendLine(ai.data)
                }
                is Result.Error -> sb.appendLine("## AI Coach Notes\nUnavailable (${ai.error.message})")
            }
        }

        return sb.toString()
    }
}

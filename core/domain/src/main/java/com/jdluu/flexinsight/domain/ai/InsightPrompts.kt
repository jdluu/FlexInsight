package com.jdluu.flexinsight.domain.ai

import java.util.Locale
import kotlin.math.roundToInt

/**
 * The prompts behind the short AI cards on Today, Recovery, History and a workout. Each one is a
 * "## Task" plus a "## Data" list, which Gemini Nano follows more reliably than prose. Weights
 * are given in the user's units, so the reply quotes them the same way the screen does.
 */
object InsightPrompts {

    data class MuscleReadiness(val name: String, val percent: Int)

    data class ExerciseSummary(val name: String, val sets: Int, val topWeightKg: Double?, val topReps: Int?)

    /** Today's tip: train (and what) or rest, from the week so far and what is still recovering. */
    fun today(
        sessionsThisWeek: Int,
        weeklyGoal: Int?,
        latestSession: String?,
        daysSinceLatest: Int?,
        recovering: List<MuscleReadiness>,
        plannedToday: String?
    ): String = buildString {
        appendLine("## Task")
        appendLine("In one or two sentences, say whether the user should train today, and if so what, or rest.")
        appendLine()
        appendLine("## Data")
        append("- Workouts completed this week: $sessionsThisWeek")
        if (weeklyGoal != null && weeklyGoal > 0) {
            append(" of a $weeklyGoal-workout weekly goal")
            if (sessionsThisWeek >= weeklyGoal) append(" (goal reached)")
        }
        appendLine()
        if (latestSession != null) {
            appendLine("- Latest workout: $latestSession, ${daysAgo(daysSinceLatest)}")
        }
        appendLine("- Still recovering: ${readinessList(recovering)}")
        append("- Planned for today: ${plannedToday ?: "nothing"}")
    }

    /** One recovery recommendation, prioritized by the least recovered muscle groups. */
    fun recovery(
        overallPercent: Int,
        recovering: List<MuscleReadiness>,
        loadScore: Int?,
        loadLabel: String?,
        sleepHoursLastNight: Double?,
        selfRating: Int
    ): String = buildString {
        appendLine("## Task")
        appendLine("Give one practical recovery recommendation for today, starting with the least recovered muscle group.")
        appendLine()
        appendLine("## Data")
        appendLine("- Overall readiness: $overallPercent%")
        appendLine("- Least recovered: ${readinessList(recovering)}")
        if (loadScore != null) appendLine("- Weekly training load: $loadScore/100 (${loadLabel.orEmpty()})")
        sleepHoursLastNight?.let { appendLine("- Sleep last night: ${String.format(Locale.US, "%.1f", it)} hours") }
        append("- Self-rated readiness: $selfRating/10")
    }

    /** How this month compares with last month, in the user's units. */
    fun monthlyProgress(
        totalWorkouts: Int,
        currentMonth: String,
        previousMonth: String,
        workoutsCurrent: Int,
        workoutsPrevious: Int,
        volumeKgCurrent: Double,
        volumeKgPrevious: Double,
        metric: Boolean
    ): String = buildString {
        appendLine("## Task")
        appendLine("In one or two sentences, tell the user how $currentMonth compares with $previousMonth so far.")
        appendLine()
        appendLine("## Data")
        appendLine("- Workouts: $currentMonth $workoutsCurrent, $previousMonth $workoutsPrevious")
        appendLine(
            "- Volume lifted: $currentMonth ${weight(volumeKgCurrent, metric)}, " +
                "$previousMonth ${weight(volumeKgPrevious, metric)}"
        )
        append("- All-time workouts: $totalWorkouts")
    }

    /** Three short points on one finished workout's intensity and volume. */
    fun workoutReflection(
        name: String,
        durationMinutes: Long,
        exercises: List<ExerciseSummary>,
        metric: Boolean
    ): String = buildString {
        appendLine("## Task")
        appendLine("Reflect on this workout's intensity and volume in exactly 3 short lines, each starting with \"- \".")
        appendLine()
        appendLine("## Workout")
        appendLine("- Name: $name")
        appendLine("- Duration: $durationMinutes min")
        exercises.forEach { ex ->
            val top = ex.topWeightKg?.takeIf { it > 0 }?.let { weightKg ->
                ", top set ${weight(weightKg, metric)}" + (ex.topReps?.let { " x $it" } ?: "")
            }.orEmpty()
            appendLine("- ${ex.name}: ${ex.sets} sets$top")
        }
    }.trimEnd()

    /**
     * Today's workout. The model may only pick from [knownExercises], the names the user already
     * logs in Hevy, so every exercise in the plan can be saved as a Hevy routine.
     */
    fun workoutPlan(
        knownExercises: List<String>,
        recovering: List<MuscleReadiness>,
        pushShare: Int?,
        pullShare: Int?,
        legsShare: Int?
    ): String = buildString {
        appendLine("## Task")
        appendLine(
            "Plan today's strength workout of 4 to ${AiWorkoutPlan.MAX_EXERCISES} exercises. " +
                "Favor the area with the smallest share of recent volume and avoid muscles still recovering."
        )
        appendLine("Use only exercise names from the list below, written exactly as listed.")
        appendLine()
        appendLine("## Recent volume split, last 4 weeks")
        if (pushShare != null && pullShare != null && legsShare != null) {
            appendLine("- Push $pushShare%, Pull $pullShare%, Legs $legsShare%")
        } else {
            appendLine("- unknown")
        }
        appendLine()
        appendLine("## Still recovering")
        appendLine("- ${readinessList(recovering)}")
        appendLine()
        appendLine("## The user's exercises")
        append(knownExercises.joinToString("\n") { "- $it" })
    }

    private fun readinessList(muscles: List<MuscleReadiness>): String =
        muscles.sortedBy { it.percent }.joinToString { "${it.name} ${it.percent}%" }.ifEmpty { "none" }

    private fun daysAgo(days: Int?): String = when (days) {
        null -> "date unknown"
        0 -> "today"
        1 -> "yesterday"
        else -> "$days days ago"
    }

    private fun weight(kg: Double, metric: Boolean): String =
        if (metric) "${String.format(Locale.US, "%,d", kg.roundToInt())} kg"
        else "${String.format(Locale.US, "%,d", (kg * KG_TO_LB).roundToInt())} lb"

    private const val KG_TO_LB = 2.20462
}

package com.jdluu.flexinsight.domain.ai

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

/**
 * Assembles the AI Trainer system prompt from pre-fetched training data.
 *
 * Pure domain class: no Android dependencies. All data is supplied via
 * [TrainingContextInput]; fetching, caching, and failure isolation live in
 * the [AiContextProvider] implementation, which delegates formatting here
 * so prompt structure is unit-testable in isolation.
 */
class PromptBuilder @Inject constructor() {

    // region Input models

    data class ExerciseCandidate(val name: String, val templateId: String)

    data class ProfileInput(
        val displayName: String,
        val weeklyGoalSessions: Int,
        /** "Metric" or anything else for imperial; mirrors UserPreferencesRepository.unitsFlow. */
        val units: String,
        val memberSinceMillis: Long?
    )

    data class BaseSummary(
        val totalVolumeKg: Double,
        val averageSessionVolumeKg: Double
    )

    data class WeeklyGoalLine(
        val completed: Int,
        val target: Int,
        val status: String
    )

    /**
     * Mirrors the original single try-block around stats, trend, and weekly goal:
     * pieces captured before a failure stay, later ones are absent.
     */
    data class TrainingSummary(
        val base: BaseSummary?,
        val fourWeekTrendPctChange: Double?,
        val weeklyGoal: WeeklyGoalLine?
    )

    data class SetData(val weightKg: Double?, val reps: Int?, val rpe: Double?)

    data class ExerciseSets(val name: String, val sets: List<SetData>)

    data class RecentWorkout(
        val startTimeMillis: Long,
        val name: String?,
        val exercises: List<ExerciseSets>
    )

    data class PersonalRecord(
        val exerciseName: String,
        val muscleGroup: String,
        val weightKg: Double,
        val dateMillis: Long
    )

    data class RecoveringMuscle(val groupName: String, val recoveryPct: Float)

    data class VolumeBalanceSplit(val push: Float, val pull: Float, val legs: Float)

    data class RoutineSection(val name: String, /** Null when routine has no exercise list; empty when all names missing. */ val exerciseNames: List<String>?)

    data class PlannedWorkoutSection(val name: String, val intensity: String?)

    data class LatestSession(val startTimeMillis: Long, val name: String?)

    data class HistorySetData(val weightKg: Double?, val reps: Int?)

    data class HistoryEntryData(
        val dateIso: String,
        val sets: List<HistorySetData>?,
        val oneRepMaxKg: Double?
    )

    sealed interface ExerciseHistoryOutcome {
        data class Success(val entries: List<HistoryEntryData>) : ExerciseHistoryOutcome
        data class Failure(val reason: String?) : ExerciseHistoryOutcome
    }

    data class ExerciseHistoryLookup(
        val exerciseName: String,
        val outcome: ExerciseHistoryOutcome
    )

    sealed interface HealthConnectInput {
        data object Disabled : HealthConnectInput
        data object Unavailable : HealthConnectInput
        data object PermissionMissing : HealthConnectInput
        data class Snapshot(
            val sleepHoursLastNight: Double?,
            val restingHeartRateBpm: Long?,
            val stepsToday: Long?,
            val activeCaloriesToday: Double?,
            val cardioSessionsThisWeek: Int
        ) : HealthConnectInput
    }

    data class TrainingContextInput(
        val workoutCount: Int,
        val profile: ProfileInput,
        val trainingSummary: TrainingSummary? = null,
        val recentWorkouts: List<RecentWorkout> = emptyList(),
        /** Sessions with a workout in the last 14 days; null skips the line. */
        val consistencySessionsLast14Days: Int? = null,
        val personalRecords: List<PersonalRecord> = emptyList(),
        /** Muscle group names with high recent volume. */
        val highVolumeMuscles: List<String> = emptyList(),
        val recoveringMuscles: List<RecoveringMuscle> = emptyList(),
        val volumeBalance: VolumeBalanceSplit? = null,
        val routines: List<RoutineSection> = emptyList(),
        val plannedToday: List<PlannedWorkoutSection> = emptyList(),
        val latestSession: LatestSession? = null,
        /** Present only when the user query matched exercises; drives live-history flag. */
        val exerciseHistoryLookups: List<ExerciseHistoryLookup> = emptyList(),
        val healthConnect: HealthConnectInput = HealthConnectInput.Disabled
    )

    data class TrainingContextOutput(
        /** The user's training data. Stable between questions so the model can cache it. */
        val text: String,
        /** Live Hevy exercise history for the current question only, or null. */
        val questionContext: String?,
        /** True when the user query triggered live Hevy exercise-history injection. */
        val usesLiveExerciseHistory: Boolean
    )

    // endregion

    fun noApiKeyContext(): String = """
        - Hevy: not connected. No workout history is available.
        - Personal coaching needs a Hevy API key, added in Settings. Until then, only general guidance is possible.
    """.trimIndent()

    fun zeroWorkoutContext(): String = """
        - Hevy: connected, 0 workouts synced so far.
        - Syncing from Settings brings in workout history for personal coaching.
    """.trimIndent()

    /**
     * Matches user query words against known exercise templates. A query word must equal a whole
     * word of the exercise name, ignoring a plural "s", so "should" never matches "Shoulder Press".
     * Words shorter than 4 characters are ignored; results are deduplicated by template id and
     * capped at two exercises.
     */
    fun matchExerciseTemplates(
        query: String,
        candidates: List<ExerciseCandidate>
    ): List<ExerciseCandidate> {
        val tokens = words(query).filter { it.length >= 4 }.map { it.removeSuffix("s") }.toSet()

        return candidates
            .filter { candidate -> words(candidate.name).any { it.removeSuffix("s") in tokens } }
            .distinctBy { it.templateId }
            .take(2)
    }

    private fun words(text: String): List<String> =
        text.lowercase(Locale.ROOT).split(Regex("\\W+")).filter { it.isNotEmpty() }

    fun buildTrainingContext(input: TrainingContextInput): TrainingContextOutput {
        val weightUnit = if (input.profile.units == "Metric") "kg" else "lbs"
        val sb = StringBuilder()
        sb.appendLine("- Total logged workouts: ${input.workoutCount}")

        appendProfile(sb, input.profile)
        appendAggregateStats(sb, input.trainingSummary, weightUnit)
        appendRecentWorkouts(sb, input.recentWorkouts, weightUnit)
        appendConsistency(sb, input.consistencySessionsLast14Days)
        appendPersonalRecords(sb, input.personalRecords, weightUnit)
        appendMuscleFatigue(sb, input.highVolumeMuscles)
        appendMuscleRecovery(sb, input.recoveringMuscles)
        appendVolumeBalance(sb, input.volumeBalance)
        appendRoutinesAndPlanned(sb, input.routines, input.plannedToday)
        appendLatestSession(sb, input.latestSession)
        appendHealthConnect(sb, input.healthConnect)

        val question = StringBuilder()
        val usesLiveApi = appendQuerySpecificHistory(question, input.exerciseHistoryLookups, weightUnit)

        return TrainingContextOutput(
            text = sb.toString().trim(),
            questionContext = question.toString().trim().takeIf { usesLiveApi },
            usesLiveExerciseHistory = usesLiveApi
        )
    }

    private fun appendProfile(sb: StringBuilder, profile: ProfileInput) {
        sb.appendLine("- Name: ${PromptSanitizer.sanitizeField(profile.displayName, PromptSanitizer.MAX_DISPLAY_NAME_LENGTH)}")
        sb.appendLine("- Preferred units: ${PromptSanitizer.sanitizeField(profile.units)}")
        sb.appendLine("- Weekly frequency goal: ${profile.weeklyGoalSessions} sessions")
        profile.memberSinceMillis?.let {
            val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.getDefault())
                .withZone(ZoneId.systemDefault())
            sb.appendLine("- Member since: ${fmt.format(Instant.ofEpochMilli(it))}")
        }
    }

    private fun appendAggregateStats(sb: StringBuilder, summary: TrainingSummary?, weightUnit: String) {
        val base = summary?.base ?: return
        sb.appendLine()
        sb.appendLine("Training summary:")
        sb.appendLine("- Total volume (all time): ${formatWeight(base.totalVolumeKg, weightUnit)}")
        sb.appendLine("- Average session volume: ${formatWeight(base.averageSessionVolumeKg, weightUnit)}")

        summary.fourWeekTrendPctChange?.let { trend ->
            val change = "%.1f".format(trend)
            sb.appendLine("- 4-week volume trend: $change% vs prior period")
        }

        summary.weeklyGoal?.let { goal ->
            sb.appendLine("- This week: ${goal.completed}/${goal.target} workouts (${PromptSanitizer.sanitizeField(goal.status)})")
        }
    }

    private fun appendRecentWorkouts(sb: StringBuilder, recent: List<RecentWorkout>, weightUnit: String) {
        if (recent.isEmpty()) return

        sb.appendLine()
        sb.appendLine("Recently completed workouts (last 7 sessions):")
        val dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.getDefault())
            .withZone(ZoneId.systemDefault())

        recent.forEachIndexed { index, workout ->
            val safeWorkoutName = workout.name?.let { PromptSanitizer.sanitizeField(it) }
            sb.appendLine("${index + 1}. ${dateFormat.format(Instant.ofEpochMilli(workout.startTimeMillis))}: $safeWorkoutName")
            workout.exercises.forEach { exercise ->
                sb.append("   * ${PromptSanitizer.sanitizeField(exercise.name)}: ")
                sb.appendLine(formatSets(exercise.sets, weightUnit))
            }
        }
    }

    private fun appendConsistency(sb: StringBuilder, sessionsLast14Days: Int?) {
        sessionsLast14Days?.let {
            sb.appendLine("- Consistency: $it workouts in the last 14 days")
        }
    }

    private fun appendPersonalRecords(sb: StringBuilder, prs: List<PersonalRecord>, weightUnit: String) {
        if (prs.isEmpty()) return

        sb.appendLine()
        sb.appendLine("Personal records:")
        val dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.getDefault())
            .withZone(ZoneId.systemDefault())
        prs.forEach { pr ->
            val date = dateFormat.format(Instant.ofEpochMilli(pr.dateMillis))
            val safeExercise = PromptSanitizer.sanitizeField(pr.exerciseName)
            val safeMuscle = PromptSanitizer.sanitizeField(pr.muscleGroup)
            sb.appendLine("- $safeExercise ($safeMuscle): ${formatWeight(pr.weightKg, weightUnit)} on $date")
        }
    }

    private fun appendMuscleFatigue(sb: StringBuilder, highVolumeMuscles: List<String>) {
        if (highVolumeMuscles.isNotEmpty()) {
            sb.appendLine("- High recent volume muscles: ${highVolumeMuscles.joinToString(", ")}")
        }
    }

    private fun appendMuscleRecovery(sb: StringBuilder, recovering: List<RecoveringMuscle>) {
        val notRecovered = recovering
            .filter { it.recoveryPct < 0.5f }
            .map { "${it.groupName} (${(it.recoveryPct * 100).toInt()}% recovered)" }
        if (notRecovered.isNotEmpty()) {
            sb.appendLine("- Muscles still recovering (<50%): ${notRecovered.joinToString(", ")}")
        }
    }

    private fun appendVolumeBalance(sb: StringBuilder, balance: VolumeBalanceSplit?) {
        balance?.let {
            sb.appendLine(
                "- Push/Pull/Legs volume split (4 wks): " +
                    "Push ${pct(it.push)}, Pull ${pct(it.pull)}, Legs ${pct(it.legs)}"
            )
        }
    }

    private fun appendRoutinesAndPlanned(
        sb: StringBuilder,
        routines: List<RoutineSection>,
        planned: List<PlannedWorkoutSection>
    ) {
        if (routines.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("Saved Hevy routines:")
            routines.take(8).forEach { routine ->
                val names = routine.exerciseNames?.joinToString { PromptSanitizer.sanitizeField(it) } ?: "—"
                sb.appendLine("- ${PromptSanitizer.sanitizeField(routine.name)}: $names")
            }
        }

        if (planned.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("Planned for today:")
            planned.forEach { p ->
                val safeIntensity = p.intensity?.let { PromptSanitizer.sanitizeField(it) } ?: "planned"
                sb.appendLine("- ${PromptSanitizer.sanitizeField(p.name)} ($safeIntensity)")
            }
        }
    }

    private fun appendLatestSession(sb: StringBuilder, latest: LatestSession?) {
        latest ?: return

        val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.getDefault())
            .withZone(ZoneId.systemDefault())
        val safeName = latest.name?.let { PromptSanitizer.sanitizeField(it) }
        sb.appendLine("- Latest session: ${fmt.format(Instant.ofEpochMilli(latest.startTimeMillis))}, $safeName")
    }

    /** Returns true when any lookup was rendered (mirrors the live-API flag). */
    private fun appendQuerySpecificHistory(
        sb: StringBuilder,
        lookups: List<ExerciseHistoryLookup>,
        weightUnit: String
    ): Boolean {
        if (lookups.isEmpty()) return false

        sb.appendLine("Recent history for the lifts in this question:")

        for (lookup in lookups) {
            val safeExerciseName = PromptSanitizer.sanitizeField(lookup.exerciseName)
            when (val outcome = lookup.outcome) {
                is ExerciseHistoryOutcome.Success -> {
                    val entries = outcome.entries.take(5)
                    if (entries.isEmpty()) {
                        sb.appendLine("- $safeExerciseName: no history entries")
                        continue
                    }
                    sb.appendLine("- $safeExerciseName:")
                    entries.forEach { entry ->
                        sb.appendLine("  ${formatHistoryEntry(entry, weightUnit)}")
                    }
                }
                is ExerciseHistoryOutcome.Failure -> {
                    val safeReason = outcome.reason?.let { PromptSanitizer.sanitizeField(it) }
                    sb.appendLine("- $safeExerciseName: history unavailable ($safeReason)")
                }
            }
        }
        return true
    }

    private fun formatHistoryEntry(entry: HistoryEntryData, weightUnit: String): String {
        val date = entry.dateIso.take(10)
        val best = entry.sets?.maxByOrNull { (it.weightKg ?: 0.0) * (it.reps ?: 0) }
        val bestStr = best?.let {
            "${formatWeight(it.weightKg ?: 0.0, weightUnit)} x ${it.reps ?: 0} reps"
        } ?: "—"
        val e1rm = entry.oneRepMaxKg?.let { "e1RM ${formatWeight(it, weightUnit)}" } ?: ""
        return "$date: best set $bestStr $e1rm".trim()
    }

    private fun formatSets(sets: List<SetData>, weightUnit: String): String =
        sets.mapNotNull { set ->
            val w = set.weightKg?.let { formatWeight(it, weightUnit) }
            val r = set.reps?.let { "${it}r" }
            val rpe = set.rpe?.let { "@RPE$it" }
            listOfNotNull(w, r, rpe).joinToString(" ").takeIf { it.isNotEmpty() }
        }.joinToString(" | ")

    private fun formatWeight(kg: Double, unit: String): String {
        val value = if (unit == "lbs") kg * 2.20462 else kg
        return "${value.toInt()} $unit"
    }

    private fun pct(value: Float) = "${(value * 100).toInt()}%"

    private fun appendHealthConnect(sb: StringBuilder, health: HealthConnectInput) {
        when (health) {
            HealthConnectInput.Disabled -> return
            HealthConnectInput.Unavailable -> {
                sb.appendLine("- Health Connect: not available on this device")
                return
            }
            HealthConnectInput.PermissionMissing -> {
                sb.appendLine("- Health Connect: enabled but permissions not granted")
                return
            }
            is HealthConnectInput.Snapshot -> {
                sb.appendLine()
                sb.appendLine("Health Connect (last 24h / week):")
                health.sleepHoursLastNight?.let {
                    sb.appendLine("- Sleep last night: ${"%.1f".format(it)} hours")
                }
                health.restingHeartRateBpm?.let {
                    sb.appendLine("- Resting heart rate: $it bpm")
                }
                health.stepsToday?.let {
                    sb.appendLine("- Steps today: $it")
                }
                health.activeCaloriesToday?.let {
                    sb.appendLine("- Active calories today: ${it.toInt()} kcal")
                }
                if (health.cardioSessionsThisWeek > 0) {
                    sb.appendLine("- Non-strength sessions this week: ${health.cardioSessionsThisWeek}")
                }
            }
        }
    }
}

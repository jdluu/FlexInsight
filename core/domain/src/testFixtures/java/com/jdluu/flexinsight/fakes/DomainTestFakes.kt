package com.jdluu.flexinsight.fakes

import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.domain.ai.AiFeatureStatus
import com.jdluu.flexinsight.domain.ai.AiPreparation
import com.jdluu.flexinsight.domain.ai.AiPrompt
import com.jdluu.flexinsight.domain.ai.AiWorkoutPlan
import com.jdluu.flexinsight.domain.ai.FlexAIClient
import com.jdluu.flexinsight.domain.model.DailyDurationData
import com.jdluu.flexinsight.domain.model.DayInfo
import com.jdluu.flexinsight.domain.model.Exercise
import com.jdluu.flexinsight.domain.model.MuscleGroup
import com.jdluu.flexinsight.domain.model.MuscleGroupProgress
import com.jdluu.flexinsight.domain.model.PRDetails
import com.jdluu.flexinsight.domain.model.PeriodComparison
import com.jdluu.flexinsight.domain.model.PlannedWorkout
import com.jdluu.flexinsight.domain.model.ProfileInfo
import com.jdluu.flexinsight.domain.model.Set
import com.jdluu.flexinsight.domain.model.SingleWorkoutStats
import com.jdluu.flexinsight.domain.model.VolumeBalance
import com.jdluu.flexinsight.domain.model.VolumeTrend
import com.jdluu.flexinsight.domain.model.WeeklyGoalProgress
import com.jdluu.flexinsight.domain.model.WeeklyProgress
import com.jdluu.flexinsight.domain.model.WeeklyVolumeData
import com.jdluu.flexinsight.domain.model.Workout
import com.jdluu.flexinsight.domain.model.WorkoutStats
import com.jdluu.flexinsight.domain.repository.StatsMutationRepository
import com.jdluu.flexinsight.domain.repository.StatsQueryRepository
import com.jdluu.flexinsight.domain.repository.WorkoutMutationRepository
import com.jdluu.flexinsight.domain.repository.WorkoutQueryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** Zero-argument defaults so fakes only need the members a given test cares about. */
object TestDefaults {
    val emptyStats = WorkoutStats(
        totalWorkouts = 0,
        totalVolume = 0.0,
        averageVolume = 0.0,
        totalSets = 0,
        totalDuration = 0L,
        averageDuration = 0L,
        bestWeekVolume = 0.0,
        bestWeekDate = null
    )

    fun workout(
        id: String,
        name: String? = "Workout $id",
        startTime: Long = 0L,
        endTime: Long? = null,
        routineId: String? = null,
        isDeleted: Boolean = false
    ) = Workout(
        id = id,
        name = name,
        startTime = startTime,
        endTime = endTime,
        notes = null,
        routineId = routineId,
        isDeleted = isDeleted
    )

    fun exercise(id: String, workoutId: String, name: String = "Exercise $id") = Exercise(
        id = id,
        workoutId = workoutId,
        exerciseTemplateId = null,
        name = name,
        notes = null,
        restDuration = null
    )

    fun set(
        id: String,
        exerciseId: String,
        weight: Double? = null,
        reps: Int? = null,
        rpe: Double? = null,
        number: Int = 1
    ) = Set(
        id = id,
        exerciseId = exerciseId,
        number = number,
        weight = weight,
        reps = reps,
        rpe = rpe,
        distance = null,
        duration = null,
        restDuration = null,
        notes = null
    )
}

class FakeWorkoutRepository : WorkoutQueryRepository, WorkoutMutationRepository {
    /** Backed by StateFlow so tests can emit values and observe them with Turbine. */
    val workoutsFlow = MutableStateFlow<List<Workout>>(emptyList())

    val exercisesByWorkout = mutableMapOf<String, List<Exercise>>()
    val setsByExercise = mutableMapOf<String, List<Set>>()
    var workoutByIdToReturn: Workout? = null

    override fun getWorkouts(): Flow<List<Workout>> = workoutsFlow

    override suspend fun getExercisesByWorkoutId(workoutId: String): List<Exercise> =
        exercisesByWorkout[workoutId] ?: emptyList()

    override suspend fun getSetsByExerciseId(exerciseId: String): List<Set> =
        setsByExercise[exerciseId] ?: emptyList()

    override fun invalidateApiService() {}
    override fun getRecentWorkouts(limit: Int): Flow<List<Workout>> = workoutsFlow.map { it.take(limit) }
    override suspend fun getWorkoutById(workoutId: String): Result<Workout> =
        workoutByIdToReturn?.let { Result.Success(it) }
            ?: Result.Error(ApiError.Unknown("not faked"))
    override fun getWorkoutByIdFlow(workoutId: String): Flow<Workout?> = flowOf(workoutByIdToReturn)
    override fun getWorkoutCount(): Flow<Int> = flowOf(0)
    override fun getWorkoutsByDateRange(startTimestamp: Long, endTimestamp: Long): Flow<List<Workout>> =
        flowOf(emptyList())
    override suspend fun syncWorkouts(): Result<Unit> = Result.Success(Unit)
    override suspend fun saveWorkout(workout: Workout, exercises: List<Exercise>, sets: List<Set>) {}
    override suspend fun getMostRecentSyncedTimestamp(): Long? = null
}

class FakeStatsRepository : StatsQueryRepository, StatsMutationRepository {
    var statsToReturn: WorkoutStats = TestDefaults.emptyStats
    var statsError: Exception? = null
    var goalToReturn: WeeklyGoalProgress? = WeeklyGoalProgress(0, 5, "Behind")
    var goalError: Exception? = null
    var trendToReturn: VolumeTrend = VolumeTrend(0.0, 0.0, 0.0)
    var trendError: Exception? = null
    var consistencyToReturn: List<DayInfo> = emptyList()
    var consistencyError: Exception? = null
    var muscleGroupProgressToReturn: List<MuscleGroupProgress> = emptyList()
    var weeklyProgressToReturn: List<WeeklyProgress> = emptyList()
    var prsToReturn: List<PRDetails> = emptyList()
    var recoveryToReturn: Map<MuscleGroup, Float> = emptyMap()

    val requestedMuscleGroupWeeks = mutableListOf<Int>()
    val requestedWeeklyProgressWeeks = mutableListOf<Int>()
    val requestedPrLimits = mutableListOf<Int>()
    val requestedConsistencyDays = mutableListOf<Int>()

    override suspend fun calculateStats(): WorkoutStats {
        statsError?.let { throw it }
        return statsToReturn
    }

    override suspend fun getMuscleGroupProgress(weeks: Int): List<MuscleGroupProgress> {
        requestedMuscleGroupWeeks += weeks
        return muscleGroupProgressToReturn
    }

    override suspend fun getWeeklyProgress(weeks: Int): List<WeeklyProgress> {
        requestedWeeklyProgressWeeks += weeks
        return weeklyProgressToReturn
    }

    override suspend fun getPRsWithDetails(limit: Int): List<PRDetails> {
        requestedPrLimits += limit
        return prsToReturn
    }

    override suspend fun getMuscleRecoveryStatus(): Map<MuscleGroup, Float> = recoveryToReturn

    override fun invalidateStatsCache() {}
    override suspend fun recomputePersonalRecords() {}
    override suspend fun calculateWorkoutStats(workout: Workout): SingleWorkoutStats =
        SingleWorkoutStats(0, 0, 0.0)
    override fun getRecentPRs(limit: Int): Flow<List<Set>> = flowOf(emptyList())
    override suspend fun getAllPRsWithDetails(): List<PRDetails> = emptyList()
    override suspend fun calculateVolumeTrend(weeks: Int): VolumeTrend {
        trendError?.let { throw it }
        return trendToReturn
    }
    override suspend fun getPeriodComparison(): PeriodComparison? = null
    override suspend fun getWeeklyVolumeData(weeks: Int): List<WeeklyVolumeData> = emptyList()
    override suspend fun getDurationTrend(weeks: Int): List<DailyDurationData> = emptyList()
    override suspend fun getWeeklyGoalProgress(target: Int): WeeklyGoalProgress {
        goalError?.let { throw it }
        return goalToReturn ?: throw IllegalStateException("No goal configured")
    }
    override suspend fun getWeekCalendarData(): List<DayInfo> = emptyList()
    override suspend fun getPlannedWorkoutsForDay(timestamp: Long): List<PlannedWorkout> = emptyList()
    override suspend fun getVolumeBalance(weeks: Int): VolumeBalance = VolumeBalance(0f, 0f, 0f, 0f)
    override suspend fun getMemberSinceDate(): Long? = null
    override suspend fun calculateAccountAgeDays(): Int = 0
    override suspend fun getProfileInfo(hasApiKey: Boolean): ProfileInfo =
        ProfileInfo(null, null, hasApiKey, 0, 0)
    override suspend fun getConsistencyData(days: Int): List<DayInfo> {
        requestedConsistencyDays += days
        consistencyError?.let { throw it }
        return consistencyToReturn
    }
}

class FakeFlexAIClient : FlexAIClient {
    var available: Boolean = true
    var response: Result<String> = Result.Success("AI says hi")

    /** The text of every prompt sent, in order. */
    val prompts = mutableListOf<String>()
    val sentPrompts = mutableListOf<AiPrompt>()

    override suspend fun isAvailable(): Boolean = available
    override suspend fun getFeatureStatus(): AiFeatureStatus =
        if (available) AiFeatureStatus.Ready else AiFeatureStatus.Unavailable
    override val status: Flow<AiFeatureStatus> get() = kotlinx.coroutines.flow.flow { emit(getFeatureStatus()) }
    override suspend fun modelName(): String? = null
    override fun prepare(): Flow<AiPreparation> = flowOf(AiPreparation.Ready)

    override suspend fun generate(prompt: AiPrompt): Result<String> {
        prompts += prompt.text
        sentPrompts += prompt
        return response
    }

    var planResult: Result<AiWorkoutPlan>? = null
    override suspend fun generatePlan(prompt: AiPrompt): Result<AiWorkoutPlan> {
        prompts += prompt.text
        sentPrompts += prompt
        return planResult ?: when (val r = response) {
            is Result.Success -> Result.Success(AiWorkoutPlan.parse(r.data))
            is Result.Error -> r
        }
    }
    override fun generateStream(prompt: AiPrompt): Flow<String> = emptyFlow()
}

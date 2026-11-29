package com.jdluu.flexinsight.data.sync

import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.domain.repository.ExerciseRepository
import com.jdluu.flexinsight.domain.repository.RoutineRepository
import com.jdluu.flexinsight.domain.repository.StatsMutationRepository
import com.jdluu.flexinsight.domain.repository.WorkoutMutationRepository
import com.jdluu.flexinsight.domain.sync.HevySyncSource
import io.mockk.coEvery
import io.mockk.coVerifyOrder
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HevySyncPipelineTest {

    private fun buildSyncSource(
        templates: Result<Map<String, String>> = Result.Success(emptyMap()),
        workouts: Result<Unit> = Result.Success(Unit),
        routines: Result<Unit> = Result.Success(Unit)
    ): Pair<HevySyncSource, StatsMutationRepository> {
        val exerciseRepository = mockk<ExerciseRepository>()
        coEvery { exerciseRepository.getExerciseTemplateMapping() } returns templates
        val workoutMutationRepository = mockk<WorkoutMutationRepository>()
        coEvery { workoutMutationRepository.syncWorkouts() } returns workouts
        val routineRepository = mockk<RoutineRepository>()
        coEvery { routineRepository.syncRoutines() } returns routines
        val statsMutationRepository = mockk<StatsMutationRepository>(relaxed = true)

        val impl = HevySyncPipeline(
            exerciseRepository = exerciseRepository,
            workoutMutationRepository = workoutMutationRepository,
            routineRepository = routineRepository,
            statsMutationRepository = statsMutationRepository
        )
        return impl to statsMutationRepository
    }

    @Test
    fun `syncAll succeeds and invalidates stats cache when all sub-syncs succeed`() = runTest {
        val (source, stats) = buildSyncSource()

        val result = source.syncAll()

        assertTrue(result is Result.Success)
        coVerifyOrder {
            stats.recomputePersonalRecords()
            stats.invalidateStatsCache()
        }
    }

    @Test
    fun `syncAll propagates single sub-sync error unchanged`() = runTest {
        val (source, stats) = buildSyncSource(workouts = Result.Error(ApiError.NetworkError.NoConnection))

        val result = source.syncAll()

        assertTrue(result is Result.Error)
        assertEquals("No internet connection available", (result as Result.Error).error.message)
        // Workouts from the steps that succeeded must not hide behind stale cached stats.
        verify(exactly = 1) { stats.invalidateStatsCache() }
    }

    @Test
    fun `syncAll aggregates multiple sub-sync errors`() = runTest {
        val (source, stats) = buildSyncSource(
            templates = Result.Error(ApiError.NetworkError.ConnectionError()),
            routines = Result.Error(ApiError.ServerError.InternalServerError)
        )

        val result = source.syncAll()

        assertTrue(result is Result.Error)
        val message = (result as Result.Error).error.message!!
        assertTrue(message.startsWith("Sync failed:"))
        assertTrue(message.contains("Unable to connect to server"))
        assertTrue(message.contains("Internal server error"))
        verify(exactly = 1) { stats.invalidateStatsCache() }
    }
}

package com.jdluu.flexinsight.ui.viewmodel

import com.jdluu.flexinsight.fakes.FakeUserPreferencesRepository
import com.jdluu.flexinsight.fakes.TestDefaults
import com.jdluu.flexinsight.fakes.ScriptableWorkoutRepository
import com.jdluu.flexinsight.domain.usecase.BuildWorkoutPlanPromptUseCase
import com.jdluu.flexinsight.domain.ai.AiWorkoutPlan
import com.jdluu.flexinsight.domain.ai.AiFeatureStatus
import app.cash.turbine.TurbineTestContext
import app.cash.turbine.test
import com.jdluu.flexinsight.domain.ai.AiTask
import com.jdluu.flexinsight.R
import com.jdluu.flexinsight.TestApplication
import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.domain.model.DayInfo
import com.jdluu.flexinsight.domain.model.PlannedWorkout
import com.jdluu.flexinsight.domain.model.VolumeBalance
import com.jdluu.flexinsight.fakes.OneShotFakeAiClient
import com.jdluu.flexinsight.fakes.ScriptableExerciseRepository
import com.jdluu.flexinsight.fakes.ScriptableRoutineRepository
import com.jdluu.flexinsight.fakes.ScriptableStatsRepository
import com.jdluu.flexinsight.testing.MainDispatcherRule
import com.jdluu.flexinsight.ui.common.LoadingState
import com.jdluu.flexinsight.ui.common.UiText
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = TestApplication::class)
class PlannerViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var statsRepository: ScriptableStatsRepository
    private lateinit var routineRepository: ScriptableRoutineRepository
    private lateinit var exerciseRepository: ScriptableExerciseRepository
    private lateinit var aiClient: OneShotFakeAiClient
    private val workoutRepository = ScriptableWorkoutRepository()
    private val userPreferences = FakeUserPreferencesRepository()

    /** Backing store behind statsRepository.plannedForDay so reloads observe mutations. */
    private val plannedByDay = mutableMapOf<Long, List<PlannedWorkout>>()

    private val todayStart: Long =
        LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val dayMs = 24L * 60 * 60 * 1000

    @Before
    fun setUp() {
        statsRepository = ScriptableStatsRepository()
        routineRepository = ScriptableRoutineRepository()
        exerciseRepository = ScriptableExerciseRepository()
        aiClient = OneShotFakeAiClient(available = false)
        // The plan may only use exercises the user logs; these are the ones the plans below name.
        workoutRepository.recentWorkouts = listOf(TestDefaults.workout("w1"))
        workoutRepository.exercisesByWorkoutId = mapOf(
            "w1" to listOf(
                TestDefaults.exercise("e1", "w1", "Bench Press"),
                TestDefaults.exercise("e2", "w1", "Mystery Machine")
            )
        )

        statsRepository.weekCalendar = listOf(
            DayInfo("Mon", 1, todayStart - dayMs, hasWorkout = true, isCompleted = true, workoutCount = 1),
            DayInfo("Tue", 2, todayStart, hasWorkout = true, isCompleted = false, workoutCount = 2),
            DayInfo("Wed", 3, todayStart + dayMs, hasWorkout = false, isCompleted = false, workoutCount = 0)
        )
        statsRepository.plannedForDay = { timestamp -> plannedByDay[timestamp].orEmpty() }
        statsRepository.volumeBalance = VolumeBalance(0.5f, 0.25f, 0.25f, 0f)
        plannedByDay[todayStart - dayMs] = listOf(plannedWorkout("pw-yesterday", "Yesterday Session"))
        plannedByDay[todayStart] = listOf(plannedWorkout("pw-today", "Today Session"))
        plannedByDay[todayStart + dayMs] = listOf(plannedWorkout("pw-tomorrow", "Tomorrow Session"))
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    private fun buildViewModel(): PlannerViewModel = mainDispatcher.track(
        PlannerViewModel(
            statsQueryRepository = statsRepository,
            routineRepository = routineRepository,
            exerciseRepository = exerciseRepository,
            aiClient = aiClient,
            buildWorkoutPlanPrompt = BuildWorkoutPlanPromptUseCase(workoutRepository, statsRepository, exerciseRepository),
            userPreferences = userPreferences
        )
    )

    // region Initialization

    @Test
    fun `init loads planner data and selects today`() = runTest {
        val viewModel = buildViewModel()
        awaitReady(testScheduler, viewModel)

        viewModel.uiState.test {
            val state = nextMatching { it.loadingState == LoadingState.Success }
            assertEquals(3, state.weekCalendarData.size)
            assertEquals(1, state.selectedDayIndex)
            assertEquals(listOf("pw-today"), state.selectedDayWorkouts.map { it.id })
            assertEquals(VolumeBalance(0.5f, 0.25f, 0.25f, 0f), state.volumeBalance)
            assertNull(state.error)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `weekly goal progress uses the goal set in Settings`() = runTest {
        userPreferences.setWeeklyGoal(3)
        val viewModel = buildViewModel()
        awaitReady(testScheduler, viewModel)

        assertEquals(listOf(3), statsRepository.weeklyGoalTargets)
    }

    @Test
    fun `init tolerates failures in per-day planning data`() = runTest {
        statsRepository.plannedForDay = { throw java.io.IOException("planner boom") }
        val viewModel = buildViewModel()
        awaitReady(testScheduler, viewModel)

        viewModel.uiState.test {
            val state = nextMatching { it.loadingState == LoadingState.Success }
            assertTrue(state.weekCalendarData.isNotEmpty())
            assertTrue(state.selectedDayWorkouts.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    // endregion

    // region Day selection

    @Test
    fun `selectDay loads workouts for the chosen day`() = runTest {
        val viewModel = buildViewModel()
        awaitReady(testScheduler, viewModel)

        viewModel.selectDay(0)

        viewModel.uiState.test {
            val state = nextMatching { it.selectedDayIndex == 0 }
            assertEquals(listOf("pw-yesterday"), state.selectedDayWorkouts.map { it.id })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `selectDay ignores out of range indexes`() = runTest {
        val viewModel = buildViewModel()
        awaitReady(testScheduler, viewModel)

        viewModel.selectDay(42)

        assertEquals(1, viewModel.uiState.value.selectedDayIndex)
    }

    // endregion

    // region Workout completion (view-only gating)

    // endregion

    // region Rescheduling

    // endregion

    // region AI plan generation and push-to-Hevy

    @Test
    fun `generateAIWorkout explains unavailable ai without calling model`() = runTest {
        val viewModel = buildViewModel()
        awaitReady(testScheduler, viewModel)

        viewModel.generateAIWorkout()

        viewModel.uiState.test {
            val state = nextMatching { it.aiPlanError != null }
            assertEquals(UiText.Resource(R.string.planner_ai_unavailable), state.aiPlanError)
            assertNull(state.aiPlan)
            assertFalse(state.isGeneratingPlan)
            cancelAndIgnoreRemainingEvents()
        }
        assertTrue(aiClient.prompts.isEmpty())
    }

    @Test
    fun `generateAIWorkout plans from the volume split and shows the typed plan`() = runTest {
        val viewModel = buildViewModel()
        awaitReady(testScheduler, viewModel)
        aiClient.available = true
        aiClient.planResult = Result.Success(
            AiWorkoutPlan(
                listOf(AiWorkoutPlan.PlannedExercise("Bench Press", 3, 8), AiWorkoutPlan.PlannedExercise("Pull", 3, 8))
            )
        )

        viewModel.generateAIWorkout()

        viewModel.uiState.test {
            val state = nextMatching { it.aiPlan != null }
            assertFalse(state.isGeneratingPlan)
            assertEquals(listOf("Bench Press - 3 x 8"), state.aiPlan!!.asLines())
            cancelAndIgnoreRemainingEvents()
        }
        assertTrue(aiClient.prompts.single().contains("pressing 50%, pulling 25%, legs 25%"))
        assertEquals(AiTask.PLAN, aiClient.sentPrompts.single().task)
    }

    @Test
    fun `a failed plan shows an error and no plan`() = runTest {
        val viewModel = buildViewModel()
        awaitReady(testScheduler, viewModel)
        aiClient.available = true
        aiClient.planResult = Result.Error(ApiError.OnDeviceAi(ApiError.OnDeviceAi.Reason.EMPTY_RESPONSE))

        viewModel.generateAIWorkout()

        viewModel.uiState.test {
            val state = nextMatching { it.aiPlanError != null }
            assertEquals(UiText.Resource(R.string.planner_ai_plan_failed), state.aiPlanError)
            assertNull(state.aiPlan)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the AI plan is offered once the model becomes ready`() = runTest {
        aiClient.statusFlow.value = AiFeatureStatus.Downloading
        val viewModel = buildViewModel()
        awaitReady(testScheduler, viewModel)
        assertFalse(viewModel.uiState.value.isAiAvailable)

        aiClient.statusFlow.value = AiFeatureStatus.Ready

        assertTrue(viewModel.uiState.value.isAiAvailable)
    }

    @Test
    fun `pushRoutineToHevy does nothing without an ai plan`() = runTest {
        val viewModel = buildViewModel()
        awaitReady(testScheduler, viewModel)

        viewModel.pushRoutineToHevy("My Plan")

        assertTrue(routineRepository.createdDrafts.isEmpty())
        assertEquals(SaveToHevyStatus.Idle, viewModel.uiState.value.saveToHevyStatus)
    }

    @Test
    fun `pushRoutineToHevy sends nothing when no exercise matches a Hevy template`() = runTest {
        val viewModel = buildViewModel()
        awaitReady(testScheduler, viewModel)
        aiClient.response = Result.Success("Plan:\nMystery Machine - 2x10")
        exerciseRepository.templateNameMapping = Result.Success(mapOf("tpl-bench" to "Bench Press"))
        generatePlan(viewModel)

        viewModel.pushRoutineToHevy("My Plan")
        testScheduler.advanceUntilIdle()

        assertTrue(routineRepository.createdDrafts.isEmpty())
        assertEquals(
            SaveToHevyStatus.NothingMatched(listOf("Mystery Machine")),
            viewModel.uiState.value.saveToHevyStatus
        )
    }

    @Test
    fun `pushRoutineToHevy parses matched exercises and saves routine`() = runTest {
        val viewModel = buildViewModel()
        awaitReady(testScheduler, viewModel)
        aiClient.response = Result.Success("Push plan:\nBench Press - 3x8\nMystery Machine - 2x10")
        exerciseRepository.templateNameMapping =
            Result.Success(mapOf("tpl-bench" to "Bench Press"))
        routineRepository.createResult = Result.Success("routine-9")
        generatePlan(viewModel)

        viewModel.pushRoutineToHevy("My Plan")

        viewModel.uiState.test {
            val state = nextMatching { it.saveToHevyStatus is SaveToHevyStatus.Success }
            val status = state.saveToHevyStatus as SaveToHevyStatus.Success
            assertEquals("routine-9", status.routineId)
            assertEquals(1, status.matchedCount)
            assertEquals(listOf("Mystery Machine"), status.unmatchedNames)
            cancelAndIgnoreRemainingEvents()
        }
        val draft = routineRepository.createdDrafts.single()
        assertEquals("My Plan", draft.title)
        assertEquals("tpl-bench", draft.exercises.single().exerciseTemplateId)
        assertEquals(3, draft.exercises.single().sets.size)
    }

    @Test
    fun `pushRoutineToHevy surfaces save error and clearSaveStatus resets it`() = runTest {
        val viewModel = buildViewModel()
        awaitReady(testScheduler, viewModel)
        aiClient.response = Result.Success("Bench Press - 3x8")
        exerciseRepository.templateNameMapping =
            Result.Success(mapOf("tpl-bench" to "Bench Press"))
        routineRepository.createResult = Result.Error(ApiError.ClientError.BadRequest)
        generatePlan(viewModel)

        viewModel.pushRoutineToHevy("My Plan")

        viewModel.uiState.test {
            val state = nextMatching { it.saveToHevyStatus is SaveToHevyStatus.Error }
            assertTrue((state.saveToHevyStatus as SaveToHevyStatus.Error).message.isNotEmpty())
            cancelAndIgnoreRemainingEvents()
        }

        viewModel.clearSaveStatus()
        assertEquals(SaveToHevyStatus.Idle, viewModel.uiState.value.saveToHevyStatus)
    }

    @Test
    fun `clearAIPlan resets plan and save status`() = runTest {
        val viewModel = buildViewModel()
        awaitReady(testScheduler, viewModel)
        aiClient.response = Result.Success("Bench Press - 3x8")
        generatePlan(viewModel)

        viewModel.clearAIPlan()

        assertNull(viewModel.uiState.value.aiPlan)
        assertEquals(SaveToHevyStatus.Idle, viewModel.uiState.value.saveToHevyStatus)
    }

    @Test
    fun `generateAIWorkout ignores concurrent call while isGeneratingPlan is true`() = runTest {
        val planGate = kotlinx.coroutines.CompletableDeferred<Result<AiWorkoutPlan>>()
        val gatedClient = object : com.jdluu.flexinsight.domain.ai.FlexAIClient by aiClient {
            override suspend fun generatePlan(prompt: com.jdluu.flexinsight.domain.ai.AiPrompt): Result<AiWorkoutPlan> {
                aiClient.prompts += prompt.text
                return planGate.await()
            }
        }
        val viewModel = mainDispatcher.track(
            PlannerViewModel(
                statsQueryRepository = statsRepository,
                routineRepository = routineRepository,
                exerciseRepository = exerciseRepository,
                aiClient = gatedClient,
                buildWorkoutPlanPrompt = BuildWorkoutPlanPromptUseCase(workoutRepository, statsRepository, exerciseRepository),
                userPreferences = userPreferences
            )
        )
        awaitReady(testScheduler, viewModel)
        aiClient.available = true

        viewModel.generateAIWorkout()
        assertTrue(viewModel.uiState.value.isGeneratingPlan)
        viewModel.generateAIWorkout()

        planGate.complete(Result.Success(AiWorkoutPlan(listOf(AiWorkoutPlan.PlannedExercise("Bench Press", 3, 8)))))

        assertEquals(1, aiClient.prompts.size)
        assertFalse(viewModel.uiState.value.isGeneratingPlan)
    }

    @Test
    fun `generateAIWorkout handles unexpected RuntimeException safely`() = runTest {
        val throwingClient = object : com.jdluu.flexinsight.domain.ai.FlexAIClient by aiClient {
            override suspend fun generatePlan(prompt: com.jdluu.flexinsight.domain.ai.AiPrompt): Result<AiWorkoutPlan> {
                throw NumberFormatException("Simulated overflow")
            }
        }
        val viewModel = mainDispatcher.track(
            PlannerViewModel(
                statsQueryRepository = statsRepository,
                routineRepository = routineRepository,
                exerciseRepository = exerciseRepository,
                aiClient = throwingClient,
                buildWorkoutPlanPrompt = BuildWorkoutPlanPromptUseCase(workoutRepository, statsRepository, exerciseRepository),
                userPreferences = userPreferences
            )
        )
        awaitReady(testScheduler, viewModel)
        aiClient.available = true

        viewModel.generateAIWorkout()

        assertFalse(viewModel.uiState.value.isGeneratingPlan)
        assertNull(viewModel.uiState.value.aiPlan)
        assertEquals(UiText.Resource(R.string.planner_ai_plan_failed), viewModel.uiState.value.aiPlanError)
    }

    @Test
    fun `pushRoutineToHevy ignores concurrent call while Saving`() = runTest {
        val saveGate = kotlinx.coroutines.CompletableDeferred<Result<String>>()
        val gatedRoutineRepo = object : com.jdluu.flexinsight.domain.repository.RoutineRepository by routineRepository {
            override suspend fun createRoutine(draft: com.jdluu.flexinsight.domain.model.CreateRoutineDraft): Result<String> {
                routineRepository.createdDrafts += draft
                return saveGate.await()
            }
        }
        val viewModel = mainDispatcher.track(
            PlannerViewModel(
                statsQueryRepository = statsRepository,
                routineRepository = gatedRoutineRepo,
                exerciseRepository = exerciseRepository,
                aiClient = aiClient,
                buildWorkoutPlanPrompt = BuildWorkoutPlanPromptUseCase(workoutRepository, statsRepository, exerciseRepository),
                userPreferences = userPreferences
            )
        )
        awaitReady(testScheduler, viewModel)
        aiClient.response = Result.Success("Bench Press - 3x8")
        exerciseRepository.templateNameMapping = Result.Success(mapOf("tpl-bench" to "Bench Press"))
        generatePlan(viewModel)

        viewModel.pushRoutineToHevy("My Plan")
        assertTrue(viewModel.uiState.value.saveToHevyStatus is SaveToHevyStatus.Saving)
        viewModel.pushRoutineToHevy("Duplicate Plan")

        saveGate.complete(Result.Success("routine-1"))

        assertEquals(1, routineRepository.createdDrafts.size)
        assertTrue(viewModel.uiState.value.saveToHevyStatus is SaveToHevyStatus.Success)
    }

    // endregion

    private fun plannedWorkout(id: String, name: String) = PlannedWorkout(
        id = id,
        name = name,
        duration = 60L,
        intensity = "High Intensity",
        isCompleted = false,
        routineId = "routine-1",
        exerciseCount = 4
    )

    /** Resolves the init delay(100), then polls until the load reached Success. */
    private suspend fun awaitReady(
        scheduler: kotlinx.coroutines.test.TestCoroutineScheduler,
        viewModel: PlannerViewModel
    ) {
        scheduler.advanceUntilIdle()
        val start = System.currentTimeMillis()
        while (viewModel.uiState.value.loadingState != LoadingState.Success) {
            if (System.currentTimeMillis() - start > 10_000) {
                throw AssertionError("Planner never became ready")
            }
            kotlinx.coroutines.withContext(Dispatchers.IO) { kotlinx.coroutines.delay(10) }
        }
    }

    private suspend fun generatePlan(viewModel: PlannerViewModel) {
        aiClient.available = true
        viewModel.generateAIWorkout()
        val start = System.currentTimeMillis()
        while (viewModel.uiState.value.aiPlan == null || viewModel.uiState.value.isGeneratingPlan) {
            if (System.currentTimeMillis() - start > 10_000) {
                throw AssertionError("AI plan never settled")
            }
            kotlinx.coroutines.withContext(Dispatchers.IO) { kotlinx.coroutines.delay(10) }
        }
    }

    /** Consumes emissions until one satisfies [predicate]; does not cancel the turbine. */
    private suspend fun <T> TurbineTestContext<T>.nextMatching(predicate: (T) -> Boolean): T {
        var item = awaitItem()
        while (!predicate(item)) {
            item = awaitItem()
        }
        return item
    }
}

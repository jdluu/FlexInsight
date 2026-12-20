package com.jdluu.flexinsight.ui.viewmodel

import app.cash.turbine.TurbineTestContext
import app.cash.turbine.test
import com.jdluu.flexinsight.TestApplication
import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.core.network.NetworkMonitor
import com.jdluu.flexinsight.core.network.NetworkState
import com.jdluu.flexinsight.domain.model.MuscleGroup
import com.jdluu.flexinsight.domain.model.PlannedWorkout
import com.jdluu.flexinsight.domain.model.ProfileInfo
import com.jdluu.flexinsight.domain.model.WeeklyProgress
import com.jdluu.flexinsight.domain.usecase.CalculateTrainingLoadUseCase
import com.jdluu.flexinsight.domain.usecase.DetectDeloadUseCase
import com.jdluu.flexinsight.domain.usecase.GetLastSessionDeltaUseCase
import com.jdluu.flexinsight.domain.usecase.GetMuscleRecoveryUseCase
import com.jdluu.flexinsight.domain.usecase.GetWeeklyProgressUseCase
import com.jdluu.flexinsight.domain.usecase.GetWorkoutStatsUseCase
import com.jdluu.flexinsight.fakes.FakeSyncStatusRepository
import com.jdluu.flexinsight.fakes.FakeUserPreferencesRepository
import com.jdluu.flexinsight.fakes.OneShotFakeAiClient
import com.jdluu.flexinsight.fakes.RecordingSyncCompleteListener
import com.jdluu.flexinsight.fakes.ScriptableExerciseRepository
import com.jdluu.flexinsight.fakes.ScriptableHevySyncSource
import com.jdluu.flexinsight.fakes.ScriptableProfileRepository
import com.jdluu.flexinsight.fakes.ScriptableStatsRepository
import com.jdluu.flexinsight.fakes.ScriptableWorkoutRepository
import com.jdluu.flexinsight.fakes.TestDefaults
import com.jdluu.flexinsight.fakes.healthConnectRepositoryStub
import com.jdluu.flexinsight.fakes.networkMonitorStub
import com.jdluu.flexinsight.fakes.widgetUpdaterStub
import com.jdluu.flexinsight.testing.MainDispatcherRule
import com.jdluu.flexinsight.ui.common.LoadingState
import com.jdluu.flexinsight.ui.common.UiError
import com.jdluu.flexinsight.widget.WidgetUpdater
import io.mockk.coVerify
import io.mockk.unmockkAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = TestApplication::class)
class DashboardViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var workoutRepository: ScriptableWorkoutRepository
    private lateinit var exerciseRepository: ScriptableExerciseRepository
    private lateinit var statsRepository: ScriptableStatsRepository
    private lateinit var profileRepository: ScriptableProfileRepository
    private lateinit var hevySyncSource: ScriptableHevySyncSource
    private lateinit var userPreferences: FakeUserPreferencesRepository
    private lateinit var syncStatus: FakeSyncStatusRepository
    private lateinit var syncListener: RecordingSyncCompleteListener
    private lateinit var aiClient: OneShotFakeAiClient
    private lateinit var networkMonitor: NetworkMonitor
    private lateinit var networkFlow: MutableStateFlow<NetworkState>
    private lateinit var widgetUpdater: WidgetUpdater

    @Before
    fun setUp() {
        workoutRepository = ScriptableWorkoutRepository().apply {
            recentWorkouts = listOf(TestDefaults.workout("w1", startTime = 2000L))
        }
        exerciseRepository = ScriptableExerciseRepository()
        statsRepository = ScriptableStatsRepository().apply {
            workoutStats = TestDefaults.emptyStats.copy(totalWorkouts = 7)
            weeklyProgress = List(4) { week ->
                WeeklyProgress(
                    weekStartDate = week.toLong(),
                    totalVolume = 1000.0,
                    workoutCount = 2,
                    averageVolume = 500.0
                )
            }
            muscleRecovery = mapOf(MuscleGroup.CHEST to 0.8f)
            plannedForDay = { listOf(plannedWorkout("Push Day")) }
        }
        profileRepository = ScriptableProfileRepository(
            profileInfo = ProfileInfo("Jay", 1000L, true, 7, 30)
        )
        hevySyncSource = ScriptableHevySyncSource()

        userPreferences = FakeUserPreferencesRepository()
        syncStatus = FakeSyncStatusRepository()
        syncListener = RecordingSyncCompleteListener(syncStatus)

        aiClient = OneShotFakeAiClient(available = false)
        val (monitor, flow) = networkMonitorStub(NetworkState.Unknown)
        networkMonitor = monitor
        networkFlow = flow
        widgetUpdater = widgetUpdaterStub()
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    private fun buildViewModel(): DashboardViewModel = mainDispatcher.track(
        DashboardViewModel(
            workoutQueryRepository = workoutRepository,
            statsQueryRepository = statsRepository,
            profileRepository = profileRepository,
            hevySyncSource = hevySyncSource,
            networkMonitor = networkMonitor,
            userPreferences = userPreferences,
            aiClient = aiClient,
            getWorkoutStatsUseCase = GetWorkoutStatsUseCase(statsRepository),
            getWeeklyProgressUseCase = GetWeeklyProgressUseCase(statsRepository),
            getMuscleRecoveryUseCase = GetMuscleRecoveryUseCase(statsRepository),
            calculateTrainingLoadUseCase = CalculateTrainingLoadUseCase(statsRepository, healthConnectRepositoryStub()),
            detectDeloadUseCase = DetectDeloadUseCase(statsRepository, healthConnectRepositoryStub()),
            getLastSessionDeltaUseCase = GetLastSessionDeltaUseCase(workoutRepository, exerciseRepository),
            syncStatusRepository = syncStatus,
            syncCompleteListener = syncListener,
            widgetUpdater = widgetUpdater
        )
    )

    // region Initialization

    @Test
    fun `init loads dashboard data and pushes widget metrics`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)

        viewModel.uiState.test {
            val state = nextMatching { it.loadingState == LoadingState.Success }
            assertEquals("w1", state.latestWorkout?.id)
            assertEquals("Jay", state.profileInfo?.displayName)
            assertEquals(7, state.workoutStats?.totalWorkouts)
            assertEquals(4, state.weeklyProgress.size)
            assertEquals(0.8f, state.muscleRecovery[MuscleGroup.CHEST])
            assertNotNull(state.trainingLoad)
            assertFalse(state.deloadAlert?.shouldDeload ?: true)
            assertTrue(aiClient.prompts.isEmpty())
        }

        coVerify(exactly = 1) {
            widgetUpdater.updateFromDashboard(weekSessions = 2, recoveryScore = 80, nextWorkoutLabel = "Push Day")
        }
    }

    @Test
    fun `init surfaces error state when recent workouts cannot be read`() = runTest {
        workoutRepository.recentWorkoutsError = IOException("offline")
        val viewModel = buildViewModel()
        testScheduler.advanceUntilIdle()

        viewModel.uiState.test {
            val state = nextMatching { it.loadingState is LoadingState.Error }
            assertTrue(state.error is UiError.Network)
            assertEquals("Unable to connect to server", state.error?.message)
        }
    }

    @Test
    fun `daily insight is generated when ai client is available`() = runTest {
        aiClient.available = true
        aiClient.response = Result.Success("Add a back-off set after your top single.")
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)

        viewModel.uiState.test {
            val state = nextMatching { it.dailyInsight != null }
            assertEquals("Add a back-off set after your top single.", state.dailyInsight)
            assertFalse(state.isGeneratingInsight)
        }
        assertEquals(1, aiClient.prompts.size)
        assertTrue(aiClient.prompts.single().contains("- Workouts completed this week: 2"))
        assertFalse(aiClient.prompts.single().contains("streak", ignoreCase = true))
    }

    @Test
    fun `network state changes are reflected in ui state`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)

        networkFlow.value = NetworkState.Unavailable

        viewModel.uiState.test {
            val state = nextMatching { it.networkState is NetworkState.Unavailable }
            assertEquals(NetworkState.Unavailable, state.networkState)
        }
    }

    @Test
    fun `units preference changes are reflected in ui state`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)

        userPreferences.setUnits("Metric")

        awaitUntil { viewModel.uiState.value.units == "Metric" }
        assertEquals("Metric", viewModel.uiState.value.units)
    }

    // endregion

    // region Actions

    @Test
    fun `refresh reloads dashboard data`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)

        workoutRepository.recentWorkouts = listOf(TestDefaults.workout("w2", startTime = 3000L))
        viewModel.refresh()
        testScheduler.advanceUntilIdle()

        viewModel.uiState.test {
            nextMatching { it.latestWorkout?.id == "w2" && it.loadingState == LoadingState.Success }
        }
    }

    @Test
    fun `sync success settles state, notifies coordinator, and reloads`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)
        val gate = CompletableDeferred<Unit>()
        hevySyncSource.syncGate = gate

        viewModel.sync()

        viewModel.uiState.test {
            val syncing = nextMatching { it.isSyncing }
            assertEquals(LoadingState.Loading, syncing.loadingState)

            gate.complete(Unit)

            val settled = nextMatching { !it.isSyncing && it.loadingState == LoadingState.Success }
            assertEquals(LoadingState.Success, settled.loadingState)
            assertFalse(settled.isSyncing)
            cancelAndIgnoreRemainingEvents()
        }

        assertEquals(1, hevySyncSource.syncCalls)
        assertEquals(1, syncListener.calls)
    }

    @Test
    fun `sync failure reloads saved data, shows the error, and does not notify coordinator`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)
        // One sync step failing (e.g. routines) after workouts were saved must not leave the
        // dashboard on pre-sync numbers.
        workoutRepository.recentWorkouts = listOf(TestDefaults.workout("w2", startTime = 3000L))
        hevySyncSource.syncResult = Result.Error(ApiError.NetworkError.NoConnection)

        viewModel.sync()

        viewModel.uiState.test {
            val settled = nextMatching {
                !it.isSyncing && it.loadingState == LoadingState.Success && it.latestWorkout?.id == "w2"
            }
            assertTrue(settled.error is UiError.Network)
        }
        assertEquals(1, hevySyncSource.syncCalls)

        withContext(Dispatchers.IO) { delay(100) }
        assertEquals(0, syncListener.calls)
    }

    // endregion

    @Test
    fun `a session already finished today is not shown as the next planned session`() = runTest {
        statsRepository.plannedForDay = { listOf(plannedWorkout("Lower Body").copy(isCompleted = true)) }
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)

        viewModel.uiState.test {
            val state = nextMatching { it.loadingState == LoadingState.Success }
            assertNull(state.todayPlannedWorkout)
        }
    }

    @Test
    fun `init populates lastSessionDelta when workouts exist`() = runTest {
        val now = System.currentTimeMillis()
        val dayMs = 24L * 60L * 60L * 1000L
        val prior = TestDefaults.workout("w1", name = "Push A", startTime = now - 3 * dayMs)
        val latest = TestDefaults.workout("w2", name = "Push B", startTime = now - dayMs)
        workoutRepository.recentWorkouts = listOf(latest, prior)
        workoutRepository.workouts = listOf(latest, prior)
        workoutRepository.exercisesByWorkoutId = mapOf(
            "w1" to listOf(
                TestDefaults.exercise("e1-b", "w1", "Bench Press"),
                TestDefaults.exercise("e1-o", "w1", "Overhead Press")
            ),
            "w2" to listOf(
                TestDefaults.exercise("e2-b", "w2", "Bench Press"),
                TestDefaults.exercise("e2-o", "w2", "Overhead Press")
            )
        )
        workoutRepository.setsByExerciseId = mapOf(
            "e1-b" to listOf(TestDefaults.set("s1", "e1-b", weight = 100.0, reps = 5)),
            "e1-o" to listOf(TestDefaults.set("s2", "e1-o", weight = 60.0, reps = 5)),
            "e2-b" to listOf(TestDefaults.set("s3", "e2-b", weight = 105.0, reps = 5)),
            "e2-o" to listOf(TestDefaults.set("s4", "e2-o", weight = 55.0, reps = 5))
        )
        exerciseRepository.muscleGroupForExercise = { ex ->
            when (ex.name) {
                "Bench Press" -> "Chest"
                "Overhead Press" -> "Shoulders"
                else -> null
            }
        }

        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)

        viewModel.uiState.test {
            val state = nextMatching { it.loadingState == LoadingState.Success }
            val delta = state.lastSessionDelta
            assertNotNull(delta)
            assertEquals("w2", delta?.workoutId)
            assertEquals("Push B", delta?.workoutTitle)
            assertEquals(1, delta?.prCount)
            assertEquals(listOf("Bench Press"), delta?.topPrNames)
            assertEquals(1, delta?.improvedCount)
            assertEquals(listOf("Overhead Press"), delta?.stalledLifts)
            assertTrue(MuscleGroup.CHEST !in delta!!.underTrainedMuscles)
            assertTrue(MuscleGroup.SHOULDERS !in delta.underTrainedMuscles)
            assertTrue(MuscleGroup.LEGS in delta.underTrainedMuscles)
        }
    }

    // region Helpers

    private fun plannedWorkout(name: String) = PlannedWorkout(
        id = name,
        name = name,
        duration = 45L,
        intensity = "High Intensity",
        isCompleted = false,
        routineId = "routine-1",
        exerciseCount = 5
    )

    /** Consumes emissions until one satisfies [predicate]; does not cancel the turbine. */
    private suspend fun <T> TurbineTestContext<T>.nextMatching(predicate: (T) -> Boolean): T {
        var item = awaitItem()
        while (!predicate(item)) {
            item = awaitItem()
        }
        return item
    }

    /** Resolves the init delay and waits for the initial load to settle. */
    private suspend fun awaitInitialLoad(
        scheduler: kotlinx.coroutines.test.TestCoroutineScheduler,
        viewModel: DashboardViewModel
    ) {
        scheduler.advanceUntilIdle()
        awaitUntil("initial load") {
            viewModel.uiState.value.loadingState != LoadingState.Loading
        }
    }

    /** Polls with real time so DataStore-backed flows (real IO threads) can progress. */
    private suspend fun awaitUntil(
        label: String = "condition",
        timeoutMs: Long = 10_000,
        condition: suspend () -> Boolean
    ) {
        val start = System.currentTimeMillis()
        while (!condition()) {
            if (System.currentTimeMillis() - start > timeoutMs) {
                throw AssertionError("$label not met within ${timeoutMs}ms")
            }
            withContext(Dispatchers.IO) { delay(10) }
        }
    }

    // endregion
}

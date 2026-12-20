package com.jdluu.flexinsight.ui.viewmodel

import com.jdluu.flexinsight.R
import android.content.Context
import app.cash.turbine.TurbineTestContext
import app.cash.turbine.test
import com.jdluu.flexinsight.TestApplication
import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.core.network.NetworkState
import com.jdluu.flexinsight.domain.model.ProfileInfo
import com.jdluu.flexinsight.domain.ai.AiContextProvider
import com.jdluu.flexinsight.domain.usecase.BuildAiContextUseCase
import com.jdluu.flexinsight.domain.usecase.CalculateTrainingLoadUseCase
import com.jdluu.flexinsight.domain.usecase.ExportCoachReportUseCase
import com.jdluu.flexinsight.fakes.FakeApiKeyRepository
import com.jdluu.flexinsight.fakes.FakeSyncStatusRepository
import com.jdluu.flexinsight.fakes.FakeUserPreferencesRepository
import com.jdluu.flexinsight.fakes.OneShotFakeAiClient
import com.jdluu.flexinsight.fakes.RecordingSyncCompleteListener
import com.jdluu.flexinsight.fakes.ScriptableCacheCleaner
import com.jdluu.flexinsight.fakes.ScriptableHevySyncSource
import com.jdluu.flexinsight.fakes.ScriptableProfileRepository
import com.jdluu.flexinsight.fakes.ScriptableStatsRepository
import com.jdluu.flexinsight.fakes.healthConnectRepositoryStub
import com.jdluu.flexinsight.fakes.networkMonitorStub
import com.jdluu.flexinsight.testing.MainDispatcherRule
import com.jdluu.flexinsight.ui.common.LoadingState
import com.jdluu.flexinsight.ui.common.UiError
import com.jdluu.flexinsight.ui.common.UiText
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = TestApplication::class)
class SettingsViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var profileRepository: ScriptableProfileRepository
    private lateinit var hevySyncSource: ScriptableHevySyncSource
    private lateinit var cacheCleaner: ScriptableCacheCleaner
    private lateinit var statsRepository: ScriptableStatsRepository
    private lateinit var userPreferences: FakeUserPreferencesRepository
    private lateinit var syncStatus: FakeSyncStatusRepository
    private lateinit var syncListener: RecordingSyncCompleteListener
    private lateinit var apiKeys: FakeApiKeyRepository

    @Before
    fun setUp() {
        profileRepository = ScriptableProfileRepository(
            profileInfo = ProfileInfo(null, 1000L, false, 7, 30)
        )
        hevySyncSource = ScriptableHevySyncSource()
        cacheCleaner = ScriptableCacheCleaner()
        statsRepository = ScriptableStatsRepository()

        userPreferences = FakeUserPreferencesRepository()
        syncStatus = FakeSyncStatusRepository()
        syncListener = RecordingSyncCompleteListener(syncStatus)
        apiKeys = FakeApiKeyRepository()

    }

    @After
    fun tearDown() {
        unmockkAll()
    }


    private fun buildViewModel(): SettingsViewModel = mainDispatcher.track(
        SettingsViewModel(
            profileRepository = profileRepository,
            hevySyncSource = hevySyncSource,
            cacheCleaner = cacheCleaner,
            userPreferences = userPreferences,
            apiKeyRepository = apiKeys,
            networkMonitor = networkMonitorStub(NetworkState.Available).first,
            healthConnectRepository = healthConnectRepositoryStub(sdkAvailable = false),
            syncCompleteListener = syncListener,
            exportCoachReportUseCase = ExportCoachReportUseCase(
                statsQueryRepository = statsRepository,
                buildAiContextUseCase = BuildAiContextUseCase(StaticProvider),
                aiClient = OneShotFakeAiClient(),
                calculateTrainingLoadUseCase = CalculateTrainingLoadUseCase(
                    statsRepository,
                    healthConnectRepositoryStub()
                )
            )
        )
    )

    // region Initialization

    @Test
    fun `init loads preference defaults and merges display name into profile`() = runTest {
        kotlinx.coroutines.runBlocking { userPreferences.setDisplayName("Jay") }

        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)

        viewModel.uiState.test {
            val state = nextMatching { it.loadingState == LoadingState.Success }
            assertEquals(5, state.weeklyGoal)
            assertEquals("System", state.theme)
            assertEquals("Imperial", state.units)
            assertTrue(state.notificationsEnabled)
            assertFalse(state.forceAiEnable)
            assertFalse(state.healthConnectAvailable)
            assertFalse(state.healthConnectEnabled)
            assertFalse(state.healthConnectWriteEnabled)
            assertEquals(NetworkState.Available, state.networkState)
            assertEquals("Jay", state.profileInfo?.displayName)
            assertNull(state.error)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `api key changes are reflected as boolean presence in ui state`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)
        assertFalse(viewModel.uiState.value.hasApiKey)

        apiKeys.apiKeyFlow.value = "hevy-key-123"
        awaitUntil { viewModel.uiState.value.hasApiKey }

        apiKeys.apiKeyFlow.value = null
        awaitUntil { !viewModel.uiState.value.hasApiKey }
    }

    // endregion

    // region Actions

    @Test
    fun `updateWeeklyGoal persists and reflects immediately`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)

        viewModel.updateWeeklyGoal(4)

        awaitUntil { viewModel.uiState.value.weeklyGoal == 4 }
        kotlinx.coroutines.runBlocking { assertEquals(4, userPreferences.getWeeklyGoal()) }
    }

    @Test
    fun `updateTheme and updateUnits persist and reflect`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)

        viewModel.updateTheme("Dark")
        viewModel.updateUnits("Metric")

        awaitUntil { viewModel.uiState.value.theme == "Dark" && viewModel.uiState.value.units == "Metric" }
        kotlinx.coroutines.runBlocking {
            assertEquals("Dark", userPreferences.getTheme())
            assertEquals("Metric", userPreferences.getUnits())
        }
    }

    @Test
    fun `syncData success settles sync state and records last sync`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)

        viewModel.syncData()

        viewModel.uiState.test {
            val state = nextMatching { it.syncState is LoadingState.Success }
            assertNull(state.syncError)
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(1, syncListener.calls)
    }

    @Test
    fun `syncData failure surfaces sync error without silent profile refresh`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)
        val profileBeforeSync = viewModel.uiState.value.profileInfo
        profileRepository.profileInfo = ProfileInfo("NewName", 1000L, false, 9, 40)
        hevySyncSource.syncResult = Result.Error(ApiError.AuthError.InvalidApiKey)

        viewModel.syncData()

        viewModel.uiState.test {
            val state = nextMatching { it.syncState is LoadingState.Error }
            assertNotNull(state.syncError)
            assertTrue(state.syncError is UiError.Auth)
            // Silent refresh is skipped on error: profile stays as loaded during init.
            assertEquals(profileBeforeSync?.displayName, state.profileInfo?.displayName)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `validateAndSaveApiKey rejects short keys with a message`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)
        var successCallback = false

        viewModel.validateAndSaveApiKey("short") { successCallback = true }

        viewModel.uiState.test {
            val state = nextMatching { it.apiKeyError != null }
            assertEquals(UiText.Resource(R.string.api_key_error_length), state.apiKeyError)
            cancelAndIgnoreRemainingEvents()
        }
        assertTrue(apiKeys.savedKeys.isEmpty())
        assertFalse(successCallback)

        viewModel.clearApiKeyError()
        assertNull(viewModel.uiState.value.apiKeyError)
    }

    @Test
    fun `validateAndSaveApiKey rejects keys with internal whitespace`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)
        var successCallback = false

        viewModel.validateAndSaveApiKey("hevy valid key") { successCallback = true }

        viewModel.uiState.test {
            val state = nextMatching { it.apiKeyError != null }
            assertEquals(UiText.Resource(R.string.api_key_error_length), state.apiKeyError)
            cancelAndIgnoreRemainingEvents()
        }
        assertTrue(apiKeys.savedKeys.isEmpty())
        assertFalse(successCallback)
    }

    @Test
    fun `validateAndSaveApiKey trims and stores valid keys and invokes callback`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)
        var successCallback = false

        viewModel.validateAndSaveApiKey("  hevy-valid-key  ") { successCallback = true }

        awaitUntil { viewModel.uiState.value.hasApiKey }
        assertEquals(listOf("hevy-valid-key"), apiKeys.savedKeys)
        assertTrue(successCallback)
        assertNull(viewModel.uiState.value.apiKeyError)
    }

    @Test
    fun `toggles mirror preferences into ui state`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)

        viewModel.updateNotificationsEnabled(false)
        viewModel.updateForceAiEnable(true)

        awaitUntil {
            !viewModel.uiState.value.notificationsEnabled &&
                viewModel.uiState.value.forceAiEnable
        }
        assertFalse(userPreferences.getNotificationsEnabled())
    }

    @Test
    fun `health connect toggles reflect immediately`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)

        viewModel.setHealthConnectEnabled(true)
        viewModel.setHealthConnectWriteEnabled(true)

        awaitUntil { viewModel.uiState.value.healthConnectWriteEnabled }
        assertTrue(viewModel.uiState.value.healthConnectEnabled)
    }

    @Test
    fun `updateDisplayName updates profile copy when profile exists`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)

        viewModel.updateDisplayName("Jordan")

        awaitUntil { viewModel.uiState.value.profileInfo?.displayName == "Jordan" }
    }

    @Test
    fun `updateDisplayName trims whitespace ignores blanks and bounds overly long names`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)

        viewModel.updateDisplayName("  Alex  ")
        awaitUntil { userPreferences.getDisplayName() == "Alex" }

        viewModel.updateDisplayName("   ")
        testScheduler.advanceUntilIdle()
        assertEquals("Alex", userPreferences.getDisplayName())
        assertEquals("Alex", viewModel.uiState.value.profileInfo?.displayName)

        viewModel.updateDisplayName("N".repeat(200))
        testScheduler.advanceUntilIdle()
        val stored = userPreferences.getDisplayName().orEmpty()
        assertTrue("Expected display name length <= 60, got ${stored.length}", stored.length <= 60)
        assertTrue(viewModel.uiState.value.profileInfo?.displayName != "N".repeat(200))
    }

    @Test
    fun `updateWeeklyGoal enforces 1 to 7 range`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)

        for (invalid in listOf(-1, 0, 8, 99)) {
            viewModel.updateWeeklyGoal(invalid)
            testScheduler.advanceUntilIdle()
            val stored = userPreferences.getWeeklyGoal()
            assertTrue("Expected weeklyGoal in 1..7 after $invalid, got $stored", stored in 1..7)
            assertTrue("Expected UI weeklyGoal in 1..7 after $invalid", viewModel.uiState.value.weeklyGoal in 1..7)
        }
    }

    @Test
    fun `updateTheme and updateUnits enforce allowlists`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)

        viewModel.updateTheme("NeonPink")
        viewModel.updateUnits("Stones")
        testScheduler.advanceUntilIdle()

        assertEquals("System", userPreferences.getTheme())
        assertEquals("System", viewModel.uiState.value.theme)
        assertEquals("Imperial", userPreferences.getUnits())
        assertEquals("Imperial", viewModel.uiState.value.units)
    }

    @Test
    fun `syncData ignores concurrent invocations while already syncing`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        hevySyncSource.syncGate = gate

        viewModel.syncData()
        viewModel.syncData()
        gate.complete(Unit)

        awaitUntil { viewModel.uiState.value.syncState is LoadingState.Success }
        assertEquals(1, hevySyncSource.syncCalls)
    }

    @Test
    fun `clearCache clears repository cache`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)

        viewModel.clearCache()

        assertEquals(1, cacheCleaner.clearCacheCalls)
    }

    @Test
    fun `refresh silently reloads profile info`() = runTest {
        val viewModel = buildViewModel()
        awaitInitialLoad(testScheduler, viewModel)

        profileRepository.profileInfo = ProfileInfo("Refreshed", 1000L, false, 12, 50)
        viewModel.refresh()

        viewModel.uiState.test {
            val state = nextMatching { it.profileInfo?.displayName == "Refreshed" }
            assertEquals(LoadingState.Success, state.loadingState)
            cancelAndIgnoreRemainingEvents()
        }
    }

    // endregion

    private object StaticProvider : AiContextProvider {
        override suspend fun buildContext(userQuery: String?) =
            com.jdluu.flexinsight.domain.ai.AiContextSnapshot(
                text = "System Context",
                hasWorkoutData = true,
                hasApiKey = true,
                workoutCount = 1,
                usesLiveExerciseHistory = false
            )
    }

    /**
     * Resolves the init delay and waits for the initial load to finish so later user
     * actions cannot be overwritten by a late silent reload reading stale preferences.
     */
    private suspend fun awaitInitialLoad(
        scheduler: kotlinx.coroutines.test.TestCoroutineScheduler,
        viewModel: SettingsViewModel
    ) {
        scheduler.advanceUntilIdle()
        awaitUntil("initial load") { viewModel.uiState.value.loadingState == LoadingState.Success }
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

    /** Consumes emissions until one satisfies [predicate], then discards the rest. */
    private suspend fun <T> TurbineTestContext<T>.nextMatching(predicate: (T) -> Boolean): T {
        var item = awaitItem()
        while (!predicate(item)) {
            item = awaitItem()
        }
        cancelAndIgnoreRemainingEvents()
        return item
    }
}
